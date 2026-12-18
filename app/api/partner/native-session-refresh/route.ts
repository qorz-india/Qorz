import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const { refresh_token } = await request.json();
    if (typeof refresh_token !== "string" || !refresh_token) {
      return NextResponse.json({ error: "Refresh token is required." }, { status: 400 });
    }
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    if (!url || !anon) return NextResponse.json({ error: "Session service is not configured." }, { status: 503 });
    const supabase = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data, error } = await supabase.auth.refreshSession({ refresh_token });
    if (error || !data.session || !data.user) {
      console.warn("QORZ native session refresh rejected", JSON.stringify({
        status: error?.status ?? null,
        code: error?.code ?? null,
        message: error?.message ?? "No refreshed session returned"
      }));
      return NextResponse.json({ error: "Session expired. Please sign in again." }, { status: 401 });
    }
    return NextResponse.json({
      ok: true,
      session: {
        access_token: data.session.access_token,
        refresh_token: data.session.refresh_token,
        expires_at: data.session.expires_at,
        user_id: data.user.id
      }
    });
  } catch (error) {
    console.error("QORZ native session refresh error", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not refresh Hero session." }, { status: 500 });
  }
}
