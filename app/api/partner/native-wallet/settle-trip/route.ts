import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Trip settlement service is not configured." }, { status: 503 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This account is not a QORZ Hero account." }, { status: 403 });
    }

    const body = await request.json().catch(() => ({}));
    const bookingId = typeof body.bookingId === "string" ? body.bookingId : "";
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(bookingId)) {
      return NextResponse.json({ error: "A valid completed trip ID is required." }, { status: 400 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: booking, error: bookingError } = await admin.from("bookings")
      .select("id,status,assigned_driver_id")
      .eq("id", bookingId)
      .maybeSingle();
    if (bookingError) throw bookingError;
    if (!booking || booking.assigned_driver_id !== user.id) return NextResponse.json({ error: "This trip does not belong to your Hero account." }, { status: 404 });
    if (booking.status !== "completed") return NextResponse.json({ error: "Wallet commission can only be settled after a trip is completed." }, { status: 409 });

    const { data, error } = await admin.rpc("qorz_record_trip_commission", { p_booking_id: bookingId });
    if (error) throw error;
    return NextResponse.json({ success: true, settlement: data }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    console.error("QORZ Hero trip wallet settlement error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not record the completed trip wallet deduction." }, { status: 500 });
  }
}