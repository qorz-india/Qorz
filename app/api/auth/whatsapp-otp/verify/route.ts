import { NextRequest, NextResponse } from "next/server";
import { randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const digits = String(body.phone || "").replace(/\D/g, "").slice(-10);
    const otp = String(body.otp || "").trim();
    const reqId = String(body.reqId || "").trim();

    if (!/^[6-9]\d{9}$/.test(digits) || !/^\d{6}$/.test(otp) || !reqId) {
      return NextResponse.json({ error: "Enter your mobile number and the 6-digit WhatsApp OTP." }, { status: 400 });
    }

    const widgetId = (process.env.MSG91_WIDGET_ID || process.env.NEXT_PUBLIC_MSG91_WIDGET_ID)?.trim();
    const tokenAuth = (process.env.MSG91_OTP_WIDGET_TOKEN || process.env.MSG91_TOKEN_AUTH || process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH)?.trim();
    const authkey = (process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY)?.trim();
    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;

    if (!widgetId || !tokenAuth || !authkey || !supabaseUrl || !anonKey || !serviceKey) {
      return NextResponse.json({
        error: "MSG91 OTP or customer account service is not fully configured. Check Vercel environment variables."
      }, { status: 503 });
    }

    const verifyOtpResponse = await fetch("https://api.msg91.com/api/v5/widget/verifyOtp", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ widgetId, reqId, otp, tokenAuth }),
      cache: "no-store"
    });
    const verifyOtpResult = await verifyOtpResponse.json().catch(() => ({}));
    if (!verifyOtpResponse.ok || verifyOtpResult?.type !== "success" || typeof verifyOtpResult?.message !== "string") {
      const detail = String(verifyOtpResult?.message || verifyOtpResult?.error || "The OTP is invalid or expired.").slice(0, 220);
      return NextResponse.json({ error: detail }, { status: 400 });
    }

    const accessToken = verifyOtpResult.message;
    const accessResponse = await fetch("https://api.msg91.com/api/v5/widget/verifyAccessToken", {
      method: "POST",
      headers: { "Content-Type": "application/json", authkey },
      body: JSON.stringify({ "access-token": accessToken }),
      cache: "no-store"
    });
    const accessResult = await accessResponse.json().catch(() => ({}));
    const verifiedDigits = String(accessResult?.message || "").replace(/\D/g, "").slice(-10);
    if (!accessResponse.ok || accessResult?.type !== "success" || verifiedDigits !== digits) {
      console.error("QORZ MSG91 access-token validation failed", {
        status: accessResponse.status,
        type: accessResult?.type || null
      });
      return NextResponse.json({ error: "MSG91 could not confirm the verified mobile number. Please request a new OTP." }, { status: 401 });
    }

    const phone = `+91${digits}`;
    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const publicAuth = createClient(supabaseUrl, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });

    let user: any = null;
    for (let page = 1; page <= 10; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) throw error;
      user = data.users.find((item) => String(item.phone || "").replace(/\D/g, "").slice(-10) === digits) || null;
      if (user || data.users.length < 1000) break;
    }

    if (user?.user_metadata?.account_type && user.user_metadata.account_type !== "customer") {
      return NextResponse.json({ error: "This number belongs to a different QORZ account type." }, { status: 403 });
    }

    const temporaryPassword = randomBytes(32).toString("hex");
    if (user) {
      const { data, error } = await admin.auth.admin.updateUserById(user.id, {
        password: temporaryPassword,
        phone_confirm: true,
        user_metadata: { ...user.user_metadata, account_type: "customer", phone, phone_verified: true }
      });
      if (error) throw error;
      user = data.user;
    } else {
      const { data, error } = await admin.auth.admin.createUser({
        phone,
        phone_confirm: true,
        password: temporaryPassword,
        user_metadata: { account_type: "customer", phone, phone_verified: true }
      });
      if (error) throw error;
      user = data.user;
    }

    const { data: signedIn, error: signInError } = await publicAuth.auth.signInWithPassword({
      phone,
      password: temporaryPassword
    });
    if (signInError || !signedIn.session) {
      throw signInError || new Error("Could not create customer session.");
    }

    return NextResponse.json({ session: signedIn.session, userId: user.id });
  } catch (error) {
    console.error("QORZ MSG91 WhatsApp OTP verify/session error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "OTP verification or customer sign-in could not be completed. Please try again." }, { status: 500 });
  }
}
