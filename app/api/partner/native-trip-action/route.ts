import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });
    const { booking_id, action, otp, latitude, longitude } = await request.json();
    if (typeof booking_id !== "string" || !booking_id) return NextResponse.json({ error: "Booking ID is required." }, { status: 400 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
    const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!;
    const service = process.env.SUPABASE_SERVICE_ROLE_KEY!;
    if (!url || !anon || !service) return NextResponse.json({ error: "Trip service is not configured." }, { status: 503 });
    const auth = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false }, global: { headers: { Authorization: `Bearer ${token}` } } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    if (authError || !authData.user) return NextResponse.json({ error: "Session expired. Please sign in again." }, { status: 401 });
    const userId = authData.user.id;
    const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: booking, error: bookingError } = await admin.from("bookings").select("*").eq("id", booking_id).eq("assigned_driver_id", userId).maybeSingle();
    if (bookingError) throw bookingError;
    if (!booking) return NextResponse.json({ error: "This booking is not assigned to your Hero account." }, { status: 404 });

    if (action === "arrived") {
      if (booking.status !== "accepted") return NextResponse.json({ error: "Only an accepted trip can be marked arrived." }, { status: 409 });
      const { data, error } = await auth.rpc("qorz_partner_mark_arrived", { p_booking_id: booking_id });
      if (error) throw error;
      return NextResponse.json({ ok: true, booking: Array.isArray(data) ? data[0] : data });
    }
    if (action === "start") {
      if (booking.status !== "driver_arrived") return NextResponse.json({ error: "Mark arrival before starting the trip." }, { status: 409 });
      if (typeof otp !== "string" || !/^\d{4}$/.test(otp)) return NextResponse.json({ error: "Enter the customer's 4-digit OTP." }, { status: 400 });
      const { data, error } = await auth.rpc("qorz_partner_start_trip", { p_booking_id: booking_id, p_otp: otp });
      if (error) {
        const message = String(error.message || "");
        if (/locked|too many attempts/i.test(message)) return NextResponse.json({ error: "OTP is locked. Please contact QORZ Support.", code: "OTP_LOCKED" }, { status: 429 });
        if (/incorrect|invalid otp|wrong otp/i.test(message)) return NextResponse.json({ error: "Wrong OTP. Please check and enter again.", code: "OTP_INVALID" }, { status: 409 });
        if (/expired/i.test(message)) return NextResponse.json({ error: "OTP expired. Please ask the customer for a new OTP.", code: "OTP_EXPIRED" }, { status: 409 });
        throw error;
      }
      const startedBooking = Array.isArray(data) ? data[0] : data;
      if (!startedBooking || startedBooking.status !== "in_progress") {
        return NextResponse.json({ error: "Unable to verify OTP. Please refresh the booking and try again." }, { status: 409 });
      }
      return NextResponse.json({ ok: true, booking: startedBooking });
    }
    if (action === "location") {
      if (booking.status !== "in_progress") return NextResponse.json({ error: "GPS tracking is available only during an active trip." }, { status: 409 });
      const lat = Number(latitude), lng = Number(longitude);
      if (latitude == null || longitude == null || typeof latitude !== "number" || typeof longitude !== "number" || !Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) return NextResponse.json({ error: "A valid GPS position is required." }, { status: 400 });
      const { error } = await admin.from("trip_locations").insert({ trip_id: booking_id, driver_user_id: userId, lat, lng, recorded_at: new Date().toISOString(), timestamp: new Date().toISOString() });
      if (error) throw error;
      return NextResponse.json({ ok: true });
    }
    if (action === "complete") {
      if (booking.status !== "in_progress") return NextResponse.json({ error: "Only an in-progress trip can be completed." }, { status: 409 });
      const { data: points, error: pointsError } = await admin.from("trip_locations").select("lat,lng,recorded_at").eq("trip_id", booking_id).eq("driver_user_id", userId).order("recorded_at", { ascending: true });
      if (pointsError) throw pointsError;
      const gps = points || [];
      const d = (booking.booking_details && typeof booking.booking_details === "object" ? booking.booking_details : {}) as Record<string, any>;
      const estimatedKm = Number(d.distance_km ?? d.distance ?? 0);
      // GPS traces are preferred, but a missing/short trace must not trap a Hero
      // on the completion screen. Use the booking's quoted distance as a clearly
      // recorded fallback; never invent a zero-distance fare.
      if (gps.length < 2 && (!Number.isFinite(estimatedKm) || estimatedKm <= 0)) {
        return NextResponse.json({ error: "Trip GPS was not recorded and the booking has no valid estimated distance. Please contact QORZ Support to complete this trip safely." }, { status: 409 });
      }
      const rad = (n: number) => n * Math.PI / 180;
      const distance = (a: any, b: any) => {
        const dLat = rad(Number(b.lat) - Number(a.lat)), dLng = rad(Number(b.lng) - Number(a.lng));
        const x = Math.sin(dLat / 2) ** 2 + Math.cos(rad(Number(a.lat))) * Math.cos(rad(Number(b.lat))) * Math.sin(dLng / 2) ** 2;
        return 6371 * 2 * Math.atan2(Math.sqrt(x), Math.sqrt(1 - x));
      };
      let actualKm = 0;
      for (let i = 1; i < gps.length; i++) actualKm += distance(gps[i - 1], gps[i]);
      const distanceSource = gps.length >= 2 ? "gps" : "booking_estimate_fallback";
      actualKm = Number((gps.length >= 2 ? actualKm : estimatedKm).toFixed(2));
      const vehicle = String(booking.vehicle_type || "").toLowerCase();
      const serviceName = String(d.service || booking.service_type || "cab").toLowerCase();
      const area = String(d.area || booking.service_type || "city").toLowerCase();
      let rate = 0, baseFare = Math.round(Number(booking.estimated_fare || 0)), billableKm = actualKm;
      if (serviceName === "cab" && area.includes("outstation")) {
        const rates: Record<string, number> = { hatchback: 15, sedan: 16, ertiga: 18, mpv: 18, crysta: 25, suv: 25 };
        rate = Object.entries(rates).find(([k]) => vehicle.includes(k))?.[1] || 16;
        baseFare = Math.round(Number(booking.estimated_fare || 0) - estimatedKm * rate);
      } else if (serviceName === "cab") {
        const ac = String(d.ac_preference || "").toLowerCase() === "ac";
        const when = new Date(booking.scheduled_at || booking.created_at);
        const hour = Number.isFinite(when.getTime())
          ? Number(new Intl.DateTimeFormat("en-GB", { timeZone: "Asia/Kolkata", hour: "2-digit", hourCycle: "h23" }).format(when))
          : 12;
        const night = vehicle.includes("auto") ? (hour >= 22 || hour < 5) : (hour >= 23 || hour < 5);
        if (vehicle.includes("auto")) {
          // Auto has its separately approved first-2-km minimum fare.
          rate = night ? 27 : 18;
          baseFare = 36;
          billableKm = Math.max(0, actualKm - 2);
        } else {
          const table: Record<string, { min: number; day: number; ac: number }> = {
            hatchback: { min: 105, day: 18, ac: 22 },
            sedan: { min: 119, day: 20, ac: 24 },
            ertiga: { min: 159, day: 22, ac: 25 },
            mpv: { min: 159, day: 22, ac: 25 },
            crysta: { min: 179, day: 26, ac: 28 },
            suv: { min: 179, day: 26, ac: 28 }
          };
          const item = Object.entries(table).find(([k]) => vehicle.includes(k))?.[1] || { min: 119, day: 20, ac: 24 };
          rate = ac ? item.ac : item.day;
          // Category minimum covers the first 4 km. Only distance beyond 4 km is extra.
          baseFare = item.min;
          billableKm = Math.max(0, actualKm - 4);
        }
        // Apply the approved city-cab night charge separately from distance billing.
        if (night && !vehicle.includes("auto")) baseFare += 50;
      } else if (serviceName === "driver" && area.includes("outstation") && String(d.trip_type || "").toLowerCase() === "one-way") {
        rate = 2; baseFare = 1000 - estimatedKm * rate;
      } else if (serviceName === "rental" && area.includes("outstation")) {
        const rates: Record<string, number> = { hatchback: 12, sedan: 13, ertiga: 16, mpv: 16, crysta: 20, suv: 20 };
        rate = Object.entries(rates).find(([k]) => vehicle.includes(k))?.[1] || 13;
        const included = Math.max(estimatedKm * 2, Number(d.days || 1) * 300);
        billableKm = Math.max(actualKm, Number(d.days || 1) * 300);
        baseFare = Math.round(Number(booking.estimated_fare || 0) - included * rate);
      } else if (serviceName === "rental" && area.includes("city")) {
        rate = Number(d.rental_extra_km_charge || 0);
        billableKm = Math.max(0, actualKm - Number(d.rental_included_km || 0));
      }
      if (!Number.isFinite(baseFare)) baseFare = 0;
      const kmFare = Math.round(billableKm * rate);
      const arrived = Date.parse(String(d.driver_arrived_at || ""));
      const started = Date.parse(String(d.trip_started_at || ""));
      const waitingMinutes = Number.isFinite(arrived) && Number.isFinite(started) ? Math.max(0, Math.ceil((started - arrived) / 60000) - 5) : 0;
      const waitingCharge = Number((waitingMinutes * 1.5).toFixed(2));
      const totalFare = Math.floor(baseFare + kmFare + waitingCharge + 0.5);
      const finishedAt = new Date().toISOString();
      const tripStartedAt = Date.parse(String(d.trip_started_at || ""));
      const travelDurationMinutes = Number.isFinite(tripStartedAt) ? Math.max(0, Math.round((Date.parse(finishedAt) - tripStartedAt) / 60000)) : 0;
      const details = { ...d, estimated_km_at_booking: estimatedKm, actual_travelled_km: actualKm, distance_source: distanceSource, billable_km: billableKm, base_fare: baseFare, per_km_rate: rate, km_fare: kmFare, waiting_minutes: waitingMinutes, waiting_charge: waitingCharge, total_fare: totalFare, payment_mode: d.payment_mode || "Cash", route_deviated: estimatedKm > 0 && actualKm > estimatedKm * 1.2, trip_finished_at: finishedAt, gps_points_count: gps.length, travel_duration_minutes: travelDurationMinutes };
      const { data: updated, error: updateError } = await admin.from("bookings").update({ status: "completed", payment_amount: totalFare, payment_method: details.payment_mode, payment_status: "pending", booking_details: details }).eq("id", booking_id).eq("assigned_driver_id", userId).eq("status", "in_progress").select("*").maybeSingle();
      if (updateError) throw updateError;
      if (!updated) return NextResponse.json({ error: "Trip status changed before completion. Refresh and try again." }, { status: 409 });
      if (details.route_deviated) await admin.rpc("qorz_report_route_deviation", { p_booking_id: booking_id, p_actual_km: actualKm, p_estimated_km: estimatedKm });
      return NextResponse.json({ ok: true, booking: updated, bill: { actualKm, estimatedKm, baseFare, billableKm, rate, perKmRate: rate, kmFare, waitingMinutes, waitingCharge, totalFare, paymentMode: details.payment_mode, routeDeviated: details.route_deviated, travelDurationMinutes, pickupLocation: booking.pickup || d.pickup || d.pickup_address || "", dropLocation: booking.drop || d.drop || d.drop_address || "" } });
    }
    if (action === "cash_collected") {
      if (booking.status !== "completed") {
        return NextResponse.json({ error: "Cash can be collected only after trip completion." }, { status: 409 });
      }
      if (booking.payment_status === "paid") {
        return NextResponse.json({ ok: true, alreadyCollected: true, booking: { id: booking.id, status: booking.status, payment_status: "paid" } }, { headers: { "Cache-Control": "no-store" } });
      }
      if (booking.payment_status !== "pending") {
        return NextResponse.json({ error: "This trip is not awaiting cash collection." }, { status: 409 });
      }
      const method = String(booking.payment_method || booking.booking_details?.payment_mode || "Cash").toLowerCase();
      if (!method.includes("cash") && !method.includes("upi")) {
        return NextResponse.json({ error: "This trip is not configured for cash or UPI collection by Hero." }, { status: 409 });
      }
      const collectedAt = new Date().toISOString();
      const details = {
        ...(booking.booking_details && typeof booking.booking_details === "object" ? booking.booking_details : {}),
        cash_collected_at: collectedAt,
        cash_collected_by_hero: true
      };
      const { data: updated, error: updateError } = await admin.from("bookings")
        .update({ payment_status: "paid", payment_updated_at: collectedAt, booking_details: details })
        .eq("id", booking_id).eq("assigned_driver_id", userId).eq("status", "completed").eq("payment_status", "pending")
        .select("id,status,payment_status,payment_amount").maybeSingle();
      if (updateError) throw updateError;
      if (updated) {
        return NextResponse.json({ ok: true, booking: updated }, { headers: { "Cache-Control": "no-store" } });
      }
      const { data: latest, error: latestError } = await admin.from("bookings")
        .select("id,status,payment_status,payment_amount")
        .eq("id", booking_id).eq("assigned_driver_id", userId).maybeSingle();
      if (latestError) throw latestError;
      if (latest?.status === "completed" && latest?.payment_status === "paid") {
        return NextResponse.json({ ok: true, alreadyCollected: true, booking: latest }, { headers: { "Cache-Control": "no-store" } });
      }
      return NextResponse.json({ error: "Cash collection could not be confirmed. Refresh and try again." }, { status: 409 });
    }
    if (action === "cash_collected" || action === "upi_collected") {
      if (booking.status !== "completed") return NextResponse.json({ error: "Only a completed trip can be marked paid." }, { status: 409 });
      const details = (booking.booking_details && typeof booking.booking_details === "object" ? booking.booking_details : {}) as Record<string, any>;
      const paymentMode = String(booking.payment_method || details.payment_mode || "Cash").trim().toLowerCase();
      const isUpi = paymentMode.includes("upi");
      if ((action === "upi_collected") !== isUpi) {
        return NextResponse.json({ error: isUpi ? "This booking requires UPI payment confirmation." : "This booking requires cash collection confirmation." }, { status: 409 });
      }
      if (String(booking.payment_status || "").toLowerCase() === "paid") {
        return NextResponse.json({ ok: true, alreadyPaid: true, payment_status: "paid", booking });
      }
      const confirmedAt = new Date().toISOString();
      const note = isUpi ? "UPI payment received and confirmed by assigned Hero" : "Cash collected and confirmed by assigned Hero";
      const { data: paidBooking, error: paymentError } = await admin.from("bookings").update({
        payment_status: "paid", payment_updated_at: confirmedAt, payment_notes: note
      }).eq("id", booking_id).eq("assigned_driver_id", userId).eq("status", "completed")
        .eq("payment_status", "pending").select("*").maybeSingle();
      if (paymentError) throw paymentError;
      if (paidBooking) return NextResponse.json({ ok: true, payment_status: "paid", booking: paidBooking });
      const { data: currentBooking, error: currentError } = await admin.from("bookings")
        .select("id,payment_status").eq("id", booking_id).eq("assigned_driver_id", userId).maybeSingle();
      if (currentError) throw currentError;
      if (String(currentBooking?.payment_status || "").toLowerCase() === "paid") {
        return NextResponse.json({ ok: true, alreadyPaid: true, payment_status: "paid" });
      }
      return NextResponse.json({ error: "Payment status changed. Refresh the trip bill and try again." }, { status: 409 });
    }
    if (action === "cancel") {
      if (!["accepted", "driver_arrived", "in_progress"].includes(String(booking.status))) return NextResponse.json({ error: "This booking can no longer be cancelled by Hero." }, { status: 409 });
      const finishedAt = new Date().toISOString();
      const details = { ...(booking.booking_details || {}), cancellation_reason: "Cancelled by Hero", cancelled_by: "hero", trip_finished_at: finishedAt };
      const { data: cancelled, error } = await admin.from("bookings").update({ status: "cancelled", booking_details: details }).eq("id", booking_id).eq("assigned_driver_id", userId).eq("status", booking.status).select("id,status").maybeSingle();
      if (error) throw error;
      if (!cancelled) return NextResponse.json({ error: "Booking changed before cancellation. Refresh and try again." }, { status: 409 });
      await admin.from("driver_profiles").update({ is_online: true, last_seen_at: finishedAt }).eq("user_id", userId);
      return NextResponse.json({ ok: true, booking: cancelled });
    }
    return NextResponse.json({ error: "Unsupported trip action." }, { status: 400 });
  } catch (error) {
    const detail = error && typeof error === "object"
      ? error as { message?: unknown; code?: unknown; details?: unknown; hint?: unknown }
      : null;
    const message = error instanceof Error
      ? error.message
      : (typeof detail?.message === "string" ? detail.message : "Could not process trip action.");
    console.error("QORZ native trip action error", {
      message,
      code: detail?.code ?? null,
      details: detail?.details ?? null,
      hint: detail?.hint ?? null
    });
    return NextResponse.json({
      error: message,
      code: typeof detail?.code === "string" ? detail.code : undefined,
      details: typeof detail?.details === "string" ? detail.details : undefined
    }, { status: 500 });
  }
}
