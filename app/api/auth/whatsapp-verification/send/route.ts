import { NextRequest, NextResponse } from "next/server";
import { createHash, randomInt } from "crypto";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const TOKEN_TTL_MINUTES = 15;
const RESEND_COOLDOWN_SECONDS = 60;

// === MATCHED EXACTLY TO MSG91 - yrel_otp_auth ===
// Keep these values aligned with the approved Partner WhatsApp authentication template.
const QORZ_WHATSAPP_TEMPLATE = "yrel_otp_auth";
const QORZ_WHATSAPP_LANGUAGE = "en_US";
const QORZ_WHATSAPP_NUMBER = (process.env.QORZ_MSG91_WHATSAPP_NUMBER || process.env.MSG91_WHATSAPP_NUMBER || "").trim();
const QORZ_WHATSAPP_NAMESPACE = "f898de91_17cd_423e_b0eb_f516cf30ac35";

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

    const authKey = (process.env.QORZ_MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY)?.trim();
    const integratedNumber = QORZ_WHATSAPP_NUMBER;
    const templateName = QORZ_WHATSAPP_TEMPLATE;
    const languageCode = QORZ_WHATSAPP_LANGUAGE;
    const namespace = QORZ_WHATSAPP_NAMESPACE;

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

    // OTP for yrel_otp_auth AUTHENTICATION template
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

    console.info("QORZ Customer WhatsApp OTP template request", {
      template: templateName,
      language: languageCode,
      integratedNumber,
      namespace
    });

    // MSG91 WhatsApp outbound payload for yrel_otp_auth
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
              namespace: namespace,
              to_and_components: [
                {
                  to: [`91${digits}`],
                  components: {
                    body_1: {
                      type: "text",
                      value: otp
                    },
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
      result?.status === "success" &&
      result?.hasError === false &&
      Boolean(result?.request_id);

    if (!isSuccess) {
      console.error("QORZ Customer WhatsApp OTP MSG91 rejection", {
        httpStatus: upstream.status,
        status: typeof result?.status === "string" ? result.status : null,
        hasError: typeof result?.hasError === "boolean" ? result.hasError : null,
        errorCode: result?.code ?? result?.error_code ?? result?.errorCode ?? null,
        message: String(result?.message ?? result?.error ?? "").replace(/\b\d{6,15}\b/g, "[redacted-number]").slice(0, 500),
        requestId: typeof result?.request_id === "string" ? result.request_id.slice(0, 120) : null
      });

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
      "QORZ WhatsApp OTP send error",
      error instanceof Error ? error.message : "Unknown error"
    );
    return NextResponse.json(
      { error: "Unable to send WhatsApp OTP right now." },
      { status: 500 }
    );
  }
}
