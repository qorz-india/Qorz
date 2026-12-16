import { NextRequest, NextResponse } from "next/server";
import { createHash, randomInt } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const OTP_TTL_MINUTES = 10;
const RESEND_COOLDOWN_SECONDS = 60;
// MSG91 SMS > Templates > qorz_auth. Keep this ID configurable for future template versions.
const DEFAULT_MSG91_SMS_TEMPLATE_ID = "6b22659a8ddd5febb4004ea3";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const supplied = String(body.phone || "").replace(/\D/g, "");
    const digits = supplied.length === 12 && supplied.startsWith("91") ? supplied.slice(2) : supplied;
    if (!/^[6-9]\d{9}$/.test(digits)) {
      return NextResponse.json({ error: "Enter a valid 10-digit Indian mobile number." }, { status: 400 });
    }

    const authKey = (process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY)?.trim();
    const templateId = (process.env.MSG91_SMS_TEMPLATE_ID || DEFAULT_MSG91_SMS_TEMPLATE_ID).trim();
    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!authKey || !templateId || !supabaseUrl || !serviceKey) {
      return NextResponse.json({ error: "SMS fallback is not configured. Check MSG91_AUTH_KEY and Supabase server settings." }, { status: 503 });
    }

    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const phone = `+91${digits}`;
    const { data: previous, error: previousError } = await admin
      .from("yrel_whatsapp_verification_tokens")
      .select("created_at")
      .eq("phone", phone)
      .is("consumed_at", null)
      .order("created_at", { ascending: false })
      .limit(1)
      .maybeSingle();
    if (previousError) throw previousError;
    if (previous?.created_at) {
      const elapsed = (Date.now() - new Date(previous.created_at).getTime()) / 1000;
      if (elapsed < RESEND_COOLDOWN_SECONDS) {
        return NextResponse.json({ error: `Please wait ${Math.ceil(RESEND_COOLDOWN_SECONDS - elapsed)} seconds before requesting SMS OTP.` }, { status: 429 });
      }
    }

    const otp = String(randomInt(100000, 1000000));
    const tokenHash = createHash("sha256").update(otp).digest("hex");
    const expiresAt = new Date(Date.now() + OTP_TTL_MINUTES * 60 * 1000).toISOString();
    const { error: storeError } = await admin.from("yrel_whatsapp_verification_tokens").insert({
      phone,
      token_hash: tokenHash,
      expires_at: expiresAt
    });
    if (storeError) throw storeError;

    const upstream = await fetch("https://control.msg91.com/api/v5/flow", {
      method: "POST",
      headers: {
        accept: "application/json",
        authkey: authKey,
        "content-type": "application/json"
      },
      body: JSON.stringify({
        template_id: templateId,
        recipients: [{ mobiles: `91${digits}`, var1: otp }]
      }),
      cache: "no-store",
      signal: AbortSignal.timeout(12000)
    });
    const result = await upstream.json().catch(() => ({}));
    if (!upstream.ok || result?.type !== "success") {
      await admin.from("yrel_whatsapp_verification_tokens").delete().eq("token_hash", tokenHash);
      const detail = String(result?.message || result?.error || "MSG91 did not accept the SMS request.").replace(/\b\d{6,15}\b/g, "[redacted]").slice(0, 180);
      console.error("QORZ MSG91 SMS fallback rejected", { status: upstream.status, detail });
      return NextResponse.json({ error: detail }, { status: 502 });
    }

    return NextResponse.json({
      message: "SMS OTP request accepted by MSG91.",
      requestId: result.message || "",
      expiresInSeconds: OTP_TTL_MINUTES * 60,
      deliveryNote: "Indian SMS delivery requires the template to be DLT-verified by MSG91."
    });
  } catch (error) {
    console.error("QORZ MSG91 SMS fallback error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to send SMS OTP right now. Please try again." }, { status: 500 });
  }
}
