import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

async function context(request: NextRequest) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) return { error: NextResponse.json({ error: "Sign-in required." }, { status: 401 }) };
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!url || !anonKey || !serviceKey) {
    return { error: NextResponse.json({ error: "Rating service is not configured." }, { status: 503 }) };
  }
  const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
  const { data, error } = await auth.auth.getUser(token);
  if (error || !data.user) return { error: NextResponse.json({ error: "Session expired. Please sign in again." }, { status: 401 }) };
  const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
  return { user: data.user, admin };
}

async function lifetimeRatingSummary(admin: any, userId: string) {
  const pageSize = 1000;
  const values: number[] = [];
  for (let offset = 0; ; offset += pageSize) {
    const { data, error } = await admin.from("booking_ratings")
      .select("rating")
      .eq("ratee_user_id", userId)
      .order("created_at", { ascending: true })
      .order("id", { ascending: true })
      .range(offset, offset + pageSize - 1);
    if (error) throw error;
    const page = (data || []).map((row: { rating: number }) => Number(row.rating))
      .filter((value: number) => Number.isInteger(value) && value >= 1 && value <= 5);
    values.push(...page);
    if (page.length < pageSize) break;
  }
  const count = values.length;
  const average = count === 0 ? 5 : Number((values.reduce((sum, value) => sum + value, 0) / count).toFixed(1));
  return { average, count };
}

async function eligibleBooking(admin: any, userId: string, bookingId: string) {
  const { data: booking, error } = await admin.from("bookings")
    .select("id,user_id,assigned_driver_id,status,payment_status")
    .eq("id", bookingId).maybeSingle();
  if (error) throw error;
  if (!booking || (booking.user_id !== userId && booking.assigned_driver_id !== userId)) return null;
  const role = booking.user_id === userId ? "customer" : "hero";
  const rateeUserId = role === "customer" ? booking.assigned_driver_id : booking.user_id;
  return { booking, role, rateeUserId };
}

export async function GET(request: NextRequest) {
  try {
    const auth = await context(request);
    if ("error" in auth) return auth.error;
    const bookingId = request.nextUrl.searchParams.get("bookingId") || "";
    if (!uuid.test(bookingId)) return NextResponse.json({ error: "A valid booking ID is required." }, { status: 400 });
    const info = await eligibleBooking(auth.admin, auth.user.id, bookingId);
    if (!info || !info.rateeUserId) return NextResponse.json({ error: "This booking is not linked to your account." }, { status: 404 });
    const { data: rating, error } = await auth.admin.from("booking_ratings")
      .select("id,rating,comment,rater_role,created_at")
      .eq("booking_id", bookingId).eq("rater_user_id", auth.user.id).maybeSingle();
    if (error) throw error;
    const eligible = info.booking.status === "completed" && (info.role !== "hero" || String(info.booking.payment_status || "").toLowerCase() === "paid");
    const [rateeSummary, mySummary] = await Promise.all([
      lifetimeRatingSummary(auth.admin, info.rateeUserId),
      lifetimeRatingSummary(auth.admin, auth.user.id),
    ]);
    return NextResponse.json({
      ok: true,
      role: info.role,
      eligible,
      rating: rating || null,
      rateeAverageRating: rateeSummary.average,
      rateeRatingCount: rateeSummary.count,
      myAverageRating: mySummary.average,
      myRatingCount: mySummary.count,
    }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    console.error("QORZ booking rating lookup error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load this booking rating." }, { status: 500 });
  }
}

export async function POST(request: NextRequest) {
  try {
    const auth = await context(request);
    if ("error" in auth) return auth.error;
    const body = await request.json().catch(() => ({}));
    const bookingId = typeof body.bookingId === "string" ? body.bookingId : "";
    const rating = Number(body.rating);
    const comment = typeof body.comment === "string" ? body.comment.trim().slice(0, 500) : "";
    if (!uuid.test(bookingId)) return NextResponse.json({ error: "A valid booking ID is required." }, { status: 400 });
    if (!Number.isInteger(rating) || rating < 1 || rating > 5) {
      return NextResponse.json({ error: "Choose a rating from 1 to 5 stars." }, { status: 400 });
    }
    const info = await eligibleBooking(auth.admin, auth.user.id, bookingId);
    if (!info || !info.rateeUserId) return NextResponse.json({ error: "This booking is not linked to your account." }, { status: 404 });
    if (info.booking.status !== "completed") {
      return NextResponse.json({ error: "Ratings are available after trip completion." }, { status: 409 });
    }
    if (info.role === "hero" && String(info.booking.payment_status || "").toLowerCase() !== "paid") {
      return NextResponse.json({ error: "Hero ratings are available after payment is confirmed." }, { status: 409 });
    }
    const { data, error } = await auth.admin.from("booking_ratings").insert({
      booking_id: bookingId,
      rater_user_id: auth.user.id,
      ratee_user_id: info.rateeUserId,
      rater_role: info.role,
      rating,
      comment: comment || null
    }).select("id,rating,comment,rater_role,created_at").single();
    if (error?.code === "23505") return NextResponse.json({ error: "A rating has already been submitted for this booking." }, { status: 409 });
    if (error) throw error;
    const rateeSummary = await lifetimeRatingSummary(auth.admin, info.rateeUserId);
    return NextResponse.json({
      ok: true,
      rating: data,
      rateeAverageRating: rateeSummary.average,
      rateeRatingCount: rateeSummary.count,
    }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    console.error("QORZ booking rating submission error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not submit this rating. Please try again." }, { status: 500 });
  }
}
