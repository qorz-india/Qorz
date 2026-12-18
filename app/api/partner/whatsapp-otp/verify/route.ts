import { NextRequest, NextResponse } from "next/server";
import { createHash, randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const suppliedPhone = String(body.phone || "").replace(/\D/g, "");
    const digits = suppliedPhone.length === 12 && suppliedPhone.startsWith("91")
      ? suppliedPhone.slice(2)
      : suppliedPhone;
    const otp = String(body.otp || body.code || "").replace(/\D/g, "");
    const requestedRole = String(body.partnerType || "cab_driver").toLowerCase();
    if (!["cab_driver", "spare_driver"].includes(requestedRole)) return NextResponse.json({ error: "Choose Cab Driver or Spare Driver." }, { status: 400 });

    if (!/^[6-9]\d{9}$/.test(digits) || !/^\d{6}$/.test(otp)) {
      return NextResponse.json({ error: "Please enter a valid phone number and 6-digit OTP." }, { status: 400 });
    }

    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!supabaseUrl || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Partner account service is not configured." }, { status: 503 });
    }

    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const phone = `+91${digits}`;
    const tokenHash = createHash("sha256").update(otp).digest("hex");

    const { data: tokenRow, error: lookupError } = await admin
      .from("yrel_whatsapp_verification_tokens")
      .select("id, expires_at")
      .eq("phone", phone)
      .eq("token_hash", tokenHash)
      .is("consumed_at", null)
      .order("created_at", { ascending: false })
      .limit(1)
      .maybeSingle();

    if (lookupError) throw lookupError;
    if (!tokenRow) {
      return NextResponse.json({ error: "Invalid or expired OTP." }, { status: 400 });
    }
    if (new Date(tokenRow.expires_at).getTime() < Date.now()) {
      return NextResponse.json({ error: "OTP expired. Please request a new one." }, { status: 400 });
    }

    // Consume atomically so the same OTP cannot create multiple sessions.
    const { data: consumed, error: consumeError } = await admin
      .from("yrel_whatsapp_verification_tokens")
      .update({ consumed_at: new Date().toISOString() })
      .eq("id", tokenRow.id)
      .is("consumed_at", null)
      .select("id")
      .maybeSingle();
    if (consumeError) throw consumeError;
    if (!consumed) {
      return NextResponse.json({ error: "This OTP has already been used. Please request a new one." }, { status: 400 });
    }

    const anon = createClient(supabaseUrl, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });

    let user: any = null;
    for (let page = 1; page <= 10; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) throw error;
      user = data.users.find((item) => String(item.phone || "").replace(/\D/g, "").slice(-10) === digits) || null;
      if (user || data.users.length < 1000) break;
    }

    if (user?.user_metadata?.account_type && user.user_metadata.account_type !== "partner") {
      return NextResponse.json({ error: "This mobile number belongs to a different QORZ account type." }, { status: 403 });
    }

    // Supabase password sign-in is used only to establish the verified phone session.
    const temporaryPassword = randomBytes(32).toString("hex");
    if (user) {
      const { data, error } = await admin.auth.admin.updateUserById(user.id, {
        password: temporaryPassword,
        phone_confirm: true,
        user_metadata: {
          ...user.user_metadata,
          account_type: "partner",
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
          account_type: "partner",
          phone,
          phone_verified: true
        }
      });
      if (error) throw error;
      user = data.user;
    }

    // Create a minimal pending Partner profile immediately after phone verification.
    // Vehicle, licence, address and document fields remain optional until KYC is completed.
    const { error: profileError } = await admin.from("driver_profiles").upsert({
      user_id: user.id,
      driver_type: requestedRole,
      approval_status: "pending",
      phone,
      is_online: false,
      is_active: true
    }, { onConflict: "user_id", ignoreDuplicates: true });
    if (profileError) throw profileError;

    const { error: applicationError } = await admin.from("partner_applications").upsert({
      user_id: user.id,
      phone,
      partner_type: requestedRole,
      application_status: "account_created",
      approval_status: "pending"
    }, { onConflict: "user_id", ignoreDuplicates: true });
    if (applicationError) throw applicationError;

    const { data: signedIn, error: signInError } = await anon.auth.signInWithPassword({
      phone,
      password: temporaryPassword
    });
    if (signInError || !signedIn.session) {
      throw signInError || new Error("Could not create Partner session.");
    }

    return NextResponse.json({
      message: "Phone verified.",
      phone,
      session: signedIn.session,
      userId: user.id
    });
  } catch (error) {
    console.error("QORZ Partner WhatsApp OTP verification/session error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to verify Partner WhatsApp OTP or sign in right now. Please try again." }, { status: 500 });
  }
}
