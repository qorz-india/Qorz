import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

function vehicleCapacity(value: string) {
  const v = value.toLowerCase();
  if (v.includes("auto")) return 3;
  if (v.includes("hatch") || v.includes("sedan")) return 4;
  if (v.includes("ertiga") || v.includes("innova") || v.includes("suv") || v.includes("crysta")) return 6;
  return 0;
}


function seatShareRate(vehicleType: string, routeKind: string, acPreference: string, departure: Date) {
  const v = vehicleType.toLowerCase();
  if (routeKind === "outstation") {
    if (v.includes("hatch")) return 15;
    if (v.includes("sedan")) return 16;
    if (v.includes("ertiga") || v.includes("mpv")) return 18;
    if (v.includes("crysta") || v.includes("innova") || v.includes("suv")) return 25;
    return 16;
  }
  const hour = Number(new Intl.DateTimeFormat("en-GB", {
    timeZone: "Asia/Kolkata", hour: "2-digit", hourCycle: "h23"
  }).format(departure));
  const night = v.includes("auto") ? hour >= 22 || hour < 5 : hour >= 23 || hour < 5;
  if (v.includes("auto")) return night ? 27 : 18;
  if (v.includes("hatch")) return acPreference === "AC" ? 22 : 18;
  if (v.includes("sedan")) return acPreference === "AC" ? 24 : 20;
  if (v.includes("ertiga") || v.includes("mpv")) return acPreference === "AC" ? 25 : 22;
  if (v.includes("crysta") || v.includes("innova") || v.includes("suv")) return acPreference === "AC" ? 28 : 26;
  return acPreference === "AC" ? 24 : 20;
}

async function context(request: NextRequest) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) throw new Error("Partner sign-in required.");
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!url || !anon || !service) throw new Error("Seat Sharing service is not configured.");
  const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false } });
  const { data, error } = await auth.auth.getUser(token);
  if (error || !data.user) throw new Error("Session expired. Please log in again.");
  const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false } });
  const { data: profile, error: profileError } = await admin.from("driver_profiles")
    .select("user_id,driver_type,approval_status,is_active,is_blocked,vehicle_type,vehicle_number")
    .eq("user_id", data.user.id).maybeSingle();
  if (profileError) throw profileError;
  if (!profile || profile.driver_type !== "cab_driver" || profile.approval_status !== "approved" || !profile.is_active || profile.is_blocked) {
    throw new Error("Only approved, active cab Heroes can publish Seat Sharing trips.");
  }
  const capacity = vehicleCapacity(profile.vehicle_type || "");
  if (!capacity) throw new Error("Your registered vehicle is not eligible for Seat Sharing. Contact QORZ Admin.");
  return { admin, user: data.user, profile, capacity };
}

export async function GET(request: NextRequest) {
  try {
    const { admin, user } = await context(request);
    const { data, error } = await admin.from("seat_share_trips")
      .select("id,pickup,dropoff,departure_at,arrival_at,route_kind,total_seats,available_seats,fare_per_seat,status,vehicle_type_snapshot,vehicle_number_snapshot,route_city,route_options,pickup_stops,origin_lat,origin_lng,destination_lat,destination_lng,route_geometry")
      .eq("driver_user_id", user.id).order("departure_at", { ascending: false }).limit(30);
    if (error) throw error;
    return NextResponse.json({ trips: data || [] });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not load Seat Sharing trips.";
    return NextResponse.json({ error: message }, { status: message.includes("sign-in") || message.includes("Session") ? 401 : 400 });
  }
}

export async function POST(request: NextRequest) {
  try {
    const { admin, user, profile, capacity } = await context(request);
    const body = await request.json() as Record<string, unknown>;
    if (body.action === "edit") {
      const id = String(body.trip_id || "");
      const { data: existing, error: existingError } = await admin.from("seat_share_trips").select("id,departure_at,status,total_seats,available_seats").eq("id", id).eq("driver_user_id", user.id).maybeSingle();
      if (existingError) throw existingError;
      if (!existing || existing.status !== "published") return NextResponse.json({ error: "Only your published announcements can be edited." }, { status: 404 });
      const deadline = new Date(existing.departure_at).getTime() - 2 * 60 * 60 * 1000;
      if (!Number.isFinite(deadline) || Date.now() >= deadline) return NextResponse.json({ error: "Announcements can only be edited until 2 hours before departure." }, { status: 409 });
      const pickup = String(body.pickup || "").trim(), dropoff = String(body.dropoff || "").trim();
      const routeKind = body.route_kind === "city_airport" ? "city_airport" : body.route_kind === "outstation" ? "outstation" : "";
      const departure = new Date(String(body.departure_at || "")), arrival = new Date(String(body.arrival_at || ""));
      const seats = Number(body.total_seats), fare = Number(body.fare_per_seat), distance = Number(body.route_distance_km);
      const ac = body.ac_preference === "AC" ? "AC" : "Non-AC";
      const olat = Number(body.origin_lat), olng = Number(body.origin_lng), dlat = Number(body.destination_lat), dlng = Number(body.destination_lng);
      if (!pickup || !dropoff || !routeKind) return NextResponse.json({ error: "Select valid start and destination locations." }, { status: 400 });
      if (!Number.isFinite(departure.getTime()) || departure.getTime() <= Date.now() + 2 * 60 * 60 * 1000) return NextResponse.json({ error: "Edited announcements must remain at least 2 hours before departure." }, { status: 400 });
      if (!Number.isFinite(arrival.getTime()) || arrival.getTime() <= departure.getTime()) return NextResponse.json({ error: "Arrival time must be after departure." }, { status: 400 });
      if (!Number.isInteger(seats) || seats < 1 || seats > capacity) return NextResponse.json({ error: "Choose a valid available seat count." }, { status: 400 });
      const alreadyBooked = Math.max(0, Number(existing.total_seats || 0) - Number(existing.available_seats || 0));
      if (seats < alreadyBooked) return NextResponse.json({ error: `At least ${alreadyBooked} seats are already booked. Do not reduce total seats below this number.` }, { status: 409 });
      if (!Number.isFinite(distance) || distance <= 0 || distance > 5000) return NextResponse.json({ error: "A valid route distance is required." }, { status: 400 });
      const rate = seatShareRate(profile.vehicle_type || "", routeKind, ac, departure);
      const baseFare = Math.round((distance * rate / capacity) * 100) / 100;
      if (!Number.isFinite(fare) || fare <= 0 || fare > baseFare + 50.001) return NextResponse.json({ error: "Fare increase is limited to five ₹10 steps per seat." }, { status: 400 });
      if ([body.origin_lat,body.origin_lng,body.destination_lat,body.destination_lng].some(v => v == null || v === "") || ![olat,olng,dlat,dlng].every(Number.isFinite) || Math.abs(olat) > 90 || Math.abs(dlat) > 90 || Math.abs(olng) > 180 || Math.abs(dlng) > 180) return NextResponse.json({ error: "Select both locations from map suggestions." }, { status: 400 });
      if (!Array.isArray(body.route_geometry) || body.route_geometry.length < 2 || !Array.isArray(body.route_options) || !Array.isArray(body.pickup_stops) || body.pickup_stops.length > 4) return NextResponse.json({ error: "Choose a route and add no more than four stops." }, { status: 400 });
      const { data, error } = await admin.from("seat_share_trips").update({ pickup, dropoff, departure_at: departure.toISOString(), arrival_at: arrival.toISOString(), route_kind: routeKind, total_seats: seats, available_seats: seats - alreadyBooked, fare_per_seat: Math.round(fare * 100) / 100, origin_lat: olat, origin_lng: olng, destination_lat: dlat, destination_lng: dlng, route_geometry: body.route_geometry, route_options: body.route_options, pickup_stops: body.pickup_stops, route_city: typeof body.route_city === "string" ? body.route_city.slice(0,100) : null }).eq("id", id).eq("driver_user_id", user.id).eq("status", "published").eq("total_seats", existing.total_seats).eq("available_seats", existing.available_seats).select("id,pickup,dropoff,departure_at,arrival_at,route_kind,total_seats,available_seats,fare_per_seat,status").maybeSingle();
      if (error) throw error;
      if (!data) return NextResponse.json({ error: "Seat availability changed. Refresh and retry your edit." }, { status: 409 });
      return NextResponse.json({ trip: data, success: true });
    }
    if (body.action === "cancel" || body.action === "delete") {
      const id = String(body.trip_id || "");
      const { data: existing, error: existingError } = await admin.from("seat_share_trips")
        .select("id,departure_at,status,total_seats,available_seats").eq("id", id).eq("driver_user_id", user.id).maybeSingle();
      if (existingError) throw existingError;
      if (!existing || existing.status !== "published") return NextResponse.json({ error: "This announcement is no longer active." }, { status: 404 });
      if (existing.total_seats !== existing.available_seats) return NextResponse.json({ error: "This announcement has booked seats. Contact QORZ Support so passengers can be notified before cancellation." }, { status: 409 });
      const cutoff = new Date(existing.departure_at).getTime() - 30 * 60 * 1000;
      if (!Number.isFinite(cutoff) || Date.now() >= cutoff) return NextResponse.json({ error: "Trips can only be edited or deleted until 30 minutes before departure." }, { status: 409 });
      const { data, error } = await admin.from("seat_share_trips").update({ status: "cancelled" })
        .eq("id", id).eq("driver_user_id", user.id).eq("status", "published").eq("total_seats", existing.total_seats).eq("available_seats", existing.available_seats).select("id").maybeSingle();
      if (error) throw error;
      if (!data) return NextResponse.json({ error: "Trip could not be deleted. It may already be booked or inactive." }, { status: 409 });
      return NextResponse.json({ success: true, deleted: true });
    }

    const pickup = String(body.pickup || "").trim();
    const dropoff = String(body.dropoff || "").trim();
    const routeKind = body.route_kind === "city_airport" ? "city_airport" : body.route_kind === "outstation" ? "outstation" : "";
    const departure = new Date(String(body.departure_at || ""));
    const arrival = new Date(String(body.arrival_at || ""));
    const seats = Number(body.total_seats);
    const fare = Number(body.fare_per_seat);
    const routeDistanceKm = Number(body.route_distance_km);
    const acPreference = body.ac_preference === "AC" ? "AC" : "Non-AC";
    const originLat = Number(body.origin_lat), originLng = Number(body.origin_lng);
    const destLat = Number(body.destination_lat), destLng = Number(body.destination_lng);
    const route = body.route_geometry;
    const options = body.route_options;
    const stops = body.pickup_stops;
    if (!pickup || !dropoff || !routeKind) return NextResponse.json({ error: "Select a valid trip type, start and destination." }, { status: 400 });
    if (!Number.isFinite(departure.getTime()) || departure.getTime() <= Date.now()) return NextResponse.json({ error: "Departure must be in the future." }, { status: 400 });
    if (!Number.isFinite(arrival.getTime()) || arrival.getTime() <= departure.getTime()) return NextResponse.json({ error: "Arrival time must be after departure." }, { status: 400 });
    if (!Number.isInteger(seats) || seats < 1 || seats > capacity) return NextResponse.json({ error: `Your registered ${profile.vehicle_type} supports up to ${capacity} passenger seats.` }, { status: 400 });
    if (!Number.isFinite(routeDistanceKm) || routeDistanceKm <= 0 || routeDistanceKm > 5000) return NextResponse.json({ error: "A valid selected route distance is required." }, { status: 400 });
    const perKmRate = seatShareRate(profile.vehicle_type || "", routeKind, acPreference, departure);
    const baseFarePerSeat = Math.round((routeDistanceKm * perKmRate / capacity) * 100) / 100;
    if (!Number.isFinite(fare) || fare <= 0 || fare > baseFarePerSeat + 50.001) return NextResponse.json({ error: "Fare must be above zero and can be increased by a maximum of five ₹10 steps per seat." }, { status: 400 });
    if ([body.origin_lat,body.origin_lng,body.destination_lat,body.destination_lng].some(v => v == null || v === "") || ![originLat,originLng,destLat,destLng].every(Number.isFinite) || Math.abs(originLat) > 90 || Math.abs(destLat) > 90 || Math.abs(originLng) > 180 || Math.abs(destLng) > 180) return NextResponse.json({ error: "Select both route locations from map suggestions." }, { status: 400 });
    if (!Array.isArray(route) || route.length < 2 || !Array.isArray(options) || !Array.isArray(stops) || stops.length > 4) return NextResponse.json({ error: "Choose a suggested route and add valid pickup stops." }, { status: 400 });

    const { data, error } = await admin.from("seat_share_trips").insert({
      driver_user_id: user.id, pickup, dropoff, departure_at: departure.toISOString(), arrival_at: arrival.toISOString(),
      route_kind: routeKind, total_seats: seats, available_seats: seats, fare_per_seat: Math.round(fare * 100) / 100, status: "published",
      origin_lat: originLat, origin_lng: originLng, destination_lat: destLat, destination_lng: destLng,
      vehicle_type_snapshot: profile.vehicle_type, vehicle_number_snapshot: profile.vehicle_number,
      route_geometry: route, route_options: options, pickup_stops: stops,
      route_city: typeof body.route_city === "string" ? body.route_city.slice(0,100) : null
    }).select("id,pickup,dropoff,departure_at,arrival_at,route_kind,total_seats,available_seats,fare_per_seat,status").single();
    if (error) throw error;
    return NextResponse.json({ trip: data }, { status: 201 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not publish this trip.";
    console.error("QORZ Seat Sharing publish error", message);
    return NextResponse.json({ error: message }, { status: message.includes("sign-in") || message.includes("Session") ? 401 : 400 });
  }
}
