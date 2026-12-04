import { NextRequest, NextResponse } from "next/server";
import { requireNativePartner } from "@/lib/native-partner-auth";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { supabase, userId } = await requireNativePartner(request);
    const body = await request.json();
    const token = String(body.token || "").trim();
    if (token.length < 20 || token.length > 4096) {
      return NextResponse.json({ error: "Invalid push token." }, { status: 400 });
    }
    const { error } = await supabase.from("partner_push_tokens").upsert({
      user_id: userId,
      token,
      platform: "android",
      updated_at: new Date().toISOString()
    }, { onConflict: "token" });
    if (error) throw error;
    return NextResponse.json({ saved: true });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not save push token.";
    return NextResponse.json({ error: message }, { status: message.includes("session") ? 401 : 400 });
  }
}
