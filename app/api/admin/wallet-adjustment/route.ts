import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";

export async function POST(request: NextRequest) {
  try {
    const token = request.headers.get("authorization")?.replace(/^Bearer\\s+/i, "");
    if (!token) return NextResponse.json({ error: "Admin sign-in required." }, { status: 401 });
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
    const anon = createClient(url, process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data, error } = await anon.auth.getUser(token);
    if (error || !data.user || !["admin", "super_admin"].includes(data.user.app_metadata?.role)) {
      return NextResponse.json({ error: "Only an authorised YREL admin can adjust wallets." }, { status: 403 });
    }

    const body = await request.json();
    const driverUserId = String(body.driverUserId || "");
    const kind = String(body.kind || "");
    const amount = Number(body.amount);
    const reason = String(body.reason || "").trim();
    if (!/^[0-9a-f-]{36}$/i.test(driverUserId) || !["recharge", "adjustment"].includes(kind) ||
        !Number.isFinite(amount) || amount === 0 || (kind === "recharge" && amount < 0) || !reason) {
      return NextResponse.json({ error: "Invalid wallet adjustment details." }, { status: 400 });
    }

    const admin = createClient(url, process.env.SUPABASE_SERVICE_ROLE_KEY!, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: result, error: rpcError } = await admin.rpc("admin_adjust_driver_wallet", {
      p_driver_user_id: driverUserId,
      p_amount: amount,
      p_kind: kind,
      p_reason: reason,
      p_admin_id: data.user.id,
      p_admin_email: data.user.email || ""
    });
    if (rpcError) throw rpcError;
    return NextResponse.json(result);
  } catch (e) {
    return NextResponse.json({ error: e instanceof Error ? e.message : "Wallet adjustment failed." }, { status: 400 });
  }
}
