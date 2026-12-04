import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const body = await request.json();
    const bookingId = String(body.bookingId || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(bookingId)) {
      return NextResponse.json({ error: "Invalid booking reference." }, { status: 400 });
    }
    const { data: booking, error: readError } = await supabase.from("bookings")
      .select("id,status,booking_details")
      .eq("id", bookingId).eq("assigned_driver_id", userId).maybeSingle();
    if (readError) throw readError;
    if (!booking || booking.status !== "in_progress") {
      return NextResponse.json({ error: "Only your active trip can be completed." }, { status: 409 });
    }
    const details = { ...(booking.booking_details || {}), trip_finished_at: new Date().toISOString() };
    const { data, error } = await supabase.from("bookings")
      .update({ status: "completed", booking_details: details })
      .eq("id", bookingId).eq("assigned_driver_id", userId).eq("status", "in_progress")
      .select("id,status,booking_details").maybeSingle();
    if (error) throw error;
    if (!data) return NextResponse.json({ error: "The trip status changed. Refresh and try again." }, { status: 409 });
    return NextResponse.json({ booking: data });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not complete this trip.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
