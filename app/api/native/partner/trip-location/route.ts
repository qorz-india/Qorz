import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const body = await request.json();
    const bookingId = String(body.bookingId || "");
    const lat = Number(body.lat);
    const lng = Number(body.lng);
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(bookingId)) {
      return NextResponse.json({ error: "Invalid trip reference." }, { status: 400 });
    }
    if (!Number.isFinite(lat) || !Number.isFinite(lng) || lat < 6 || lat > 38.5 || lng < 68 || lng > 97.5) {
      return NextResponse.json({ error: "Invalid GPS coordinates." }, { status: 400 });
    }
    const { data: booking, error: readError } = await supabase
      .from("bookings").select("id,status,booking_details")
      .eq("id", bookingId).eq("assigned_driver_id", userId).maybeSingle();
    if (readError) throw readError;
    if (!booking || booking.status !== "in_progress") {
      return NextResponse.json({ error: "Live trip location is accepted only for your active trip." }, { status: 409 });
    }
    const recordedAt = new Date().toISOString();
    const { error: insertError } = await supabase.from("trip_locations").insert({
      trip_id: bookingId,
      driver_user_id: userId,
      lat,
      lng,
      recorded_at: recordedAt,
      timestamp: recordedAt
    });
    if (insertError) throw insertError;
    const details = {
      ...(booking.booking_details || {}),
      driver_latitude: lat,
      driver_longitude: lng,
      driver_location_updated_at: recordedAt
    };
    const { error: bookingUpdateError } = await supabase.from("bookings")
      .update({ booking_details: details })
      .eq("id", bookingId).eq("assigned_driver_id", userId);
    if (bookingUpdateError) throw bookingUpdateError;
    return NextResponse.json({ saved: true, recordedAt });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not save live trip location.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
