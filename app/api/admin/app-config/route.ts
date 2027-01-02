import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";

const CONFIG_KEYS = new Set([
  "customer_presentation",
  "partner_presentation",
  "customer_notifications",
  "partner_notifications",
  "operational_notices",
]);
const MAX_BYTES = 16 * 1024;

export async function PUT(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
    const anon = createClient(url, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data, error: authError } = await anon.auth.getUser(token);
    const user = data.user;
    const role = user?.app_metadata?.role;
    if (authError || !user || !["admin", "super_admin"].includes(String(role))) {
      return NextResponse.json({ error: "Only authorised QORZ admins can update remote configuration." }, { status: 403 });
    }
    const raw = await request.text();
    if (new TextEncoder().encode(raw).byteLength > MAX_BYTES) {
      return NextResponse.json({ error: "Configuration payload is too large." }, { status: 413 });
    }
    const body = JSON.parse(raw);
    const key = String(body?.key || "");
    const value = body?.value;
    if (!CONFIG_KEYS.has(key) || !value || typeof value !== "object" || Array.isArray(value)) {
      return NextResponse.json({ error: "Unsupported configuration key or invalid object." }, { status: 400 });
    }
    // Explicitly prevent remote changes to business-critical rules.
    const forbidden = /fare|price|commission|payment|matching|dispatch|eligib|booking|otp|radius|vehicle|subscription/i;
    if (Object.keys(value).some(k => forbidden.test(k))) {
      return NextResponse.json({ error: "Business-critical settings cannot be remotely overridden." }, { status: 400 });
    }
    const db = createClient(url, process.env.SUPABASE_SERVICE_ROLE_KEY!, {
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: saved, error } = await db.from("qorz_remote_app_config")
      .upsert({ config_key: key, config_value: value, updated_by: user.id }, { onConflict: "config_key" })
      .select("config_key,version,updated_at").single();
    if (error) throw error;
    const { error: auditError } = await db.from("qorz_admin_audit_log").insert({
      admin_user_id: user.id,
      admin_email: user.email,
      action: "remote_app_config_updated",
      target_type: "remote_app_config",
      target_id: key,
      details: { config_key: key, version: saved.version, keys: Object.keys(value) },
    });
    if (auditError) {
      return NextResponse.json({ success: true, audit_warning: "Config saved but audit write needs review.", config: saved }, { status: 202 });
    }
    return NextResponse.json({ success: true, config: saved });
  } catch {
    return NextResponse.json({ error: "Could not update remote configuration." }, { status: 400 });
  }
}
