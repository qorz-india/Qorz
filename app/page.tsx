
"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Capacitor } from "@capacitor/core";
import { App as CapacitorApp } from "@capacitor/app";
import { Geolocation } from "@capacitor/geolocation";
import { PushNotifications } from "@capacitor/push-notifications";
import { jsPDF } from "jspdf";
import { supabase } from "@/lib/supabase";
import PlatformInstallOptions from "./components/PlatformInstallOptions";
import {
  ArrowRight, ArrowDownUp, CarFront, CarTaxiFront, Car, BusFront, Check, Clock3, MapPin, Menu, ShieldCheck,
  UserRound, X, Navigation, CalendarDays, LogOut, Loader2, Users, ChevronRight,
  Home as HomeIcon, ClipboardList, Bell, Headphones, BookOpen, FileText, Ban, ArrowLeft, Phone, MessageCircle, Mail, BadgeCheck
} from "lucide-react";


const QORZ_OSM_ATTRIBUTION = "OpenStreetMap contributors";
function ensureQorzShortbread(L: any, map: any) {
  const layer = L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
    attribution: QORZ_OSM_ATTRIBUTION,
    subdomains: ["a", "b", "c"],
    maxZoom: 19,
    crossOrigin: true,
    updateWhenIdle: true,
    keepBuffer: 2
  });
  layer.addTo(map);
  return layer;
}

type Service = "cab" | "driver" | "rental";
type Area = "city" | "outstation";
type Ride =
  | "Auto"
  | "Hatchback"
  | "Sedan"
  | "Ertiga"
  | "Crysta"
  | "MPV"
  | "SUV";

type Place = {
  name: string;
  label: string;
  lat: number;
  lon: number;
  city?: string;
  state?: string;
  country?: string;
};

type Booking = {
  id: string;
  booking_code: string;
  service_type: string;
  vehicle_type: string | null;
  pickup: string;
  dropoff: string | null;
  scheduled_at: string | null;
  estimated_fare: number;
  status: string;
  created_at: string;
  payment_amount?: number | null;
  final_fare?: number | null;
  distance_km?: number | null;
  payment_method?: string | null;
  booking_details?: Record<string, unknown>;
};

type Customer = {
  id: string;
  customer_code: string;
  full_name: string;
  phone: string | null;
  phone_verified: boolean;
  gender: "male" | "female" | "prefer_not_to_say" | null;
  date_of_birth: string | null;
  email: string | null;
};

type SeatShareTrip = {
  id: string;
  driver_user_id: string;
  pickup: string;
  dropoff: string;
  departure_at: string;
  total_seats: number;
  available_seats: number;
  fare_per_seat: number;
  status: string;
};

type SeatShareBooking = {
  id: string;
  booking_code: string;
  trip_id: string;
  seats_booked: number;
  fare_per_seat: number;
  total_fare: number;
  status: string;
  created_at: string;
  seat_share_trips?: {
    pickup: string;
    dropoff: string;
    departure_at: string;
  } | null;
};

const PHONE_STORAGE_KEY = "qorz_pending_customer_phone";
const BOOKING_DRAFT_STORAGE_KEY = "qorz_booking_draft_v1";
const SAVED_LOCATIONS_KEY = "qorz_saved_locations_v1";

const CITY_CAB: Record<string, { min: number; nonAc: number; ac: number }> = {
  Hatchback: { min: 105, nonAc: 18, ac: 22 },
  Sedan: { min: 119, nonAc: 20, ac: 24 },
  Ertiga: { min: 159, nonAc: 22, ac: 25 },
  Crysta: { min: 179, nonAc: 26, ac: 28 },
};

const OUTSTATION: Record<string, { round: number; one: number; bata: number }> = {
  Hatchback: { round: 12, one: 15, bata: 300 },
  Sedan: { round: 13, one: 16, bata: 350 },
  Ertiga: { round: 16, one: 18, bata: 400 },
  Crysta: { round: 20, one: 25, bata: 500 },
};

const RENTAL_CITY: Record<
  string,
  { fares: number[]; kmPerHour: number; extraKm: number; extraHour: number }
> = {
  Hatchback: { fares: [1150, 2150, 3150], kmPerHour: 10, extraKm: 18, extraHour: 250 },
  Sedan: { fares: [1300, 2400, 3500], kmPerHour: 10, extraKm: 20, extraHour: 275 },
  MPV: { fares: [1650, 3050, 4450], kmPerHour: 10, extraKm: 22, extraHour: 350 },
  SUV: { fares: [1900, 3500, 5100], kmPerHour: 10, extraKm: 26, extraHour: 400 },
};

const RENTAL_CITY_PACKAGES = [
  { hours: 4, km: 40 },
  { hours: 8, km: 80 },
  { hours: 12, km: 120 },
];

const DRIVER_VEHICLES = ["Hatchback", "Sedan", "SUV"];

const money = (n: number) =>
  `₹${Math.round(n).toLocaleString("en-IN")}`;

const displayVehicleName = (value?: string | null) => {
  if (!value) return value;
  const normalized = value.trim().toLowerCase();
  return normalized === "crysta" || normalized === "innova" || normalized === "innova crysta" ? "Innova (Crysta)" : value;
};

const normalizeCity = (value?: string) =>
  (value || "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .trim()
    .toLocaleLowerCase("en-IN")
    .replace(/[^\p{L}\p{N}]+/gu, " ")
    .replace(/\s+/g, " ");

const getAutoCabArea = (
  pickup: Place | null,
  drop: Place | null
): Area | null => {
  if (!pickup || !drop) return null;

  const pickupState = normalizeCity(pickup.state);
  const dropState = normalizeCity(drop.state);

  // Different known states are always outstation.
  if (pickupState && dropState && pickupState !== dropState) {
    return "outstation";
  }

  const canonicalCity = (value?: string) => {
    const city = normalizeCity(value);
    if (
      city === "bengaluru" ||
      city === "bangalore" ||
      city === "bengaluru urban" ||
      city === "bangalore urban"
    ) {
      return "bengaluru";
    }
    return city;
  };

  const pickupCity = canonicalCity(pickup.city);
  const dropCity = canonicalCity(drop.city);

  const toRadians = (value: number) => (value * Math.PI) / 180;
  const lat1 = toRadians(pickup.lat);
  const lat2 = toRadians(drop.lat);
  const deltaLat = toRadians(drop.lat - pickup.lat);
  const deltaLon = toRadians(drop.lon - pickup.lon);
  const haversine =
    Math.sin(deltaLat / 2) ** 2 +
    Math.cos(lat1) * Math.cos(lat2) *
      Math.sin(deltaLon / 2) ** 2;
  const straightKm =
    6371 * 2 *
    Math.atan2(Math.sqrt(haversine), Math.sqrt(1 - haversine));

  // Treat two points inside Bengaluru urban coordinates as City Local,
  // even if Photon returns different locality/city labels (e.g. Hebbal).
  if (isBengaluruUrban(pickup) && isBengaluruUrban(drop)) {
    return "city";
  }

  // Keep the explicit city-name rule as a fallback for long Bengaluru routes.
  if (pickupCity === "bengaluru" && dropCity === "bengaluru") {
    return "city";
  }

  // Different known cities are outstation regardless of distance.
  if (pickupCity && dropCity && pickupCity !== dropCity) {
    return "outstation";
  }

  // Other same-city routes (and routes with incomplete city metadata)
  // use the agreed 35 km local threshold.
  return straightKm <= 35 ? "city" : "outstation";
};

const isIndia = (lat: number, lon: number) =>
  lat >= 6 && lat <= 38.5 && lon >= 68 && lon <= 97.5;

// A coordinate-based Bengaluru urban check prevents Photon from treating
// localities such as Hebbal, KR Puram and Electronic City as separate cities.
const isBengaluruUrban = (place: Place | null) =>
  Boolean(
    place &&
      place.lat >= 12.70 &&
      place.lat <= 13.30 &&
      place.lon >= 77.25 &&
      place.lon <= 77.95
  );

const isAirportPlace = (place: Place | null) => {
  if (!place) return false;

  const value = `${place.name} ${place.label}`.toLowerCase();

  return (
    value.includes("airport") ||
    value.includes(" ವಿಮಾನ ನಿಲ್ದಾಣ")
  );
};

const localDateString = () => {
  const d = new Date();
  const year = d.getFullYear();
  const month = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");

  return `${year}-${month}-${day}`;
};

const matchesRouteLocation = (
  tripLocation: string,
  selectedLocation: Place
) => {
  const trip = normalizeCity(tripLocation);
  const selectedLabel = normalizeCity(selectedLocation.label);
  const selectedName = normalizeCity(selectedLocation.name);
  const selectedCity = normalizeCity(selectedLocation.city);

  if (!trip) return false;

  return (
    trip === selectedLabel ||
    trip === selectedName ||
    (selectedLabel.length >= 4 && trip.includes(selectedLabel)) ||
    (selectedName.length >= 4 && trip.includes(selectedName)) ||
    (selectedCity.length >= 3 &&
      (trip === selectedCity || trip.includes(selectedCity)))
  );
};

const formatDeparture = (value: string) =>
  new Date(value).toLocaleString("en-IN", {
    day: "numeric",
    month: "short",
    year: "numeric",
    hour: "numeric",
    minute: "2-digit",
  });

const VehicleIcon = ({ vehicle }: { vehicle: string }) => {
  const photoPosition =
    vehicle === "Sedan" ? "50% 0%" :
    vehicle === "SUV" || vehicle === "Ertiga" || vehicle === "MPV" ? "0% 100%" :
    vehicle === "Driver" ? "100% 100%" : "0% 0%";
  return (
    <span
      className="vehicle-photo"
      role="img"
      aria-label={`${vehicle} vehicle photograph`}
      style={{ backgroundPosition: photoPosition }}
    />
  );
};

const RoadAnimation = () => (
  <div className="qorz-road-animation" aria-label="QORZ auto rickshaw, uniformed driver and passenger cab">
    <div className="road-surface"><span className="road-markings" /></div>
    <svg className="road-auto-illustration" viewBox="0 0 150 90" role="img" aria-label="Auto rickshaw">
      <g stroke="#263238" strokeWidth="3" strokeLinejoin="round">
        <path d="M20 59 L27 34 Q31 24 44 24 L83 24 Q94 25 101 39 L111 57 L119 59 L119 70 L17 70 Z" fill="#f6bd19"/>
        <path d="M37 31 L78 31 L89 45 L32 45 Z" fill="#bde7f4"/>
        <path d="M84 31 L96 42 L101 55 L91 55 Z" fill="#bde7f4"/>
        <path d="M15 58 L31 58 M108 58 L124 58" fill="none"/>
        <circle cx="39" cy="70" r="10" fill="#30343b"/><circle cx="39" cy="70" r="4" fill="#d9e0e4"/>
        <circle cx="101" cy="70" r="10" fill="#30343b"/><circle cx="101" cy="70" r="4" fill="#d9e0e4"/>
      </g>
      <path d="M24 22 L39 13 L79 13 L88 23" fill="none" stroke="#d88900" strokeWidth="5" strokeLinecap="round"/>
      <rect x="13" y="49" width="14" height="8" rx="3" fill="#e84b35"/>
    </svg>
    <svg className="road-driver-illustration" viewBox="0 0 100 110" role="img" aria-label="Friendly driver waving">
      <circle cx="48" cy="31" r="18" fill="#b9784c"/>
      <path d="M29 27 Q30 8 48 8 Q67 8 68 27 L61 22 L56 16 L42 19 L34 29 Z" fill="#263238"/>
      <path d="M27 15 Q48 1 69 15 L66 20 L30 20 Z" fill="#fff" stroke="#d9d9d9" strokeWidth="2"/>
      <path d="M39 32 Q48 37 57 32" fill="none" stroke="#5b3428" strokeWidth="2" strokeLinecap="round"/>
      <path d="M35 48 L61 48 L65 55 L31 55 Z" fill="#fff" stroke="#d9d9d9" strokeWidth="2"/>
      <path d="M26 58 Q47 48 69 58 L78 101 L18 101 Z" fill="#fff" stroke="#9da7ad" strokeWidth="3"/>
      <path d="M28 62 L12 45 L7 28" fill="none" stroke="#b9784c" strokeWidth="10" strokeLinecap="round"/>
      <path className="driver-wave-hand" d="M7 28 L3 13 M7 28 L15 12 M7 28 L1 24" fill="none" stroke="#b9784c" strokeWidth="6" strokeLinecap="round"/>
      <path d="M40 29 Q48 34 56 29" fill="none" stroke="#5b3428" strokeWidth="2" strokeLinecap="round"/>
      <circle cx="41" cy="25" r="2" fill="#263238"/><circle cx="56" cy="25" r="2" fill="#263238"/>
    </svg>
    <svg className="road-cab-illustration" viewBox="0 0 170 90" role="img" aria-label="QORZ passenger cab">
      <g stroke="#263238" strokeWidth="3" strokeLinejoin="round">
        <path d="M14 55 L26 34 Q31 26 45 26 L106 26 Q119 27 128 42 L143 55 L153 58 L153 72 L12 72 Z" fill="#fffaf1"/>
        <path d="M37 33 L72 33 L72 50 L28 50 Z" fill="#b9e3f2"/>
        <path d="M78 33 L105 33 Q116 34 123 50 L78 50 Z" fill="#b9e3f2"/>
        <path d="M15 57 L151 57" fill="none"/>
        <circle cx="43" cy="72" r="11" fill="#30343b"/><circle cx="43" cy="72" r="4" fill="#d9e0e4"/>
        <circle cx="123" cy="72" r="11" fill="#30343b"/><circle cx="123" cy="72" r="4" fill="#d9e0e4"/>
      </g>
      <path d="M15 57 L27 57" stroke="#f36a22" strokeWidth="7"/>
      <path d="M130 48 L145 51" stroke="#f36a22" strokeWidth="7"/>
      <path d="M82 18 L119 18" stroke="#f36a22" strokeWidth="5" strokeLinecap="round"/>
    </svg>
  </div>
);

export default function Home() {
  const [service, setService] = useState<Service>("cab");
  const [selectedHomeService, setSelectedHomeService] = useState<Service | null>(null);
  const [area, setArea] = useState<Area>("city");
  const [tripType, setTripType] = useState<"one-way" | "round-trip">(
    "round-trip"
  );
  const [ride, setRide] = useState<Ride>("Sedan");
  const [ac, setAc] = useState<"AC" | "Non-AC">("Non-AC");
  const [editingLocations, setEditingLocations] = useState(false);
  const routeMapRef = useRef<any>(null);
  const placeSearchRequestRef = useRef({ pickup: 0, drop: 0 });
  const placeSearchAbortRef = useRef<{ pickup: AbortController | null; drop: AbortController | null }>({ pickup: null, drop: null });

  const [pickup, setPickup] = useState("");
  const [drop, setDrop] = useState("");
  const [pickupPoint, setPickupPoint] = useState<Place | null>(null);
  const [dropPoint, setDropPoint] = useState<Place | null>(null);
  const [pickupOptions, setPickupOptions] = useState<Place[]>([]);
  const [dropOptions, setDropOptions] = useState<Place[]>([]);
  const [placeSearchLoading, setPlaceSearchLoading] = useState<{ pickup: boolean; drop: boolean }>({ pickup: false, drop: false });
  const [activeSearch, setActiveSearch] = useState<
    "pickup" | "drop" | null
  >(null);

  const [distance, setDistance] = useState<number | null>(null);
  const [eta, setEta] = useState<number | null>(null);
  const [routeGeometry, setRouteGeometry] = useState<[number, number][]>([]);
  const [routeLoading, setRouteLoading] = useState(false);
  const [locating, setLocating] = useState(false);
  const [searchCenter, setSearchCenter] = useState<{
    lat: number;
    lon: number;
  } | null>(null);
  const [currentPosition, setCurrentPosition] = useState<{ lat: number; lon: number } | null>(null);
  const [locationPermissionDenied, setLocationPermissionDenied] = useState(false);

  const [schedule, setSchedule] = useState<"now" | "later">("now");
  const [date, setDate] = useState("");
  const [arrivalDate, setArrivalDate] = useState("");
  const [time, setTime] = useState("");
  const [hours, setHours] = useState(2);
  const [days, setDays] = useState(1);
  const [packageIndex, setPackageIndex] = useState(0);
  const [gear, setGear] = useState<"Manual" | "Automatic">("Manual");
  const [driverVehicle, setDriverVehicle] = useState("Sedan");

  // Seat Sharing state
  const [seatShareMode, setSeatShareMode] = useState(false);
  const [seatCount, setSeatCount] = useState(1);
  const [seatTrips, setSeatTrips] = useState<SeatShareTrip[]>([]);
  const [selectedSeatTrip, setSelectedSeatTrip] =
    useState<SeatShareTrip | null>(null);
  const [seatSearchLoading, setSeatSearchLoading] = useState(false);
  const [seatBookingLoading, setSeatBookingLoading] = useState(false);
  const [seatSearchDone, setSeatSearchDone] = useState(false);
  const [seatBookings, setSeatBookings] = useState<SeatShareBooking[]>([]);

  const [session, setSession] = useState<any>(null);
  const [authReady, setAuthReady] = useState(false);
  const [splashVisible, setSplashVisible] = useState(true);
  const [customer, setCustomer] = useState<Customer | null>(null);
  const [profileLoading, setProfileLoading] = useState(false);
  const [phone, setPhone] = useState("");
  const [authStep, setAuthStep] = useState<"phone" | "login" | "register">("phone");
  const [accountEmail, setAccountEmail] = useState("");
  const [accountPassword, setAccountPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [customerOtp, setCustomerOtp] = useState("");
  const [customerOtpReqId, setCustomerOtpReqId] = useState("");
  const [customerOtpSent, setCustomerOtpSent] = useState(false);
  const [otpResendSeconds, setOtpResendSeconds] = useState(0);
  const [fullName, setFullName] = useState("");
  const [profileGender, setProfileGender] = useState<"male" | "female" | "prefer_not_to_say" | "">("");
  const [profileDob, setProfileDob] = useState("");
  const [profileEmail, setProfileEmail] = useState("");
  const [authOpen, setAuthOpen] = useState(false);
  const [profileSetupOpen, setProfileSetupOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [profileEditMode, setProfileEditMode] = useState(false);
  const [profileNameDraft, setProfileNameDraft] = useState("");
  const [profilePhoneDraft, setProfilePhoneDraft] = useState("");
  const [bookings, setBookings] = useState<Booking[]>([]);
  const [receiptData, setReceiptData] = useState<{booking: Booking; driverName: string; vehicleNo: string; paymentMode: string} | null>(null);
  const [readNotificationKeys, setReadNotificationKeys] = useState<string[]>([]);
  const [bookingFilter, setBookingFilter] = useState<"all" | "active" | "completed" | "cancelled">("active");
  const [trackingBookingId, setTrackingBookingId] = useState<string | null>(null);
  const dismissedTrackingBookingIdRef = useRef<string | null>(null);
  const [trackingRoute, setTrackingRoute] = useState<{lat:number;lng:number}[]>([]);
  const [customerTripOtp, setCustomerTripOtp] = useState("");
  const [customerWaitingClock, setCustomerWaitingClock] = useState(Date.now());
  const [cancellingBookingId, setCancellingBookingId] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [instantSearchBooking, setInstantSearchBooking] = useState<Booking | null>(null);
  const [searchScreenMinimized, setSearchScreenMinimized] = useState(false);
  const [advanceConfirmationBooking, setAdvanceConfirmationBooking] = useState<Booking | null>(null);
  const [instantSearchSeconds, setInstantSearchSeconds] = useState(60);
  const [instantSearchElapsed, setInstantSearchElapsed] = useState(0);
  const [notice, setNotice] = useState("");
  const [pushBanner, setPushBanner] = useState<{ title: string; body: string } | null>(null);
  const [menuOpen, setMenuOpen] = useState(false);
  const [menuSection, setMenuSection] = useState<"list" | "how" | "services" | "privacy" | "terms" | "cancellation" | "saved">("list");
  const [bottomPanel, setBottomPanel] = useState<"support" | "notifications" | "bookings" | "profile" | null>(null);
  const [pinMapTarget, setPinMapTarget] = useState<"pickup" | "drop" | null>(null);
  const [pinMapCoords, setPinMapCoords] = useState<[number, number]>([12.9716, 77.5946]);
  const [savedLocationTarget, setSavedLocationTarget] = useState<"pickup" | "drop" | null>(null);
  const [mapLocationQuery, setMapLocationQuery] = useState("");
  const [draftRestored, setDraftRestored] = useState(false);
  const [savedLocations, setSavedLocations] = useState<Place[]>([]);
  const [language] = useState<"en" | "kn" | "hi">("en");

  useEffect(() => {
    if (!customerOtpSent || otpResendSeconds <= 0) return;
    const timer = window.setInterval(() => {
      setOtpResendSeconds(seconds => Math.max(0, seconds - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [customerOtpSent, otpResendSeconds]);

  useEffect(() => {
    const closeTopScreen = () => {
      if (receiptData) { setReceiptData(null); return true; }
      if (trackingBookingId) { dismissedTrackingBookingIdRef.current = trackingBookingId; setTrackingBookingId(null); return true; }
      if (bottomPanel) { setBottomPanel(null); return true; }
      if (menuOpen) { if (menuSection !== "list") setMenuSection("list"); else setMenuOpen(false); return true; }
      if (authOpen) { setAuthOpen(false); return true; }
      if (activeSearch) { setActiveSearch(null); setPickupOptions([]); setDropOptions([]); return true; }
      if (instantSearchBooking) { setInstantSearchBooking(null); return true; }
      return false;
    };
    const onKeyDown = (event: KeyboardEvent) => { if (event.key === "Escape") closeTopScreen(); };
    window.addEventListener("keydown", onKeyDown);
    const hasOpenScreen = Boolean(receiptData || trackingBookingId || bottomPanel || menuOpen || authOpen || instantSearchBooking || activeSearch);
    const onPopState = () => { closeTopScreen(); };
    if (hasOpenScreen) {
      window.history.pushState({ qorzScreen: true }, "", window.location.href);
      window.addEventListener("popstate", onPopState);
    }
    let listener: { remove: () => Promise<void> } | undefined;
    if (Capacitor.isNativePlatform()) {
      CapacitorApp.addListener("backButton", () => { if (!closeTopScreen()) window.history.back(); }).then(handle => { listener = handle; });
    }
    return () => { window.removeEventListener("keydown", onKeyDown); window.removeEventListener("popstate", onPopState); void listener?.remove(); };
  }, [receiptData, trackingBookingId, bottomPanel, menuOpen, authOpen, instantSearchBooking, activeSearch]);
  const activeServiceBookings = useMemo(() => {
    const active = bookings.filter((b) => !["completed", "cancelled", "rejected", "expired"].includes(String(b.status || "").toLowerCase()));
    return {
      cab: active.some((b) => String(b.service_type || "").toLowerCase().startsWith("cab_")),
      driver: active.some((b) => String(b.service_type || "").toLowerCase().startsWith("driver_")),
      rental: active.some((b) => String(b.service_type || "").toLowerCase().startsWith("rental_")),
    };
  }, [bookings]);

  const autoCabArea = getAutoCabArea(pickupPoint, dropPoint);
  const airportRoute =
    isAirportPlace(pickupPoint) || isAirportPlace(dropPoint);

  // Seat Sharing is only for intercity/outstation journeys, plus
  // Bengaluru city-to-Bengaluru-airport journeys. A normal Bengaluru
  // locality-to-locality route (e.g. pickup to Hebbal) must never show it.
  const bengaluruAirportRoute = Boolean(
    airportRoute &&
      isBengaluruUrban(pickupPoint) &&
      isBengaluruUrban(dropPoint)
  );

  const seatShareEligible = Boolean(
    pickupPoint &&
      dropPoint &&
      (autoCabArea === "outstation" || bengaluruAirportRoute)
  );

  const bookingArea: Area | null =
    service === "cab" || service === "rental" ? autoCabArea : area;
  const rentalBookingArea = getAutoCabArea(pickupPoint, dropPoint);

  const words = {
    en: {
      tagline: "Your city. Your fun. Just QORZ it.",
      pickup: "Pickup location",
      drop: "Destination",
      book: "Book now",
      login: "Login",
      history: "Your bookings",
    },
    kn: {
      tagline: "ನಿಮ್ಮ ಪ್ರಯಾಣ, ನಿಮ್ಮ ಆಯ್ಕೆ.",
      pickup: "ಪಿಕಪ್ ಸ್ಥಳ",
      drop: "ತಲುಪುವ ಸ್ಥಳ",
      book: "ಈಗ ಬುಕ್ ಮಾಡಿ",
      login: "ಲಾಗಿನ್",
      history: "ನಿಮ್ಮ ಬುಕ್ಕಿಂಗ್‌ಗಳು",
    },
    hi: {
      tagline: "आपकी सवारी, आपका तरीका।",
      pickup: "पिकअप स्थान",
      drop: "गंतव्य",
      book: "अभी बुक करें",
      login: "लॉगिन",
      history: "आपकी बुकिंग",
    },
  }[language];

  // Native Android permission prompts and GPS capture on customer app startup.
  useEffect(() => {
    if (!Capacitor.isNativePlatform()) return;
    let cancelled = false;
    const requestNativePermissions = async () => {
      try {
        const permission = await Geolocation.requestPermissions();
        const granted = permission.location === "granted" || permission.coarseLocation === "granted";
        if (!granted) {
          if (!cancelled) setLocationPermissionDenied(true);
        } else {
          const position = await Geolocation.getCurrentPosition({ enableHighAccuracy: true, timeout: 20000 });
          const coords = { lat: position.coords.latitude, lon: position.coords.longitude };
          if (!cancelled && isIndia(coords.lat, coords.lon)) {
            setCurrentPosition(coords);
            setSearchCenter(coords);
            setLocationPermissionDenied(false);
          }
        }
      } catch (error) {
        console.error("QORZ startup location permission:", error);
        if (!cancelled) setLocationPermissionDenied(true);
      }
      // Push permission and FCM registration are handled after customer sign-in below.
    };
    void requestNativePermissions();
    return () => { cancelled = true; };
  }, []);

  // Register this signed-in customer device with Firebase Cloud Messaging.
  useEffect(() => {
    if (!Capacitor.isNativePlatform() || !session?.user?.id) return;
    let active = true;
    const handles: Array<{ remove: () => Promise<void> }> = [];
    void (async () => {
      try {
        const permission = await PushNotifications.requestPermissions();
        if (!active || permission.receive !== "granted") return;
        const registrationHandle = await PushNotifications.addListener("registration", async (token) => {
          if (!active || !token.value) return;
          const { error } = await supabase.from("customer_push_tokens").upsert({
            user_id: session.user.id,
            fcm_token: token.value,
            platform: "android",
            updated_at: new Date().toISOString(),
          }, { onConflict: "fcm_token" });
          if (error) console.error("QORZ FCM token save failed:", error);
        });
        handles.push(registrationHandle);
        const errorHandle = await PushNotifications.addListener("registrationError", (error) => {
          console.error("QORZ FCM registration failed:", error);
        });
        handles.push(errorHandle);
        const receivedHandle = await PushNotifications.addListener("pushNotificationReceived", (notification) => {
          setPushBanner({
            title: notification.title || "QORZ Update",
            body: notification.body || "You have a new booking update.",
          });
          if (session?.user?.id) void loadBookings(session.user.id);
        });
        handles.push(receivedHandle);
        const actionHandle = await PushNotifications.addListener("pushNotificationActionPerformed", () => {
          setPushBanner(null);
          setBottomPanel("notifications");
          if (session?.user?.id) void loadBookings(session.user.id);
        });
        handles.push(actionHandle);
        await PushNotifications.register();
      } catch (error) {
        console.warn("QORZ FCM setup:", error);
      }
    })();
    return () => {
      active = false;
      handles.forEach((handle) => { void handle.remove(); });
    };
  }, [session?.user?.id]);

  useEffect(() => {
    if (!pushBanner) return;
    const timer = window.setTimeout(() => setPushBanner(null), 6500);
    return () => window.clearTimeout(timer);
  }, [pushBanner]);

  function openLocationSettings() {
    window.location.href = "intent://settings#Intent;action=android.settings.APPLICATION_DETAILS_SETTINGS;data=package:com.qorz.app;end";
  }

  async function loadSavedLocations(userId?: string) {
    const key = `${SAVED_LOCATIONS_KEY}_${userId || "guest"}`;
    if (userId) {
      const { data, error } = await supabase.from("customer_saved_locations").select("label, place").eq("user_id", userId).order("created_at", { ascending: true });
      if (!error && data) {
        let places = data.map(row => row.place as Place);
        if (data.length === 0) {
          try {
            const legacy = JSON.parse(localStorage.getItem(key) || "[]");
            if (Array.isArray(legacy) && legacy.length) {
              const migrated = legacy.slice(0, 5).filter((place): place is Place =>
                place && typeof place.label === "string" && Number.isFinite(place.lat) && Number.isFinite(place.lon)
              );
              if (migrated.length) {
                const { error: migrationError } = await supabase.from("customer_saved_locations").insert(
                  migrated.map(place => ({ user_id: userId, label: place.label, place }))
                );
                if (!migrationError) places = migrated;
              }
            }
          } catch {}
        }
        setSavedLocations(places);
        try { localStorage.setItem(key, JSON.stringify(places)); } catch {}
        return;
      }
    }
    try {
      const items = JSON.parse(localStorage.getItem(key) || "[]");
      setSavedLocations(Array.isArray(items) ? items : []);
    } catch { setSavedLocations([]); }
  }

  async function persistSavedLocation(place: Place) {
    const userId = session?.user?.id;
    const key = `${SAVED_LOCATIONS_KEY}_${userId || "guest"}`;
    const alreadySaved = savedLocations.some(p => p.label.toLowerCase() === place.label.toLowerCase());
    if (alreadySaved) { setNotice("This location is already in Saved Locations."); return; }
    if (savedLocations.length >= 5) { setNotice("You can save up to 5 locations. Remove one before adding another."); return; }
    const next = [...savedLocations, place];
    try {
      localStorage.setItem(key, JSON.stringify(next));
      setSavedLocations(next);
      if (userId) {
        const { error } = await supabase.from("customer_saved_locations").insert({ user_id: userId, label: place.label, place });
        if (error) {
          console.error("QORZ saved location Supabase insert failed:", error);
          // Keep the location on this device if cloud sync is temporarily unavailable.
          // Never silently discard a location the customer just saved.
          setNotice(error.code === "23505"
            ? "This location is already saved in your account."
            : "Location saved on this phone. Cloud sync is unavailable; please retry later.");
          setPinMapTarget(null);
          setMapLocationQuery("");
          return;
        }
      }
      setPinMapTarget(null);
      setMapLocationQuery("");
      setNotice("Location Saved successfully.");
    } catch { setNotice("Could not save this location. Please try again."); }
  }

  function saveReceiptFile() {
    if (!receiptData) return;
    const b = receiptData.booking;
    const esc = (value: unknown) => String(value ?? "").replace(/[&<>"]/g, ch => ({"&":"&amp;","<":"&lt;",">":"&gt;", "\"":"&quot;"}[ch] || ch));
    const html = `<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>QORZ Receipt ${esc(b.booking_code)}</title><style>body{font:16px Arial,sans-serif;color:#20242b;padding:24px;max-width:720px;margin:auto}header{text-align:center;border-bottom:2px solid #f47716;padding-bottom:16px}h1{color:#ed6b0b}.row{padding:12px 0;border-bottom:1px solid #eee}.note{background:#fff4ec;padding:16px;border-radius:10px;line-height:1.5}.fare{font-size:22px;color:#ed6b0b;font-weight:bold}</style></head><body><header><h1>QORZ</h1><b>QORZ - Your Ride Your Fun</b><p>Booking facilitated by QORZ Platform</p></header><h2>Customer Trip Receipt</h2><div class="row">Booking ID: <b>${esc(b.booking_code)}</b></div><div class="row">Service Provider: <b>${esc(receiptData.driverName)} - Independent Partner Driver</b></div><div class="row">Vehicle No: <b>${esc(receiptData.vehicleNo)}</b></div><div class="row">Trip: <b>${esc(b.pickup)} → ${esc(b.dropoff || "—")}</b></div><div class="row">Fare: <b class="fare">${esc(money(Number(b.status.toLowerCase()==="completed"?(b.final_fare??b.payment_amount??b.booking_details?.total_fare??b.estimated_fare):b.estimated_fare)||0))}</b></div><div class="row">Payment: <b>Paid Directly to Driver - ${esc(receiptData.paymentMode)}</b></div><p class="note">Transport service provided by Independent Partner, not by QORZ. QORZ is only a technology platform.</p><p>Generated ${new Date().toLocaleString("en-IN")}</p></body></html>`;
    const blob = new Blob([html], { type: "text/html;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `QORZ-Receipt-${String(b.booking_code).replace(/[^a-zA-Z0-9-]/g, "")}.html`;
    document.body.appendChild(link); link.click(); link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 30000);
  }
  async function downloadDriverReceipt(booking: Booking) {
    let driverName = String(booking.booking_details?.driver_name || "Independent Partner Driver");
    let vehicleNo = String(booking.booking_details?.vehicle_number || "Not provided");
    const driverId = (booking as any).assigned_driver_id;
    if (driverId) {
      const { data, error } = await supabase.from("driver_profiles").select("full_name,vehicle_number").eq("user_id", driverId).maybeSingle();
      if (!error && data?.full_name) driverName = data.full_name;
      if (!error && data?.vehicle_number) vehicleNo = data.vehicle_number;
    }
    const paymentMode = String(booking.booking_details?.payment_method || booking.booking_details?.payment_mode || "Cash / UPI");
    setReceiptData({ booking, driverName, vehicleNo, paymentMode });
  }
  function isAdvanceBooking(booking: Booking) {
    if (booking.booking_details?.booking_schedule === "later") return true;
    if (!booking.scheduled_at) return false;
    const scheduled = new Date(booking.scheduled_at).getTime();
    const created = new Date(booking.created_at).getTime();
    return Number.isFinite(scheduled) && Number.isFinite(created) && scheduled - created > 5 * 60 * 1000;
  }

  function openAdvanceBookingConfirmation(booking: Booking) {
    setAdvanceConfirmationBooking(booking);
    setBottomPanel(null);
    setMenuOpen(false);
    setInstantSearchBooking(null);
  }

  function useSavedLocation(place: Place, kind: "pickup" | "drop") {
    if (kind === "pickup") { setPickup(place.label); setPickupPoint(place); }
    else { setDrop(place.label); setDropPoint(place); }
    setDistance(null); setEta(null); setActiveSearch(null); setMenuSection("list");
  }

  function notificationKey(booking: Booking) {
    return booking.id + ":" + String(booking.status).toLowerCase();
  }

  function markCurrentNotificationsAsRead() {
    if (!session?.user?.id) return;
    const storageKey = "qorz_read_notifications_" + session.user.id;
    const currentKeys = bookings.map(notificationKey);
    setReadNotificationKeys((previous) => {
      const next = Array.from(new Set([...previous, ...currentKeys]));
      try { localStorage.setItem(storageKey, JSON.stringify(next)); } catch {}
      return next;
    });
  }

  async function loadBookings(userId: string) {
    const { data, error } = await supabase
      .from("bookings")
      .select("*")
      .eq("user_id", userId)
      .order("created_at", { ascending: false })
      .limit(20);

    if (!error && data) {
      const rows = data as Booking[];
      setBookings(rows);
      const acceptedTrip = rows.find(booking => ["accepted","assigned","driver_assigned","driver_arrived","in_progress","ongoing"].includes(String(booking.status||"").toLowerCase()) && !isAdvanceBooking(booking));
      if (acceptedTrip) {
        setInstantSearchBooking(null);
        setSearchScreenMinimized(false);
        // Open tracking once when a driver accepts. If the customer closes it,
        // periodic booking refreshes must not force the customer back into it.
        if (dismissedTrackingBookingIdRef.current !== acceptedTrip.id) setTrackingBookingId(acceptedTrip.id);
      } else if (trackingBookingId && rows.some(booking => booking.id === trackingBookingId && ["completed","cancelled","rejected","expired"].includes(String(booking.status||"").toLowerCase()))) {
        setTrackingBookingId(null);
        dismissedTrackingBookingIdRef.current = null;
      }
      const activeSearch = rows.find((booking) => {
        const status = String(booking.status || "").toLowerCase();
        return status === "requested" && !isAdvanceBooking(booking);
      });
      if (activeSearch) {
        const storedStart = activeSearch.booking_details?.search_started_at;
        const validStoredStart =
          typeof storedStart === "string" || typeof storedStart === "number"
            ? storedStart
            : null;
        const localStart = (() => {
          try { return localStorage.getItem("qorz_search_started_" + activeSearch.id); } catch { return null; }
        })();
        const startValue: string | number =
          validStoredStart ?? localStart ?? activeSearch.created_at;
        const startMs = new Date(startValue).getTime();
        const safeStart = Number.isFinite(startMs) ? new Date(startMs).toISOString() : activeSearch.created_at;
        try { localStorage.setItem("qorz_search_started_" + activeSearch.id, safeStart); } catch {}
        setInstantSearchBooking({ ...activeSearch, booking_details: { ...(activeSearch.booking_details || {}), search_started_at: safeStart } });
        setSearchScreenMinimized(false);
        setInstantSearchElapsed(Math.max(0, Math.floor((Date.now() - new Date(safeStart).getTime()) / 1000)));
      }
    }
  }

  async function dispatchBookingRealtime(bookingId: string) {
    const accessToken = session?.access_token;
    if (!accessToken) {
      setNotice("Please sign in again before starting a booking search.");
      return;
    }
    try {
      const response = await fetch("https://hero.qorz.in/ws/dispatch", {
        method: "POST",
        headers: {
          "Authorization": "Bearer " + accessToken,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ booking_id: bookingId }),
        cache: "no-store",
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) {
        console.error("QORZ BOOKING: realtime dispatch failed", response.status, result);
        setNotice(result?.error || "Booking is saved, but the live Hero connection could not be reached.");
        return;
      }
      console.info("QORZ BOOKING: realtime dispatch queued", result);
    } catch (error) {
      console.error("QORZ BOOKING: realtime dispatch network error", error);
      setNotice("Booking is saved, but the live Hero connection could not be reached. Please try again.");
    }
  }

  async function retryCustomerSearch(booking: Booking) {
    if (!session?.user?.id || cancellingBookingId) return;
    setCancellingBookingId(booking.id);
    const startedAt = new Date().toISOString();
    const details = { ...(booking.booking_details || {}), search_started_at: startedAt, search_retry_count: Number(booking.booking_details?.search_retry_count || 0) + 1 };
    const { data, error } = await supabase.from("bookings").update({ status: "requested", booking_details: details }).eq("id", booking.id).eq("user_id", session.user.id).select("*").single();
    setCancellingBookingId(null);
    if (error || !data) { setNotice("Could not restart driver search. Please try again."); return; }
    try { localStorage.setItem("qorz_search_started_" + booking.id, startedAt); } catch {}
    setInstantSearchBooking(data as Booking);
    setSearchScreenMinimized(false);
    setInstantSearchElapsed(0);
    setNotice("");
    void dispatchBookingRealtime(booking.id);
  }

  async function cancelSearchAndGoHome(booking: Booking) {
    if (!session?.user?.id || cancellingBookingId) return;
    setCancellingBookingId(booking.id);
    const details = { ...(booking.booking_details || {}), cancellation_reason: "Cancelled by customer from driver search", cancellation_fee: 0, cancelled_at: new Date().toISOString() };
    const { error } = await supabase.from("bookings").update({ status: "cancelled", booking_details: details }).eq("id", booking.id).eq("user_id", session.user.id).eq("status", "requested");
    setCancellingBookingId(null);
    if (error) { setNotice("Booking cancellation failed. Please try again."); return; }
    if (session?.access_token) {
      void fetch("https://hero.qorz.in/ws/cancel", {
        method: "POST",
        headers: { "Authorization": "Bearer " + session.access_token, "Content-Type": "application/json" },
        body: JSON.stringify({ booking_id: booking.id }),
        cache: "no-store",
      }).catch((cancelError) => console.warn("QORZ BOOKING: realtime cancellation failed", cancelError));
    }
    try { localStorage.removeItem("qorz_search_started_" + booking.id); } catch {}
    await loadBookings(session.user.id);
    setInstantSearchBooking(null);
    setBottomPanel(null);
    setMenuOpen(false);
    setMenuSection("list");
    setNotice("Booking cancelled successfully.");
    window.scrollTo({ top: 0, behavior: "smooth" });
  }

  async function downloadCustomerTripBill(booking: Booking, shareOnWhatsApp = false) {
    try {
      const details=booking.booking_details||{};
      const {data:points}=await supabase.from("trip_locations").select("lat,lng,recorded_at").eq("trip_id",booking.id).order("recorded_at",{ascending:true}).limit(2500);
      const gps=(points||[]) as {lat:number;lng:number;recorded_at:string}[];
      let calculatedKm=0;
      for(let i=1;i<gps.length;i++){
        const rad=(n:number)=>n*Math.PI/180,lat1=rad(Number(gps[i-1].lat)),lat2=rad(Number(gps[i].lat)),dLat=lat2-lat1,dLng=rad(Number(gps[i].lng)-Number(gps[i-1].lng));
        const h=Math.sin(dLat/2)**2+Math.cos(lat1)*Math.cos(lat2)*Math.sin(dLng/2)**2;
        calculatedKm+=6371*2*Math.atan2(Math.sqrt(h),Math.sqrt(1-h));
      }
      const storedDistance=Number(booking.distance_km??0);
      const gpsDistance=Number(calculatedKm.toFixed(2));
      const estimated=Number(details.estimated_km_at_booking??details.distance_km??storedDistance??0);
      // Prefer the persisted completion distance when a stale details snapshot says zero.
      const actualFromDetails=Number(details.actual_travelled_km??0);
      const actual=actualFromDetails>0?actualFromDetails:(storedDistance>0?storedDistance:(gpsDistance>0?gpsDistance:estimated));
      const base=Math.round(Number(details.base_fare||0)),kmFare=Math.round(Number(details.km_fare||0)),waiting=Math.round(Number(details.waiting_charge||0));
      // Use the same canonical completed fare as the booking history and receipt.
      const total=Math.round(Number(booking.final_fare??booking.payment_amount??details.total_fare??booking.estimated_fare??(base+kmFare+waiting)));
      const rate=Number(details.per_km_rate||0),storedBillable=Number(details.billable_km??0),billable=storedBillable>0?storedBillable:actual;
      const doc=new jsPDF({unit:"mm",format:"a4"});
      doc.setTextColor(238,105,14);doc.setFont("helvetica","bold");doc.setFontSize(25);doc.text("QORZ",16,20);
      try{const response=await fetch("/qorz_main_logo.png");if(response.ok){const blob=await response.blob();const data=await new Promise<string>((resolve,reject)=>{const reader=new FileReader();reader.onload=()=>resolve(String(reader.result));reader.onerror=()=>reject(new Error("Logo read failed"));reader.readAsDataURL(blob);});doc.addImage(data,"PNG",16,7,28,12);}}catch{}
      doc.setTextColor(40,40,40);doc.setFontSize(16);doc.text("Trip Bill",16,31);doc.setFont("helvetica","normal");doc.setFontSize(10);
      const rows=["Booking ID: "+booking.booking_code,"Date: "+new Date(booking.created_at).toLocaleString("en-IN"),"Pickup: "+booking.pickup,"Drop: "+(booking.dropoff||"—"),"Estimated KM: "+estimated.toFixed(2)+" km","Actual Travelled KM: "+actual.toFixed(2)+" km","Base Fare: ₹"+base,"KM Fare: "+billable.toFixed(2)+" km × ₹"+rate+" = ₹"+kmFare,"Waiting Charge: ₹"+waiting,"Payment Mode: "+String(details.payment_mode||booking.payment_method||"Cash")];
      let y=42;for(const row of rows){const lines=doc.splitTextToSize(row,178);doc.text(lines,16,y);y+=lines.length*6+2;}
      y+=4;doc.setFont("helvetica","bold");doc.setFontSize(15);doc.setTextColor(230,91,22);doc.text("TOTAL: ₹"+total,16,y);y+=12;
      doc.setFontSize(10);doc.setTextColor(45,45,45);doc.text("Actual travelled route (GPS trace)",16,y);y+=5;
      if(gps.length>1){const xs=gps.map(p=>Number(p.lng)),ys=gps.map(p=>Number(p.lat)),minX=Math.min(...xs),maxX=Math.max(...xs),minY=Math.min(...ys),maxY=Math.max(...ys);const pts=gps.map(p=>({x:18+(Number(p.lng)-minX)/Math.max(.00001,maxX-minX)*174,y:y+28-(Number(p.lat)-minY)/Math.max(.00001,maxY-minY)*26}));doc.setDrawColor(244,107,0);doc.setLineWidth(1.3);for(let i=1;i<pts.length;i++)doc.line(pts[i-1].x,pts[i-1].y,pts[i].x,pts[i].y);doc.setFillColor(229,57,53);doc.circle(pts[0].x,pts[0].y,1.8,"F");doc.setFillColor(46,157,87);doc.circle(pts[pts.length-1].x,pts[pts.length-1].y,1.8,"F");}
      else{doc.setFontSize(9);doc.text("GPS route trace is not available.",16,y+8);}
      doc.setFontSize(8);doc.setTextColor(130,130,130);doc.text("QORZ · Your city. Your ride. Your time.",16,285);
      const fileName="QORZ-Bill-"+booking.booking_code+".pdf",blob=doc.output("blob");
      if(shareOnWhatsApp){
        const file=new File([blob],fileName,{type:"application/pdf"}),nav=navigator as any;
        const message="QORZ Trip Bill "+booking.booking_code+" · Actual KM "+actual.toFixed(2)+" · Total ₹"+total;
        if(nav.share&&nav.canShare?.({files:[file]})){try{await nav.share({files:[file],title:"QORZ Trip Bill",text:message});}catch{}}
        else{doc.save(fileName);window.open("https://wa.me/?text="+encodeURIComponent(message),"_blank");}
      }else doc.save(fileName);
    }catch(e){setNotice(e instanceof Error?"Could not download trip bill: "+e.message:"Could not download trip bill.");}
  }

  async function cancelCustomerBooking(booking: Booking) {
    const status = booking.status.toLowerCase();
    const cancellable = ["requested", "searching", "accepted", "assigned", "driver_assigned"].includes(status);
    if (!cancellable || !session?.user?.id || cancellingBookingId) return;
    const message = "Cancel this booking? You can cancel only before the Hero marks arrival at pickup.";
    if (!window.confirm(message)) return;
    setCancellingBookingId(booking.id);
    const details = {
      ...(booking.booking_details || {}),
      cancellation_reason: "Cancelled by customer",
      cancellation_fee: 0,
      cancelled_at: new Date().toISOString(),
    };
    const { data: cancelled, error } = await supabase
      .from("bookings")
      .update({ status: "cancelled", booking_details: details })
      .eq("id", booking.id)
      .eq("user_id", session.user.id)
      .eq("status", booking.status)
      .select("id")
      .maybeSingle();
    setCancellingBookingId(null);
    if (error) {
      setNotice("Booking cancellation failed. Please try again or contact QORZ Support.");
      return;
    }
    if (!cancelled) {
      setNotice("This booking changed while you were cancelling it. Refresh your bookings to see the latest status.");
      await loadBookings(session.user.id);
      return;
    }
    if (session?.access_token) {
      void fetch("https://hero.qorz.in/ws/cancel", {
        method: "POST",
        headers: { "Authorization": "Bearer " + session.access_token, "Content-Type": "application/json" },
        body: JSON.stringify({ booking_id: booking.id }),
        cache: "no-store",
      }).catch((cancelError) => console.warn("QORZ BOOKING: realtime cancellation failed", cancelError));
    }
    await loadBookings(session.user.id);
    setTrackingBookingId(null);
    if (instantSearchBooking?.id === booking.id) setInstantSearchBooking(null);
    setNotice("Booking cancelled successfully.");
  }

  async function loadSeatShareBookings(userId: string) {
    const { data, error } = await supabase
      .from("seat_share_bookings")
      .select(`
        id,
        booking_code,
        trip_id,
        seats_booked,
        fare_per_seat,
        total_fare,
        status,
        created_at,
        seat_share_trips (
          pickup,
          dropoff,
          departure_at
        )
      `)
      .eq("customer_user_id", userId)
      .order("created_at", { ascending: false })
      .limit(20);

    if (!error && data) {
      setSeatBookings(data as unknown as SeatShareBooking[]);
    } else if (error) {
      console.error("Seat Sharing history error:", error.message);
    }
  }

  async function loadCustomer(userId: string) {
    setProfileLoading(true);

    const { data, error } = await supabase
      .from("customers")
      .select("id, customer_code, full_name, phone, phone_verified, gender, date_of_birth, email")
      .eq("id", userId)
      .maybeSingle();

    if (error) {
      setNotice(`Customer profile error: ${error.message}`);
      setCustomer(null);
      setProfileLoading(false);
      return;
    }

    if (data) {
      const existing = data as Customer;
      setCustomer(existing);
      setFullName(existing.full_name || "");
      setProfileGender(existing.gender || "");
      setProfileDob(existing.date_of_birth || "");
      setProfileEmail(existing.email || "");
      const profileComplete = Boolean(existing.full_name?.trim() && existing.gender && existing.date_of_birth);
      setProfileSetupOpen(!profileComplete);
      localStorage.removeItem(PHONE_STORAGE_KEY);

      await Promise.all([
        loadBookings(userId),
        loadSeatShareBookings(userId),
      ]);
    } else {
      const user = (await supabase.auth.getUser()).data.user;
      const metadata = user?.user_metadata || {};
      const email = user?.email || null;
      const displayName = String(metadata.full_name || metadata.name || email?.split("@")[0] || "QORZ Customer");
      const authPhone = String(user?.phone || metadata.phone || "");
      const { data: created, error: createError } = await supabase.from("customers").upsert({
        id: userId, full_name: displayName, phone: authPhone || null,
        phone_verified: Boolean(user?.phone_confirmed_at || metadata.phone_verified), email,
      }, { onConflict: "id" }).select("id, customer_code, full_name, phone, phone_verified, gender, date_of_birth, email").single();
      if (createError || !created) {
        setNotice(`Could not create your Customer ID: ${createError?.message || "Please refresh and try again."}`);
        setCustomer(null); setProfileSetupOpen(false);
      } else {
        setCustomer(created as Customer);
        setFullName(created.full_name || "");
        setProfileGender(""); setProfileDob(""); setProfileEmail(created.email || "");
        setPhone(authPhone.replace(/^\\+91/, "").replace(/\D/g, "").slice(-10));
        setProfileSetupOpen(true);
        setNotice(`Welcome to QORZ. Your Customer ID is ${created.customer_code}.`);
      }
      setAccountPassword(""); setCustomerOtp(""); setCustomerOtpSent(false);
      setBookings([]); setSeatBookings([]);
    }
    setProfileLoading(false);
  }

  useEffect(() => {
    let mounted = true;

    supabase.auth.getSession().then(({ data }) => {
      if (!mounted) return;

      setSession(data.session);
      setAuthReady(true);

      if (data.session?.user) {
        void loadCustomer(data.session.user.id);
      }
    });

    const { data: listener } = supabase.auth.onAuthStateChange(
      (_event, next) => {
        if (!mounted) return;

        setSession(next);
        setAuthReady(true);

        if (next?.user) {
          window.setTimeout(() => {
            if (mounted) void loadCustomer(next.user.id);
          }, 0);
        } else {
          setCustomer(null);
          setBookings([]);
          setSeatBookings([]);
          setProfileSetupOpen(false);
        }
      }
    );

    return () => {
      mounted = false;
      listener.subscription.unsubscribe();
    };
  }, []);

  // Live booking status sync: acceptance closes the search overlay and opens tracking.
  useEffect(() => {
    const userId = session?.user?.id;
    if (!userId) return;
    const refresh = () => { void loadBookings(userId); };
    const channel = supabase.channel("qorz-customer-booking-live-"+userId)
      .on("postgres_changes", {event:"*",schema:"public",table:"bookings",filter:"user_id=eq."+userId}, refresh)
      .subscribe();
    return () => { void supabase.removeChannel(channel); };
  }, [session?.user?.id]);

  useEffect(() => {
    if (!trackingBookingId) { setCustomerTripOtp(""); return; }
    let active=true;
    let timer: number | null = null;
    const refreshOtp=async()=>{
      const {data,error}=await supabase.from("booking_trip_otps")
        .select("otp_code,expires_at,used_at")
        .eq("booking_id",trackingBookingId).maybeSingle();
      if(!active)return;
      if(error){
        console.warn("QORZ customer trip OTP fetch failed",error.message);
        return;
      }
      const valid=data && !data.used_at && Date.parse(String(data.expires_at))>Date.now();
      setCustomerTripOtp(valid ? String(data.otp_code||"") : "");
      if(valid && timer){ window.clearInterval(timer); timer=null; }
    };
    void refreshOtp();
    const channel=supabase.channel("qorz-customer-trip-otp-"+trackingBookingId)
      .on("postgres_changes",{event:"*",schema:"public",table:"booking_trip_otps",filter:"booking_id=eq."+trackingBookingId},()=>void refreshOtp())
      .subscribe();
    // Poll until the Hero marks ARRIVED and the OTP row becomes visible. This is
    // deliberately retained as a fallback if Realtime is unavailable on a device.
    timer=window.setInterval(()=>void refreshOtp(),3000);
    return()=>{
      active=false;
      if(timer)window.clearInterval(timer);
      void supabase.removeChannel(channel);
    };
  },[trackingBookingId]);

  useEffect(() => {
    if (!trackingBookingId) return;
    const trip=bookings.find(item=>item.id===trackingBookingId);
    if (String(trip?.status||"").toLowerCase()!=="driver_arrived") return;
    const timer=window.setInterval(()=>setCustomerWaitingClock(Date.now()),1000);
    return()=>window.clearInterval(timer);
  },[trackingBookingId,bookings.find(item=>item.id===trackingBookingId)?.status]);

  useEffect(() => {
    if (!trackingBookingId) { setTrackingRoute([]); return; }
    let active = true;
    const refreshRoute = async () => {
      const {data} = await supabase.from("trip_locations").select("lat,lng").eq("trip_id",trackingBookingId).order("recorded_at",{ascending:true}).limit(2500);
      if(active && data) setTrackingRoute(data.map((p:any)=>({lat:Number(p.lat),lng:Number(p.lng)})));
    };
    void refreshRoute();
    const channel=supabase.channel("qorz-customer-trip-route-"+trackingBookingId)
      .on("postgres_changes",{event:"INSERT",schema:"public",table:"trip_locations",filter:"trip_id=eq."+trackingBookingId},payload=>{
        const point=payload.new as {lat?:number;lng?:number};
        if(Number.isFinite(Number(point.lat))&&Number.isFinite(Number(point.lng))){
          setTrackingRoute(previous=>[...previous,{lat:Number(point.lat),lng:Number(point.lng)}].slice(-2500));
        }
      })
      .subscribe();
    return()=>{active=false;void supabase.removeChannel(channel);};
  },[trackingBookingId]);
  useEffect(() => {
    if(!trackingBookingId)return;
    const trip=bookings.find(item=>item.id===trackingBookingId);
    const d=trip?.booking_details||{};
    const message={type:"QORZ_MAP_UPDATE",driver:Number.isFinite(Number(d.driver_latitude))&&Number.isFinite(Number(d.driver_longitude))?{lat:Number(d.driver_latitude),lng:Number(d.driver_longitude)}:null,pickup:d.pickup_lat!=null?{lat:Number(d.pickup_lat),lng:Number(d.pickup_lng)}:null,drop:(d.drop_lat!=null||d.dropoff_lat!=null)?{lat:Number(d.drop_lat??d.dropoff_lat),lng:Number(d.drop_lng??d.dropoff_lng)}:null,route:trackingRoute.map(p=>[p.lng,p.lat])};
    document.getElementById("qorz-customer-live-map")?.querySelector("iframe")?.contentWindow?.postMessage(message,window.location.origin);
  },[trackingBookingId,bookings,trackingRoute]);


  // Keep notification read/unread state per signed-in customer on this device.
  useEffect(() => {
    setReadNotificationKeys([]);
    if (!session?.user?.id) return;
    try {
      const stored = localStorage.getItem("qorz_read_notifications_" + session.user.id);
      const parsed = stored ? JSON.parse(stored) : [];
      setReadNotificationKeys(Array.isArray(parsed) ? parsed.filter((value): value is string => typeof value === "string") : []);
    } catch { setReadNotificationKeys([]); }
  }, [session?.user?.id]);

  // Load saved places and show one consistent 2.6-second branded splash on a fresh visit.
  useEffect(() => { loadSavedLocations(session?.user?.id); }, [session?.user?.id]);

  useEffect(() => {
    if (!authReady) return;
    if (session) {
      setSplashVisible(false);
      return;
    }
    try {
      if (window.sessionStorage.getItem("qorz_oauth_in_progress") === "1") {
        window.sessionStorage.removeItem("qorz_oauth_in_progress");
        window.sessionStorage.setItem("qorz_splash_seen_v2", "1");
        setSplashVisible(false);
        return;
      }
      if (window.sessionStorage.getItem("qorz_splash_seen_v2") === "1") {
        setSplashVisible(false);
        return;
      }
      window.sessionStorage.setItem("qorz_splash_seen_v2", "1");
    } catch { /* Keep the splash visible even if storage is unavailable. */ }
    setSplashVisible(true);
    const splashTimer = window.setTimeout(() => setSplashVisible(false), 2600);
    return () => window.clearTimeout(splashTimer);
  }, [authReady, session]);

  useEffect(() => {
    if (!splashVisible && authReady && !session) setAuthOpen(true);
  }, [splashVisible, authReady, session]);

  useEffect(() => {
    if (!instantSearchBooking) { setInstantSearchElapsed(0); return; }
    const getStartedAt = () => {
      const stored = instantSearchBooking.booking_details?.search_started_at;
      const safeStored =
        typeof stored === "string" || typeof stored === "number" ? stored : null;
      const local = (() => { try { return localStorage.getItem("qorz_search_started_" + instantSearchBooking.id); } catch { return null; } })();
      const value: string | number =
        safeStored ?? local ?? instantSearchBooking.created_at;
      const parsed = new Date(value).getTime();
      return Number.isFinite(parsed) ? parsed : Date.now();
    };
    const updateElapsed = () => setInstantSearchElapsed(Math.max(0, Math.floor((Date.now() - getStartedAt()) / 1000)));
    updateElapsed();
    const timer = window.setInterval(updateElapsed, 1000);
    return () => window.clearInterval(timer);
  }, [instantSearchBooking?.id, instantSearchBooking?.booking_details?.search_started_at, instantSearchBooking?.created_at]);

  useEffect(() => {
    if (!instantSearchBooking?.id) return;
    const channel = supabase.channel(`qorz-booking-${instantSearchBooking.id}`)
      .on("postgres_changes", { event: "UPDATE", schema: "public", table: "bookings", filter: `id=eq.${instantSearchBooking.id}` }, (payload) => {
        const updated = payload.new as Booking;
        if (["accepted", "assigned", "driver_assigned", "driver_arrived", "ongoing"].includes((updated.status || "").toLowerCase())) {
          setInstantSearchBooking(null);
          setSearchScreenMinimized(false); setBottomPanel(null); setMenuOpen(false);
          setTrackingBookingId(updated.id); setNotice("");
          if (session?.user?.id) void loadBookings(session.user.id);
        }
      }).subscribe();
    return () => { void supabase.removeChannel(channel); };
  }, [instantSearchBooking?.id, session]);

  useEffect(() => {
    if (!trackingBookingId) return;
    const channel=supabase.channel("qorz-customer-live-"+trackingBookingId)
      .on("postgres_changes",{event:"UPDATE",schema:"public",table:"bookings",filter:"id=eq."+trackingBookingId},payload=>{
        const updated=payload.new as Booking;
        setBookings(rows=>rows.map(row=>row.id===updated.id?{...row,...updated}:row));
      }).subscribe();
    return()=>{void supabase.removeChannel(channel);};
  },[trackingBookingId]);
  useEffect(() => {
    if (!trackingBookingId) return;
    const d=bookings.find(row=>row.id===trackingBookingId)?.booking_details||{};
    const lat=Number(d.driver_latitude),lng=Number(d.driver_longitude);
    const pLat=Number(d.pickup_lat),pLng=Number(d.pickup_lng),dropLat=Number(d.drop_lat??d.dropoff_lat),dropLng=Number(d.drop_lng??d.dropoff_lng);
    document.getElementById("qorz-customer-live-map")?.querySelector("iframe")?.contentWindow?.postMessage({type:"QORZ_MAP_UPDATE",driver:Number.isFinite(lat)&&Number.isFinite(lng)?{lat,lng}:null,pickup:d.pickup_lat!=null?{lat:pLat,lng:pLng}:null,drop:(d.drop_lat!=null||d.dropoff_lat!=null)?{lat:dropLat,lng:dropLng}:null},window.location.origin);
  },[trackingBookingId,bookings]);
  useEffect(() => {
    if (!seatShareEligible) {
      setSeatShareMode(false);
      setSeatTrips([]);
      setSelectedSeatTrip(null);
      setSeatSearchDone(false);
          }
  }, [seatShareEligible]);
      

  useEffect(() => {
    if (!pinMapTarget) return;
    let cancelled = false;
    let mapInstance: any = null;
    let script: HTMLScriptElement | null = null;
    const initMap = () => {
      const L = (window as any).L;
      const el = document.getElementById("qorz-pin-map");
      if (!L || typeof L.map !== "function" || !el || cancelled) return;
      try {
        if ((el as any)._leaflet_id) {
          try { (window as any).__qorzPinMap?.remove(); } catch {}
          el.replaceChildren();
          delete (el as any)._leaflet_id;
        }
        mapInstance = L.map(el, { minZoom: 1 }).setView(pinMapCoords, 14);
      } catch (error) {
        console.error("QORZ pin map initialization failed:", error);
        setNotice("Map could not load. Please check your internet connection and try again.");
        return;
      }
      const tileLayer = ensureQorzShortbread(L, mapInstance);
      tileLayer.on("tileerror", () => console.warn("QORZ pin map tile failed to load."));
      const pinColor = pinMapTarget === "pickup" ? "#16A34A" : "#D32F2F";
      const marker = L.marker(pinMapCoords, { draggable: true, icon: L.divIcon({className:"",html:'<span style="display:block;width:32px;height:32px;background:'+pinColor+';border:3px solid #fff;border-radius:50% 50% 50% 0;transform:rotate(-45deg);box-shadow:0 2px 8px #0004"></span>',iconSize:[38,38],iconAnchor:[19,36]}) }).addTo(mapInstance);
      const update = (latlng: any) => setPinMapCoords([latlng.lat, latlng.lng]);
      mapInstance.on("click", (event: any) => { marker.setLatLng(event.latlng); update(event.latlng); });
      marker.on("dragend", () => update(marker.getLatLng()));
      window.setTimeout(() => mapInstance?.invalidateSize(), 180);
      (window as any).__qorzPinMap = mapInstance;
    };
    if ((window as any).L?.map) initMap();
    else {
      if (!document.querySelector('link[data-qorz-leaflet]')) {
        const link = document.createElement("link");
        link.rel = "stylesheet"; link.href = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.css";
        link.dataset.qorzLeaflet = "1"; document.head.appendChild(link);
      }
      script = document.querySelector('script[data-qorz-leaflet]') as HTMLScriptElement | null;
      if (!script) {
        script = document.createElement("script");
        script.src = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.js";
        script.dataset.qorzLeaflet = "1";
        script.async = true;
        document.body.appendChild(script);
      }
      if ((window as any).L?.map) initMap();
      else {
        script.addEventListener("load", initMap, { once: true });
        script.addEventListener("error", () => {
          if (!cancelled) setNotice("Map library failed to load. Please check your internet connection and retry.");
        }, { once: true });
      }
    }
    return () => { cancelled = true; try { mapInstance?.remove(); } catch {} if ((window as any).__qorzPinMap === mapInstance) (window as any).__qorzPinMap = null; };
  }, [pinMapTarget]);

  async function saveSelectedMapPin(saveForLater = false) {
    if (!pinMapTarget) return;
    try {
      let place: Place;
      if (mapLocationQuery.trim()) {
        const response = await fetch("https://photon.komoot.io/api/?q=" + encodeURIComponent(mapLocationQuery.trim()) + "&lat=" + pinMapCoords[0] + "&lon=" + pinMapCoords[1] + "&lang=en&limit=1");
        const json = await response.json();
        const feature = json.features?.[0];
        if (!feature) { setNotice("Location not found. Try another name or drop a pin on the map."); return; }
        const p = feature.properties || {};
        const coords = feature.geometry?.coordinates || [pinMapCoords[1], pinMapCoords[0]];
        const lat = Number(coords[1]), lon = Number(coords[0]);
        if (!isIndia(lat, lon)) { setNotice("QORZ currently supports locations within India only."); return; }
        const name = p.name || p.street || p.locality || mapLocationQuery.trim();
        const city = p.city || p.town || p.village || p.municipality || p.locality || "";
        const state = p.state || "";
        place = { name, city, state, lat, lon, label: [name, city, state].filter(Boolean).join(", ") };
      } else {
        const lat = pinMapCoords[0], lon = pinMapCoords[1];
        if (!isIndia(lat, lon)) { setNotice("QORZ currently supports locations within India only."); return; }
        const response = await fetch("https://photon.komoot.io/reverse?lat=" + lat + "&lon=" + lon + "&lang=en");
        const json = await response.json();
        const p = json.features?.[0]?.properties || {};
        const name = p.name || p.street || p.locality || "Pinned location";
        const city = p.city || p.town || p.village || p.municipality || p.locality || "";
        const state = p.state || "";
        place = { name, city, state, lat, lon, label: [name, city, state].filter(Boolean).join(", ") };
      }
      if (pinMapTarget === "pickup") { setPickup(place.label); setPickupPoint(place); }
      else { setDrop(place.label); setDropPoint(place); }
      setDistance(null); setEta(null); setRouteGeometry([]);
      setPinMapTarget(null); setActiveSearch(null); setMapLocationQuery("");
      if (saveForLater) await persistSavedLocation(place);
    } catch { setNotice("Could not identify this location. Please move the pin or try another search."); }
  }

  // Splash timing is managed by the auth-ready effect above to prevent competing timers.

  // Restore unfinished booking form after WhatsApp OTP login.
  useEffect(() => {
    try {
      const restoreAfterLogin = sessionStorage.getItem("qorz_restore_booking_after_login") === "1";
      sessionStorage.removeItem("qorz_restore_booking_after_login");
      const savedDraft = restoreAfterLogin
        ? (sessionStorage.getItem("qorz_booking_draft_oauth") || localStorage.getItem(BOOKING_DRAFT_STORAGE_KEY))
        : null;
      sessionStorage.removeItem("qorz_booking_draft_oauth");
      if (!restoreAfterLogin) localStorage.removeItem(BOOKING_DRAFT_STORAGE_KEY);
      if (savedDraft) {
        const draft = JSON.parse(savedDraft);
        if (draft.service) setService(draft.service);
        if (draft.area) setArea(draft.area);
        if (draft.tripType) setTripType(draft.tripType);
        if (draft.ride) setRide(draft.ride);
        if (draft.ac) setAc(draft.ac);
        if (typeof draft.pickup === "string") setPickup(draft.pickup);
        if (typeof draft.drop === "string") setDrop(draft.drop);
        if (draft.pickupPoint) setPickupPoint(draft.pickupPoint);
        if (draft.dropPoint) setDropPoint(draft.dropPoint);
        if (draft.distance !== undefined) setDistance(draft.distance);
        if (draft.eta !== undefined) setEta(draft.eta);
        if (draft.schedule) setSchedule(draft.schedule);
        if (typeof draft.date === "string") setDate(draft.date);
        if (typeof draft.arrivalDate === "string") setArrivalDate(draft.arrivalDate);
        if (typeof draft.time === "string") setTime(draft.time);
        if (typeof draft.hours === "number") setHours(draft.hours);
        if (typeof draft.days === "number") setDays(draft.days);
        if (typeof draft.packageIndex === "number") setPackageIndex(draft.packageIndex);
        if (draft.gear) setGear(draft.gear);
        if (typeof draft.driverVehicle === "string") setDriverVehicle(draft.driverVehicle);
        if (typeof draft.seatShareMode === "boolean") setSeatShareMode(draft.seatShareMode);
        if (typeof draft.seatCount === "number") {
          setSeatCount(Math.max(1, Math.min(4, draft.seatCount)));
        }
      }
    } catch (error) {
      console.error("Unable to restore QORZ booking draft:", error);
      localStorage.removeItem(BOOKING_DRAFT_STORAGE_KEY);
    } finally {
      setDraftRestored(true);
    }
  }, []);

  // Save booking choices so login does not clear the form.
  useEffect(() => {
    if (!draftRestored) return;

    const draft = {
      service, area, tripType, ride, ac,
      pickup, drop, pickupPoint, dropPoint,
      distance, eta, schedule, date, arrivalDate, time,
      hours, days, packageIndex, gear, driverVehicle,
      seatShareMode, seatCount,
    };

    try {
      localStorage.setItem(BOOKING_DRAFT_STORAGE_KEY, JSON.stringify(draft));
    } catch (error) {
      console.error("Unable to save QORZ booking draft:", error);
    }
  }, [
    draftRestored, service, area, tripType, ride, ac,
    pickup, drop, pickupPoint, dropPoint, distance, eta,
    schedule, date, arrivalDate, time, hours, days,
    packageIndex, gear, driverVehicle, seatShareMode,
    seatCount,
  ]);

  useEffect(() => {
    if (!activeSearch) return;
    const closeSuggestions = (event: PointerEvent) => {
      const target = event.target as HTMLElement | null;
      if (target?.closest(".qorz-single-location-field")) return;
      setActiveSearch(null);
      setPickupOptions([]);
      setDropOptions([]);
    };
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        setActiveSearch(null);
        setPickupOptions([]);
        setDropOptions([]);
        (document.activeElement as HTMLElement | null)?.blur?.();
      }
    };
    document.addEventListener("pointerdown", closeSuggestions, true);
    window.addEventListener("keydown", closeOnEscape);
    return () => {
      document.removeEventListener("pointerdown", closeSuggestions, true);
      window.removeEventListener("keydown", closeOnEscape);
    };
  }, [activeSearch]);

  async function searchPlaces(value: string, kind: "pickup" | "drop") {
    const query = value.trim();
    const requestId = ++placeSearchRequestRef.current[kind];
    placeSearchAbortRef.current[kind]?.abort();
    placeSearchAbortRef.current[kind] = null;

    const setOptions = kind === "pickup" ? setPickupOptions : setDropOptions;
    if (query.length < 3) {
      setOptions([]);
      setPlaceSearchLoading(previous => ({ ...previous, [kind]: false }));
      return;
    }

    const controller = new AbortController();
    placeSearchAbortRef.current[kind] = controller;
    setPlaceSearchLoading(previous => ({ ...previous, [kind]: true }));
    try {
      // No Mapbox token is configured in this project. Use India's OSM
      // Nominatim search endpoint for both Pickup and Destination.
      const url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&countrycodes=in&limit=12&q=" + encodeURIComponent(query);
      const timeout = window.setTimeout(() => controller.abort(), 10000);
      let res: Response;
      try {
        res = await fetch(url, { signal: controller.signal, headers: { Accept: "application/json" } });
      } finally {
        window.clearTimeout(timeout);
      }
      if (!res.ok) throw new Error(`Location search failed (${res.status})`);
      const rows = await res.json();
      if (controller.signal.aborted || requestId !== placeSearchRequestRef.current[kind]) return;

      const options: Place[] = (Array.isArray(rows) ? rows : [])
        .map((row: any) => {
          const address = row.address || {};
          const city = address.city || address.town || address.village || address.municipality ||
            address.city_district || address.county || address.state_district || "";
          const area = address.suburb || address.neighbourhood || address.quarter ||
            address.residential || address.hamlet || address.locality || address.road || "";
          const state = address.state || "";
          const name = row.name || area || address.road || address.building ||
            String(row.display_name || "").split(",")[0] || city || "Location";
          const labelParts = [name, area, city, state].filter(Boolean)
            .filter((part, index, all) => all.findIndex(item => item.toLowerCase() === String(part).toLowerCase()) === index);
          const lat = Number(row.lat), lon = Number(row.lon);
          return {
            name: String(name), city: String(city), state: String(state), country: "India",
            label: labelParts.join(", "), lat, lon,
          } as Place;
        })
        .filter((place: Place) => Number.isFinite(place.lat) && Number.isFinite(place.lon) && isIndia(place.lat, place.lon))
        .filter((place: Place, index: number, all: Place[]) =>
          all.findIndex(item => item.label.trim().toLowerCase() === place.label.trim().toLowerCase()) === index);

      const origin = currentPosition || searchCenter;
      if (kind === "pickup" && origin) {
        const distanceKm = (place: Place) => {
          const rad = (n: number) => n * Math.PI / 180;
          const dLat = rad(place.lat - origin.lat), dLon = rad(place.lon - origin.lon);
          const a = Math.sin(dLat / 2) ** 2 + Math.cos(rad(origin.lat)) * Math.cos(rad(place.lat)) * Math.sin(dLon / 2) ** 2;
          return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        };
        options.sort((a, b) => distanceKm(a) - distanceKm(b));
      }
      if (requestId !== placeSearchRequestRef.current[kind]) return;
      setOptions(options);
    } catch (error) {
      if ((error as Error)?.name === "AbortError" || requestId !== placeSearchRequestRef.current[kind]) return;
      setOptions([]);
      setNotice("Location search is temporarily unavailable. Please try again.");
    } finally {
      if (requestId === placeSearchRequestRef.current[kind]) {
        setPlaceSearchLoading(previous => ({ ...previous, [kind]: false }));
      }
    }
  }

  useEffect(() => {
    const t = setTimeout(() => {
      if (activeSearch === "pickup") {
        void searchPlaces(pickup, "pickup");
      }
    }, 300);

    return () => clearTimeout(t);
  }, [pickup, activeSearch, searchCenter]);

  useEffect(() => {
    const t = setTimeout(() => {
      if (activeSearch === "drop") {
        void searchPlaces(drop, "drop");
      }
    }, 300);

    return () => clearTimeout(t);
  }, [drop, activeSearch, searchCenter]);

  async function useCurrentLocation() {
    setLocating(true);
    setNotice("");
    try {
      let lat: number;
      let lon: number;
      if (Capacitor.isNativePlatform()) {
        let permission = await Geolocation.checkPermissions();
        if (permission.location !== "granted" && permission.coarseLocation !== "granted") {
          permission = await Geolocation.requestPermissions();
        }
        if (permission.location !== "granted" && permission.coarseLocation !== "granted") {
          setNotice("Location permission is required. Allow QORZ location access in Android Settings.");
          return;
        }
        const position = await Geolocation.getCurrentPosition({
          enableHighAccuracy: false, timeout: 10000, maximumAge: 30000
        });
        lat = position.coords.latitude;
        lon = position.coords.longitude;
      } else {
        if (!navigator.geolocation) { setNotice("GPS is not supported on this device."); return; }
        const position = await new Promise<GeolocationPosition>((resolve, reject) =>
          navigator.geolocation.getCurrentPosition(resolve, reject, {
            enableHighAccuracy: false, timeout: 10000, maximumAge: 30000
          })
        );
        lat = position.coords.latitude;
        lon = position.coords.longitude;
      }
      if (!isIndia(lat, lon)) { setNotice("QORZ currently supports locations within India only."); return; }

      setSearchCenter({ lat, lon });
      setCurrentPosition({ lat, lon });
      setLocationPermissionDenied(false);
      const fallback: Place = { name: "Current location", label: "Current location", lat, lon };
      setPickup("Current location");
      setPickupPoint(fallback);
      setPickupOptions([]);
      setActiveSearch(null);
      setEditingLocations(false);
      setLocating(false);

      // Reverse geocoding is best-effort; the GPS pickup is already usable.
      const controller = new AbortController();
      const timeout = window.setTimeout(() => controller.abort(), 4000);
      try {
        const res = await fetch(`https://photon.komoot.io/reverse?lat=${lat}&lon=${lon}&lang=en`, { signal: controller.signal });
        if (!res.ok) return;
        const json = await res.json();
        const p = json.features?.[0]?.properties || {};
        const name = p.name || p.street || p.suburb || "Current location";
        const city = p.city || p.town || p.village || p.municipality || p.locality || p.district || "";
        const state = p.state || "";
        const place: Place = { name, city, state, lat, lon, label: [name, city, state].filter(Boolean).join(", ") || "Current location" };
        setPickup(place.label);
        setPickupPoint(place);
      } catch {
        // Keep the valid coordinate-based Current location selection.
      } finally {
        window.clearTimeout(timeout);
      }
    } catch (error: any) {
      console.error("QORZ location error:", error);
      const message = error?.message || "";
      setNotice(message.toLowerCase().includes("permission")
        ? "Location permission is required. Allow QORZ location access in Android Settings."
        : "Could not get your current location. Turn on device Location and try again.");
    } finally { setLocating(false); }
  }

  useEffect(() => {
    if (!pickupPoint || !dropPoint) {
      setDistance(null);
      setEta(null);
      setRouteGeometry([]);
      return;
    }

    let cancelled = false;

    setRouteLoading(true);

    fetch(
      `https://router.project-osrm.org/route/v1/driving/${pickupPoint.lon},${pickupPoint.lat};${dropPoint.lon},${dropPoint.lat}?overview=full&geometries=geojson`
    )
      .then((r) => r.json())
      .then((json) => {
        if (cancelled) return;

        const route = json.routes?.[0];

        if (route && route.distance > 0) {
          setDistance(route.distance / 1000);
          setEta(Math.round(route.duration / 60));
          setRouteGeometry((route.geometry?.coordinates || []).map((point: [number, number]) => [point[1], point[0]] as [number, number]));
        } else {
          setDistance(null);
          setEta(null);
          setRouteGeometry([]);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setDistance(null);
          setEta(null);
          setRouteGeometry([]);
        }
      })
      .finally(() => {
        if (!cancelled) setRouteLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [pickupPoint, dropPoint, area, service]);

  // Render real OpenStreetMap street tiles in both dashboard map areas.
  useEffect(() => {
    let cancelled = false;
    let maps: any[] = [];
    const mountMaps = () => {
      if (cancelled) return;
      const L = (window as any).L;
      if (!L) return;
      const createMap = (id: string, showRoute: boolean) => {
        const el = document.getElementById(id);
        if (!el) return;
        const map = L.map(el, { zoomControl: false, scrollWheelZoom: false, attributionControl: true, minZoom: 1 });
        const tileLayer = ensureQorzShortbread(L, map);
        tileLayer.on("tileerror", () => console.warn("QORZ route map tile failed to load."));
        const hasRoute = Boolean(pickupPoint && dropPoint);
        if (currentPosition) {
          L.circleMarker([currentPosition.lat, currentPosition.lon], {
            radius: 9, color: "#ffffff", weight: 3, fillColor: "#FF6B00", fillOpacity: 1
          }).addTo(map).bindTooltip("Your current location");
        }
        if (showRoute && hasRoute && routeGeometry.length > 1) {
          L.polyline(routeGeometry, { color: "#FFFFFF", weight: 9, opacity: 1, lineCap: "round", lineJoin: "round" }).addTo(map);
          const line = L.polyline(routeGeometry, { color: "#FF6B00", weight: 5, opacity: 1, lineCap: "round", lineJoin: "round" }).addTo(map);
          const pickupIcon = L.divIcon({className:"",html:'<span style="display:block;width:32px;height:32px;background:#16A34A;border:3px solid #fff;border-radius:50% 50% 50% 0;transform:rotate(-45deg);box-shadow:0 2px 8px #0004"></span>',iconSize:[38,38],iconAnchor:[19,36]});
          const dropIcon = L.divIcon({className:"",html:'<span style="display:block;width:32px;height:32px;background:#D32F2F;border:3px solid #fff;border-radius:50% 50% 50% 0;transform:rotate(-45deg);box-shadow:0 2px 8px #0004"></span>',iconSize:[38,38],iconAnchor:[19,36]});
          L.marker([pickupPoint!.lat, pickupPoint!.lon], {icon:pickupIcon}).addTo(map);
          L.marker([dropPoint!.lat, dropPoint!.lon], {icon:dropIcon}).addTo(map);
          map.fitBounds(line.getBounds(), { padding: [24, 24] });
        } else if (showRoute && hasRoute) {
          const points = [[pickupPoint!.lat, pickupPoint!.lon], [dropPoint!.lat, dropPoint!.lon]];
          L.polyline(points, { color: "#FFFFFF", weight: 9, opacity: 1, lineCap: "round", lineJoin: "round" }).addTo(map);
          L.polyline(points, { color: "#FF6B00", weight: 5, opacity: 1, lineCap: "round", lineJoin: "round" }).addTo(map);
          const pickupIcon = L.divIcon({className:"",html:'<span style="display:block;width:32px;height:32px;background:#16A34A;border:3px solid #fff;border-radius:50% 50% 50% 0;transform:rotate(-45deg);box-shadow:0 2px 8px #0004"></span>',iconSize:[38,38],iconAnchor:[19,36]});
          const dropIcon = L.divIcon({className:"",html:'<span style="display:block;width:32px;height:32px;background:#D32F2F;border:3px solid #fff;border-radius:50% 50% 50% 0;transform:rotate(-45deg);box-shadow:0 2px 8px #0004"></span>',iconSize:[38,38],iconAnchor:[19,36]});
          L.marker(points[0], {icon:pickupIcon}).addTo(map); L.marker(points[1], {icon:dropIcon}).addTo(map);
          map.fitBounds(points, { padding: [24, 24] });
        } else {
          const center = pickupPoint ? [pickupPoint.lat, pickupPoint.lon] : currentPosition ? [currentPosition.lat, currentPosition.lon] : [12.9716, 77.5946];
          map.setView(center, 13);
        }
        routeMapRef.current = map;
        maps.push(map);
        window.setTimeout(() => map.invalidateSize(), 100);
      };
      // The route map belongs only inside the booking form.
      createMap("qorz-route-map", true);
    };
    if ((window as any).L) mountMaps();
    else {
      if (!document.querySelector('link[data-qorz-leaflet]')) {
        const link = document.createElement("link");
        link.rel = "stylesheet";
        link.href = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.css";
        link.dataset.qorzLeaflet = "1";
        document.head.appendChild(link);
      }
      let script = document.querySelector('script[data-qorz-leaflet]') as HTMLScriptElement | null;
      if (!script) {
        script = document.createElement("script");
        script.src = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.js";
        script.dataset.qorzLeaflet = "1";
        document.body.appendChild(script);
      }
      if ((window as any).L) mountMaps();
      else script.addEventListener("load", mountMaps, { once: true });
    }
    return () => { cancelled = true; maps.forEach((map) => { try { map.remove(); } catch {} }); routeMapRef.current = null; };
  }, [pickupPoint, dropPoint, routeGeometry, currentPosition]);

  const fare = useMemo(() => {
    const travelDate =
      date && time ? new Date(`${date}T${time}`) : new Date();

    const hour = travelDate.getHours();
    const autoNight = hour >= 22 || hour < 5;
    const cabNight = hour >= 23 || hour < 5;

    if (service === "cab" && bookingArea === "city") {
      if (ride === "Auto") {
        const base = distance
          ? Math.max(36, 36 + Math.max(0, distance - 2) * 18)
          : 0;

        return base ? (autoNight ? base * 1.5 : base) : 0;
      }

      const rate = CITY_CAB[ride];

      const base =
        rate && distance
          ? Math.max(
              rate.min,
              rate.min +
                Math.max(0, distance - 4) *
                  (ac === "AC" ? rate.ac : rate.nonAc)
            )
          : 0;

      return base ? base + (cabNight ? 50 : 0) : 0;
    }

    if (service === "cab" && bookingArea === "outstation") {
      const rate = OUTSTATION[ride];
      return rate && distance
        ? distance * rate.one + rate.bata
        : 0;
    }

    if (service === "driver" && area === "city") {
      return tripType === "round-trip"
        ? 299 + Math.max(0, hours - 2) * 60 * 2.5
        : 399 + Math.max(0, hours - 2) * 60 * 2.5;
    }

        if (service === "driver" && area === "outstation") {
      if (tripType === "one-way") {
        return distance !== null
          ? 1000 + Math.max(0, distance - 250) * 2
          : 0;
      }

      return days === 1 ? 1300 : 1499 * days;
    }

    if (service === "rental" && rentalBookingArea === "city") {
      return RENTAL_CITY[ride]?.fares[packageIndex] || 0;
    }

    if (service === "rental" && rentalBookingArea === "outstation") {
      const rate = OUTSTATION[ride];
      const totalKm = distance ? distance * 2 : 0;

      return rate
        ? Math.max(totalKm, days * 300) * rate.round +
            rate.bata * days
        : 0;
    }

    return 0;
  }, [
    service,
    bookingArea,
    rentalBookingArea,
    area,
    ride,
    ac,
    distance,
    tripType,
    days,
    hours,
    packageIndex,
    date,
    time,
  ]);

  function recenterRouteMap() {
    const map = routeMapRef.current;
    if (!map || !pickupPoint || !dropPoint) return;
    const L = (window as any).L;
    if (routeGeometry.length > 1 && L) map.fitBounds(L.latLngBounds(routeGeometry), { padding: [24, 24], animate: true });
    else map.fitBounds([[pickupPoint.lat, pickupPoint.lon], [dropPoint.lat, dropPoint.lon]], { padding: [24, 24], animate: true });
  }

  function choosePlace(place: Place, kind: "pickup" | "drop") {
    const wasEditingExistingLocation = editingLocations;
    if (kind === "pickup") {
      setPickup(place.label);
      setPickupPoint(place);
      setPickupOptions([]);
    } else {
      setDrop(place.label);
      setDropPoint(place);
      setDropOptions([]);
    }

    // Normal flow advances from pickup to destination. Editing an already
    // selected pickup must not unexpectedly move the customer to destination.
    setActiveSearch(kind === "pickup" && !wasEditingExistingLocation ? "drop" : null);
    setEditingLocations(false);
    setDistance(null);
    setEta(null);
    setRouteGeometry([]);
    setSeatTrips([]);
    setSelectedSeatTrip(null);
    setSeatSearchDone(false);
  }

  function changeService(next: Service) {
    setService(next);
    setArea("city");
    setTripType(next === "cab" ? "one-way" : "round-trip");
    setDistance(null);
    setEta(null);
    setNotice("");

    setSeatShareMode(false);
    setSeatTrips([]);
    setSelectedSeatTrip(null);
    setSeatSearchDone(false);

    if (next === "cab" || next === "driver") {
      setRide("Sedan");
    }

    if (next === "rental") {
      setRide("Hatchback");
    }
  }

  function closeAuth() {
    setAuthOpen(false);
    setNotice("");
  }

  async function checkCustomerPhone() {
    await sendCustomerOtp();
  }

  async function registerCustomerAccount() {
    const digits = phone.replace(/\D/g, "");
    if (!fullName.trim() || fullName.trim().length < 2) { setNotice("Please enter your full name."); return; }
    if (!/^[6-9][0-9]{9}$/.test(digits)) { setNotice("Please enter a valid 10-digit Indian mobile number."); return; }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(accountEmail)) { setNotice("Please enter a valid email address."); return; }
    if (!/^\d{4}$/.test(accountPassword)) { setNotice("Passcode must be exactly 4 digits."); return; }
    if (accountPassword !== confirmPassword) { setNotice("Passcodes do not match."); return; }
    setBusy(true); setNotice("");
    try {
      const response = await fetch("/api/auth/register", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ fullName: fullName.trim(), phone: digits, email: accountEmail, password: accountPassword, accountType: "customer" }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not create account.");
      setAuthStep("phone");
      setPhone("");
      setAccountPassword("");
      setConfirmPassword("");
      setNotice("");
    } catch (error) { setNotice(error instanceof Error ? error.message : "Could not create account."); }
    finally { setBusy(false); }
  }

  async function loginCustomer() {
    const digits = phone.replace(/\D/g, "");
    if (!/^[6-9][0-9]{9}$/.test(digits) || !/^\d{4}$/.test(accountPassword)) { setNotice("Enter your 10-digit mobile number and 4-digit passcode."); return; }
    setBusy(true); setNotice("");
    try {
      const response = await fetch("/api/auth/passcode-login", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: digits, passcode: accountPassword, accountType: "customer" }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Login failed.");
      const { error } = await supabase.auth.setSession({ access_token: result.session.access_token, refresh_token: result.session.refresh_token });
      if (error) throw error;
      setAuthOpen(false); setAccountPassword(""); setNotice("Login successful.");
    } catch (error) { setNotice(error instanceof Error ? error.message : "Login failed."); }
    finally { setBusy(false); }
  }

  async function sendCustomerOtp() {
    const digits = phone.replace(/\D/g, "");
    if (!/^[6-9][0-9]{9}$/.test(digits)) { setNotice("Please enter a valid 10-digit Indian mobile number."); return; }
    setBusy(true); setNotice("");
    try {
      const response = await fetch("/api/auth/whatsapp-verification/send", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ phone: digits }) });
      const result = await response.json();
      if (!response.ok) throw new Error(result.error || "Could not send OTP.");
      setCustomerOtpReqId(result.requestId || "");
      setCustomerOtp("");
      setCustomerOtpSent(true);
      setOtpResendSeconds(Number(result.resendAfterSeconds) || 30);
      localStorage.setItem(PHONE_STORAGE_KEY, digits);
      setNotice("WhatsApp OTP sent. Please check your WhatsApp.");
    } catch (error) { setNotice(error instanceof Error ? error.message : "Could not send OTP."); }
    finally { setBusy(false); }
  }

  async function verifyCustomerOtp() {
    const digits = phone.replace(/\D/g, "");
    const code = customerOtp.replace(/\D/g, "");
    if (!/^[6-9][0-9]{9}$/.test(digits) || !/^\d{6}$/.test(code)) {
      setNotice("Enter the 6-digit OTP sent to your mobile number.");
      return;
    }
    setBusy(true); setNotice("");
    try {
      const response = await fetch("/api/auth/whatsapp-verification/verify", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ phone: digits, otp: code })
      });
      const result = await response.json();
      if (!response.ok || !result.session) throw new Error(result.error || "OTP verification failed.");
      const { error } = await supabase.auth.setSession({
        access_token: result.session.access_token,
        refresh_token: result.session.refresh_token
      });
      if (error) throw error;
      localStorage.setItem(PHONE_STORAGE_KEY, digits);
      setCustomerOtpSent(false);
      setCustomerOtp("");
      setCustomerOtpReqId("");
      setAuthOpen(false);
      setNotice("Mobile number verified successfully.");
    } catch (error) { setNotice(error instanceof Error ? error.message : "OTP verification failed."); }
    finally { setBusy(false); }
  }

  async function createCustomerProfile() {
    if (!session?.user || !customer) { setNotice("Your Customer ID is still loading. Please wait a moment."); return; }
    const name = fullName.trim();
    const digits = phone.replace(/[^0-9]/g, "").slice(-10);
    if (name.length < 2) { setNotice("Please enter your name."); return; }
    if (!profileDob) { setNotice("Please select your date of birth."); return; }
    if (!profileGender) { setNotice("Please select your gender."); return; }
    if (profileEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(profileEmail.trim())) { setNotice("Enter a valid email address or leave it blank."); return; }
    setBusy(true); setNotice("");
    const updates: Record<string, unknown> = {
      full_name: name,
      gender: profileGender,
      date_of_birth: profileDob,
      email: profileEmail.trim() || session.user.email || null
    };
    const { data, error } = await supabase.from("customers").update(updates).eq("id", session.user.id)
      .select("id, customer_code, full_name, phone, phone_verified, gender, date_of_birth, email").single();
    setBusy(false);
    if (error) { setNotice(`Profile update failed: ${error.message}`); return; }
    setCustomer(data as Customer); setProfileSetupOpen(false); setNotice("Your profile details have been saved.");
    await Promise.all([loadBookings(session.user.id), loadSeatShareBookings(session.user.id)]);
  }

  function skipCustomerProfile() {
    setProfileSetupOpen(false);
    setNotice(customer?.customer_code ? `You can add your details anytime. Customer ID: ${customer.customer_code}` : "You can complete your profile anytime.");
  }

  async function saveCustomerProfile() {
    if (!customer || !session?.user) return;

    const name = profileNameDraft.trim();
    const digits = profilePhoneDraft.replace(/[^0-9]/g, "").slice(-10);

    if (name.length < 2) {
      setNotice("Please enter a valid full name.");
      return;
    }
    if (!/^[6-9][0-9]{9}$/.test(digits)) {
      setNotice("Please enter a valid 10-digit Indian mobile number.");
      return;
    }

    setBusy(true);
    setNotice("");
    const { data, error } = await supabase
      .from("customers")
      .update({
        full_name: name,
        phone: `+91${digits}`,
        phone_verified: customer.phone === `+91${digits}` ? customer.phone_verified : false,
      })
      .eq("id", session.user.id)
      .select("id, customer_code, full_name, phone, phone_verified")
      .single();
    setBusy(false);

    if (error) {
      setNotice(`Profile update failed: ${error.message}`);
      return;
    }

    setCustomer(data as Customer);
    setProfileEditMode(false);
    setNotice("Your profile has been updated successfully.");
  }

  function getScheduledAt() {
    if (schedule === "now" && !seatShareMode) return null;
    if (!date || !time) return undefined;

    return new Date(`${date}T${time}`).toISOString();
  }

  async function searchSeatShareTrips() {
    setNotice("");

    if (!pickupPoint || !dropPoint) {
      setNotice(
        "Please select pickup and destination from the location suggestions."
      );
      return;
    }

    if (!seatShareEligible) {
      setNotice(
        "Seat Sharing is available for Outstation and Airport routes only."
      );
      return;
    }

    if (!date || !time) {
      setNotice(
        "Please select your travel date and preferred time."
      );
      return;
    }

    if (new Date(`${date}T${time}`).getTime() < Date.now()) {
      setNotice("Please select a future preferred date and time.");
      return;
    }

    setSeatSearchLoading(true);
    setSeatSearchDone(false);
    setSeatTrips([]);
    setSelectedSeatTrip(null);

    // Search the complete selected calendar day.
    // The customer's preferred time is recorded but is NOT
    // used to restrict the driver's departure times.
    const dayStart = new Date(`${date}T00:00:00`);
    const nextDay = new Date(dayStart);
    nextDay.setDate(nextDay.getDate() + 1);

    const { data, error } = await supabase
      .from("seat_share_trips")
      .select(
        "id, driver_user_id, pickup, dropoff, departure_at, total_seats, available_seats, fare_per_seat, status"
      )
      .eq("status", "published")
      .gte("departure_at", dayStart.toISOString())
      .lt("departure_at", nextDay.toISOString())
      .gte("available_seats", seatCount)
      .order("departure_at", { ascending: true });

    setSeatSearchLoading(false);
    setSeatSearchDone(true);

    if (error) {
      setNotice(`Seat Sharing search failed: ${error.message}`);
      return;
    }

    const matchingTrips = ((data || []) as SeatShareTrip[]).filter(
      (trip) => {
        const futureTrip =
          new Date(trip.departure_at).getTime() > Date.now();

        const enoughSeats = trip.available_seats >= seatCount;

        const pickupMatches = matchesRouteLocation(
          trip.pickup,
          pickupPoint
        );

        const dropMatches = matchesRouteLocation(
          trip.dropoff,
          dropPoint
        );

        return (
          futureTrip &&
          enoughSeats &&
          pickupMatches &&
          dropMatches
        );
      }
    );

    setSeatTrips(matchingTrips);

    if (matchingTrips.length === 0) {
      setNotice(
        "No matching published trips are available for this route on the selected date."
      );
    } else {
      setNotice(
        `${matchingTrips.length} matching trip(s) found for your selected date.`
      );
    }
  }

  async function bookSeatShareTrip() {
    setNotice("");

    if (!session?.user) {
      setAuthOpen(true);
      return;
    }

    if (!customer) {
      setProfileSetupOpen(true);
      return;
    }

    if (!selectedSeatTrip) {
      setNotice("Please select a Seat Sharing trip.");
      return;
    }

    if (seatCount < 1 || seatCount > 4) {
      setNotice("You can book between 1 and 4 seats.");
      return;
    }

    if (selectedSeatTrip.available_seats < seatCount) {
      setNotice(
        "Not enough seats are available. Please check timings again."
      );
      return;
    }

    setSeatBookingLoading(true);

    const { data, error } = await supabase.rpc(
      "book_seat_share_trip",
      {
        p_trip_id: selectedSeatTrip.id,
        p_seats: seatCount,
      }
    );

    setSeatBookingLoading(false);

    if (error) {
      setNotice(
        `Seat Sharing booking failed: ${error.message}`
      );
      return;
    }

    const result = Array.isArray(data) ? data[0] : data;

    if (!result?.booking_code) {
      setNotice(
        "Booking response was incomplete. Please check your Booking History before trying again."
      );
      return;
    }

    setNotice(
      `Your Seat Sharing booking is successful! Booking ID: ${result.booking_code}. ${result.seats_booked} seat(s) confirmed. Total: ${money(Number(result.total_fare))}.`
    );

    setSelectedSeatTrip(null);
    setSeatTrips([]);
    setSeatSearchDone(false);

    await loadSeatShareBookings(session.user.id);
  }

  function getVehicleFare(vehicle: Ride) {
    const travelDate = date && time ? new Date(`${date}T${time}`) : new Date();
    const hour = travelDate.getHours();
    const autoNight = hour >= 22 || hour < 5;
    const cabNight = hour >= 23 || hour < 5;
    const cabRateKey = vehicle;
    const rentalRateKey = vehicle === "Ertiga" ? "MPV" : vehicle === "Crysta" ? "SUV" : vehicle;

    if (service === "cab" && bookingArea === "city") {
      if (vehicle === "Auto") {
        const base = distance ? Math.max(36, 36 + Math.max(0, distance - 2) * 18) : 0;
        return base ? (autoNight ? base * 1.5 : base) : 0;
      }
      const rate = CITY_CAB[cabRateKey];
      const base = rate && distance
        ? Math.max(rate.min, rate.min + Math.max(0, distance - 4) * (ac === "AC" ? rate.ac : rate.nonAc))
        : 0;
      return base ? base + (cabNight ? 50 : 0) : 0;
    }

    if (service === "cab" && bookingArea === "outstation") {
      const rate = OUTSTATION[cabRateKey];
      return rate && distance ? distance * rate.one + rate.bata : 0;
    }

    if (service === "rental" && rentalBookingArea === "city") {
      return RENTAL_CITY[rentalRateKey]?.fares[packageIndex] || 0;
    }

    if (service === "rental" && rentalBookingArea === "outstation") {
      const rate = OUTSTATION[cabRateKey];
      const totalKm = distance ? distance * 2 : 0;
      return rate ? Math.max(totalKm, days * 300) * rate.round + rate.bata * days : 0;
    }

    return 0;
  }

  async function book(overrideRide?: Ride) {
    const bookingRide = overrideRide || ride;
    const bookingFare = overrideRide ? getVehicleFare(bookingRide) : fare;
    if (overrideRide) setRide(overrideRide);
    setNotice("");

    if (seatShareMode) {
      await bookSeatShareTrip();
      return;
    }

    if (!session?.user) {
      setAuthOpen(true);
      return;
    }

    if (!customer) {
      setProfileSetupOpen(true);
      return;
    }

    if (activeServiceBookings[service]) {
      const label = service === "cab" ? "Cab" : service === "driver" ? "Driver" : "Cab Rental";
      setNotice(`You already have an active ${label} booking. Complete or cancel it before booking another ${label}.`);
      return;
    }

    if (!pickup.trim()) {
      setNotice("Please select a pickup location.");
      return;
    }

    if (!drop.trim()) {
      setNotice("Please select a destination.");
      return;
    }

    if (!pickupPoint || !dropPoint) {
      setNotice(
        "Please choose both locations from the suggestions."
      );
      return;
    }

    if ((service === "cab" || service === "rental") && !bookingArea) {
      setNotice(
        "Please select both locations from the suggestions so we can detect City / Outstation."
      );
      return;
    }

    
    const needsRoadDistance =
  service === "cab" ||
  (service === "rental" && rentalBookingArea === "outstation") ||
  (service === "driver" &&
    area === "outstation" &&
    tripType === "one-way");

    if (
      needsRoadDistance &&
      (distance === null || routeLoading)
    ) {
      setNotice(
        "Please wait while we calculate the road distance."
      );
      return;
    }


    if (schedule === "later" && (!date || !time)) {
      setNotice("Please select your pickup date and time.");
      return;
    }

    if (!bookingFare) {
      setNotice(
        "Fare could not be calculated. Please check your locations."
      );
      return;
    }

    const scheduledAt = getScheduledAt();

    if (scheduledAt === undefined) {
      setNotice("Please select date and time.");
      return;
    }

    const serviceLabel =
      service === "cab"
        ? bookingArea === "city"
          ? "cab_city"
          : "cab_outstation"
        : service === "driver"
          ? area === "city"
            ? "driver_city"
            : "driver_outstation"
          : rentalBookingArea === "city"
            ? "rental_city"
            : "rental_outstation";

    const details = {
      service,
      area: service === "driver" ? area : service === "rental" ? rentalBookingArea : bookingArea,
      booking_schedule: schedule,
      trip_type: service === "cab" ? "one-way" : tripType,
      ac_preference:
        service === "rental" || service === "cab" ? ac : null,
      distance_km: distance,
      eta_minutes: eta,
      hours:
        service === "driver" && area === "city" ? hours : null,
      days:
        (service === "driver" && area === "outstation") || (service === "rental" && rentalBookingArea === "outstation") ? days : null,
      rental_package:
        service === "rental" && rentalBookingArea === "city"
          ? `${RENTAL_CITY_PACKAGES[packageIndex].hours} hours / ${RENTAL_CITY_PACKAGES[packageIndex].km} km`
          : null,
      rental_included_hours:
        service === "rental" && rentalBookingArea === "city"
          ? RENTAL_CITY_PACKAGES[packageIndex].hours
          : null,
      rental_included_km:
        service === "rental" && rentalBookingArea === "city"
          ? RENTAL_CITY_PACKAGES[packageIndex].km
          : null,
      rental_extra_hour_charge:
        service === "rental" && rentalBookingArea === "city"
          ? RENTAL_CITY[bookingRide === "Ertiga" ? "MPV" : bookingRide === "Crysta" ? "SUV" : bookingRide]?.extraHour ?? null
          : null,
      rental_extra_km_charge:
        service === "rental" && rentalBookingArea === "city"
          ? RENTAL_CITY[bookingRide === "Ertiga" ? "MPV" : bookingRide === "Crysta" ? "SUV" : bookingRide]?.extraKm ?? null
          : null,
      gear: service === "driver" ? gear : null,
      customer_vehicle_class:
        service === "driver" ? driverVehicle : null,
      note:
        service === "rental" && ac
          ? "AC/Non-AC is a preference only; same fare. Subject to availability."
          : null,
      toll_parking: "Actual charges, if applicable, are extra.",
      pickup_lat: pickupPoint?.lat ?? null,
      pickup_lng: pickupPoint?.lon ?? null,
      drop_lat: dropPoint?.lat ?? null,
      drop_lng: dropPoint?.lon ?? null,
    };

    setBusy(true);

    const { data, error } = await supabase
      .from("bookings")
      .insert({
        user_id: session.user.id,
        service_type: serviceLabel,
        vehicle_type:
          service === "driver"
            ? `Driver (${driverVehicle})`
            : bookingRide,
        pickup,
        dropoff: drop,
        scheduled_at: scheduledAt,
        estimated_fare: bookingFare,
        status: "requested",
        booking_details: schedule === "now" ? { ...details, search_started_at: new Date().toISOString() } : details,
      })
      .select("*")
      .single();

    setBusy(false);

    if (error) {
      setNotice(`Booking failed: ${error.message}`);
      return;
    }

    if (schedule === "now") {
      void dispatchBookingRealtime((data as Booking).id);
      const startedAt = new Date().toISOString();
      const searchingBooking = { ...(data as Booking), booking_details: { ...((data as Booking).booking_details || {}), search_started_at: startedAt } };
      try { localStorage.setItem("qorz_search_started_" + searchingBooking.id, startedAt); } catch {}
      setInstantSearchBooking(searchingBooking);
      setInstantSearchElapsed(0);
      setNotice("");
    } else {
      setAdvanceConfirmationBooking(data as Booking);
      setNotice("");
    }

    await loadBookings(session.user.id);

    setPickup("");
    setDrop("");
    setPickupPoint(null);
    setDropPoint(null);
    setDistance(null);
    setEta(null);
  }

  async function signOut() {
    // Show the mandatory login screen immediately while Supabase clears the session.
    setProfileOpen(false);
    setProfileSetupOpen(false);
    setMenuOpen(false);
    setBottomPanel(null);
    setAuthOpen(true);
    setNotice("");

    const { error } = await supabase.auth.signOut();
    if (error) {
      setAuthOpen(false);
      setNotice("Sign out failed. Please try again.");
      return;
    }

    localStorage.removeItem(PHONE_STORAGE_KEY);
    setSession(null);
    setCustomer(null);
    setBookings([]);
    setSeatBookings([]);
    setProfileEditMode(false);
  }

  const vehicleOptions =
    service === "cab"
      ? bookingArea === "city"
        ? ["Auto", "Hatchback", "Sedan", "Ertiga", "Crysta"]
        : ["Hatchback", "Sedan", "Ertiga", "Crysta"]
      : service === "rental"
        ? ["Hatchback", "Sedan", "Ertiga", "Crysta"]
        : [];

  const vehicleAsset: Record<string, string> = {
    Auto: "/qorz-assets/autorikshaw_right_side_cutout.png",
    Hatchback: "/qorz-assets/hatchback_car_rightside_cutout.png",
    Sedan: "/qorz-assets/sedan_car_rightside_cutout.png",
    Ertiga: "/qorz-assets/ertiga_car_right_side_cutout.png",
    Crysta: "/qorz-assets/crysta_car_rightside_cutout.png",
  };
  const defaultProfileIcon = customer?.gender === "male"
    ? "/qorz-assets/man_profile_icon.png"
    : customer?.gender === "female"
      ? "/qorz-assets/woman_profile_icon.png"
      : null;

  const needsDate =
    seatShareMode ||
    service !== "cab" ||
    bookingArea === "outstation" ||
    schedule === "later";

  const selectedSeatFare = selectedSeatTrip
    ? Number(selectedSeatTrip.fare_per_seat) * seatCount
    : 0;
  const unreadNotificationCount = bookings.filter((booking) => !readNotificationKeys.includes(notificationKey(booking))).length;

  return (
    <main className="site-shell">

      <style jsx global>{`
        /* Mobile layout fixes: preserve the approved QORZ design while preventing clipped controls. */
        @media(max-width:640px){
          .booking-card .location-input{min-width:0;gap:8px;padding-left:12px!important;padding-right:12px!important;}
          .booking-card .location-input input{flex:1 1 0!important;width:0!important;min-width:0!important;max-width:100%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;font-size:13px!important;}
          .booking-card .location-input .gps-button{flex:0 0 42px!important;width:42px!important;}
          .site-shell{padding-bottom:calc(160px + env(safe-area-inset-bottom,0px))!important;}
          .qorz-bottom-nav-redesign{bottom:env(safe-area-inset-bottom,0px)!important;}
          .qorz-home-install-options{scroll-margin-bottom:calc(88px + env(safe-area-inset-bottom,0px));}
        }
        @supports(height:100dvh){.site-shell{min-height:100dvh;}}

        .qorz-fixed-header{display:flex;align-items:center;gap:16px}
        .qorz-header-customer-clean{flex:1;min-width:0;margin-left:0}
        .qorz-header-notifications{position:relative;width:48px;height:48px;border:0;border-radius:50%;background:#fff;color:#f36b0b;display:grid;place-items:center;box-shadow:0 2px 12px rgba(15,27,45,.10);cursor:pointer;flex:none}
        .qorz-notification-count{position:absolute;right:-3px;top:-4px;min-width:18px;height:18px;padding:0 4px;border-radius:99px;background:#e53935;color:#fff;font-size:10px;font-weight:800;display:grid;place-items:center;border:2px solid #fff}
        .qorz-service-tiles{display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr));gap:10px!important;align-items:center;justify-items:center;margin:18px 0 22px!important}
        .qorz-service-tile,.qorz-service-tile.active{width:100%!important;min-width:0!important;min-height:0!important;padding:0!important;border:0!important;border-radius:0!important;background:transparent!important;box-shadow:none!important;display:flex!important;flex-direction:column;align-items:center;justify-content:center;gap:6px;color:#0f1b2d!important}
        .qorz-service-tile:focus-visible{outline:2px solid #f36b0b;outline-offset:4px;border-radius:8px}
        .qorz-service-tile>span:last-child{font-size:14px!important;font-weight:800!important;line-height:1.2;color:#0f1b2d!important;white-space:nowrap}
        .qorz-service-art{height:90px;width:100%;display:flex;align-items:center;justify-content:center;font-size:66px;line-height:1;background:transparent!important;box-shadow:none!important;border:0!important}
        .qorz-cab-art,.qorz-driver-art,.qorz-rental-art{filter:drop-shadow(0 5px 4px rgba(15,27,45,.10))}
        .qorz-tagline-colors{background:transparent!important;box-shadow:none!important;border:0!important;text-align:center}
        .qorz-tagline-colors span{color:#0f1b2d!important}.qorz-tagline-colors em{color:#f36b0b!important;font-style:normal}.qorz-tagline-colors strong{color:#7b2cbf!important}
        .qorz-bottom-nav-redesign{height:68px!important;min-height:68px!important;background:#fff!important;box-shadow:0 -5px 18px rgba(15,27,45,.10)!important;display:grid!important;grid-template-columns:repeat(4,minmax(0,1fr));padding:4px 8px!important;gap:2px!important}
        .qorz-bottom-nav-redesign>button{height:60px!important;min-width:0!important;display:flex!important;flex-direction:column!important;align-items:center!important;justify-content:center!important;gap:2px!important;color:#77808d!important;background:transparent!important;border:0!important;border-radius:12px!important;font-weight:800!important;font-size:11px!important}
        .qorz-bottom-nav-redesign>button svg{width:24px;height:24px}
        .qorz-bottom-nav-redesign>button.active{color:#f36b0b!important;background:#fff1e7!important}
        .qorz-bottom-nav-redesign>button.active svg{color:#f36b0b!important}
        .qorz-bottom-profile-photo,.qorz-profile-initial{width:32px;height:32px;border-radius:50%;object-fit:cover;border:2px solid #929aa5;display:grid;place-items:center}
        .qorz-bottom-nav-redesign>button.active .qorz-bottom-profile-photo{border:2px solid #f36b0b}
        .qorz-profile-initial{background:#fff1e7;color:#f36b0b;font-weight:900;font-size:16px}
        .qorz-profile-generic-icon{width:32px;height:32px;border-radius:50%;display:grid;place-items:center;background:#fff1e7;color:#f36b0b;border:2px solid #f36b0b}
        .app-panel-profile-avatar{width:42px;height:42px;min-width:42px;border-radius:50%;overflow:hidden;background:#fff1e7;border:2px solid #f36b0b;display:grid;place-items:center}.app-panel-profile-avatar img{width:100%;height:100%;object-fit:cover}.app-panel-profile-avatar .qorz-profile-generic-icon{width:100%;height:100%;border:0}
        @media(max-width:420px){.qorz-service-tiles{gap:6px!important}.qorz-service-art{height:82px;font-size:58px}.qorz-service-tile>span:last-child{font-size:12px!important}}
        .site-shell{background:linear-gradient(rgba(255,255,255,.65),rgba(255,255,255,.65)),url('/qorz-assets/india_wide_locations_indian_street.jpg') center top/cover fixed no-repeat!important}
        .qorz-fixed-header{background:rgba(255,255,255,.5)!important;backdrop-filter:blur(14px)!important;-webkit-backdrop-filter:blur(14px)!important}
        .qorz-bottom-nav-redesign{background:rgba(255,255,255,.5)!important;backdrop-filter:blur(14px)!important;-webkit-backdrop-filter:blur(14px)!important}
        .qorz-service-art{width:90px!important;height:90px!important;flex:none;border-radius:50%;background:#FFE8D6!important;color:#FF6B00!important;display:flex;align-items:center;justify-content:center}
        .qorz-home-booking-options{display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr))!important;align-items:center!important;gap:12px!important;width:100%!important;margin:14px 0!important}
        .qorz-home-booking-option{display:flex!important;align-items:center!important;justify-content:center!important;width:100%!important;min-width:0!important;height:116px!important;min-height:0!important;padding:4px!important;margin:0!important;overflow:visible!important;border:2px solid transparent!important;border-radius:12px!important;background:transparent!important;box-shadow:none!important;cursor:pointer!important;appearance:none!important;-webkit-appearance:none!important}
        .qorz-home-booking-option.selected{border-color:#168447!important}
        .qorz-home-booking-image{display:block!important;width:100%!important;height:100%!important;min-width:0!important;min-height:0!important;max-width:100%!important;max-height:100%!important;object-fit:contain!important;object-position:center!important;margin:0!important}
        .qorz-home-booking-option:focus-visible{outline:2px solid #168447!important;outline-offset:2px!important}
        #qorz-next-booking-options{scroll-margin-top:92px!important}
        @media(max-width:380px){.qorz-home-booking-options{gap:6px!important}.qorz-home-booking-option{height:104px!important;padding:3px!important}}
        .qorz-fixed-service-actions{margin:12px 0 16px!important;gap:8px!important}
        .qorz-fixed-service-actions .qorz-service-tile{min-height:112px!important;padding:8px 4px!important;border:1px solid rgba(243,107,11,.24)!important;border-radius:14px!important;background:rgba(255,255,255,.78)!important;box-shadow:0 3px 12px rgba(15,27,45,.06)!important;gap:5px!important}
        .qorz-fixed-service-actions .qorz-service-tile.active{background:#fff0e4!important;border:1.5px solid #f36b0b!important}
        .qorz-fixed-service-actions .qorz-service-tile>span:last-child{font-size:13px!important;font-weight:900!important;color:#172234!important;text-align:center;white-space:normal!important}
        .qorz-fixed-service-actions .qorz-service-image{width:100%!important;height:68px!important;max-width:116px!important;object-fit:contain!important}
        .qorz-service-art svg{color:#FF6B00!important}
        .qorz-header-notifications{background:transparent!important;color:#FF6B00!important;box-shadow:none!important}
        .qorz-header-notifications .qorz-bell-gif{width:42px;height:42px;object-fit:contain;display:block;background:transparent}
        .vehicle-grid .vehicle-option{background:transparent!important;border:0!important;box-shadow:none!important;border-radius:0!important;padding:8px 4px!important;display:flex!important;flex-direction:column!important;align-items:center!important;justify-content:center!important;gap:8px!important;min-width:0}
        .vehicle-grid .vehicle-option .vehicle-photo{width:100%!important;max-width:132px!important;height:78px!important;object-fit:contain!important;background:transparent!important;border:0!important;border-radius:0!important;box-shadow:none!important;cursor:pointer}
        .vehicle-grid .vehicle-option span{font-weight:700}
        .vehicle-grid .vehicle-option .vehicle-check{display:none!important}
        .vehicle-grid .vehicle-option.selected{outline:0!important}
        .vehicle-grid .vehicle-option.selected .vehicle-photo{transform:scale(1.04)}
        .vehicle-grid .vehicle-option.seat-share-option .vehicle-photo{max-width:100px!important}
        .qorz-fixed-service-actions{margin:16px 0 20px!important;display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr))!important;gap:10px!important}
        .qorz-fixed-service-actions .qorz-service-tile{background:transparent!important;border:0!important;box-shadow:none!important;border-radius:0!important;padding:0!important}
        .qorz-fixed-service-actions .qorz-service-image{width:100px;height:84px;max-width:100%;object-fit:contain;display:block;background:transparent;border:0;box-shadow:none;filter:none}
        .qorz-fixed-service-actions .qorz-service-tile>span:last-child{font-size:13px!important;font-weight:800!important;white-space:nowrap}
        .vehicle-list{display:flex;flex-direction:column;gap:10px;width:100%;margin:12px 0 18px}
        .vehicle-row{width:100%;min-height:96px;display:grid;grid-template-columns:112px minmax(0,1fr) auto;align-items:center;gap:12px;padding:8px 0;background:transparent;border:0;border-bottom:1px solid rgba(120,100,85,.16);box-shadow:none;border-radius:0;cursor:pointer;text-align:left}
        .vehicle-row-image{width:108px;height:76px;object-fit:contain;background:transparent;border:0;box-shadow:none;display:block}
        .vehicle-row-middle{min-width:0;display:flex;flex-direction:column;gap:9px}
        .vehicle-row-middle>strong{font-size:14px;font-weight:800}
        .vehicle-row-ac{display:flex;gap:5px;align-items:center}
        .vehicle-row-ac button{padding:5px 9px;border:1px solid rgba(120,100,85,.24);border-radius:20px;background:transparent;color:inherit;font-size:11px;font-weight:700}
        .vehicle-row-ac button.active{border-color:#f36b0b;color:#f36b0b}
        .vehicle-row-fare{font-size:14px;font-weight:900;white-space:nowrap;display:flex;align-items:center;gap:8px}
        .vehicle-row-arrow{color:#7b6557;flex:none}
        .selected-route-inline{display:grid;grid-template-columns:minmax(0,1fr) auto auto;align-items:center;gap:7px;padding:8px 10px;margin:8px 0 12px;background:rgba(255,255,255,.92);border:1px solid rgba(120,100,85,.18);border-radius:10px}
        .selected-route-text{display:flex;align-items:center;gap:7px;min-width:0;font-size:12px;font-weight:700;line-height:1.25}
        .selected-route-text span{min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .selected-route-text b{color:#f36b0b;flex:none}
        .selected-route-inline>button{border:1px solid #f36b0b;border-radius:8px;background:#fff;color:#c95408;padding:6px 9px;font-size:12px;font-weight:800}
        .booking-card .location-input{min-height:44px!important;padding-top:5px!important;padding-bottom:5px!important}
        .qorz-map-wrap{position:relative;width:100vw;margin-left:calc(50% - 50vw)}
        .qorz-real-map{width:100%;height:220px;border-radius:0!important;border:0!important;box-shadow:none!important}
        .qorz-map-recenter{position:absolute;right:12px;bottom:12px;z-index:500;width:40px;height:40px;border:0;border-radius:50%;background:#fff;color:#e9650b;box-shadow:0 2px 10px rgba(0,0,0,.22);display:grid;place-items:center}
        .seat-share-start-price{display:block;font-size:11px;font-weight:600;color:#78685e;margin-top:3px}
        .seat-share-inline{display:flex;align-items:center;gap:12px;margin:12px 0;padding:0;border:0;background:transparent;box-shadow:none;font-weight:800}
        .seat-share-inline img{width:64px;height:56px;object-fit:contain;background:transparent}
        .qorz-real-map{width:100%;height:190px;border-radius:12px;overflow:hidden;background:#eee}
        .qorz-hero-real-map{width:42%;min-width:120px;height:150px;border-radius:12px;overflow:hidden;background:#eee}
        .pin-map-actions{display:grid;grid-template-columns:1fr 1fr;gap:10px;width:100%}
        .pin-map-actions .pin-map-confirm{width:100%}
        @media(max-width:390px){.vehicle-row{grid-template-columns:84px minmax(0,1fr) auto;gap:7px;min-height:86px}.vehicle-row-image{width:82px;height:64px}.vehicle-row-fare{font-size:12px}.vehicle-row-ac button{padding:4px 7px;font-size:10px}.qorz-fixed-service-actions .qorz-service-image{height:72px}}
        .pin-location-link .pin-location-gif{width:20px;height:20px;object-fit:contain;vertical-align:middle;background:transparent}
        .qorz-profile-default-icon{width:32px;height:32px;border-radius:50%;object-fit:cover;border:2px solid #929aa5;display:block}
        .qorz-bottom-nav-redesign>button.active .qorz-profile-default-icon{border-color:#f36b0b}
        .booking-card{background:rgba(255,255,255,.90)!important;border:1px solid #000!important;box-shadow:0 4px 18px rgba(0,0,0,.10)!important;backdrop-filter:blur(2px)!important;-webkit-backdrop-filter:blur(2px)!important}
        .booking-card .booking-switch-row{gap:7px!important}
        .booking-card .schedule-row,.booking-card .compact-choice{gap:6px!important}
        .booking-card .schedule-row .pill,.booking-card .compact-choice .choice{padding-top:5px!important;padding-bottom:5px!important;min-height:32px!important;line-height:1.1!important}
        .booking-card .location-input{background:#fff!important;border:1px solid #FFD9B3!important}
        .instant-search-radar{position:relative;width:150px;height:150px;border-radius:50%;display:grid;place-items:center;background:radial-gradient(circle,rgba(255,107,0,.12) 0 16%,transparent 17% 100%);overflow:hidden}
        .instant-search-radar:before,.instant-search-radar:after{content:"";position:absolute;border:2px solid rgba(255,107,0,.35);border-radius:50%;inset:12px;animation:qorz-radar-pulse 2s ease-out infinite}
        .instant-search-radar:after{animation-delay:1s}
        .instant-search-radar-sweep{position:absolute;inset:0;border-radius:50%;background:conic-gradient(from 0deg,transparent 0 72%,rgba(255,107,0,.38) 100%);animation:qorz-radar-spin 1.6s linear infinite}
        .instant-search-radar-pin{position:relative;z-index:2;width:54px;height:54px;object-fit:contain;animation:qorz-pin-pulse 1s ease-in-out infinite}
        @keyframes qorz-radar-spin{to{transform:rotate(360deg)}}
        @keyframes qorz-radar-pulse{0%{transform:scale(.65);opacity:.8}100%{transform:scale(1.35);opacity:0}}
        @keyframes qorz-pin-pulse{0%,100%{transform:scale(1)}50%{transform:scale(1.12)}}
        .booking-card .location-input input{background:transparent!important}
        .instant-search-screen h2.instant-search-title{color:#00A651!important;font-size:18px!important;font-weight:800!important;text-align:center;background:transparent!important;box-shadow:none!important;border:0!important}
        .instant-search-screen h2.instant-search-title::after{content:"";display:inline-block;width:1.25em;text-align:left;animation:qorz-search-dots 1s steps(4,end) infinite}
        .instant-search-elapsed{display:block;margin:8px 0 12px;color:#858b94;font-size:13px;font-weight:500;text-align:center}
        @keyframes qorz-search-dots{0%{content:""}25%{content:"."}50%{content:".."}75%,100%{content:"..."}}
        /* Shared white service panel with a defined right/bottom edge shadow. */
        .qorz-fixed-service-actions{width:100%!important;box-sizing:border-box!important;display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr))!important;align-items:center!important;gap:8px!important;margin:12px 0 18px!important;padding:10px 8px!important;border:1px solid rgba(255,255,255,.98)!important;border-radius:18px!important;background:#fff!important;backdrop-filter:blur(10px)!important;-webkit-backdrop-filter:blur(10px)!important;box-shadow:5px 6px 0 rgba(15,27,45,.10),7px 9px 16px rgba(15,27,45,.10)!important}
        .qorz-fixed-service-actions .qorz-service-tile,.qorz-fixed-service-actions .qorz-service-tile.active{position:relative!important;min-width:0!important;min-height:108px!important;display:flex!important;flex-direction:column!important;align-items:center!important;justify-content:center!important;gap:6px!important;padding:6px 3px 10px!important;border:0!important;border-radius:10px!important;background:transparent!important;box-shadow:none!important}
        .qorz-fixed-service-actions .qorz-service-tile.active{background:rgba(255,244,236,.42)!important}
        .qorz-fixed-service-actions .qorz-service-tile.active::after{content:""!important;position:absolute!important;left:0!important;right:-5px!important;bottom:1px!important;height:4px!important;border-radius:0 5px 5px 0!important;background:#f36b0b!important;box-shadow:4px 3px 7px rgba(243,107,11,.42)!important}
        .qorz-fixed-service-actions .qorz-service-image{width:100%!important;height:70px!important;max-width:112px!important;object-fit:contain!important;display:block!important;background:transparent!important;border:0!important;box-shadow:none!important}
        .qorz-fixed-service-actions .qorz-service-tile>span:last-child{font-size:13px!important;font-weight:900!important;line-height:1.15!important;color:#172234!important;text-align:center!important;white-space:normal!important}
        /* Contain Leaflet layers inside their map frames so they cannot cover dialogs or other tabs. */
        .qorz-real-map,.qorz-pin-map,.qorz-hero-real-map{position:relative!important;z-index:0!important;isolation:isolate!important;overflow:hidden!important}
        .qorz-real-map .leaflet-container,.qorz-pin-map .leaflet-container,.qorz-hero-real-map .leaflet-container{position:relative!important;z-index:0!important}
        .qorz-real-map .leaflet-pane,.qorz-pin-map .leaflet-pane,.qorz-hero-real-map .leaflet-pane{z-index:1!important}
        .qorz-real-map .leaflet-top,.qorz-real-map .leaflet-bottom,.qorz-pin-map .leaflet-top,.qorz-pin-map .leaflet-bottom{z-index:2!important}

        /* Correct mobile home layout: use the actual service tile classes rendered above. */
        @media (max-width: 640px) {
          .site-shell { padding-bottom: calc(84px + env(safe-area-inset-bottom, 0px)) !important; }
          .footer.qorz-app-footer { margin: 0 !important; padding: 4px 8px !important; min-height: 0 !important; }
          .qorz-home-booking-options {
            display: grid !important;
            grid-template-columns: repeat(3, minmax(0, 1fr)) !important;
            align-items: center !important;
            gap: 8px !important;
            margin: 10px 0 14px !important;
          }
          .qorz-home-booking-options .qorz-home-booking-option {
            width: 100% !important;
            height: 116px !important;
            min-height: 116px !important;
            padding: 4px !important;
            display: flex !important;
            align-items: center !important;
            justify-content: center !important;
            overflow: hidden !important;
            box-sizing: border-box !important;
          }
          .qorz-home-booking-options .qorz-home-booking-image {
            display: block !important;
            width: 100% !important;
            height: 88px !important;
            max-width: 100% !important;
            max-height: 88px !important;
            object-fit: contain !important;
            object-position: center !important;
            margin: 0 auto !important;
          }
          .qorz-home-booking-options .qorz-home-booking-image[src*="bookadriver_icon_new"] {
            transform: scale(.78) !important;
            transform-origin: center !important;
          }
        }
        @media (max-width: 380px) {
          .qorz-home-booking-options { gap: 5px !important; }
          .qorz-home-booking-options .qorz-home-booking-option { height: 108px !important; min-height: 108px !important; }
          .qorz-home-booking-options .qorz-home-booking-image { height: 82px !important; max-height: 82px !important; }
        }
      `}</style>
      <style jsx global>{`
        /* QORZ Customer App brand refresh: visual styles only. */
        :root{--qorz-orange:#FF6B00;--qorz-orange-deep:#E85D00;--qorz-yellow:#FFC107;--qorz-red:#D32F2F;--qorz-cream:#FFF8F0;--qorz-ink:#111;--qorz-muted:#5A5A5A;--qorz-border:#F1E2D5;--qorz-shadow-soft:0 4px 16px rgba(60,35,15,.07)}
        html,body,.site-shell{background:#FFF8F0!important;color:#111!important}body{font-family:Manrope,'Plus Jakarta Sans',Arial,sans-serif!important}.site-shell{background-image:none!important}
        .topbar,.qorz-fixed-header{background:rgba(255,248,240,.94)!important;border-color:#F1E2D5!important}
        .booking-card,.auth-modal,.app-menu-panel,.pin-map-panel,.advance-confirmation-card,.fare-panel,.seat-share-panel,.history-item,.notification-card,.route-summary-card,.dashboard-brand-banner,.trust-strip{background:#fff!important;border:1px solid #F1E2D5!important;border-radius:16px!important;box-shadow:0 6px 22px rgba(70,42,20,.08)!important}
        .booking-card{border:0!important;outline:0!important;backdrop-filter:none!important;padding:16px!important}
        .location-input{height:56px!important;min-height:56px!important;border:1px solid #E8D9CC!important;border-radius:12px!important;background:#fff!important;box-shadow:none!important}.location-input input{font-size:14px!important;color:#111!important}
        .location-shortcuts{gap:14px!important}.pin-location-link{color:#E85D00!important;text-decoration:none!important}.saved-location-link{color:#5A5A5A!important}.gps-button{background:#FF6B00!important;color:#fff!important;border-radius:12px!important}
        .qorz-fixed-service-actions{display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr))!important;gap:12px!important;padding:0!important;background:transparent!important;border:0!important;box-shadow:none!important}
        .qorz-fixed-service-actions .qorz-service-tile,.qorz-fixed-service-actions .qorz-service-tile.active{height:140px!important;min-height:140px!important;padding:10px!important;gap:8px!important;border:1px solid #F1E2D5!important;border-radius:16px!important;background:#fff!important;box-shadow:0 4px 16px rgba(60,35,15,.07)!important}
        .qorz-fixed-service-actions .qorz-service-image{width:120px!important;height:90px!important;min-height:90px!important;max-width:100%!important;object-fit:contain!important;object-position:center!important}.qorz-fixed-service-actions .qorz-service-tile>span:last-child{font-size:14px!important;font-weight:800!important;color:#111!important;text-align:center!important;white-space:normal!important}
        .qorz-fixed-service-actions .qorz-service-tile.active{border:1.5px solid #FF6B00!important;background:#FFF5EC!important}.qorz-fixed-service-actions .qorz-service-tile.active:after{display:none!important}
        .book-button,.advance-confirmation-gotit,.pin-map-confirm{height:52px!important;min-height:52px!important;border-radius:14px!important;background:#FF6B00!important;color:#fff!important;box-shadow:none!important;font-size:15px!important;font-weight:800!important;transition:transform .15s ease!important}.book-button:active,.advance-confirmation-gotit:active,.pin-map-confirm:active{transform:scale(.97)!important}
        .qorz-secondary-action{height:48px!important;min-height:48px!important;border:1px solid #FF6B00!important;border-radius:14px!important;background:#fff!important;color:#E85D00!important}
        .schedule-row,.choice-row{background:#FFF8F0!important;border:1px solid #F1E2D5!important;border-radius:14px!important}.pill,.choice{height:44px!important;min-height:44px!important;border-radius:12px!important;color:#5A5A5A!important}.pill.active,.choice.active{background:#FF6B00!important;color:#fff!important}
        .vehicle-list{gap:10px!important}.vehicle-row{min-height:88px!important;grid-template-columns:80px minmax(0,1fr) auto!important;gap:12px!important;padding:12px!important;border:1px solid #F1E2D5!important;border-radius:16px!important;background:#fff!important;box-shadow:0 3px 12px rgba(60,35,15,.05)!important}.vehicle-row-image{width:80px!important;height:60px!important;object-fit:contain!important}.vehicle-row-middle{gap:5px!important}.vehicle-row-middle>strong{font-size:15px!important;font-weight:800!important}.vehicle-row-ac{display:none!important}.vehicle-row-fare{font-size:18px!important;color:#111!important}.vehicle-row-arrow{color:#FF6B00!important}
        .qorz-bottom-nav-redesign{background:rgba(255,255,255,.97)!important;box-shadow:0 -4px 18px rgba(50,30,15,.10)!important;border-top:1px solid #F1E2D5!important}.qorz-bottom-nav-redesign>button{color:#777!important}.qorz-bottom-nav-redesign>button.active{color:#FF6B00!important;background:#FFF1E6!important}.qorz-bottom-profile-photo,.qorz-profile-default-icon,.qorz-profile-initial{border-color:#FF6B00!important}
        .app-panel-backdrop{background:rgba(255,248,240,.98)!important;backdrop-filter:none!important}.bottom-info-panel{background:#FFF8F0!important;border:0!important;border-radius:0!important;box-shadow:none!important}
        .notification-topline{display:flex!important;flex-direction:column!important;align-items:flex-start!important;gap:3px!important}.notification-topline time{font-size:12px!important;color:#777!important}.notification-status{display:inline-flex!important;width:max-content!important;padding:5px 10px!important;border-radius:999px!important;background:#FFF1E6!important;color:#9A4B00!important;font-size:11px!important}.status-completed{background:#E8F5E9!important;color:#237A35!important}.status-cancelled{background:#FDECEC!important;color:#D32F2F!important}.notification-content p{display:-webkit-box!important;-webkit-line-clamp:2!important;-webkit-box-orient:vertical!important;overflow:hidden!important;color:#5A5A5A!important}
        .compact-profile-panel{color:#111!important}.compact-profile-row{border-color:#F1E2D5!important}.compact-profile-row small,.compact-profile-hint{color:#5A5A5A!important}.qorz-profile-default-icon{border:2px solid #FF6B00!important}
        .support-call-card{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:18px;margin:14px 0;border:1px solid #F1E2D5;border-radius:16px;background:#fff}.support-call-card strong{font-size:17px;color:#111}.support-call-card a{height:44px;padding:0 16px;border-radius:12px;background:#FF6B00;color:#fff;display:inline-flex;align-items:center;justify-content:center;font-weight:800}
        .support-icon-actions a{min-height:78px!important;display:flex!important;flex-direction:column!important;align-items:center!important;justify-content:center!important;gap:7px!important;color:#FF6B00!important;background:#fff!important;border:1px solid #F1E2D5!important;border-radius:14px!important}.support-icon-actions a:after{font-size:11px;font-weight:800;color:#5A5A5A}.support-call:after{content:'Call Now'}.support-whatsapp:after{content:'WhatsApp'}.support-chat:after{content:'Help'}.support-email:after{content:'Mail Us'}
        .qorz-emergency-sos{background:#D32F2F!important;border:1px solid #D32F2F!important;color:#fff!important;border-radius:14px!important;min-height:52px!important}
        .qorz-login-screen{background:#FFF8F0!important;background-image:none!important}.qorz-login-content{background:#fff!important;border:1px solid #F1E2D5!important;border-radius:24px!important;box-shadow:0 12px 34px rgba(60,35,15,.12)!important;backdrop-filter:none!important}.qorz-login-brandline h1{font-size:22px!important;color:#111!important}.qorz-login-brandline p{color:#5A5A5A!important}.qorz-login-install-options,.qorz-home-install-options{display:none!important}.qorz-terms-note a{color:#E85D00!important;text-decoration:underline!important;text-underline-offset:3px}
        .qorz-custom-otp input{height:56px!important;min-height:56px!important;border:1px solid #E8D9CC!important;border-radius:12px!important;background:#fff!important;color:#111!important}.qorz-custom-otp button:not(.book-button){color:#E85D00!important}
        .qorz-splash-screen{background:#FFF8F0!important;background-image:none!important}.qorz-splash-screen img{animation:qorz-logo-enter 1.5s ease both!important}.qorz-splash-screen>span{animation:qorz-text-enter 1.1s ease .45s both!important;color:#8B1E1E!important}.qorz-splash-loader{background:#FF6B00!important}
        .footer{min-height:42px;margin:0!important;padding:12px 16px!important;background:#fff!important;color:#5A5A5A!important;border-top:1px solid #F1E2D5!important;display:flex!important;justify-content:space-between!important;gap:8px!important}.footer .qorz-footer-logo{display:none!important}.footer .qorz-app-version{margin-left:auto!important;color:#5A5A5A!important}.dashboard-brand-banner-bottom{display:none!important}
        .instant-search-screen{background:#FFF8F0!important}.instant-search-screen h2.instant-search-title{color:#E85D00!important}
        .leaflet-control-attribution{font-size:9px!important;line-height:1.2!important;padding:2px 5px!important;right:4px!important;bottom:4px!important;border-radius:4px!important}.leaflet-control-attribution a{color:#5A5A5A!important}
        .route-distance{color:#111!important}.route-addresses span{max-width:100%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
        .service-tab,.vehicle-option{transition:transform .18s ease,box-shadow .18s ease!important}.service-tab:active,.vehicle-option:active{transform:scale(.97)!important}
        @keyframes qorz-logo-enter{0%{opacity:0;transform:scale(.86)}100%{opacity:1;transform:scale(1)}}@keyframes qorz-text-enter{0%{opacity:0;transform:translateY(8px)}100%{opacity:1;transform:translateY(0)}}
        @media(max-width:640px){.qorz-fixed-service-actions .qorz-service-tile,.qorz-fixed-service-actions .qorz-service-tile.active{height:128px!important;min-height:128px!important;padding:8px 5px!important}.qorz-fixed-service-actions .qorz-service-image{height:82px!important;min-height:82px!important}.vehicle-row{grid-template-columns:80px minmax(0,1fr) auto!important}.support-icon-actions{gap:8px!important}.footer{font-size:10px!important}.qorz-login-content{padding:28px 20px!important}}
        @media(prefers-reduced-motion:reduce){.qorz-splash-screen img,.qorz-splash-screen>span{animation:none!important}}
        .qorz-real-map,.qorz-pin-map{background:#FFF8F0!important}.qorz-real-map .leaflet-tile-pane,.qorz-pin-map .leaflet-tile-pane{background:#FFF8F0!important}.qorz-real-map .leaflet-control-attribution{position:absolute!important;right:4px!important;bottom:4px!important;max-width:75%!important;white-space:normal!important}@keyframes qorz-map-shimmer{0%{background-position:100% 0}100%{background-position:-100% 0}}.qorz-tagline-colors strong{color:#8B1E1E!important}
        .qorz-welcome-hero{background-image:linear-gradient(90deg,rgba(255,248,240,.12),rgba(255,248,240,.04)),url('/qorz-assets/india_wide_locations_indian_street.jpg')!important;background-position:center!important;background-size:cover!important;border:0!important;box-shadow:none!important}.qorz-tagline-colors strong{color:#8B1E1E!important}.compact-profile-row:nth-child(2)>b{text-transform:capitalize!important}.qorz-profile-install-options{margin-top:18px!important}.qorz-login-content:focus-within{background:#fff!important}
        .location-shortcuts .pin-location-link:not(.saved-location-link){min-height:38px!important;padding:0!important;border:0!important;outline:0!important;border-radius:0!important;background:transparent!important;color:#E85D00!important;box-shadow:none!important;text-decoration:none!important;display:inline-flex!important;align-items:center!important;gap:6px!important}.location-shortcuts .pin-location-link:not(.saved-location-link):focus,.location-shortcuts .pin-location-link:not(.saved-location-link):active{border:0!important;outline:0!important;background:transparent!important;box-shadow:none!important}.location-shortcuts .saved-location-link{padding:7px 0!important;background:transparent!important;color:#5A5A5A!important}.vehicle-row-meta{font-size:11px!important;color:#5A5A5A!important;font-weight:600!important}.qorz-login-screen:has(.phone-number-input:focus){backdrop-filter:blur(8px)!important}.qorz-welcome-hero{background-image:linear-gradient(90deg,rgba(255,248,240,.10),rgba(255,248,240,.02)),url('/qorz-assets/india_wide_locations_indian_street.jpg')!important}
        .qorz-info-card-grid{display:grid!important;gap:10px!important;margin:12px 0!important}.quick-searches{position:absolute;z-index:25;top:calc(100% + 8px);left:0;right:0;display:grid;gap:6px;padding:12px;background:#fff;border:1px solid #F1E2D5;border-radius:14px;box-shadow:0 8px 22px rgba(60,35,15,.12)}.quick-searches>b{padding:4px 8px;color:#5A5A5A;font-size:11px;letter-spacing:.04em}.quick-searches button{display:flex;align-items:center;gap:9px;padding:10px;border:0;border-radius:9px;background:#fff;color:#111;text-align:left;font-size:12px}.quick-searches button svg{color:#FF6B00}.quick-searches button:active{background:#FFF1E6}.qorz-info-card,.qorz-service-info-card{display:flex!important;align-items:center!important;gap:12px!important;padding:14px!important;border:1px solid #F1E2D5!important;border-radius:16px!important;background:#fff!important;box-shadow:0 4px 14px rgba(60,35,15,.05)!important}.qorz-info-card>span,.qorz-service-info-card>span{width:42px!important;height:42px!important;flex:0 0 42px!important;display:grid!important;place-items:center!important;border-radius:13px!important;background:#FFF1E6!important;color:#FF6B00!important}.qorz-info-card>div,.qorz-service-info-card>div{flex:1!important;min-width:0!important;display:grid!important;gap:5px!important}.qorz-info-card b,.qorz-service-info-card b{font-size:14px!important;color:#111!important}.qorz-info-card small,.qorz-service-info-card small{font-size:12px!important;color:#5A5A5A!important;line-height:1.45!important}.qorz-service-info-card>button{display:inline-flex!important;align-items:center!important;gap:5px!important;padding:8px 10px!important;border:0!important;border-radius:10px!important;background:#FFF1E6!important;color:#E85D00!important;font-size:11px!important;font-weight:800!important;white-space:nowrap!important}
        @media(max-width:380px){.qorz-service-info-card{flex-wrap:wrap!important}.qorz-service-info-card>button{margin-left:54px!important}}

        .app-panel-backdrop:not(.bottom-panel-backdrop){position:fixed!important;inset:0!important;align-items:stretch!important;justify-content:stretch!important;padding:0!important;background:#FFF8F0!important;backdrop-filter:none!important}
        .app-panel-backdrop:not(.bottom-panel-backdrop) .app-menu-panel{position:fixed!important;inset:0!important;width:100%!important;height:100%!important;max-width:100%!important;max-height:100%!important;margin:0!important;border-radius:0!important;padding:24px 18px calc(28px + env(safe-area-inset-bottom))!important;background:#FFF8F0!important;box-shadow:none!important}
        .qorz-sticky-bookbar{position:fixed!important;left:0!important;right:0!important;bottom:calc(76px + env(safe-area-inset-bottom,0px))!important;z-index:55!important;display:flex!important;align-items:center!important;justify-content:space-between!important;gap:12px!important;padding:10px 14px!important;background:rgba(255,255,255,.98)!important;border-top:1px solid #F1E2D5!important;box-shadow:0 -6px 20px rgba(60,35,15,.10)!important}
        .qorz-sticky-fare{display:grid!important;gap:2px!important;min-width:78px!important}.qorz-sticky-fare small{font-size:10px!important;color:#5A5A5A!important}.qorz-sticky-fare strong{font-size:18px!important;color:#111!important}.qorz-sticky-bookbar .book-button{flex:1!important;max-width:280px!important}
        .vehicle-row.selected{border:1.5px solid #FF6B00!important;background:#FFF5EC!important}
        .rental-package-info{display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr))!important;gap:8px!important;margin:14px 0!important}.rental-package-info>div{display:grid!important;gap:4px!important;padding:12px 8px!important;text-align:center!important;background:#FFF8F0!important;border:1px solid #F1E2D5!important;border-radius:12px!important}.rental-package-info strong{font-size:14px!important;color:#111!important}.rental-package-info small{font-size:10px!important;color:#5A5A5A!important}
        @media(max-width:640px){.qorz-sticky-bookbar{padding:9px 12px!important}.qorz-sticky-bookbar .book-button{font-size:13px!important;max-width:none!important}.qorz-sticky-fare strong{font-size:16px!important}}

      
        /* Full-screen menu subpages and card-based information layout. */
        .app-panel-backdrop:not(.bottom-panel-backdrop){position:fixed!important;inset:0!important;display:flex!important;align-items:stretch!important;padding:0!important;background:#FFF8F0!important;backdrop-filter:none!important}
        .app-panel-backdrop:not(.bottom-panel-backdrop) .app-menu-panel{position:fixed!important;inset:0!important;width:100%!important;height:100%!important;max-width:100%!important;max-height:100%!important;margin:0!important;border-radius:0!important;padding:24px 18px calc(28px + env(safe-area-inset-bottom))!important;background:#FFF8F0!important;box-shadow:none!important}
        .app-menu-detail h3{display:flex!important;align-items:center!important;gap:10px!important;margin:14px 0 0!important;padding:14px 14px 6px!important;border:1px solid #F1E2D5!important;border-bottom:0!important;border-radius:14px 14px 0 0!important;background:#fff!important;color:#111!important;font-size:15px!important}
        .app-menu-detail h3:before{content:"";width:9px;height:9px;flex:0 0 9px;border-radius:3px;background:#FF6B00;box-shadow:0 0 0 4px #FFF1E6}
        .app-menu-detail h3+p{margin:0!important;padding:0 14px 14px!important;border:1px solid #F1E2D5!important;border-top:0!important;border-radius:0 0 14px 14px!important;background:#fff!important;color:#5A5A5A!important;font-size:13px!important;line-height:1.6!important}
        .app-menu-detail>p:first-child{padding:14px!important;margin:0 0 10px!important;border-radius:14px!important;background:#fff!important;border:1px solid #F1E2D5!important;color:#5A5A5A!important}
        .app-menu-options button{min-height:58px!important;background:#fff!important;border:1px solid #F1E2D5!important;border-radius:14px!important;box-shadow:0 3px 12px rgba(60,35,15,.04)!important}
        .app-menu-options button:active{transform:scale(.985)!important}
        .fare-panel .book-button{position:fixed!important;left:14px!important;right:14px!important;bottom:calc(84px + env(safe-area-inset-bottom,0px))!important;z-index:55!important;width:calc(100% - 28px)!important}
        .qorz-sticky-bookbar{position:fixed!important;left:0!important;right:0!important;bottom:calc(76px + env(safe-area-inset-bottom,0px))!important;z-index:55!important;display:flex!important;align-items:center!important;justify-content:space-between!important;gap:12px!important;padding:10px 14px!important;background:rgba(255,255,255,.98)!important;border-top:1px solid #F1E2D5!important;box-shadow:0 -6px 20px rgba(60,35,15,.10)!important}
        .qorz-sticky-fare{display:grid!important;gap:2px!important;min-width:78px!important}.qorz-sticky-fare small{font-size:10px!important;color:#5A5A5A!important}.qorz-sticky-fare strong{font-size:18px!important;color:#111!important}.qorz-sticky-bookbar .book-button{flex:1!important;max-width:280px!important}
        .vehicle-row.selected{border:1.5px solid #FF6B00!important;background:#FFF5EC!important}
        .rental-package-info{display:grid!important;grid-template-columns:repeat(3,minmax(0,1fr))!important;gap:8px!important;margin:14px 0!important}.rental-package-info>div{display:grid!important;gap:4px!important;padding:12px 8px!important;text-align:center!important;background:#FFF8F0!important;border:1px solid #F1E2D5!important;border-radius:12px!important}.rental-package-info strong{font-size:14px!important;color:#111!important}.rental-package-info small{font-size:10px!important;color:#5A5A5A!important}
        .vehicle-row-fare{transition:transform .2s ease,color .2s ease!important}.vehicle-row-meta{font-size:11px!important;color:#5A5A5A!important;font-weight:600!important}
        @media(max-width:640px){.qorz-sticky-bookbar{padding:9px 12px!important}.qorz-sticky-bookbar .book-button{font-size:13px!important;max-width:none!important}.qorz-sticky-fare strong{font-size:16px!important}.app-menu-panel{padding:20px 16px!important}}


        /* Customer home screen polish requested Dec 2026 */
        .topbar.qorz-fixed-header{position:fixed!important;top:env(safe-area-inset-top,0px)!important;left:0!important;right:0!important;width:100%!important;box-sizing:border-box!important;background:rgba(0,0,0,.70)!important;border:0!important;border-bottom:1px solid rgba(255,255,255,.12)!important;backdrop-filter:blur(12px)!important;-webkit-backdrop-filter:blur(12px)!important;z-index:1000!important;margin:0!important}
        .qorz-header-identity strong,.qorz-header-identity small{color:#fff!important}.qorz-header-identity small{opacity:.92!important}.topbar.qorz-fixed-header .header-menu-button,.topbar.qorz-fixed-header .qorz-header-notifications{color:#FF6B00!important}.topbar.qorz-fixed-header .qorz-header-app-icon{object-fit:contain!important}
        .dashboard-brand-banner-bottom{display:none!important}.qorz-welcome-hero{display:none!important}
        .trust-strip{display:grid!important;grid-template-columns:1fr!important;gap:10px!important;padding:14px!important;margin:16px 0!important}
        .trust-strip>div{display:flex!important;align-items:center!important;gap:14px!important;min-height:82px!important;padding:8px!important;text-align:left!important}
        .trust-strip>div>img{width:76px!important;height:76px!important;flex:0 0 76px!important;object-fit:cover!important;border-radius:13px!important;display:block!important}
        .trust-strip>div>span{display:grid!important;gap:5px!important;min-width:0!important;text-align:left!important;margin:0!important;padding:0!important}
        .trust-strip b,.trust-strip small{display:block!important;text-align:left!important;margin:0!important;line-height:1.35!important}
        .footer.qorz-app-footer{min-height:0!important;height:auto!important;box-sizing:border-box!important;margin:0!important;padding:4px 12px!important;gap:4px!important;line-height:1.2!important;white-space:nowrap!important;justify-content:center!important;align-items:center!important;font-size:10px!important}
        .footer.qorz-app-footer .qorz-app-version{margin:0 0 0 4px!important;flex:0 0 auto!important}
        .footer.qorz-app-footer>span:first-child{flex:0 1 auto!important;min-width:0!important}
        @media(max-width:420px){.footer.qorz-app-footer{font-size:9px!important;padding:4px 8px!important}}

        .qorz-single-location-flow{display:grid!important;grid-template-columns:1fr!important;gap:8px!important}.qorz-single-location-field{position:relative!important;grid-column:1/-1!important}.qorz-single-location-field .location-input{display:flex!important;gap:7px!important}.qorz-single-location-field .gps-button{flex:0 0 38px!important;width:38px!important;min-width:38px!important;padding:0!important}.qorz-location-chip{display:grid!important;grid-template-columns:minmax(0,1fr) auto!important;gap:3px 10px!important;padding:9px 12px!important;border:1px solid #F1E2D5!important;border-radius:11px!important;background:#fff!important}.qorz-location-chip small{grid-column:1/-1!important;color:#9A4B00!important;font-size:10px!important;font-weight:800!important;text-transform:uppercase!important}.qorz-location-chip strong{min-width:0!important;overflow-wrap:anywhere!important;font-size:12px!important}.qorz-location-chip button,.selected-route-inline button{border:0!important;background:#FFF1E6!important;color:#E85D00!important;border-radius:8px!important;padding:6px 10px!important;font-weight:800!important}.qorz-single-location-flow .selected-route-inline{display:flex!important;align-items:center!important;justify-content:space-between!important;gap:8px!important;padding:8px 10px!important;border:1px solid #F1E2D5!important;border-radius:10px!important;background:#fff!important;font-size:11px!important}

        /* Final responsive alignment and interaction polish */
        .topbar.qorz-fixed-header{min-height:68px!important;padding:8px max(14px,env(safe-area-inset-right,0px)) 8px max(14px,env(safe-area-inset-left,0px))!important;gap:12px!important}
        .topbar.qorz-fixed-header .header-menu-button{color:#FF6B00!important;background:transparent!important;border:0!important;box-shadow:none!important;flex:0 0 38px!important;width:38px!important;height:42px!important}
        .topbar.qorz-fixed-header .qorz-header-app-icon{width:42px!important;height:42px!important;flex:0 0 42px!important}
        .qorz-header-identity{min-width:0!important;display:flex!important;flex-direction:column!important;gap:2px!important}
        .qorz-header-identity strong{font-size:14px!important;line-height:1.2!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important}
        .qorz-header-identity small{font-size:10px!important;line-height:1.2!important;overflow:hidden!important;text-overflow:ellipsis!important;white-space:nowrap!important}
        .qorz-header-notifications{width:40px!important;height:40px!important;flex:0 0 40px!important;color:#FF6B00!important}
        .qorz-header-notifications svg{color:#FF6B00!important}
        .site-shell{padding-top:calc(68px + env(safe-area-inset-top,0px))!important}
        .booking-card{scroll-margin-top:84px!important}
        .qorz-single-location-flow{gap:10px!important}
        .qorz-single-location-field .location-input{align-items:center!important;min-height:58px!important;padding:0 9px 0 13px!important;gap:8px!important}
        .qorz-single-location-field .location-input input{min-width:0!important;flex:1 1 auto!important;line-height:1.35!important}
        .qorz-single-location-field .gps-button{width:38px!important;height:38px!important;min-height:38px!important;display:grid!important;place-items:center!important}
        .qorz-location-chip{min-height:64px!important;align-content:center!important}
        .qorz-location-chip strong{font-size:13px!important;line-height:1.35!important}
        .qorz-location-chip button,.selected-route-inline button{min-height:34px!important;white-space:nowrap!important}
        .qorz-fixed-service-actions{align-items:stretch!important}
        .qorz-fixed-service-actions .qorz-service-tile,.qorz-fixed-service-actions .qorz-service-tile.active{height:148px!important;min-height:148px!important;box-sizing:border-box!important;display:flex!important;align-items:center!important;justify-content:space-between!important;overflow:hidden!important}
        .qorz-fixed-service-actions .qorz-service-image{display:block!important;width:100%!important;height:94px!important;min-height:94px!important;max-width:132px!important;flex:0 0 94px!important;object-fit:contain!important;object-position:center center!important;margin:0 auto!important}
        .qorz-fixed-service-actions .qorz-service-tile>span:last-child{width:100%!important;min-height:30px!important;display:flex!important;align-items:center!important;justify-content:center!important;line-height:1.2!important}
        .trust-strip{grid-template-columns:1fr!important;align-items:stretch!important}
        .trust-strip>div{box-sizing:border-box!important;min-height:94px!important;height:94px!important;display:flex!important;align-items:center!important}
        .trust-strip>div>img{width:76px!important;height:76px!important;object-fit:cover!important;flex:0 0 76px!important}
        .trust-strip>div>span{flex:1 1 auto!important}
        .trust-strip b{font-size:14px!important;color:#252525!important}
        .trust-strip small{font-size:12px!important;color:#6A625D!important}
        .footer.qorz-app-footer{position:relative!important;margin-bottom:4px!important;background:rgba(255,255,255,.92)!important;border-top:1px solid #F1E2D5!important}
        .book-button:disabled,.qorz-primary-action:disabled{opacity:.55!important;cursor:not-allowed!important;filter:saturate(.65)!important}
        .book-button:not(:disabled),.qorz-secondary-action,.qorz-location-chip button,.selected-route-inline button{transition:transform .16s ease,box-shadow .16s ease,background-color .16s ease!important}
        .book-button:not(:disabled):active,.qorz-secondary-action:active,.qorz-location-chip button:active,.selected-route-inline button:active{transform:scale(.98)!important}
        .notice[role="alert"],.notice{border-radius:12px!important;line-height:1.45!important;overflow-wrap:anywhere!important}
        .spin{animation:qorz-spin .9s linear infinite}@keyframes qorz-spin{to{transform:rotate(360deg)}}
        @media(min-width:700px){.trust-strip{grid-template-columns:repeat(3,minmax(0,1fr))!important}.trust-strip>div{height:auto!important;min-height:112px!important}.trust-strip>div>img{width:84px!important;height:84px!important;flex-basis:84px!important}}
        @media(max-width:380px){.topbar.qorz-fixed-header{gap:7px!important;padding-left:9px!important;padding-right:9px!important}.qorz-header-identity strong{font-size:12px!important}.qorz-header-notifications{width:36px!important;height:36px!important;flex-basis:36px!important}.qorz-fixed-service-actions{gap:6px!important}.qorz-fixed-service-actions .qorz-service-tile,.qorz-fixed-service-actions .qorz-service-tile.active{height:136px!important;min-height:136px!important;padding:7px 4px!important}.qorz-fixed-service-actions .qorz-service-image{height:82px!important;min-height:82px!important;flex-basis:82px!important}.trust-strip>div{gap:10px!important}}
        @media(prefers-reduced-motion:reduce){*,*::before,*::after{scroll-behavior:auto!important;animation-duration:.01ms!important;animation-iteration-count:1!important;transition-duration:.01ms!important}}
        `}</style>

      {splashVisible && (
        <div className="qorz-splash-screen" role="status" aria-label="QORZ loading">
          <img src="/qorz_main_logo.png" alt="QORZ" />
          <span><span style={{color:"#FF6B1A"}}>Your Ride</span><span style={{color:"#E8302A"}}>, Your Fun</span></span>
          <div className="qorz-splash-loader" />
        </div>
      )}
      {!authOpen && (
        <header className={`topbar qorz-fixed-header${splashVisible || authOpen ? " qorz-chrome-hidden" : ""}`}>
          <button className="header-menu-button header-menu-left" onClick={() => { if (menuOpen) { setMenuOpen(false); setMenuSection("list"); } else { setBottomPanel(null); setMenuOpen(true); setMenuSection("list"); } }} aria-label="Toggle menu"><Menu size={23} /></button>
          <div className="qorz-header-customer qorz-header-customer-clean">
            <img className="qorz-header-app-icon" src="/qorz_main_logo.png" alt="QORZ Customer"/>
            <div className="qorz-header-identity"><strong>{customer?.full_name || "Welcome to QORZ"}</strong><small>{customer?.customer_code || "Your ride, your fun"}</small></div>
          </div>
          <button className="qorz-header-notifications" type="button" aria-label="Open notifications" onClick={() => { setMenuOpen(false); markCurrentNotificationsAsRead(); setBottomPanel("notifications"); }}>
            <Bell size={23} strokeWidth={2} aria-hidden="true" />
            {unreadNotificationCount > 0 && <span className="qorz-notification-count">{Math.min(unreadNotificationCount,99)}</span>}
          </button>
        </header>
      )}

      {pinMapTarget && (
        <div className="pin-map-backdrop" onClick={() => setPinMapTarget(null)}>
          <section className="pin-map-panel" onClick={(e) => e.stopPropagation()}>
            <div className="pin-map-heading"><strong>{pinMapTarget === "pickup" ? "Choose pickup location" : "Choose destination"}</strong><button type="button" onClick={() => { setPinMapTarget(null); setMapLocationQuery(""); }} aria-label="Close map"><X size={21}/></button></div>
            <p>Drag the pin on the map or tap your preferred location.</p>
            <div id="qorz-pin-map" className="qorz-pin-map" />
            <div className="pin-map-actions">
              <button type="button" className="pin-map-confirm" onClick={() => saveSelectedMapPin(false)}>Select Location</button>
              <button type="button" className="pin-map-confirm" onClick={() => saveSelectedMapPin(true)}>Save Location</button>
            </div>
          </section>
        </div>
      )}

      {menuOpen && (
        <div className="app-panel-backdrop" onClick={() => { setMenuOpen(false); setMenuSection("list"); }}>
          <section className="app-menu-panel" onClick={(e) => e.stopPropagation()}>
            <div className="app-panel-heading">
              <span className="app-panel-mark"><Menu size={19} /></span>
              <h2>{menuSection === "list" ? "Menu" : ({
                how: "How it works", services: "Services", privacy: "Privacy Policy",
                terms: "Terms & Conditions", cancellation: "Cancellation Policy", saved: "Saved Locations"
              } as const)[menuSection]}</h2>
              <button className="app-panel-close" onClick={() => { setMenuOpen(false); setMenuSection("list"); window.scrollTo({ top: 0, behavior: "smooth" }); }} aria-label={menuSection !== "list" ? "Back to menu" : "Close menu"}>{menuSection !== "list" ? <ArrowLeft size={20} /> : <X size={20} />}</button>
            </div>
            {menuSection === "list" ? (
              <div className="app-menu-options">
                <button onClick={() => { loadSavedLocations(session?.user?.id); setMenuSection("saved"); }}><span className="qorz-menu-icon" aria-hidden="true"><MapPin size={18} /></span><span>Saved Locations</span><ArrowRight size={17} /></button>
                <button onClick={() => { if (!session) setAuthOpen(true); else { setMenuOpen(false); setBookingFilter("active"); setBottomPanel("bookings"); } }}><span className="qorz-menu-icon" aria-hidden="true"><ClipboardList size={18} /></span><span>My Bookings</span><ArrowRight size={17} /></button>
                <button onClick={() => setMenuSection("services")}><span className="qorz-menu-icon" aria-hidden="true"><CarFront size={18} /></span><span>Services</span><ArrowRight size={17} /></button>
                <button onClick={() => setMenuSection("how")}><span className="qorz-menu-icon" aria-hidden="true"><BookOpen size={18} /></span><span>How it works</span><ArrowRight size={17} /></button>
                <button onClick={() => setMenuSection("privacy")}><span className="qorz-menu-icon" aria-hidden="true"><ShieldCheck size={18} /></span><span>Privacy Policy</span><ArrowRight size={17} /></button>
                <button onClick={() => setMenuSection("terms")}><span className="qorz-menu-icon" aria-hidden="true"><FileText size={18} /></span><span>Terms & Conditions</span><ArrowRight size={17} /></button>
                <button onClick={() => setMenuSection("cancellation")}><span className="qorz-menu-icon" aria-hidden="true"><Ban size={18} /></span><span>Cancellation Policy</span><ArrowRight size={17} /></button>
                {session && <button className="menu-signout-button" onClick={signOut}><span className="qorz-menu-icon" aria-hidden="true"><LogOut size={18} /></span><span>Sign out</span><ArrowRight size={17} /></button>}
                {/* Language selector omitted by current product requirement. */}
              </div>
            ) : (
              <div className="app-menu-detail">
                {menuSection === "how" && <>
                  <p>Four simple steps to get moving with QORZ.</p>
                  <div className="qorz-info-card-grid">
                    <article className="qorz-info-card"><span><CarFront size={21}/></span><div><b>1. Choose a service</b><small>Select Cab, Driver or Cab Rentals.</small></div></article>
                    <article className="qorz-info-card"><span><MapPin size={21}/></span><div><b>2. Add your locations</b><small>Enter pickup and destination, then review the route.</small></div></article>
                    <article className="qorz-info-card"><span><CalendarDays size={21}/></span><div><b>3. Choose your time</b><small>Book instantly or schedule your trip in advance.</small></div></article>
                    <article className="qorz-info-card"><span><Check size={21}/></span><div><b>4. Confirm your booking</b><small>Confirm your request and follow updates in My Bookings.</small></div></article>
                  </div>
                </>}
                {menuSection === "services" && <>
                  <p>Choose the QORZ service that fits your journey.</p>
                  <div className="qorz-info-card-grid">
                    <article className="qorz-service-info-card"><span><CarFront size={22}/></span><div><b>Book a Cab</b><small>City and outstation rides with clear fare estimates.</small></div><button type="button" onClick={()=>{changeService("cab");setMenuOpen(false);setMenuSection("list");window.scrollTo({top:0,behavior:"smooth"});}}>Book Now <ArrowRight size={16}/></button></article>
                    <article className="qorz-service-info-card"><span><UserRound size={22}/></span><div><b>Book a Driver</b><small>A professional driver for your own vehicle.</small></div><button type="button" onClick={()=>{changeService("driver");setMenuOpen(false);setMenuSection("list");window.scrollTo({top:0,behavior:"smooth"});}}>Book Now <ArrowRight size={16}/></button></article>
                    <article className="qorz-service-info-card"><span><BusFront size={22}/></span><div><b>Cab Rentals</b><small>Flexible hourly and daily rental packages.</small></div><button type="button" onClick={()=>{changeService("rental");setMenuOpen(false);setMenuSection("list");window.scrollTo({top:0,behavior:"smooth"});}}>Book Now <ArrowRight size={16}/></button></article>
                    <article className="qorz-info-card"><span><Users size={22}/></span><div><b>Seat Sharing</b><small>Reserve a seat on eligible outstation and airport routes.</small></div><ArrowRight size={17}/></article>
                  </div>
                </>}
                {menuSection === "privacy" && <>
                  <p>QORZ uses information needed to provide bookings and customer support.</p>
                  <h3>Information we use</h3><p>Your name, mobile number, account details, pickup and destination, and booking details.</p>
                  <h3>How we use information</h3><p>To manage bookings, contact drivers, provide customer support, maintain safety and improve our service.</p>
                  <h3>Contact</h3><p>For privacy questions, contact qorzcabs@gmail.com.</p>
                </>}
                {menuSection === "terms" && <>
                  <p>The following basic terms apply when you make a booking using QORZ.</p>
                  <h3>Booking information</h3><p>Customers are responsible for providing a correct contact number, pickup, destination and travel time.</p>
                  <h3>Fare and service</h3><p>Review the estimated fare and service details before booking. Additional distance or time may incur extra charges.</p>
                  <h3>Safety</h3><p>Check driver and vehicle details before starting the trip. Share the OTP only with the driver when required.</p>
                  <h3>Support</h3><p>Contact QORZ Support for service-related questions.</p>
                </>}
                {menuSection === "cancellation" && <>
                  <p>Cancellation charges depend on the driver's arrival status.</p>
                  <h3>Before the driver arrives</h3><p>No cancellation fee applies if you cancel before the driver reaches the pickup location.</p>
                  <h3>After the driver arrives</h3><p>A ₹30 cancellation fee applies if you cancel after the driver reaches the pickup location.</p>
                  <h3>If the driver cancels</h3><p>No cancellation fee applies if the driver cancels or does not arrive.</p>
                  <h3>If no driver accepts</h3><p>No cancellation fee applies if no driver accepts an instant cab request within one minute.</p>
                </>}
                {menuSection === "saved" && <div className="saved-locations-panel">
                  <p>Saved pickup and destination locations. Choose one to reuse it in your booking.</p>
                  {savedLocations.length === 0 ? <p className="saved-location-empty">You have not saved any locations yet. Use Pin location below Pickup or Destination and choose Save Location on the map.</p> : savedLocations.map((place, index) => <div className="saved-location-row" key={`${place.label}-${index}`}><span><MapPin size={17}/><b>{place.label}</b></span><div><button onClick={() => useSavedLocation(place,"pickup")}>Use Pickup</button><button onClick={() => useSavedLocation(place,"drop")}>Use Drop</button><button onClick={async () => { const next=savedLocations.filter((_,i)=>i!==index); const userId=session?.user?.id; if(userId){ const {error}=await supabase.from("customer_saved_locations").delete().eq("user_id",userId).eq("label",place.label); if(error){setNotice("Could not remove this saved location. Please try again.");return;} } localStorage.setItem(`${SAVED_LOCATIONS_KEY}_${userId || "guest"}`,JSON.stringify(next)); setSavedLocations(next); }}>Remove</button></div></div>)}
                </div>}
              </div>
            )}
          </section>
        </div>
      )}
      <section className="booking-section" id="services">
<div className="booking-card">
          {service === "driver" && (
            <div className="choice-row">
              <button className={area === "city" ? "choice active" : "choice"} onClick={() => { setArea("city"); setDistance(null); }}>City</button>
              <button className={area === "outstation" ? "choice active" : "choice"} onClick={() => { setArea("outstation"); setDistance(null); }}>Outstation</button>
            </div>
          )}

          {service === "driver" && (
            <div className="choice-row secondary-choice">
              <button
                className={
                  tripType === "one-way" ? "choice active" : "choice"
                }
                onClick={() => {
                  setTripType("one-way");
                  setHours(2);
                }}
              >
                One Way
              </button>
              <button
                className={
                  tripType === "round-trip" ? "choice active" : "choice"
                }
                onClick={() => setTripType("round-trip")}
              >
                Round Trip
              </button>
            </div>
          )}

          {pickupPoint && dropPoint && !editingLocations ? (
            <div className="selected-route-inline"><div className="selected-route-text"><span>{pickupPoint.label}</span><b>→</b><span>{dropPoint.label}</span></div><button type="button" onClick={() => { setEditingLocations(true); setActiveSearch("pickup"); }}>Edit</button><button type="button" onClick={() => { setPickup(drop); setDrop(pickup); setPickupPoint(dropPoint); setDropPoint(pickupPoint); setDistance(null); setEta(null); setRouteGeometry([]); setSeatTrips([]); setSelectedSeatTrip(null); setSeatSearchDone(false); setSeatShareMode(false); }}>Swap</button></div>
          ) : (
          <div className="location-grid qorz-single-location-flow">
            {pickupPoint && <div className="qorz-location-chip"><small>Pickup</small><strong>{pickupPoint.label}</strong><button type="button" onClick={()=>{setActiveSearch("pickup");setEditingLocations(true);}}>Edit</button></div>}
            {dropPoint && <div className="qorz-location-chip"><small>Destination</small><strong>{dropPoint.label}</strong><button type="button" onClick={()=>{setActiveSearch("drop");setEditingLocations(true);}}>Edit</button></div>}
            {!(pickupPoint && dropPoint && !editingLocations) && (() => {
              const target: "pickup" | "drop" = activeSearch || (pickupPoint ? "drop" : "pickup");
              const value = target === "pickup" ? pickup : drop;
              const options = target === "pickup" ? pickupOptions : dropOptions;
              const setValue = target === "pickup" ? setPickup : setDrop;
              const savedOpen = savedLocationTarget === target;
              return <div className="field-wrap qorz-single-location-field">
                <div className="location-input">
                  <MapPin size={22} aria-hidden="true" style={{color:target === "pickup" ? "#FF6B00" : "#D32F2F",flexShrink:0}}/>
                  <input value={value} onChange={e=>{const next=e.target.value;setValue(next);setActiveSearch(target);if(target==="pickup"){setPickupPoint(null);setPickupOptions([]);}else{setDropPoint(null);setDropOptions([]);}setSeatTrips([]);setSelectedSeatTrip(null);setSeatSearchDone(false);}} onFocus={()=>setActiveSearch(target)} placeholder={target==="pickup"?"Enter pickup area":"Enter destination"} />
                  <button type="button" className="gps-button" disabled={locating && target === "pickup"} onClick={()=>{if(target==="pickup"){void useCurrentLocation();}else{setPinMapCoords(dropPoint?[dropPoint.lat,dropPoint.lon]:pickupPoint?[pickupPoint.lat,pickupPoint.lon]:[12.9716,77.5946]);setPinMapTarget("drop");}}} aria-label={target==="pickup"?"Use current location":"Pin destination location"} title={target==="pickup"?"Use current location":"Pin destination location"}>{locating && target==="pickup" ? <Loader2 size={17} className="spin"/> : <MapPin size={17}/>}</button>
                  <button type="button" className="gps-button" onClick={()=>{if(pickupPoint&&dropPoint){setPickup(drop);setDrop(pickup);setPickupPoint(dropPoint);setDropPoint(pickupPoint);setDistance(null);setEta(null);setRouteGeometry([]);}else if(target==="pickup"){void useCurrentLocation();}}} aria-label={pickupPoint&&dropPoint?"Swap pickup and destination":"Use current location"} title={pickupPoint&&dropPoint?"Swap pickup and destination":"Use current location"}><ArrowDownUp size={17}/></button>
                </div>
                <div className="location-shortcuts">
                  <button type="button" className="pin-location-link" onClick={()=>{setPinMapCoords(target==="pickup"?(pickupPoint?[pickupPoint.lat,pickupPoint.lon]:[12.9716,77.5946]):(dropPoint?[dropPoint.lat,dropPoint.lon]:pickupPoint?[pickupPoint.lat,pickupPoint.lon]:[12.9716,77.5946]));setPinMapTarget(target);}}><img className="pin-location-gif" src="/qorz-assets/pinlocation_icon.gif" alt=""/> Pin location</button>
                  <button type="button" className="pin-location-link saved-location-link" onClick={()=>setSavedLocationTarget(savedOpen?null:target)}>Saved Locations</button>
                </div>
                {savedOpen && <div className="field-saved-locations">{savedLocations.length?savedLocations.map((place,index)=><button type="button" key={place.label+index} onClick={()=>{useSavedLocation(place,target);setSavedLocationTarget(null);}}><MapPin size={14}/>{place.label}</button>):<small>No saved locations yet.</small>}</div>}
                {activeSearch===target && placeSearchLoading[target] && <div className="suggestions" role="status"><span>Searching locations...</span></div>}
                {activeSearch===target && !placeSearchLoading[target] && value.trim().length>=3 && options.length===0 && <div className="suggestions" role="status"><span>No matching locations found. Try a nearby area or landmark.</span></div>}
                {activeSearch===target && options.length>0 && <div className="suggestions">{options.map((place,index)=><button type="button" key={place.label+index} onMouseDown={e=>e.preventDefault()} onClick={()=>{choosePlace(place,target);(document.activeElement as HTMLElement | null)?.blur?.();}}><MapPin size={15}/><span>{place.label}</span></button>)}</div>}
                {activeSearch===target && value.trim().length<3 && <div className="quick-searches"><b>Popular Places</b>{["Airport","Railway Station","Bus Stand"].map(place=><button type="button" key={place} onMouseDown={e=>e.preventDefault()} onClick={()=>void searchPlaces(place,target)}><MapPin size={14}/>{place}</button>)}</div>}
              </div>;
            })()}
            {pickupPoint && dropPoint && <div className="selected-route-inline"><span>{pickupPoint.label} → {dropPoint.label}</span><button type="button" onClick={()=>{setPickup(drop);setDrop(pickup);setPickupPoint(dropPoint);setDropPoint(pickupPoint);setDistance(null);setEta(null);setRouteGeometry([]);}}>Swap</button></div>}
          </div>
          )}

        <div className="service-tabs qorz-service-tiles qorz-fixed-service-actions qorz-home-booking-options" aria-label="Choose a QORZ service">
          <button type="button" className={`qorz-home-booking-option${selectedHomeService === "cab" ? " selected" : ""}`} onClick={() => { setSelectedHomeService("cab"); changeService("cab"); window.setTimeout(() => document.getElementById("qorz-next-booking-options")?.scrollIntoView({ behavior: "smooth", block: "start" }), 80); }} aria-label="Book a Cab" aria-pressed={selectedHomeService === "cab"}>
            <img className="qorz-home-booking-image" src="/bookacab_icon_new.png" alt="Book a Cab" />
          </button>
          <button type="button" className={`qorz-home-booking-option${selectedHomeService === "driver" ? " selected" : ""}`} onClick={() => { setSelectedHomeService("driver"); changeService("driver"); window.setTimeout(() => document.getElementById("qorz-next-booking-options")?.scrollIntoView({ behavior: "smooth", block: "start" }), 80); }} aria-label="Book a Driver" aria-pressed={selectedHomeService === "driver"}>
            <img className="qorz-home-booking-image" src="/bookadriver_icon_new.png" alt="Book a Driver" />
          </button>
          <button type="button" className={`qorz-home-booking-option${selectedHomeService === "rental" ? " selected" : ""}`} onClick={() => { setSelectedHomeService("rental"); changeService("rental"); window.setTimeout(() => document.getElementById("qorz-next-booking-options")?.scrollIntoView({ behavior: "smooth", block: "start" }), 80); }} aria-label="Cab Rentals" aria-pressed={selectedHomeService === "rental"}>
            <img className="qorz-home-booking-image" src="/cabrentals_new_icon.png" alt="Cab Rentals" />
          </button>
        </div>

          {!seatShareMode && (
            <div id="qorz-next-booking-options" className="booking-mode-block">
              <div className="booking-switch-row">
                <div className="schedule-row">
                  <button type="button" className={schedule === "now" ? "pill active" : "pill"} aria-pressed={schedule === "now"} onClick={() => { setSchedule("now"); setDate(""); setTime(""); }}>Instant</button>
                  <button type="button" className={schedule === "later" ? "pill active" : "pill"} aria-pressed={schedule === "later"} onClick={() => setSchedule("later")}>Advance</button>
                </div>
                {(service === "cab" || service === "rental") && !seatShareMode && String(ride).trim().toLowerCase() !== "auto" && (
                  <div className="choice-row compact-choice" aria-label="AC preference">
                    <button type="button" className={ac === "AC" ? "choice active" : "choice"} onClick={() => setAc("AC")}>AC</button>
                    <button type="button" className={ac === "Non-AC" ? "choice active" : "choice"} onClick={() => setAc("Non-AC")}>Non-AC</button>
                  </div>
                )}
              </div>
              {schedule === "later" && (
                <div className="option-fields date-fields">
                  <label>Pickup date<input type="date" value={date} min={localDateString()} onChange={(e) => setDate(e.target.value)} /></label>
                  <label>Pickup time<input type="time" value={time} onChange={(e) => setTime(e.target.value)} /></label>
                </div>
              )}
            </div>
          )}

          {service === "cab" && pickupPoint && dropPoint && distance !== null && !routeLoading && (
            <>
<section className="route-summary-card" aria-label="Selected journey route">
                  <div className="qorz-map-wrap"><div id="qorz-route-map" className="qorz-real-map" role="img" aria-label="Real street map and route from pickup to destination" /><button type="button" className="qorz-map-recenter" onClick={recenterRouteMap} aria-label="Recenter map" title="Recenter to pickup and drop"><Navigation size={19} /></button></div>
                  <div className="route-summary-details">
                    <div className="route-distance">{distance.toFixed(1)} km</div>
                    <div className="route-time">{eta ? eta + " min approx." : "Time estimate unavailable"}</div>
                    <div className="route-addresses">
                      <span><i className="route-dot pickup-dot" />{pickupPoint.label}</span>
                      <span><i className="route-dot drop-dot" />{dropPoint.label}</span>
                    </div>
                  </div>
                </section>
              <div className="field-label">Choose vehicle</div>

              {seatShareEligible && (
                <button
                  type="button"
                  className={seatShareMode ? "seat-share-inline selected" : "seat-share-inline"}
                  onClick={() => {
                    setSeatShareMode(true);
                    setSeatTrips([]);
                    setSelectedSeatTrip(null);
                    setSeatSearchDone(false);
                    setNotice("");
                  }}
                >
                  <img src="/qorz-assets/seat_sharing_icon_cutout.png" alt="" />
                  <span>Seat Sharing<small className="seat-share-start-price">{seatTrips.length && distance ? `Price starts at ${money(Math.min(...seatTrips.map((trip) => Number(trip.fare_per_seat))) / distance)} / km · Per Person` : "Per-km fare shown after trip search"}</small></span><ChevronRight className="vehicle-row-arrow" size={20} />
                </button>
              )}
              {!seatShareMode && (
                <div className="vehicle-list" aria-label="Available cab vehicles">
                  {vehicleOptions.map((v) => {
                    const vehicleName = v === "Ertiga" ? "Ertiga (MUV)" : v === "Crysta" ? "Innova (Crysta)" : v;
                    const vehicleFare = getVehicleFare(v as Ride);
                    return (
                      <div
                        key={v}
                        className={ride === v ? "vehicle-row selected" : "vehicle-row"}
                        role="button"
                        tabIndex={0}
                        onClick={() => setRide(v as Ride)}
                        onKeyDown={(event) => { if (event.key === "Enter" || event.key === " ") { event.preventDefault(); setRide(v as Ride); } }}
                        aria-pressed={ride === v}
                        aria-label={`Select ${vehicleName} for ${vehicleFare ? money(vehicleFare) : "fare unavailable"}`}
                      >
                        <img className="vehicle-row-image" src={vehicleAsset[v]} alt={`${vehicleName} vehicle`} onError={(e) => { e.currentTarget.onerror = null; e.currentTarget.src = "/qorz-assets/hatchback_car_rightside_cutout.png"; }} />
                        <div className="vehicle-row-middle">
                          <strong>{vehicleName}</strong>
                          <small className="vehicle-row-meta">{String(v).trim().toLowerCase() === "auto" ? "3 Seats" : "4 Seats"} • {ac} • {distance !== null ? `${distance.toFixed(0)} km` : "Distance pending"}</small>
                          {String(v).trim().toLowerCase() !== "auto" && (
                            <div className="vehicle-row-ac" role="group" aria-label={`${vehicleName} AC preference`}>
                              <button type="button" className={ac === "AC" ? "active" : ""} onClick={(event) => { event.stopPropagation(); setAc("AC"); }}>AC</button>
                              <button type="button" className={ac === "Non-AC" ? "active" : ""} onClick={(event) => { event.stopPropagation(); setAc("Non-AC"); }}>Non-AC</button>
                            </div>
                          )}
                        </div>
                        <strong className="vehicle-row-fare">{vehicleFare ? money(vehicleFare) : "—"}<ChevronRight className="vehicle-row-arrow" size={20} /></strong>
                      </div>
                    );
                  })}
                  <div className="qorz-sticky-bookbar">
                    <div className="qorz-sticky-fare"><small>Estimated fare</small><strong>{money(getVehicleFare(ride) || 0)}</strong></div>
                    <button type="button" className="book-button" disabled={busy || routeLoading || profileLoading} onClick={() => void book(ride)}>Book Now · {money(getVehicleFare(ride) || 0)} <ArrowRight size={17} /></button>
                  </div>
                </div>
              )}
            </>
          )}

          {service === "cab" && seatShareMode && (
            <div className="seat-share-panel">
              <div className="seat-share-heading">
                <Users size={21} />
                <div>
                  <b>Seat Sharing</b>
                  <small>Share your journey and pay per seat.</small>
                </div>
              </div>

              <p className="hint">
                Select your preferred travel date and time. We will show
                all matching published trips on that date, including
                trips departing earlier or later than your preferred
                time.
              </p>

              <div className="seat-counter">
                <div>
                  <b>Number of seats</b>
                  <small>Choose 1 to 4 seats</small>
                </div>

                <div className="stepper">
                  <button
                    type="button"
                    onClick={() =>
                      setSeatCount((n) => Math.max(1, n - 1))
                    }
                    disabled={seatCount <= 1}
                    aria-label="Decrease seats"
                  >
                    −
                  </button>

                  <strong>{seatCount}</strong>

                  <button
                    type="button"
                    onClick={() =>
                      setSeatCount((n) => Math.min(4, n + 1))
                    }
                    disabled={seatCount >= 4}
                    aria-label="Increase seats"
                  >
                    +
                  </button>
                </div>
              </div>

              <div className="option-fields date-fields">
                <label>
                  Preferred travel date
                  <input
                    type="date"
                    value={date}
                    min={localDateString()}
                    onChange={(e) => {
                      setDate(e.target.value);
                      setSeatTrips([]);
                      setSelectedSeatTrip(null);
                      setSeatSearchDone(false);
                    }}
                  />
                </label>

                <label>
                  Preferred time
                  <input
                    type="time"
                    value={time}
                    onChange={(e) => {
                      setTime(e.target.value);
                      setSeatTrips([]);
                      setSelectedSeatTrip(null);
                      setSeatSearchDone(false);
                    }}
                  />
                </label>
              </div>

              <button
                type="button"
                className="book-button full"
                onClick={searchSeatShareTrips}
                disabled={seatSearchLoading}
              >
                {seatSearchLoading ? (
                  <Loader2 className="spin" />
                ) : (
                  <Clock3 size={18} />
                )}
                <span>Check Timings</span>
                <ArrowRight size={18} />
              </button>

              {seatSearchDone && (
                <div className="seat-results">
                  <div className="seat-results-heading">
                    <b>Available Seat Sharing Trips</b>
                    <span>
                      {seatTrips.length} found
                    </span>
                  </div>

                  {seatTrips.length === 0 ? (
                    <div className="empty-history">
                      No matching published trips found for this route
                      and date.
                    </div>
                  ) : (
                    <div className="seat-trip-list">
                      {seatTrips.map((trip) => {
                        const selected =
                          selectedSeatTrip?.id === trip.id;

                        return (
                          <button
                            type="button"
                            key={trip.id}
                            className={
                              selected
                                ? "seat-trip-card selected"
                                : "seat-trip-card"
                            }
                            onClick={() => {
                              setSelectedSeatTrip(trip);
                              setNotice("");
                            }}
                          >
                            <div className="seat-trip-top">
                              <b>{formatDeparture(trip.departure_at)}</b>
                              {selected && <Check size={17} />}
                            </div>

                            <div className="seat-trip-route">
                              <span>
                                <MapPin size={15} />
                                {trip.pickup}
                              </span>
                              <ArrowRight size={15} />
                              <span>
                                <MapPin size={15} />
                                {trip.dropoff}
                              </span>
                            </div>

                            <div className="seat-trip-bottom">
                              <span>
                                <Users size={15} />
                                {trip.available_seats} seat(s) available
                              </span>
                              <strong>
                                {money(Number(trip.fare_per_seat))}
                                <small> / seat</small>
                              </strong>
                            </div>

                            {selected && (
                              <div className="selected-trip-note">
                                Selected trip
                              </div>
                            )}
                          </button>
                        );
                      })}
                    </div>
                  )}

                  {selectedSeatTrip && (
                    <div className="seat-booking-summary">
                      <div>
                        <span>Selected seats</span>
                        <b>{seatCount}</b>
                      </div>
                      <div>
                        <span>Fare per seat</span>
                        <b>
                          {money(
                            Number(selectedSeatTrip.fare_per_seat)
                          )}
                        </b>
                      </div>
                      <div className="seat-total">
                        <span>Total fare</span>
                        <strong>{money(selectedSeatFare)}</strong>
                      </div>

                      <button
                        type="button"
                        className="book-button full"
                        onClick={bookSeatShareTrip}
                        disabled={seatBookingLoading}
                      >
                        {seatBookingLoading ? (
                          <Loader2 className="spin" />
                        ) : (
                          <Check size={18} />
                        )}
                        <span>Confirm Instant Booking</span>
                        <ArrowRight size={18} />
                      </button>

                      <p className="hint">
                        Booking is confirmed instantly when seats are
                        successfully reserved.
                      </p>
                    </div>
                  )}
                </div>
              )}
            </div>
          )}

          {service === "rental" && pickupPoint && dropPoint && (rentalBookingArea === "city" || distance !== null) && !routeLoading && (
            <div className="rental-vehicle-list" aria-label="Cab rental vehicles">
              <div className="field-label">Choose rental vehicle</div>
              <div className="vehicle-list">
                {vehicleOptions.map((v) => {
                  const vehicleName = v === "Ertiga" ? "Ertiga (MUV)" : v === "Crysta" ? "Innova (Crysta)" : v;
                  const vehicleFare = getVehicleFare(v as Ride);
                  const rentalRateKey = v === "Ertiga" ? "MPV" : v === "Crysta" ? "SUV" : v;
                  const rentalRate = RENTAL_CITY[rentalRateKey] || RENTAL_CITY.Hatchback;
                  return (
                    <div
                      key={v}
                      className="vehicle-row"
                      role="button"
                      tabIndex={0}
                      onClick={() => { void book(v as Ride); }}
                      onKeyDown={(event) => { if (event.key === "Enter" || event.key === " ") { event.preventDefault(); void book(v as Ride); } }}
                      aria-label={`Book ${vehicleName} rental for ${vehicleFare ? money(vehicleFare) : "fare unavailable"}`}
                    >
                      <img className="vehicle-row-image" src={vehicleAsset[v]} alt={`${vehicleName} vehicle`} onError={(e) => { e.currentTarget.onerror = null; e.currentTarget.src = "/qorz-assets/hatchback_car_rightside_cutout.png"; }} />
                      <div className="vehicle-row-middle">
                        <strong>{vehicleName}</strong>
                        {String(v).trim().toLowerCase() !== "auto" && (
                          <div className="vehicle-row-ac" role="group" aria-label={`${vehicleName} AC preference`}>
                            <button type="button" className={ac === "AC" ? "active" : ""} onClick={(event) => { event.stopPropagation(); setAc("AC"); }}>AC</button>
                            <button type="button" className={ac === "Non-AC" ? "active" : ""} onClick={(event) => { event.stopPropagation(); setAc("Non-AC"); }}>Non-AC</button>
                          </div>
                        )}
                      </div>
                      <strong className="vehicle-row-fare">{vehicleFare ? money(vehicleFare) : "—"}</strong>
                    </div>
                  );
                })}
              </div>
              {rentalBookingArea === "city" && <div className="rental-package-info"><div><strong>{RENTAL_CITY_PACKAGES[packageIndex].hours} Hrs</strong><small>Package</small></div><div><strong>{RENTAL_CITY_PACKAGES[packageIndex].km} KM</strong><small>Included</small></div><div><strong>{money(RENTAL_CITY[(ride === "Ertiga" ? "MPV" : ride === "Crysta" ? "SUV" : ride)]?.extraHour || 0)}/Hr</strong><small>Extra hour</small></div></div>}
              <div className="qorz-sticky-bookbar qorz-sticky-rental">
                <div className="qorz-sticky-fare"><small>Estimated fare</small><strong>{money(getVehicleFare(ride) || 0)}</strong></div>
                <button type="button" className="book-button" disabled={busy || routeLoading || profileLoading} onClick={() => void book(ride)}>Book Now · {money(getVehicleFare(ride) || 0)} <ArrowRight size={17} /></button>
              </div>
            </div>
          )}

          {service === "driver" && (
            <>
              <div className="field-label">Your car details</div>

              <div className="option-fields">
                <label>
                  Gear
                  <select
                    value={gear}
                    onChange={(e) =>
                      setGear(e.target.value as "Manual" | "Automatic")
                    }
                  >
                    <option>Manual</option>
                    <option>Automatic</option>
                  </select>
                </label>

                <label>
                  Vehicle type
                  <select
                    value={driverVehicle}
                    onChange={(e) => setDriverVehicle(e.target.value)}
                  >
                    {DRIVER_VEHICLES.map((v) => (
                      <option key={v}>{v}</option>
                    ))}
                  </select>
                </label>
              </div>

              {area === "city" && tripType === "round-trip" && (
                <label className="wide-field">
                  Required hours (minimum 2)
                  <input
                    type="number"
                    min="2"
                    max="24"
                    value={hours || ""}
                    onChange={(e) => setHours(e.target.value === "" ? 0 : Math.min(24, Number(e.target.value)))}
                    onBlur={() => setHours(Math.max(2, Math.min(24, Number(hours) || 2)))}
                  />
                </label>
              )}
            </>
          )}
          {service === "driver" &&
            area === "outstation" &&
            tripType === "round-trip" &&
            schedule === "later" && (
              <div className="option-fields date-fields">
                <label>
                  Arrival Date
                  <input
                    type="date"
                    value={arrivalDate}
                    min={date || localDateString()}
                    onChange={(e) => {
                      const selected = e.target.value;
                      setArrivalDate(selected);
                      if (date && selected) {
                        const start = new Date(`${date}T00:00:00`);
                        const end = new Date(`${selected}T00:00:00`);
                        setDays(Math.max(1, Math.round((end.getTime() - start.getTime()) / 86400000) + 1));
                      }
                    }}
                  />
                </label>
                <p className="hint">Number of days: {days}</p>
              </div>
            )}

          {service === "rental" && rentalBookingArea === "outstation" && (
            <label className="wide-field">
              Number of days
              <input
                type="number"
                min="1"
                max="30"
                value={days || ""}
                onChange={(e) => setDays(e.target.value === "" ? 0 : Math.min(30, Number(e.target.value)))}
                onBlur={() => setDays(Math.max(1, Math.min(30, Number(days) || 1)))}
              />
            </label>
          )}
          {!seatShareMode && pickupPoint && dropPoint && distance !== null && !routeLoading && (
            <>
              {service === "driver" && (
              <div className="fare-panel">
                <div className="fare-info">
                  <span className="step-label">ESTIMATED FARE</span>
                  <strong>{fare ? money(fare) : "—"}</strong>
                  <small>
                    {routeLoading
                      ? "Calculating road distance…"
                      : distance !== null
                        ? `${distance.toFixed(1)} km${
                            eta ? ` · ${eta} min approx.` : ""
                          }`
                        : "Select pickup and destination to estimate"}
                  </small>
                  <small className="area-status-inline">
                    {bookingArea === "city" ? "City booking" : bookingArea === "outstation" ? "Outstation booking" : "Select locations to detect City / Outstation"}
                  </small>
                </div>

                <button
                  className="book-button"
                  onClick={() => book()}
                  disabled={busy || routeLoading || profileLoading}
                >
                  {busy && <Loader2 className="spin" />}
                  {words.book}
                  <ArrowRight size={18} />
                </button>
                <span className="secure-note fare-secure-note"><ShieldCheck size={15} /> Secure booking</span>
              </div>
              )}
              {service === "cab" &&
                bookingArea === "outstation" && (
                  <p className="hint fare-disclaimer">
                    One-way outstation fare. Toll and parking are extra
                    at actuals. Final fare may vary based on completed
                    trip.
                  </p>
                )}

              {service === "driver" &&
                area === "outstation" && (
                  <p className="hint fare-disclaimer">
                    One day (up to 12 hours): ₹1,300. Two or more days:
                    ₹1,499 per day. For 2+ days, food is to be provided
                    separately by the customer. Extra hour on a one-day
                    booking: ₹130.
                  </p>
                )}

              {service === "rental" &&
                rentalBookingArea === "outstation" && (
                  <p className="hint fare-disclaimer">
                    Round trip only. Minimum 300 km per day. AC /
                    Non-AC is a preference at the same fare. Toll and
                    parking are extra at actuals.
                  </p>
                )}

            </>
          )}

          {notice &&
            !authOpen &&
            !profileSetupOpen && (
              <div
                className={
                  notice.toLowerCase().includes("successful") ||
                  notice.toLowerCase().includes("ಸ್ವಾಗತ")
                    ? "notice success"
                    : "notice"
                }
              >
                {notice}
              </div>
            )}
        </div>

<section className="qorz-welcome-hero" aria-label="QORZ ride booking">
          <div className="qorz-welcome-copy qorz-home-message">
            <h1 className="qorz-home-message-heading"><span>YOUR CITY. YOUR FUN.</span><em>JUST QORZ IT.</em></h1>
            <strong className="qorz-home-message-subtitle">We find the joy in your journey.</strong>
            <p>On time. Trusted drivers. Honest fares. On every ride, no surge.</p>
          </div>
        </section>



        
      </section>

      <PlatformInstallOptions className="qorz-home-install-options" />

      <section className="trust-strip" id="how">
        <div><img src="/images/home/reliable-bookings.jpg" alt="Driver handing car keys to a happy customer beside a white cab" loading="lazy" /><span><b>Reliable bookings</b><small>Clear booking updates from QORZ</small></span></div>
        <div><img src="/images/home/india-wide-locations.jpg" alt="Indian street with a yellow auto, white cabs and palm trees" loading="lazy" /><span><b>India-wide locations</b><small>Search cities, towns and villages</small></span></div>
        <div><img src="/images/home/simple-scheduling.jpg" alt="Man holding a phone with a calendar beside a white cab" loading="lazy" /><span><b>Simple scheduling</b><small>Choose a time that works</small></span></div>
      </section>

      <section className="dashboard-brand-banner dashboard-brand-banner-bottom" aria-label="QORZ tagline">
        <h1 className="qorz-tagline-colors"><span>Your City,</span> <em>Your Fun,</em> <strong>Just QORZ it..!</strong></h1>
        <p><span className="banner-live-dot" /> Instant Booking <i>•</i> Pan India Service</p>
      </section>

      {advanceConfirmationBooking && (
        <div className="advance-confirmation-backdrop" role="dialog" aria-modal="true" aria-labelledby="advance-confirmation-title">
          <section className="advance-confirmation-card">
            <div className="advance-confirmation-mark">✓</div>
            <h2 id="advance-confirmation-title">Advance Booking Request Confirmed</h2>
            <p className="advance-confirmation-intro">Your booking request has been received successfully.</p>
            <div className="advance-confirmation-details">
              <div><span>Booking ID</span><strong>{advanceConfirmationBooking.booking_code}</strong></div>
              <div><span>Service</span><strong>{advanceConfirmationBooking.service_type.replaceAll("_"," ")}</strong></div>
              <div><span>Pickup Date</span><strong>{advanceConfirmationBooking.scheduled_at ? new Date(advanceConfirmationBooking.scheduled_at).toLocaleDateString("en-IN",{day:"2-digit",month:"long",year:"numeric"}) : "To be confirmed"}</strong></div>
              <div><span>Pickup Time</span><strong>{advanceConfirmationBooking.scheduled_at ? new Date(advanceConfirmationBooking.scheduled_at).toLocaleTimeString("en-IN",{hour:"2-digit",minute:"2-digit"}) : "To be confirmed"}</strong></div>
              <div className="advance-confirmation-route"><span>Pickup</span><strong>{advanceConfirmationBooking.pickup}</strong></div>
              {advanceConfirmationBooking.dropoff && <div className="advance-confirmation-route"><span>Destination</span><strong>{advanceConfirmationBooking.dropoff}</strong></div>}
            </div>
            <p className="advance-confirmation-notify">QORZ will notify you when a driver is assigned.</p>
            <button type="button" className="advance-confirmation-gotit" onClick={() => setAdvanceConfirmationBooking(null)}>Got it</button>
          </section>
        </div>
      )}

      {pushBanner && (
        <button type="button" onClick={() => { setPushBanner(null); setBottomPanel("notifications"); }} style={{position:"fixed",top:"max(12px,env(safe-area-inset-top))",left:14,right:14,zIndex:12000,textAlign:"left",background:"#fff",border:"1px solid #f2d3bd",borderRadius:14,padding:"14px 16px",boxShadow:"0 8px 28px rgba(0,0,0,.18)",color:"#1d2430"}}>
          <strong style={{display:"block",marginBottom:4}}>{pushBanner.title}</strong><span>{pushBanner.body}</span>
        </button>
      )}

      {instantSearchBooking && !searchScreenMinimized && (
        <section className="instant-search-screen" role="dialog" aria-live="polite" aria-label="Searching for an available QORZ partner">
          <div className="instant-search-radar" role="img" aria-label="Searching for nearby drivers">
            <span className="instant-search-radar-sweep" />
            <img className="instant-search-radar-pin" src="/qorz-assets/pinlocation_icon.gif" alt="" />
          </div>
          <h2 className="instant-search-title">Searching for drivers</h2>
          <small className="instant-search-elapsed">{String(Math.floor(instantSearchElapsed / 60)).padStart(2,"0")}:{String(instantSearchElapsed % 60).padStart(2,"0")}</small>
          <p>We are checking for an available QORZ partner near your pickup location.</p>
          <small>Booking ID: {instantSearchBooking.booking_code}</small>
          {instantSearchElapsed < 60 ? (
            <button className="instant-search-cancel" onClick={() => cancelSearchAndGoHome(instantSearchBooking)} disabled={cancellingBookingId===instantSearchBooking.id}>{cancellingBookingId===instantSearchBooking.id ? "Cancelling…" : "Cancel"}</button>
          ) : (
            <div className="instant-search-actions" style={{display:"flex",gap:12,justifyContent:"center",width:"100%",marginTop:18}}>
              <button type="button" className="instant-search-cancel" onClick={() => retryCustomerSearch(instantSearchBooking)} disabled={cancellingBookingId===instantSearchBooking.id}>Retry</button>
              <button type="button" className="instant-search-cancel" onClick={() => cancelSearchAndGoHome(instantSearchBooking)} disabled={cancellingBookingId===instantSearchBooking.id}>{cancellingBookingId===instantSearchBooking.id ? "Cancelling…" : "Cancel"}</button>
            </div>
          )}
        </section>
      )}

      {session && !splashVisible && !authOpen && <nav className={`qorz-bottom-nav qorz-bottom-nav-redesign${instantSearchBooking ? " search-mode" : ""}`} aria-label="Main navigation">
        <button className={bottomPanel === null ? "active" : ""} aria-label="Home" title="Home" onClick={() => { setSearchScreenMinimized(Boolean(instantSearchBooking)); setBottomPanel(null); setMenuOpen(false); setMenuSection("list"); window.scrollTo({ top: 0, behavior: "smooth" }); }}><HomeIcon size={24} /><span>Home</span></button>
        <button className={bottomPanel === "bookings" ? "active" : ""} aria-label="Bookings" title="Bookings" onClick={() => { if (!session) setAuthOpen(true); else { setMenuOpen(false); setMenuSection("list"); setBookingFilter("active"); setBottomPanel(bottomPanel === "bookings" ? null : "bookings"); } }}><ClipboardList size={24} /><span>Bookings</span></button>
        <button className={bottomPanel === "support" ? "active" : ""} aria-label="Support" title="Support" onClick={() => { setMenuOpen(false); setMenuSection("list"); setBottomPanel(bottomPanel === "support" ? null : "support"); }}><Headphones size={24} /><span>Support</span></button>
        <button className={bottomPanel === "profile" ? "active" : ""} aria-label="Profile" title="Profile" onClick={() => { if (session && customer) { setProfileNameDraft(customer.full_name); setProfilePhoneDraft((customer.phone || "").replace(/^\\+91/, "")); setProfileEditMode(false); setNotice(""); setMenuOpen(false); setMenuSection("list"); setBottomPanel(bottomPanel === "profile" ? null : "profile"); } else { setNotice(""); setAuthOpen(true); } }}>
          {defaultProfileIcon ? <img className="qorz-profile-default-icon" src={defaultProfileIcon} alt="" /> : <span className="qorz-profile-generic-icon"><UserRound size={23} strokeWidth={2.2} /></span>}<span>Profile</span>
        </button>
      </nav>}

      {bottomPanel && (
        <div className="app-panel-backdrop bottom-panel-backdrop" style={{position:"fixed",inset:0,zIndex:10000,background:"#fff",display:"block",padding:0}} onClick={() => setBottomPanel(null)}>
          <section className={`app-menu-panel bottom-info-panel bottom-info-panel-${bottomPanel}`} style={{position:"absolute",inset:0,width:"100%",height:"100%",maxHeight:"100%",maxWidth:"100%",borderRadius:0,margin:0,overflowY:"auto",paddingBottom:"calc(28px + env(safe-area-inset-bottom))",boxSizing:"border-box"}} onClick={(e) => e.stopPropagation()}>
            <div className="app-panel-heading">
              <span className={`app-panel-mark${bottomPanel === "profile" ? " app-panel-profile-avatar" : ""}`}>{bottomPanel === "support" ? <Headphones size={19} /> : bottomPanel === "bookings" ? <ClipboardList size={19} /> : bottomPanel === "profile" ? (defaultProfileIcon ? <img src={defaultProfileIcon} alt="" /> : <span className="qorz-profile-generic-icon"><UserRound size={23} strokeWidth={2.2} /></span>) : <Bell size={19} />}</span>
              <h2>{bottomPanel === "support" ? "Support" : bottomPanel === "bookings" ? "My Bookings" : bottomPanel === "profile" ? "Customer Profile" : "Notifications"}</h2>
              <button className="app-panel-close" onClick={() => setBottomPanel(null)} aria-label="Close screen"><X size={20} /></button>
            </div>
            {bottomPanel === "support" ? (
              <div className="app-menu-detail support-actions">
                <p>Our support team is here to help with your QORZ ride.</p>
                <div className="support-call-card"><div><small>QORZ Customer Support</small><strong>Call us: 011 6965 2687</strong></div><a href="tel:01169652687">Call</a></div>
                <div className="support-icon-actions" aria-label="Support contact options">
                  <a className="support-call" href="tel:01169652687" aria-label="Call QORZ Support" title="Call"><Phone size={22} /></a>
                  <a className="support-whatsapp" href="https://wa.me/911169652687" target="_blank" rel="noreferrer" aria-label="WhatsApp Support" title="WhatsApp"><MessageCircle size={22} /></a>
                  <a className="support-chat" href="https://wa.me/911169652687?text=Hello%20QORZ%20Support" target="_blank" rel="noreferrer" aria-label="Chat with QORZ" title="Chat"><Headphones size={22} /></a>
                  <a className="support-email" href="mailto:qorz.india@gmail.com" aria-label="Email QORZ Support" title="Email"><Mail size={22} /></a>
                </div>
                <div className="support-emergency-links" aria-label="Important emergency numbers">
                  <a href="tel:112">Police Emergency <span>112</span></a>
                  <a href="tel:108">Medical Emergency <span>108</span></a>
                  <a href="tel:1930">Cyber Crime <span>1930</span></a>
                  <a href="tel:101">Fire &amp; Rescue <span>101</span></a>
                </div>
              </div>
            ) : bottomPanel === "bookings" ? (
              <div className="app-menu-detail">
                {!session ? <div className="history-empty"><ClipboardList size={30}/><b>Login to view your bookings</b></div> : bookings.length + seatBookings.length === 0 ? <div className="history-empty"><ClipboardList size={30}/><b>No bookings yet</b><span>Your QORZ trips will appear here.</span></div> : <>
                  <div className="history-filters" role="tablist" aria-label="Filter bookings">
                    {(["active","completed","cancelled"] as const).map((filter) => <button key={filter} role="tab" aria-selected={bookingFilter===filter} className={bookingFilter===filter ? "active" : ""} onClick={() => setBookingFilter(filter)}>{filter === "active" ? "Upcoming" : filter === "completed" ? "Completed" : "Cancelled"}</button>)}
                  </div>
                  <div className="history-list">
                    {bookings.filter((b) => { const s=b.status.toLowerCase(); return bookingFilter==="all" || (bookingFilter==="completed" && s==="completed") || (bookingFilter==="cancelled" && s==="cancelled") || (bookingFilter==="active" && !["completed","cancelled"].includes(s)); }).map((b) => <article className="history-item" key={b.id}><div className="history-icon"><CarFront size={18} /></div><div className="history-main"><b>{b.booking_code}</b><span>{b.service_type.replaceAll("_"," ")} · {displayVehicleName(b.vehicle_type) || "QORZ service"}</span><small>{b.pickup} → {b.dropoff || "—"}</small><small>{new Date(b.created_at).toLocaleString("en-IN",{day:"2-digit",month:"short",year:"numeric",hour:"2-digit",minute:"2-digit"})}</small><div className="history-actions">{b.status.toLowerCase() === "completed" && <button type="button" className="history-action-track" onClick={() => void downloadDriverReceipt(b)}><FileText size={15}/> Receipt</button>}{["requested","accepted","assigned","driver_assigned","driver_arrived"].includes(b.status.toLowerCase()) && <button type="button" className="history-action-cancel" disabled={cancellingBookingId===b.id} onClick={() => cancelCustomerBooking(b)}><Ban size={15}/>{cancellingBookingId===b.id ? "Cancelling…" : "Cancel Booking"}</button>}{["requested","accepted","assigned","driver_assigned","driver_arrived","ongoing","in_progress"].includes(b.status.toLowerCase()) && <button type="button" className="history-action-track history-action-live" onClick={() => { if (isAdvanceBooking(b)) { openAdvanceBookingConfirmation(b); } else if (b.status.toLowerCase() === "requested") { const elapsed=Math.floor((Date.now()-new Date(b.created_at).getTime())/1000); setInstantSearchSeconds(Math.max(1,60-elapsed)); setInstantSearchBooking(b); setSearchScreenMinimized(false); setBottomPanel(null); setMenuOpen(false); } else { setTrackingBookingId(trackingBookingId===b.id ? null : b.id); } }}><MapPin size={15}/>{isAdvanceBooking(b) ? "Live Track" : b.status.toLowerCase() === "requested" ? "Live Track" : trackingBookingId===b.id ? "Hide Tracking" : "Track Driver"}</button>}</div>{b.status.toLowerCase()==="completed"&&<div style={{display:"flex",gap:8,marginTop:8}}><button type="button" className="history-action-track" onClick={()=>void downloadCustomerTripBill(b,false)}><FileText size={15}/> Download Bill</button><button type="button" className="history-action-track" onClick={()=>void downloadCustomerTripBill(b,true)}><MessageCircle size={15}/> Share on WhatsApp</button></div>}{trackingBookingId===b.id && <div className="driver-tracking-panel"><span><b>Status:</b> {b.status.replaceAll("_"," ")}</span>{typeof b.booking_details?.driver_name === "string" && <span><b>Driver:</b> {b.booking_details.driver_name}</span>}{typeof b.booking_details?.driver_phone === "string" && <a href={"tel:"+b.booking_details.driver_phone}><b>Call:</b> {b.booking_details.driver_phone}</a>}{typeof b.booking_details?.vehicle_number === "string" && <span><b>Vehicle:</b> {b.booking_details.vehicle_number}</span>}{typeof b.booking_details?.driver_eta_minutes === "number" && <span><b>ETA:</b> {b.booking_details.driver_eta_minutes} min</span>}{typeof b.booking_details?.driver_distance_km === "number" && <span><b>Distance:</b> {b.booking_details.driver_distance_km.toFixed(1)} km</span>}<button type="button" className="qorz-emergency-sos" onClick={() => { if (window.confirm("Call India emergency services (112) now? Use this only for an immediate safety emergency.")) window.location.href = "tel:112"; }}><ShieldCheck size={17} /> Emergency SOS · Call 112</button></div>}</div><div className="history-right"><b>{money(Number(b.status.toLowerCase()==="completed"?(b.final_fare??b.payment_amount??b.booking_details?.total_fare??b.estimated_fare):b.estimated_fare)||0)}</b><span className={"status status-"+b.status.toLowerCase()}>{b.status.replaceAll("_"," ")}</span></div></article>)}
                    {seatBookings.filter((b) => { const s=b.status.toLowerCase(); return bookingFilter==="all" || (bookingFilter==="completed" && s==="completed") || (bookingFilter==="cancelled" && s==="cancelled") || (bookingFilter==="active" && !["completed","cancelled"].includes(s)); }).map((b) => <article className="history-item" key={b.id}><div className="history-icon"><Users size={18} /></div><div className="history-main"><b>{b.booking_code}</b><span>Seat Sharing · {b.seats_booked} seat(s)</span><small>{b.seat_share_trips?.pickup || "Pickup"} → {b.seat_share_trips?.dropoff || "Destination"}</small><small>{new Date(b.created_at).toLocaleString("en-IN",{day:"2-digit",month:"short",year:"numeric",hour:"2-digit",minute:"2-digit"})}</small></div><div className="history-right"><b>{money(Number(b.total_fare))}</b><span className={"status status-"+b.status.toLowerCase()}>{b.status.replaceAll("_"," ")}</span></div></article>)}
                  </div>
                </>}
              </div>
            ) : bottomPanel === "profile" ? (
              <div className="app-menu-detail compact-profile-panel">
                {customer && session ? <>
                  <div className="compact-profile-row"><small><BadgeCheck size={15} /> Customer ID</small><b>{customer.customer_code}</b></div>
                  <div className="compact-profile-row"><small><UserRound size={15} /> Full name</small>{profileEditMode ? <input className="email-input" value={profileNameDraft} onChange={(e) => setProfileNameDraft(e.target.value)} placeholder="Full name" /> : <b>{customer.full_name}</b>}</div>
                  <div className="compact-profile-row"><small><Phone size={15} /> Mobile number</small>{profileEditMode ? <div className="location-input profile-phone-input"><span>+91</span><input className="phone-number-input" type="tel" inputMode="numeric" maxLength={10} value={profilePhoneDraft} onChange={(e) => setProfilePhoneDraft(e.target.value.replace(/\D/g, "").slice(0, 10))} placeholder="10-digit mobile number" /></div> : <b>{customer.phone ? ("+91 " + customer.phone.replace(/^\+?91/, "").replace(/(\d{5})(\d{5})$/, "$1 $2")) : "Not provided"} · {customer.phone_verified ? "Verified" : "Not verified"}</b>}</div>
                  <div className="compact-profile-row"><small><Mail size={15} /> Email ID</small>{session.user.email ? <b className="profile-email">{session.user.email}</b> : <button type="button" className="profile-add-email" onClick={() => setProfileEditMode(true)}>Add Email</button>}</div>
                  <p className="compact-profile-hint">We will send your bills to this email.</p>
                  <PlatformInstallOptions className="qorz-profile-install-options" />
                  {profileEditMode ? <button className="book-button full compact-profile-action" onClick={saveCustomerProfile} disabled={busy}>{busy && <Loader2 className="spin" />} Save changes <ArrowRight size={18} /></button> : <button className="book-button full compact-profile-action" onClick={() => { setProfileNameDraft(customer.full_name); setProfilePhoneDraft((customer.phone || "").replace(/^\+91/, "")); setProfileEditMode(true); setNotice(""); }}>Edit profile</button>}
                  <button className="profile-signout-button" onClick={signOut}><LogOut size={17} /> Sign out</button>
                  {notice && <div className="notice">{notice}</div>}
                </> : <p>Please log in to view your profile.</p>}
              </div>
            ) : (
              <div className="app-menu-detail">
                {session ? <>{bookings.length ? <div className="notification-list">{bookings.slice(0,5).map((b) => <article className="notification-card" key={b.id}><div className="notification-symbol"><Bell size={20} /></div><div className="notification-content"><div className="notification-topline"><b>{b.booking_code}</b><time dateTime={b.created_at}>{new Date(b.created_at).toLocaleString("en-IN", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" })}</time></div><strong className="notification-status">{b.status.replaceAll("_"," ")}</strong><p>{b.pickup} → {b.dropoff || "—"}</p></div></article>)}</div> : <div className="notifications-empty"><Bell size={28}/><b>No notifications yet</b></div>}</> : <div className="notifications-empty"><Bell size={28}/><b>Please log in to view notifications</b></div>}
              </div>
            )}
          </section>
        </div>
      )}

      {trackingBookingId && (() => {
        const trip=bookings.find(item=>item.id===trackingBookingId); if(!trip) return null;
        const d=trip.booking_details||{}; const lat=Number(d.driver_latitude),lng=Number(d.driver_longitude);
        const pLat=Number(d.pickup_lat),pLng=Number(d.pickup_lng),dropLat=Number(d.drop_lat??d.dropoff_lat),dropLng=Number(d.drop_lng??d.dropoff_lng);
        const sendMap=()=>document.getElementById("qorz-customer-live-map")?.querySelector("iframe")?.contentWindow?.postMessage({type:"QORZ_MAP_UPDATE",driver:Number.isFinite(lat)&&Number.isFinite(lng)?{lat,lng}:null,pickup:d.pickup_lat!=null?{lat:pLat,lng:pLng}:null,drop:(d.drop_lat!=null||d.dropoff_lat!=null)?{lat:dropLat,lng:dropLng}:null,route:trackingRoute.map(p=>[p.lng,p.lat])},window.location.origin);
        return <div role="dialog" aria-modal="true" aria-label="Live trip tracking" style={{position:"fixed",inset:0,zIndex:12000,background:"#fff",display:"flex",flexDirection:"column",overflowY:"auto"}}>
          <div style={{display:"flex",alignItems:"center",gap:12,padding:"14px 16px",borderBottom:"1px solid #eee"}}><button type="button" onClick={()=>{dismissedTrackingBookingIdRef.current=trip.id;setTrackingBookingId(null);}} aria-label="Back" style={{border:0,background:"transparent",fontSize:26}}>←</button><div><b>Live Trip Tracking</b><small style={{display:"block"}}>{trip.booking_code}</small></div></div>
          <div style={{padding:16}}>
            <div id="qorz-customer-live-map" style={{height:300,borderRadius:18,overflow:"hidden",background:"#fff"}}><iframe title="QORZ customer live map" src="/partner-map.html" onLoad={sendMap} style={{width:"100%",height:"100%",border:0}}/></div>
            <div style={{padding:"14px 0",display:"flex",alignItems:"center",gap:12}}>{typeof d.driver_photo_url==="string"&&d.driver_photo_url.startsWith("http")&&<img src={d.driver_photo_url} alt="Driver" style={{width:54,height:54,borderRadius:"50%",objectFit:"cover"}}/>}<div><b>{String(d.driver_name||"QORZ Driver")}</b><span style={{display:"block"}}>{String(d.vehicle_number||trip.vehicle_type||"Vehicle details pending")}</span></div>{typeof d.driver_phone==="string"&&d.driver_phone.length>0&&<div style={{display:"flex",gap:10,marginTop:12}}><a className="book-button" href={"tel:"+String(d.driver_phone)}><Phone size={16}/> Call</a><a className="book-button" href={"https://wa.me/91"+String(d.driver_phone).replace(/\D/g,"")} target="_blank" rel="noreferrer"><MessageCircle size={16}/> Chat</a></div>}</div>
            <div style={{display:"grid",gridTemplateColumns:"1fr 1fr",gap:12}}><div><small>ETA</small><b style={{display:"block"}}>{typeof d.driver_eta_minutes==="number"?d.driver_eta_minutes+" min":"Updating…"}</b></div><div><small>Distance</small><b style={{display:"block"}}>{typeof d.driver_distance_km==="number"?d.driver_distance_km.toFixed(1)+" km":"Updating…"}</b></div></div>
            <div style={{marginTop:14}}><small>Status</small><b style={{display:"block"}}>{trip.status.replaceAll("_"," ")}</b><small style={{display:"block",marginTop:8}}>Pickup: {trip.pickup}</small><small style={{display:"block"}}>Drop: {trip.dropoff||"—"}</small></div>
            {trip.status.toLowerCase()==="driver_arrived"&&customerTripOtp&&<div style={{marginTop:16,padding:16,borderRadius:16,background:"#fff2e8",border:"1px solid #f0d2bc",textAlign:"center"}}><small style={{display:"block",fontWeight:800,letterSpacing:1,color:"#a84d25"}}>YOUR TRIP START OTP</small><strong style={{display:"block",fontSize:32,letterSpacing:10,color:"#b92d3c",margin:"8px 0"}}>{customerTripOtp}</strong><span style={{fontSize:12,color:"#755548"}}>Show this OTP to your QORZ Partner driver to start the trip.</span></div>}
            {trip.status.toLowerCase()==="driver_arrived"&&Boolean(d.driver_arrived_at)&&(()=>{const elapsed=Math.max(0,Math.floor((customerWaitingClock-new Date(String(d.driver_arrived_at)).getTime())/1000));const extra=Math.max(0,Math.ceil((elapsed-300)/60));return <div style={{marginTop:12,padding:13,borderRadius:14,background:"#fffaf4",border:"1px solid #eadccd"}}><b>Driver waiting</b><strong style={{display:"block",fontSize:22,color:"#d95619"}}>{Math.floor(elapsed/60)}:{String(elapsed%60).padStart(2,"0")}</strong><small>First 5 minutes free · Extra waiting charge ₹{(extra*1.5).toFixed(2)}</small></div>;})()}
            {["requested","accepted","assigned","driver_assigned","driver_arrived"].includes(trip.status.toLowerCase())&&<button type="button" className="history-action-cancel" style={{marginTop:18}} disabled={cancellingBookingId===trip.id} onClick={()=>void cancelCustomerBooking(trip)}>{cancellingBookingId===trip.id?"Cancelling…":"Cancel Booking"}</button>}
            <button type="button" className="qorz-emergency-sos" style={{width:"100%",marginTop:12}} onClick={()=>{if(window.confirm("Call India emergency services 112 now?"))window.location.href="tel:112";}}><ShieldCheck size={17}/> Emergency SOS · Call 112</button>
          </div>
        </div>;
      })()}
      {locationPermissionDenied && (
        <div role="alert" className="notice" style={{ position: "fixed", left: 16, right: 16, bottom: 88, zIndex: 10000, display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12 }}>
          <span>Please allow location to book cab</span>
          <button type="button" onClick={openLocationSettings} style={{ border: 0, borderRadius: 10, padding: "9px 14px", fontWeight: 700, background: "#f36a22", color: "#fff" }}>Settings</button>
        </div>
      )}

      <footer className={`footer ${authOpen ? "qorz-login-footer" : "qorz-app-footer"}`}>
        <span>© {new Date().getFullYear()} QORZ Technologies</span>
        <span className="qorz-app-version">Version 1.0</span>
        <img
          className="qorz-footer-logo"
          src="/qorz_main_logo.png"
          alt="QORZ logo"
        />
      </footer>

      {authOpen && (
        <div className="qorz-login-screen" role="dialog" aria-modal="true" aria-label="Customer account">
          <div className="qorz-login-content">
            <div className="qorz-login-brandline"><img className="qorz-login-logo" src="/qorz_portrait_logo.png" alt="QORZ" /><h1>Welcome to QORZ</h1><p>Login with your mobile number</p></div>
            <div className="qorz-login-form">
              <label className="wide-field" style={{ display: "block", width: "100%", marginBottom: 22 }}>
                <span className="qorz-mobile-prompt">Mobile Number</span>
                <div className="location-input" style={{ display: "flex", alignItems: "center", gap: 12, width: "100%", minHeight: 62, boxSizing: "border-box", padding: "0 18px", border: "1px solid #dfc5b1", borderRadius: 18, background: "#fffdfb", boxShadow: "none", overflow: "hidden" }}>
                  <span style={{ flexShrink: 0, fontSize: 17, fontWeight: 700, color: "#697386" }}>+91</span>
                  <input className="phone-number-input" style={{ display: "block", flex: 1, width: "100%", minWidth: 0, minHeight: 60, boxSizing: "border-box", padding: "12px 0", border: 0, borderRadius: 0, outline: "none", boxShadow: "none", background: "transparent", fontSize: 18, lineHeight: 1.3 }} type="tel" inputMode="numeric" autoComplete="tel-national" maxLength={10} value={phone} readOnly={customerOtpSent} onChange={e => { setPhone(e.target.value.replace(/\D/g, "").slice(0, 10)); setCustomerOtpSent(false); setCustomerOtpReqId(""); setCustomerOtp(""); }} placeholder="Enter mobile number" />
                </div>
              </label>
              {!customerOtpSent ? (
                <button
                  type="button"
                  className="book-button full"
                  disabled={busy || !/^[6-9][0-9]{9}$/.test(phone.replace(/\D/g, ""))}
                  onClick={() => void sendCustomerOtp()}
                >
                  {busy ? "Sending OTP…" : "Send OTP"}
                </button>
              ) : (
                <div className="qorz-custom-otp" style={{ display: "grid", gap: 14, marginTop: 4 }}>
                  <div style={{ textAlign: "center", color: "#555", fontSize: 15 }}>
                    Enter the 6-digit OTP sent to <strong>+91 {phone}</strong>
                  </div>
                  <div className="qorz-otp-boxes" role="group" aria-label="Enter 6-digit OTP" style={{display:"grid",gridTemplateColumns:"repeat(6,minmax(0,1fr))",gap:8}}>
                    {Array.from({length:6},(_,index)=><input key={index} id={`qorz-otp-${index}`} aria-label={`OTP digit ${index+1}`} type="text" inputMode="numeric" autoComplete={index===0?"one-time-code":"off"} maxLength={1} value={customerOtp[index]||""} onChange={e=>{const digit=e.target.value.replace(/\D/g,"").slice(-1);const next=customerOtp.split("");next[index]=digit;setCustomerOtp(next.join(""));if(digit&&index<5)document.getElementById(`qorz-otp-${index+1}`)?.focus();}} onKeyDown={e=>{if(e.key==="Backspace"&&!customerOtp[index]&&index>0)document.getElementById(`qorz-otp-${index-1}`)?.focus();}} onPaste={e=>{if(index===0){const digits=e.clipboardData.getData("text").replace(/\D/g,"").slice(0,6);if(digits){e.preventDefault();setCustomerOtp(digits);document.getElementById(`qorz-otp-${Math.min(digits.length,5)}`)?.focus();}}}} style={{width:"100%",minWidth:0,height:56,minHeight:56,textAlign:"center",fontSize:22,fontWeight:800,border:"1px solid #E8D9CC",borderRadius:12,background:"#fff",color:"#111",boxSizing:"border-box"}} />)}
                  </div>
                  <button type="button" className="book-button full" disabled={busy || customerOtp.length !== 6} onClick={() => void verifyCustomerOtp()}>
                    {busy ? <><Loader2 className="spin" size={17} /> Verifying...</> : "Verify OTP"}
                  </button>
                  <div style={{ display: "flex", alignItems: "center", justifyContent: "space-between", gap: 12, fontSize: 14 }}>
                    <button type="button" onClick={() => { setCustomerOtpSent(false); setCustomerOtp(""); setCustomerOtpReqId(""); setOtpResendSeconds(0); setNotice(""); }} disabled={busy} style={{ border: 0, background: "transparent", color: "#a65a2a", fontWeight: 700, padding: 4 }}>
                      Change Number
                    </button>
                    <button type="button" onClick={() => void sendCustomerOtp()} disabled={busy || otpResendSeconds > 0} style={{ border: 0, background: "transparent", color: otpResendSeconds > 0 ? "#8b9298" : "#a65a2a", fontWeight: 700, padding: 4 }}>
                      {otpResendSeconds > 0 ? `Resend in ${otpResendSeconds}s` : "Resend OTP"}
                    </button>
                  </div>
                </div>
              )}
              {busy && <p className="qorz-mobile-prompt" style={{ marginTop: 10 }}>Please wait…</p>}
              <p className="qorz-terms-note">By continuing you agree to <a href="#terms">Terms</a></p>
              {notice && <div className="notice">{notice}</div>}
            </div>
            <PlatformInstallOptions className="qorz-login-install-options" />
          </div>
        </div>
      )}

      {profileSetupOpen && session && customer && (
        <div className="modal-backdrop qorz-profile-backdrop" role="dialog" aria-modal="true" aria-labelledby="customer-profile-title">
          <div className="auth-modal qorz-profile-modal" onClick={(e) => e.stopPropagation()}>
            <button className="qorz-modal-close" type="button" aria-label="Skip profile setup" onClick={skipCustomerProfile}>×</button>
            <div className="modal-symbol"><UserRound /></div><span className="eyebrow">WELCOME TO QORZ</span>
            <h2 id="customer-profile-title">Complete Your Profile</h2>
            <div className="qorz-customer-id"><span>YOUR CUSTOMER ID</span><strong>{customer.customer_code || "Creating..."}</strong></div>
            <p>Your dashboard is ready. Add a few details to complete your profile.</p>
            <label className="wide-field">Name *
              <input className="email-input" type="text" autoComplete="name" value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Enter your name" />
            </label>
            <label className="wide-field">Gender *
              <select className="email-input" value={profileGender} onChange={(e) => setProfileGender(e.target.value as typeof profileGender)}>
                <option value="">Select gender</option><option value="male">Male</option><option value="female">Female</option><option value="prefer_not_to_say">Other</option>
              </select>
            </label>
            <label className="wide-field">Date of birth *
              <input className="email-input" type="date" max={new Date().toISOString().slice(0,10)} value={profileDob} onChange={(e) => setProfileDob(e.target.value)} />
            </label>
            <label className="wide-field">Email address (optional)
              <input className="email-input" type="email" autoComplete="email" value={profileEmail} onChange={(e) => setProfileEmail(e.target.value)} placeholder="Enter your email" />
            </label>
            <button className="book-button full qorz-primary-action" onClick={createCustomerProfile} disabled={busy || profileLoading}>{busy && <Loader2 className="spin" />}<span>Save & Continue</span><ArrowRight size={18} /></button>
            <button className="qorz-secondary-action" type="button" onClick={skipCustomerProfile} disabled={busy}>Skip for Now — I will do later</button>
            {notice && <div className="notice">{notice}</div>}
            <p className="hint">You can update your profile anytime. Your Customer ID is already active.</p>
          </div>
        </div>
      )}
      {receiptData && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="qorz-receipt-title" onClick={() => setReceiptData(null)}>
          <style>{`@media print {
            body * { visibility: hidden !important; }
            .qorz-receipt-print, .qorz-receipt-print * { visibility: visible !important; }
            .qorz-receipt-print { position: absolute !important; inset: 0 !important; width: 100% !important; max-width: none !important; max-height: none !important; overflow: visible !important; box-shadow: none !important; }
            .qorz-receipt-print .qorz-modal-close, .qorz-receipt-print .qorz-receipt-actions { display: none !important; }

          /* FINAL mobile overrides: these live in page.tsx after the legacy inline rules. */
          @media (max-width: 640px) {
            .site-shell { padding-bottom: calc(80px + env(safe-area-inset-bottom, 0px)) !important; }
            .trust-strip { margin-bottom: 4px !important; }
            .footer.qorz-app-footer {
              position: relative !important; inset: auto !important; left: auto !important; right: auto !important; bottom: auto !important;
              z-index: auto !important; display: flex !important; width: 100% !important;
              min-height: 0 !important; height: auto !important; margin: 0 0 4px !important;
              padding: 5px 10px !important; box-sizing: border-box !important;
              gap: 4px 8px !important; line-height: 1.2 !important; white-space: normal !important;
              justify-content: center !important; align-items: center !important; flex-wrap: wrap !important;
            }
            .qorz-home-booking-options {
              display: grid !important; grid-template-columns: repeat(3, minmax(0, 1fr)) !important;
              align-items: stretch !important; gap: 8px !important; width: 100% !important;
              margin: 8px 0 14px !important;
            }
            .qorz-home-booking-options .qorz-home-booking-option,
            .qorz-home-booking-options .qorz-service-tile {
              display: flex !important; width: 100% !important; min-width: 0 !important;
              height: 116px !important; min-height: 116px !important; max-height: 116px !important;
              padding: 5px !important; margin: 0 !important; box-sizing: border-box !important;
              align-items: center !important; justify-content: center !important; overflow: hidden !important;
            }
            .qorz-home-booking-options .qorz-home-booking-image {
              display: block !important; width: 100% !important; height: 100% !important;
              min-width: 0 !important; min-height: 0 !important; max-width: 100% !important;
              max-height: 100% !important; object-fit: contain !important; object-position: center !important;
              flex: 1 1 auto !important; margin: 0 auto !important;
            }
          }
          @media (max-width: 380px) {
            .qorz-home-booking-options { gap: 5px !important; }
            .qorz-home-booking-options .qorz-home-booking-option,
            .qorz-home-booking-options .qorz-service-tile { height: 106px !important; min-height: 106px !important; max-height: 106px !important; }
          }
          }`}</style>
          <section className="auth-modal qorz-receipt-print" style={{maxWidth:560,maxHeight:"88vh",overflowY:"auto"}} onClick={e=>e.stopPropagation()}>
            <button type="button" className="qorz-modal-close" aria-label="Close receipt" onClick={()=>setReceiptData(null)}>×</button>
            <div style={{textAlign:"center",borderBottom:"2px solid #f47716",paddingBottom:16}}><h2 style={{color:"#ed6b0b",marginBottom:4}}>QORZ</h2><b>QORZ - Your Ride Your Fun</b><p style={{margin:"8px 0 0",color:"#777"}}>Booking facilitated by QORZ Platform</p></div>
            <h3 id="qorz-receipt-title">Customer Trip Receipt</h3>
            <div className="qorz-receipt-content">
              <p><b>Booking ID:</b> {receiptData.booking.booking_code}</p>
              <p><b>Service Provider:</b> {receiptData.driverName} - Independent Partner Driver</p>
              <p><b>Vehicle No:</b> {receiptData.vehicleNo}</p>
              <p><b>Trip:</b> {receiptData.booking.pickup} → {receiptData.booking.dropoff || "—"}</p>
              <p><b>Fare:</b> {money(Number(receiptData.booking.status.toLowerCase()==="completed"?(receiptData.booking.final_fare??receiptData.booking.payment_amount??receiptData.booking.booking_details?.total_fare??receiptData.booking.estimated_fare):receiptData.booking.estimated_fare)||0)}</p>
              <p><b>Payment:</b> Paid Directly to Driver - {receiptData.paymentMode}</p>
              <p style={{background:"#fff4ec",padding:14,borderRadius:12,lineHeight:1.5}}>Transport service provided by Independent Partner, not by QORZ. QORZ is only a technology platform.</p>
            </div>
            <button type="button" className="book-button full qorz-primary-action qorz-receipt-actions" onClick={saveReceiptFile}><FileText size={18}/> Download Receipt</button><button type="button" className="qorz-secondary-action qorz-receipt-actions" onClick={()=>window.print()}>Print / Save as PDF</button>
            <button type="button" className="qorz-secondary-action" onClick={()=>setReceiptData(null)}>Back to My Bookings</button>
          </section>
        </div>
      )}
    </main>
  );
}
