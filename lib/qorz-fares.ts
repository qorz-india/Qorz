export type QorzService = "cab" | "driver" | "rental";
export type QorzArea = "city" | "outstation";
export type QorzTripType = "one-way" | "round-trip";

export const CITY_CAB: Record<string, { min: number; includedKm: number; nonAc: number; ac: number }> = {
  Hatchback: { min: 105, includedKm: 4, nonAc: 18, ac: 22 },
  Sedan: { min: 119, includedKm: 4, nonAc: 20, ac: 24 },
  Ertiga: { min: 159, includedKm: 4, nonAc: 22, ac: 25 },
  Crysta: { min: 179, includedKm: 4, nonAc: 26, ac: 28 },
};
export const OUTSTATION: Record<string, { round: number; one: number; bata: number }> = {
  Hatchback: { round: 12, one: 15, bata: 300 },
  Sedan: { round: 13, one: 16, bata: 350 },
  Ertiga: { round: 16, one: 18, bata: 400 },
  Crysta: { round: 20, one: 25, bata: 500 },
};
export const RENTAL_CITY: Record<string, { fares: number[]; kmPerHour: number; extraKm: number; extraHour: number }> = {
  Hatchback: { fares: [1150, 2150, 3150], kmPerHour: 10, extraKm: 18, extraHour: 250 },
  Sedan: { fares: [1300, 2400, 3500], kmPerHour: 10, extraKm: 20, extraHour: 275 },
  MPV: { fares: [1650, 3050, 4450], kmPerHour: 10, extraKm: 22, extraHour: 350 },
  SUV: { fares: [1900, 3500, 5100], kmPerHour: 10, extraKm: 26, extraHour: 400 },
};
export const RENTAL_CITY_PACKAGES = [
  { hours: 4, km: 40 },
  { hours: 8, km: 80 },
  { hours: 12, km: 120 },
] as const;
export const DRIVER_CITY = { roundTripBase: 299, oneWayBase: 399, includedHours: 2, extraHour: 150 };
export const DRIVER_OUTSTATION = { oneWayBase: 1000, includedKm: 250, extraKm: 2, oneDayRoundTrip: 1300, multiDayRate: 1499 };
export const WAITING = { freeMinutes: 5, perMinute: 1.5 };

export const DEFAULT_QORZ_FARE_CARD = {
  cityAuto: { min: 36, includedKm: 2, perKm: 18, nightMultiplier: 1.5, nightStartHour: 22 },
  cityCab: CITY_CAB,
  cityCabNight: { startHour: 23, charge: 50 },
  outstationCab: OUTSTATION,
  cityRental: RENTAL_CITY,
  cityRentalPackages: RENTAL_CITY_PACKAGES,
  outstationRental: {
    Hatchback: { perKm: 12, driverAllowance: 300 },
    Sedan: { perKm: 13, driverAllowance: 350 },
    Ertiga: { perKm: 16, driverAllowance: 400 },
    MPV: { perKm: 16, driverAllowance: 400 },
    Crysta: { perKm: 20, driverAllowance: 500 },
    SUV: { perKm: 20, driverAllowance: 500 },
  },
  driverCity: DRIVER_CITY,
  driverOutstation: DRIVER_OUTSTATION,
  waiting: WAITING,
};
export type QorzFareCard = typeof DEFAULT_QORZ_FARE_CARD;

const safeNumber = (value: unknown, fallback = 0) => {
  const number = Number(value);
  return Number.isFinite(number) ? number : fallback;
};
const roundMoney = (value: number) => Number(Math.max(0, value).toFixed(2));
const normalize = (value: unknown) => String(value ?? "").trim().toLowerCase();
const isNightTime = (value: string | null | undefined, startHour: number) => {
  const date = value ? new Date(value) : new Date();
  if (!Number.isFinite(date.getTime())) return false;
  const hour = Number(new Intl.DateTimeFormat("en-IN", { timeZone: "Asia/Kolkata", hour: "2-digit", hourCycle: "h23" }).format(date));
  return hour >= startHour || hour < 5;
};
const vehicleRate = <T,>(rates: Record<string, T>, vehicle: string): T | undefined => {
  const name = normalize(vehicle).replace(/^driver\s*\(/, "").replace(/\)$/, "");
  const key = Object.keys(rates).find(item => name === item.toLowerCase())
    || Object.keys(rates).find(item => name.includes(item.toLowerCase()));
  return key ? rates[key] : undefined;
};

export type QorzFareQuoteInput = {
  service: QorzService;
  area: QorzArea;
  vehicle: string;
  distanceKm?: number | null;
  ac?: string | null;
  tripType?: QorzTripType | string | null;
  hours?: number | null;
  days?: number | null;
  packageIndex?: number | null;
  scheduledAt?: string | null;
};

export function calculateQorzFareQuote(input: QorzFareQuoteInput, card: QorzFareCard = DEFAULT_QORZ_FARE_CARD): number {
  const distance = Math.max(0, safeNumber(input.distanceKm));
  const days = Math.max(1, Math.floor(safeNumber(input.days, 1)));
  const hours = Math.max(0, safeNumber(input.hours, 2));
  const vehicle = normalize(input.vehicle);
  const tripType = normalize(input.tripType || "round-trip");
  const ac = normalize(input.ac) === "ac";
  const packageIndex = Math.min(2, Math.max(0, Math.floor(safeNumber(input.packageIndex))));
  const at = input.scheduledAt;

  if (input.service === "cab" && input.area === "city") {
    if (vehicle === "auto") {
      if (distance <= 0) return 0;
      const auto = card.cityAuto;
      const dayFare = Math.max(auto.min, auto.min + Math.max(0, distance - auto.includedKm) * auto.perKm);
      return roundMoney(dayFare * (isNightTime(at, auto.nightStartHour) ? auto.nightMultiplier : 1));
    }
    const rate = vehicleRate(card.cityCab, input.vehicle);
    if (!rate || distance <= 0) return 0;
    const perKm = ac ? rate.ac : rate.nonAc;
    const nightCharge = isNightTime(at, card.cityCabNight.startHour) ? card.cityCabNight.charge : 0;
    return roundMoney(Math.max(rate.min, rate.min + Math.max(0, distance - rate.includedKm) * perKm) + nightCharge);
  }

  if (input.service === "cab" && input.area === "outstation") {
    const rate = vehicleRate(card.outstationCab, input.vehicle);
    return rate && distance > 0 ? roundMoney(distance * rate.one + rate.bata) : 0;
  }

  if (input.service === "driver" && input.area === "city") {
    const config = card.driverCity;
    const base = tripType === "one-way" ? config.oneWayBase : config.roundTripBase;
    return roundMoney(base + Math.max(0, hours - config.includedHours) * config.extraHour);
  }

  if (input.service === "driver" && input.area === "outstation") {
    const config = card.driverOutstation;
    if (tripType === "one-way") {
      return distance > 0 ? roundMoney(config.oneWayBase + Math.max(0, distance - config.includedKm) * config.extraKm) : 0;
    }
    return roundMoney(days === 1 ? config.oneDayRoundTrip : config.multiDayRate * days);
  }

  if (input.service === "rental" && input.area === "city") {
    const key = vehicle === "ertiga" ? "MPV" : vehicle === "crysta" ? "SUV" : input.vehicle;
    return roundMoney(card.cityRental[key]?.fares[packageIndex] || 0);
  }

  if (input.service === "rental" && input.area === "outstation") {
    const rate = vehicleRate(card.outstationRental, input.vehicle);
    if (!rate || distance <= 0) return 0;
    return roundMoney(Math.max(distance * 2, days * 300) * rate.perKm + rate.driverAllowance * days);
  }
  return 0;
}

export type QorzFinalFareInput = {
  service: string;
  area: string;
  vehicle: string;
  tripType?: string | null;
  estimatedFare: number;
  estimatedKm?: number | null;
  actualKm: number;
  days?: number | null;
  details?: Record<string, unknown> | null;
  startedAt?: string | null;
  finishedAt?: string | null;
  arrivedAt?: string | null;
  scheduledAt?: string | null;
  createdAt?: string | null;
};
export type QorzFinalFare = {
  baseFare: number;
  billableKm: number;
  perKmRate: number;
  kmFare: number;
  extraHours: number;
  extraHourRate: number;
  extraHourFare: number;
  waitingMinutes: number;
  waitingRate: number;
  waitingFare: number;
  totalFare: number;
  durationHours: number;
  billedHours: number;
};

export function calculateQorzFinalFare(input: QorzFinalFareInput, card: QorzFareCard = DEFAULT_QORZ_FARE_CARD): QorzFinalFare {
  const details = input.details || {};
  const service = normalize(input.service);
  const area = normalize(input.area);
  const vehicle = normalize(input.vehicle);
  const tripType = normalize(input.tripType || details.trip_type || "round-trip");
  const days = Math.max(1, Math.floor(safeNumber(input.days ?? details.days, 1)));
  const actualKm = Math.max(0, safeNumber(input.actualKm));
  const estimatedFare = Math.max(0, safeNumber(input.estimatedFare));
  const startMs = input.startedAt ? Date.parse(input.startedAt) : NaN;
  const endMs = input.finishedAt ? Date.parse(input.finishedAt) : Date.now();
  const durationHours = Number.isFinite(startMs) && Number.isFinite(endMs) && endMs >= startMs ? (endMs - startMs) / 3600000 : 0;
  const billedHours = Math.ceil(durationHours - 1e-9);
  const arrivalMs = input.arrivedAt ? Date.parse(input.arrivedAt) : NaN;
  const waitingMinutes = Number.isFinite(arrivalMs) && Number.isFinite(startMs)
    ? Math.max(0, Math.ceil((startMs - arrivalMs) / 60000) - card.waiting.freeMinutes)
    : 0;
  const waitingFare = roundMoney(waitingMinutes * card.waiting.perMinute);

  let baseFare = estimatedFare;
  let billableKm = actualKm;
  let perKmRate = 0;
  let kmFare = 0;
  let extraHours = 0;
  let extraHourRate = 0;
  let extraHourFare = 0;

  if (service === "cab" && area.includes("outstation")) {
    const rate = vehicleRate(card.outstationCab, input.vehicle) || card.outstationCab.Sedan;
    baseFare = rate.bata;
    perKmRate = rate.one;
  } else if (service === "cab") {
    if (vehicle.includes("auto")) {
      const auto = card.cityAuto;
      const night = isNightTime(input.scheduledAt || input.createdAt, auto.nightStartHour);
      baseFare = auto.min * (night ? auto.nightMultiplier : 1);
      perKmRate = auto.perKm * (night ? auto.nightMultiplier : 1);
      billableKm = Math.max(0, actualKm - auto.includedKm);
    } else {
      const rate = vehicleRate(card.cityCab, input.vehicle) || card.cityCab.Sedan;
      const night = isNightTime(input.scheduledAt || input.createdAt, card.cityCabNight.startHour);
      baseFare = rate.min + (night ? card.cityCabNight.charge : 0);
      perKmRate = normalize(details.ac_preference) === "ac" ? rate.ac : rate.nonAc;
      billableKm = Math.max(0, actualKm - rate.includedKm);
    }
  } else if (service === "driver" && area.includes("outstation") && tripType === "one-way") {
    baseFare = card.driverOutstation.oneWayBase;
    perKmRate = card.driverOutstation.extraKm;
    billableKm = Math.max(0, actualKm - card.driverOutstation.includedKm);
  } else if (service === "driver" && area.includes("outstation")) {
    baseFare = days === 1 ? card.driverOutstation.oneDayRoundTrip : card.driverOutstation.multiDayRate * days;
    billableKm = 0;
  } else if (service === "driver") {
    baseFare = tripType === "one-way" ? card.driverCity.oneWayBase : card.driverCity.roundTripBase;
    extraHourRate = card.driverCity.extraHour;
    extraHours = Math.max(0, billedHours - card.driverCity.includedHours);
    extraHourFare = extraHours * extraHourRate;
    billableKm = 0;
  } else if (service === "rental" && area.includes("outstation")) {
    const rate = vehicleRate(card.outstationRental, input.vehicle) || card.outstationRental.Sedan;
    baseFare = rate.driverAllowance * days;
    perKmRate = rate.perKm;
    billableKm = Math.max(actualKm, days * 300);
  } else if (service === "rental") {
    baseFare = estimatedFare;
    perKmRate = Math.max(0, safeNumber(details.rental_extra_km_charge));
    billableKm = Math.max(0, actualKm - Math.max(0, safeNumber(details.rental_included_km)));
    extraHourRate = Math.max(0, safeNumber(details.rental_extra_hour_charge));
    extraHours = Math.max(0, billedHours - Math.max(0, safeNumber(details.rental_included_hours)));
    extraHourFare = extraHours * extraHourRate;
  }

  kmFare = roundMoney(billableKm * perKmRate);
  baseFare = roundMoney(baseFare);
  extraHourFare = roundMoney(extraHourFare);
  const totalFare = roundMoney(baseFare + kmFare + extraHourFare + waitingFare);
  return {
    baseFare, billableKm: Number(billableKm.toFixed(2)), perKmRate, kmFare,
    extraHours, extraHourRate, extraHourFare, waitingMinutes, waitingRate: card.waiting.perMinute, waitingFare,
    totalFare, durationHours: Number(durationHours.toFixed(2)), billedHours,
  };
}
