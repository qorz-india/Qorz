import { NextRequest, NextResponse } from "next/server";
import { requireNativeCustomer } from "@/lib/native-customer-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const CANCELLABLE_STATUSES = ["requested", "searching", "accepted", "driver_arrived"] as const;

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
    if (!booking || !CANCELLABLE_STATUSES.includes(booking.status as typeof CANCELLABLE_STATUSES[number])) {
      return NextResponse.json({ error: "This booking can no longer be cancelled from the Customer app." }, { status: 409 });
    }
    const arrived = booking.status === "driver_arrived";
    const details = {
      ...(booking.booking_details || {}),
      cancellation_reason: "Cancelled by customer",
      cancellation_fee: arrived ? 30 : 0,
      cancelled_at: new Date().toISOString()
    };
    const { data, error } = await supabase.from("bookings")
      .update({ status: "cancelled", booking_details: details })
      .eq("id", bookingId).eq("user_id", userId).eq("status", booking.status)
      .select("id,status,booking_details").maybeSingle();
    if (error) throw error;
    if (!data) return NextResponse.json({ error: "The booking status changed while you were cancelling. Refresh and try again." }, { status: 409 });
    return NextResponse.json({ booking: data, cancellationFee: arrived ? 30 : 0 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not cancel this booking.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
