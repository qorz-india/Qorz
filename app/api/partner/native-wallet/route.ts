import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const timedFetch: typeof fetch = (input, init = {}) =>
  fetch(input, { ...init, signal: AbortSignal.timeout(12000) });

export async function GET(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Hero wallet service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: timedFetch } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This account is not a QORZ Hero account." }, { status: 403 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: timedFetch } });
    const { error: advanceError } = await admin.rpc("qorz_process_hero_subscription", {
      p_hero_user_id: user.id, p_action: "advance", p_plan_type: null, p_auto_renew: null
    });
    if (advanceError) throw advanceError;
    const [legacyWallet, rechargeWallet, withdrawalWallet, transactionsResult, rechargeHistory, withdrawalHistory, deductionsResult, subscriptionResult, payoutAccountResult, bookingsResult, profileResult] = await Promise.all([
      admin.from("driver_wallets").select("balance,withdrawable_balance,currency,is_online_blocked,updated_at").eq("driver_user_id", user.id).maybeSingle(),
      admin.from("recharge_wallet").select("balance,currency,updated_at").eq("hero_user_id", user.id).maybeSingle(),
      admin.from("withdrawal_wallet").select("balance,currency,updated_at").eq("hero_user_id", user.id).maybeSingle(),
      admin.from("wallet_transactions").select("id,transaction_type,wallet_type,amount,balance_after,description,payment_status,created_at,reference_id,reference_type").eq("driver_user_id", user.id).order("created_at", { ascending: false }).limit(100),
      admin.from("recharge_history").select("id,amount,provider,provider_order_id,provider_payment_id,status,balance_after,created_at,completed_at").eq("hero_user_id", user.id).order("created_at", { ascending: false }).limit(100),
      admin.from("withdrawal_history").select("id,amount,status,destination_type,destination_masked,failure_reason,balance_after,created_at,completed_at").eq("hero_user_id", user.id).order("created_at", { ascending: false }).limit(100),
      admin.from("deductions").select("id,ride_id,reason,amount,balance_after,reference_id,created_at").eq("hero_user_id", user.id).order("created_at", { ascending: false }).limit(100),
      admin.from("subscriptions").select("plan_type,daily_amount,per_ride_amount,active_date,status,rides_today,total_cut_today,updated_at").eq("hero_user_id", user.id).maybeSingle(),
      admin.from("hero_payout_accounts").select("beneficiary_name,account_type,ifsc,upi_id,created_at").eq("hero_user_id", user.id).maybeSingle(),
      admin.from("bookings").select("id,booking_code,user_id,created_at,payment_amount,payment_method,payment_status,booking_details,pickup,dropoff").eq("assigned_driver_id", user.id).eq("status", "completed").order("created_at", { ascending: false }).limit(500),
      admin.from("driver_profiles").select("is_online,is_active,is_blocked,approval_status").eq("user_id", user.id).maybeSingle()
    ]);
    if (legacyWallet.error) throw legacyWallet.error;
    if (rechargeWallet.error && rechargeWallet.error.code !== "42P01") throw rechargeWallet.error;
    if (withdrawalWallet.error && withdrawalWallet.error.code !== "42P01") throw withdrawalWallet.error;
    if (transactionsResult.error) throw transactionsResult.error;
    for (const result of [rechargeHistory, withdrawalHistory, deductionsResult, subscriptionResult, payoutAccountResult]) if (result.error && result.error.code !== "42P01") throw result.error;
    const subscriptionPlansResult = (await admin.from("hero_subscription_plans").select("id,plan_type,status,starts_at,ends_at,auto_renew,amount,created_at").eq("hero_user_id", user.id).in("status", ["active","queued"]).order("created_at", { ascending: true }));
    if (subscriptionPlansResult.error) throw subscriptionPlansResult.error;
    if (bookingsResult.error) throw bookingsResult.error;
    if (profileResult.error) throw profileResult.error;

    const from = request.nextUrl.searchParams.get("from");
    const to = request.nextUrl.searchParams.get("to");
    const fromTime = from ? Date.parse(from) : Number.NaN;
    const toTime = to ? Date.parse(to) : Number.NaN;
    const allBookings = bookingsResult.data ?? [];
    const filteredBookings = allBookings.filter((booking) => {
      const details = (booking.booking_details ?? {}) as Record<string, unknown>;
      const completedAt = Date.parse(String(details.trip_finished_at || booking.created_at));
      if (Number.isFinite(fromTime) && completedAt < fromTime) return false;
      if (Number.isFinite(toTime) && completedAt > toTime) return false;
      return true;
    });
    const customerIds = [...new Set(filteredBookings.map((b) => b.user_id).filter((id): id is string => !!id))];
    const customerResult = customerIds.length
      ? await admin.from("customers").select("id,full_name,phone").in("id", customerIds)
      : { data: [], error: null };
    if (customerResult.error) throw customerResult.error;
    const customers = new Map((customerResult.data ?? []).map((c) => [c.id, c]));

    const bookings = filteredBookings.map((booking) => {
      const details = (booking.booking_details ?? {}) as Record<string, unknown>;
      const customer = customers.get(booking.user_id);
      return {
        id: booking.id,
        bookingCode: booking.booking_code,
        completedAt: String(details.trip_finished_at || booking.created_at),
        pickup: booking.pickup,
        dropoff: booking.dropoff || "",
        totalFare: Number(booking.payment_amount || details.total_fare || 0),
        paymentMethod: booking.payment_method || String(details.payment_mode || ""),
        paymentStatus: booking.payment_status,
        customerName: customer?.full_name || "Customer",
        customerPhone: customer?.phone || "",
        billDetails: {
          estimatedKm: Number(details.estimated_km_at_booking || 0),
          actualKm: Number(details.actual_travelled_km || 0),
          baseFare: Number(details.base_fare || 0),
          kmFare: Number(details.km_fare || 0),
          waitingMinutes: Number(details.waiting_minutes || 0),
          waitingCharge: Number(details.waiting_charge || 0),
          totalFare: Number(booking.payment_amount || details.total_fare || 0)
        }
      };
    });

    return NextResponse.json({
      wallet: {
        balance: Number(rechargeWallet.data?.balance ?? legacyWallet.data?.balance ?? 0),
        withdrawableBalance: Number(withdrawalWallet.data?.balance ?? legacyWallet.data?.withdrawable_balance ?? 0),
        currency: rechargeWallet.data?.currency || legacyWallet.data?.currency || "INR",
        isOnlineBlocked: legacyWallet.data?.is_online_blocked === true || Number(rechargeWallet.data?.balance ?? legacyWallet.data?.balance ?? 0) < -200,
        updatedAt: rechargeWallet.data?.updated_at || legacyWallet.data?.updated_at || null
      },
      profile: {
        isOnline: profileResult.data?.is_online === true,
        isActive: profileResult.data?.is_active !== false,
        isBlocked: profileResult.data?.is_blocked === true,
        approvalStatus: profileResult.data?.approval_status || "pending"
      },
      transactions: transactionsResult.data ?? [],
      rechargeHistory: rechargeHistory.data ?? [],
      withdrawalHistory: withdrawalHistory.data ?? [],
      deductions: deductionsResult.data ?? [],
      subscription: subscriptionResult.data ?? null,
      subscriptionPlans: subscriptionPlansResult.data ?? [],
      payoutAccount: payoutAccountResult.data ?? null,
      completedBookings: bookings
    }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    const detail = error && typeof error === "object"
      ? { message: "message" in error ? String((error as any).message) : "", code: "code" in error ? String((error as any).code) : "", details: "details" in error ? String((error as any).details) : "", hint: "hint" in error ? String((error as any).hint) : "" }
      : { message: String(error) };
    console.error("QORZ native Hero wallet error", JSON.stringify(detail));
    return NextResponse.json({ error: "Could not load Earnings & Wallet. Please try again." }, { status: 500 });
  }
}