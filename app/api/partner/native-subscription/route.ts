import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Subscription service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data, error } = await auth.auth.getUser(token);
    const user = data?.user;
    if (error || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "Hero account required." }, { status: 403 });
    }

    const body = await request.json();
    const planType = String(body.planType || "");
    if (!["daily", "per_ride"].includes(planType)) {
      return NextResponse.json({ error: "Choose a valid subscription plan." }, { status: 400 });
    }

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: result, error: billingError } = await admin.rpc("qorz_process_hero_subscription", {
      p_hero_user_id: user.id,
      p_action: "purchase",
      p_plan_type: planType,
      p_auto_renew: null
    });
    if (billingError) {
      console.error("QORZ subscription activation failed", JSON.stringify({
        message: billingError.message, code: billingError.code, details: billingError.details, hint: billingError.hint
      }));
      const message = billingError.message || "Subscription activation failed.";
      return NextResponse.json({ error: message }, { status: 400 });
    }

    return NextResponse.json(result, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    console.error("QORZ subscription route error", error);
    return NextResponse.json({ error: "Could not activate subscription. Please try again." }, { status: 500 });
  }
}
