import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

// The production project already uses these MSG91 environment names.
// Keep the OTP_ aliases as optional compatibility names.
async function getWidgetConfig() {
  const widgetId = (
    process.env.MSG91_OTP_WIDGET_ID ||
    process.env.MSG91_WIDGET_ID ||
    process.env.NEXT_PUBLIC_MSG91_WIDGET_ID ||
    ""
  ).trim();

  const tokenAuth = (
    process.env.MSG91_OTP_TOKEN_AUTH ||
    process.env.MSG91_WIDGET_TOKEN_AUTH ||
    process.env.MSG91_TOKEN_AUTH ||
    process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH ||
    ""
  ).trim();

  if (!widgetId || !tokenAuth) {
    return NextResponse.json(
      { error: "MSG91 OTP Widget is not configured." },
      { status: 503 }
    );
  }

  return NextResponse.json(
    { widgetId, tokenAuth },
    { headers: { "Cache-Control": "no-store, private" } }
  );
}

export async function GET() {
  return getWidgetConfig();
}

export async function POST() {
  return getWidgetConfig();
}
