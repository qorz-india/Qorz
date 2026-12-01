import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";

export async function POST(req: NextRequest) {
  try {
    const token = req.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Partner sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
    const anon = createClient(url, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: auth, error: authError } = await anon.auth.getUser(token);
    if (authError || !auth.user) return NextResponse.json({ error: "Partner session is invalid." }, { status: 401 });

    const body = await req.json();
    const latitude = Number(body.latitude);
    const longitude = Number(body.longitude);
    if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
      return NextResponse.json({ error: "Valid GPS location is required to send SOS." }, { status: 400 });
    }

    const db = createClient(url, process.env.SUPABASE_SERVICE_ROLE_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: driver, error: driverError } = await db.from("driver_profiles")
      .select("user_id,full_name,phone,approval_status,is_active,current_lat,current_lng")
      .eq("user_id", auth.user.id).maybeSingle();
    if (driverError) throw driverError;
    if (!driver || driver.approval_status !== "approved" || !driver.is_active) {
      return NextResponse.json({ error: "Only an active approved YREL Partner can send SOS." }, { status: 403 });
    }

    const { data: booking } = await db.from("bookings")
      .select("id,booking_code,pickup,dropoff,status,user_id")
      .eq("assigned_driver_id", auth.user.id)
      .in("status", ["accepted", "assigned", "in_progress"])
      .order("created_at", { ascending: false }).limit(1).maybeSingle();

    const { data: alert, error: insertError } = await db.from("yrel_sos_alerts").insert({
      booking_id: booking?.id || null,
      customer_user_id: booking?.user_id || null,
      driver_user_id: auth.user.id,
      latitude, longitude,
      location_text: "Driver SOS · " + (driver.full_name || driver.phone || auth.user.id),
      trip_details: {
        booking_code: booking?.booking_code || null,
        pickup: booking?.pickup || null,
        dropoff: booking?.dropoff || null,
        booking_status: booking?.status || null,
        driver_name: driver.full_name || null,
        driver_phone: driver.phone || auth.user.phone || null
      },
      status: "open"
    }).select("id").single();
    if (insertError) throw insertError;

    await db.from("yrel_notifications").insert({
      recipient_group: "all",
      title: "YREL Partner SOS alert",
      message: "An emergency SOS alert was raised by a YREL Partner. Open Admin → SOS & Broadcast to review.",
      created_by: auth.user.id,
      delivery_status: "queued"
    });
    return NextResponse.json({ success: true, alertId: alert.id });
  } catch (error) {
    return NextResponse.json({ error: error instanceof Error ? error.message : "Could not send SOS." }, { status: 500 });
  }
}