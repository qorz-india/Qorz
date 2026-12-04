import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

function distanceKm(a: { lat: number; lng: number }, b: { lat: number; lng: number }) {
  const rad = (value: number) => value * Math.PI / 180;
  const lat1 = rad(a.lat);
  const lat2 = rad(b.lat);
  const deltaLat = rad(b.lat - a.lat);
  const deltaLng = rad(b.lng - a.lng);
  const h = Math.sin(deltaLat / 2) ** 2 +
    Math.cos(lat1) * Math.cos(lat2) * Math.sin(deltaLng / 2) ** 2;
  return 6371 * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const body = await request.json();
    const bookingId = String(body.bookingId || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(bookingId)) {
      return NextResponse.json({ error: "Invalid booking reference." }, { status: 400 });
    }
    const { data: booking, error: readError } = await supabase.from("bookings")
      .select("id,booking_code,status,booking_details,estimated_fare,service_type,vehicle_type,scheduled_at,created_at,payment_amount")
      .eq("id", bookingId).eq("assigned_driver_id", userId).maybeSingle();
    if (readError) throw readError;
    if (!booking || booking.status !== "in_progress") {
      return NextResponse.json({ error: "Only your active trip can be completed." }, { status: 409 });
    }

    const { data: points, error: pointsError } = await supabase.from("trip_locations")
      .select("lat,lng,recorded_at")
      .eq("trip_id", bookingId)
      .order("recorded_at", { ascending: true });
    if (pointsError) throw pointsError;
    const gps = (points || []).map((point) => ({
      lat: Number(point.lat),
      lng: Number(point.lng),
      recordedAt: String(point.recorded_at || "")
    })).filter((point) =>
      Number.isFinite(point.lat) && Number.isFinite(point.lng) &&
      point.lat >= 6 && point.lat <= 38.5 && point.lng >= 68 && point.lng <= 97.5
    );
    if (gps.length < 2) {
      return NextResponse.json({
        error: "Actual-distance billing needs at least two GPS points. Keep precise location enabled and continue the trip for a few seconds."
      }, { status: 409 });
    }

    let actualKm = 0;
    for (let i = 1; i < gps.length; i++) {
      actualKm += distanceKm(gps[i - 1], gps[i]);
    }
    actualKm = Number(actualKm.toFixed(2));

    const details = (booking.booking_details || {}) as Record<string, any>;
    const estimatedKm = Number(details.distance_km ?? details.distance ?? 0);
    const vehicle = String(booking.vehicle_type || "").toLowerCase();
    const service = String(details.service || booking.service_type || "cab").toLowerCase();
    const area = String(details.area || booking.service_type || "city").toLowerCase();
    let rate = 0;
    let baseFare = Math.round(Number(booking.estimated_fare || 0));
    let estimatedFareDistance = estimatedKm;
    let billableKm = actualKm;

    if (service === "cab" && area.includes("outstation")) {
      const rates: Record<string, { rate: number; bata: number }> = {
        hatchback: { rate: 15, bata: 300 }, sedan: { rate: 16, bata: 350 },
        ertiga: { rate: 18, bata: 400 }, mpv: { rate: 18, bata: 400 },
        crysta: { rate: 25, bata: 500 }, suv: { rate: 25, bata: 500 }
      };
      const item = Object.entries(rates).find(([key]) => vehicle.includes(key))?.[1] || { rate: 16, bata: 350 };
      rate = item.rate;
      baseFare = Math.round(Number(booking.estimated_fare || 0) - estimatedKm * rate);
    } else if (service === "cab") {
      const ac = String(details.ac_preference || details.ac || "").toLowerCase() === "ac";
      const bookingDate = new Date(booking.scheduled_at || booking.created_at);
      const night = Number.isFinite(bookingDate.getTime()) &&
        (vehicle.includes("auto")
          ? bookingDate.getHours() >= 22 || bookingDate.getHours() < 5
          : bookingDate.getHours() >= 23 || bookingDate.getHours() < 5);
      if (vehicle.includes("auto")) {
        rate = night ? 27 : 18;
        baseFare = Math.round(Number(booking.estimated_fare || 0) - estimatedKm * rate);
      } else {
        const cityRates: Record<string, { min: number; day: number; ac: number }> = {
          hatchback: { min: 105, day: 18, ac: 22 },
          sedan: { min: 119, day: 20, ac: 24 },
          ertiga: { min: 159, day: 22, ac: 25 },
          mpv: { min: 159, day: 22, ac: 25 },
          crysta: { min: 179, day: 26, ac: 28 },
          suv: { min: 179, day: 26, ac: 28 }
        };
        const item = Object.entries(cityRates).find(([key]) => vehicle.includes(key))?.[1] || { min: 119, day: 20, ac: 24 };
        rate = ac ? item.ac : item.day;
        baseFare = Math.round(Number(booking.estimated_fare || 0) - estimatedKm * rate);
      }
    } else if (service === "driver" && area.includes("outstation") && String(details.trip_type || "").toLowerCase() === "one-way") {
      rate = 2;
      baseFare = 1000 - estimatedKm * rate;
    } else if (service === "rental" && area.includes("outstation")) {
      const rates: Record<string, { rate: number; bata: number }> = {
        hatchback: { rate: 12, bata: 300 }, sedan: { rate: 13, bata: 350 },
        ertiga: { rate: 16, bata: 400 }, mpv: { rate: 16, bata: 400 },
        crysta: { rate: 20, bata: 500 }, suv: { rate: 20, bata: 500 }
      };
      const item = Object.entries(rates).find(([key]) => vehicle.includes(key))?.[1] || { rate: 13, bata: 350 };
      rate = item.rate;
      const days = Math.max(1, Number(details.days || 1));
      estimatedFareDistance = Math.max(estimatedKm * 2, days * 300);
      billableKm = Math.max(actualKm, days * 300);
      baseFare = Math.round(Number(booking.estimated_fare || 0) - estimatedFareDistance * rate);
    } else if (service === "rental" && area.includes("city")) {
      rate = Number(details.rental_extra_km_charge || 0);
      billableKm = Math.max(0, actualKm - Number(details.rental_included_km || 0));
      baseFare = Math.round(Number(booking.estimated_fare || 0));
    } else {
      rate = 0;
      baseFare = Number(booking.estimated_fare || 0);
    }

    if (!Number.isFinite(baseFare)) baseFare = 0;
    const kmFare = Math.round(billableKm * rate);
    const arrived = Date.parse(String(details.driver_arrived_at || ""));
    const started = Date.parse(String(details.trip_started_at || ""));
    const waitingMinutes = Number.isFinite(arrived) && Number.isFinite(started)
      ? Math.max(0, Math.ceil((started - arrived) / 60000) - 5)
      : 0;
    const waitingCharge = Number((waitingMinutes * 1.5).toFixed(2));
    const totalFare = Number((baseFare + kmFare + waitingCharge).toFixed(2));
    const finishedAt = new Date().toISOString();
    const paymentMode = String(details.payment_mode || details.trip_payment_mode || "Cash");
    const finalDetails = {
      ...details,
      estimated_km_at_booking: estimatedKm,
      actual_travelled_km: actualKm,
      billable_km: billableKm,
      base_fare: baseFare,
      per_km_rate: rate,
      km_fare: kmFare,
      waiting_minutes: waitingMinutes,
      waiting_charge: waitingCharge,
      total_fare: totalFare,
      payment_mode: paymentMode,
      route_deviated: estimatedKm > 0 && actualKm > estimatedKm * 1.2,
      trip_finished_at: finishedAt,
      gps_points_count: gps.length
    };

    const { data, error } = await supabase.from("bookings")
      .update({
        status: "completed",
        payment_amount: totalFare,
        payment_method: paymentMode,
        payment_status: "pending",
        booking_details: finalDetails
      })
      .eq("id", bookingId).eq("assigned_driver_id", userId).eq("status", "in_progress")
      .select("id,booking_code,status,booking_details,estimated_fare,payment_amount,payment_method,payment_status")
      .maybeSingle();
    if (error) throw error;
    if (!data) return NextResponse.json({ error: "The trip status changed. Refresh and try again." }, { status: 409 });

    await supabase.from("driver_profiles").update({ is_online: true, last_seen_at: finishedAt }).eq("user_id", userId);
    return NextResponse.json({
      booking: data,
      fareSummary: {
        estimatedKm,
        actualKm,
        billableKm: Number(billableKm.toFixed(2)),
        baseFare,
        perKmRate: rate,
        kmFare,
        waitingMinutes,
        waitingCharge,
        totalFare,
        paymentMode,
        routeDeviated: finalDetails.route_deviated,
        gpsPoints: gps.length
      }
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not complete this trip.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
