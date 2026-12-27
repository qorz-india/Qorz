import { NextRequest, NextResponse } from "next/server";
import { createClient } from "@supabase/supabase-js";

export const runtime = "nodejs";
export const preferredRegion = "bom1";
const API_VERSION = "2025-01-01";

export async function GET(request: NextRequest) {
  const orderId = request.nextUrl.searchParams.get("order_id") || "";
  if (!/^qorz_activation_[a-f0-9]{32}$/.test(orderId)) {
    return new NextResponse("<h2>Invalid QORZ activation order.</h2>", { status: 400, headers: { "Content-Type": "text/html; charset=utf-8" } });
  }
  try {
    const url = process.env.NEXT_PUBLIC_SUPABASE_URL;
    const service = process.env.SUPABASE_SERVICE_ROLE_KEY;
    const id = process.env.CASHFREE_CLIENT_ID;
    const secret = process.env.CASHFREE_CLIENT_SECRET;
    if (!url || !service || !id || !secret) throw new Error("Activation verification is not configured.");
    const production = (process.env.CASHFREE_ENVIRONMENT || "").toLowerCase() === "production";
    const base = production ? "https://api.cashfree.com/pg" : "https://sandbox.cashfree.com/pg";
    const headers = { "x-client-id": id, "x-client-secret": secret, "x-api-version": API_VERSION, Accept: "application/json" };
    const admin = createClient(url, service, { auth: { autoRefreshToken: false, persistSession: false } });
    const { data: order, error } = await admin.from("cashfree_payment_orders")
      .select("order_id,hero_user_id,amount,status").eq("order_id", orderId).maybeSingle();
    if (error) throw error;
    if (!order || Number(order.amount) !== 350) throw new Error("Activation order not found.");
    const response = await fetch(base + "/orders/" + encodeURIComponent(orderId) + "/payments", {
      headers, signal: AbortSignal.timeout(15000)
    });
    const payments = await response.json();
    if (!response.ok) throw new Error("Cashfree verification is temporarily unavailable.");
    const paid = Array.isArray(payments) ? payments.find((p: any) => p.payment_status === "SUCCESS") : null;
    if (paid && Number(paid.payment_amount) === 350 && paid.payment_currency === "INR") {
      const { error: recordError } = await admin.rpc("qorz_credit_hero_first_recharge", {
        p_order_id: orderId, p_cf_payment_id: String(paid.cf_payment_id)
      });
      if (recordError) throw recordError;
      return new NextResponse(
        "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>QORZ First Wallet Recharge</title></head><body style=\"font-family:Arial,sans-serif;max-width:560px;margin:48px auto;padding:20px;color:#29231f\"><h2 style=\"color:#e96a1a\">QORZ first wallet recharge received</h2><p>Your first ₹350 recharge was credited successfully.</p><p>The balance is available immediately for subscriptions and commission.</p><p>You can return to the QORZ Hero app.</p></body></html>",
        { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } }
      );
    }
    return new NextResponse(
      "<!doctype html><html><body style=\"font-family:Arial,sans-serif;max-width:560px;margin:48px auto;padding:20px\"><h2>Payment is being verified</h2><p>Return to QORZ Hero and refresh your KYC status shortly.</p></body></html>",
      { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } }
    );
  } catch (error) {
    console.error("QORZ activation return verification failed", error instanceof Error ? error.message : "Unknown error");
    return new NextResponse(
      "<!doctype html><html><body style=\"font-family:Arial,sans-serif;max-width:560px;margin:48px auto;padding:20px\"><h2>Payment verification pending</h2><p>Open QORZ Hero and check your KYC status again in a moment.</p></body></html>",
      { status: 503, headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } }
    );
  }
}
