"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Capacitor, registerPlugin } from "@capacitor/core";
import { Geolocation } from "@capacitor/geolocation";
import { PushNotifications } from "@capacitor/push-notifications";
import { jsPDF } from "jspdf";
import { supabase } from "@/lib/supabase";
import { CarFront, ClipboardList, Clock3, LogOut, MapPin, Phone, ShieldCheck, UserRound, Wallet, RefreshCw, CheckCircle2, Power, Navigation, LocateFixed, RadioTower, Bell, ChevronRight, House, Trophy } from "lucide-react";
import "./partner.css";

type PartnerNativePermissions = { location:boolean; backgroundLocation:boolean; notifications:boolean; batteryUnrestricted:boolean; overlay:boolean; fullScreenIntent:boolean };
type PartnerBackgroundPlugin = {
 status(): Promise<PartnerNativePermissions>;
 requestLocationOnly(): Promise<void>;
 requestNotificationsOnly(): Promise<void>;
 openSetting(options:{type:string}): Promise<void>;
 startOnline(): Promise<void>;
 stopOnline(): Promise<void>;
 showBooking(options:{title:string;pickup:string;drop:string;fare:string;km:string}): Promise<void>;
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
  estimated_fare: number; status: string; created_at: string; booking_details?: Record<string, any> | null;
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
  const [bookingAlertSeconds, setBookingAlertSeconds] = useState(30);
  const seenBookingAlerts = useRef<Set<string>>(new Set());
  const [nativePermissions, setNativePermissions] = useState<PartnerNativePermissions | null>(null);
  const [nativePermissionLoading, setNativePermissionLoading] = useState(false);
  const isNativePartner = Capacitor.isNativePlatform();
  const refreshNativePermissions = useCallback(async () => {
    if (!Capacitor.isNativePlatform()) return;
    try { setNativePermissions(await PartnerBackground.status()); }
    catch { setError("YREL background permissions could not be checked. Reopen the app and try again."); }
  }, []);
  const allNativePermissionsReady = !isNativePartner || (!!nativePermissions && nativePermissions.location && nativePermissions.backgroundLocation && nativePermissions.notifications && nativePermissions.batteryUnrestricted && nativePermissions.overlay && nativePermissions.fullScreenIntent);


  useEffect(() => {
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
    const { data: b, error: be } = await supabase.from("bookings").select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,booking_details").eq("assigned_driver_id", session.user.id).order("created_at", { ascending: false }).limit(200);
    if (be) setError(be.message);
    setBookings((b || []) as Booking[]);
    const active = ((b || []) as Booking[]).find(row => ["accepted","driver_arrived","in_progress"].includes(row.status));
    setActiveTrip(active || null);
    const { data: openJobs, error: openError } = await supabase.from("bookings").select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,booking_details").is("assigned_driver_id", null).in("status", ["requested","searching"]).is("scheduled_at", null).order("created_at", {ascending:false}).limit(30);
    if (openError) setError(openError.message);
    const stillInSearchWindow = (openJobs || []).filter((booking: any) => {
      const startedAt = booking.booking_details?.search_started_at || booking.created_at;
      const startedMs = new Date(startedAt).getTime();
      return Number.isFinite(startedMs) && Date.now() - startedMs < 60_000;
    });
    setNearbyBookings(stillInSearchWindow as Booking[]);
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
        await PushNotifications.createChannel({ id: "yrel-bookings", name: "Booking Alerts", description: "New customer trip requests", importance: 5, visibility: 1, vibration: true });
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
            const {data:booking} = await supabase.from("bookings").select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,booking_details").eq("id",bookingId).maybeSingle();
            if (booking && active) {
              const item=booking as Booking;
              setIncomingBooking(item); setBookingAlertSeconds(30);
              const details=item.booking_details||{};
              try { await PartnerBackground.showBooking({title:"New YREL Booking",pickup:item.pickup,drop:item.dropoff||"—",fare:String(item.estimated_fare||0),km:String(details.distance_km||details.distance||"—")}); } catch {}
            }
          }
          void loadPartner();
        });
        actionListener = await PushNotifications.addListener("pushNotificationActionPerformed", async action => {
          if (!active) return;
          const bookingId = String(action.notification.data?.booking_id || action.notification.data?.bookingId || "");
          if (bookingId) {
            setTab("home");
            const {data:booking} = await supabase.from("bookings").select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,booking_details").eq("id",bookingId).maybeSingle();
            if (booking && active) { setIncomingBooking(booking as Booking); setBookingAlertSeconds(30); }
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


  useEffect(() => {
    if (!incomingBooking) return;
    const expires=Date.now()+30000;
    const timer=window.setInterval(()=>{
      const remaining=Math.max(0,Math.ceil((expires-Date.now())/1000));
      setBookingAlertSeconds(remaining);
      if(remaining<=0){setIncomingBooking(null);window.clearInterval(timer);}
    },250);
    return ()=>window.clearInterval(timer);
  }, [incomingBooking?.id]);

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
      setError(result.registered ? "Welcome back. Send an SMS OTP to verify your Partner login." : "This number is not registered. Create your YREL Partner account.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not check mobile number."); }
    finally { setBusy(false); }
  }

  async function sendPartnerLoginOtp() {
    const mobile = normalizedPhone(phone);
    if (!mobile) { setError("Enter a valid 10-digit Indian mobile number."); return; }
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/sms-otp/send", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: mobile })
      });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not send Partner SMS OTP.");
      setOtpSent(true); setOtp("");
      setError("6-digit verification OTP sent by SMS. Enter it below to sign in.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not send Partner SMS OTP."); }
    finally { setBusy(false); }
  }

  async function verifyPartnerLoginOtp() {
    const mobile = normalizedPhone(phone);
    if (!mobile || !/^\d{6}$/.test(otp.trim())) { setError("Enter your 6-digit SMS OTP."); return; }
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/sms-otp/verify", {
        method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: mobile, otp: otp.trim() })
      });
      const result = await response.json();
      if (!response.ok || !result.session) throw new Error(result.error || "Could not verify Partner SMS OTP.");
      const { error: sessionError } = await supabase.auth.setSession(result.session);
      if (sessionError) throw sessionError;
      setOtp(""); setOtpSent(false); setError("");
    } catch (e) { setError(e instanceof Error ? e.message : "Partner SMS verification failed."); }
    finally { setBusy(false); }
  }

  async function registerPartnerAccount() {
    const mobile = normalizedPhone(phone);
    if (!fullName.trim() || fullName.trim().length < 2) { setError("Enter your full name."); return; }
    if (!mobile) { setError("Enter a valid 10-digit Indian mobile number."); return; }
    if (!email.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) { setError("Enter a valid email address."); return; }
    if (!/^\d{4}$/.test(password)) { setError("Passcode must be exactly 4 digits."); return; }
    if (password !== confirmPassword) { setError("Passcodes do not match."); return; }
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/auth/register", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ fullName: fullName.trim(), phone: mobile, email: email.trim(), password, accountType: "partner" }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not create partner account.");
      setRegistrationUserId(result.userId); setRegistrationPending(true);
      setError("Account created. Verify your mobile number to continue.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not create account."); }
    finally { setBusy(false); }
  }
  async function sendPartnerRegistrationOtp() {
    if (!registrationUserId) return;
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/sms-otp/send", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: normalizedPhone(phone) }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not send SMS OTP.");
      setOtpSent(true);
      setError("6-digit verification OTP sent by SMS. Enter it below to verify your mobile number.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not send SMS OTP."); }
    finally { setBusy(false); }
  }
  async function verifyPartnerRegistrationOtp() {
    if (!registrationUserId) return;
    setBusy(true); setError("");
    try {
      const response = await fetch("/api/partner/sms-otp/verify", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: normalizedPhone(phone), otp: otp.trim() }) });
      const result = await response.json();
      if (!response.ok || !result.session) throw new Error(result.error || "Could not verify SMS OTP.");
      const { error: sessionError } = await supabase.auth.setSession(result.session);
      if (sessionError) throw sessionError;
      setRegistrationPending(false);
      setOtp(""); setOtpSent(false);
      setError("Mobile number verified. Complete your Partner profile; YREL Admin approval is required before trips.");
    } catch (e) { setError(e instanceof Error ? e.message : "Could not verify SMS OTP."); }
    finally { setBusy(false); }
  }

  async function fillAddressFromGps() {
    if (!navigator.geolocation) { setError("GPS is not available on this device."); return; }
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
    const files = [profilePhoto, licenseFront, licenseBack, rcDocument, bankProof].filter((file): file is File => !!file);
    if (files.some(file => file.size > 10 * 1024 * 1024 || !["image/jpeg","image/png","image/webp","application/pdf"].includes(file.type))) {
      setError("Documents must be JPG, PNG, WEBP or PDF and each under 10 MB."); return;
    }
    setBusy(true); setError("");
    const uploadedPaths: string[] = [];
    try {
      const upload = async (file: File, label: string) => {
        const ext = file.name.split(".").pop()?.toLowerCase() || "jpg";
        const path = `${session.user.id}/${label}-${Date.now()}.${ext}`;
        const { error: uploadError } = await supabase.storage.from("partner-documents").upload(path, file, { upsert: true, contentType: file.type });
        if (uploadError) throw uploadError;
        uploadedPaths.push(path);
        return path;
      };
      const photoPath = profilePhoto ? await upload(profilePhoto, "profile") : profile?.profile_photo_path || null;
      const dlFrontPath = licenseFront ? await upload(licenseFront, "dl-front") : profile?.license_front_path || null;
      const dlBackPath = licenseBack ? await upload(licenseBack, "dl-back") : profile?.license_back_path || null;
      const rcPath = driverType === "cab_driver" ? (rcDocument ? await upload(rcDocument, "rc") : profile?.rc_document_path || null) : null;
      const bankPath = driverType === "cab_driver" ? (bankProof ? await upload(bankProof, "bank-proof") : profile?.bank_proof_path || null) : null;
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
    w.document.write("<html><head><title>YREL Platform Invoice</title><style>body{font:16px Arial;padding:32px;color:#222;max-width:760px;margin:auto}h1{color:#f47716}.row{padding:13px 0;border-bottom:1px solid #ddd}.note{background:#fff4ec;padding:16px;margin-top:24px}</style></head><body><h1>YREL</h1><h2>Driver Subscription Invoice</h2><div class=\"row\">Seller: YREL</div><div class=\"row\">Buyer: " + (profile?.full_name || "Driver Partner") + "</div><div class=\"row\">Invoice Date: " + new Date(t.created_at).toLocaleDateString("en-IN") + "</div><div class=\"row\">Item: " + item + "</div><div class=\"row\">Amount: ₹" + amount + " + GST</div><div class=\"row\">Status: " + t.payment_status + "</div><p class=\"note\">This is Platform Fee only. Trip Fare is NOT included.</p><button onclick=\"window.print()\">Download / Print Invoice</button></body></html>");
    w.document.close(); w.focus(); w.print();
  }
  async function updateStatus(b: Booking, status: string) {
    setBusy(true); setError("");
    const patch:any = { status };
    if (status === "accepted") {
      const acceptedAt = new Date().toISOString();
      const lat = driverLocation?.lat ?? profile?.current_lat ?? null;
      const lng = driverLocation?.lng ?? profile?.current_lng ?? null;
      patch.booking_details = {
        ...(b.booking_details || {}),
        driver_name: profile?.full_name || "YREL Driver",
        driver_phone: profile?.phone || session.user.phone || null,
        vehicle_number: profile?.vehicle_number || b.vehicle_type || null,
        ...(lat != null && lng != null ? { driver_latitude: Number(lat), driver_longitude: Number(lng), driver_location_updated_at: acceptedAt } : {})
      };
    }
    if (status === "driver_arrived") patch.booking_details = { ...(b.booking_details || {}), driver_arrived_at: new Date().toISOString() };
    if (status === "in_progress") patch.booking_details = { ...(b.booking_details || {}), trip_started_at: new Date().toISOString(), trip_base_fare: Number(b.booking_details?.base_fare ?? b.booking_details?.trip_base_fare ?? 0), trip_payment_mode: b.booking_details?.payment_mode || "Cash" };
    if (status === "completed" || status === "cancelled") patch.booking_details = { ...(b.booking_details || {}), trip_finished_at: new Date().toISOString() };
    const { error: e } = await supabase.from("bookings").update(patch).eq("id", b.id).eq("assigned_driver_id", session.user.id);
    if (e) setError(e.message);
    else {
      setBookings(rows => rows.map(row => row.id === b.id ? { ...row, status, booking_details: patch.booking_details || row.booking_details } : row));
      if (["accepted","driver_arrived","in_progress"].includes(status)) { setActiveTrip({ ...b, status, booking_details: patch.booking_details || b.booking_details }); setIncomingBooking(null); }
      if (status === "completed" || status === "cancelled") {
        setActiveTrip(null); setTripGpsPath([]); setTripEta(null); setTripDistance(null);
        await supabase.from("driver_profiles").update({ is_online: true, last_seen_at: new Date().toISOString() }).eq("user_id", session.user.id);
        setProfile(current => current ? { ...current, is_online: true } : current);
        await loadPartner();
      }
    }
    setBusy(false);
  }

  const distanceKm = (a:{lat:number;lng:number}, b:{lat:number;lng:number}) => {
    const rad=(n:number)=>n*Math.PI/180, dLat=rad(b.lat-a.lat), dLng=rad(b.lng-a.lng);
    const x=Math.sin(dLat/2)**2+Math.cos(rad(a.lat))*Math.cos(rad(b.lat))*Math.sin(dLng/2)**2;
    return 6371*2*Math.atan2(Math.sqrt(x),Math.sqrt(1-x));
  };
  const nearby = useMemo(() => {
    if (!driverLocation) return [];
    return nearbyBookings.map(b => { const d=b.booking_details || {}; const lat=Number(d.pickup_lat), lng=Number(d.pickup_lng); if (d.pickup_lat == null || d.pickup_lng == null || !Number.isFinite(lat)||!Number.isFinite(lng)) return null; const km=distanceKm(driverLocation,{lat,lng}); return km<=15 ? {...b,distance_km:km} : null; }).filter(Boolean).sort((a:any,b:any)=>a.distance_km-b.distance_km) as (Booking & {distance_km:number})[];
  }, [nearbyBookings,driverLocation]);
  async function sendPartnerSos() {
    if (!session?.user || !profile) return;
    if (!window.confirm("Send an emergency SOS alert to YREL Admin with your current GPS location?")) return;
    if (!navigator.geolocation) { setError("GPS is unavailable on this device."); return; }
    setBusy(true); setError("");
    navigator.geolocation.getCurrentPosition(async pos => {
      try {
        const { data: authData } = await supabase.auth.getSession();
        const response = await fetch("/api/partner/sos", {
          method: "POST",
          headers: { "Content-Type": "application/json", Authorization: "Bearer " + (authData.session?.access_token || "") },
          body: JSON.stringify({ latitude: pos.coords.latitude, longitude: pos.coords.longitude })
        });
        const result = await response.json();
        if (!response.ok) throw new Error(result.error || "SOS could not be sent.");
        setError("SOS alert sent to YREL Admin. Alert ID: " + String(result.alertId || "").slice(0, 8));
      } catch (e) { setError(e instanceof Error ? e.message : "SOS could not be sent."); }
      finally { setBusy(false); }
    }, () => { setBusy(false); setError("Allow GPS location to send an SOS alert."); }, { enableHighAccuracy: true, timeout: 15000, maximumAge: 5000 });
  }

  async function toggleOnline() {
    if (!profile || !session?.user) return;
    if (!profile.is_active) { setError(profile.deactivation_reason ? `Your YREL account is inactive: ${profile.deactivation_reason}. Contact YREL support.` : "Your YREL account is inactive. Contact YREL support."); return; }
    if (profile.is_online) {
      setPresenceBusy(true);
      const {error:e}=await supabase.from("driver_profiles").update({is_online:false,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
      if(e) setError(e.message);
      else {
        setProfile({...profile,is_online:false});
        if (Capacitor.isNativePlatform()) { try { await PartnerBackground.stopOnline(); } catch { setError("You are offline, but Android could not stop the background bubble. Reopen the app."); } }
      }
      setPresenceBusy(false); return;
    }
    if (Capacitor.isNativePlatform()) {
      await refreshNativePermissions();
      const p = await PartnerBackground.status();
      if (!p.location || !p.backgroundLocation || !p.notifications || !p.batteryUnrestricted || !p.overlay || !p.fullScreenIntent) {
        setNativePermissions(p); setError("Complete all YREL Partner background permissions before going online."); return;
      }
    }
    if (wallet?.is_online_blocked || Number(wallet?.balance ?? 0)<-200) {setError("Wallet limit reached. Recharge before going online.");return;}
    if (!navigator.geolocation) {setError("This device does not support GPS location.");return;}
    if (Capacitor.isNativePlatform()) { try { const permission = await Geolocation.checkPermissions(); if (permission.location !== "granted" && permission.coarseLocation !== "granted") { setError("Location permission is required to go online. Enable it in Android Settings."); return; } } catch { setError("Could not check GPS permission. Check Android App permissions."); return; } }
    setPresenceBusy(true);
    navigator.geolocation.getCurrentPosition(async pos=>{
      const lat=pos.coords.latitude,lng=pos.coords.longitude;
      const {error:e}=await supabase.from("driver_profiles").update({is_online:true,current_lat:lat,current_lng:lng,location_updated_at:new Date().toISOString(),last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
      if(e) setError(e.message);
      else {
        setDriverLocation({lat,lng}); setProfile({...profile,is_online:true,current_lat:lat,current_lng:lng});
        if (Capacitor.isNativePlatform()) {
          try { await PartnerBackground.startOnline(); }
          catch (serviceError) {
            await supabase.from("driver_profiles").update({is_online:false,last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);
            setProfile({...profile,is_online:false});
            setError(serviceError instanceof Error ? "Could not start YREL background service: "+serviceError.message : "Could not start YREL background service.");
            setPresenceBusy(false); return;
          }
        }
        await loadPartner();
      }
      setPresenceBusy(false);
    },err=>{setError(err.code===1?"Allow location permission to go online.":"Could not get GPS location.");setPresenceBusy(false);},{enableHighAccuracy:true,timeout:15000,maximumAge:5000});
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
      if(event.origin!==window.location.origin||event.data?.type!=="YREL_ROUTE_METRICS")return;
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
  useEffect(()=>{if(!profile?.is_online||!session?.user?.id||!navigator.geolocation)return;const watchId=navigator.geolocation.watchPosition(pos=>{const lat=pos.coords.latitude,lng=pos.coords.longitude;setDriverLocation({lat,lng});void supabase.from("driver_profiles").update({current_lat:lat,current_lng:lng,location_updated_at:new Date().toISOString(),last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);},err=>setError(err.code===1?"Location permission was removed.":err.message),{enableHighAccuracy:true,maximumAge:10000,timeout:20000});const heartbeat=window.setInterval(()=>{void supabase.from("driver_profiles").update({last_seen_at:new Date().toISOString()}).eq("user_id",session.user.id);},30000);return()=>{navigator.geolocation.clearWatch(watchId);window.clearInterval(heartbeat);};},[profile?.is_online,session?.user?.id]);
  useEffect(()=>{if(!profile?.is_online)return;const channel=supabase.channel("yrel-driver-open-bookings").on("postgres_changes",{event:"*",schema:"public",table:"bookings"},()=>{void loadPartner();}).subscribe();return()=>{void supabase.removeChannel(channel);};},[profile?.is_online,loadPartner]);
  useEffect(() => {
    if (!profile?.is_online || !nearbyBookings.length) return;
    const fresh = nearbyBookings.find(b => !seenBookingAlerts.current.has(b.id));
    if (!fresh) return;
    seenBookingAlerts.current.add(fresh.id);
    setIncomingBooking(fresh);
    setBookingAlertSeconds(30);
    const details=fresh.booking_details||{};
    if (Capacitor.isNativePlatform()) {
      void PartnerBackground.showBooking({title:"New YREL Booking",pickup:fresh.pickup,drop:fresh.dropoff||"—",fare:String(fresh.estimated_fare||0),km:String(details.distance_km||details.distance||"—")}).catch(()=>{});
    }
  }, [nearbyBookings, profile?.is_online]);

  async function acceptNearbyBooking(b:Booking){
    const startedAt=b.booking_details?.search_started_at||b.created_at;
    if(Date.now()-new Date(startedAt).getTime()>=60_000){setNearbyBookings(rows=>rows.filter(row=>row.id!==b.id));setError("This customer search has expired. Please wait for a new request.");return;}
    if(!profile?.is_online||!driverLocation){setError("Go online and enable GPS before accepting.");return;}
    setBusy(true);setError("");
    let customerDetails:any={};
    if(b.user_id){const {data:customerRow}=await supabase.from("customers").select("full_name,phone").eq("id",b.user_id).maybeSingle();if(customerRow)customerDetails={customer_name:customerRow.full_name,customer_phone:customerRow.phone};}
    const details={...(b.booking_details||{}),...customerDetails,driver_name:profile.full_name||"Independent Partner Driver",driver_phone:profile.phone||session.user.phone||null,vehicle_number:profile.vehicle_number||null,driver_photo_url:profile.profile_photo_path?.startsWith("http")?profile.profile_photo_path:null,driver_latitude:driverLocation.lat,driver_longitude:driverLocation.lng};
    const {data,error:e}=await supabase.from("bookings").update({assigned_driver_id:session.user.id,assigned_at:new Date().toISOString(),status:"accepted",booking_details:details}).eq("id",b.id).is("assigned_driver_id",null).in("status",["requested","searching"]).select("id").maybeSingle();
    if(e)setError(e.message);else if(!data)setError("This booking was just accepted by another driver.");
    else { setNearbyBookings(rows=>rows.filter(row=>row.id!==b.id)); setIncomingBooking(null); setActiveTrip({...b,status:"accepted",booking_details:details}); await loadPartner(); }
    setBusy(false);
  }
  useEffect(() => {
    const details=activeTrip?.booking_details||{};
    const pLat=Number(details.pickup_lat),pLng=Number(details.pickup_lng),dLat=Number(details.drop_lat??details.dropoff_lat),dLng=Number(details.drop_lng??details.dropoff_lng);
    partnerMapRef.current?.contentWindow?.postMessage({type:"YREL_MAP_UPDATE",driver:driverLocation,pickup:details.pickup_lat!=null?{lat:pLat,lng:pLng}:null,drop:(details.drop_lat!=null||details.dropoff_lat!=null)?{lat:dLat,lng:dLng}:null,route:tripGpsPath.map(x=>[x.lng,x.lat])},window.location.origin);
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
      const waitingFare=Math.round(waitingMinutes*1.5);
      const totalFare=Math.round(baseFare+kmFare+waitingFare);
      const deviated=estimatedKm>0&&actualKm>estimatedKm*1.2;
      const finishedAt=new Date().toISOString();
      const finalDetails={...d,estimated_km_at_booking:estimatedKm,actual_travelled_km:actualKm,billable_km:billableKm,base_fare:baseFare,per_km_rate:rate,km_fare:kmFare,waiting_minutes:waitingMinutes,waiting_charge:waitingFare,total_fare:totalFare,payment_mode:d.payment_mode||"Cash",route_deviated:deviated,trip_finished_at:finishedAt,gps_points_count:gps.length};
      const {error:updateError}=await supabase.from("bookings").update({status:"completed",payment_amount:totalFare,payment_method:finalDetails.payment_mode,payment_status:"pending",booking_details:finalDetails}).eq("id",b.id).eq("assigned_driver_id",session.user.id);
      if(updateError)throw updateError;
      setBookings(rows=>rows.map(row=>row.id===b.id?{...row,status:"completed",payment_amount:totalFare,booking_details:finalDetails}:row));
      setActiveTrip(null);setTripGpsPath([]);setTripEta(null);setTripDistance(null);
      await supabase.from("driver_profiles").update({is_online:true,last_seen_at:finishedAt}).eq("user_id",session.user.id);
      setProfile(current=>current?{...current,is_online:true}:current);
      const doc=new jsPDF({unit:"mm",format:"a4"});
      try{const logo=new Image();logo.crossOrigin="anonymous";logo.src="https://raw.githubusercontent.com/samratsihimoge-eng/YREL/main/Yrel_logo_png.png";await new Promise<void>((resolve,reject)=>{logo.onload=()=>resolve();logo.onerror=()=>reject(new Error("logo"));});doc.addImage(logo,"PNG",16,8,30,13);}catch{doc.setTextColor(238,105,14);doc.setFont("helvetica","bold");doc.setFontSize(25);doc.text("YREL",16,20);}
      doc.setTextColor(40,40,40);doc.setFontSize(16);doc.text("Trip Bill",16,31);doc.setFont("helvetica","normal");doc.setFontSize(10);
      const billRows=["Booking ID: "+b.booking_code,"Date: "+new Date(finishedAt).toLocaleString("en-IN"),"Pickup: "+b.pickup,"Drop: "+(b.dropoff||"—"),"Estimated KM: "+estimatedKm.toFixed(2)+" km","Actual Travelled KM: "+actualKm.toFixed(2)+" km","Base Fare: ₹"+baseFare,"Billable distance: "+billableKm.toFixed(2)+" km × ₹"+rate+" = ₹"+kmFare,"Waiting: "+waitingMinutes+" min × ₹1.50 = ₹"+waitingFare,"Payment mode: "+String(finalDetails.payment_mode)];
      let y=42;for(const row of billRows){const lines=doc.splitTextToSize(row,178);doc.text(lines,16,y);y+=lines.length*6+2;}
      y+=4;doc.setFont("helvetica","bold");doc.setFontSize(15);doc.setTextColor(230,91,22);doc.text("TOTAL: INR "+totalFare,16,y);
      y+=12;doc.setFontSize(10);doc.setTextColor(45,45,45);doc.text("Actual travelled route (GPS trace)",16,y);y+=5;
      if(gps.length>1){const xs=gps.map(p=>Number(p.lng)),ys=gps.map(p=>Number(p.lat));const minX=Math.min(...xs),maxX=Math.max(...xs),minY=Math.min(...ys),maxY=Math.max(...ys);const pts=gps.map(p=>({x:18+(Number(p.lng)-minX)/Math.max(.00001,maxX-minX)*174,y:y+28-(Number(p.lat)-minY)/Math.max(.00001,maxY-minY)*26}));doc.setDrawColor(244,107,0);doc.setLineWidth(1.3);for(let i=1;i<pts.length;i++)doc.line(pts[i-1].x,pts[i-1].y,pts[i].x,pts[i].y);doc.setFillColor(229,57,53);doc.circle(pts[0].x,pts[0].y,1.8,"F");doc.setFillColor(46,157,87);doc.circle(pts[pts.length-1].x,pts[pts.length-1].y,1.8,"F");}
      else{doc.setFontSize(9);doc.text("No GPS route points were recorded for this trip.",16,y+8);}
      doc.setFontSize(8);doc.setTextColor(130,130,130);doc.text("YREL · Your city. Your ride. Your time.",16,285);
      const fileName="YREL-Bill-"+b.booking_code+".pdf";const blob=doc.output("blob");doc.save(fileName);
      if(deviated){
        const {error:alertError}=await supabase.rpc("yrel_report_route_deviation",{p_booking_id:b.id,p_actual_km:actualKm,p_estimated_km:estimatedKm});
        setError(alertError?"Route deviated. Bill saved; Admin alert could not be queued: "+alertError.message:"Route deviated by more than 20%. Bill generated and Admin alerted.");
      }
      if(window.confirm("Share the bill on WhatsApp?")){
        const file=new File([blob],fileName,{type:"application/pdf"});const nav=navigator as any;
        const message="YREL Trip Bill "+b.booking_code+" · Actual KM "+actualKm.toFixed(2)+" · Total ₹"+totalFare;
        if(nav.share&&nav.canShare?.({files:[file]})){try{await nav.share({files:[file],title:"YREL Trip Bill",text:message});}catch{}}
        else window.open("https://wa.me/?text="+encodeURIComponent(message),"_blank");
      }
      await loadPartner();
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

  if (!authReady) return <main className="partner-auth"><p>Loading YREL Partner…</p></main>;
  if (isNativePartner && !!session && !allNativePermissionsReady) {
    const steps = [
      {id:"location",title:"1. Location — Allow all the time",detail:"First allow precise location. Then choose Allow all the time in Android app permissions (if Android asks separately).",ok:!!nativePermissions?.location && !!nativePermissions?.backgroundLocation},
      {id:"notifications",title:"2. Notifications — Allow",detail:"Allow notifications so booking alerts can reach you.",ok:!!nativePermissions?.notifications},
      {id:"battery",title:"3. Battery — Unrestricted",detail:"Set battery usage to Unrestricted / Don't optimize so ride alerts can continue in the background.",ok:!!nativePermissions?.batteryUnrestricted},
      {id:"overlay",title:"4. Display over other apps — Allow",detail:"Allow YREL Partner to display its draggable floating bubble.",ok:!!nativePermissions?.overlay},
      {id:"fullscreen",title:"5. Full-screen alerts — Allow",detail:"Allow full-screen alerts if Android offers this setting (Android 14+).",ok:!!nativePermissions?.fullScreenIntent}
    ];
    return <main className="partner-auth" style={{minHeight:"100dvh",padding:"24px 16px",boxSizing:"border-box",display:"grid",placeItems:"center"}}>
      <section className="partner-card" style={{width:"100%",maxWidth:520,boxSizing:"border-box"}}>
        <div className="partner-logo">Y</div><span className="partner-eyebrow">YREL PARTNER SETUP</span>
        <h1>Welcome to YREL Partner</h1><p>Allow these permissions to receive booking alerts while you are online. Complete each step before opening the Partner home screen.</p>
        {steps.map(step=><div key={step.id} style={{padding:"14px 0",borderBottom:"1px solid #eee"}}>
          <div style={{display:"flex",justifyContent:"space-between",gap:12,alignItems:"center"}}><b>{step.title}</b><span style={{fontWeight:700,color:step.ok?"#16834a":"#b65b18"}}>{step.ok?"Allowed":"Required"}</span></div>
          <p style={{margin:"7px 0",fontSize:14}}>{step.detail}</p>
          {!step.ok&&<button className="partner-primary" style={{width:"100%"}} disabled={nativePermissionLoading || !nativePermissions} onClick={()=>void requestPartnerPermission(step.id)}>{nativePermissionLoading?"Opening settings…":step.id==="location"?"Allow location":step.id==="notifications"?"Allow notifications":step.id==="battery"?"Open battery settings":step.id==="overlay"?"Allow floating bubble":"Allow full-screen alerts"}</button>}
        </div>)}
        <div style={{marginTop:16,padding:14,borderRadius:14,background:"#fff4ec"}}>
          <b>Samsung phones — important</b><p style={{fontSize:14,margin:"6px 0 10px"}}>Settings → Battery → Background usage limits → Never sleeping apps → Add YREL Partner.</p>
          <button className="partner-outline" style={{width:"100%"}} onClick={()=>void requestPartnerPermission("app")}>Open YREL Partner app settings</button>
        </div>
        <button className="partner-primary" style={{width:"100%",marginTop:16}} disabled={!allNativePermissionsReady} onClick={()=>void refreshNativePermissions()}>Check permissions and continue</button>
        <p className="partner-hint">Return to YREL Partner after each Android Settings change; this screen updates automatically.</p>
      </section>
    </main>;
  }
  if (!session) return <main className="partner-auth"><section className="partner-card"><div className="partner-logo">Y</div><span className="partner-eyebrow">YREL DRIVER & PARTNER APP</span>
      {registrationPending ? <>
        <h1>Verify Mobile Number</h1><p>Your Partner account has been created. Enter the SMS OTP sent to your mobile number to continue.</p>
        {!otpSent ? <button className="partner-primary" disabled={busy} onClick={() => void sendPartnerRegistrationOtp()}>{busy ? "Please wait…" : "Send Verification OTP by SMS"}</button> : <>
          <label>6-digit SMS OTP</label>
          <input style={{display:"block",width:"100%",minHeight:58,boxSizing:"border-box",padding:"14px 16px",fontSize:22,letterSpacing:8,textAlign:"center",borderRadius:16}} value={otp} onChange={e=>setOtp(e.target.value.replace(/\D/g,"").slice(0,6))} placeholder="Enter OTP" inputMode="numeric" autoComplete="one-time-code" maxLength={6}/>
          <button className="partner-primary" disabled={busy || otp.length!==6} onClick={() => void verifyPartnerRegistrationOtp()}>{busy ? "Verifying…" : "Verify OTP"}</button>
          <button className="partner-link" type="button" disabled={busy} onClick={() => {setOtp("");void sendPartnerRegistrationOtp();}}>Resend OTP</button>
        </>}
        <p className="partner-hint">After phone verification, complete your Partner profile. Your account still requires YREL Admin approval before trips.</p>
      </> : <>
        <h1>{authStep === "phone" ? "Partner Login" : authStep === "login" ? "Verify SMS OTP" : "Create Partner Account"}</h1>
        <label>Mobile number</label><div className="partner-phone-row"><span>+91</span><input value={phone} onChange={e => { setPhone(e.target.value.replace(/\D/g, "").slice(0, 10)); setError(""); }} placeholder="10-digit mobile number" inputMode="numeric" autoComplete="tel-national" maxLength={10}/></div>
        
        {authStep === "login" && <><p>Verify your registered Partner mobile number with SMS OTP.</p>{!otpSent ? <button className="partner-primary" disabled={busy || !normalizedPhone(phone)} onClick={() => void sendPartnerLoginOtp()}>{busy ? "Sending OTP…" : "Send Verification OTP by SMS"}</button> : <><label>6-digit SMS OTP</label><input style={{display:"block",width:"100%",minHeight:58,boxSizing:"border-box",padding:"14px 16px",fontSize:22,letterSpacing:8,textAlign:"center",borderRadius:16}} value={otp} onChange={e=>setOtp(e.target.value.replace(/\D/g,"").slice(0,6))} placeholder="Enter OTP" inputMode="numeric" autoComplete="one-time-code" maxLength={6}/><button className="partner-primary" disabled={busy || otp.length!==6} onClick={() => void verifyPartnerLoginOtp()}>{busy ? "Verifying…" : "Verify & Login"}</button><button className="partner-link" type="button" disabled={busy} onClick={() => {setOtp("");void sendPartnerLoginOtp();}}>Resend OTP</button></>}</>}
        {authStep === "register" && <>
          <label>Full name</label><input style={{display:"block",width:"100%",minHeight:58,boxSizing:"border-box",padding:"14px 16px",fontSize:18,borderRadius:16}} value={fullName} onChange={e => setFullName(e.target.value)} placeholder="Your full name" autoComplete="name"/>
          <label>Email ID</label><input style={{display:"block",width:"100%",minHeight:58,boxSizing:"border-box",padding:"14px 16px",fontSize:18,borderRadius:16}} type="email" required value={email} onChange={e => setEmail(e.target.value)} placeholder="Email address" autoComplete="email"/>
          <label>Create 4-digit Passcode</label><input style={{display:"block",width:"100%",minHeight:58,boxSizing:"border-box",padding:"14px 16px",fontSize:18,borderRadius:16}} type="password" inputMode="numeric" maxLength={4} value={password} onChange={e => setPassword(e.target.value.replace(/\D/g, "").slice(0, 4))} placeholder="Create 4-digit passcode" autoComplete="new-password"/>
          <label>Confirm Passcode</label><input style={{display:"block",width:"100%",minHeight:58,boxSizing:"border-box",padding:"14px 16px",fontSize:18,borderRadius:16}} type="password" inputMode="numeric" maxLength={4} value={confirmPassword} onChange={e => setConfirmPassword(e.target.value.replace(/\D/g, "").slice(0, 4))} placeholder="Re-enter 4-digit passcode" autoComplete="new-password"/>
          <button className="partner-primary" disabled={busy} onClick={() => void registerPartnerAccount()}>{busy ? "Please wait…" : "Create Account"}</button>
        </>}
        {authStep === "login" && <button className="partner-link" type="button" onClick={() => { setAuthStep("register"); setError(""); }}>New partner? Create an account</button>}{authStep === "register" && <button className="partner-link" onClick={() => { setAuthStep("login"); setPassword(""); setConfirmPassword(""); setError(""); }}>Back to login</button>}
      </>}
      {error && <p className="partner-error">{error}</p>}</section></main>;

  const partnerKycIncomplete = !!profile && (!profile.profile_photo_path || !profile.license_front_path || !profile.license_back_path || (profile.driver_type === "cab_driver" && (!profile.rc_document_path || !profile.bank_proof_path)));
  if (!profile || (profile.approval_status !== "approved" && partnerKycIncomplete)) return <main className="partner-auth"><section className="partner-card partner-form"><div className="partner-logo">Y</div><span className="partner-eyebrow">PARTNER KYC REGISTRATION</span><h1>Complete your profile</h1><p>Submit your details and documents. YREL Admin will review your application before activation.</p>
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
    {driverType === "cab_driver" && <><label>Vehicle type</label><select value={vehicleType} onChange={e => setVehicleType(e.target.value)}><option>Hatchback</option><option>Sedan</option><option>MPV</option><option>SUV</option></select><label>Vehicle registration number</label><input value={vehicleNumber} onChange={e => setVehicleNumber(e.target.value.toUpperCase())} placeholder="KA 01 AB 1234"/><label>RC / mParivahan proof</label><input type="file" accept="image/*,application/pdf" capture="environment" onChange={e => setRcDocument(e.target.files?.[0] || null)}/><label>Bank passbook / cancelled cheque</label><input type="file" accept="image/*,application/pdf" capture="environment" onChange={e => setBankProof(e.target.files?.[0] || null)}/></>}
    {driverType === "spare_driver" && <><label>Gear type</label><select value={gearType} onChange={e => setGearType(e.target.value)}><option>Manual</option><option>Automatic</option></select></>}
    <p className="partner-hint">Police verification and medical fitness documents can be added later. Your profile starts pending and offline.</p>
    <button className="partner-primary" disabled={busy} onClick={() => void registerProfile()}>{busy ? "Uploading & submitting…" : "Submit KYC for approval"}</button>{error && <p className="partner-error">{error}</p>}<button className="partner-link" onClick={() => void supabase.auth.signOut()}>Sign out</button></section></main>;

  if (profile.approval_status !== "approved") return <main className="partner-auth"><section className="partner-card"><div className="partner-logo"><ShieldCheck/></div><span className="partner-eyebrow">YREL PARTNER VERIFICATION</span><h1>Approval pending</h1><p>Your {profile.driver_type === "cab_driver" ? "Cab Driver" : "Spare Driver"} profile has been submitted. You can start receiving trips after YREL Admin approves your account.</p><div className="partner-pending">Status: {profile.approval_status}</div><button className="partner-primary" onClick={() => void loadPartner()}><RefreshCw size={17}/> Check approval</button><button className="partner-link" onClick={() => void supabase.auth.signOut()}>Sign out</button>{error && <p className="partner-error">{error}</p>}</section></main>;

  const active = bookings.filter(b => !["completed","cancelled"].includes(b.status));
  const history = bookings.filter(b => ["completed","cancelled"].includes(b.status));
  const completed = bookings.filter(b => b.status === "completed");
  const completedFare = completed.reduce((s,b)=>s+Number(b.estimated_fare||0),0);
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
  const sendPartnerMapState = () => partnerMapRef.current?.contentWindow?.postMessage({type:"YREL_MAP_UPDATE",driver:driverLocation,pickup:activeMapDetails.pickup_lat!=null?{lat:activePickupLatitude,lng:activePickupLongitude}:null,drop:(activeMapDetails.drop_lat!=null||activeMapDetails.dropoff_lat!=null)?{lat:dropLat,lng:dropLng}:null},window.location.origin);

  const renderTrip = (b:Booking, actions=true) => <article className="partner-trip" key={b.id}>
    <div className="partner-trip-top"><b>{b.booking_code}</b><span className={"partner-status status-"+b.status}>{b.status.replaceAll("_"," ")}</span></div>
    <div className="partner-route"><p><MapPin/><span><small>PICKUP</small>{b.pickup}</span></p><p><MapPin/><span><small>DROP</small>{b.dropoff||"—"}</span></p></div>
    <div className="partner-trip-meta"><span>{b.vehicle_type||b.service_type}</span><b>₹{Number(b.estimated_fare||0).toLocaleString("en-IN")}</b></div>
    {b.scheduled_at&&<small className="partner-date">Scheduled · {new Date(b.scheduled_at).toLocaleString("en-IN")}</small>}
    {actions&&<div className="partner-actions">{b.status==="assigned"&&<button onClick={()=>void updateStatus(b,"accepted")} disabled={busy}>Accept</button>}{["assigned","accepted"].includes(b.status)&&<button onClick={()=>void updateStatus(b,"in_progress")} disabled={busy}>Start trip</button>}{b.status==="in_progress"&&<button onClick={()=>void updateStatus(b,"completed")} disabled={busy}>Complete trip</button>}</div>}
  </article>;
  if (activeTrip) {
    const d=activeTrip.booking_details||{};
    const pLat=Number(d.pickup_lat),pLng=Number(d.pickup_lng),dLat=Number(d.drop_lat??d.dropoff_lat),dLng=Number(d.drop_lng??d.dropoff_lng);
    const sendTripMap=()=>partnerMapRef.current?.contentWindow?.postMessage({type:"YREL_MAP_UPDATE",driver:driverLocation,pickup:Number.isFinite(pLat)&&d.pickup_lat!=null?{lat:pLat,lng:pLng}:null,drop:Number.isFinite(dLat)&&(d.drop_lat!=null||d.dropoff_lat!=null)?{lat:dLat,lng:dLng}:null,route:tripGpsPath.map(x=>[x.lng,x.lat])},window.location.origin);
    return <main className="partner-app" style={{minHeight:"100dvh"}}>
      <header className="partner-header"><div className="partner-logo small">Y</div><div><b>YREL PARTNER · ACTIVE TRIP</b><small>{activeTrip.booking_code}</small></div></header>
      <section style={{padding:16,paddingBottom:28}}>
        <div className="partner-trip-top"><b>{activeTrip.booking_code}</b><span className={"partner-status status-"+activeTrip.status}>{activeTrip.status.replaceAll("_"," ")}</span></div>
        <div className="partner-route" style={{userSelect:"none"}}><p><MapPin/><span style={{userSelect:"none"}}><small>PICKUP</small>{activeTrip.pickup}</span><button type="button" className="partner-outline" onClick={()=>void navigator.clipboard.writeText(activeTrip.pickup)}>Copy pickup</button></p><p><MapPin/><span style={{userSelect:"none"}}><small>DROP</small>{activeTrip.dropoff||"—"}</span><button type="button" className="partner-outline" onClick={()=>void navigator.clipboard.writeText(activeTrip.dropoff||"")}>Copy drop</button></p></div>
        <div className="partner-detail-row"><small>Customer</small><b>{d.customer_name||"YREL Customer"}</b></div>
        {d.customer_phone&&<a className="partner-primary" style={{display:"block",textAlign:"center",textDecoration:"none",padding:14}} href={"tel:"+d.customer_phone}>Call Customer</a>}
        <div className="partner-map-card" style={{marginTop:14}}><div className="partner-map-top"><b>LIVE NAVIGATION · OPENSTREETMAP</b></div><iframe ref={partnerMapRef} title="YREL active trip live map" src="/partner-map.html" onLoad={sendTripMap} style={{width:"100%",height:340,border:0}}/><div className="partner-map-caption">{driverLocation?"GPS active":"Waiting for GPS"} · {tripGpsPath.length} GPS points</div></div>
        <div className="partner-quick-stats"><article><span>ETA</span><b>{tripEta==null?"—":tripEta+" min"}</b></article><article><span>Distance</span><b>{tripDistance==null?"—":tripDistance.toFixed(1)+" km"}</b></article></div>
        {activeTrip.status==="accepted"&&<button className="partner-primary" style={{width:"100%",marginTop:16}} disabled={busy} onClick={()=>void updateStatus(activeTrip,"driver_arrived")}>Arrived</button>}
        {activeTrip.status==="driver_arrived"&&<button className="partner-primary" style={{width:"100%",marginTop:16}} disabled={busy} onClick={()=>void updateStatus(activeTrip,"in_progress")}>Start Trip</button>}
        {activeTrip.status==="in_progress"&&<label style={{display:"block",marginTop:14}}>Payment mode<select value={String(d.payment_mode||"Cash")} onChange={e=>{const details={...(activeTrip.booking_details||{}),payment_mode:e.target.value};setActiveTrip({...activeTrip,booking_details:details});void supabase.from("bookings").update({booking_details:details}).eq("id",activeTrip.id).eq("assigned_driver_id",session.user.id);}} style={{display:"block",width:"100%",padding:12,borderRadius:12,border:"1px solid #ddd",marginTop:6}}><option>Cash</option><option>UPI</option></select></label>}
        {activeTrip.status==="in_progress"&&<button className="partner-primary" style={{width:"100%",marginTop:16}} disabled={busy} onClick={()=>void finishActiveTrip(activeTrip)}>Complete Trip</button>}
        <button className="partner-outline" style={{width:"100%",marginTop:10}} disabled={busy} onClick={()=>void cancelActiveTrip(activeTrip)}>Cancel Trip · Reason required</button>
        {error&&<p className="partner-error">{error}</p>}
      </section>
    </main>;
  }
  return <main className="partner-app">
    <header className="partner-header"><div className="partner-logo small">Y</div><div><b>YREL PARTNER</b><small>{profile.driver_type==="cab_driver"?"CAB DRIVER":"SPARE DRIVER"} · PARTNER HUB</small></div><button onClick={()=>{setTab("account");setAccountPage("notifications");}} aria-label="Notifications"><Bell/><i>2</i></button></header>
    <div className="partner-shell">
      {tab==="home"&&<>
        <section className="partner-greeting"><div><span>WELCOME BACK</span><h1>Hello, {profile.full_name?.split(" ")[0]||"Partner"} 👋</h1><p>Your next ride starts with one tap.</p></div><div className="partner-avatar">{(profile.full_name||"Y").slice(0,1).toUpperCase()}</div></section>
        <button type="button" onClick={()=>void sendPartnerSos()} disabled={busy} style={{width:"100%",margin:"10px 0 16px",minHeight:48,border:0,borderRadius:14,background:"#b3261e",color:"#fff",fontWeight:800,letterSpacing:.4}}> {busy ? "SENDING SOS…" : "SOS · EMERGENCY HELP"}</button>
        <section className={"partner-presence "+(profile.is_online?"is-online":"is-offline")}><div><span className="presence-pulse"/><div><b>{profile.is_online?"YOU’RE ONLINE":"YOU’RE OFFLINE"}</b><small>{profile.is_online?"Visible for nearby trip requests":"Switch on to start receiving nearby trips"}</small></div></div><button onClick={()=>void toggleOnline()} disabled={presenceBusy} className={profile.is_online?"presence-off":"presence-on"}><Power size={17}/>{presenceBusy?"Please wait…":profile.is_online?"Go Offline":"Go Online"}</button></section>
        <section className="partner-map-card"><div className="partner-map-top"><div><span className="partner-kicker">LIVE DRIVER MAP</span><h2>Your location</h2></div><button onClick={()=>void toggleOnline()}><LocateFixed size={17}/> Locate me</button></div><iframe ref={partnerMapRef} title="YREL driver map" src={mapSrc} loading="lazy" onLoad={sendPartnerMapState}/><div className="partner-map-caption"><span className={profile.is_online?"map-live-dot":""}/>{driverLocation?"GPS active · "+driverLocation.lat.toFixed(4)+", "+driverLocation.lng.toFixed(4):"Allow location access to share your live position"}<a href="https://www.openstreetmap.org/" target="_blank" rel="noreferrer">Open map ↗</a></div></section>
        {walletAmount<0&&<button className="partner-wallet-alert" onClick={()=>setTab("earnings")}><Wallet/><span><b>Wallet balance ₹{walletAmount.toFixed(2)}</b><small>{walletAmount< -200?"Recharge required to go online":"Within your credit limit"}</small></span><ChevronRight/></button>}
        <section className="partner-quick-stats"><article><span>Today’s trips</span><b>{completed.filter(b=>new Date(b.created_at).toDateString()===today.toDateString()).length}</b><small>Completed</small></article><article><span>This month</span><b>₹{monthFare.toLocaleString("en-IN")}</b><small>Trip estimate*</small></article><article><span>Active trips</span><b>{active.length}</b><small>In progress</small></article></section>
        <section className="partner-panel partner-nearby"><div className="partner-panel-head"><div><span className="partner-kicker">NEW OPPORTUNITIES</span><h2><RadioTower/> Nearby requests</h2><p>Instant bookings within 15 km</p></div><span className="partner-count">{nearby.length}</span></div>{!profile.is_online?<div className="partner-empty"><Power/><b>You’re offline</b><span>Go online to see nearby bookings.</span></div>:nearby.length===0?<div className="partner-empty"><CarFront/><b>No requests nearby</b><span>New eligible bookings will appear here.</span></div>:nearby.map(b=><article className="partner-trip" key={b.id}><div className="partner-trip-top"><b>{b.booking_code}</b><span className="partner-status">{b.distance_km.toFixed(1)} km away</span></div><div className="partner-route"><p><MapPin/><span><small>PICKUP</small>{b.pickup}</span></p><p><MapPin/><span><small>DROP</small>{b.dropoff||"—"}</span></p></div><div className="partner-trip-meta"><span>{b.vehicle_type||b.service_type}</span><b>₹{Number(b.estimated_fare||0).toLocaleString("en-IN")}</b></div><div className="partner-actions"><button onClick={()=>void acceptNearbyBooking(b)} disabled={busy}><CheckCircle2/> Accept trip</button></div></article>)}</section>
        <section className="partner-panel"><div className="partner-panel-head"><div><span className="partner-kicker">YOUR SCHEDULE</span><h2>Active trips</h2></div><button onClick={()=>setTab("trips")}>View all <ChevronRight size={16}/></button></div>{active.length?active.slice(0,2).map(b=>renderTrip(b)): <div className="partner-empty"><CarFront/><b>No active trips</b><span>Your accepted rides appear here.</span></div>}</section>
      </>}
      {tab==="earnings"&&<><section className="partner-page-title"><span className="partner-kicker">MONEY & PAYOUTS</span><h1>Earnings & Wallet</h1><p>Track trip earnings and wallet activity.</p></section><section className="partner-earning-hero"><span>COMPLETED TRIP ESTIMATE*</span><strong>₹{completedFare.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}</strong><div><span>This month</span><b>₹{monthFare.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}</b></div></section><section className="partner-panel"><div className="partner-panel-head"><div><span className="partner-kicker">DRIVER WALLET</span><h2><Wallet/> Available balance</h2></div><button onClick={()=>void loadPartner()}><RefreshCw size={17}/></button></div><div className="partner-wallet-balance"><span>AVAILABLE BALANCE</span><strong>₹{walletAmount.toLocaleString("en-IN",{minimumFractionDigits:2,maximumFractionDigits:2})}</strong><small>{wallet?.is_online_blocked||walletAmount< -200?"Online access blocked · Recharge required":walletAmount<0?"Within the ₹200 negative limit":"Wallet active"}</small></div><div className="partner-recharge-row"><div><b>Wallet recharge</b><small>Minimum recharge ₹100</small></div><button disabled title="Payment gateway details will be connected later">Recharge wallet</button></div><div className="partner-wallet-rule">Negative balance is allowed up to ₹200. Below −₹200, online access is paused. A successful recharge restores access automatically.</div><h3 className="partner-wallet-title">Wallet history & deductions</h3>{walletTransactions.length===0?<div className="partner-empty"><Wallet/><b>No wallet activity yet</b><span>Recharges and commission deductions appear here.</span></div>:walletTransactions.map(t=><article className="partner-wallet-row" key={t.id}><div><b>{t.transaction_type.replaceAll("_"," ")}</b><small>{new Date(t.created_at).toLocaleString("en-IN")} · {t.description||"Wallet transaction"}</small></div><div><strong className={["recharge","refund","credit"].includes(t.transaction_type)?"credit":"debit"}>{["recharge","refund","credit"].includes(t.transaction_type)?"+":"−"}₹{Number(t.amount).toFixed(2)}</strong><small>Balance ₹{Number(t.balance_after).toFixed(2)}</small></div></article>)}</section><p className="partner-footnote">*Trip estimates are not confirmed driver payouts.</p><button className="partner-primary" onClick={()=>setTab("invoices")}>My Invoices</button></>}
      {tab==="invoices"&&<><section className="partner-page-title"><span className="partner-kicker">YREL PLATFORM FEES</span><h1>My Invoices</h1><p>Download monthly subscription and lead-fee invoices.</p></section><section className="partner-panel">{walletTransactions.filter(t=>["subscription","lead_fee","commission"].includes(t.transaction_type.toLowerCase()) || /subscription|lead fee/i.test(t.description||"")).length===0?<div className="partner-empty"><Wallet/><b>No platform invoices yet</b><span>Monthly subscription and lead-fee invoices will appear here.</span></div>:walletTransactions.filter(t=>["subscription","lead_fee","commission"].includes(t.transaction_type.toLowerCase()) || /subscription|lead fee/i.test(t.description||"")).map(t=><article className="partner-wallet-row" key={t.id}><div><b>{/subscription/i.test(t.transaction_type+" "+(t.description||""))?"Monthly Subscription":"Lead Fee · "+(t.reference_id||"Booking")}</b><small>{new Date(t.created_at).toLocaleDateString("en-IN")} · {t.payment_status}</small></div><div><strong>₹{Number(t.amount).toFixed(2)} + GST</strong><button className="partner-link" onClick={()=>downloadPlatformInvoice(t)}>Download Invoice</button></div></article>)}</section></>}
      {tab==="trips"&&<><section className="partner-page-title"><span className="partner-kicker">YOUR BOOKINGS</span><h1>My trips</h1><p>Manage current rides and review trip history.</p></section><div className="partner-filter"><button className={tripFilter==="active"?"active":""} onClick={()=>setTripFilter("active")}>Active <b>{active.length}</b></button><button className={tripFilter==="completed"?"active":""} onClick={()=>setTripFilter("completed")}>History <b>{history.length}</b></button><button className={tripFilter==="all"?"active":""} onClick={()=>setTripFilter("all")}>All <b>{bookings.length}</b></button></div><section className="partner-panel">{loading&&<p>Loading trips…</p>}{visibleTrips.length===0&&!loading?<div className="partner-empty"><CarFront/><b>No trips found</b><span>Your bookings appear here.</span></div>:visibleTrips.map(b=>renderTrip(b,tripFilter==="active"))}</section></>}
      {tab==="rewards"&&<><section className="partner-page-title"><span className="partner-kicker">YREL PARTNER CLUB</span><h1>Rewards & progress</h1><p>Your driving milestones.</p></section><section className="partner-reward-hero"><div className="partner-reward-medal">★</div><span>COMPLETED TRIPS</span><strong>{completed.length}</strong><small>Your partner journey</small></section><section className="partner-panel"><h2><ShieldCheck/> Partner milestones</h2>{[1,10,50].map(n=><div className="partner-milestone" key={n}><span>{n===1?"🚗":n===10?"⭐":"🏆"}</span><div><b>{n} completed trips</b><small>{completed.length>=n?"Milestone achieved":(n-completed.length)+" trips to go"}</small></div><em>{completed.length>=n?"UNLOCKED":"IN PROGRESS"}</em></div>)}<p className="partner-footnote">Rewards and incentive payouts will appear when enabled by YREL Admin.</p></section></>}
      {tab==="account"&&<><section className="partner-account-head"><div className="partner-avatar large">{(profile.full_name||"Y").slice(0,1).toUpperCase()}</div><div><h1>{profile.full_name||"YREL Partner"}</h1><p>{profile.driver_type==="cab_driver"?"Cab Driver":"Spare Driver"} · <span>Approved partner</span></p><small>{profile.phone||session.user.phone||"Mobile number"}</small></div></section>{accountPage==="menu"?<section className="partner-panel partner-account-menu">{[["profile","Personal profile","Name, mobile and licence details"],["vehicle","Vehicle & work details","Vehicle type, registration and gear"],["documents","Documents & verification","Licence and approval status"],["notifications","Notifications","Booking and account updates"],["help","Help & support","Get help with trips and payments"],["settings","Settings","App preferences and permissions"]].map(item=><button key={item[0]} onClick={()=>setAccountPage(item[0] as any)}><span><b>{item[1]}</b><small>{item[2]}</small></span><ChevronRight/></button>)}<button className="partner-logout" onClick={()=>void supabase.auth.signOut()}><span><b>Sign out</b><small>Securely log out of YREL Partner</small></span><LogOut/></button></section>:<section className="partner-panel"><div className="partner-panel-head"><button className="partner-back" onClick={()=>setAccountPage("menu")}>← Back</button><span className="partner-kicker">ACCOUNT</span></div>{accountPage==="profile"&&<><h2>Personal profile</h2><div className="partner-detail-row"><small>Full name</small><b>{profile.full_name||"—"}</b></div><div className="partner-detail-row"><small>Mobile number</small><b>{profile.phone||session.user.phone||"—"}</b></div><div className="partner-detail-row"><small>Email</small><b>{session.user.email||"—"}</b></div></>}{accountPage==="vehicle"&&<><h2>Vehicle & work details</h2><div className="partner-detail-row"><small>Vehicle type</small><b>{profile.vehicle_type||"Not applicable"}</b></div><div className="partner-detail-row"><small>Registration</small><b>{profile.vehicle_number||"—"}</b></div><div className="partner-detail-row"><small>Transmission</small><b>{profile.gear_type||"—"}</b></div></>}{accountPage==="documents"&&<><h2>Documents & verification</h2><div className="partner-detail-row"><small>Driving licence</small><b>{profile.license_number||"—"}</b></div><div className="partner-detail-row"><small>Approval status</small><b>{profile.approval_status}</b></div></>}{accountPage==="notifications"&&<><h2>Notifications</h2><div className="partner-empty"><Bell/><b>You’re all caught up</b><span>New booking and account updates appear here.</span></div></>}{accountPage==="help"&&<><h2>Help & support</h2><a className="partner-help-link" href="mailto:support@aviswa.in">Email support</a><div className="partner-help-topic"><b>Can’t go online?</b><p>Enable GPS permission and ensure wallet balance is not below −₹200.</p></div><div className="partner-help-topic"><b>Booking not appearing?</b><p>Keep the app open, enable GPS and switch status to Online.</p></div></>}{accountPage==="settings"&&<><h2>Settings</h2><div className="partner-detail-row"><small>Location permission</small><b>Required while online</b></div><div className="partner-detail-row"><small>Map provider</small><b>OpenStreetMap</b></div><div className="partner-detail-row"><small>Language</small><b>English</b></div></>}</section>}</>}
    </div>
    <nav className="partner-bottom-nav"><button className={tab==="home"?"active":""} onClick={()=>setTab("home")}><House/><span>Home</span></button><button className={tab==="earnings"?"active":""} onClick={()=>setTab("earnings")}><Wallet/><span>Earnings</span></button><button className={tab==="rewards"?"active":""} onClick={()=>setTab("rewards")}><Trophy/><span>Rewards</span></button><button className={tab==="trips"?"active":""} onClick={()=>setTab("trips")}><ClipboardList/><span>My Trips</span></button><button className={tab==="account"?"active":""} onClick={()=>setTab("account")}><UserRound/><span>Account</span></button></nav>
    {incomingBooking&&<div style={{position:"fixed",inset:0,zIndex:9999,background:"rgba(20,20,20,.82)",display:"grid",placeItems:"center",padding:18}}>
      <section style={{background:"#fff",borderRadius:24,padding:22,width:"100%",maxWidth:440,boxSizing:"border-box",boxShadow:"0 18px 60px rgba(0,0,0,.35)"}}>
        <div style={{display:"flex",justifyContent:"space-between",alignItems:"center"}}><b style={{color:"#e85b16",letterSpacing:1}}>NEW BOOKING</b><strong style={{color:"#c62828"}}>{bookingAlertSeconds}s</strong></div>
        <h2 style={{fontSize:25,margin:"12px 0"}}>{incomingBooking.booking_code}</h2>
        <p><b>Pickup</b><br/>{incomingBooking.pickup}</p><p><b>Drop</b><br/>{incomingBooking.dropoff||"—"}</p>
        <div style={{display:"flex",justifyContent:"space-between",fontSize:18,margin:"18px 0"}}><b>₹{Number(incomingBooking.estimated_fare||0).toLocaleString("en-IN")}</b><b>{String(incomingBooking.booking_details?.distance_km||incomingBooking.booking_details?.distance||"—")} km</b></div>
        <div style={{display:"flex",gap:10}}><button className="partner-outline" style={{flex:1}} onClick={()=>setIncomingBooking(null)}>Reject</button><button className="partner-primary" style={{flex:1}} onClick={()=>void acceptNearbyBooking(incomingBooking)} disabled={busy}>ACCEPT</button></div>
        <small style={{display:"block",marginTop:12,textAlign:"center"}}>Request closes automatically when the timer ends.</small>
      </section>
    </div>}
    <footer className="partner-footer">YREL Partner App · Safe rides. Better journeys.</footer>{error&&<div className="partner-toast">{error}<button onClick={()=>setError("")}>×</button></div>}
  </main>;
}