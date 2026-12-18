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
    const { data: profile, error: profileError } = await admin.from("driver_profiles")
      .select("user_id,document_review")
      .eq("user_id", data.user.id).maybeSingle();
    if (profileError) throw profileError;
    if (!profile) return NextResponse.json({ error: "Hero profile not found." }, { status: 404 });

    const { error: bankError } = await admin.from("hero_bank_details").upsert({
      hero_user_id: data.user.id, account_holder: holder, account_number: account,
      account_last4: account.slice(-4), ifsc, updated_at: new Date().toISOString()
    }, { onConflict: "hero_user_id" });
    if (bankError) throw bankError;
    const review = (profile.document_review && typeof profile.document_review === "object" ? profile.document_review : {}) as Record<string, any>;
    const fields = { ...(review.fields || {}), bankAccount: "pending" };
    const { error: updateError } = await admin.from("driver_profiles").update({
      bank_account_holder: holder,
      bank_account_number: null,
      bank_account_last4: account.slice(-4),
      bank_ifsc: ifsc,
      document_review: { ...review, fields, updated_at: new Date().toISOString() },
      kyc_status: "identity_pending",
      identity_verification_status: "pending",
      identity_name_match_status: "pending",
      identity_face_match_status: "pending",
      identity_face_match_score: null,
      identity_review_reason: "Bank details changed; Admin verification required.",
      approval_status: "pending",
      is_online: false,
      kyc_submitted_at: new Date().toISOString()
    }).eq("user_id", data.user.id);
    if (updateError) throw updateError;
    const { error: applicationError } = await admin.from("partner_applications")
      .update({ approval_status: "pending", updated_at: new Date().toISOString() }).eq("user_id", data.user.id);
    if (applicationError) throw applicationError;
    return NextResponse.json({ ok: true, bank_account_holder: holder, bank_account_last4: account.slice(-4), bank_ifsc: ifsc,
      message: "Bank details saved securely. Admin verification pending." });
  } catch (error) {
    console.error("QORZ Hero bank details save failed", error instanceof Error ? error.message : "Unknown error");
    return NextResponse.json({ error: "Could not save bank details. Please try again." }, { status: 500 });
  }
}
