import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function GET() {
  const widgetId = (process.env.NEXT_PUBLIC_MSG91_WIDGET_ID || "").trim();
  const tokenAuth = (process.env.MSG91_TOKEN_AUTH || process.env.MSG91_OTP_WIDGET_TOKEN || process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH || "").trim();
  if (!widgetId || !tokenAuth) {
    return NextResponse.json({ error: "Partner WhatsApp verification is not configured in Vercel." }, { status: 503 });
  }
  return NextResponse.json({ widgetId, tokenAuth }, {
    headers: { "Cache-Control": "no-store" }
  });
}
