import { NextRequest, NextResponse } from "next/server";
import { randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const suppliedPhone = String(body.phone || "").replace(/\D/g, "");
    const digits = suppliedPhone.length === 12 && suppliedPhone.startsWith("91")
      ? suppliedPhone.slice(2) : suppliedPhone;
    const accessToken = String(body.accessToken || "").trim();

    const phoneIsValid = /^[6-9]\\d{9}$/.test(digits);
    const tokenParts = accessToken.split(".");
    const tokenIsJwt = tokenParts.length === 3 && tokenParts.every((part) => part.length > 0);

    // Log metadata only; never log the phone number or token.
    if (!phoneIsValid || !tokenIsJwt || accessToken.length > 4096) {
      console.warn("QORZ MSG91 request rejected before upstream verification", {
        phoneDigits: digits.length,
        phoneIsValid,
        accessTokenLength: accessToken.length,
        jwtSegments: tokenParts.length,
        jwtShapeValid: tokenIsJwt
      });
      return NextResponse.json({
        error: !phoneIsValid
          ? "INVALID_CUSTOMER_PHONE: Enter a valid 10-digit Indian mobile number."
          : "INVALID_MSG91_ACCESS_TOKEN: MSG91 did not return a valid JWT access token. Please retry SMS verification.",
        code: !phoneIsValid ? "INVALID_CUSTOMER_PHONE" : "INVALID_MSG91_ACCESS_TOKEN"
      }, { status: 400 });
    }

    const authKey = process.env.MSG91_OTP_AUTH_KEY?.trim();
    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!authKey || !supabaseUrl || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Customer authentication service is not configured." }, { status: 503 });
    }

    const upstream = await fetch("https://control.msg91.com/api/v5/widget/verifyAccessToken", {
      method: "POST",
      headers: { "Content-Type": "application/json", "Accept": "application/json" },
      body: JSON.stringify({ authkey: authKey, "access-token": accessToken }),
      cache: "no-store",
      signal: AbortSignal.timeout(12000)
    });
    const result = await upstream.json().catch(() => ({}));
    if (!upstream.ok || result?.type !== "success") {
      console.warn("QORZ MSG91 access-token verification rejected", {
        status: upstream.status,
        type: typeof result?.type === "string" ? result.type : null,
        code: typeof result?.code === "string" ? result.code : null,
        hasError: Boolean(result?.hasError),
        errorCategory: typeof result?.message === "string" ? result.message.slice(0, 80) : null
      });
      return NextResponse.json({
        error: "MSG91_ACCESS_TOKEN_REJECTED: OTP was accepted by the widget, but MSG91 server-side token verification failed. Check MSG91 authkey/IP restrictions and widget token configuration.",
        code: "MSG91_ACCESS_TOKEN_REJECTED"
      }, { status: 401 });
    }

    const verifiedIdentifier = String(result?.message || "").replace(/\D/g, "");
    if (verifiedIdentifier.slice(-10) !== digits) {
      return NextResponse.json({ error: "The verified mobile number does not match." }, { status: 403 });
    }

    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const anon = createClient(supabaseUrl, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const phone = \`+91\${digits}\`;

    let user: any = null;
    for (let page = 1; page <= 10; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) throw error;
      user = data.users.find((item) => String(item.phone || "").replace(/\D/g, "").slice(-10) === digits) || null;
      if (user || data.users.length < 1000) break;
    }

    if (user?.user_metadata?.account_type && user.user_metadata.account_type !== "customer") {
      return NextResponse.json({ error: "This mobile number belongs to a different QORZ account type." }, { status: 403 });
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

    const { data: signedIn, error: signInError } = await anon.auth.signInWithPassword({
      phone, password: temporaryPassword
    });
    if (signInError || !signedIn.session) throw signInError || new Error("Could not create customer session.");

    return NextResponse.json({
      message: "Phone verified.",
      phone,
      session: signedIn.session,
      userId: user.id
    }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    console.error("QORZ MSG91 OTP verification/session error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to verify OTP or sign in right now. Please try again." }, { status: 500 });
  }
}
