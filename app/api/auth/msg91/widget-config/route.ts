import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

function getWidgetConfig() {
  // Native OTPWidget must use the dedicated MSG91 widget ID.
  // NEXT_PUBLIC_MSG91_WIDGET_ID belongs to the web integration and is a different widget.
  const widgetId = (process.env.MSG91_WIDGET_ID || "").trim();

  const tokenAuth = (
    process.env.MSG91_TOKEN_AUTH ||
    process.env.MSG91_WIDGET_TOKEN_AUTH ||
    process.env.NEXT_PUBLIC_MSG91_TOKEN_AUTH ||
    process.env.MSG91_OTP_WIDGET_TOKEN ||
    ""
  ).trim();

  if (!widgetId || !tokenAuth) {
    console.error("QORZ MSG91 widget configuration is incomplete", {
      widgetIdPresent: Boolean(widgetId),
      tokenAuthPresent: Boolean(tokenAuth),
    });
    return NextResponse.json(
      { error: "MSG91 OTP is not configured on the QORZ server. Please contact support." },
      { status: 503, headers: { "Cache-Control": "no-store" } }
    );
  }

  return NextResponse.json(
    { widgetId, tokenAuth },
    { headers: { "Cache-Control": "no-store" } }
  );
}

export async function GET() {
  return getWidgetConfig();
}

export async function POST() {
  return getWidgetConfig();
}
