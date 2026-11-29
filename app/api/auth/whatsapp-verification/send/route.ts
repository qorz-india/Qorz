import { NextRequest, NextResponse } from "next/server";
import { createHash, randomBytes } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const TOKEN_TTL_MINUTES = 15;
const RESEND_COOLDOWN_SECONDS = 60;

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const suppliedPhone = String(body.phone || "").replace(/\D/g, "");
    const digits = suppliedPhone.length === 12 && suppliedPhone.startsWith("91")
      ? suppliedPhone.slice(2)
      : suppliedPhone;
    if (!/^[6-9]\d{9}$/.test(digits)) {
      return NextResponse.json({ error: "Please enter a valid 10-digit Indian mobile number." }, { status: 400 });
    }

    const authKey = process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY;
    const integratedNumber = String(process.env.MSG91_WHATSAPP_NUMBER || "918147004744").replace(/\D/g, "");
    const templateName = (process.env.MSG91_WHATSAPP_TEMPLATE_NAME || "yrel_otp_verification").trim();
    const configuredLanguage = (process.env.MSG91_WHATSAPP_TEMPLATE_LANGUAGE || "en_US").trim();

    // LANGUAGE FIX - en, En_US, EN_US, en_US -> all become en_US
    const lowerLang = configuredLanguage.toLowerCase();
    const languageCode = lowerLang === "en" || lowerLang === "en_us" ? "en_US" : configuredLanguage;

    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;

    if (!authKey || !integratedNumber || !templateName || !supabaseUrl || !serviceKey) {
      return NextResponse.json({ error: "WhatsApp verification service is not configured. Check MSG91 and Supabase environment variables." }, { status: 503 });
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
        return NextResponse.json({
          error: `Please wait ${Math.ceil(RESEND_COOLDOWN_SECONDS - elapsed)} seconds before requesting the link again.`
        }, { status: 429 });
      }
    }

    const token = randomBytes(32).toString("hex");
    const tokenHash = createHash("sha256").update(token).digest("hex");
    const expiresAt = new Date(Date.now() + TOKEN_TTL_MINUTES * 60 * 1000).toISOString();

    const { error: storeError } = await admin.from("yrel_whatsapp_verification_tokens").insert({
      phone,
      token_hash: tokenHash,
      expires_at: expiresAt
    });
    if (storeError) throw storeError;

    // SINGLE ENDPOINT - Not bulk. Trailing slash is required.
    const upstream = await fetch("https://control.msg91.com/api/v5/whatsapp/whatsapp-outbound-message/", {
      method: "POST",
      headers: {
        accept: "application/json",
        authkey: authKey,
        "content-type": "application/json"
      },
      body: JSON.stringify({
        integrated_number: integratedNumber,
        content_type: "template",
        payload: {
          messaging_product: "whatsapp",
          to: `91${digits}`,
          type: "template",
          template: {
            name: templateName,
            language: { code: languageCode },
            components: [
              {
                type: "button",
                sub_type: "url",
                index: 0,
                parameters: [
                  { type: "text", text: token }
                ]
              }
            ]
          }
        }
      }),
      cache: "no-store"
    });
    const result = await upstream.json().catch(() => ({}));

    if (!upstream.ok || result?.status !== "success" || result?.hasError === true) {
      await admin.from("yrel_whatsapp_verification_tokens").delete().eq("token_hash", tokenHash);
      const rawProviderDetail = Array.isArray(result?.errors)
        ? result.errors.map((item: any) =>
            typeof item === "string" ? item :
            String(item?.message || item?.description || item?.details || "")
          ).filter(Boolean).join("; ")
        : String(result?.message || result?.data || "");
      const providerDetail = rawProviderDetail
        .replace(/\b\d{10,15}\b/g, "[number]")
        .slice(0, 240);
      console.error("MSG91 WhatsApp template send failed", {
        status: upstream.status,
        providerStatus: result?.status,
        hasError: result?.hasError,
        providerDetail: providerDetail || null
      });
      return NextResponse.json({
        error: providerDetail
          ? `MSG91 WhatsApp error: ${providerDetail}`
          : `MSG91 WhatsApp request failed (HTTP ${upstream.status}). Check the approved template name, language, URL button and integrated number.`
      }, { status: 502 });
    }

    return NextResponse.json({
      message: "WhatsApp verification link sent.",
      expiresInSeconds: TOKEN_TTL_MINUTES * 60
    });
  } catch (error) {
    console.error("YREL WhatsApp verification send error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to send WhatsApp verification link right now." }, { status: 500 });
  }
}
