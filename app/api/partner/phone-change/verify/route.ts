import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });
    const body = await request.json();
    const digits = String(body.phone || "").replace(/\D/g, "").slice(-10);
    const otp = String(body.otp || "").trim(), reqId = String(body.reqId || "").trim();
    if (!/^[6-9]\d{9}$/.test(digits) || !/^\d{6}$/.test(otp) || !reqId)
      return NextResponse.json({ error: "Enter a valid mobile number and 6-digit OTP." }, { status: 400 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL, anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const service = process.env.SUPABASE_SERVICE_ROLE_KEY, widgetId = process.env.MSG91_WIDGET_ID?.trim();
    const tokenAuth = (
      process.env.MSG91_TOKEN_AUTH ||
      process.env.MSG91_WIDGET_TOKEN_AUTH ||
      process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH ||
      process.env.MSG91_OTP_WIDGET_TOKEN ||
      ""
    ).trim();
    const authkey = (process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY || "").trim();
    if (!url || !anon || !service || !widgetId || !tokenAuth || !authkey)
      return NextResponse.json({ error: "MSG91 OTP verification service is not configured." }, { status: 503 });
    const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data, error } = await auth.auth.getUser(token);
    const user = data.user;
    if (error || !user || (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner"))
      return NextResponse.json({ error: "Valid Hero session required." }, { status: 401 });
    const vr = await fetch("https://api.msg91.com/api/v5/widget/verifyOtp", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ widgetId, reqId, otp, tokenAuth }), cache: "no-store"
    });
    const vj = await vr.json().catch(() => ({}));
    if (!vr.ok || vj?.type !== "success" || typeof vj?.message !== "string")
      return NextResponse.json({ error: "OTP is invalid or expired." }, { status: 400 });
    const ar = await fetch("https://api.msg91.com/api/v5/widget/verifyAccessToken", {
      method: "POST", headers: { "Content-Type": "application/json", authkey },
      body: JSON.stringify({ "access-token": vj.message }), cache: "no-store"
    });
    const aj = await ar.json().catch(() => ({}));
    const verified = String(aj?.message || "").replace(/\D/g, "").slice(-10);
    if (!ar.ok || aj?.type !== "success" || verified !== digits)
      return NextResponse.json({ error: "Could not confirm the verified mobile number." }, { status: 401 });
    const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false } });
    const phone = "+91" + digits;
    const { data: users, error: listError } = await admin.auth.admin.listUsers({ page: 1, perPage: 1000 });
    if (listError) throw listError;
    const duplicate = users.users.find(u => u.id !== user.id && String(u.phone || "").replace(/\D/g, "").slice(-10) === digits);
    if (duplicate) return NextResponse.json({ error: "This mobile number is already linked to another QORZ account." }, { status: 409 });
    const { error: updateAuthError } = await admin.auth.admin.updateUserById(user.id, {
      phone, phone_confirm: true, user_metadata: { ...user.user_metadata, phone, phone_verified: true }
    });
    if (updateAuthError) throw updateAuthError;
    const [profileUpdate, appUpdate] = await Promise.all([
      admin.from("driver_profiles").update({ phone }).eq("user_id", user.id),
      admin.from("partner_applications").update({ phone }).eq("user_id", user.id)
    ]);
    if (profileUpdate.error) throw profileUpdate.error;
    if (appUpdate.error) throw appUpdate.error;
    return NextResponse.json({ ok: true, phone, message: "Mobile number updated and verified." });
  } catch (e) {
    console.error("Hero phone-change OTP verification failed", e instanceof Error ? e.message : "Unknown");
    return NextResponse.json({ error: "Could not update mobile number. Please try again." }, { status: 500 });
  }
}
