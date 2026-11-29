import { NextRequest, NextResponse } from "next/server";
import { createHash, randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const token = String(body.token || "").trim();
    if (!/^[a-f0-9]{64}$/i.test(token)) {
      return NextResponse.json({ error: "Verification link ಅಮಾನ್ಯವಾಗಿದೆ ಅಥವಾ ಪೂರ್ಣವಾಗಿಲ್ಲ." }, { status: 400 });
    }

    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!supabaseUrl || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Customer account service is not configured." }, { status: 503 });
    }

    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const tokenHash = createHash("sha256").update(token).digest("hex");
    const { data: phone, error: consumeError } = await admin.rpc(
      "consume_yrel_whatsapp_verification_token",
      { p_token_hash: tokenHash }
    );
    if (consumeError) throw consumeError;
    if (typeof phone !== "string" || !/^\+91[6-9]\d{9}$/.test(phone)) {
      return NextResponse.json({
        error: "ಈ verification link ಅವಧಿ ಮುಗಿದಿದೆ ಅಥವಾ ಈಗಾಗಲೇ ಬಳಸಲಾಗಿದೆ. ಹೊಸ ಲಿಂಕ್ ಪಡೆಯಿರಿ."
      }, { status: 400 });
    }

    const anon = createClient(supabaseUrl, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const digits = phone.replace(/\D/g, "").slice(-10);
    let user: any = null;

    for (let page = 1; page <= 10; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) throw error;
      user = data.users.find((item) => String(item.phone || "").replace(/\D/g, "").slice(-10) === digits) || null;
      if (user || data.users.length < 1000) break;
    }

    if (user?.user_metadata?.account_type && user.user_metadata.account_type !== "customer") {
      return NextResponse.json({ error: "ಈ ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಬೇರೆ YREL account type ಗೆ ಸೇರಿದೆ." }, { status: 403 });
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
      phone,
      password: temporaryPassword
    });
    if (signInError || !signedIn.session) throw signInError || new Error("Could not create customer session.");

    return NextResponse.json({ session: signedIn.session, userId: user.id });
  } catch (error) {
    console.error("YREL WhatsApp verification error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Verification ಪೂರ್ಣಗೊಳಿಸಲಾಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ." }, { status: 500 });
  }
}
