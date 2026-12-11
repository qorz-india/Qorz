import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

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

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData.user;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const [profile, application] = await Promise.all([
      admin.from("driver_profiles").select("user_id").eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications").select("user_id").eq("user_id", user.id).maybeSingle()
    ]);
    if (profile.error) throw profile.error;
    if (application.error) throw application.error;
    if (!profile.data && !application.data) {
      return NextResponse.json({ error: "This account is not a QORZ Partner account." }, { status: 403 });
    }

    const [completedResult, activeResult] = await Promise.all([
      admin.from("bookings")
        .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,payment_amount,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .eq("status", "completed")
        .order("created_at", { ascending: false })
        .limit(500),
      admin.from("bookings")
        .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,payment_amount,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .in("status", ["accepted", "driver_arrived", "in_progress"])
        .order("created_at", { ascending: false })
        .limit(10)
    ]);

    if (completedResult.error) throw completedResult.error;
    if (activeResult.error) throw activeResult.error;

    const data = completedResult.data || [];
    const activeTrips = activeResult.data || [];
    const trips = data.map((booking) => {
      const details = booking.booking_details && typeof booking.booking_details === "object"
        ? booking.booking_details as Record<string, unknown>
        : {};
      const completedAt = typeof details.trip_finished_at === "string" && details.trip_finished_at
        ? details.trip_finished_at
        : booking.created_at;
      return { ...booking, completedAt };
    });

    return NextResponse.json({ trips, activeTrips, completedTrips: trips.length });
  } catch (error) {
    console.error("QORZ native Partner trips error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load completed trips. Please try again." }, { status: 500 });
  }
}
