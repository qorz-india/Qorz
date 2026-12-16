import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

// Only the OTP Widget client token is returned. The MSG91 account Authkey
// remains server-side and is used exclusively by the verify endpoint.
async function getWidgetConfig() {
  const widgetId = process.env.MSG91_OTP_WIDGET_ID?.trim();
  const tokenAuth = process.env.MSG91_OTP_TOKEN_AUTH?.trim();
  if (!widgetId || !tokenAuth) {
    return NextResponse.json({ error: "MSG91 OTP Widget is not configured." }, { status: 503 });
  }
  return NextResponse.json({ widgetId, tokenAuth }, {
    headers: { "Cache-Control": "no-store, private" }
  });
}

export async function GET() { return getWidgetConfig(); }
export async function POST() { return getWidgetConfig(); }
