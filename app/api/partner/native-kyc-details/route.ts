import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Hero sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
    const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
    if (!url || !anon || !service) return NextResponse.json({ error: "Bank details service is not configured." }, { status: 503 });
    const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data, error } = await auth.auth.getUser(token);
    if (error || !data.user) return NextResponse.json({ error: "Session expired. Please log in again." }, { status: 401 });
    if (data.user.app_metadata?.account_type !== "partner" && data.user.user_metadata?.account_type !== "partner")
      return NextResponse.json({ error: "QORZ Hero account required." }, { status: 403 });

    const body = await request.json().catch(() => ({}));
    const holder = String(body.account_holder || "").trim().replace(/\s+/g, " ");
    const account = String(body.account_number || "").replace(/\s/g, "");
    const ifsc = String(body.ifsc || "").trim().toUpperCase();
    if (holder.length < 2 || holder.length > 80) return NextResponse.json({ error: "Enter the bank account holder name." }, { status: 400 });
    if (!/^\d{9,18}$/.test(account)) return NextResponse.json({ error: "Bank account number must contain 9 to 18 digits." }, { status: 400 });
    if (!/^[A-Z]{4}0[A-Z0-9]{6}$/.test(ifsc)) return NextResponse.json({ error: "Enter a valid 11-character IFSC code." }, { status: 400 });

    const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: saveResult, error: saveError } = await admin.rpc("qorz_save_hero_bank_details", {
      p_hero_user_id: data.user.id,
      p_account_holder: holder,
      p_account_number: account,
      p_ifsc: ifsc
    });
    if (saveError) throw saveError;
    if (!saveResult?.ok) throw new Error("Bank details transaction did not complete.");
    return NextResponse.json(saveResult);
  } catch (error) {
    console.error("QORZ Hero bank details save failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not save bank details. Please try again." }, { status: 500 });
  }
}
