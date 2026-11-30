import { NextRequest, NextResponse } from "next/server";
import { createHmac } from "node:crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const digits = String(body.phone || "").replace(/\\D/g, "");
    const passcode = String(body.passcode || "");
    if (!/^[6-9]\\d{9}$/.test(digits) || !/^\\d{4}$/.test(passcode)) {
      return NextResponse.json({ error: "Enter your 10-digit mobile number and 4-digit passcode." }, { status: 400 });
    }
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Partner login is not configured." }, { status: 503 });
    }
    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const phone = `+91${digits}`;
    let partner: any = null;
    for (let page = 1; page <= 10; page++) {
      const { data, error } = await admin.auth.admin.listUsers({ page, perPage: 1000 });
      if (error) throw error;
      partner = data.users.find(user => user.phone === phone && user.user_metadata?.account_type === "partner") || null;
      if (partner || data.users.length < 1000) break;
    }
    if (!partner?.email) {
      return NextResponse.json({ error: "No Partner account found for this mobile number. Please register first." }, { status: 404 });
    }
    const password = createHmac("sha256", serviceKey).update(phone + ":" + passcode).digest("hex");
    const client = createClient(url, anonKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: signedIn, error: signInError } = await client.auth.signInWithPassword({
      email: partner.email,
      password
    });
    if (signInError || !signedIn.session) {
      return NextResponse.json({ error: "Incorrect 4-digit passcode. Please try again." }, { status: 401 });
    }
    if (!partner.phone_confirmed_at) {
      const { error: confirmError } = await admin.auth.admin.updateUserById(partner.id, {
        phone_confirm: true,
        user_metadata: { ...partner.user_metadata, phone_verified: false, account_type: "partner" }
      });
      if (confirmError) throw confirmError;
    }
    return NextResponse.json({ session: signedIn.session });
  } catch (error) {
    console.error("YREL Partner passcode login error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not sign in. Please try again." }, { status: 500 });
  }
}
