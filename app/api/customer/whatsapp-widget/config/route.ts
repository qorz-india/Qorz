import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

// Customer widget configuration only. Do not expose the server MSG91 auth key.
export async function GET() {
  const widgetId = (process.env.CUSTOMER_MSG91_WIDGET_ID || process.env.NEXT_PUBLIC_MSG91_WIDGET_ID || "").trim();
  const tokenAuth = (process.env.CUSTOMER_MSG91_WIDGET_TOKEN_AUTH || process.env.MSG91_WIDGET_TOKEN_AUTH || "").trim();
  if (!widgetId || !tokenAuth) {
    return NextResponse.json({ error: "Customer MSG91 widget configuration is missing." }, { status: 503, headers: { "Cache-Control": "no-store" } });
  }
  return NextResponse.json({ widgetId, tokenAuth }, { headers: { "Cache-Control": "no-store" } });
}
