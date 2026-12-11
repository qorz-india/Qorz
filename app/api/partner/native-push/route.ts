import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Partner sign-in required." }, { status: 401 });
    const body = await request.json().catch(() => ({}));
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Partner service is not configured." }, { status: 503 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const [profile, application] = await Promise.all([
      admin.from("driver_profiles").select("user_id").eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications").select("user_id").eq("user_id", user.id).maybeSingle()
    ]);
    if (profile.error) throw profile.error;
    if (application.error) throw application.error;
    if (!profile.data && !application.data) return NextResponse.json({ error: "This account is not a QORZ Partner account." }, { status: 403 });

    const action = String(body.action || "");
    if (action === "register") {
      const fcmToken = String(body.fcm_token || "").trim();
      if (!fcmToken) return NextResponse.json({ error: "fcm_token is required." }, { status: 400 });
      const { error } = await admin.from("partner_push_tokens").upsert({
        user_id: user.id, token: fcmToken, platform: "android", updated_at: new Date().toISOString()
      }, { onConflict: "token" });
      if (error) throw error;
      return NextResponse.json({ ok: true, registered: true });
    }

    if (action === "accept" || action === "reject") {
      const bookingId = String(body.booking_id || "").trim();
      if (!bookingId) return NextResponse.json({ error: "booking_id is required." }, { status: 400 });
      const userClient = createClient(url, anonKey, {
        auth: { autoRefreshToken: false, persistSession: false },
        global: { headers: { Authorization: "Bearer " + token } }
      });
      const rpc = action === "accept" ? "qorz_partner_accept_booking" : "qorz_partner_decline_booking";
      const { data, error } = await userClient.rpc(rpc, { p_booking_id: bookingId });
      if (error) return NextResponse.json({ error: error.message }, { status: 409 });
      return NextResponse.json({ ok: true, action, result: data });
    }

    return NextResponse.json({ error: "Unsupported action." }, { status: 400 });
  } catch (error) {
    console.error("QORZ native push/action endpoint:", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not process the native Hero request." }, { status: 500 });
  }
}
