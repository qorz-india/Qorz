import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";
export const dynamic = "force-dynamic";

export async function GET() {
  const widgetId = (
    process.env.MSG91_WIDGET_ID ||
    process.env.NEXT_PUBLIC_MSG91_WIDGET_ID ||
    ""
  ).trim();
  const tokenAuth = (
    process.env.MSG91_WIDGET_TOKEN_AUTH ||
    process.env.MSG91_TOKEN_AUTH ||
    process.env.MSG91_OTP_WIDGET_TOKEN ||
    ""
  ).trim();
  if (!widgetId || !tokenAuth) {
    return NextResponse.json(
      { error: "MSG91 widget is not configured in Vercel." },
      { status: 503 }
    );
  }
  return NextResponse.json(
    { widgetId, tokenAuth },
    { headers: { "Cache-Control": "no-store" } }
  );
}
