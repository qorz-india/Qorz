import { NextRequest, NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const digits = String(body.phone || "").replace(/\D/g, "").slice(-10);
    if (!/^[6-9]\d{9}$/.test(digits)) {
      return NextResponse.json({ error: "Enter a valid 10-digit Indian mobile number." }, { status: 400 });
    }

    const authKey = (process.env.MSG91_AUTH_KEY || process.env.MSG91_AUTHKEY || "").trim();
    const templateId = (
      process.env.MSG91_OTP_TEMPLATE_ID ||
      process.env.MSG91_WHATSAPP_TEMPLATE_ID ||
      "6b01545108a09f706d05f442"
    ).trim();
    if (!authKey || !templateId) {
      return NextResponse.json({ error: "MSG91 OTP service is not configured. Check the MSG91 auth key and OTP template ID." }, { status: 503 });
    }

    const url = new URL("https://control.msg91.com/api/v5/otp");
    url.searchParams.set("template_id", templateId);
    url.searchParams.set("mobile", `91${digits}`);
    url.searchParams.set("otp_length", "6");
    url.searchParams.set("otp_expiry", "15");
    url.searchParams.set("unicode", "0");
    url.searchParams.set("realTimeResponse", "1");

    const upstream = await fetch(url.toString(), {
      method: "POST",
      headers: {
        authkey: authKey,
        "Content-Type": "application/json",
        Accept: "application/json"
      },
      // MSG91 generates the OTP. var1 is the optional custom template variable.
      body: JSON.stringify({ var1: "YREL" }),
      cache: "no-store"
    });
    const result = await upstream.json().catch(() => ({}));
    if (!upstream.ok || result?.type !== "success" || !result?.request_id) {
      console.error("MSG91 OTP send rejected", { status: upstream.status, type: result?.type, code: result?.code, message: result?.message });
      return NextResponse.json({ error: result?.message || "MSG91 could not send the OTP. Please try again." }, { status: 502 });
    }

    return NextResponse.json({
      message: "OTP sent.",
      requestId: result.request_id,
      expiresInSeconds: 900,
      resendAfterSeconds: 30
    });
  } catch (error) {
    console.error("YREL MSG91 OTP send error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to send OTP right now. Please try again." }, { status: 500 });
  }
}
