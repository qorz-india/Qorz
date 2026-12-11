import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const dashboardFetch: typeof fetch = (input, init = {}) =>
  fetch(input, { ...init, signal: AbortSignal.timeout(12000) });

export async function GET(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Partner sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Partner service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: dashboardFetch } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This account is not a QORZ Partner account." }, { status: 403 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: dashboardFetch } });
    const [profileResult, applicationResult, walletResult, activeBookingResult] = await Promise.all([
      admin.from("driver_profiles")
        .select("user_id,driver_type,approval_status,full_name,phone,vehicle_type,vehicle_number,gear_type,license_number,is_blocked,is_online,is_active")
        .eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications")
        .select("full_name,phone,email,partner_type,application_status,approval_status")
        .eq("user_id", user.id).maybeSingle(),
      admin.from("driver_wallets").select("balance,currency,is_online_blocked")
        .eq("driver_user_id", user.id).maybeSingle(),
      admin.from("bookings")
        .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,payment_amount,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .in("status", ["accepted", "driver_arrived", "in_progress"])
        .order("created_at", { ascending: false })
        .limit(1)
        .maybeSingle()
    ]);

    if (profileResult.error) throw profileResult.error;
    if (applicationResult.error) throw applicationResult.error;
    if (walletResult.error) throw walletResult.error;
    if (activeBookingResult.error) throw activeBookingResult.error;

    const profile = profileResult.data;
    const application = applicationResult.data;
    if (!profile && !application) {
      return NextResponse.json({ error: "Partner profile was not found. Please contact QORZ support." }, { status: 404 });
    }

    return NextResponse.json({
      partner: {
        userId: user.id,
        name: profile?.full_name || application?.full_name || user.user_metadata?.full_name || "QORZ Partner",
        phone: profile?.phone || application?.phone || user.phone || "",
        email: application?.email || user.email || "",
        partnerType: profile?.driver_type || application?.partner_type || "cab_driver",
        approvalStatus: profile?.approval_status || application?.approval_status || "pending",
        applicationStatus: application?.application_status || "profile_pending",
        vehicleType: profile?.vehicle_type || "",
        vehicleNumber: profile?.vehicle_number || "",
        gearType: profile?.gear_type || "",
        licenseNumber: profile?.license_number || "",
        isOnline: profile?.is_online === true,
        isActive: profile?.is_active !== false,
        isBlocked: profile?.is_blocked === true,
        walletBalance: Number(walletResult.data?.balance || 0),
        walletCurrency: walletResult.data?.currency || "INR",
        walletOnlineBlocked: walletResult.data?.is_online_blocked === true
      },
      activeBooking: activeBookingResult.data || null
    });
  } catch (error) {
    console.error("QORZ native Partner dashboard error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load your Partner dashboard. Please try again." }, { status: 500 });
  }
}