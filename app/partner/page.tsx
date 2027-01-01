"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Capacitor, registerPlugin } from "@capacitor/core";
import { App as CapacitorApp } from "@capacitor/app";
import { Geolocation } from "@capacitor/geolocation";
import { PushNotifications } from "@capacitor/push-notifications";
import { jsPDF } from "jspdf";
import { supabase } from "@/lib/supabase";
import { CarFront, ClipboardList, Clock3, LogOut, MapPin, Phone, ShieldCheck, UserRound, Wallet, RefreshCw, CheckCircle2, Power, Navigation, LocateFixed, RadioTower, Bell, ChevronRight, House, Trophy, Menu } from "lucide-react";
import "./partner.css";

async function compressPartnerImage(file: File): Promise<File> {
  if (!file.type.startsWith("image/")) return file;
  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: "from-image" });
  } catch {
    throw new Error(`Could not read ${file.name}. Please capture the photo again as JPG or PNG.`);
  }
  try {
    const maxSide = 1920;
    const scale = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height));
    let width = Math.max(1, Math.round(bitmap.width * scale));
    let height = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = document.createElement("canvas");
    const ctx = canvas.getContext("2d");
    if (!ctx) throw new Error("Photo compression is not supported on this device.");
    canvas.width = width; canvas.height = height;
    ctx.drawImage(bitmap, 0, 0, width, height);
    let quality = 0.84;
    let blob: Blob | null = null;
    for (let attempt = 0; attempt < 8; attempt++) {
      blob = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/jpeg", quality));
      if (blob && blob.size <= 9 * 1024 * 1024) break;
      if (quality > 0.5) quality -= 0.08;
      else {
        width = Math.max(640, Math.round(width * 0.82));
        height = Math.max(640, Math.round(height * 0.82));
        canvas.width = width; canvas.height = height;
        ctx.drawImage(bitmap, 0, 0, width, height);
        quality = 0.68;
      }
    }
    if (!blob || blob.size > 10 * 1024 * 1024) throw new Error("Could not compress this photo below 10 MB. Please capture it again.");
    const base = file.name.replace(/\\.[^.]+$/, "") || "partner-photo";
    return new File([blob], `${base}.jpg`, { type: "image/jpeg", lastModified: Date.now() });
  } finally {
    bitmap.close();
  }
}

type PartnerNativePermissions = { location:boolean; backgroundLocation:boolean; notifications:boolean; batteryUnrestricted:boolean; overlay:boolean; fullScreenIntent:boolean };
type PartnerBackgroundPlugin = {
 status(): Promise<PartnerNativePermissions>;
 requestLocationOnly(): Promise<void>;
 requestNotificationsOnly(): Promise<void>;
 openSetting(options:{type:string}): Promise<void>;
 startOnline(): Promise<void>;
 stopOnline(): Promise<void>;
 stopBookingAlert(): Promise<void>;
 setAppForeground(options:{isActive:boolean}): Promise<void>;
 setBookingAlertSettings(options:{tone:string;volume:number;vibration:boolean}): Promise<void>;
 setCustomBookingTone(options:{dataUrl:string}): Promise<void>;
 openDoNotDisturbSettings(): Promise<void>;
 showBooking(options:{bookingId:string;title:string;pickup:string;drop:string;fare:string;km:string;tone?:string;volume?:number;vibration?:boolean}): Promise<void>;
 consumeBookingAction(): Promise<{action?:string|null;bookingId?:string|null}>;
};
const PartnerBackground = registerPlugin<PartnerBackgroundPlugin>("PartnerBackground");

type DriverProfile = {
  user_id: string; driver_type: "cab_driver" | "spare_driver"; approval_status: string;
  full_name: string | null; phone: string | null; vehicle_type: string | null;
  vehicle_number: string | null; gear_type: string | null; license_number: string | null; profile_photo_path: string | null; date_of_birth?: string | null; license_name?: string | null; license_classes?: string[] | null; license_front_path?: string | null; license_back_path?: string | null; present_address?: string | null; address_pincode?: string | null; family_contacts?: any; rc_document_path?: string | null; bank_proof_path?: string | null; police_verification_path?: string | null; medical_fitness_path?: string | null; document_review?: Record<string, any> | null; is_online: boolean; is_active: boolean; deactivation_reason: string | null; current_lat: number | null; current_lng: number | null; location_updated_at: string | null;
};
type Booking = {
  id: string; user_id?: string; booking_code: string; service_type: string; vehicle_type: string | null;
  pickup: string; dropoff: string | null; scheduled_at: string | null;
  estimated_fare: number; final_fare?: number | null; payment_amount?: number | null; status: string; created_at: string; booking_details?: Record<string, any> | null; distance_km?: number | null;
};
type DriverWallet = { balance: number; is_online_blocked: boolean };
type WalletTransaction = { id: string; transaction_type: string; amount: number; balance_after: number; description: string | null; payment_status: string; created_at: string; reference_id: string | null };

export default function PartnerPage() {
  const [session, setSession] = useState<any>(null);
  const [authReady, setAuthReady] = useState(false);
  const [phone, setPhone] = useState("");
  const [authStep, setAuthStep] = useState<"phone" | "login" | "register">("login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [registrationUserId, setRegistrationUserId] = useState("");
  const [registrationPending, setRegistrationPending] = useState(false);
  const [otp, setOtp] = useState("");
  const [otpReqId, setOtpReqId] = useState("");
  const [otpSent, setOtpSent] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [profile, setProfile] = useState<DriverProfile | null>(null);
  const [driverType, setDriverType] = useState<"cab_driver" | "spare_driver">("cab_driver");
  const [fullName, setFullName] = useState("");
  const [vehicleType, setVehicleType] = useState("Sedan");
  const [vehicleNumber, setVehicleNumber] = useState("");
  const [gearType, setGearType] = useState("Manual");
  const [licenseNumber, setLicenseNumber] = useState("");
  const [dateOfBirth, setDateOfBirth] = useState("");
  const [licenseName, setLicenseName] = useState("");
  const [licenseClasses, setLicenseClasses] = useState("LMV");
  const [presentAddress, setPresentAddress] = useState("");
  const [addressPincode, setAddressPincode] = useState("");
  const [gpsAddressLoading, setGpsAddressLoading] = useState(false);
  const [familyOne, setFamilyOne] = useState("");
  const [familyTwo, setFamilyTwo] = useState("");
  const [profilePhoto, setProfilePhoto] = useState<File | null>(null);
  const [licenseFront, setLicenseFront] = useState<File | null>(null);
  const [licenseBack, setLicenseBack] = useState<File | null>(null);
  const [rcDocument, setRcDocument] = useState<File | null>(null);
  const [bankProof, setBankProof] = useState<File | null>(null);
  const [bookings, setBookings] = useState<Booking[]>([]);
  const [nearbyBookings, setNearbyBookings] = useState<Booking[]>([]);
  const [driverLocation, setDriverLocation] = useState<{lat:number; lng:number} | null>(null);
  const [presenceBusy, setPresenceBusy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [tab, setTab] = useState<"home" | "earnings" | "rewards" | "trips" | "account" | "invoices">("home");
  const [accountPage, setAccountPage] = useState<"menu" | "profile" | "documents" | "vehicle" | "help" | "notifications" | "settings">("menu");
  const [tripFilter, setTripFilter] = useState<"active" | "completed" | "all">("active");
  const [wallet, setWallet] = useState<DriverWallet | null>(null);
  const [walletTransactions, setWalletTransactions] = useState<WalletTransaction[]>([]);
  const [incomingBooking, setIncomingBooking] = useState<Booking | null>(null);
  const [activeTrip, setActiveTrip] = useState<Booking | null>(null);
  const [tripGpsPath, setTripGpsPath] = useState<{lat:number;lng:number;at:string}[]>([]);
  const [tripEta, setTripEta] = useState<number | null>(null);
  const [tripDistance, setTripDistance] = useState<number | null>(null);
  const latestTripPosition = useRef<{lat:number;lng:number;at:string} | null>(null);
  const partnerMapRef = useRef<HTMLIFrameElement | null>(null);
  const bookingAudioRef = useRef<HTMLAudioElement | null>(null);
  const vibrationTimerRef = useRef<number | null>(null);
  const bookingExpiryTimerRef = useRef<number | null>(null);
  const [endTripSwipe, setEndTripSwipe] = useState(0);
  const [tripActionSwipe, setTripActionSwipe] = useState(0);
  const [completedBill, setCompletedBill] = useState<{booking:Booking;details:Record<string,any>} | null>(null);
  const [customerProfileRating, setCustomerProfileRating] = useState<any>(null);
  const [customerRatingState, setCustomerRatingState] = useState<any>(null);
  const [customerRatingStars, setCustomerRatingStars] = useState(5);
  const [customerRatingComment, setCustomerRatingComment] = useState("");
  const [customerRatingBusy, setCustomerRatingBusy] = useState(false);
  const [customerRatingError, setCustomerRatingError] = useState("");
  const [tripOtpInput, setTripOtpInput] = useState("");
  const [waitingClock, setWaitingClock] = useState(Date.now());
  const [ringtoneChoice, setRingtoneChoice] = useState<"qorz_default"|"phone_default"|"custom">("qorz_default");
  const [vibrationEnabled, setVibrationEnabled] = useState(true);
  const [toneVolume, setToneVolume] = useState(100);
  const [customToneUrl, setCustomToneUrl] = useState("");
  const seenBookingAlerts = useRef<Set<string>>(new Set());
  const [nativePermissions, setNativePermissions] = useState<PartnerNativePermissions | null>(null);
  const [nativePermissionLoading, setNativePermissionLoading] = useState(false);
  const [unreadNotificationCount, setUnreadNotificationCount] = useState(0);
  const isNativePartner = Capacitor.isNativePlatform();
  const refreshNativePermissions = useCallback(async () => {
    if (!Capacitor.isNativePlatform()) return;
    try { setNativePermissions(await PartnerBackground.status()); }
    catch { setError("QORZ background permissions could not be checked. Reopen the app and try again."); }
  }, []);
  const allNativePermissionsReady = !isNativePartner || (!!nativePermissions && nativePermissions.location && nativePermissions.backgroundLocation && nativePermissions.notifications && nativePermissions.batteryUnrestricted && nativePermissions.overlay && nativePermissions.fullScreenIntent);


  useEffect(() => {
    try { const saved=JSON.parse(localStorage.getItem("qorz_partner_alert_settings")||"{}"); if(saved.ringtoneChoice==="custom") setRingtoneChoice("custom"); else setRingtoneChoice("qorz_default"); if(typeof saved.vibrationEnabled==="boolean") setVibrationEnabled(saved.vibrationEnabled); if(typeof saved.toneVolume==="number") setToneVolume(Math.max(0,Math.min(100,saved.toneVolume))); } catch {}
    supabase.auth.getSession().then(({ data }) => { setSession(data.session); setAuthReady(true); });
    const { data } = supabase.auth.onAuthStateChange((_event, next) => setSession(next));
    return () => data.subscription.unsubscribe();
  }, []);


  useEffect(() => {
    if (!Capacitor.isNativePlatform()) return;
    void refreshNativePermissions();
    const onFocus = () => { void refreshNativePermissions(); };
    window.addEventListener("focus", onFocus);
    document.addEventListener("visibilitychange", onFocus);
    return () => { window.removeEventListener("focus", onFocus); document.removeEventListener("visibilitychange", onFocus); };
  }, [refreshNativePermissions, session?.user?.id]);

  async function requestPartnerPermission(step:string) {
    setNativePermissionLoading(true);
    try {
      if (step === "location") {
        await PartnerBackground.requestLocationOnly();
        const s = await PartnerBackground.status();
        if (s.location && !s.backgroundLocation) {
          setError("In Android Settings, open Permissions → Location → Allow all the time, then return here.");
          await PartnerBackground.openSetting({type:"backgroundLocation"});
        }
      } else if (step === "notifications") await PartnerBackground.requestNotificationsOnly();
      else await PartnerBackground.openSetting({type:step});
      window.setTimeout(() => { void refreshNativePermissions(); setNativePermissionLoading(false); }, 700);
    } catch (e) { setNativePermissionLoading(false); setError(e instanceof Error ? e.message : "Could not open Android permission settings."); }
  }

  const loadPartner = useCallback(async () => {
    if (!session?.user) return;
    setLoading(true); setError("");
    const { data: p, error: pe } = await supabase.from("driver_profiles").select("user_id,driver_type,approval_status,full_name,phone,vehicle_type,vehicle_number,gear_type,license_number,profile_photo_path,date_of_birth,license_name,license_classes,license_front_path,license_back_path,present_address,address_pincode,family_contacts,rc_document_path,bank_proof_path,police_verification_path,medical_fitness_path,document_review,is_online,is_active,deactivation_reason,current_lat,current_lng,location_updated_at").eq("user_id", session.user.id).maybeSingle();
    if (pe) setError(pe.message);
    setProfile(p as DriverProfile | null);
    if (p) {
      setDriverType(p.driver_type === "spare_driver" ? "spare_driver" : "cab_driver");
      setFullName(p.full_name || "");
      setVehicleType(p.vehicle_type || "Sedan");
      setVehicleNumber(p.vehicle_number || "");
      setGearType(p.gear_type || "Manual");
      setLicenseNumber(p.license_number || "");
      setDateOfBirth(p.date_of_birth || "");
      setLicenseName(p.license_name || p.full_name || "");
      setLicenseClasses(Array.isArray(p.license_classes) ? p.license_classes.join(", ") : "LMV");
      setPresentAddress(p.present_address || "");
      setAddressPincode(p.address_pincode || "");
      const contacts = Array.isArray(p.family_contacts) ? p.family_contacts : [];
      setFamilyOne(contacts[0]?.phone || "");
      setFamilyTwo(contacts[1]?.phone || "");
    }
    if (p?.current_lat != null && p?.current_lng != null) setDriverLocation({lat:Number(p.current_lat),lng:Number(p.current_lng)});
    const { data: b, error: be } = await supabase.from("bookings").select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,final_fare,payment_amount,distance_km,status,created_at,booking_details").eq("assigned_driver_id", session.user.id).order("created_at", { ascending: false }).limit(200);
    if (be) setError(be.message);
    setBookings((b || []) as Booking[]);
    const active = ((b || []) as Booking[]).find(row => ["accepted","driver_arrived","in_progress"].includes(row.status));
    setActiveTrip(active || null);
    const { data: openJobs, error: openError } = await supabase.rpc("qorz_partner_open_bookings");
    if (openError) setError(openError.message);
    setNearbyBookings((openJobs || []) as Booking[]);
    const { data: w, error: we } = await supabase.from("driver_wallets").select("balance,is_online_blocked").eq("driver_user_id", session.user.id).maybeSingle();
    if (we) setError(we.message);
    setWallet(w as DriverWallet | null);
    const { data: wt, error: wte } = await supabase.from("wallet_transactions").select("id,transaction_type,amount,balance_after,description,payment_status,created_at,reference_id").eq("driver_user_id", session.user.id).order("created_at", { ascending: false }).limit(100);
    if (wte) setError(wte.message);
    setWalletTransactions((wt || []) as WalletTransaction[]);
    setLoading(false);
  }, [session]);

  useEffect(() => { void loadPartner(); }, [loadPartner]);
  useEffect(() => {
    const bookingId = incomingBooking?.id || activeTrip?.id;
    const accessToken = session?.access_token;
    if (!bookingId || !accessToken) return;
    let active = true;
    const loadCustomerRating = async () => {
      try {
        const response = await fetch(`/api/booking-rating?bookingId=${encodeURIComponent(bookingId)}`, {
          headers: { Authorization: `Bearer ${accessToken}` },
          cache: "no-store",
        });
        const payload = await response.json();
        if (!response.ok) throw new Error(payload.error || "Could not load customer rating.");
        if (active) setCustomerProfileRating({ bookingId, ...payload });
      } catch {
        if (active) setCustomerProfileRating({ bookingId, rateeAverageRating: 5, rateeRatingCount: 0, myAverageRating: 5 });
      }
    };
    void loadCustomerRating();
    return () => { active = false; };
  }, [incomingBooking?.id, activeTrip?.id, session?.access_token]);


  useEffect(() => {
    const bookingId = completedBill?.booking.id;
    const accessToken = session?.access_token;
    if (!bookingId || !accessToken) return;
    let active = true;
    let timer: number | undefined;
    const refreshRating = async () => {
      try {
        const response = await fetch(`/api/booking-rating?bookingId=${encodeURIComponent(bookingId)}`, {
          headers: { Authorization: `Bearer ${accessToken}` },
          cache: "no-store",
        });
        const payload = await response.json();
        if (!response.ok) {
          const message = payload.error || "Could not load customer rating.";
          if (response.status === 401 || response.status === 404 || response.status === 409) {
            if (active) setCustomerRatingError(message);
            return;
          }
          throw new Error(message);
        }
        if (!active) return;
        setCustomerRatingState(payload);
        setCustomerRatingError("");
        if (payload.eligible !== true && payload.rating == null) timer = window.setTimeout(refreshRating, 5000);
      } catch (e) {
        if (!active) return;
        setCustomerRatingError(e instanceof Error ? e.message : "Could not load customer rating.");
        timer = window.setTimeout(refreshRating, 10000);
      }
    };
    void refreshRating();
    return () => { active = false; if (timer !== undefined) window.clearTimeout(timer); };
  }, [completedBill?.booking.id, session?.access_token]);

  async function submitCustomerRating() {
    if (!completedBill || !session?.access_token || customerRatingBusy) return;
    setCustomerRatingBusy(true);
    setCustomerRatingError("");
    try {
      const response = await fetch("/api/booking-rating", {
        method: "POST",
        headers: { Authorization: `Bearer ${session.access_token}`, "Content-Type": "application/json" },
        body: JSON.stringify({ bookingId: completedBill.booking.id, rating: customerRatingStars, comment: customerRatingComment.trim() }),
      });
      const payload = await response.json();
      if (!response.ok) throw new Error(payload.error || "Could not submit customer rating.");
      setCustomerRatingState((current: any) => ({
        ...(current || {}),
        eligible: true,
        rating: payload.rating,
        rateeAverageRating: payload.rateeAverageRating ?? current?.rateeAverageRating ?? 5,
        rateeRatingCount: payload.rateeRatingCount ?? current?.rateeRatingCount ?? 0,
      }));
    } catch (e) {
      setCustomerRatingError(e instanceof Error ? e.message : "Could not submit customer rating.");
    } finally {
      setCustomerRatingBusy(false);
    }
  }


  useEffect(() => { try { localStorage.setItem("qorz_partner_alert_settings",JSON.stringify({ringtoneChoice,vibrationEnabled,toneVolume})); } catch {} if(Capacitor.isNativePlatform()) void PartnerBackground.setBookingAlertSettings({tone:ringtoneChoice,volume:toneVolume/100,vibration:vibrationEnabled}).catch(()=>{}); },[ringtoneChoice,vibrationEnabled,toneVolume]);
  useEffect(() => {
    if (activeTrip?.status !== "driver_arrived") return;
    const timer=window.setInterval(()=>setWaitingClock(Date.now()),1000);
    return()=>window.clearInterval(timer);
  },[activeTrip?.id,activeTrip?.status]);

  useEffect(() => {
    if (!session?.user?.id || !Capacitor.isNativePlatform()) return;
    let active = true;
    let registrationListener: { remove: () => Promise<void> } | undefined;
    let receivedListener: { remove: () => Promise<void> } | undefined;
    let actionListener: { remove: () => Promise<void> } | undefined;
    const setupNativePermissionsAndPush = async () => {
      try {
        const permission = await PushNotifications.checkPermissions();
        if (permission.receive !== "granted") {
          if (active) setError("Allow Notifications to receive new booking alerts.");
          return;
        }
        await PushNotifications.createChannel({ id: "qorz-bookings", name: "Booking Alerts", description: "New customer trip requests", importance: 5, visibility: 1, vibration: true });
        registrationListener = await PushNotifications.addListener("registration", async token => {
          if (!active || !session?.user?.id) return;
          const { error: tokenError } = await supabase.from("partner_push_tokens").upsert({
            user_id: session.user.id, token: token.value, platform: "android", updated_at: new Date().toISOString()
          }, { onConflict: "token" });
          if (tokenError && active) setError("Push token could not be saved: " + tokenError.message);
        });
        receivedListener = await PushNotifications.addListener("pushNotificationReceived", async notification => {
          if (!active) return;
          const data:any = notification.data || {};
          const bookingId = String(data.booking_id || data.bookingId || "");
          if (bookingId) {
            const {data:booking} = await supabase.from("bookings").select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,final_fare,payment_amount,distance_km,status,created_at,booking_details").eq("id",bookingId).maybeSingle();
            if (booking && active) {
              const item=booking as Booking;
              if (!seenBookingAlerts.current.has(item.id)) {
                seenBookingAlerts.current.add(item.id);
                setUnreadNotificationCount(count => count + 1);
              }
              setIncomingBooking(item);
              const details=item.booking_details||{};
              await showPartnerNativeBooking(item);
            }
          }
          void loadPartner();
        });
        actionListener = await PushNotifications.addListener("pushNotificationActionPerformed", async action => {
          if (!active) return;
          const bookingId = String(action.notification.data?.booking_id || action.notification.data?.bookingId || "");
          if (bookingId) {
            setTab("home");
            const {data:booking} = await supabase.from("bookings").select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,final_fare,payment_amount,distance_km,status,created_at,booking_details").eq("id",bookingId).maybeSingle();
            if (booking && active) {
            seenBookingAlerts.current.add(booking.id);
            setUnreadNotificationCount(0);
            setIncomingBooking(booking as Booking);
          }
          }
          void loadPartner();
        });
        await PushNotifications.register();
      } catch (e) {
        if (active) setError(e instanceof Error ? "Push setup: " + e.message : "Push notifications could not be initialized.");
      }
    };
    void setupNativePermissionsAndPush();
    return () => {
      active = false;
      void registrationListener?.remove();
      void receivedListener?.remove();
      void actionListener?.remove();
    };
  }, [session?.user?.id, loadPartner]);


  function stopTone() {
    if (bookingAudioRef.current) {
      try { bookingAudioRef.current.pause(); bookingAudioRef.current.currentTime = 0; } catch {}
    }
  }
  function stopVibration() {
    if (vibrationTimerRef.current != null) {
      window.clearInterval(vibrationTimerRef.current);
      vibrationTimerRef.current = null;
    }
    try { if (typeof navigator !== "undefined" && typeof navigator.vibrate === "function") navigator.vibrate(0); } catch {}
  }
  function startBrowserBookingAlert() {
    stopTone();
    stopVibration();
    const audio = bookingAudioRef.current;
    if (!audio || Capacitor.isNativePlatform()) return;
    audio.src = "/sounds/qorz_booking_tone.mp3";
    audio.currentTime = 0;
    audio.loop = true;
    audio.volume = toneVolume / 100;
    void audio.play().catch(() => setError("Tap the booking alert once to enable sound in this browser."));
    if (vibrationEnabled && typeof navigator.vibrate === "function") {
      const pattern = [0, 400, 200, 400];
      navigator.vibrate(pattern);
      vibrationTimerRef.current = window.setInterval(() => navigator.vibrate(pattern), 1000);
    }
  }

  useEffect(() => {
    if (!incomingBooking) { stopTone(); stopVibration(); return; }
    if (!Capacitor.isNativePlatform()) startBrowserBookingAlert();
    const remaining = 30000;
    if (bookingExpiryTimerRef.current != null) window.clearTimeout(bookingExpiryTimerRef.current);
    bookingExpiryTimerRef.current = window.setTimeout(() => {
      const expiredBookingId = incomingBooking.id;
      void (async () => {
        stopTone();
        stopVibration();
        if (Capacitor.isNativePlatform()) {
          try { await PartnerBackground.stopBookingAlert(); } catch {}
        }
        seenBookingAlerts.current.add(expiredBookingId);
        // Record a partner-only decline; the customer's booking remains open for other eligible Partners.
        const { data: declined, error: declineError } = await supabase.rpc(
          "qorz_partner_decline_booking",
          { p_booking_id: expiredBookingId }
        );
        setIncomingBooking(current => current?.id === expiredBookingId ? null : current);
        setNearbyBookings(rows => rows.filter(row => row.id !== expiredBookingId));
        if (declineError) {
          setError("Could not record booking timeout. Please refresh.");
        } else if (declined) {
          setError("Booking Expired");
          window.setTimeout(() => setError(current => current === "Booking Expired" ? "" : current), 2000);
        }
      })();
    }, remaining);
    return () => {
      stopTone(); stopVibration();
      if (bookingExpiryTimerRef.current != null) window.clearTimeout(bookingExpiryTimerRef.current);
      bookingExpiryTimerRef.current = null;
    };
  }, [incomingBooking?.id, incomingBooking?.created_at, toneVolume, vibrationEnabled]);

  useEffect(() => {
    if (!incomingBooking?.id || !session?.user?.id) return;
    const channel = supabase.channel("qorz-partner-alert-" + incomingBooking.id)
      .on("postgres_changes", { event: "UPDATE", schema: "public", table: "bookings", filter: "id=eq." + incomingBooking.id }, payload => {
        const row = payload.new as any;
        const assignedElsewhere = !!row.assigned_driver_id && row.assigned_driver_id !== session.user.id;
        if (row.status === "cancelled" || row.status === "expired" || row.status === "completed" || assignedElsewhere) {
          stopTone(); stopVibration();
          if (Capacitor.isNativePlatform()) void PartnerBackground.stopBookingAlert();
          setIncomingBooking(null);
        }
      }).subscribe();
    return () => { void supabase.removeChannel(channel); };
  }, [incomingBooking?.id, session?.user?.id]);

  useEffect(() => {
    let listener: { remove: () => Promise<void> } | null = null;
    if (!session?.user?.id) return;
    const consumeAction = async () => {
      if (!Capacitor.isNativePlatform()) return;
      try {
        const pending = await PartnerBackground.consumeBookingAction();
        if (!pending.bookingId || !["accept","reject"].includes(String(pending.action))) return;
        await PartnerBackground.stopBookingAlert();
        const {data,error:readError}=await supabase.from("bookings").select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,final_fare,payment_amount,distance_km,status,created_at,booking_details").eq("id",pending.bookingId).maybeSingle();
        if(readError||!data){setError(readError?.message||"This booking is no longer available.");return;}
        if(pending.action==="accept") await acceptNearbyBooking(data as Booking);
        else {
          const {error:declineError}=await supabase.rpc("qorz_partner_decline_booking",{p_booking_id:pending.bookingId});
          if(declineError) setError(declineError.message);
          else {setIncomingBooking(null);setNearbyBookings(rows=>rows.filter(row=>row.id!==pending.bookingId));}
        }
      } catch(e){setError(e instanceof Error?e.message:"Could not process notification action.");}
    };
    if (Capacitor.isNativePlatform()) { void PartnerBackground.setAppForeground({isActive:true}); void consumeAction(); }
    void CapacitorApp.addListener("appStateChange", state => {
      if (Capacitor.isNativePlatform()) void PartnerBackground.setAppForeground({isActive:state.isActive});
      if(state.isActive) void consumeAction();
    }).then(handle => { listener = handle; });
    return () => { if (listener) void listener.remove(); };
  }, [session?.user?.id, profile?.is_online, driverLocation?.lat, driverLocation?.lng]);

  useEffect(() => {
    const stopWhenHidden = () => {
      if (Capacitor.isNativePlatform()) void PartnerBackground.setAppForeground({isActive:!document.hidden});
      // Do not cancel a native booking alert when Android backgrounds the Partner app.
      // Web audio remains governed by browser visibility restrictions.
    };
    document.addEventListener("visibilitychange", stopWhenHidden);
    return () => document.removeEventListener("visibilitychange", stopWhenHidden);
  }, []);


  function normalizedPhone(value: string) {
    const digits = value.replace(/\D/g, "");
    if (digits.length === 10) return digits;
    if (digits.length === 12 && digits.startsWith("91")) return digits.slice(2);
    return "";
  }
  async function checkPartnerPhone() {
    const mobile = normalizedPhone(phone);
    if (!mobile) { setError("Enter a valid 10-digit Indian mobile number."); return; }
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/auth/phone-lookup", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: mobile, accountType: "partner" }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not check mobile number.");
      setAuthStep(result.registered ? "login" : "register");
      setOtpSent(false); setOtp("");
      setError(result.registered ? "Welcome back. Verify your Partner login with WhatsApp OTP." : "This number is not registered. Create your QORZ Partner account.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not check mobile number."); }
    finally { setBusy(false); }
  }


  async function sendPartnerLoginOtp() {
    const mobile = normalizedPhone(phone);
    if (!mobile) { setError("Enter a valid 10-digit Indian mobile number."); return; }
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/whatsapp-otp/send", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: mobile })
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not send Partner WhatsApp OTP.");
      setOtpSent(true); setOtp("");
      setError("6-digit WhatsApp OTP sent. Enter it below to sign in.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not send Partner WhatsApp OTP."); }
    finally { setBusy(false); }
  }

  async function verifyPartnerLoginOtp() {
    const mobile = normalizedPhone(phone);
    if (!mobile || !/^\d{6}$/.test(otp.trim())) { setError("Enter your 6-digit WhatsApp OTP."); return; }
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/whatsapp-otp/verify", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: mobile, otp: otp.trim() })
      });
      const result = await response.json();
      if (!response.ok || !result.session) throw new Error(result.error || "Could not verify Partner WhatsApp OTP.");
      const { error: sessionError } = await supabase.auth.setSession(result.session);
      if (sessionError) throw sessionError;
      setOtp(""); setOtpSent(false); setError("");
    } catch (e) { setError(e instanceof Error ? e.message : "Partner WhatsApp verification failed."); }
    finally { setBusy(false); }
  }

  async function registerPartnerAccount() {
    if (!normalizedPhone(phone)) { setError("Enter a valid 10-digit Indian mobile number."); return; }
    setRegistrationPending(true);
    setOtp("");
    setOtpSent(false);
    setError("Create your Partner account using WhatsApp OTP. Other details can be added later.");
    await sendPartnerRegistrationOtp();
  }
  async function sendPartnerRegistrationOtp() {
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/whatsapp-otp/send", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: normalizedPhone(phone) }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not send WhatsApp OTP.");
      setOtpSent(true);
      setError("6-digit WhatsApp OTP sent. Enter it below to verify your mobile number.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not send WhatsApp OTP."); }
    finally { setBusy(false); }
  }
  async function verifyPartnerRegistrationOtp() {
    if (!registrationUserId) return;
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/whatsapp-otp/verify", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: normalizedPhone(phone), otp: otp.trim() }) });
      const result = await response.json();
      if (!response.ok || !result.session) throw new Error(result.error || "Could not verify WhatsApp OTP.");
      const { error: sessionError } = await supabase.auth.setSession(result.session);
      if (sessionError) throw sessionError;
      setRegistrationPending(false);
      setOtp(""); setOtpSent(false);
      setError("Mobile number verified. Complete your Partner profile; QORZ Admin approval is required before trips.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not verify WhatsApp OTP."); }
    finally { setBusy(false); }
  }

  async function fillAddressFromGps() {
    if (!navigator.geolocation) { setError("Please turn on Location"); return; }
    setGpsAddressLoading(true); setError("");
    navigator.geolocation.getCurrentPosition(async position => {
      try {
        const response = await fetch(`https://photon.komoot.io/reverse?lat=${position.coords.latitude}&lon=${position.coords.longitude}&lang=en`);
        if (!response.ok) throw new Error("Could not look up your GPS address.");
        const data = await response.json();
        const properties = data.features?.[0]?.properties || {};
        const address = [properties.name, properties.street, properties.district, properties.city, properties.state].filter(Boolean).join(", ");
        if (!address) throw new Error("No readable address found for this GPS location.");
        setPresentAddress(address);
        if (properties.postcode) setAddressPincode(String(properties.postcode).replace(/\D/g, "").slice(0, 6));
      } catch (e) { setError(e instanceof Error ? e.message : "Could not read GPS address."); }
      finally { setGpsAddressLoading(false); }
    }, error => {
      setError(error.code === 1 ? "Allow location permission to fill your address." : "Could not get GPS location.");
      setGpsAddressLoading(false);
    }, { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 });
  }

  async function registerProfile() {
    if (!session?.user) return;
    if (!fullName.trim() || !licenseNumber.trim() || !dateOfBirth || !licenseName.trim() || !presentAddress.trim() || !/^\d{6}$/.test(addressPincode)) {
      setError("Complete your name, DOB, DL name/number, present address and 6-digit PIN code."); return;
    }
    const normalizePersonName = (value: string) => value.toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
    if (normalizePersonName(fullName) !== normalizePersonName(licenseName)) { setError("Partner name must match the name printed on the driving licence."); return; }
    if (!familyOne.trim() || !familyTwo.trim()) { setError("Enter two family emergency contact numbers."); return; }
    if ((!profilePhoto && !profile?.profile_photo_path) || (!licenseFront && !profile?.license_front_path) || (!licenseBack && !profile?.license_back_path)) {
      setError("Profile photo and both sides of your driving licence are required."); return;
    }
    if (driverType === "cab_driver" && (!vehicleNumber.trim() || (!rcDocument && !profile?.rc_document_path) || (!bankProof && !profile?.bank_proof_path))) {
      setError("Cab partners must add vehicle registration, RC/mParivahan proof and bank proof."); return;
    }
    const originalFiles = [profilePhoto, licenseFront, licenseBack, rcDocument, bankProof].filter((file): file is File => !!file);
    if (originalFiles.some(file => !file.type.startsWith("image/") && file.type !== "application/pdf")) {
      setError("Documents must be an image or PDF file."); return;
    }
    setBusy(true); setError("");
    const uploadedPaths: string[] = [];
    try {
      const compressedFiles = await Promise.all(originalFiles.map(compressPartnerImage));
      if (compressedFiles.some(file => file.size > 10 * 1024 * 1024)) {
        throw new Error("Each photo or document must be under 10 MB.");
      }
      let fileIndex = 0;
      const nextFile = (original: File | null) => original ? compressedFiles[fileIndex++] : null;
      const uploadProfilePhoto = nextFile(profilePhoto);
      const uploadLicenseFront = nextFile(licenseFront);
      const uploadLicenseBack = nextFile(licenseBack);
      const uploadRcDocument = nextFile(rcDocument);
      const uploadBankProof = nextFile(bankProof);
      const upload = async (file: File, label: string) => {
        const ext = file.name.split(".").pop()?.toLowerCase() || "jpg";
        const path = `${session.user.id}/${label}-${Date.now()}.${ext}`;
        const { error: uploadError } = await supabase.storage.from("partner-documents").upload(path, file, { upsert: true, contentType: file.type });
        if (uploadError) throw uploadError;
        uploadedPaths.push(path);
        return path;
      };
      const photoPath = uploadProfilePhoto ? await upload(uploadProfilePhoto, "profile") : profile?.profile_photo_path || null;
      const dlFrontPath = uploadLicenseFront ? await upload(uploadLicenseFront, "dl-front") : profile?.license_front_path || null;
      const dlBackPath = uploadLicenseBack ? await upload(uploadLicenseBack, "dl-back") : profile?.license_back_path || null;
      const rcPath = driverType === "cab_driver" ? (uploadRcDocument ? await upload(uploadRcDocument, "rc") : profile?.rc_document_path || null) : null;
      const bankPath = driverType === "cab_driver" ? (uploadBankProof ? await upload(uploadBankProof, "bank-proof") : profile?.bank_proof_path || null) : null;
      const familyContacts = [
        { label: "Family contact 1", phone: familyOne.replace(/\D/g, "").slice(-10) },
        { label: "Family contact 2", phone: familyTwo.replace(/\D/g, "").slice(-10) }
      ];
      if (familyContacts.some(item => !/^[6-9]\d{9}$/.test(item.phone))) throw new Error("Enter valid 10-digit Indian family contact numbers.");
      const { data, error: saveError } = await supabase.from("driver_profiles").upsert({
        user_id: session.user.id, driver_type: driverType, approval_status: "pending",
        full_name: fullName.trim(), phone: session.user.phone || normalizedPhone(phone),
        vehicle_type: driverType === "cab_driver" ? vehicleType : null,
        vehicle_number: driverType === "cab_driver" ? vehicleNumber.trim().toUpperCase() : null,
        gear_type: driverType === "spare_driver" ? gearType : null,
        license_number: licenseNumber.trim().toUpperCase(), date_of_birth: dateOfBirth,
        license_name: licenseName.trim(), license_classes: licenseClasses.split(",").map(x => x.trim()).filter(Boolean),
        present_address: presentAddress.trim(), address_pincode: addressPincode,
        family_contacts: familyContacts, profile_photo_path: photoPath,
        license_front_path: dlFrontPath, license_back_path: dlBackPath,
        rc_document_path: rcPath, bank_proof_path: bankPath,
        document_review: { status: "pending", submitted_at: new Date().toISOString() },
        is_online: false, is_active: true
      }, { onConflict: "user_id" }).select("*").single();
      if (saveError) throw saveError;
      setProfile(data as DriverProfile);
    } catch (e) {
      if (uploadedPaths.length) await supabase.storage.from("partner-documents").remove(uploadedPaths).catch(() => undefined);
      setError(e instanceof Error ? e.message : "Could not upload and submit your KYC. Please try again.");
    } finally { setBusy(false); }
  }
  function downloadPlatformInvoice(t: WalletTransaction) {
    const item = /subscription/i.test(t.transaction_type + " " + (t.description || "")) ? "Monthly Subscription" : "Lead Fee for Booking ID " + (t.reference_id || "N/A");
    const amount = Number(t.amount || 0).toLocaleString("en-IN", {minimumFractionDigits:2,maximumFractionDigits:2});
    const w = window.open("", "_blank"); if (!w) { setError("Allow pop-ups to download your invoice."); return; }
    w.document.write("<html><head><title>QORZ Platform Invoice</title><style>body{font:16px Arial;padding:32px;color:#222;max-width:760px;margin:auto}h1{color:#f47716}.row{padding:13px 0;border-bottom:1px solid #ddd}.note{background:#fff4ec;padding:16px;margin-top:24px}</style></head><body><h1>QORZ</h1><h2>Driver Subscription Invoice</h2><div class=\"row\">Seller: QORZ</div><div class=\"row\">Buyer: " + (profile?.full_name || "Driver Partner") + "</div><div class=\"row\">Invoice Date: " + new Date(t.created_at).toLocaleDateString("en-IN") + "</div><div class=\"row\">Item: " + item + "</div><div class=\"row\">Amount: ₹" + amount + " + GST</div><div class=\"row\">Status: " + t.payment_status + "</div><p class=\"note\">This is Platform Fee only. Trip Fare is NOT included.</p><button onclick=\"window.print()\">Download / Print Invoice</button></body></html>");
    w.document.close(); w.focus(); w.print();
  }
  async function updateStatus(b: Booking, status: string) {
    if (status === "accepted") await stopBookingAlert();
    setBusy(true); setError("");
    try {
      let updated: Booking | null = null;
      if (status === "driver_arrived") {
        const {data,error:e}=await supabase.rpc("qorz_partner_mark_arrived",{p_booking_id:b.id});
        if(e) throw e;
        updated=(Array.isArray(data)?data[0]:data) as Booking;
      } else if (status === "in_progress") {
        const entered=tripOtpInput;
        if (!entered) { setBusy(false); return; }
        if (!/^\d{4}$/.test(entered.trim())) throw new Error("Enter the customer 4-digit OTP.");
        const {data,error:e}=await supabase.rpc("qorz_partner_start_trip",{p_booking_id:b.id,p_otp:entered.trim()});
        if(e) throw e;
        updated=(Array.isArray(data)?data[0]:data) as Booking;
        setTripOtpInput("");
      } else {
        const patch:any={status};
        if(status==="cancelled") patch.booking_details={...(b.booking_details||{}),trip_finished_at:new Date().toISOString()};
        const {data,error:e}=await supabase.from("bookings").update(patch).eq("id",b.id).eq("assigned_driver_id",session.user.id).select("*").maybeSingle();
        if(e) throw e;
        updated=(data||{...b,status}) as Booking;
      }
      if(!updated) throw new Error("The booking status could not be updated.");
      setBookings(rows=>rows.map(row=>row.id===b.id?{...row,...updated}:row));
      if(["accepted","driver_arrived","in_progress"].includes(status)){
        setActiveTrip({...b,...updated});
        setIncomingBooking(null);
      }
      if(status==="cancelled"){
        setActiveTrip(null);setTripGpsPath([]);setTripEta(null);setTripDistance(null);
        await supabase.from("driver_profiles").update({is_online:true,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
        setProfile(current=>current?{...current,is_online:true}:current);
        await loadPartner();
      }
    } catch(e) { setError(e instanceof Error?e.message:"Could not update booking status."); }
    finally { setBusy(false); }
  }

  const distanceKm = (a:{lat:number;lng:number}, b:{lat:number;lng:number}) => {
    const rad=(n:number)=>n*Math.PI/180, dLat=rad(b.lat-a.lat), dLng=rad(b.lng-a.lng);
    const x=Math.sin(dLat/2)**2+Math.cos(rad(a.lat))*Math.cos(rad(b.lat))*Math.sin(dLng/2)**2;
    return 6371*2*Math.atan2(Math.sqrt(x),Math.sqrt(1-x));
  };
  const nearby = useMemo(() => {
    return nearbyBookings
      .filter((b:any) => Number.isFinite(Number(b.distance_km)))
      .map((b:any) => ({...b,distance_km:Number(b.distance_km)}))
      .sort((a:any,b:any) => a.distance_km-b.distance_km) as (Booking & {distance_km:number})[];
  }, [nearbyBookings]);

  async function toggleOnline() {
    if (!profile || !session?.user) return;
    if (!profile.is_active) {
      setError(profile.deactivation_reason ? `Your QORZ account is inactive: ${profile.deactivation_reason}. Contact QORZ support.` : "Your QORZ account is inactive. Contact QORZ support.");
      return;
    }
    setPresenceBusy(true);
    setError("");
    if (profile.is_online) {
      const {error:offlineError} = await supabase.from("driver_profiles")
        .update({is_online:false,last_seen_at:new Date().toISOString()})
        .eq("user_id",session.user.id);
      if (offlineError) setError(offlineError.message);
      else {
        setProfile({...profile,is_online:false});
        if (Capacitor.isNativePlatform()) {
          try { await PartnerBackground.stopOnline(); }
          catch { setError("You are offline, but Android could not stop the background bubble. Reopen the app."); }
        }
      }
      setPresenceBusy(false);
      return;
    }
    if (Capacitor.isNativePlatform()) {
      await refreshNativePermissions();
      const permissions = await PartnerBackground.status();
      if (!permissions.location || !permissions.backgroundLocation || !permissions.notifications || !permissions.batteryUnrestricted || !permissions.overlay || !permissions.fullScreenIntent) {
        setNativePermissions(permissions);
        setError("Complete all QORZ Partner background permissions before going online.");
        setPresenceBusy(false);
        return;
      }
    }
    if (wallet?.is_online_blocked || Number(wallet?.balance ?? 0) < -200) {
      setError("Wallet limit reached. Recharge before going online.");
      setPresenceBusy(false);
      return;
    }
    if (!navigator.geolocation) {
      setError("Please turn on Location");
      setPresenceBusy(false);
      return;
    }
    if (Capacitor.isNativePlatform()) {
      try {
        const permission = await Geolocation.checkPermissions();
        if (permission.location !== "granted" && permission.coarseLocation !== "granted") {
          setError("Please turn on Location");
          setPresenceBusy(false);
          return;
        }
      } catch {
        setError("Please turn on Location");
        setPresenceBusy(false);
        return;
      }
    }

    // Persist duty status first so the header toggle responds immediately.
    const {error:onlineError} = await supabase.from("driver_profiles")
      .update({is_online:true,last_seen_at:new Date().toISOString()})
      .eq("user_id",session.user.id);
    if (onlineError) {
      setError(onlineError.message);
      setPresenceBusy(false);
      return;
    }
    const onlineProfile = {...profile,is_online:true};
    setProfile(onlineProfile);

    if (Capacitor.isNativePlatform()) {
      try { await PartnerBackground.startOnline(); }
      catch (serviceError) {
        await supabase.from("driver_profiles").update({is_online:false,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
        setProfile({...onlineProfile,is_online:false});
        setError(serviceError instanceof Error ? "Could not start QORZ background service: "+serviceError.message : "Could not start QORZ background service.");
        setPresenceBusy(false);
        return;
      }
    }

    // The continuous 4-second tracker starts as soon as is_online is set.
    navigator.geolocation.getCurrentPosition(async position => {
      const lat = position.coords.latitude, lng = position.coords.longitude;
      const updatedAt = new Date().toISOString();
      const {error:locationError} = await supabase.from("driver_profiles").update({
        current_lat:lat,current_lng:lng,location_updated_at:updatedAt,last_seen_at:updatedAt
      }).eq("user_id",session.user.id);
      if (locationError) {
        await supabase.from("driver_profiles").update({is_online:false,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
        setProfile({...onlineProfile,is_online:false});
        if (Capacitor.isNativePlatform()) { try { await PartnerBackground.stopOnline(); } catch {} }
        setError(locationError.message);
        setPresenceBusy(false);
        return;
      }
      setDriverLocation({lat,lng});
      setProfile({...onlineProfile,current_lat:lat,current_lng:lng});
      await loadPartner();
      setPresenceBusy(false);
    }, async () => {
      await supabase.from("driver_profiles").update({is_online:false,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
      setProfile({...onlineProfile,is_online:false});
      if (Capacitor.isNativePlatform()) { try { await PartnerBackground.stopOnline(); } catch {} }
      setError("Please turn on Location");
      setPresenceBusy(false);
    }, {enableHighAccuracy:true,timeout:15000,maximumAge:0});
  }
  useEffect(() => {
    if(!activeTrip?.id) return;
    let alive=true;
    void supabase.from("trip_locations").select("lat,lng,recorded_at").eq("trip_id",activeTrip.id).order("recorded_at",{ascending:true}).then(({data})=>{
      if(alive&&data)setTripGpsPath((data as any[]).map(p=>({lat:Number(p.lat),lng:Number(p.lng),at:p.recorded_at})));
    });
    return()=>{alive=false;};
  },[activeTrip?.id]);
  useEffect(()=>{
    const onRouteMetrics=(event:MessageEvent)=>{
      if(event.origin!==window.location.origin||event.data?.type!=="QORZ_ROUTE_METRICS")return;
      if(Number.isFinite(Number(event.data.etaMinutes)))setTripEta(Math.max(1,Math.ceil(Number(event.data.etaMinutes))));
      if(Number.isFinite(Number(event.data.distanceKm)))setTripDistance(Number(event.data.distanceKm));
    };
    window.addEventListener("message",onRouteMetrics);
    return()=>window.removeEventListener("message",onRouteMetrics);
  },[]);
  useEffect(() => {
    if (!activeTrip || activeTrip.status !== "in_progress" || !session?.user?.id || !navigator.geolocation) return;
    let lastEtaFetch=0,lastSavedAt=0,saving=false;
    navigator.geolocation.getCurrentPosition(pos=>{const point={lat:pos.coords.latitude,lng:pos.coords.longitude,at:new Date().toISOString()};latestTripPosition.current=point;setDriverLocation({lat:point.lat,lng:point.lng});void supabase.from("trip_locations").insert({trip_id:activeTrip.id,driver_user_id:session.user.id,lat:point.lat,lng:point.lng,recorded_at:point.at,timestamp:point.at});},err=>setError(err.code===1?"Location permission is required during the trip.":err.message),{enableHighAccuracy:true,timeout:15000,maximumAge:0});
    const watchId=navigator.geolocation.watchPosition(pos=>{
      const point={lat:pos.coords.latitude,lng:pos.coords.longitude,at:new Date().toISOString()};
      latestTripPosition.current=point;setDriverLocation({lat:point.lat,lng:point.lng});
      setTripGpsPath(path=>path.length&&path[path.length-1].lat===point.lat&&path[path.length-1].lng===point.lng?path:[...path,point]);
    },err=>setError(err.code===1?"Location permission is required during the trip.":err.message),{enableHighAccuracy:true,maximumAge:1000,timeout:20000});
    const saveTimer=window.setInterval(async()=>{
      const point=latestTripPosition.current;
      if(!point||saving||Date.now()-lastSavedAt<4900)return;
      saving=true;lastSavedAt=Date.now();
      try{
        const {error:gpsError}=await supabase.from("trip_locations").insert({trip_id:activeTrip.id,driver_user_id:session.user.id,lat:point.lat,lng:point.lng,recorded_at:point.at,timestamp:point.at});
        if(gpsError)throw gpsError;
        const updatedDetails:any={...(activeTrip.booking_details||{}),driver_latitude:point.lat,driver_longitude:point.lng,driver_location_updated_at:point.at};
        if(Date.now()-lastEtaFetch>=15000){
          const targetLat=Number(updatedDetails.drop_lat??updatedDetails.dropoff_lat),targetLng=Number(updatedDetails.drop_lng??updatedDetails.dropoff_lng);
          if(Number.isFinite(targetLat)&&Number.isFinite(targetLng)){
            lastEtaFetch=Date.now();
            try{const response=await fetch("https://router.project-osrm.org/route/v1/driving/"+point.lng+","+point.lat+";"+targetLng+","+targetLat+"?overview=false");const json=await response.json();const route=json.routes?.[0];if(route){updatedDetails.driver_distance_km=Number((Number(route.distance)/1000).toFixed(1));updatedDetails.driver_eta_minutes=Math.max(1,Math.ceil(Number(route.duration)/60));}}catch{}
          }
        }
        const {error:updateError}=await supabase.from("bookings").update({booking_details:updatedDetails}).eq("id",activeTrip.id).eq("assigned_driver_id",session.user.id);
        if(updateError)throw updateError;
      }catch(e){setError(e instanceof Error?"Trip GPS: "+e.message:"Trip GPS point could not be saved.");}
      finally{saving=false;}
    },5000);
    return()=>{navigator.geolocation.clearWatch(watchId);window.clearInterval(saveTimer);latestTripPosition.current=null;};
  },[activeTrip?.id,activeTrip?.status,session?.user?.id]);
  useEffect(() => {
    if (!profile?.is_online || !session?.user?.id || !navigator.geolocation) return;
    let saving = false;
    const saveCurrentLocation = () => {
      if (saving) return;
      saving = true;
      navigator.geolocation.getCurrentPosition(async position => {
        const lat = position.coords.latitude, lng = position.coords.longitude;
        const updatedAt = new Date().toISOString();
        setDriverLocation({lat,lng});
        try {
          const {error: locationError} = await supabase.from("driver_profiles").update({
            current_lat: lat, current_lng: lng, location_updated_at: updatedAt, last_seen_at: updatedAt
          }).eq("user_id", session.user.id);
          if (locationError) setError(locationError.message);
        } finally { saving = false; }
      }, error => {
        saving = false;
        setError(error.code === 1 ? "Please turn on Location" : "GPS signal unavailable. Please check Location.");
      }, {enableHighAccuracy:true, maximumAge:0, timeout:12000});
    };
    saveCurrentLocation();
    const timer = window.setInterval(saveCurrentLocation, 4000);
    return () => window.clearInterval(timer);
  }, [profile?.is_online, session?.user?.id]);
  useEffect(() => {
    if (!profile?.is_online) return;
    const handleOffline = () => setError("Internet connection lost. New bookings may not arrive until the network reconnects.");
    const handleOnline = () => { setError(""); void loadPartner(); };
    window.addEventListener("offline", handleOffline);
    window.addEventListener("online", handleOnline);
    if (typeof navigator !== "undefined" && !navigator.onLine) handleOffline();
    return () => {
      window.removeEventListener("offline", handleOffline);
      window.removeEventListener("online", handleOnline);
    };
  }, [profile?.is_online, loadPartner]);
  useEffect(()=>{if(!profile?.is_online)return;const channel=supabase.channel("qorz-driver-open-bookings").on("postgres_changes",{event:"*",schema:"public",table:"bookings"},()=>{void loadPartner();}).subscribe();return()=>{void supabase.removeChannel(channel);};},[profile?.is_online,loadPartner]);
  useEffect(()=>{if(!profile?.is_online)return;const timer=window.setInterval(()=>void loadPartner(),10000);return()=>window.clearInterval(timer);},[profile?.is_online,loadPartner]);
  useEffect(() => {
    if (!profile?.is_online || !nearbyBookings.length) return;
    const fresh = nearbyBookings.find(b => !seenBookingAlerts.current.has(b.id));
    if (!fresh) return;
    seenBookingAlerts.current.add(fresh.id);
    setUnreadNotificationCount(count => count + 1);
    setIncomingBooking(fresh);
   
    const details=fresh.booking_details||{};
    if (Capacitor.isNativePlatform()) {
      void showPartnerNativeBooking(fresh);
    }
  }, [nearbyBookings, profile?.is_online]);

  async function showPartnerNativeBooking(b:Booking) {
    if (!Capacitor.isNativePlatform()) return;
    const details=b.booking_details||{};
    try { await PartnerBackground.showBooking({bookingId:b.id,title:"New QORZ Booking",pickup:b.pickup,drop:b.dropoff||"—",fare:String(b.estimated_fare||0),km:String(details.distance_km||details.distance||"—"),tone:ringtoneChoice,volume:toneVolume/100,vibration:vibrationEnabled}); } catch {}
  }
  async function stopBookingAlert() {
    stopTone();
    stopVibration();
    if (Capacitor.isNativePlatform()) { try { await PartnerBackground.stopBookingAlert(); } catch {} }
  }
  async function rejectIncomingBooking() {
    const rejectedId = incomingBooking?.id;
    stopTone(); stopVibration();
    if (Capacitor.isNativePlatform()) { try { await PartnerBackground.stopBookingAlert(); } catch {} }
    await stopBookingAlert();
    if (rejectedId) {
      seenBookingAlerts.current.add(rejectedId);
      try {
        const { error: declineError } = await supabase.rpc("qorz_partner_decline_booking", { p_booking_id: rejectedId });
        if (declineError) throw declineError;
        setNearbyBookings(rows => rows.filter(row => row.id !== rejectedId));
      } catch (e) {
        setError(e instanceof Error ? e.message : "Could not reject this booking.");
      }
    }
    setIncomingBooking(current => current?.id === rejectedId ? null : current);
  }
  async function acceptNearbyBooking(b:Booking){
    stopTone(); stopVibration();
    if (Capacitor.isNativePlatform()) { try { await PartnerBackground.stopBookingAlert(); } catch {} }
    if(!profile?.is_online||!driverLocation){setError("Go online and enable GPS before accepting.");return;}
    setBusy(true);setError("");
    try {
      await stopBookingAlert();
      const {data,error:e}=await supabase.rpc("qorz_partner_accept_booking",{p_booking_id:b.id});
      if(e) throw e;
      const accepted=(Array.isArray(data)?data[0]:data) as Booking | null;
      if(!accepted) throw new Error("This booking was just accepted by another partner.");
      setNearbyBookings(rows=>rows.filter(row=>row.id!==b.id));
      setIncomingBooking(null);
      setTripOtpInput("");
      setActiveTrip({...b,...accepted,status:"accepted",booking_details:accepted.booking_details||b.booking_details});
      await loadPartner();
    } catch(e) { const message = e && typeof e === "object" && "message" in e ? String((e as {message?:unknown}).message || "") : ""; setError(message || (e instanceof Error ? e.message : "Could not accept this booking.")); }
    finally { setBusy(false); }
  }

  useEffect(() => {
    const details=activeTrip?.booking_details||{};
    const pLat=Number(details.pickup_lat),pLng=Number(details.pickup_lng),dLat=Number(details.drop_lat??details.dropoff_lat),dLng=Number(details.drop_lng??details.dropoff_lng);
    partnerMapRef.current?.contentWindow?.postMessage({type:"QORZ_MAP_UPDATE",driver:driverLocation,pickup:details.pickup_lat!=null?{lat:pLat,lng:pLng}:null,drop:(details.drop_lat!=null||details.dropoff_lat!=null)?{lat:dLat,lng:dLng}:null,route:tripGpsPath.map(x=>[x.lng,x.lat])},window.location.origin);
  },[driverLocation?.lat,driverLocation?.lng,activeTrip?.id,activeTrip?.status,tripGpsPath.length]);
  useEffect(() => {
    if (!activeTrip || !driverLocation) return;
    const details=activeTrip.booking_details||{};
    const lat=Number(details.drop_lat??details.dropoff_lat),lng=Number(details.drop_lng??details.dropoff_lng);
    if(!Number.isFinite(lat)||!Number.isFinite(lng)) return;
    const controller=new AbortController();
    fetch(`https://router.project-osrm.org/route/v1/driving/${driverLocation.lng},${driverLocation.lat};${lng},${lat}?overview=false`,{signal:controller.signal}).then(r=>r.json()).then(j=>{const route=j.routes?.[0];if(route){setTripDistance(Number(route.distance)/1000);setTripEta(Math.max(1,Math.ceil(Number(route.duration)/60)));}}).catch(()=>{});
    return()=>controller.abort();
  },[activeTrip?.id,driverLocation?.lat,driverLocation?.lng]);
  async function finishActiveTrip(b: Booking) {
    stopTone(); stopVibration();
    if(!session?.user?.id||busy)return;
    setBusy(true);setError("");
    try{
      const lastPoint=latestTripPosition.current;
      if(lastPoint) await supabase.from("trip_locations").insert({trip_id:b.id,driver_user_id:session.user.id,lat:lastPoint.lat,lng:lastPoint.lng,recorded_at:lastPoint.at,timestamp:lastPoint.at});
      const {data:points,error:pointsError}=await supabase.from("trip_locations").select("lat,lng,recorded_at").eq("trip_id",b.id).order("recorded_at",{ascending:true});
      if(pointsError)throw pointsError;
      const gps=(points||[]) as {lat:number;lng:number;recorded_at:string}[];
      if(gps.length<2)throw new Error("Actual-distance billing needs at least two GPS points. Keep location enabled and continue the trip for a few seconds.");
      let actualKm=0;
      for(let i=1;i<gps.length;i++)actualKm+=distanceKm({lat:Number(gps[i-1].lat),lng:Number(gps[i-1].lng)},{lat:Number(gps[i].lat),lng:Number(gps[i].lng)});
      actualKm=Number(actualKm.toFixed(2));
      const d=b.booking_details||{};
      const estimatedKm=Number(d.distance_km??d.distance??0);
      const vehicle=String(b.vehicle_type||"").toLowerCase();
      const service=String(d.service||b.service_type||"cab").toLowerCase();
      const area=String(d.area||b.service_type||"city").toLowerCase();
      let rate=0;
      let baseFare=Math.round(Number(b.estimated_fare||0));
      let estimatedFareDistance=estimatedKm;
      let billableKm=actualKm;
      if(service==="cab"&&area.includes("outstation")){
        const rates:Record<string,{rate:number;bata:number}>={hatchback:{rate:15,bata:300},sedan:{rate:16,bata:350},ertiga:{rate:18,bata:400},mpv:{rate:18,bata:400},crysta:{rate:25,bata:500},suv:{rate:25,bata:500}};
        const item=Object.entries(rates).find(([key])=>vehicle.includes(key))?.[1]||{rate:16,bata:350};
        rate=item.rate;baseFare=Math.round(Number(b.estimated_fare||0)-estimatedKm*rate);
      }else if(service==="cab"){
        const ac=String(d.ac_preference||"").toLowerCase()==="ac";
        const nightDate=new Date(b.scheduled_at||b.created_at);
        const night=Number.isFinite(nightDate.getTime())&&(vehicle.includes("auto")?(nightDate.getHours()>=22||nightDate.getHours()<5):(nightDate.getHours()>=23||nightDate.getHours()<5));
        if(vehicle.includes("auto")){rate=night?27:18;baseFare=Math.round(Number(b.estimated_fare||0)-estimatedKm*rate);}
        else{
          const cityRates:Record<string,{min:number;day:number;ac:number}>={hatchback:{min:105,day:18,ac:22},sedan:{min:119,day:20,ac:24},ertiga:{min:159,day:22,ac:25},mpv:{min:159,day:22,ac:25},crysta:{min:179,day:26,ac:28},suv:{min:179,day:26,ac:28}};
          const item=Object.entries(cityRates).find(([key])=>vehicle.includes(key))?.[1]||{min:119,day:20,ac:24};
          rate=ac?item.ac:item.day;baseFare=Math.round(Number(b.estimated_fare||0)-estimatedKm*rate);
        }
      }else if(service==="driver"&&area.includes("outstation")&&String(d.trip_type||"").toLowerCase()==="one-way"){
        rate=2;baseFare=1000-estimatedKm*rate;
      }else if(service==="rental"&&area.includes("outstation")){
        const rates:Record<string,{rate:number;bata:number}>={hatchback:{rate:12,bata:300},sedan:{rate:13,bata:350},ertiga:{rate:16,bata:400},mpv:{rate:16,bata:400},crysta:{rate:20,bata:500},suv:{rate:20,bata:500}};
        const item=Object.entries(rates).find(([key])=>vehicle.includes(key))?.[1]||{rate:13,bata:350};
        rate=item.rate;estimatedFareDistance=Math.max(estimatedKm*2,Number(d.days||1)*300);billableKm=Math.max(actualKm,Number(d.days||1)*300);baseFare=Math.round(Number(b.estimated_fare||0)-estimatedFareDistance*rate);
      }else if(service==="rental"&&area.includes("city")){
        rate=Number(d.rental_extra_km_charge||0);billableKm=Math.max(0,actualKm-Number(d.rental_included_km||0));baseFare=Math.round(Number(b.estimated_fare||0));
      }else{
        rate=0;baseFare=Number(b.estimated_fare||0);
      }
      if(!Number.isFinite(baseFare))baseFare=0;
      const kmFare=Math.round(billableKm*rate);
      const arrived=Date.parse(String(d.driver_arrived_at||""));
      const started=Date.parse(String(d.trip_started_at||""));
      const waitingMinutes=Number.isFinite(arrived)&&Number.isFinite(started)?Math.max(0,Math.ceil((started-arrived)/60000)-5):0;
      const waitingFare=Number((waitingMinutes*1.5).toFixed(2));
      const totalFare=Number((baseFare+kmFare+waitingFare).toFixed(2));
      const deviated=estimatedKm>0&&actualKm>estimatedKm*1.2;
      const finishedAt=new Date().toISOString();
      const finalDetails={...d,estimated_km_at_booking:estimatedKm,actual_travelled_km:actualKm,billable_km:billableKm,base_fare:baseFare,per_km_rate:rate,km_fare:kmFare,waiting_minutes:waitingMinutes,waiting_charge:waitingFare,total_fare:totalFare,payment_mode:d.payment_mode||"Cash",route_deviated:deviated,trip_finished_at:finishedAt,gps_points_count:gps.length};
      const {error:updateError}=await supabase.from("bookings").update({status:"completed",payment_amount:totalFare,final_fare:totalFare,distance_km:actualKm,payment_method:finalDetails.payment_mode,payment_status:"pending",booking_details:finalDetails}).eq("id",b.id).eq("assigned_driver_id",session.user.id);
      if(updateError)throw updateError;
      setBookings(rows=>rows.map(row=>row.id===b.id?{...row,status:"completed",payment_amount:totalFare,final_fare:totalFare,distance_km:actualKm,booking_details:finalDetails}:row));
      setActiveTrip(null);setTripGpsPath([]);setTripEta(null);setTripDistance(null);
      await supabase.from("driver_profiles").update({is_online:true,last_seen_at:finishedAt}).eq("user_id",session.user.id);
      setProfile(current=>current?{...current,is_online:true}:current);
      const doc=new jsPDF({unit:"mm",format:"a4"});
      try{const logo=new Image();logo.crossOrigin="anonymous";logo.src="/qorz_main_logo.png";await new Promise<void>((resolve,reject)=>{logo.onload=()=>resolve();logo.onerror=()=>reject(new Error("logo"));});doc.addImage(logo,"PNG",16,8,30,13);}catch{doc.setTextColor(238,105,14);doc.setFont("helvetica","bold");doc.setFontSize(25);doc.text("QORZ",16,20);}
      doc.setTextColor(40,40,40);doc.setFontSize(16);doc.text("Trip Bill",16,31);doc.setFont("helvetica","normal");doc.setFontSize(10);
      const billRows=["Booking ID: "+b.booking_code,"Date: "+new Date(finishedAt).toLocaleString("en-IN"),"Pickup: "+b.pickup,"Drop: "+(b.dropoff||"—"),"Estimated KM: "+estimatedKm.toFixed(2)+" km","Actual Travelled KM: "+actualKm.toFixed(2)+" km","Base Fare: ₹"+baseFare,"Billable distance: "+billableKm.toFixed(2)+" km × ₹"+rate+" = ₹"+kmFare,"Waiting: "+waitingMinutes+" min × ₹1.50 = ₹"+waitingFare,"Payment mode: "+String(finalDetails.payment_mode)];
      let y=42;for(const row of billRows){const lines=doc.splitTextToSize(row,178);doc.text(lines,16,y);y+=lines.length*6+2;}
      y+=4;doc.setFont("helvetica","bold");doc.setFontSize(15);doc.setTextColor(230,91,22);doc.text("TOTAL: INR "+totalFare,16,y);
      y+=12;doc.setFontSize(10);doc.setTextColor(45,45,45);doc.text("Actual travelled route (GPS trace)",16,y);y+=5;
      if(gps.length>1){const xs=gps.map(p=>Number(p.lng)),ys=gps.map(p=>Number(p.lat));const minX=Math.min(...xs),maxX=Math.max(...xs),minY=Math.min(...ys),maxY=Math.max(...ys);const pts=gps.map(p=>({x:18+(Number(p.lng)-minX)/Math.max(.00001,maxX-minX)*174,y:y+28-(Number(p.lat)-minY)/Math.max(.00001,maxY-minY)*26}));doc.setDrawColor(244,107,0);doc.setLineWidth(1.3);for(let i=1;i<pts.length;i++)doc.line(pts[i-1].x,pts[i-1].y,pts[i].x,pts[i].y);doc.setFillColor(229,57,53);doc.circle(pts[0].x,pts[0].y,1.8,"F");doc.setFillColor(46,157,87);doc.circle(pts[pts.length-1].x,pts[pts.length-1].y,1.8,"F");}
      else{doc.setFontSize(9);doc.text("No GPS route points were recorded for this trip.",16,y+8);}
      doc.setFontSize(8);doc.setTextColor(130,130,130);doc.text("QORZ · Your city. Your ride. Your time.",16,285);
      const fileName="QORZ-Bill-"+b.booking_code+".pdf";const blob=doc.output("blob");doc.save(fileName);
      if(deviated){
        const {error:alertError}=await supabase.rpc("qorz_report_route_deviation",{p_booking_id:b.id,p_actual_km:actualKm,p_estimated_km:estimatedKm});
        setError(alertError?"Route deviated. Bill saved; Admin alert could not be queued: "+alertError.message:"Route deviated by more than 20%. Bill generated and Admin alerted.");
      }
      setCustomerRatingState(null);
      setCustomerRatingError("");
      setCustomerRatingStars(5);
      setCustomerRatingComment("");
      setCompletedBill({booking:b,details:finalDetails});
    }catch(e){setError(e instanceof Error?e.message:"Could not complete trip and generate bill.");}
    finally{setBusy(false);}
  }
  async function cancelActiveTrip(b:Booking){
    const reason=window.prompt("Enter reason for cancelling this trip:");
    if(!reason?.trim())return;
    setBusy(true);setError("");
    const details={...(b.booking_details||{}),cancellation_reason:reason.trim(),cancelled_by:"driver",trip_finished_at:new Date().toISOString()};
    const {error:e}=await supabase.from("bookings").update({status:"cancelled",booking_details:details}).eq("id",b.id).eq("assigned_driver_id",session.user.id);
    if(e)setError(e.message);else{
      setActiveTrip(null);setTripGpsPath([]);setBookings(rows=>rows.map(row=>row.id===b.id?{...row,status:"cancelled",booking_details:details}:row));
      await supabase.from("driver_profiles").update({is_online:true,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
      setProfile(current=>current?{...current,is_online:true}:current);await loadPartner();
    }
    setBusy(false);
  }

  if (!authReady) return <main className="partner-auth"><p>Loading QORZ Partner…</p></main>;
  if (isNativePartner && !allNativePermissionsReady) {
    const steps = [
      {id:"location",title:"1. Location — Allow all the time",detail:"First allow precise location. Then choose Allow all the time in Android app permissions (if Android asks separately).",ok:!!nativePermissions?.location && !!nativePermissions?.backgroundLocation},
      {id:"notifications",title:"2. Notifications — Allow",detail:"Allow notifications so booking alerts can reach you.",ok:!!nativePermissions?.notifications},
      {id:"battery",title:"3. Battery — Unrestricted",detail:"Set battery usage to Unrestricted / Don't optimize so ride alerts can continue in the background.",ok:!!nativePermissions?.batteryUnrestricted},
      {id:"overlay",title:"4. Display over other apps — Allow",detail:"Allow QORZ Partner to display its draggable floating bubble.",ok:!!nativePermissions?.overlay},
      {id:"fullscreen",title:"5. Full-screen alerts — Allow",detail:"Allow full-screen alerts if Android offers this setting (Android 14+).",ok:!!nativePermissions?.fullScreenIntent}
    ];
    return <main className="partner-auth partner-permission-setup" style={{minHeight:"100dvh",padding:"12px 12px",boxSizing:"border-box",display:"grid",placeItems:"center"}}>
      <section className="partner-card partner-permission-card" style={{width:"100%",maxWidth:520,boxSizing:"border-box"}}>
        <img className="partner-logo" src="/qorz_main_logo.png" alt="QORZ"/><span className="partner-eyebrow">QORZ PARTNER SETUP</span>
        <h1>Welcome to QORZ Partner</h1><p>Allow these permissions to receive booking alerts while you are online. Complete each step before opening the Partner home screen.</p>
        {steps.map(step=><div className="partner-permission-step" key={step.id} style={{padding:"9px 0",borderBottom:"1px solid #eee"}}>
          <div style={{display:"flex",justifyContent:"space-between",gap:12,alignItems:"center"}}><b>{step.title}</b><span style={{fontWeight:700,color:step.ok?"#16834a":"#b65b18"}}>{step.ok?"Allowed":"Required"}</span></div>
          <p style={{margin:"5px 0",fontSize:13}}>{step.detail}</p>
          {!step.ok&&<button className="partner-primary partner-permission-action" style={{width:"100%"}} disabled={nativePermissionLoading || !nativePermissions} onClick={()=>void requestPartnerPermission(step.id)}>{nativePermissionLoading?"Opening settings…":step.id==="location"?"Allow location":step.id==="notifications"?"Allow notifications":step.id==="battery"?"Open battery settings":step.id==="overlay"?"Allow floating bubble":"Allow full-screen alerts"}</button>}
        </div>)}
        <div className="partner-permission-note" style={{marginTop:10,padding:10,borderRadius:14,background:"#fff4ec"}}>
          <b>Samsung phones — important</b><p style={{fontSize:14,margin:"6px 0 10px"}}>Settings → Battery → Background usage limits → Never sleeping apps → Add QORZ Partner.</p>
          <button className="partner-outline partner-permission-action" style={{width:"100%"}} onClick={()=>void requestPartnerPermission("app")}>Open QORZ Partner app settings</button>
        </div>
        <button className="partner-primary partner-permission-continue" style={{width:"100%",marginTop:10}} disabled={!allNativePermissionsReady} onClick={()=>void refreshNativePermissions()}>Check permissions and continue</button>
        <p className="partner-hint">Return to QORZ Partner after each Android Settings change; this screen updates automatically.</p>
      </section>
    </main>;
  }
  if (!session) return <main className="partner-auth"><section className="partner-card"><img className="partner-logo" src="/qorz_main_logo.png" alt="QORZ"/><span className="partner-eyebrow">QORZ DRIVER & PARTNER APP</span>
      {registrationPending ? <>
        <h1>Verify WhatsApp Number</h1><p>Your Partner account has been created. Verify your registered mobile number using WhatsApp OTP.</p>
        <button className="partner-primary" disabled={busy || !normalizedPhone(phone)} onClick={() => void sendPartnerRegistrationOtp()}>{busy ? "Sending…" : otpSent ? "Resend WhatsApp OTP" : "Send WhatsApp OTP"}</button>{otpSent && <><label>6-digit WhatsApp OTP</label><input value={otp} onChange={e => setOtp(e.target.value.replace(/\D/g, "").slice(0, 6))} inputMode="numeric" maxLength={6} placeholder="Enter OTP"/><button className="partner-primary" disabled={busy || !/^\d{6}$/.test(otp)} onClick={() => void verifyPartnerRegistrationOtp()}>{busy ? "Verifying…" : "Verify OTP"}</button></>}
        <p className="partner-hint">After WhatsApp verification, complete your Partner profile. Your account still requires QORZ Admin approval before trips.</p>
      </> : <>
        <h1>{authStep === "phone" ? "Partner Login" : authStep === "login" ? "Verify WhatsApp" : "Create Partner Account"}</h1>
        <label>Mobile number</label><div className="partner-phone-row"><span>+91</span><input value={phone} onChange={e => { setPhone(e.target.value.replace(/\D/g, "").slice(0, 10)); setError(""); }} placeholder="10-digit mobile number" inputMode="numeric" autoComplete="tel-national" maxLength={10}/></div>
        
        {authStep === "login" && <><p>Verify your registered Partner mobile number with WhatsApp OTP.</p><button className="partner-primary" disabled={busy || !normalizedPhone(phone)} onClick={() => void sendPartnerLoginOtp()}>{busy ? "Sending…" : otpSent ? "Resend WhatsApp OTP" : "Send WhatsApp OTP"}</button>{otpSent && <><label>6-digit WhatsApp OTP</label><input value={otp} onChange={e => setOtp(e.target.value.replace(/\D/g, "").slice(0, 6))} inputMode="numeric" maxLength={6} placeholder="Enter OTP"/><button className="partner-primary" disabled={busy || !/^\d{6}$/.test(otp)} onClick={() => void verifyPartnerLoginOtp()}>{busy ? "Verifying…" : "Verify & Login"}</button></>}</>}
        {authStep === "register" && <>
          <p>Create your QORZ Partner account with your WhatsApp number. Name, email, vehicle number, driving licence and documents can all be added later.</p>
          <button className="partner-primary" disabled={busy || !normalizedPhone(phone)} onClick={() => void registerPartnerAccount()}>{busy ? "Sending OTP…" : "Create Account with WhatsApp OTP"}</button>
        </>}
        {authStep === "login" && <button className="partner-link" type="button" onClick={() => { setAuthStep("register"); setError(""); }}>New partner? Create an account</button>}{authStep === "register" && <button className="partner-link" onClick={() => { setAuthStep("login"); setPassword(""); setConfirmPassword(""); setError(""); }}>Back to login</button>}
      </>}
      {error && <p className="partner-error">{error}</p>}</section></main>;

  const partnerKycIncomplete = !!profile && (!profile.profile_photo_path || !profile.license_front_path || !profile.license_back_path || (profile.driver_type === "cab_driver" && (!profile.rc_document_path || !profile.bank_proof_path)));
  if (!profile) return <main className="partner-auth"><section className="partner-card partner-form"><img className="partner-logo" src="/qorz_main_logo.png" alt="QORZ"/><span className="partner-eyebrow">PARTNER KYC REGISTRATION</span><h1>Complete your profile</h1><p>Submit your details and documents. QORZ Admin will review your application before activation.</p>
    <label>Partner type</label><div className="partner-choice"><button className={driverType === "cab_driver" ? "active" : ""} onClick={() => setDriverType("cab_driver")}>🚕 Cab Driver</button><button className={driverType === "spare_driver" ? "active" : ""} onClick={() => setDriverType("spare_driver")}>🧑‍✈️ Spare Driver</button></div>
    <label>Full name (as per driving licence)</label><input value={fullName} onChange={e => setFullName(e.target.value)} placeholder="Full legal name" autoComplete="name"/>
    <label>Date of birth</label><input type="date" value={dateOfBirth} onChange={e => setDateOfBirth(e.target.value)}/>
    <label>Name printed on driving licence</label><input value={licenseName} onChange={e => setLicenseName(e.target.value)} placeholder="Exact name on DL"/>
    <label>Driving licence number</label><input value={licenseNumber} onChange={e => setLicenseNumber(e.target.value.toUpperCase())} placeholder="DL number"/>
    <label>Driving licence classes (comma separated)</label><input value={licenseClasses} onChange={e => setLicenseClasses(e.target.value)} placeholder="LMV, MCWG"/>
    <label>Profile photo (camera or gallery)</label><input type="file" accept="image/*" capture="user" onChange={e => setProfilePhoto(e.target.files?.[0] || null)}/>
    <label>Driving licence front (photo/PDF)</label><input type="file" accept="image/*,application/pdf" capture="environment" onChange={e => setLicenseFront(e.target.files?.[0] || null)}/>
    <label>Driving licence back (photo/PDF)</label><input type="file" accept="image/*,application/pdf" capture="environment" onChange={e => setLicenseBack(e.target.files?.[0] || null)}/>
    <label>Present address</label><button type="button" className="partner-link" disabled={gpsAddressLoading} onClick={() => void fillAddressFromGps()}>{gpsAddressLoading ? "Reading GPS…" : "Use current GPS location"}</button><textarea value={presentAddress} onChange={e => setPresentAddress(e.target.value)} placeholder="House, street, area, city"/>
    <label>PIN code</label><input inputMode="numeric" maxLength={6} value={addressPincode} onChange={e => setAddressPincode(e.target.value.replace(/\D/g, "").slice(0,6))} placeholder="6-digit PIN code"/>
    <label>Family emergency contact 1</label><input inputMode="tel" value={familyOne} onChange={e => setFamilyOne(e.target.value)} placeholder="10-digit mobile number"/>
    <label>Family emergency contact 2</label><input inputMode="tel" value={familyTwo} onChange={e => setFamilyTwo(e.target.value)} placeholder="10-digit mobile number"/>
    {driverType === "cab_driver" && <><label>Vehicle type</label><select value={vehicleType} onChange={e => setVehicleType(e.target.value)}><option>Auto</option><option>Hatchback</option><option>Sedan</option><option>Ertiga</option><option>Innova</option></select><label>Vehicle registration number</label><input value={vehicleNumber} onChange={e => setVehicleNumber(e.target.value.toUpperCase())} placeholder="KA 01 AB 1234"/><label>RC / mParivahan proof</label><input type="file" accept="image/*,application/pdf" capture="environment" onChange={e => setRcDocument(e.target.files?.[0] || null)}/><label>Bank passbook / cancelled cheque</label><input type="file" accept="image/*,application/pdf" capture="environment" onChange={e => setBankProof(e.target.files?.[0] || null)}/></>}
    {driverType === "spare_driver" && <><label>Gear type</label><select value={gearType} onChange={e => setGearType(e.target.value)}><option>Manual</option><option>Automatic</option></select></>}
    <p className="partner-hint">Police verification and medical fitness documents can be added later. Your profile starts pending and offline.</p>
    <button className="partner-primary" disabled={busy} onClick={() => void registerProfile()}>{busy ? "Uploading & submitting…" : "Submit KYC for approval"}</button>{error && <p className="partner-error">{error}</p>}<button className="partner-link" onClick={() => void supabase.auth.signOut()}>Sign out</button></section></main>;

  if (profile.approval_status !== "approved") return <main className="partner-auth"><section className="partner-card"><div className="partner-logo"><ShieldCheck/></div><span className="partner-eyebrow">QORZ PARTNER VERIFICATION</span><h1>Approval pending</h1><p>Your {profile.driver_type === "cab_driver" ? "Cab Driver" : "Spare Driver"} profile has been submitted. You can start receiving trips after QORZ Admin approves your account.</p><div className="partner-pending">Status: {profile.approval_status}</div><button className="partner-primary" onClick={() => void loadPartner()}><RefreshCw size={17}/> Check approval</button><button className="partner-link" onClick={() => void supabase.auth.signOut()}>Sign out</button>{error && <p className="partner-error">{error}</p>}</section></main>;

  const active = bookings.filter(b => !["completed","cancelled"].includes(b.status));
  const history = bookings.filter(b => ["completed","cancelled"].includes(b.status));
  const completed = bookings.filter(b => b.status === "completed");
  const completedFare = completed.reduce((s,b)=>s+Number(b.final_fare??b.payment_amount??b.booking_details?.total_fare??b.estimated_fare??0),0);
  const today = new Date();
  const monthFare = completed.filter(b=>{const d=new Date(b.created_at);return d.getMonth()===today.getMonth()&&d.getFullYear()===today.getFullYear();}).reduce((s,b)=>s+Number(b.estimated_fare||0),0);
  const visibleTrips = tripFilter==="active"?active:tripFilter==="completed"?history:bookings;
  const walletAmount = Number(wallet?.balance||0);
  const activeMapDetails = active[0]?.booking_details || {};
  const mapParams = new URLSearchParams();
  if (driverLocation) { mapParams.set("lat", String(driverLocation.lat)); mapParams.set("lng", String(driverLocation.lng)); }
  const activePickupLatitude = Number(activeMapDetails.pickup_lat), activePickupLongitude = Number(activeMapDetails.pickup_lng);
  const dropLat = Number(activeMapDetails.drop_lat ?? activeMapDetails.dropoff_lat), dropLng = Number(activeMapDetails.drop_lng ?? activeMapDetails.dropoff_lng);
  if (Number.isFinite(activePickupLatitude) && Number.isFinite(activePickupLongitude) && activeMapDetails.pickup_lat != null) { mapParams.set("pickupLat", String(activePickupLatitude)); mapParams.set("pickupLng", String(activePickupLongitude)); }
  if (Number.isFinite(dropLat) && Number.isFinite(dropLng) && (activeMapDetails.drop_lat != null || activeMapDetails.dropoff_lat != null)) { mapParams.set("dropLat", String(dropLat)); mapParams.set("dropLng", String(dropLng)); }
  const mapSrc = "/partner-map.html";
  const sendPartnerMapState = () => partnerMapRef.current?.contentWindow?.postMessage({type:"QORZ_MAP_UPDATE",driver:driverLocation,pickup:activeMapDetails.pickup_lat!=null?{lat:activePickupLatitude,lng:activePickupLongitude}:null,drop:(activeMapDetails.drop_lat!=null||activeMapDetails.dropoff_lat!=null)?{lat:dropLat,lng:dropLng}:null},window.location.origin);
  function locateMe() {
    if (!navigator.geolocation) { setError("GPS is not available on this device."); return; }
    navigator.geolocation.getCurrentPosition(pos => {
      const point={lat:pos.coords.latitude,lng:pos.coords.longitude};
      setDriverLocation(point);
      partnerMapRef.current?.contentWindow?.postMessage({type:"QORZ_MAP_RECENTER",location:point,driver:point},window.location.origin);
      if (session?.user?.id) void supabase.from("driver_profiles").update({current_lat:point.lat,current_lng:point.lng,location_updated_at:new Date().toISOString(),last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
    },err=>setError(err.code===1||err.code===2?"Please turn on Location":"Could not read current GPS location."),{enableHighAccuracy:true,timeout:15000,maximumAge:0});
  }

  const renderTrip = (b:Booking, actions=true) => <article className="partner-trip" key={b.id}>
    <div className="partner-trip-top"><b>{b.booking_code}</b><span className={"partner-status status-"+b.status}>{b.status.replaceAll("_"," ")}</span></div>
    <div className="partner-route"><p><MapPin/><span><small>PICKUP</small>{b.pickup}</span></p><p><MapPin/><span><small>DROP</small>{b.dropoff||"—"}</span></p></div>
    <div className="partner-trip-meta"><span>{profile?.driver_type==="spare_driver"?"Spare Driver":profile?.vehicle_type||"Registered vehicle"} · Request: {b.vehicle_type||b.service_type}</span><b>₹{Number(b.estimated_fare||0).toLocaleString("en-IN")}</b></div>
    {b.scheduled_at&&<small className="partner-date">Scheduled · {new Date(b.scheduled_at).toLocaleString("en-IN")}</small>}
    {actions&&<div className="partner-actions">{b.status==="assigned"&&<button onClick={()=>void updateStatus(b,"accepted")} disabled={busy}>Accept</button>}{["assigned","accepted"].includes(b.status)&&<button onClick={()=>void updateStatus(b,"in_progress")} disabled={busy}>Start trip</button>}{b.status==="in_progress"&&<button onClick={()=>void updateStatus(b,"completed")} disabled={busy}>Complete trip</button>}</div>}
  </article>;
  if (completedBill) {
    const b=completedBill.booking,d=completedBill.details;
    return <main className="partner-app">
      <header className="partner-header"><img className="partner-logo small" src="/qorz_main_logo.png" alt="QORZ Partner"/><div><b>QORZ PARTNER · BILL</b><small>{b.booking_code}</small></div></header>
      <div className="partner-shell">
        <section className="partner-panel" style={{marginTop:16}}>
          <span className="partner-kicker">TRIP COMPLETED</span><h2>Bill Information</h2>
          <div className="partner-detail-row"><small>Booking ID</small><b>{b.booking_code}</b></div>
          <div className="partner-detail-row"><small>Pickup</small><b>{b.pickup}</b></div>
          <div className="partner-detail-row"><small>Drop</small><b>{b.dropoff||"—"}</b></div>
          <div className="partner-detail-row"><small>Total KM run</small><b>{Number(d.actual_travelled_km||0).toFixed(2)} km</b></div>
          <div className="partner-detail-row"><small>Trip start time</small><b>{d.trip_started_at?new Date(d.trip_started_at).toLocaleString("en-IN"):"—"}</b></div>
          <div className="partner-detail-row"><small>Trip end time</small><b>{d.trip_finished_at?new Date(d.trip_finished_at).toLocaleString("en-IN"):"—"}</b></div>
          <div className="partner-detail-row"><small>Waiting time</small><b>{Number(d.waiting_minutes||0)} min</b></div>
          <div className="partner-detail-row"><small>Waiting charge</small><b>₹{Number(d.waiting_charge||0).toFixed(2)}</b></div>
          <div className="partner-detail-row"><small>Base fare</small><b>₹{Number(d.base_fare||0).toFixed(2)}</b></div>
          <div className="partner-detail-row"><small>Total Fare</small><b style={{fontSize:24,color:"#d95619"}}>₹{Number(d.total_fare||0).toFixed(2)}</b></div>
          {customerRatingState && <section style={{marginTop:18,padding:16,borderRadius:18,border:"1px solid #eee4da",background:"#fffaf5"}}>
            <div style={{display:"flex",justifyContent:"space-between",gap:12,alignItems:"center"}}>
              <b>Customer lifetime rating</b>
              <b style={{color:"#d95619"}}>★ {Number(customerRatingState.rateeAverageRating ?? 5).toFixed(1)} / 5</b>
            </div>
            <small style={{color:"#756b62"}}>{Number(customerRatingState.rateeRatingCount ?? 0)} submitted ratings · Your lifetime rating: ★ {Number(customerRatingState.myAverageRating ?? 5).toFixed(1)}</small>
            {customerRatingState.eligible === true && !customerRatingState.rating && <div style={{marginTop:12}}>
              <b>Rate this Customer</b>
              <p style={{margin:"5px 0 8px",fontSize:13,color:"#756b62"}}>How was your trip with this customer?</p>
              <div style={{display:"flex",gap:4,alignItems:"center"}}>
                {Array.from({length:5},(_,index)=><button key={index} type="button" aria-label={`Rate ${index+1} stars`} disabled={customerRatingBusy} onClick={()=>setCustomerRatingStars(index+1)} style={{border:0,background:"transparent",fontSize:29,padding:2,color:index<customerRatingStars?"#f59e0b":"#c9c1b8",cursor:"pointer"}}>★</button>)}
                <b>{customerRatingStars}.0</b>
              </div>
              <textarea value={customerRatingComment} onChange={e=>setCustomerRatingComment(e.target.value.slice(0,500))} maxLength={500} rows={2} placeholder="Add a comment (optional)" style={{width:"100%",marginTop:8,padding:10,borderRadius:10,border:"1px solid #ddd",font:"inherit",resize:"vertical"}}/>
              <button className="partner-primary" type="button" disabled={customerRatingBusy} onClick={()=>void submitCustomerRating()} style={{width:"100%",marginTop:8}}>{customerRatingBusy?"SUBMITTING…":"SUBMIT CUSTOMER RATING"}</button>
            </div>}
            {customerRatingState.rating && <p style={{margin:"10px 0 0",fontWeight:700,color:"#23834a"}}>You rated this Customer {Number(customerRatingState.rating.rating ?? customerRatingState.rating).toFixed(1)} / 5. Thank you.</p>}
            {customerRatingState.eligible !== true && <small style={{display:"block",marginTop:8,color:"#756b62"}}>Rating will appear once trip completion is confirmed.</small>}
            {customerRatingError && <p style={{margin:"8px 0 0",color:"#b42318",fontSize:12}}>{customerRatingError}</p>}
          </section>}
          <button className="partner-primary" style={{width:"100%",marginTop:20}} onClick={()=>{setCompletedBill(null);setTab("home");window.setTimeout(locateMe,300);void loadPartner();}}>FARE COLLECTED</button>
        </section>
      </div>
    </main>;
  }
  if (activeTrip) {
    const d=activeTrip.booking_details||{};
    const pLat=Number(d.pickup_lat),pLng=Number(d.pickup_lng),dLat=Number(d.drop_lat??d.dropoff_lat),dLng=Number(d.drop_lng??d.dropoff_lng);
    const arrivalMs=Date.parse(String(d.driver_arrived_at||""));
    const waitingSeconds=Number.isFinite(arrivalMs)?Math.max(0,Math.floor((waitingClock-arrivalMs)/1000)):0;
    const extraWaitingMinutes=Math.max(0,Math.ceil((waitingSeconds-300)/60));
    const waitingCharge=Number((extraWaitingMinutes*1.5).toFixed(2));
    const sendTripMap=()=>partnerMapRef.current?.contentWindow?.postMessage({type:"QORZ_MAP_UPDATE",driver:driverLocation,pickup:Number.isFinite(pLat)&&d.pickup_lat!=null?{lat:pLat,lng:pLng}:null,drop:Number.isFinite(dLat)&&(d.drop_lat!=null||d.dropoff_lat!=null)?{lat:dLat,lng:dLng}:null,navigationTarget:activeTrip.status==="accepted"?(Number.isFinite(pLat)&&d.pickup_lat!=null?{lat:pLat,lng:pLng}:null):(Number.isFinite(dLat)&&(d.drop_lat!=null||d.dropoff_lat!=null)?{lat:dLat,lng:dLng}:null),route:tripGpsPath.map(x=>[x.lng,x.lat])},window.location.origin);
    return <main className="partner-app">
      <header className="partner-header"><img className="partner-logo small" src="/qorz_main_logo.png" alt="QORZ Partner"/><div><b>QORZ PARTNER · ACTIVE BOOKING</b><small>{activeTrip.booking_code}</small></div></header>
      <div className="partner-shell">
        <section className="partner-panel" style={{marginTop:12}}>
          <div className="partner-trip-top"><b>{activeTrip.booking_code}</b><span className={"partner-status status-"+activeTrip.status}>{activeTrip.status.replaceAll("_"," ")}</span></div>
          <div className="partner-detail-row"><small>Customer</small><b>{d.customer_name||"QORZ Customer"} {d.customer_phone?"· "+d.customer_phone:""}</b></div>
          <div className="partner-detail-row"><small>Customer rating</small><b>★ {Number(customerProfileRating?.bookingId===activeTrip.id?customerProfileRating.rateeAverageRating:5).toFixed(1)} / 5</b></div>
          <div className="partner-route partner-active-route"><p><MapPin/><span><small>PICKUP LOCATION</small><strong>{activeTrip.pickup}</strong></span></p><p><MapPin/><span><small>DROP LOCATION</small><strong>{activeTrip.dropoff||"—"}</strong></span></p></div>
          <div className="partner-trip-meta"><span>{profile?.vehicle_type||activeTrip.vehicle_type||"Registered vehicle"}</span><b>₹{Number(activeTrip.estimated_fare||0).toLocaleString("en-IN")}</b></div>
          <div className="partner-map-card" style={{marginTop:14}}>
            <div className="partner-map-top"><b>LIVE MAP · OPENSTREETMAP</b><button type="button" onClick={locateMe}><LocateFixed size={16}/> Locate Me</button></div>
            <iframe ref={partnerMapRef} title="QORZ active trip live map" src="/partner-map.html" onLoad={sendTripMap} style={{width:"100%",height:"clamp(210px,31vh,300px)",minHeight:210,border:0,borderRadius:18}}/>
            <div className="partner-map-caption">{driverLocation?"GPS active":"Waiting for GPS"} · {tripGpsPath.length} GPS points</div>
            <a className="partner-external-nav" href={"https://www.google.com/maps/dir/?api=1&destination="+(activeTrip.status==="accepted"?pLat+","+pLng:dLat+","+dLng)+"&travelmode=driving"} target="_blank" rel="noreferrer"><Navigation size={17}/> Open turn-by-turn navigation</a>
          </div>
          <div className="partner-quick-stats"><article><span>ETA</span><b>{tripEta==null?"—":tripEta+" min"}</b></article><article><span>Distance</span><b>{tripDistance==null?"—":tripDistance.toFixed(1)+" km"}</b></article></div>
          <div className="partner-active-actions">
            <button type="button" className="partner-outline" onClick={()=>{window.location.href="mailto:support@aviswa.in";}}>Help</button>
            
            
          </div>
          {activeTrip.status==="accepted"&&<>
            <div className="partner-swipe-action"><b>Slide to confirm · Driver reached pickup</b><input aria-label="Slide to confirm driver reached pickup" type="range" min="0" max="100" value={tripActionSwipe} onChange={e=>{const v=Number(e.target.value);setTripActionSwipe(v);if(v>=95){setTripActionSwipe(0);void updateStatus(activeTrip,"driver_arrived");}}}/><small>→ Slide right to mark ARRIVED</small></div>
            <button type="button" className="partner-cancel-before-otp" disabled={busy} onClick={()=>{if(window.confirm("Cancel this booking before customer OTP verification?"))void updateStatus(activeTrip,"cancelled");}}>Cancel booking · Before OTP only</button>
          </>}
          {activeTrip.status==="driver_arrived"&&<>
            <div className="partner-waiting-card"><b>Customer waiting time</b><strong>{Math.floor(waitingSeconds/60)}:{String(waitingSeconds%60).padStart(2,"0")}</strong><small>First 5 minutes free · Extra waiting: ₹{waitingCharge.toFixed(2)}</small></div>
            <label className="partner-otp-label">Customer trip OTP</label>
            <input className="partner-otp-input" inputMode="numeric" autoComplete="one-time-code" maxLength={4} value={tripOtpInput} onChange={e=>setTripOtpInput(e.target.value.replace(/\D/g,"").slice(0,4))} placeholder="Enter 4-digit customer OTP"/>
            <div className="partner-swipe-action"><b>Slide to start trip after OTP verification</b><input aria-label="Slide to start trip after OTP verification" type="range" min="0" max="100" value={tripActionSwipe} disabled={busy||tripOtpInput.length!==4} onChange={e=>{const v=Number(e.target.value);setTripActionSwipe(v);if(v>=95){setTripActionSwipe(0);void updateStatus(activeTrip,"in_progress");}}}/><small>→ Slide right to verify OTP and START TRIP</small></div>
            <button type="button" className="partner-cancel-before-otp" disabled={busy} onClick={()=>{if(window.confirm("Cancel this booking before customer OTP verification?"))void updateStatus(activeTrip,"cancelled");}}>Cancel booking · Before OTP only</button>
          </>}
          {activeTrip.status==="in_progress"&&<>
            <div className="partner-swipe-action"><b>Slide to complete trip</b><input aria-label="Slide to complete trip" type="range" min="0" max="100" value={endTripSwipe} onChange={e=>{const v=Number(e.target.value);setEndTripSwipe(v);if(v>=95){setEndTripSwipe(0);void finishActiveTrip(activeTrip);}}}/><small>→ Slide right when you reach the drop location</small></div>
          </>}
          {error&&<p className="partner-error">{error}</p>}
        </section>
      </div>
      <div className="partner-active-trip-lock" role="status">Other app options are available after this trip is completed.</div>
    </main>;
  }
  const incomingDetails = incomingBooking?.booking_details || {};
  const incomingServiceLabels: Record<string,string> = {
    cab_city:"City Cab", cab_outstation:"Outstation Cab",
    driver_city:"City Driver", driver_outstation:"Outstation Driver",
    rental_city:"City Cab Rental", rental_outstation:"Outstation Cab Rental"
  };
  const incomingServiceLabel = incomingBooking ? (incomingServiceLabels[incomingBooking.service_type] || incomingBooking.service_type.replaceAll("_"," ")) : "";
  const incomingTripType = String(incomingDetails.trip_type || "");
  const incomingArea = String(incomingDetails.area || "");
  const incomingAc = incomingDetails.ac_preference === true ? "AC" : incomingDetails.ac_preference === false ? "Non-AC" : "";
  const incomingDistance = incomingDetails.distance_km ?? incomingDetails.distance ?? "—";
  const incomingPickupDistance = incomingBooking?.distance_km;
  return <main className={"partner-app "+(tab==="home"?"partner-home-active":"partner-dashboard-screen")}>
    <header className="partner-header partner-header-v2">
      <div className="partner-header-brand" aria-label="QORZ Partner"><img src="/qorz_main_logo.png" alt="QORZ"/></div>
      <button type="button" role="switch" aria-checked={!!profile.is_online} aria-label={profile.is_online?"Go offline":"Go online"} className={"partner-header-duty partner-duty-switch "+(profile.is_online?"online":"offline")} onClick={()=>void toggleOnline()} disabled={presenceBusy}>
        <span className="partner-duty-label">{presenceBusy?"PLEASE WAIT":profile.is_online?"ONLINE":"OFFLINE"}</span><span className="partner-duty-track" aria-hidden="true"><span className="partner-duty-thumb"/></span>
      </button>
      <button className="partner-header-bell" onClick={()=>{setUnreadNotificationCount(0);setTab("account");setAccountPage("notifications");}} aria-label="Notifications"><Bell/>{unreadNotificationCount>0&&<i>{unreadNotificationCount>99?"99+":unreadNotificationCount}</i>}</button>
    </header>
    <div className="partner-shell">
      {tab==="home"&&<>
        <section className="partner-greeting"><div><span>WELCOME BACK</span><h1>Hello, {profile.full_name?.split(" ")[0]||"Partner"} 👋</h1><p>Your next ride starts with one tap.</p></div><div className="partner-avatar">{(profile.full_name||"Y").slice(0,1).toUpperCase()}</div></section>
        
        
        <section className="partner-map-card partner-home-map"><iframe ref={partnerMapRef} title="QORZ driver map" src={mapSrc} onLoad={sendPartnerMapState}/><button className="partner-map-recenter" type="button" onClick={locateMe} aria-label="Locate me"><LocateFixed size={21}/></button></section>
        {walletAmount<0&&<button className="partner-wallet-alert" onClick={()=>setTab("earnings")}><Wallet/><span><b>Wallet balance ₹{walletAmount.toFixed(2)}</b><small>{walletAmount< -200?"Recharge required to go online":"Within your credit limit"}</small></span><ChevronRight/></button>}
        <section className="partner-quick-stats"><article><span>Today’s trips</span><b>{completed.filter(b=>new Date(b.created_at).toDateString()===today.toDateString()).length}</b><small>Completed</small></article><article><span>This month</span><b>₹{monthFare.toLocaleString("en-IN")}</b><small>Trip estimate*</small></article><article><span>Active trips</span><b>{active.length}</b><small>In progress</small></article></section>
      </>}
      {tab==="earnings"&&<><section className="partner-page-title"><span className="partner-kicker">MONEY & PAYOUTS</span><h1>Earnings & Wallet</h1><p>Track trip earnings and wallet activity.</p></section><section className="partner-earning-hero"><span>COMPLETED TRIP ESTIMATE*</span><strong>₹{completedFare.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}</strong><div><span>This month</span><b>₹{monthFare.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}</b></div></section><section className="partner-panel"><div className="partner-panel-head"><div><span className="partner-kicker">DRIVER WALLET</span><h2><Wallet/> Available balance</h2></div><button onClick={()=>void loadPartner()}><RefreshCw size={17}/></button></div><div className="partner-wallet-balance"><span>AVAILABLE BALANCE</span><strong>₹{walletAmount.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}</strong><small>{wallet?.is_online_blocked||walletAmount< -200?"Online access blocked · Recharge required":walletAmount<0?"Within the ₹200 negative limit":"Wallet active"}</small></div><div className="partner-recharge-row"><div><b>Wallet recharge</b><small>Minimum recharge ₹100</small></div><button disabled title="Payment gateway details will be connected later">Recharge wallet</button></div><div className="partner-wallet-rule">Negative balance is allowed up to ₹200. Below −₹200, online access is paused. A successful recharge restores access automatically.</div><h3 className="partner-wallet-title">Wallet history & deductions</h3>{walletTransactions.length===0?<div className="partner-empty"><Wallet/><b>No wallet activity yet</b><span>Recharges and commission deductions appear here.</span></div>:walletTransactions.map(t=><article className="partner-wallet-row" key={t.id}><div><b>{t.transaction_type.replaceAll("_"," ")}</b><small>{new Date(t.created_at).toLocaleString("en-IN")} · {t.description||"Wallet transaction"}</small></div><div><strong className={["recharge","refund","credit"].includes(t.transaction_type)?"credit":"debit"}>{["recharge","refund","credit"].includes(t.transaction_type)?"+":"−"}₹{Number(t.amount).toFixed(2)}</strong><small>Balance ₹{Number(t.balance_after).toFixed(2)}</small></div></article>)}</section><p className="partner-footnote">*Trip estimates are not confirmed driver payouts.</p><button className="partner-primary" onClick={()=>setTab("invoices")}>My Invoices</button></>}
      {tab==="invoices"&&<><section className="partner-page-title"><span className="partner-kicker">QORZ PLATFORM FEES</span><h1>My Invoices</h1><p>Download monthly subscription and lead-fee invoices.</p></section><section className="partner-panel">{walletTransactions.filter(t=>["subscription","lead_fee","commission"].includes(t.transaction_type.toLowerCase()) || /subscription|lead fee/i.test(t.description||"")).length===0?<div className="partner-empty"><Wallet/><b>No platform invoices yet</b><span>Monthly subscription and lead-fee invoices will appear here.</span></div>:walletTransactions.filter(t=>["subscription","lead_fee","commission"].includes(t.transaction_type.toLowerCase()) || /subscription|lead fee/i.test(t.description||"")).map(t=><article className="partner-wallet-row" key={t.id}><div><b>{/subscription/i.test(t.transaction_type+" "+(t.description||""))?"Monthly Subscription":"Lead Fee · "+(t.reference_id||"Booking")}</b><small>{new Date(t.created_at).toLocaleDateString("en-IN")} · {t.payment_status}</small></div><div><strong>₹{Number(t.amount).toFixed(2)} + GST</strong><button className="partner-link" onClick={()=>downloadPlatformInvoice(t)}>Download Invoice</button></div></article>)}</section></>}
      {tab==="trips"&&<><section className="partner-page-title"><span className="partner-kicker">YOUR BOOKINGS</span><h1>My trips</h1><p>Manage current rides and review trip history.</p></section><div className="partner-filter"><button className={tripFilter==="active"?"active":""} onClick={()=>setTripFilter("active")}>Active <b>{active.length}</b></button><button className={tripFilter==="completed"?"active":""} onClick={()=>setTripFilter("completed")}>History <b>{history.length}</b></button><button className={tripFilter==="all"?"active":""} onClick={()=>setTripFilter("all")}>All <b>{bookings.length}</b></button></div><section className="partner-panel">{loading&&<p>Loading trips…</p>}{visibleTrips.length===0&&!loading?<div className="partner-empty"><CarFront/><b>No trips found</b><span>Your bookings appear here.</span></div>:visibleTrips.map(b=>renderTrip(b,tripFilter==="active"))}</section></>}
      {tab==="rewards"&&<><section className="partner-page-title"><span className="partner-kicker">QORZ PARTNER CLUB</span><h1>Rewards & progress</h1><p>Your driving milestones.</p></section><section className="partner-reward-hero"><div className="partner-reward-medal">★</div><span>COMPLETED TRIPS</span><strong>{completed.length}</strong><small>Your partner journey</small></section><section className="partner-panel"><h2><ShieldCheck/> Partner milestones</h2>{[1,10,50].map(n=><div className="partner-milestone" key={n}><span>{n===1?"🚗":n===10?"⭐":"🏆"}</span><div><b>{n} completed trips</b><small>{completed.length>=n?"Milestone achieved":(n-completed.length)+" trips to go"}</small></div><em>{completed.length>=n?"UNLOCKED":"IN PROGRESS"}</em></div>)}<p className="partner-footnote">Rewards and incentive payouts will appear when enabled by QORZ Admin.</p></section></>}
      {tab==="account"&&<><section className="partner-account-head"><div className="partner-avatar large">{(profile.full_name||"Y").slice(0,1).toUpperCase()}</div><div><h1>{profile.full_name||"QORZ Partner"}</h1><p>{profile.driver_type==="cab_driver"?"Cab Driver":"Spare Driver"} · <span>Approved partner</span></p><small>{profile.phone||session.user.phone||"Mobile number"}</small></div></section>{accountPage==="menu"?<section className="partner-panel partner-account-menu">{[["profile","Personal profile","Name, mobile and licence details"],["vehicle","Vehicle & work details","Vehicle type, registration and gear"],["documents","Documents & verification","Licence and approval status"],["notifications","Notifications","Booking and account updates"],["help","Help & support","Get help with trips and payments"],["settings","Settings","App preferences and permissions"]].map(item=><button key={item[0]} onClick={()=>setAccountPage(item[0] as any)}><span><b>{item[1]}</b><small>{item[2]}</small></span><ChevronRight/></button>)}<button className="partner-logout" onClick={()=>void supabase.auth.signOut()}><span><b>Sign out</b><small>Securely log out of QORZ Partner</small></span><LogOut/></button></section>:<section className="partner-panel"><div className="partner-panel-head"><button className="partner-back" onClick={()=>setAccountPage("menu")}>← Back</button><span className="partner-kicker">ACCOUNT</span></div>{accountPage==="profile"&&<><h2>Personal profile</h2><div className="partner-detail-row"><small>Full name</small><b>{profile.full_name||"—"}</b></div><div className="partner-detail-row"><small>Mobile number</small><b>{profile.phone||session.user.phone||"—"}</b></div><div className="partner-detail-row"><small>Email</small><b>{session.user.email||"—"}</b></div></>}{accountPage==="vehicle"&&<><h2>Vehicle & work details</h2><div className="partner-detail-row"><small>Vehicle type</small><b>{profile.vehicle_type||"Not applicable"}</b></div><div className="partner-detail-row"><small>Registration</small><b>{profile.vehicle_number||"—"}</b></div><div className="partner-detail-row"><small>Transmission</small><b>{profile.gear_type||"—"}</b></div></>}{accountPage==="documents"&&<><h2>Documents & verification</h2><div className="partner-detail-row"><small>Driving licence</small><b>{profile.license_number||"—"}</b></div><div className="partner-detail-row"><small>Approval status</small><b>{profile.approval_status}</b></div></>}{accountPage==="notifications"&&<><h2>Notifications</h2><div className="partner-empty"><Bell/><b>You’re all caught up</b><span>New booking and account updates appear here.</span></div></>}{accountPage==="help"&&<><h2>Help & support</h2><a className="partner-help-link" href="mailto:support@aviswa.in">Email support</a><div className="partner-help-topic"><b>Can’t go online?</b><p>Enable GPS permission and ensure wallet balance is not below −₹200.</p></div><div className="partner-help-topic"><b>Booking not appearing?</b><p>Keep the app open, enable GPS and switch status to Online.</p></div></>}{accountPage==="settings"&&<><h2>Settings</h2>
          <label className="partner-setting-label">Ringtone</label>
          <select className="partner-setting-select" value={ringtoneChoice} onChange={e=>setRingtoneChoice(e.target.value as any)}>
            <option value="qorz_default">QORZ Kalimba Booking Tone</option>
            
            <option value="custom">Choose from Phone</option>
          </select>
          {ringtoneChoice==="custom"&&<label className="partner-setting-file">Choose audio file<input type="file" accept="audio/*" onChange={e=>{const file=e.target.files?.[0];if(file){setCustomToneUrl(URL.createObjectURL(file));if(Capacitor.isNativePlatform()){const reader=new FileReader();reader.onload=()=>{const dataUrl=String(reader.result||"");void PartnerBackground.setCustomBookingTone({dataUrl}).catch(err=>setError(err instanceof Error?err.message:"Could not save custom ringtone."));};reader.readAsDataURL(file);}}}}/></label>}
          <div className="partner-setting-row"><b>Vibration</b><button type="button" className={vibrationEnabled?"active":""} onClick={()=>setVibrationEnabled(v=>!v)}>{vibrationEnabled?"ON":"OFF"}</button></div>
          <label className="partner-setting-label">Volume · {toneVolume}%</label>
          <input className="partner-setting-range" type="range" min="0" max="100" value={toneVolume} onChange={e=>setToneVolume(Number(e.target.value))}/>
          <button type="button" className="partner-outline" style={{width:"100%",marginTop:12}} onClick={()=>{if(Capacitor.isNativePlatform())void PartnerBackground.openDoNotDisturbSettings();else setError("Do Not Disturb access is available in Android app settings.");}}>Allow Booking Alerts During Do Not Disturb</button>
          <small style={{display:"block",marginTop:6,color:"#806c60"}}>Android may still silence alarms unless you grant this system access and allow alarms in Do Not Disturb settings.</small>
          <button type="button" className="partner-primary" onClick={()=>{const audio=bookingAudioRef.current;if(audio){audio.src=customToneUrl||"/sounds/qorz_booking_tone.mp3";audio.currentTime=0;audio.volume=toneVolume/100;void audio.play().catch(()=>setError("Tap again to allow audio playback."));if(vibrationEnabled&&typeof navigator.vibrate==="function")navigator.vibrate([0,400,200,400]);window.setTimeout(()=>{audio.pause();audio.currentTime=0;if(typeof navigator.vibrate==="function")navigator.vibrate(0);},5000);}if(Capacitor.isNativePlatform()){void showPartnerNativeBooking({id:"preview",booking_code:"PREVIEW",pickup:"QORZ Tone Preview",dropoff:"",estimated_fare:0,booking_details:{distance_km:"—"}} as unknown as Booking);window.setTimeout(()=>void stopBookingAlert(),5000);}}}>Play Tone Preview</button>
          <div className="partner-detail-row"><small>Location permission</small><b>Required while online</b></div><div className="partner-detail-row"><small>Map provider</small><b>OpenStreetMap</b></div><div className="partner-detail-row"><small>Language</small><b>English</b></div></>}</section>}</>}
    </div>
    <nav className="partner-bottom-nav"><button className={tab==="home"?"active":""} onClick={()=>setTab("home")}><House/><span>Home</span></button><button className={tab==="earnings"?"active":""} onClick={()=>setTab("earnings")}><Wallet/><span>Earnings</span></button><button className={tab==="rewards"?"active":""} onClick={()=>setTab("rewards")}><Trophy/><span>Rewards</span></button><button className={tab==="trips"?"active":""} onClick={()=>setTab("trips")}><ClipboardList/><span>My Trips</span></button><button className={tab==="account"?"active":""} onClick={()=>setTab("account")}><UserRound/><span>Account</span></button></nav>
    {incomingBooking&&<div style={{position:"fixed",inset:0,zIndex:9999,background:"rgba(20,20,20,.82)",display:"grid",placeItems:"center",padding:18}}>
      <section style={{background:"#fff",borderRadius:24,padding:22,width:"100%",maxWidth:440,boxSizing:"border-box",boxShadow:"0 18px 60px rgba(0,0,0,.35)"}}>
        <div style={{display:"flex",justifyContent:"space-between",alignItems:"center"}}><b style={{color:"#e85b16",letterSpacing:1}}>NEW BOOKING</b><strong style={{color:"#c62828"}}>WAITING</strong></div>
        <h2 style={{fontSize:25,margin:"12px 0"}}>{incomingBooking.booking_code}</h2>
        <p><b>Service</b><br/>{incomingServiceLabel}</p>
        <p><b>Matched partner</b><br/>{profile?.driver_type==="spare_driver"?"Spare Driver":profile?.vehicle_type||"Registered vehicle"}{incomingPickupDistance!=null?" · "+Number(incomingPickupDistance).toFixed(1)+" km from pickup":""}</p>
        <p><b>Customer requested</b><br/>{incomingBooking.vehicle_type||incomingDetails.customer_vehicle_class||incomingServiceLabel}</p>
        <p><b>Customer lifetime rating</b><br/><strong style={{color:"#d95619"}}>★ {Number(customerProfileRating?.bookingId===incomingBooking.id?customerProfileRating.rateeAverageRating:5).toFixed(1)} / 5</strong> · {Number(customerProfileRating?.bookingId===incomingBooking.id?customerProfileRating.rateeRatingCount:0)} ratings</p>
        <p><b>Your lifetime rating</b><br/><strong style={{color:"#d95619"}}>★ {Number(customerProfileRating?.bookingId===incomingBooking.id?customerProfileRating.myAverageRating:5).toFixed(1)} / 5</strong></p>
        <p><b>Pickup</b><br/>{incomingBooking.pickup}</p><p><b>Drop</b><br/>{incomingBooking.dropoff||"—"}</p>
        <div style={{display:"grid",gridTemplateColumns:"1fr 1fr",gap:8,marginTop:12,fontSize:14}}>
          {incomingArea&&<div><small>Area</small><br/><b>{incomingArea==="city"?"City":"Outstation"}</b></div>}
          {incomingTripType&&<div><small>Trip type</small><br/><b>{incomingTripType.replaceAll("_"," ")}</b></div>}
          {incomingAc&&<div><small>AC preference</small><br/><b>{incomingAc}</b></div>}
          {incomingDetails.gear&&<div><small>Transmission</small><br/><b>{String(incomingDetails.gear)}</b></div>}
          {incomingDetails.hours!=null&&<div><small>Driver hours</small><br/><b>{String(incomingDetails.hours)} hours</b></div>}
          {incomingDetails.days!=null&&<div><small>Duration</small><br/><b>{String(incomingDetails.days)} days</b></div>}
          {incomingDetails.rental_package&&<div style={{gridColumn:"1 / -1"}}><small>Rental package</small><br/><b>{String(incomingDetails.rental_package)}</b></div>}
          {incomingDetails.rental_included_km!=null&&<div><small>Included distance</small><br/><b>{String(incomingDetails.rental_included_km)} km</b></div>}
          {incomingDetails.rental_extra_km_charge!=null&&<div><small>Extra km charge</small><br/><b>₹{String(incomingDetails.rental_extra_km_charge)}/km</b></div>}
          {incomingDetails.rental_extra_hour_charge!=null&&<div><small>Extra hour charge</small><br/><b>₹{String(incomingDetails.rental_extra_hour_charge)}/hr</b></div>}
        </div>
        {incomingDetails.note&&<small style={{display:"block",marginTop:8}}>{String(incomingDetails.note)}</small>}
        <div style={{display:"flex",justifyContent:"space-between",fontSize:18,margin:"18px 0"}}><b>₹{Number(incomingBooking.estimated_fare||0).toLocaleString("en-IN")}</b><b>{String(incomingDistance)} km trip</b></div>
        <div style={{display:"flex",gap:10}}><button className="partner-outline" style={{flex:1}} onClick={()=>void rejectIncomingBooking()}>Reject</button><button className="partner-primary" style={{flex:1}} onClick={()=>void acceptNearbyBooking(incomingBooking)} disabled={busy}>ACCEPT</button></div>
        <small style={{display:"block",marginTop:12,textAlign:"center"}}>Alert auto-stops after 30 seconds if no action is taken.</small>
      </section>
    </div>}
    <audio ref={bookingAudioRef} src="/sounds/qorz_booking_tone.mp3" preload="auto" loop />
    <footer className="partner-footer">QORZ Partner App · Safe rides. Better journeys.</footer>{error&&<div className="partner-toast">{error}<button onClick={()=>setError("")}>×</button></div>}
  </main>;
}
// Partner trip flow: native booking actions, pre-OTP cancellation, and guided navigation.
