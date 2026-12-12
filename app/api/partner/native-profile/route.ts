import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

const profileFetch: typeof fetch = (input, init = {}) =>
  fetch(input, { ...init, signal: AbortSignal.timeout(12000) });

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });

    const body = await request.json().catch(() => ({}));
    const fullName = typeof body.full_name === "string" ? body.full_name.trim().replace(/\s+/g, " ") : "";
    if (fullName.length < 2 || fullName.length > 80) {
      return NextResponse.json({ error: "Enter a name between 2 and 80 characters." }, { status: 400 });
    }

    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anonKey || !serviceKey) {
      return NextResponse.json({ error: "Hero profile service is not configured." }, { status: 503 });
    }

    const auth = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { fetch: profileFetch }
    });
    const { data: authData, error: authError } = await auth.auth.getUser(token);
    const user = authData?.user ?? null;
    if (authError || !user) {
      return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    }

    const admin = createClient(url, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { fetch: profileFetch }
    });
    const [profile, application] = await Promise.all([
      admin.from("driver_profiles").select("user_id").eq("user_id", user.id).maybeSingle(),
      admin.from("partner_applications").select("user_id").eq("user_id", user.id).maybeSingle()
    ]);
    if (profile.error) throw profile.error;
    if (application.error) throw application.error;
    if (!profile.data && !application.data) {
      return NextResponse.json({ error: "This account is not a QORZ Hero account." }, { status: 403 });
    }

    if (profile.data) {
      const { error } = await admin.from("driver_profiles")
        .update({ full_name: fullName }).eq("user_id", user.id);
      if (error) throw error;
    }
    if (application.data) {
      const { error } = await admin.from("partner_applications")
        .update({ full_name: fullName, updated_at: new Date().toISOString() }).eq("user_id", user.id);
      if (error) throw error;
    }

    return NextResponse.json({ ok: true, full_name: fullName });
  } catch (error) {
    console.error("QORZ native Hero profile update failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not update your profile. Please try again." }, { status: 500 });
  }
}
