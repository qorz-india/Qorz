import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
import { calculateQorzFinalFare, DEFAULT_QORZ_FARE_CARD, type QorzFareCard } from "@/lib/qorz-fares";

export const runtime = "nodejs";

type GpsPoint = { lat: number; lng: number; recorded_at: string };

function distanceKm(a: GpsPoint, b: GpsPoint) {
  const rad = (value: number) => value * Math.PI / 180;
  const dLat = rad(b.lat - a.lat);
  const dLng = rad(b.lng - a.lng);
  const lat1 = rad(a.lat), lat2 = rad(b.lat);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) ** 2;
  return 6371 * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) throw new Error("Trip completion service is not configured.");

    const anon = createClient(url, anonKey, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: auth, error: authError } = await anon.auth.getUser(token);
    if (authError || !auth.user) return NextResponse.json({ error: "Hero session is invalid. Please sign in again." }, { status: 401 });

    const body = await request.json();
    const bookingId = String(body.bookingId || "");
    if (!/^[0-9a-f-]{36}$/i.test(bookingId)) return NextResponse.json({ error: "Invalid booking ID." }, { status: 400 });

    const db = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: profile, error: profileError } = await db.from("driver_profiles")
      .select("approval_status,is_blocked,is_active")
      .eq("user_id", auth.user.id)
      .maybeSingle();
    if (profileError) throw profileError;
    if (!profile || profile.approval_status !== "approved" || profile.is_blocked || profile.is_active === false) {
      return NextResponse.json({ error: "Only an active, approved Hero can complete this trip." }, { status: 403 });
    }

    const { data: booking, error: bookingError } = await db.from("bookings")
      .select("id,booking_code,assigned_driver_id,status,estimated_fare,service_type,vehicle_type,booking_details,scheduled_at,created_at,pickup,dropoff")
      .eq("id", bookingId)
      .eq("assigned_driver_id", auth.user.id)
      .maybeSingle();
    if (bookingError) throw bookingError;
    if (!booking) return NextResponse.json({ error: "This booking is not assigned to your Hero account." }, { status: 404 });
    if (booking.status !== "in_progress") return NextResponse.json({ error: "Only an active trip can be completed. Refresh your trip list and try again." }, { status: 409 });

    const { data: points, error: pointsError } = await db.from("trip_locations")
      .select("lat,lng,recorded_at")
      .eq("trip_id", bookingId)
      .eq("driver_user_id", auth.user.id)
      .order("recorded_at", { ascending: true })
      .limit(10000);
    if (pointsError) throw pointsError;
    const gps = (points || []).map((point: any) => ({
      lat: Number(point.lat), lng: Number(point.lng), recorded_at: String(point.recorded_at || ""),
    })).filter((point: GpsPoint) =>
      Number.isFinite(point.lat) && Number.isFinite(point.lng) &&
      point.lat >= -90 && point.lat <= 90 && point.lng >= -180 && point.lng <= 180 &&
      Number.isFinite(Date.parse(point.recorded_at))
    );
    if (gps.length < 2) return NextResponse.json({ error: "At least two valid GPS points are required to calculate actual trip distance. Keep location enabled and try again." }, { status: 400 });

    let actualKm = 0;
    for (let index = 1; index < gps.length; index++) actualKm += distanceKm(gps[index - 1], gps[index]);
    actualKm = Number(actualKm.toFixed(2));
    if (!Number.isFinite(actualKm) || actualKm <= 0) return NextResponse.json({ error: "GPS distance could not be calculated. Please continue the trip tracking and retry." }, { status: 400 });

    const details = (booking.booking_details || {}) as Record<string, unknown>;
    const { data: fareRow, error: fareError } = await db.from("yrel_business_settings")
      .select("value,updated_at").eq("key", "fare_card").maybeSingle();
    if (fareError) throw fareError;
    const fareCard = (details.fare_card_snapshot && typeof details.fare_card_snapshot === "object"
      ? details.fare_card_snapshot
      : fareRow?.value || DEFAULT_QORZ_FARE_CARD) as QorzFareCard;

    const finishedAt = new Date().toISOString();
    const serviceLabel = String(details.service || booking.service_type || "cab").toLowerCase();
    const service = serviceLabel.includes("driver") ? "driver" : serviceLabel.includes("rental") ? "rental" : "cab";
    const area = String(details.area || booking.service_type || "city").toLowerCase();
    const estimatedKm = Number(details.distance_km ?? details.distance ?? 0);
    const fareBreakdown = calculateQorzFinalFare({
      service,
      area,
      vehicle: String(booking.vehicle_type || ""),
      tripType: String(details.trip_type || "round-trip"),
      estimatedFare: Number(booking.estimated_fare || 0),
      estimatedKm,
      actualKm,
      days: Number(details.days || 1),
      details,
      startedAt: typeof details.trip_started_at === "string" ? details.trip_started_at : null,
      finishedAt,
      arrivedAt: typeof details.driver_arrived_at === "string" ? details.driver_arrived_at : null,
      scheduledAt: booking.scheduled_at,
      createdAt: booking.created_at,
    }, fareCard);

    const deviated = estimatedKm > 0 && actualKm > estimatedKm * 1.2;
    const finalDetails = {
      ...details,
      estimated_km_at_booking: estimatedKm,
      actual_travelled_km: actualKm,
      billable_km: fareBreakdown.billableKm,
      base_fare: fareBreakdown.baseFare,
      per_km_rate: fareBreakdown.perKmRate,
      km_fare: fareBreakdown.kmFare,
      extra_hours: fareBreakdown.extraHours,
      extra_hour_rate: fareBreakdown.extraHourRate,
      extra_hour_charge: fareBreakdown.extraHourFare,
      duration_hours: fareBreakdown.durationHours,
      billed_hours: fareBreakdown.billedHours,
      waiting_minutes: fareBreakdown.waitingMinutes,
      waiting_per_minute: fareBreakdown.waitingRate,
      waiting_charge: fareBreakdown.waitingFare,
      total_fare: fareBreakdown.totalFare,
      fare_card_snapshot: fareCard,
      fare_card_version: details.fare_card_version || fareRow?.updated_at || "default",
      payment_mode: details.payment_mode || "Cash",
      route_deviated: deviated,
      trip_finished_at: finishedAt,
      gps_points_count: gps.length,
    };

    const { data: updated, error: updateError } = await db.from("bookings").update({
      status: "completed",
      payment_amount: fareBreakdown.totalFare,
      payment_method: finalDetails.payment_mode,
      payment_status: "pending",
      booking_details: finalDetails,
    }).eq("id", bookingId).eq("assigned_driver_id", auth.user.id).eq("status", "in_progress").select("*").maybeSingle();
    if (updateError) throw updateError;
    if (!updated) return NextResponse.json({ error: "This trip was already completed or changed by another request. Refresh your trip history." }, { status: 409 });

    const { error: driverUpdateError } = await db.from("driver_profiles")
      .update({ is_online: true, last_seen_at: finishedAt })
      .eq("user_id", auth.user.id);

    return NextResponse.json({ booking: updated, gps, actualKm, finalDetails, fareBreakdown, deviated, driverOnlineUpdateWarning: driverUpdateError?.message || null });
  } catch (error) {
    return NextResponse.json({ error: error instanceof Error ? error.message : "Could not complete trip." }, { status: 400 });
  }
}
