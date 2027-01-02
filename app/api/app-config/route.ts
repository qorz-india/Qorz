import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const CONFIG_KEYS = new Set([
  "customer_presentation",
  "partner_presentation",
  "customer_notifications",
  "partner_notifications",
  "operational_notices",
]);

function clients() {
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!url || !anonKey || !serviceKey) throw new Error("Supabase is not configured.");
  return {
    anon: createClient(url, anonKey, { auth: { persistSession: false, autoRefreshToken: false } }),
    db: createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } }),
  };
}

async function authenticatedUser(request: NextRequest) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) return null;
  const { anon } = clients();
  const { data, error } = await anon.auth.getUser(token);
  return error ? null : data.user;
}

export async function GET(request: NextRequest) {
  try {
    const user = await authenticatedUser(request);
    if (!user) return NextResponse.json({ error: "Sign-in required." }, { status: 401 });
    const { db } = clients();
    const { data, error } = await db
      .from("qorz_remote_app_config")
      .select("config_key,config_value,version,updated_at")
      .in("config_key", [...CONFIG_KEYS]);
    if (error) throw error;
    const config = Object.fromEntries((data || []).map(row => [row.config_key, {
      value: row.config_value,
      version: row.version,
      updated_at: row.updated_at,
    }]));
    return NextResponse.json({ config, fetched_at: new Date().toISOString() }, {
      headers: { "Cache-Control": "private, no-store" },
    });
  } catch {
    return NextResponse.json({ error: "Configuration temporarily unavailable." }, { status: 503 });
  }
}
