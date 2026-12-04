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
    const { data: booking, error: bookingError } = await supabase.from("bookings")
      .select("id,status").eq("id", bookingId).eq("user_id", userId).maybeSingle();
    if (bookingError) throw bookingError;
    if (!booking || booking.status !== "driver_arrived") {
      return NextResponse.json({ otp: "" });
    }
    const { data: otpRow, error: otpError } = await supabase.from("booking_trip_otps")
      .select("otp_code,expires_at,used_at")
      .eq("booking_id", bookingId)
      .eq("customer_user_id", userId)
      .maybeSingle();
    if (otpError) throw otpError;
    if (!otpRow || otpRow.used_at || new Date(otpRow.expires_at).getTime() <= Date.now()) {
      return NextResponse.json({ otp: "" });
    }
    return NextResponse.json({ otp: String(otpRow.otp_code || "") });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not load trip OTP.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
