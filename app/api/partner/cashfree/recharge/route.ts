import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
import { randomUUID } from "crypto";

export const runtime = "nodejs";
export const preferredRegion = "bom1";
const API_VERSION = "2025-01-01";
const timedFetch: typeof fetch = (input, init = {}) => fetch(input, { ...init, signal: AbortSignal.timeout(15000) });

async function clients(request: NextRequest) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) throw new Error("Hero sign-in required.");
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL!;
  const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY!;
  const service = process.env.SUPABASE_SERVICE_ROLE_KEY!;
  if (!url || !anon || !service) throw new Error("Wallet service is not configured.");
  const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: timedFetch } });
  const { data, error } = await auth.auth.getUser(token);
  if (error || !data.user) throw new Error("Session expired. Please log in again.");
  if (data.user.app_metadata?.account_type !== "partner" && data.user.user_metadata?.account_type !== "partner") throw new Error("Hero account required.");
  const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: timedFetch } });
  return { user: data.user, admin };
}
function cashfreeConfig() {
  const id = process.env.CASHFREE_CLIENT_ID;
  const secret = process.env.CASHFREE_CLIENT_SECRET;
  if (!id || !secret) throw new Error("Cashfree Pay-In is not configured yet. Add CASHFREE_CLIENT_ID and CASHFREE_CLIENT_SECRET in Vercel.");
  const production = (process.env.CASHFREE_ENVIRONMENT || "sandbox").toLowerCase() === "production";
  return { id, secret, base: production ? "https://api.cashfree.com/pg" : "https://sandbox.cashfree.com/pg" };
}
function headers(id: string, secret: string) {
  return { "x-client-id": id, "x-client-secret": secret, "x-api-version": API_VERSION, "Content-Type": "application/json", Accept: "application/json" };
}
export async function POST(request: NextRequest) {
  try {
    const { user, admin } = await clients(request);
    const body = await request.json();
    const action = String(body.action || "create");
    const cfg = cashfreeConfig();
    if (action === "create") {
      const amount = Number(body.amount);
      if (!Number.isFinite(amount) || amount < 100 || amount > 100000 || Math.round(amount * 100) !== amount * 100) {
        return NextResponse.json({ error: "Recharge amount must be between ₹100 and ₹1,00,000." }, { status: 400 });
      }
      const orderId = "qorz_hero_" + randomUUID().replace(/-/g, "");
      const phone = (user.phone || user.user_metadata?.phone || "").replace(/\D/g, "").slice(-10);
      if (phone.length !== 10) return NextResponse.json({ error: "A verified 10-digit Hero mobile number is required." }, { status: 400 });
      const origin = process.env.NEXT_PUBLIC_SITE_URL || "https://qorz.in";
      const response = await timedFetch(cfg.base + "/orders", {
        method: "POST", headers: headers(cfg.id, cfg.secret),
        body: JSON.stringify({
          order_id: orderId, order_amount: amount, order_currency: "INR",
          customer_details: { customer_id: user.id.replace(/-/g, "").slice(0, 32), customer_phone: phone,
            customer_email: user.email || undefined },
          order_meta: { return_url: origin + "/api/partner/cashfree/recharge/return?order_id={order_id}" },
          order_note: "QORZ Hero wallet recharge"
        })
      });
      const result = await response.json();
      if (!response.ok || !result.payment_session_id) {
        console.error("Cashfree create order failed", response.status, result.type || result.code || "provider_error");
        return NextResponse.json({ error: result.message || "Cashfree could not create the payment session." }, { status: 502 });
      }
      const { error: insertError } = await admin.from("cashfree_payment_orders").insert({
        order_id: orderId, hero_user_id: user.id, amount, payment_session_id: result.payment_session_id, status: "created"
      });
      if (insertError) throw insertError;
      const { error: historyError } = await admin.from("recharge_history").insert({
        hero_user_id: user.id, amount, provider_order_id: orderId, status: "pending"
      });
      if (historyError) throw historyError;
      return NextResponse.json({ orderId, paymentSessionId: result.payment_session_id,
        environment: cfg.base.includes("sandbox") ? "sandbox" : "production" },
        { headers: { "Cache-Control": "no-store" } });
    }
    if (action === "verify") {
      const orderId = String(body.orderId || "");
      if (!/^qorz_hero_[a-f0-9]{32}$/.test(orderId)) return NextResponse.json({ error: "Invalid recharge order." }, { status: 400 });
      const { data: order, error: orderError } = await admin.from("cashfree_payment_orders")
        .select("order_id,hero_user_id,amount,status").eq("order_id", orderId).eq("hero_user_id", user.id).maybeSingle();
      if (orderError) throw orderError;
      if (!order) return NextResponse.json({ error: "Recharge order not found." }, { status: 404 });
      if (order.status === "success") {
        const { data: wallet } = await admin.from("recharge_wallet").select("balance").eq("hero_user_id", user.id).maybeSingle();
        return NextResponse.json({ status: "SUCCESS", balance: Number(wallet?.balance || 0) });
      }
      const [orderRes, paymentsRes] = await Promise.all([
        timedFetch(cfg.base + "/orders/" + encodeURIComponent(orderId), { headers: headers(cfg.id, cfg.secret) }),
        timedFetch(cfg.base + "/orders/" + encodeURIComponent(orderId) + "/payments", { headers: headers(cfg.id, cfg.secret) })
      ]);
      const [orderData, payments] = await Promise.all([orderRes.json(), paymentsRes.json()]);
      if (!orderRes.ok || !paymentsRes.ok) return NextResponse.json({ error: "Unable to verify payment with Cashfree. Please retry." }, { status: 502 });
      const paid = Array.isArray(payments) ? payments.find((p: any) => p.payment_status === "SUCCESS") : null;
      if (paid && orderData.order_status === "PAID" && Number(orderData.order_amount) === Number(order.amount)) {
        const { data: credit, error: creditError } = await admin.rpc("qorz_credit_cashfree_recharge", {
          p_order_id: orderId, p_cf_payment_id: String(paid.cf_payment_id)
        });
        if (creditError) throw creditError;
        return NextResponse.json({ status: "SUCCESS", balance: Number(credit?.balance || 0) });
      }
      const state = String(orderData.order_status || "ACTIVE").toUpperCase();
      if (["EXPIRED", "TERMINATED", "CANCELLED"].includes(state) ||
          (Array.isArray(payments) && payments.length > 0 && payments.every((p: any) => ["FAILED", "USER_DROPPED"].includes(p.payment_status)))) {
        await admin.from("cashfree_payment_orders").update({ status: "failed" }).eq("order_id", orderId);
        await admin.from("recharge_history").update({ status: "failed" }).eq("provider_order_id", orderId);
        return NextResponse.json({ status: "FAILED" });
      }
      return NextResponse.json({ status: "PENDING" });
    }
    return NextResponse.json({ error: "Unsupported wallet action." }, { status: 400 });
  } catch (error) {
    const detail = error && typeof error === "object"
      ? { message: "message" in error ? String((error as any).message) : "", code: "code" in error ? String((error as any).code) : "", details: "details" in error ? String((error as any).details) : "", hint: "hint" in error ? String((error as any).hint) : "" }
      : { message: String(error) };
    const message = detail.message || "Wallet payment failed.";
    console.error("QORZ Cashfree recharge error", JSON.stringify(detail));
    return NextResponse.json({ error: message }, { status: message.includes("sign-in") || message.includes("Session expired") ? 401 : 500 });
  }
}
