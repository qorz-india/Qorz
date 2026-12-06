import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";

async function clients(request: NextRequest) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
  if (!token) throw new Error("Admin sign-in required.");
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
  const anon = createClient(url, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data, error } = await anon.auth.getUser(token);
  if (error || !data.user || !["admin", "super_admin"].includes(String(data.user.app_metadata?.role || ""))) {
    throw new Error("Only authorised QORZ admins can manage business settings.");
  }
  const db = createClient(url, process.env.SUPABASE_SERVICE_ROLE_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
  return { user: data.user, db };
}

const finiteNonNegative = (value: unknown) => Number.isFinite(Number(value)) && Number(value) >= 0;
const validHour = (value: unknown) => Number.isInteger(Number(value)) && Number(value) >= 0 && Number(value) <= 23;

function validFareCard(card: any) {
  if (!card || typeof card !== "object") return false;
  const cityAuto = card.cityAuto;
  if (!cityAuto || !finiteNonNegative(cityAuto.min) || !finiteNonNegative(cityAuto.includedKm) || !finiteNonNegative(cityAuto.perKm) || !finiteNonNegative(cityAuto.nightMultiplier) || !validHour(cityAuto.nightStartHour)) return false;
  if (!card.cityCabNight || !validHour(card.cityCabNight.startHour) || !finiteNonNegative(card.cityCabNight.charge)) return false;
  if (!card.waiting || !finiteNonNegative(card.waiting.freeMinutes) || !finiteNonNegative(card.waiting.perMinute)) return false;
  const cityCabKeys = ["Hatchback", "Sedan", "Ertiga", "Crysta"];
  if (!card.cityCab || !cityCabKeys.every((key: string) => {
    const r = card.cityCab[key];
    return r && finiteNonNegative(r.min) && finiteNonNegative(r.includedKm) && finiteNonNegative(r.nonAc) && finiteNonNegative(r.ac);
  })) return false;
  if (!card.outstationCab || !cityCabKeys.every((key: string) => {
    const r = card.outstationCab[key];
    return r && finiteNonNegative(r.one) && finiteNonNegative(r.round) && finiteNonNegative(r.bata);
  })) return false;
  const rentalKeys = ["Hatchback", "Sedan", "MPV", "SUV"];
  if (!card.cityRental || !rentalKeys.every((key: string) => {
    const r = card.cityRental[key];
    return r && Array.isArray(r.fares) && r.fares.length === 3 && r.fares.every(finiteNonNegative) && finiteNonNegative(r.extraKm) && finiteNonNegative(r.extraHour);
  })) return false;
  if (!Array.isArray(card.cityRentalPackages) || card.cityRentalPackages.length !== 3 || !card.cityRentalPackages.every((p: any) => p && finiteNonNegative(p.hours) && finiteNonNegative(p.km))) return false;
  const outRentalKeys = ["Hatchback", "Sedan", "Ertiga", "MPV", "Crysta", "SUV"];
  if (!card.outstationRental || !outRentalKeys.every((key: string) => {
    const r = card.outstationRental[key];
    return r && finiteNonNegative(r.perKm) && finiteNonNegative(r.driverAllowance);
  })) return false;
  const dc = card.driverCity, dof = card.driverOutstation;
  if (!dc || !finiteNonNegative(dc.roundTripBase) || !finiteNonNegative(dc.oneWayBase) || !finiteNonNegative(dc.includedHours) || !finiteNonNegative(dc.extraHour)) return false;
  if (!dof || !finiteNonNegative(dof.oneWayBase) || !finiteNonNegative(dof.includedKm) || !finiteNonNegative(dof.extraKm) || !finiteNonNegative(dof.oneDayRoundTrip) || !finiteNonNegative(dof.multiDayRate)) return false;
  return true;
}

export async function GET(request: NextRequest) {
  try {
    const { db } = await clients(request);
    const { data, error } = await db.from("yrel_business_settings").select("key,value");
    if (error) throw error;
    const { data: logs } = await db.from("yrel_admin_audit_log").select("*").order("created_at", { ascending: false }).limit(100);
    return NextResponse.json({ settings: Object.fromEntries((data || []).map(x => [x.key, x.value])), audit: logs || [] });
  } catch (error) {
    return NextResponse.json({ error: error instanceof Error ? error.message : "Settings unavailable" }, { status: 403 });
  }
}

export async function POST(request: NextRequest) {
  try {
    const { db, user } = await clients(request);
    const body = await request.json();

    if (body.action === "save_setting") {
      const key = String(body.key || "");
      if (!["commission", "fare", "fare_card"].includes(key)) return NextResponse.json({ error: "Invalid setting." }, { status: 400 });
      const value = body.value || {};
      if (key === "commission" && (Number(value.cab) < 0 || Number(value.cab) > 5 || Number(value.auto) !== 0 || Number(value.spare_driver) < 0 || Number(value.city_local_base) < 0)) {
        return NextResponse.json({ error: "Invalid commission values. Cab maximum is 5% and Auto must remain 0%." }, { status: 400 });
      }
      if (key === "fare" && ["base_fare", "per_km", "per_minute", "waiting_free_minutes", "waiting_per_minute", "night_charge"].some(field => !finiteNonNegative(value[field]))) {
        return NextResponse.json({ error: "Fare settings must contain valid non-negative numbers." }, { status: 400 });
      }
      if (key === "fare_card" && !validFareCard(value)) {
        return NextResponse.json({ error: "Fare card is incomplete or contains invalid rates. Review all vehicle, package and charge fields." }, { status: 400 });
      }
      const { error } = await db.from("yrel_business_settings").upsert({ key, value, updated_at: new Date().toISOString(), updated_by: user.id }, { onConflict: "key" });
      if (error) throw error;
      await db.from("yrel_admin_audit_log").insert({ admin_user_id: user.id, admin_email: user.email, action: key + "_settings_updated", target_type: "business_settings", target_id: key, details: value });
      return NextResponse.json({ success: true });
    }

    if (body.action === "create_promo") {
      const code = String(body.code || "").trim().toUpperCase();
      const discount = Number(body.discount_percent), max = Number(body.max_discount);
      if (!/^[A-Z0-9_-]{3,24}$/.test(code) || !Number.isFinite(discount) || discount <= 0 || discount > 100 || !Number.isFinite(max) || max < 0) {
        return NextResponse.json({ error: "Check promo code, discount and maximum." }, { status: 400 });
      }
      const { error } = await db.from("yrel_promo_codes").insert({ code, discount_percent: discount, max_discount: max, expires_at: body.expires_at || null, usage_limit: body.usage_limit || null, created_by: user.id });
      if (error) throw error;
      await db.from("yrel_admin_audit_log").insert({ admin_user_id: user.id, admin_email: user.email, action: "promo_created", target_type: "promo", target_id: code, details: body });
      return NextResponse.json({ success: true });
    }
    return NextResponse.json({ error: "Unknown action." }, { status: 400 });
  } catch (error) {
    return NextResponse.json({ error: error instanceof Error ? error.message : "Could not save settings." }, { status: 400 });
  }
}
