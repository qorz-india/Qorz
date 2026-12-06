import { NextRequest, NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const reqId = String(body.reqId || "").trim();
    if (!reqId) return NextResponse.json({ error: "Request a WhatsApp OTP first." }, { status: 400 });

    const widgetId = process.env.MSG91_WIDGET_ID?.trim();
    const tokenAuth = process.env.MSG91_OTP_WIDGET_TOKEN?.trim();
    if (!widgetId || !tokenAuth) {
      return NextResponse.json({ error: "MSG91 WhatsApp OTP Widget is not configured in Vercel." }, { status: 503 });
    }

    const upstream = await fetch("https://api.msg91.com/api/v5/widget/retryOtp", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ widgetId, reqId, retryChannel: "12", tokenAuth }),
      cache: "no-store"
    });
    const result = await upstream.json().catch(() => ({}));
    if (!upstream.ok || result?.type !== "success") {
      return NextResponse.json({ error: result?.message || "Could not resend WhatsApp OTP. Check that WhatsApp retry is enabled in your MSG91 Widget." }, { status: 502 });
    }
    return NextResponse.json({ reqId: result.message || reqId, message: "WhatsApp OTP resent." });
  } catch (error) {
    console.error("QORZ MSG91 WhatsApp OTP retry error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to resend WhatsApp OTP right now." }, { status: 500 });
  }
}
