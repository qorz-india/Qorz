import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const body = await request.json();
    const refreshToken = String(body.refresh_token || "").trim();
    if (refreshToken.length < 20 || refreshToken.length > 4096) {
      return NextResponse.json({ error: "Invalid refresh token." }, { status: 400 });
    }
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anonKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    if (!url || !anonKey) {
      return NextResponse.json({ error: "YREL account service is not configured." }, { status: 503 });
    }
    const supabase = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false }
    });
    const { data, error } = await supabase.auth.refreshSession({ refresh_token: refreshToken });
    if (error || !data.session) {
      return NextResponse.json({ error: "Your YREL session has expired. Please sign in again." }, { status: 401 });
    }
    return NextResponse.json({ session: data.session, userId: data.user?.id || "" });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Could not refresh YREL session.";
    return NextResponse.json({ error: message }, { status: 400 });
  }
}
