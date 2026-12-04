import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const body = await request.json();
    const online = body.online === true;
    const lat = Number(body.lat);
    const lng = Number(body.lng);
    if (online && (!Number.isFinite(lat) || !Number.isFinite(lng) || lat < 6 || lat > 38.5 || lng < 68 || lng > 97.5)) {
      return NextResponse.json({ error: "Enable GPS and share a valid current location before going online." }, { status: 400 });
    }
    if (online) {
      const { data: wallet, error: walletError } = await supabase
        .from("driver_wallets").select("balance,is_online_blocked").eq("driver_user_id", userId).maybeSingle();
      if (walletError) throw walletError;
      if (wallet?.is_online_blocked || Number(wallet?.balance ?? 0) < -200) {
        return NextResponse.json({ error: "Your wallet balance is below the allowed limit. Recharge to go online." }, { status: 403 });
      }
      const { data: profile, error: profileError } = await supabase
        .from("driver_profiles").select("is_active,approval_status").eq("user_id", userId).maybeSingle();
      if (profileError) throw profileError;
      if (!profile?.is_active || profile.approval_status !== "approved") {
        return NextResponse.json({ error: "Your Partner account must be approved and active before going online." }, { status: 403 });
      }
    }
    const update: Record<string, unknown> = {
      is_online: online,
      last_seen_at: new Date().toISOString()
    };
    if (online) {
      update.current_lat = lat;
      update.current_lng = lng;
      update.location_updated_at = new Date().toISOString();
    }
    const { data, error } = await supabase.from("driver_profiles").update(update)
      .eq("user_id", userId)
      .select("is_online,is_active,approval_status,current_lat,current_lng,location_updated_at")
      .single();
    if (error) throw error;
    if (online) {
      const { data: activeBooking, error: activeError } = await supabase.from("bookings")
        .select("id,booking_details")
        .eq("assigned_driver_id", userId)
        .in("status", ["accepted", "driver_arrived", "in_progress"])
        .order("created_at", { ascending: false }).limit(1).maybeSingle();
      if (activeError) throw activeError;
      if (activeBooking) {
        const details = {
          ...(activeBooking.booking_details || {}),
          driver_latitude: lat,
          driver_longitude: lng,
          driver_location_updated_at: new Date().toISOString()
        };
        const { error: bookingLocationError } = await supabase.from("bookings")
          .update({ booking_details: details })
          .eq("id", activeBooking.id).eq("assigned_driver_id", userId);
        if (bookingLocationError) throw bookingLocationError;
      }
    }
    return NextResponse.json({ profile: data });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not update Partner availability.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
