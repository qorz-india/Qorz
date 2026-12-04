import { NextRequest, NextResponse } from "next/server";
import { requireNativeCustomer } from "@/lib/native-customer-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function GET(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativeCustomer(request);
    const { data: userResult, error: userError } = await supabase.auth.getUser();
    if (userError || !userResult.user) throw userError || new Error("Customer session not found.");
    const user = userResult.user;
    let { data: customer, error: customerError } = await supabase
      .from("customers")
      .select("id,customer_code,full_name,phone,phone_verified,gender,date_of_birth,email")
      .eq("id", userId).maybeSingle();
    if (customerError) throw customerError;
    if (!customer) {
      const metadata = user.user_metadata || {};
      const email = user.email || null;
      const displayName = String(metadata.full_name || metadata.name || email?.split("@")[0] || "YREL Customer");
      const phone = String(user.phone || metadata.phone || "");
      const result = await supabase.from("customers").upsert({
        id: userId,
        full_name: displayName,
        phone: phone || null,
        phone_verified: Boolean(user.phone_confirmed_at || metadata.phone_verified),
        email
      }, { onConflict: "id" })
        .select("id,customer_code,full_name,phone,phone_verified,gender,date_of_birth,email").single();
      if (result.error) throw result.error;
      customer = result.data;
    }
    const { data: bookings, error: bookingsError } = await supabase
      .from("bookings")
      .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,status,created_at,assigned_driver_id,booking_details,payment_amount,payment_method,payment_status")
      .eq("user_id", userId).order("created_at", { ascending: false }).limit(100);
    if (bookingsError) throw bookingsError;
    return NextResponse.json({ customer, bookings: bookings || [] });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not load Customer data.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
