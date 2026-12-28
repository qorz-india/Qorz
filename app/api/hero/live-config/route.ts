import { NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const defaults = { app: "qorz_hero", revision: 0, flags: { rewards_visible: true, promotions_visible: true } };

export async function GET() {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!url || !key) return NextResponse.json(defaults, { headers: { "Cache-Control": "no-store" } });
  try {
    const db = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data, error } = await db.from("qorz_business_settings").select("value").eq("key", "hero_live_config").maybeSingle();
    if (error || !data) return NextResponse.json(defaults, { headers: { "Cache-Control": "no-store" } });
    const value = data.value;
    if (!value || !Number.isSafeInteger(value.revision) || value.revision < 0 || typeof value.rewards_visible !== "boolean" || typeof value.promotions_visible !== "boolean") return NextResponse.json(defaults, { headers: { "Cache-Control": "no-store" } });
    return NextResponse.json({ app: "qorz_hero", revision: value.revision, flags: { rewards_visible: value.rewards_visible, promotions_visible: value.promotions_visible } }, { headers: { "Cache-Control": "no-store" } });
  } catch {
    return NextResponse.json(defaults, { headers: { "Cache-Control": "no-store" } });
  }
}
