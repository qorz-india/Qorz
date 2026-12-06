import { NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
import { DEFAULT_QORZ_FARE_CARD } from "@/lib/qorz-fares";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET() {
  try {
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !serviceKey) throw new Error("Fare configuration is not available.");
    const db = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data, error } = await db.from("yrel_business_settings").select("value,updated_at").eq("key", "fare_card").maybeSingle();
    if (error) throw error;
    return NextResponse.json(
      { fareCard: data?.value || DEFAULT_QORZ_FARE_CARD, source: data?.value ? "admin" : "default", updatedAt: data?.updated_at || null },
      { headers: { "Cache-Control": "no-store, max-age=0" } }
    );
  } catch (error) {
    return NextResponse.json(
      { error: error instanceof Error ? error.message : "Could not load fare configuration." },
      { status: 503, headers: { "Cache-Control": "no-store, max-age=0" } }
    );
  }
}
