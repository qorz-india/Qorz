import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Cash collection service is not configured." }, { status: 503 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    if (authError || !authData.user) return NextResponse.json({ error: "Session expired. Please sign in again." }, { status: 401 });

    const body = await request.json().catch(() => ({}));
    const bookingId = typeof body.booking_id === "string" ? body.booking_id : typeof body.bookingId === "string" ? body.bookingId : "";
    if (!uuid.test(bookingId)) return NextResponse.json({ error: "A valid booking ID is required." }, { status: 400 });

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: booking, error: bookingError } = await admin.from("bookings")
      .select("id,assigned_driver_id,status,payment_status,payment_method,booking_details,payment_amount")
      .eq("id", bookingId).maybeSingle();
    if (bookingError) throw bookingError;
    if (!booking || booking.assigned_driver_id !== authData.user.id) {
      return NextResponse.json({ error: "This booking is not assigned to your Hero account." }, { status: 404 });
    }
    if (booking.status !== "completed") return NextResponse.json({ error: "Cash can be collected only after trip completion." }, { status: 409 });
    if (booking.payment_status === "paid") {
      return NextResponse.json({ ok: true, alreadyCollected: true, booking: { id: booking.id, status: booking.status, payment_status: "paid" } });
    }
    if (booking.payment_status !== "pending") return NextResponse.json({ error: "This trip is not awaiting cash collection." }, { status: 409 });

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
      .eq("id", bookingId).eq("assigned_driver_id", authData.user.id).eq("status", "completed").eq("payment_status", "pending")
      .select("id,status,payment_status,payment_amount").maybeSingle();
    if (updateError) throw updateError;
    if (updated) return NextResponse.json({ ok: true, booking: updated }, { headers: { "Cache-Control": "no-store" } });

    const { data: latest, error: latestError } = await admin.from("bookings")
      .select("id,status,payment_status,payment_amount")
      .eq("id", bookingId).eq("assigned_driver_id", authData.user.id).maybeSingle();
    if (latestError) throw latestError;
    if (latest?.status === "completed" && latest?.payment_status === "paid") {
      return NextResponse.json({ ok: true, alreadyCollected: true, booking: latest });
    }
    return NextResponse.json({ error: "Cash collection could not be confirmed. Refresh and try again." }, { status: 409 });
  } catch (error) {
    console.error("QORZ Hero cash collection error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Cash collection could not be confirmed." }, { status: 500 });
  }
}
