import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
    const anon = createClient(url, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data, error } = await anon.auth.getUser(token);
    if (error || !data.user || !["admin","super_admin"].includes(data.user.app_metadata?.role)) return NextResponse.json({ error: "Only an authorised YREL admin can adjust wallets." }, { status: 403 });
    const body = await request.json();
    const driverUserId = String(body.driverUserId || "");
    const kind = String(body.kind || "");
    const amount = Number(body.amount);
    const reason = String(body.reason || "").trim();
    if (!/^[0-9a-f-]{36}$/i.test(driverUserId) || !["recharge", "adjustment"].includes(kind) || !Number.isFinite(amount) || amount === 0 || (kind === "recharge" && amount < 0) || !reason) return NextResponse.json({ error: "Invalid wallet adjustment details." }, { status: 400 });
    const admin = createClient(url, process.env.SUPABASE_SERVICE_ROLE_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: wallet, error: walletError } = await admin.from("driver_wallets").select("balance").eq("driver_user_id", driverUserId).maybeSingle();
    if (walletError) throw walletError;
    if (!wallet) return NextResponse.json({ error: "Driver wallet not found." }, { status: 404 });
    const next = Number(wallet.balance) + amount;
    if (next < -200) return NextResponse.json({ error: "Wallet cannot go below -₹200. Recharge or use a smaller adjustment." }, { status: 400 });
    const now = new Date().toISOString();
    const { error: updateError } = await admin.from("driver_wallets").update({ balance: next, is_online_blocked: next <= -200, updated_at: now }).eq("driver_user_id", driverUserId);
    if (updateError) throw updateError;
    const { error: ledgerError } = await admin.from("wallet_transactions").insert({
      driver_user_id: driverUserId, transaction_type: kind, amount: Math.abs(amount), balance_after: next,
      reference_type: "admin_adjustment", reference_id: data.user.id,
      description: reason + " · Admin: " + (data.user.email || data.user.id),
      payment_status: "success", created_at: now
    });
    if (ledgerError) throw ledgerError;
    await admin.from("yrel_admin_audit_log").insert({ admin_user_id: data.user.id, admin_email: data.user.email, action: kind === "recharge" ? "wallet_recharge" : "wallet_adjustment", target_type: "driver_wallet", target_id: driverUserId, details: { amount, reason, balance_before: Number(wallet.balance), balance_after: next } });
    return NextResponse.json({ success: true, balance: next, is_online_blocked: next <= -200 });
  } catch (e) {
    return NextResponse.json({ error: e instanceof Error ? e.message : "Wallet adjustment failed." }, { status: 500 });
  }
}
