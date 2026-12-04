import { NextRequest, NextResponse } from "next/server";
import { requireNativeCustomer } from "@/lib/native-customer-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const VEHICLES = ["Auto", "Hatchback", "Sedan", "Ertiga", "Crysta"];

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativeCustomer(request);
    const body = await request.json();
    const pickup = String(body.pickup || "").trim();
    const dropoff = String(body.dropoff || "").trim();
    const vehicleType = String(body.vehicleType || "");
    const estimatedFare = Number(body.estimatedFare);
    const distanceKm = Number(body.distanceKm);
    const pickupLat = Number(body.pickupLat);
    const pickupLng = Number(body.pickupLng);
    const dropLat = Number(body.dropLat);
    const dropLng = Number(body.dropLng);
    const area = String(body.area || "");
    const ac = body.ac === "AC" ? "AC" : "Non-AC";

    if (pickup.length < 2 || dropoff.length < 2) return NextResponse.json({ error: "Select both pickup and drop locations." }, { status: 400 });
    if (!VEHICLES.includes(vehicleType)) return NextResponse.json({ error: "Select a supported YREL vehicle." }, { status: 400 });
    if (!Number.isFinite(estimatedFare) || estimatedFare <= 0 || estimatedFare > 1000000) return NextResponse.json({ error: "The estimated fare is invalid." }, { status: 400 });
    if (!Number.isFinite(distanceKm) || distanceKm <= 0 || distanceKm > 2000) return NextResponse.json({ error: "The driving distance is invalid. Recalculate the route." }, { status: 400 });
    const inIndia = (lat: number, lng: number) => Number.isFinite(lat) && Number.isFinite(lng) && lat >= 6 && lat <= 38.5 && lng >= 68 && lng <= 97.5;
    if (!inIndia(pickupLat, pickupLng) || !inIndia(dropLat, dropLng)) return NextResponse.json({ error: "YREL currently supports pickup and drop locations within India." }, { status: 400 });
    if (!["city", "outstation"].includes(area)) return NextResponse.json({ error: "Could not determine City or Outstation route." }, { status: 400 });

    const { data: active, error: activeError } = await supabase
      .from("bookings").select("id,status")
      .eq("user_id", userId)
      .in("status", ["requested", "searching", "accepted", "assigned", "driver_assigned", "driver_arrived", "in_progress"])
      .limit(1).maybeSingle();
    if (activeError) throw activeError;
    if (active) return NextResponse.json({ error: "You already have an active booking. Complete or cancel it before booking another cab." }, { status: 409 });

    const details = {
      service: "cab",
      area,
      booking_schedule: "now",
      trip_type: "one-way",
      ac_preference: ac,
      distance_km: Number(distanceKm.toFixed(2)),
      estimated_km_at_booking: Number(distanceKm.toFixed(2)),
      eta_minutes: Math.max(1, Math.round(Number(body.etaMinutes) || 1)),
      pickup_lat: pickupLat,
      pickup_lng: pickupLng,
      drop_lat: dropLat,
      drop_lng: dropLng,
      search_started_at: new Date().toISOString()
    };
    const { data: booking, error: insertError } = await supabase.from("bookings").insert({
      user_id: userId,
      service_type: area === "city" ? "cab_city" : "cab_outstation",
      vehicle_type: vehicleType,
      pickup,
      dropoff,
      scheduled_at: null,
      estimated_fare: Math.round(estimatedFare),
      status: "requested",
      booking_details: details
    }).select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,assigned_driver_id,booking_details,payment_amount,payment_method,payment_status").single();
    if (insertError) throw insertError;

    const { error: dispatchError } = await supabase.functions.invoke("notify-partner-booking", { body: { booking_id: booking.id } });
    return NextResponse.json({
      booking,
      dispatchWarning: dispatchError ? "Booking created, but Partner push dispatch could not be confirmed." : null
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not create your YREL booking.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
