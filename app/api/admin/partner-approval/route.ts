import { NextResponse } from "next/server";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

// Legacy testing endpoint retained for compatibility, but it must never
// bypass the mandatory KYC upload and Admin document-verification workflow.
export async function POST() {
  return NextResponse.json({
    error: "Manual test approval is disabled. The partner must submit all required KYC documents and an Admin must verify them before approval."
  }, { status: 403 });
}
