import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const accessToken = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!accessToken) {
      return NextResponse.json({ error: "Customer sign-in required." }, { status: 401 });
    }

    const body = await request.json().catch(() => ({}));
    const action = String(body.action || "");
    const fcmToken = String(body.fcm_token || "").trim();
    if (!["register", "unregister"].includes(action)) {
      return NextResponse.json({ error: "Unsupported push-token action." }, { status: 400 });
    }
    if (!fcmToken || fcmToken.length > 4096) {
      return NextResponse.json({ error: "A valid fcm_token is required." }, { status: 400 });
    }

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Customer push service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });
    const { data: authData, error: authError } = await auth.auth.getUser(accessToken);
    const user = authData?.user ?? null;
    if (authError || !user) {
      return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    }

    const admin = createClient(url, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });
    const userClient = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { headers: { Authorization: "Bearer " + accessToken } },
    });

    let { data: customer, error: customerError } = await admin
      .from("customers")
      .select("id,is_blocked")
      .eq("id", user.id)
      .maybeSingle();
    if (customerError) throw customerError;

    // Match the existing Customer web sign-in flow: first-time authenticated
    // Customers create their own profile under the customers.id = auth.uid()
    // RLS policy before any push-token operation is accepted.
    if (!customer) {
      const metadata = user.user_metadata || {};
      const email = user.email || null;
      const displayName = String(
        metadata.full_name || metadata.name || email?.split("@")[0] || "QORZ Customer"
      ).trim() || "QORZ Customer";
      const phone = String(user.phone || metadata.phone || "").trim();
      const { error: createError } = await userClient.from("customers").upsert({
        id: user.id,
        full_name: displayName,
        phone: phone || null,
        phone_verified: Boolean(user.phone_confirmed_at || metadata.phone_verified),
        email,
      }, { onConflict: "id" });
      if (createError) throw createError;

      const created = await admin.from("customers")
        .select("id,is_blocked")
        .eq("id", user.id)
        .maybeSingle();
      customer = created.data;
      customerError = created.error;
    }
    if (customerError) throw customerError;
    if (!customer) {
      return NextResponse.json({ error: "This account is not a QORZ Customer account." }, { status: 403 });
    }
    if (customer.is_blocked === true && action === "register") {
      return NextResponse.json({ error: "This QORZ Customer account is blocked." }, { status: 403 });
    }

    if (action === "register") {
      const { data: existingToken, error: existingTokenError } = await admin
        .from("customer_push_tokens")
        .select("user_id")
        .eq("fcm_token", fcmToken)
        .maybeSingle();
      if (existingTokenError) throw existingTokenError;
      if (existingToken && existingToken.user_id !== user.id) {
        return NextResponse.json({
          error: "This device token is still linked to another Customer account. Sign in to that account and sign out before switching accounts.",
        }, { status: 409 });
      }

      const { error } = await admin.from("customer_push_tokens").upsert({
        user_id: user.id,
        fcm_token: fcmToken,
        platform: "android",
        updated_at: new Date().toISOString(),
      }, { onConflict: "fcm_token" });
      if (error) throw error;
      return NextResponse.json({ ok: true, registered: true });
    }

    const { error } = await admin.from("customer_push_tokens")
      .delete()
      .eq("user_id", user.id)
      .eq("fcm_token", fcmToken);
    if (error) throw error;
    return NextResponse.json({ ok: true, unregistered: true });
  } catch (error) {
    console.error("QORZ Customer push-token endpoint failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not update Customer push registration." }, { status: 500 });
  }
}
