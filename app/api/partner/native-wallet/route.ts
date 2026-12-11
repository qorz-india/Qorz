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
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This account is not a QORZ Hero account." }, { status: 403 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const [profileResult, applicationResult, walletResult, transactionResult, bookingsResult] = await Promise.all([
      admin.from("driver_profiles").select("user_id").eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications").select("user_id").eq("user_id", user.id).maybeSingle(),
      admin.from("driver_wallets").select("balance,currency").eq("driver_user_id", user.id).maybeSingle(),
      admin.from("wallet_transactions")
        .select("id,transaction_type,amount,balance_after,reference_type,reference_id,description,payment_status,payment_reference,created_at")
        .eq("driver_user_id", user.id)
        .order("created_at", { ascending: false })
        .limit(100),
      admin.from("bookings")
        .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,payment_amount,estimated_fare,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .eq("status", "completed")
        .order("created_at", { ascending: false })
        .limit(1000)
    ]);

    if (profileResult.error) throw profileResult.error;
    if (applicationResult.error) throw applicationResult.error;
    if (walletResult.error) throw walletResult.error;
    if (transactionResult.error) throw transactionResult.error;
    if (bookingsResult.error) throw bookingsResult.error;
    if (!profileResult.data && !applicationResult.data) {
      return NextResponse.json({ error: "This account is not a QORZ Hero account." }, { status: 403 });
    }

    const completedBookings = (bookingsResult.data || []).map((booking) => {
      const details = booking.booking_details && typeof booking.booking_details === "object"
        ? booking.booking_details as Record<string, unknown>
        : {};
      const completedAt = typeof details.trip_finished_at === "string" && details.trip_finished_at
        ? details.trip_finished_at
        : booking.created_at;
      const fare = Number(details.total_fare ?? booking.payment_amount ?? booking.estimated_fare ?? 0);
      return {
        ...booking,
        completedAt,
        totalFare: Number.isFinite(fare) ? fare : 0,
        booking_details: details
      };
    });

    return NextResponse.json({
      wallet: {
        balance: Number(walletResult.data?.balance || 0),
        currency: walletResult.data?.currency || "INR"
      },
      transactions: transactionResult.data || [],
      completedBookings,
      completedTrips: completedBookings.length
    }, {
      headers: { "Cache-Control": "private, no-store, max-age=0" }
    });
  } catch (error) {
    console.error("QORZ native Hero wallet and earnings error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load wallet and earnings details. Please try again." }, { status: 500 });
  }
}
