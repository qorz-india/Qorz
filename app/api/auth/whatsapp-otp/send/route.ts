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

    const widgetId = (process.env.MSG91_WIDGET_ID || process.env.NEXT_PUBLIC_MSG91_WIDGET_ID || "").trim();
    const authkey = (process.env.MSG91_AUTHKEY || process.env.MSG91_AUTH_KEY || "").trim();
    const tokenAuth = (process.env.MSG91_TOKEN_AUTH || process.env.MSG91_WIDGET_TOKEN_AUTH || process.env.MSG91_OTP_WIDGET_TOKEN || "").trim();
    if (!widgetId || (!authkey && !tokenAuth)) {
      return NextResponse.json({
        error: "MSG91 OTP is not configured. Check the widget ID and MSG91 server authentication in Vercel."
      }, { status: 503 });
    }

    // Prefer the account authkey header when configured. MSG91 documents this
    // as the server-side authentication method; widget token is the fallback.
    const payload: Record<string, string> = {
      widgetId,
      identifier: `91${digits}`
    };
    if (!authkey) payload.tokenAuth = tokenAuth;
    const upstream = await fetch("https://api.msg91.com/api/v5/widget/sendOtp", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(authkey ? { authkey } : {})
      },
      body: JSON.stringify(payload),
      cache: "no-store"
    });
    const result = await upstream.json().catch(() => ({}));

    if (!upstream.ok || result?.type !== "success" || typeof result?.message !== "string") {
      const detail = String(result?.message || result?.error || "MSG91 did not accept the OTP request.").slice(0, 220);
      console.error("QORZ MSG91 WhatsApp OTP send rejected", { status: upstream.status, detail });
      return NextResponse.json({ error: detail }, { status: 502 });
    }

    return NextResponse.json({
      reqId: result.message,
      message: "OTP sent.",
      expiresInSeconds: 900
    });
  } catch (error) {
    console.error("QORZ MSG91 WhatsApp OTP send error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Unable to send WhatsApp OTP right now. Please try again." }, { status: 500 });
  }
}
