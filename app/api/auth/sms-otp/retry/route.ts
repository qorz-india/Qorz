import { NextRequest, NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const requestId = String(body.reqId || body.requestId || "").trim();
    if (!requestId) return NextResponse.json({ error: "Request a WhatsApp OTP first." }, { status: 400 });

    const widgetId = process.env.MSG91_WIDGET_ID?.trim();
    const tokenAuth = process.env.MSG91_OTP_WIDGET_TOKEN?.trim();
    if (!widgetId || !tokenAuth) {
      return NextResponse.json({ error: "MSG91 WhatsApp OTP Widget is not configured in Vercel." }, { status: 503 });
    }

    const upstream = await fetch("https://api.msg91.com/api/v5/widget/retryOtp", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ widgetId, reqId: requestId, retryChannel: "12", tokenAuth }),
      cache: "no-store"
    });
    const result = await upstream.json().catch(() => ({}));
    if (!upstream.ok || result?.type !== "success") {
      return NextResponse.json({ error: result?.message || "Could not resend WhatsApp OTP. Check WhatsApp retry is enabled in your MSG91 Widget." }, { status: 502 });
    }
    return NextResponse.json({ reqId: result.message || requestId, message: "WhatsApp OTP resent." });
  } catch (error) {
    console.error("YREL MSG91 WhatsApp OTP retry error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to resend WhatsApp OTP right now." }, { status: 500 });
  }
}
