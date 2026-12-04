import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function GET(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const [profileResult, bookingsResult, openResult, walletResult] = await Promise.all([
      supabase.from("driver_profiles").select("user_id,driver_type,approval_status,full_name,phone,vehicle_type,vehicle_number,gear_type,is_online,is_active,deactivation_reason,current_lat,current_lng,location_updated_at").eq("user_id", userId).maybeSingle(),
      supabase.from("bookings").select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,booking_details").eq("assigned_driver_id", userId).order("created_at", { ascending: false }).limit(100),
      supabase.rpc("yrel_partner_open_bookings"),
      supabase.from("driver_wallets").select("balance,is_online_blocked").eq("driver_user_id", userId).maybeSingle()
    ]);
    if (profileResult.error) throw profileResult.error;
    if (bookingsResult.error) throw bookingsResult.error;
    if (openResult.error) throw openResult.error;
    if (walletResult.error) throw walletResult.error;
    return NextResponse.json({
      profile: profileResult.data,
      bookings: bookingsResult.data || [],
      openBookings: openResult.data || [],
      wallet: walletResult.data
    });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not load Partner data.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
