import { NextRequest, NextResponse } from "next/server";
import { createHash, randomInt } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const TOKEN_TTL_MINUTES = 15;
const RESEND_COOLDOWN_SECONDS = 60;
const YREL_WHATSAPP_TEMPLATE = "yrel_otp_auth";
const YREL_WHATSAPP_LANGUAGE = "en_US";
const YREL_WHATSAPP_NUMBER = "918147004744";
const YREL_DEMO_PHONE = "9900187818";
const YREL_DEMO_OTP = "654321";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const suppliedPhone = String(body.phone || "").replace(/\D/g, "");
    const digits =
      suppliedPhone.length === 12 && suppliedPhone.startsWith("91")
        ? suppliedPhone.slice(2)
        : suppliedPhone;

    if (!/^[6-9]\d{9}$/.test(digits)) {
      return NextResponse.json(
        { error: "Please enter a valid 10-digit Indian mobile number." },
        { status: 400 }
      );
    }

    const authKey = (process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY)?.trim();
    const integratedNumber = YREL_WHATSAPP_NUMBER;
    const templateName = YREL_WHATSAPP_TEMPLATE;
    const languageCode = YREL_WHATSAPP_LANGUAGE;

    const supabaseUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!authKey || !integratedNumber || !templateName || !supabaseUrl || !serviceKey) {
      return NextResponse.json(
        {
          error:
            "WhatsApp verification service is not configured. Check MSG91 and Supabase environment variables."
        },
        { status: 503 }
      );
    }

    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const phone = `+91${digits}`;\n\n    // Fixed demo credentials are restricted to this test number only.\n    if (digits === YREL_DEMO_PHONE) {\n      const demoHash = createHash("sha256").update(YREL_DEMO_OTP).digest("hex");\n      const { error: demoStoreError } = await admin.from("yrel_whatsapp_verification_tokens").insert({\n        phone, token_hash: demoHash, expires_at: new Date(Date.now() + TOKEN_TTL_MINUTES * 60 * 1000).toISOString()\n      });\n      if (demoStoreError) throw demoStoreError;\n      return NextResponse.json({ message: "Demo OTP ready.", expiresInSeconds: TOKEN_TTL_MINUTES * 60, resendAfterSeconds: RESEND_COOLDOWN_SECONDS, demo: true });\n    }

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
        return NextResponse.json(
          {
            error: `Please wait ${Math.ceil(
              RESEND_COOLDOWN_SECONDS - elapsed
            )} seconds before requesting again.`
          },
          { status: 429 }
        );
      }
    }

    // 6-digit OTP - for yrel_otp_auth template
    const otp = String(randomInt(100000, 1000000));
    const tokenHash = createHash("sha256").update(otp).digest("hex");
    const expiresAt = new Date(
      Date.now() + TOKEN_TTL_MINUTES * 60 * 1000
    ).toISOString();

    const { error: storeError } = await admin
      .from("yrel_whatsapp_verification_tokens")
      .insert({
        phone,
        token_hash: tokenHash,
        expires_at: expiresAt
      });
    if (storeError) throw storeError;

    const upstream = await fetch(
      "https://api.msg91.com/api/v5/whatsapp/whatsapp-outbound-message/bulk/",
      {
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
            type: "template",
            template: {
              name: templateName,
              language: {
                code: languageCode,
                policy: "deterministic"
              },
              namespace: "f898de91_17cd_423e_b0eb_f516cf30ac35",
              to_and_components: [
                {
                  to: [`91${digits}`],
                  components: {
                    body_1: {
                      type: "text",
                      value: otp
                    },
                    // Authentication template's copy-code button uses the same OTP value.
                    button_1: {
                      subtype: "url",
                      type: "text",
                      value: otp
                    }
                  }
                }
              ]
            }
          }
        }),
        cache: "no-store"
      }
    );

    const result = await upstream.json().catch(() => ({}));

    const isSuccess =
      upstream.ok &&
      result?.hasError !== true &&
      result?.status === "success" &&\n      result?.hasError === false &&\n      Boolean(result?.request_id);

    if (!isSuccess) {
      await admin
        .from("yrel_whatsapp_verification_tokens")
        .delete()
        .eq("token_hash", tokenHash);

      const rawDetail = String(result?.message || result?.data || result?.errors || "");
      const detail = rawDetail.replace(/\b\d{10,15}\b/g, "[number]").slice(0, 220);

      return NextResponse.json(
        {
          error: detail
            ? `MSG91 WhatsApp error: ${detail}`
            : "MSG91 could not send the WhatsApp OTP. Check the approved WhatsApp template name, language and integrated number."
        },
        { status: 502 }
      );
    }

    return NextResponse.json({
      message: "WhatsApp OTP sent.",
      expiresInSeconds: TOKEN_TTL_MINUTES * 60
    });
  } catch (error) {
    console.error(
      "YREL WhatsApp OTP send error",
      error instanceof Error ? error.message : "Unknown error"
    );
    return NextResponse.json(
      { error: "Unable to send WhatsApp OTP right now." },
      { status: 500 }
    );
  }
}
