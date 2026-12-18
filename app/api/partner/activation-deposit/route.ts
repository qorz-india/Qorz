import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";
import { randomUUID } from "crypto";

export const runtime = "nodejs";
export const preferredRegion = "bom1";
const API_VERSION = "2025-01-01";
const timedFetch: typeof fetch = (input, init = {}) => fetch(input, { ...init, signal: AbortSignal.timeout(15000) });

function cashfreeConfig() {
  const id = process.env.CASHFREE_CLIENT_ID;
  const secret = process.env.CASHFREE_CLIENT_SECRET;
  if (!id || !secret) throw new Error("Cashfree Pay-In is not configured. Add CASHFREE_CLIENT_ID and CASHFREE_CLIENT_SECRET in Vercel.");
  const production = (process.env.CASHFREE_ENVIRONMENT || "sandbox").toLowerCase() === "production";
  return { id, secret, base: production ? "https://api.cashfree.com/pg" : "https://sandbox.cashfree.com/pg" };
}
function headers(id: string, secret: string) {
  return { "x-client-id": id, "x-client-secret": secret, "x-api-version": API_VERSION, "Content-Type": "application/json", Accept: "application/json" };
}
async function getClients(request: NextRequest) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token) throw new Error("Hero sign-in required.");
  const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const anon = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;
  const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
  if (!url || !anon || !service) throw new Error("Activation payment service is not configured.");
  const auth = createClient(url, anon, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: timedFetch } });
  const { data, error } = await auth.auth.getUser(token);
  if (error || !data.user) throw new Error("Session expired. Please log in again.");
  if (data.user.app_metadata?.account_type !== "partner" && data.user.user_metadata?.account_type !== "partner") throw new Error("QORZ Hero account required.");
  const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false }, global: { fetch: timedFetch } });
  return { user: data.user, admin };
}

export async function POST(request: NextRequest) {
  try {
    const { user, admin } = await getClients(request);
    const body = await request.json().catch(() => ({}));
    const action = String(body.action || "create");
    const cfg = cashfreeConfig();

    if (action === "create") {
      const { data: profile, error } = await admin.from("driver_profiles")
        .select("user_id,driver_type,approval_status,identity_verification_status,vehicle_documents_status,first_activation_deposit_status")
        .eq("user_id", user.id).maybeSingle();
      if (error) throw error;
      if (!profile) return NextResponse.json({ error: "Complete your Hero profile before activation." }, { status: 403 });
      if (profile.first_activation_deposit_status !== "not_paid") {
        return NextResponse.json({ error: "The one-time activation deposit has already been paid or processed." }, { status: 409 });
      }
      if (profile.identity_verification_status !== "auto_approved" || !["approved","verified"].includes(String(profile.approval_status || "").toLowerCase())) {
        return NextResponse.json({ error: "Identity verification and Admin approval are required before paying the activation deposit." }, { status: 403 });
      }
      if (profile.driver_type !== "spare_driver" && profile.vehicle_documents_status !== "approved") {
        return NextResponse.json({ error: "All required vehicle documents must be approved before activation." }, { status: 403 });
      }
      const { data: openOrders, error: openOrderError } = await admin.from("cashfree_payment_orders")
        .select("order_id,payment_session_id,created_at,status")
        .eq("hero_user_id", user.id).like("order_id", "qorz_activation_%")
        .eq("status", "created").order("created_at", { ascending: false }).limit(1);
      if (openOrderError) throw openOrderError;
      const existingOrder = openOrders?.[0];
      if (existingOrder?.payment_session_id) {
        return NextResponse.json({ orderId: existingOrder.order_id, paymentSessionId: existingOrder.payment_session_id,
          amount: 350, currency: "INR", environment: cfg.base.includes("sandbox") ? "sandbox" : "production" },
          { headers: { "Cache-Control": "no-store" } });
      }
      const orderId = "qorz_activation_" + randomUUID().replace(/-/g, "");
      const phone = (user.phone || user.user_metadata?.phone || "").replace(/\D/g, "").slice(-10);
      if (phone.length !== 10) return NextResponse.json({ error: "A verified 10-digit Hero mobile number is required." }, { status: 400 });
      const origin = process.env.NEXT_PUBLIC_SITE_URL || "https://qorz.in";
      const response = await timedFetch(cfg.base + "/orders", {
        method: "POST", headers: headers(cfg.id, cfg.secret),
        body: JSON.stringify({
          order_id: orderId, order_amount: 350, order_currency: "INR",
          customer_details: { customer_id: user.id.replace(/-/g, "").slice(0, 32), customer_phone: phone, customer_email: user.email || undefined },
          order_meta: { return_url: origin + "/api/partner/activation-deposit/return?order_id={order_id}" },
          order_note: "QORZ Hero one-time refundable activation deposit"
        })
      });
      const provider = await response.json();
      if (!response.ok || !provider.payment_session_id) {
        console.error("QORZ activation Cashfree order failed", response.status, provider.code || provider.type || "provider_error");
        return NextResponse.json({ error: provider.message || "Cashfree could not create the activation payment." }, { status: 502 });
      }
      const { error: insertError } = await admin.from("cashfree_payment_orders").insert({
        order_id: orderId, hero_user_id: user.id, amount: 350, payment_session_id: provider.payment_session_id, status: "created"
      });
      if (insertError) throw insertError;
      return NextResponse.json({ orderId, paymentSessionId: provider.payment_session_id, amount: 350, currency: "INR",
        environment: cfg.base.includes("sandbox") ? "sandbox" : "production" }, { headers: { "Cache-Control": "no-store" } });
    }

    if (action === "verify") {
      const orderId = String(body.orderId || "");
      if (!/^qorz_activation_[a-f0-9]{32}$/.test(orderId)) return NextResponse.json({ error: "Invalid activation order." }, { status: 400 });
      const { data: order, error } = await admin.from("cashfree_payment_orders")
        .select("order_id,hero_user_id,amount,status").eq("order_id", orderId).eq("hero_user_id", user.id).maybeSingle();
      if (error) throw error;
      if (!order || Number(order.amount) !== 350) return NextResponse.json({ error: "Activation payment order not found." }, { status: 404 });
      if (order.status === "success") {
        const { data: deposit } = await admin.from("hero_activation_deposits")
          .select("status,refund_due_at").eq("hero_user_id", user.id).maybeSingle();
        return NextResponse.json({ status: "SUCCESS", depositStatus: deposit?.status || "paid", refundDueAt: deposit?.refund_due_at || null });
      }
      const [orderResponse, paymentResponse] = await Promise.all([
        timedFetch(cfg.base + "/orders/" + encodeURIComponent(orderId), { headers: headers(cfg.id, cfg.secret) }),
        timedFetch(cfg.base + "/orders/" + encodeURIComponent(orderId) + "/payments", { headers: headers(cfg.id, cfg.secret) })
      ]);
      const [providerOrder, payments] = await Promise.all([orderResponse.json(), paymentResponse.json()]);
      if (!orderResponse.ok || !paymentResponse.ok) return NextResponse.json({ error: "Unable to verify payment with Cashfree. Retry shortly." }, { status: 502 });
      const paid = Array.isArray(payments) ? payments.find((p: any) => p.payment_status === "SUCCESS") : null;
      if (paid && providerOrder.order_status === "PAID" && Number(providerOrder.order_amount) === 350) {
        const { data: recorded, error: recordError } = await admin.rpc("qorz_record_hero_activation_deposit", {
          p_order_id: orderId, p_cf_payment_id: String(paid.cf_payment_id)
        });
        if (recordError) throw recordError;
        return NextResponse.json({ status: "SUCCESS", depositStatus: recorded?.status || "paid", refundDueAt: recorded?.refund_due_at || null });
      }
      const state = String(providerOrder.order_status || "ACTIVE").toUpperCase();
      if (["EXPIRED","TERMINATED","CANCELLED"].includes(state) ||
          (Array.isArray(payments) && payments.length > 0 && payments.every((p: any) => ["FAILED","USER_DROPPED"].includes(p.payment_status)))) {
        await admin.from("cashfree_payment_orders").update({ status: "failed" }).eq("order_id", orderId).eq("hero_user_id", user.id);
        return NextResponse.json({ status: "FAILED" });
      }
      return NextResponse.json({ status: "PENDING" });
    }
    return NextResponse.json({ error: "Unsupported activation deposit action." }, { status: 400 });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Activation deposit failed.";
    console.error("QORZ Hero activation deposit error", message);
    return NextResponse.json({ error: message }, { status: message.includes("sign-in") || message.includes("Session expired") ? 401 : 500 });
  }
}
