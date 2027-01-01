import { NextRequest, NextResponse } from "next/server";
import { randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const normalizeDigits = (value: unknown) => String(value || "").replace(/\D/g, "").slice(-10);

export async function POST(request: NextRequest) {
  let authStage: "msg91" | "qorz_signin" = "msg91";
  try {
    const body = await request.json();
    const digits = normalizeDigits(body.phone);
    const accessToken = String(body.accessToken || "").trim();
    const accountType = String(body.accountType || "");
    if (!/^[6-9]\d{9}$/.test(digits) || accessToken.length < 20 || !["customer", "partner"].includes(accountType)) {
      return NextResponse.json({ error: "A valid mobile number, MSG91 token and account type are required." }, { status: 400 });
    }

    const authkey = (process.env.MSG91_OTP_AUTH_KEY || process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY || "").trim();
    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!authkey || !supabaseUrl || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "MSG91 server verification or Supabase is not configured. Add MSG91_AUTH_KEY and the Supabase server keys in Vercel." }, { status: 503 });
    }

    const verification = await fetch("https://api.msg91.com/api/v5/widget/verifyAccessToken", {
      method: "POST",
      headers: { "Content-Type": "application/json", authkey },
      body: JSON.stringify({ "access-token": accessToken }),
      cache: "no-store"
    });
    const verified = await verification.json().catch(() => ({}));
    const verifiedDigits = normalizeDigits(verified?.message);
    if (!verification.ok || verified?.type !== "success" || verifiedDigits !== digits) {
      console.warn("QORZ MSG91 access token rejected", { status: verification.status, type: verified?.type || null });
      return NextResponse.json({ error: "MSG91 could not verify this mobile number. Please complete OTP verification again." }, { status: 401 });
    }

    authStage = "qorz_signin";
    const phone = `+91${digits}`;
    const admin = createClient(supabaseUrl, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const publicAuth = createClient(supabaseUrl, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    let user: any = null;
    for (let page = 1; page <= 10; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) throw error;
      user = data.users.find((item) => normalizeDigits(item.phone) === digits) || null;
      if (user || data.users.length < 1000) break;
    }

    if (user?.user_metadata?.account_type && user.user_metadata.account_type !== accountType) {
      return NextResponse.json({ error: "This mobile number belongs to a different QORZ account type." }, { status: 403 });
    }
    if (accountType === "partner" && user && user.user_metadata?.account_type !== "partner") {
      return NextResponse.json({ error: "This mobile number is already used by another QORZ account type." }, { status: 403 });
    }
    const partnerType = String(body.partnerType || "");
    if (accountType === "partner" && !user && !["cab_driver", "spare_driver"].includes(partnerType)) {
      return NextResponse.json({ error: "Choose Cab Driver or Spare Driver to create your Hero account." }, { status: 400 });
    }

    const temporaryPassword = randomBytes(32).toString("hex");
    // Existing accounts may be retries after a partial onboarding write.
    const storedPartnerType = String(user?.user_metadata?.partner_type || "");
    const onboardingRole = ["cab_driver", "spare_driver"].includes(storedPartnerType) ? storedPartnerType : partnerType;
    if (user) {
      const { data, error } = await admin.auth.admin.updateUserById(user.id, {
        password: temporaryPassword,
        phone_confirm: true,
        user_metadata: { ...user.user_metadata, account_type: accountType, phone, phone_verified: true }
      });
      if (error) throw error;
      user = data.user;
    } else {
      const { data, error } = await admin.auth.admin.createUser({
        phone, phone_confirm: true, password: temporaryPassword,
        user_metadata: {
          account_type: accountType, phone, phone_verified: true,
          ...(accountType === "partner" ? { partner_type: partnerType } : {})
        }
      });
      if (error) throw error;
      user = data.user;
    }

    if (accountType === "partner" && ["cab_driver", "spare_driver"].includes(onboardingRole)) {
      const { error: profileError } = await admin.from("driver_profiles").upsert({
        user_id: user.id,
        driver_type: onboardingRole,
        approval_status: "pending",
        phone,
        is_online: false,
        is_active: true
      }, { onConflict: "user_id", ignoreDuplicates: true });
      if (profileError) throw profileError;

      const { error: applicationError } = await admin.from("partner_applications").upsert({
        user_id: user.id,
        phone,
        partner_type: onboardingRole,
        application_status: "account_created",
        approval_status: "pending"
      }, { onConflict: "user_id", ignoreDuplicates: true });
      if (applicationError) throw applicationError;
    }

    const { data: signedIn, error: signInError } = await publicAuth.auth.signInWithPassword({ phone, password: temporaryPassword });
    if (signInError || !signedIn.session) throw signInError || new Error("Could not create a verified QORZ session.");
    return NextResponse.json({ session: signedIn.session, userId: user.id, accountType });
  } catch (error) {
    console.error("QORZ MSG91 Widget verification/session error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: authStage === "msg91" ? "MSG91_TOKEN_VERIFY_FAILED" : "QORZ_SIGN_IN_FAILED", stage: authStage }, { status: 500 });
  }
}
