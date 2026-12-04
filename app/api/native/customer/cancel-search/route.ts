import { NextRequest, NextResponse } from "next/server";
import { requireNativeCustomer } from "@/lib/native-customer-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativeCustomer(request);
    const body = await request.json();
    const bookingId = String(body.bookingId || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(bookingId)) {
      return NextResponse.json({ error: "Invalid booking reference." }, { status: 400 });
    }
    const { data: booking, error: readError } = await supabase
      .from("bookings").select("id,status,booking_details")
      .eq("id", bookingId).eq("user_id", userId).maybeSingle();
    if (readError) throw readError;
    if (!booking || !["requested", "searching"].includes(String(booking.status))) {
      return NextResponse.json({ error: "This booking is no longer in driver search and cannot be cancelled from this screen." }, { status: 409 });
    }
    const details = {
      ...(booking.booking_details || {}),
      cancellation_reason: "Cancelled by customer from native app driver search",
      cancellation_fee: 0,
      cancelled_at: new Date().toISOString()
    };
    const { data, error } = await supabase.from("bookings")
      .update({ status: "cancelled", booking_details: details })
      .eq("id", bookingId).eq("user_id", userId)
      .in("status", ["requested", "searching"])
      .select("id,status").maybeSingle();
    if (error) throw error;
    if (!data) return NextResponse.json({ error: "The booking status changed. Refresh and try again." }, { status: 409 });
    return NextResponse.json({ booking: data });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not cancel the booking.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
