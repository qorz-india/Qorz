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
    if (!url || !anonKey || !serviceKey) return NextResponse.json({ error: "Partner service is not configured." }, { status: 503 });

    const auth = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const [profile, application] = await Promise.all([
      admin.from("driver_profiles").select("user_id,is_online,is_active,is_blocked,approval_status").eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications").select("user_id").eq("user_id", user.id).maybeSingle()
    ]);
    if (profile.error) throw profile.error;
    if (application.error) throw application.error;
    if (!profile.data && !application.data) return NextResponse.json({ error: "This account is not a QORZ Partner account." }, { status: 403 });
    if (profile.data?.is_online !== true || profile.data?.is_active === false || profile.data?.is_blocked === true) {
      return NextResponse.json({ bookings: [] }, { headers: { "Cache-Control": "no-store" } });
    }

    const userClient = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { headers: { Authorization: "Bearer " + token } }
    });
    const { data, error } = await userClient.rpc("qorz_partner_open_bookings");
    if (error) throw error;
    return NextResponse.json({ bookings: Array.isArray(data) ? data : [] }, {
      headers: { "Cache-Control": "no-store, no-cache, must-revalidate", "Pragma": "no-cache" }
    });
  } catch (error) {
    console.error("QORZ pending Hero bookings recovery failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not recover pending bookings. Please retry." }, { status: 500 });
  }
}

export async function POST(request: NextRequest) {
  let action = "unknown";
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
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

    action = String(body.action || "");
    if (action === "register") {
      const fcmToken = String(body.fcm_token || "").trim();
      if (!fcmToken) return NextResponse.json({ error: "fcm_token is required." }, { status: 400 });
      const { error } = await admin.from("partner_push_tokens").upsert({
        user_id: user.id, token: fcmToken, platform: "android", updated_at: new Date().toISOString()
      }, { onConflict: "token" });
      if (error) throw error;
      return NextResponse.json({ ok: true, registered: true });
    }

    if (action === "presence") {
      const online = body.online === true;
      const update: Record<string, unknown> = { is_online: online, last_seen_at: new Date().toISOString() };
      if (online) {
        const lat = Number(body.latitude);
        const lng = Number(body.longitude);
        if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
          return NextResponse.json({ error: "A valid live GPS location is required before going online." }, { status: 400 });
        }
        const { data: profile, error: profileError } = await admin.from("driver_profiles")
          .select("user_id,is_active,is_blocked,driver_type,approval_status,kyc_status,identity_verification_status,vehicle_documents_status,first_activation_deposit_status,rc_expiry_date,insurance_expiry_date,fitness_expiry_date,road_tax_expiry_date,permit_expiry_date").eq("user_id", user.id).maybeSingle();
        if (profileError) throw profileError;
        if (!profile) return NextResponse.json({ error: "Complete your Hero profile before going online." }, { status: 403 });
        if (profile.is_active === false || profile.is_blocked === true) return NextResponse.json({ error: "Your QORZ Hero account is not eligible to go online." }, { status: 403 });
        const legacyApproved = profile.kyc_status === "not_submitted" && ["approved", "verified"].includes(String(profile.approval_status || "").toLowerCase());
        if (!legacyApproved) {
          if (profile.identity_verification_status !== "auto_approved" || !["approved", "verified"].includes(String(profile.approval_status || "").toLowerCase())) {
            return NextResponse.json({ error: "Your identity verification is pending Admin approval. Dashboard access will be enabled after identity approval." }, { status: 403 });
          }
          if (profile.driver_type !== "spare_driver") {
            const today = new Date().toLocaleDateString("en-CA", { timeZone: "Asia/Kolkata" });
            const expiryDates = [profile.rc_expiry_date,profile.insurance_expiry_date,profile.fitness_expiry_date,profile.road_tax_expiry_date,profile.permit_expiry_date];
            const missingExpiry = expiryDates.some(value => !value);
            const expiredExpiry = expiryDates.some(value => value && String(value) < today);
            if (profile.vehicle_documents_status !== "approved" || missingExpiry || expiredExpiry) {
              if (missingExpiry || expiredExpiry) {
                await admin.from("driver_profiles").update({
                  vehicle_documents_status: expiredExpiry ? "expired" : "admin_review",
                  duty_eligibility_status: "blocked",
                  is_online: false
                }).eq("user_id", user.id);
              }
              return NextResponse.json({ error: expiredExpiry
                ? "One or more vehicle documents have expired. Update them and wait for Admin approval before going Online."
                : "Your vehicle documents are pending, incomplete or under review. You can use your Dashboard, but Online duty is locked until all vehicle documents are approved." }, { status: 403 });
            }
          }
        }
        if (String(profile.first_activation_deposit_status || "not_paid") !== "paid") {
          return NextResponse.json({ error: "Complete your first ₹350 wallet recharge before going Online." }, { status: 402 });
        }
        const { data: wallet, error: walletError } = await admin.from("driver_wallets")
          .select("balance,is_online_blocked").eq("driver_user_id", user.id).maybeSingle();
        if (walletError) throw walletError;
        if (wallet?.is_online_blocked === true || Number(wallet?.balance ?? 0) < -200) {
          return NextResponse.json({ error: "Wallet balance is insufficient. Recharge before going online." }, { status: 403 });
        }
        const now = new Date().toISOString();
        update.current_lat = lat;
        update.current_lng = lng;
        const bearing = Number(body.bearing);
        const speed = Number(body.speed);
        if (Number.isFinite(bearing)) update.current_bearing = ((bearing % 360) + 360) % 360;
        if (Number.isFinite(speed) && speed >= 0) update.current_speed = speed;
        update.location_updated_at = now;
      }
      const { error: presenceError } = await admin.from("driver_profiles").update(update).eq("user_id", user.id);
      if (presenceError) throw presenceError;
      return NextResponse.json({ ok: true, is_online: online });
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
      if (error) {
        const message = String(error.message || "").toLowerCase();
        // Keep database/RPC internals out of the Hero UI. A booking race is an
        // expected conflict, not a raw server error that should be shown to users.
        const friendly = message.includes("no longer available") || message.includes("already accepted") || message.includes("not available")
          ? "This booking is no longer available. Another Hero may have accepted it, or the booking was cancelled. Refresh your booking list."
          : action === "accept"
            ? "Could not accept this booking right now. Refresh your booking list and try again."
            : "Could not update this booking right now. Please try again.";
        return NextResponse.json({ error: friendly, code: "BOOKING_ACTION_CONFLICT" }, { status: 409 });
      }
      return NextResponse.json({ ok: true, action, result: data });
    }

    return NextResponse.json({ error: "Unsupported action." }, { status: 400 });
  } catch (error) {
    const detail = error && typeof error === "object"
      ? error as { message?: unknown; code?: unknown; details?: unknown; hint?: unknown }
      : null;
    console.error("QORZ native push/action endpoint failed", {
      action,
      code: typeof detail?.code === "string" ? detail.code : undefined,
      message: typeof detail?.message === "string" ? detail.message : error instanceof Error ? error.message : String(error),
      details: typeof detail?.details === "string" ? detail.details : undefined,
      hint: typeof detail?.hint === "string" ? detail.hint : undefined,
    });
    return NextResponse.json({ error: "Could not process the native Hero request." }, { status: 500 });
  }
}
