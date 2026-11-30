import { NextRequest, NextResponse } from "next/server";
import { randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const normalizeDigits = (value: unknown) =>
  String(value || "").replace(/\\D/g, "").slice(-10);

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const digits = normalizeDigits(body.phone);
    const accessToken = String(body.accessToken || body["access-token"] || "").trim();
    const accountType = String(body.accountType || "");

    if (!/^[6-9]\\d{9}$/.test(digits) || accessToken.length < 20 ||
        !["customer", "partner"].includes(accountType)) {
      return NextResponse.json(
        { error: "A valid Indian mobile number, MSG91 access token and account type are required." },
        { status: 400 }
      );
    }

    const authkey = (process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY || "").trim();
    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;

    if (!authkey || !supabaseUrl || !anonKey || !serviceKey) {
      return NextResponse.json(
        { error: "Server authentication is not configured. Check MSG91_AUTH_KEY and Supabase server environment variables." },
        { status: 503 }
      );
    }

    // MSG91's current Verify Access Token documentation specifies api.msg91.com.
    // The authkey and access token are kept server-side and are never logged.
    const verification = await fetch(
      "https://api.msg91.com/api/v5/widget/verifyAccessToken",
      {
        method: "POST",
        headers: { "Content-Type": "application/json", authkey },
        body: JSON.stringify({ "access-token": accessToken }),
        cache: "no-store"
      }
    );
    const verified = await verification.json().catch(() => ({}));
    const verifiedDigits = normalizeDigits(verified?.message);

    if (!verification.ok || verified?.type !== "success" || verifiedDigits !== digits) {
      return NextResponse.json(
        { error: "MSG91 could not verify this mobile number. Please complete the Widget OTP again." },
        { status: 401 }
      );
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
      user = data.users.find((item) => normalizeDigits(item.phone) === digits) || null;
      if (user || data.users.length < 1000) break;
    }

    if (user?.user_metadata?.account_type &&
        user.user_metadata.account_type !== accountType) {
      return NextResponse.json(
        { error: "This mobile number belongs to a different YREL account type." },
        { status: 403 }
      );
    }

    if (accountType === "partner" &&
        (!user || user.user_metadata?.account_type !== "partner")) {
      return NextResponse.json(
        { error: "This mobile number is not registered as a YREL Partner." },
        { status: 404 }
      );
    }

    // Supabase Auth currently issues the browser session through password sign-in.
    // The password is random, never returned to the client, and replaced on each
    // successful, independently MSG91-verified login.
    const temporaryPassword = randomBytes(32).toString("hex");
    if (user) {
      const { data, error } = await admin.auth.admin.updateUserById(user.id, {
        password: temporaryPassword,
        phone_confirm: true,
        user_metadata: {
          ...user.user_metadata,
          account_type: accountType,
          phone,
          phone_verified: true
        }
      });
      if (error) throw error;
      user = data.user;
    } else {
      const { data, error } = await admin.auth.admin.createUser({
        phone,
        phone_confirm: true,
        password: temporaryPassword,
        user_metadata: {
          account_type: accountType,
          phone,
          phone_verified: true
        }
      });
      if (error) throw error;
      user = data.user;
    }

    const { data: signedIn, error: signInError } =
      await publicAuth.auth.signInWithPassword({ phone, password: temporaryPassword });

    if (signInError || !signedIn.session) {
      throw signInError || new Error("Could not create the verified YREL session.");
    }

    return NextResponse.json({
      success: true,
      session: signedIn.session,
      userId: user.id,
      phone,
      phoneVerified: true,
      accountType
    });
  } catch (error) {
    console.error(
      "YREL MSG91 Widget verification/session error:",
      error instanceof Error ? error.message : "Unknown error"
    );
    return NextResponse.json(
      { error: "MSG91 verification or YREL sign-in failed. Please try again." },
      { status: 500 }
    );
  }
}
