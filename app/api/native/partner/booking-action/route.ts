import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const body = await request.json();
    const bookingId = String(body.bookingId || "");
    const action = String(body.action || "");
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(bookingId)) {
      return NextResponse.json({ error: "Invalid booking reference." }, { status: 400 });
    }

    let data: any = null;
    if (action === "accept") {
      const { data: profile, error: profileError } = await supabase
        .from("driver_profiles")
        .select("is_online,is_active,approval_status,current_lat,current_lng")
        .eq("user_id", userId).maybeSingle();
      if (profileError) throw profileError;
      if (!profile?.is_active || profile.approval_status !== "approved") {
        return NextResponse.json({ error: "Your Partner account is not approved and active." }, { status: 403 });
      }
      if (!profile.is_online || profile.current_lat == null || profile.current_lng == null) {
        return NextResponse.json({ error: "Go online and enable GPS before accepting a booking." }, { status: 409 });
      }
      const { data: wallet, error: walletError } = await supabase
        .from("driver_wallets").select("balance,is_online_blocked").eq("driver_user_id", userId).maybeSingle();
      if (walletError) throw walletError;
      if (wallet?.is_online_blocked || Number(wallet?.balance ?? 0) < -200) {
        return NextResponse.json({ error: "Your wallet balance is below the allowed limit. Recharge before accepting a booking." }, { status: 403 });
      }
      const result = await supabase.rpc("yrel_partner_accept_booking", { p_booking_id: bookingId });
      if (result.error) throw result.error;
      data = Array.isArray(result.data) ? result.data[0] : result.data;
    } else if (action === "decline") {
      const result = await supabase.rpc("yrel_partner_decline_booking", { p_booking_id: bookingId });
      if (result.error) throw result.error;
      data = { declined: result.data === true };
    } else if (action === "arrived") {
      const result = await supabase.rpc("yrel_partner_mark_arrived", { p_booking_id: bookingId });
      if (result.error) throw result.error;
      data = Array.isArray(result.data) ? result.data[0] : result.data;
    } else if (action === "start_trip") {
      const otp = String(body.otp || "").replace(/\D/g, "");
      if (!/^\d{6}$/.test(otp)) return NextResponse.json({ error: "Enter the customer's 6-digit OTP." }, { status: 400 });
      const result = await supabase.rpc("yrel_partner_start_trip", { p_booking_id: bookingId, p_otp: otp });
      if (result.error) throw result.error;
      data = Array.isArray(result.data) ? result.data[0] : result.data;
    } else if (action === "cancel_before_otp") {
      const { data: booking, error: readError } = await supabase
        .from("bookings").select("id,status,assigned_driver_id")
        .eq("id", bookingId).eq("assigned_driver_id", userId).maybeSingle();
      if (readError) throw readError;
      if (!booking || !["accepted", "driver_arrived"].includes(booking.status)) {
        return NextResponse.json({ error: "Partner cancellation is allowed only before the customer OTP starts the trip." }, { status: 409 });
      }
      const { data: updated, error: updateError } = await supabase
        .from("bookings").update({ status: "cancelled" })
        .eq("id", bookingId).eq("assigned_driver_id", userId)
        .in("status", ["accepted", "driver_arrived"]).select("*").maybeSingle();
      if (updateError) throw updateError;
      if (!updated) return NextResponse.json({ error: "The trip status changed. Refresh and try again." }, { status: 409 });
      data = updated;
    } else {
      return NextResponse.json({ error: "Unsupported Partner action." }, { status: 400 });
    }

    return NextResponse.json({ data });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not process the booking action.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
