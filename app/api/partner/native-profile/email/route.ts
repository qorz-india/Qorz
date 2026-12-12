import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });
    const body = await request.json();
    const email = String(body.email || "").trim().toLowerCase();
    if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))
      return NextResponse.json({ error: "Enter a valid email address or leave it blank." }, { status: 400 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL, anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anon || !service) return NextResponse.json({ error: "Profile service is not configured." }, { status: 503 });
    const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data, error } = await auth.auth.getUser(token);
    const user = data.user;
    if (error || !user || (user.app_metadata?.account_type !== "partner" && user.user_metadata?.account_type !== "partner"))
      return NextResponse.json({ error: "Valid Hero session required." }, { status: 401 });
    const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false } });
    const { error: authUpdateError } = await admin.auth.admin.updateUserById(user.id, {
      email: email || undefined, user_metadata: { ...user.user_metadata, contact_email: email }
    });
    if (authUpdateError && email) throw authUpdateError;
    const { error: appError } = await admin.from("partner_applications").update({ email: email || null }).eq("user_id", user.id);
    if (appError) throw appError;
    return NextResponse.json({ ok: true, email, message: "Email saved." });
  } catch (e) {
    console.error("Hero email update failed", e instanceof Error ? e.message : "Unknown");
    return NextResponse.json({ error: "Could not save email. Please try again." }, { status: 500 });
  }
}
