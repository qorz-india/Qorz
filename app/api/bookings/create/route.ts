import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
import { calculateQorzFareQuote, DEFAULT_QORZ_FARE_CARD, type QorzFareCard } from "@/lib/qorz-fares";

export const runtime = "nodejs";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Customer sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) throw new Error("Booking service is not configured.");

    const anon = createClient(url, anonKey, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: auth, error: authError } = await anon.auth.getUser(token);
    if (authError || !auth.user) return NextResponse.json({ error: "Customer session is invalid. Please sign in again." }, { status: 401 });

    const body = await request.json();
    const service = String(body.service || "");
    const area = String(body.area || "");
    const vehicle = String(body.vehicle || "");
    const serviceType = String(body.serviceType || "");
    const pickup = String(body.pickup || "").trim();
    const dropoff = String(body.dropoff || "").trim();
    const scheduledAt = body.scheduledAt ? String(body.scheduledAt) : null;
    const details = body.bookingDetails && typeof body.bookingDetails === "object" && !Array.isArray(body.bookingDetails)
      ? body.bookingDetails as Record<string, unknown>
      : null;

    if (!["cab", "driver", "rental"].includes(service) || !["city", "outstation"].includes(area) ||
        !vehicle || !serviceType || !pickup || !dropoff || !details) {
      return NextResponse.json({ error: "Booking details are incomplete. Please review pickup, drop and service." }, { status: 400 });
    }
    if (scheduledAt && !Number.isFinite(Date.parse(scheduledAt))) {
      return NextResponse.json({ error: "Scheduled pickup date and time are invalid." }, { status: 400 });
    }
    const distanceKm = Number(details.distance_km);
    const needsDistance = service === "cab" || area === "outstation";
    if (needsDistance && (!Number.isFinite(distanceKm) || distanceKm <= 0)) {
      return NextResponse.json({ error: "A valid road distance is required before booking." }, { status: 400 });
    }
    const expectedServiceType = service + "_" + area;
    if (serviceType !== expectedServiceType) {
      return NextResponse.json({ error: "Service type does not match the selected booking area." }, { status: 400 });
    }

    const db = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: customer, error: customerError } = await db.from("customers").select("id,is_blocked").eq("id", auth.user.id).maybeSingle();
    if (customerError) throw customerError;
    if (!customer) return NextResponse.json({ error: "Complete your customer profile before booking." }, { status: 403 });
    if (customer.is_blocked) return NextResponse.json({ error: "This customer account is temporarily blocked. Please contact QORZ support." }, { status: 403 });
    const activeStatuses = ["requested", "searching", "assigned", "accepted", "driver_assigned", "driver_arrived", "in_progress"];
    const { data: activeBooking, error: activeError } = await db.from("bookings").select("id,booking_code").eq("user_id", auth.user.id).eq("service_type", serviceType).in("status", activeStatuses).limit(1).maybeSingle();
    if (activeError) throw activeError;
    if (activeBooking) return NextResponse.json({ error: "You already have an active booking for this service. Complete or cancel it before creating another.", bookingCode: activeBooking.booking_code }, { status: 409 });

    const [{ data: fareRow, error: fareError }, { data: commissionRow, error: commissionError }] = await Promise.all([
      db.from("yrel_business_settings").select("value,updated_at").eq("key", "fare_card").maybeSingle(),
      db.from("yrel_business_settings").select("value,updated_at").eq("key", "commission").maybeSingle(),
    ]);
    if (fareError) throw fareError;
    if (commissionError) throw commissionError;
    const fareCard = (fareRow?.value || DEFAULT_QORZ_FARE_CARD) as QorzFareCard;
    const commissionSnapshot = commissionRow?.value || { auto: 0, cab: 5, spare_driver: 7, city_local_base: 30 };
    const quote = calculateQorzFareQuote({
      service: service as "cab" | "driver" | "rental",
      area: area as "city" | "outstation",
      vehicle,
      distanceKm,
      ac: typeof details.ac_preference === "string" ? details.ac_preference : null,
      tripType: typeof details.trip_type === "string" ? details.trip_type : "round-trip",
      hours: Number(details.hours || 2),
      days: Number(details.days || 1),
      packageIndex: Number(details.rental_package_index || 0),
      scheduledAt,
    }, fareCard);
    if (!Number.isFinite(quote) || quote <= 0) {
      return NextResponse.json({ error: "Fare could not be calculated from the active QORZ rate card." }, { status: 400 });
    }

    const now = new Date().toISOString();
    const bookingDetails = {
      ...details,
      service,
      area,
      fare_card_snapshot: fareCard,
      fare_card_version: fareRow?.updated_at || "default",
      commission_snapshot: commissionSnapshot,
      commission_version: commissionRow?.updated_at || "default",
      fare_quoted_at: now,
      server_calculated_fare: quote,
      ...(details.booking_schedule === "now" ? { search_started_at: now } : {}),
    };
    const { data: booking, error: insertError } = await db.from("bookings").insert({
      user_id: auth.user.id,
      service_type: serviceType,
      vehicle_type: vehicle,
      pickup,
      dropoff,
      scheduled_at: scheduledAt,
      estimated_fare: quote,
      status: "requested",
      booking_details: bookingDetails,
    }).select("*").single();
    if (insertError) throw insertError;
    return NextResponse.json({ booking }, { status: 201 });
  } catch (error) {
    return NextResponse.json({ error: error instanceof Error ? error.message : "Could not create booking." }, { status: 400 });
  }
}
