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

const safeNumber = (value: unknown, fallback = 0) => {
  const number = Number(value);
  return Number.isFinite(number) ? number : fallback;
};
const roundMoney = (value: number) => Number(Math.max(0, value).toFixed(2));
const normalize = (value: unknown) => String(value ?? "").trim().toLowerCase();
const isNightTime = (value: string | null | undefined, startHour: number) => {
  const date = value ? new Date(value) : new Date();
  if (!Number.isFinite(date.getTime())) return false;
  const hour = date.getHours();
  return hour >= startHour || hour < 5;
};
const vehicleRate = <T,>(rates: Record<string, T>, vehicle: string): T | undefined => {
  const name = normalize(vehicle).replace(/^driver\s*\(/, "").replace(/\)$/, "");
  const keys = Object.keys(rates);
  return keys.find(key => name === key.toLowerCase()) 
    ? rates[keys.find(key => name === key.toLowerCase()) as string]
    : keys.find(key => name.includes(key.toLowerCase()))
      ? rates[keys.find(key => name.includes(key.toLowerCase())) as string]
      : undefined;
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

export function calculateQorzFareQuote(input: QorzFareQuoteInput): number {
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
      const dayFare = Math.max(36, 36 + Math.max(0, distance - 2) * 18);
      return roundMoney(dayFare * (isNightTime(at, 22) ? 1.5 : 1));
    }
    const rate = vehicleRate(CITY_CAB, input.vehicle);
    if (!rate || distance <= 0) return 0;
    const perKm = ac ? rate.ac : rate.nonAc;
    const nightCharge = isNightTime(at, 23) ? 50 : 0;
    return roundMoney(Math.max(rate.min, rate.min + Math.max(0, distance - rate.includedKm) * perKm) + nightCharge);
  }

  if (input.service === "cab" && input.area === "outstation") {
    const rate = vehicleRate(OUTSTATION, input.vehicle);
    return rate && distance > 0 ? roundMoney(distance * rate.one + rate.bata) : 0;
  }

  if (input.service === "driver" && input.area === "city") {
    const base = tripType === "one-way" ? DRIVER_CITY.oneWayBase : DRIVER_CITY.roundTripBase;
    return roundMoney(base + Math.max(0, Math.ceil(hours) - DRIVER_CITY.includedHours) * DRIVER_CITY.extraHour);
  }

  if (input.service === "driver" && input.area === "outstation") {
    if (tripType === "one-way") {
      return distance > 0
        ? roundMoney(DRIVER_OUTSTATION.oneWayBase + Math.max(0, distance - DRIVER_OUTSTATION.includedKm) * DRIVER_OUTSTATION.extraKm)
        : 0;
    }
    return roundMoney(days === 1 ? DRIVER_OUTSTATION.oneDayRoundTrip : DRIVER_OUTSTATION.multiDayRate * days);
  }

  if (input.service === "rental" && input.area === "city") {
    const key = vehicle === "ertiga" ? "MPV" : vehicle === "crysta" ? "SUV" : input.vehicle;
    return roundMoney(RENTAL_CITY[key]?.fares[packageIndex] || 0);
  }

  if (input.service === "rental" && input.area === "outstation") {
    const rate = vehicleRate(OUTSTATION, input.vehicle);
    if (!rate || distance <= 0) return 0;
    return roundMoney(Math.max(distance * 2, days * 300) * rate.round + rate.bata * days);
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
  waitingFare: number;
  totalFare: number;
  durationHours: number;
  billedHours: number;
};

export function calculateQorzFinalFare(input: QorzFinalFareInput): QorzFinalFare {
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
  const durationHours = Number.isFinite(startMs) && Number.isFinite(endMs) && endMs >= startMs
    ? (endMs - startMs) / 3600000
    : 0;
  const billedHours = Math.ceil(durationHours - 1e-9);
  const arrivalMs = input.arrivedAt ? Date.parse(input.arrivedAt) : NaN;
  const waitingStartMs = startMs;
  const waitingMinutes = Number.isFinite(arrivalMs) && Number.isFinite(waitingStartMs)
    ? Math.max(0, Math.ceil((waitingStartMs - arrivalMs) / 60000) - WAITING.freeMinutes)
    : 0;
  const waitingFare = roundMoney(waitingMinutes * WAITING.perMinute);

  let baseFare = estimatedFare;
  let billableKm = actualKm;
  let perKmRate = 0;
  let kmFare = 0;
  let extraHours = 0;
  let extraHourRate = 0;
  let extraHourFare = 0;

  if (service === "cab" && area.includes("outstation")) {
    const rate = vehicleRate(OUTSTATION, input.vehicle) || OUTSTATION.Sedan;
    baseFare = rate.bata;
    perKmRate = rate.one;
    billableKm = actualKm;
  } else if (service === "cab") {
    if (vehicle.includes("auto")) {
      const night = isNightTime(input.scheduledAt || input.createdAt, 22);
      baseFare = 36 * (night ? 1.5 : 1);
      perKmRate = 18 * (night ? 1.5 : 1);
      billableKm = Math.max(0, actualKm - 2);
    } else {
      const rate = vehicleRate(CITY_CAB, input.vehicle) || CITY_CAB.Sedan;
      const night = isNightTime(input.scheduledAt || input.createdAt, 23);
      baseFare = rate.min + (night ? 50 : 0);
      perKmRate = normalize(details.ac_preference) === "ac" ? rate.ac : rate.nonAc;
      billableKm = Math.max(0, actualKm - rate.includedKm);
    }
  } else if (service === "driver" && area.includes("outstation") && tripType === "one-way") {
    baseFare = DRIVER_OUTSTATION.oneWayBase;
    perKmRate = DRIVER_OUTSTATION.extraKm;
    billableKm = Math.max(0, actualKm - DRIVER_OUTSTATION.includedKm);
  } else if (service === "driver" && area.includes("outstation")) {
    baseFare = days === 1 ? DRIVER_OUTSTATION.oneDayRoundTrip : DRIVER_OUTSTATION.multiDayRate * days;
    billableKm = 0;
  } else if (service === "driver") {
    baseFare = tripType === "one-way" ? DRIVER_CITY.oneWayBase : DRIVER_CITY.roundTripBase;
    extraHourRate = DRIVER_CITY.extraHour;
    extraHours = Math.max(0, billedHours - DRIVER_CITY.includedHours);
    extraHourFare = extraHours * extraHourRate;
    billableKm = 0;
  } else if (service === "rental" && area.includes("outstation")) {
    const rate = vehicleRate(OUTSTATION, input.vehicle) || OUTSTATION.Sedan;
    baseFare = rate.bata * days;
    perKmRate = rate.round;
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
    baseFare,
    billableKm: Number(billableKm.toFixed(2)),
    perKmRate,
    kmFare,
    extraHours,
    extraHourRate,
    extraHourFare,
    waitingMinutes,
    waitingFare,
    totalFare,
    durationHours: Number(durationHours.toFixed(2)),
    billedHours,
  };
}
