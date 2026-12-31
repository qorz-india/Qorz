import { NextRequest, NextResponse } from "next/server";
import { createHmac, timingSafeEqual } from "node:crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";
const noStore = { "Cache-Control": "no-store, private" };

function secret() {
  return process.env.SUPABASE_SERVICE_ROLE_KEY || "";
}
function sign(value: string) {
  return createHmac("sha256", secret()).update(value).digest("base64url");
}
function validToken(token: string) {
  const parts = token.split(".");
  if (parts.length !== 3 || !secret()) return null;
  const [bookingId, expires, signature] = parts;
  if (!/^[0-9a-f-]{36}$/i.test(bookingId) || !/^\d+$/.test(expires) || Number(expires) < Date.now()) return null;
  const expected = Buffer.from(sign(bookingId + "." + expires));
  const supplied = Buffer.from(signature);
  if (expected.length !== supplied.length || !timingSafeEqual(expected, supplied)) return null;
  return bookingId;
}
function adminClient() {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = secret();
  return url && key ? createClient(url, key, { auth: { autoRefreshToken: false, persistSession: false } }) : null;
}
async function authenticatedUser(request: NextRequest, admin: ReturnType<typeof adminClient>) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token || !admin) return null;
  const { data, error } = await admin.auth.getUser(token);
  return error || !data.user ? null : data.user;
}

export async function POST(request: NextRequest) {
  try {
    const admin = adminClient();
    if (!admin) return NextResponse.json({ error: "Trip sharing is not configured." }, { status: 503, headers: noStore });
    const user = await authenticatedUser(request, admin);
    if (!user) return NextResponse.json({ error: "Please sign in again to share this trip." }, { status: 401, headers: noStore });
    const body = await request.json().catch(() => ({}));
    const bookingId = typeof body.bookingId === "string" ? body.bookingId : "";
    if (!/^[0-9a-f-]{36}$/i.test(bookingId)) return NextResponse.json({ error: "Invalid booking." }, { status: 400, headers: noStore });
    const { data: booking, error } = await admin.from("bookings")
      .select("id,user_id,assigned_driver_id,status")
      .eq("id", bookingId).maybeSingle();
    if (error) throw error;
    if (!booking || booking.user_id !== user.id) return NextResponse.json({ error: "This booking is not linked to your account." }, { status: 404, headers: noStore });
    if (!booking.assigned_driver_id || !["accepted", "assigned", "driver_assigned", "driver_arrived", "arrived", "trip_started", "in_progress"].includes(String(booking.status).toLowerCase())) {
      return NextResponse.json({ error: "Live sharing is available after a Hero accepts the booking." }, { status: 409, headers: noStore });
    }
    const expires = String(Date.now() + 24 * 60 * 60 * 1000);
    const token = bookingId + "." + expires + "." + sign(bookingId + "." + expires);
    const origin = request.nextUrl.origin;
    return NextResponse.json({ ok: true, url: origin + "/track/" + encodeURIComponent(token), expiresAt: new Date(Number(expires)).toISOString() }, { headers: noStore });
  } catch (error) {
    console.error("QORZ trip-share mint error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not create a live trip link." }, { status: 500, headers: noStore });
  }
}

export async function GET(request: NextRequest) {
  try {
    const token = request.nextUrl.searchParams.get("token") || "";
    const bookingId = validToken(token);
    const admin = adminClient();
    if (!bookingId || !admin) return NextResponse.json({ error: "This live trip link is invalid or has expired." }, { status: 404, headers: noStore });
    const { data: booking, error: bookingError } = await admin.from("bookings")
      .select("id,booking_code,status,pickup,dropoff,booking_details,assigned_driver_id")
      .eq("id", bookingId).maybeSingle();
    if (bookingError) throw bookingError;
    if (!booking || !booking.assigned_driver_id || ["cancelled", "completed", "trip_completed"].includes(String(booking.status).toLowerCase())) {
      return NextResponse.json({ error: "Live tracking is no longer available for this trip." }, { status: 404, headers: noStore });
    }
    const [{ data: point, error: locationError }, { data: profilePoint, error: profileError }] = await Promise.all([
      admin.from("trip_locations").select("lat,lng,recorded_at,timestamp")
        .eq("trip_id", bookingId).order("recorded_at", { ascending: false }).limit(1).maybeSingle(),
      admin.from("driver_profiles").select("current_lat,current_lng,location_updated_at")
        .eq("user_id", booking.assigned_driver_id).maybeSingle(),
    ]);
    if (locationError && locationError.code !== "PGRST116") throw locationError;
    if (profileError && profileError.code !== "PGRST116") throw profileError;
    const tripAt = point?.recorded_at || point?.timestamp || null;
    const profileAt = profilePoint?.location_updated_at || null;
    const useProfile = profilePoint?.current_lat != null && profilePoint?.current_lng != null &&
      (!point || !tripAt || !profileAt || new Date(profileAt).getTime() >= new Date(tripAt).getTime());
    const livePoint = useProfile
      ? { lat: profilePoint.current_lat, lng: profilePoint.current_lng, at: profileAt }
      : point ? { lat: point.lat, lng: point.lng, at: tripAt } : null;
    const details = booking.booking_details && typeof booking.booking_details === "object" ? booking.booking_details as Record<string, unknown> : {};
    return NextResponse.json({
      ok: true,
      bookingCode: booking.booking_code || booking.id,
      status: booking.status,
      pickup: booking.pickup,
      dropoff: booking.dropoff,
      location: livePoint ? { lat: Number(livePoint.lat), lng: Number(livePoint.lng), updatedAt: livePoint.at } : null,
      pickupPoint: details.pickup_lat != null && details.pickup_lng != null ? { lat: Number(details.pickup_lat), lng: Number(details.pickup_lng) } : null,
      dropPoint: details.drop_lat != null && details.drop_lng != null ? { lat: Number(details.drop_lat), lng: Number(details.drop_lng) } : null,
    }, { headers: noStore });
  } catch (error) {
    console.error("QORZ public trip-share lookup error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Live trip details are temporarily unavailable." }, { status: 500, headers: noStore });
  }
}
