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
    if (!/^[6-9]\d{9}$/.test(digits)) return NextResponse.json({ error: "Enter a valid 10-digit Indian mobile number." }, { status: 400 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL, anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const widgetId = (process.env.MSG91_WIDGET_ID || "").trim();
    const tokenAuth = (
      process.env.MSG91_TOKEN_AUTH ||
      process.env.MSG91_WIDGET_TOKEN_AUTH ||
      process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH ||
      process.env.MSG91_OTP_WIDGET_TOKEN ||
      ""
    ).trim();
    if (!url || !anon || !widgetId || !tokenAuth) return NextResponse.json({ error: "MSG91 OTP service is not configured." }, { status: 503 });
    const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data, error } = await auth.auth.getUser(token);
    if (error || !data.user || (data.user.app_metadata?.account_type !== "partner" && data.user.user_metadata?.account_type !== "partner"))
      return NextResponse.json({ error: "Valid Hero session required." }, { status: 401 });
    const upstream = await fetch("https://api.msg91.com/api/v5/widget/sendOtp", {
      method: "POST", headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ widgetId, identifier: "91" + digits, tokenAuth }), cache: "no-store"
    });
    const result = await upstream.json().catch(() => ({}));
    if (!upstream.ok || result?.type !== "success" || typeof result?.message !== "string")
      return NextResponse.json({ error: String(result?.message || "Could not send MSG91 OTP.") }, { status: 502 });
    return NextResponse.json({ reqId: result.message, phone: "+91" + digits, message: "WhatsApp OTP sent.", expiresInSeconds: 900 });
  } catch (e) {
    console.error("Hero phone-change OTP send failed", e instanceof Error ? e.message : "Unknown");
    return NextResponse.json({ error: "Could not send MSG91 OTP. Please retry." }, { status: 500 });
  }
}
