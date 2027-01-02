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

    const [completedResult, activeResult, walletTransactionsResult] = await Promise.all([
      admin.from("bookings")
        .select("id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,payment_amount,payment_method,payment_status,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .eq("status", "completed")
        .order("created_at", { ascending: false })
        .limit(500),
      admin.from("bookings")
        .select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,scheduled_at,estimated_fare,payment_amount,status,created_at,booking_details")
        .eq("assigned_driver_id", user.id)
        .in("status", ["accepted", "driver_arrived", "in_progress"])
        .order("created_at", { ascending: false })
        .limit(10),
      admin.from("wallet_transactions")
        .select("id,transaction_type,wallet_type,amount,description,reference_id,reference_type,created_at")
        .eq("driver_user_id", user.id)
        .order("created_at", { ascending: false })
        .limit(1000)
    ]);

    if (completedResult.error) throw completedResult.error;
    if (activeResult.error) throw activeResult.error;
    if (walletTransactionsResult.error) throw walletTransactionsResult.error;

    const data = completedResult.data || [];
    const activeTrips = activeResult.data || [];
    const walletTransactions = walletTransactionsResult.data ?? [];

    // Only the authenticated Hero's own active assigned trips receive the
    // customer's contact number, for an explicit system-dialer action.
    const customerIds = [...new Set(activeTrips.map((booking) => booking.user_id).filter(Boolean))];
    const customerPhones = customerIds.length
      ? await admin.from("customers").select("id,phone").in("id", customerIds)
      : { data: [], error: null };
    if (customerPhones.error) throw customerPhones.error;
    const phoneByCustomerId = new Map<string, string>(
      (customerPhones.data || []).map((customer): [string, string] => [
        String(customer.id),
        String(customer.phone || ""),
      ])
    );
    const activeTripsWithCustomerPhone = activeTrips.map((booking) => ({
      ...booking,
      customer_phone: phoneByCustomerId.get(String(booking.user_id)) || "",
    }));
    const trips = data.map((booking) => {
      const details = booking.booking_details && typeof booking.booking_details === "object"
        ? booking.booking_details as Record<string, unknown>
        : {};
      const linkedWalletTransactions = walletTransactions.filter((tx) =>
        tx.reference_id === booking.id || tx.reference_id === booking.booking_code
      );
      const commissionDeductions = linkedWalletTransactions
        .filter((tx) => tx.wallet_type !== "withdrawable" && /deduct|commission/i.test(`${tx.transaction_type} ${tx.description || ""}`))
        .reduce((sum, tx) => sum + Number(tx.amount || 0), 0);
      const companyPromotionCredit = linkedWalletTransactions
        .filter((tx) => tx.wallet_type === "withdrawable" && Number(tx.amount || 0) > 0)
        .reduce((sum, tx) => sum + Number(tx.amount || 0), 0);
      const completedAt = typeof details.trip_finished_at === "string" && details.trip_finished_at
        ? details.trip_finished_at
        : booking.created_at;
      return {
        ...booking,
        completedAt,
        commissionDeductions: Number(details.commission_deduction ?? details.wallet_deduction ?? commissionDeductions),
        companyPromotionCredit: Number(details.company_promotion_credit ?? details.promotion_wallet_credit ?? companyPromotionCredit)
      };
    });

    return NextResponse.json({ trips, activeTrips: activeTripsWithCustomerPhone, completedTrips: trips.length });
  } catch (error) {
    console.error("QORZ native Partner trips error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not load completed trips. Please try again." }, { status: 500 });
  }
}
