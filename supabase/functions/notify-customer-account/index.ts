import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-qorz-scheduled-dispatch",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" } });
}
function base64Url(bytes: Uint8Array) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function pemBytes(pem: string) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body);
  return Uint8Array.from(binary, (character) => character.charCodeAt(0));
}
async function firebaseAccessToken(account: any) {
  const now = Math.floor(Date.now() / 1000);
  const encode = (value: unknown) => base64Url(new TextEncoder().encode(JSON.stringify(value)));
  const unsigned = encode({ alg: "RS256", typ: "JWT" }) + "." + encode({
    iss: account.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600,
  });
  const key = await crypto.subtle.importKey("pkcs8", pemBytes(account.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned)));
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: unsigned + "." + base64Url(signature) }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) throw new Error("Firebase OAuth token exchange failed");
  return String(result.access_token);
}
async function makeEventKey(value: unknown) {
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(JSON.stringify(value))));
  return Array.from(digest).map((byte) => byte.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);
  const url = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const firebaseRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!url || !serviceKey) return json({ error: "Supabase function environment is incomplete" }, 500);
  const secret = req.headers.get("x-qorz-scheduled-dispatch") || "";
  if (!secret) return json({ error: "Internal notification authorization required" }, 401);
  const admin = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authorized, error: authError } = await admin.rpc("qorz_validate_scheduled_dispatch_secret", { p_secret: secret });
  if (authError || authorized !== true) return json({ error: "Notification authorization failed" }, 401);
  if (!firebaseRaw) return json({ error: "FIREBASE_SERVICE_ACCOUNT_JSON is not configured" }, 503);

  let payload: any;
  try { payload = await req.json(); } catch { return json({ error: "Invalid webhook payload" }, 400); }
  const row = payload?.record || {};
  const table = String(payload?.table || "");
  const userId = table === "customers" ? String(row.id || "") : String(row.user_id || "");
  if (!userId || !["customers", "customer_wallet_transactions"].includes(table)) {
    return json({ error: "Unsupported Customer account event" }, 400);
  }

  let title = "QORZ Account Update";
  let body = "Your QORZ account has been updated.";
  let type = "account_update";
  if (table === "customer_wallet_transactions") {
    const amount = Number(row.amount || 0);
    const transactionType = String(row.transaction_type || "").toLowerCase();
    if (!Number.isFinite(amount) || amount <= 0 || /(debit|withdraw|deduct|spend|payment|fare)/.test(transactionType)) {
      return json({ ok: true, sent: 0, reason: "Not a wallet credit event" });
    }
    title = "QORZ Wallet Updated";
    body = "₹" + amount.toLocaleString("en-IN", { maximumFractionDigits: 2 }) + " has been added to your QORZ wallet.";
    type = "wallet_credit";
  } else {
    title = "QORZ Profile Updated";
    body = "Your QORZ profile details were updated successfully.";
    type = "profile_updated";
  }

  let account: any;
  try { account = JSON.parse(firebaseRaw); } catch { return json({ error: "Firebase service-account JSON is invalid" }, 500); }
  if (!account.project_id || !account.client_email || !account.private_key) return json({ error: "Firebase service account is incomplete" }, 500);

  const { data: tokenRows, error: tokenError } = await admin.from("customer_push_tokens")
    .select("fcm_token").eq("user_id", userId);
  if (tokenError) return json({ error: "Could not load Customer push tokens" }, 500);
  const tokens = Array.from(new Set((tokenRows || []).map((item: any) => String(item.fcm_token || "").trim()).filter(Boolean)));
  if (!tokens.length) return json({ ok: true, sent: 0, reason: "No registered Customer devices" });

  const eventId = table === "customers"
    ? String(payload?.event_timestamp || row.updated_at || new Date().toISOString())
    : String(row.id || payload?.event_timestamp || new Date().toISOString());
  let access: string;
  try { access = await firebaseAccessToken(account); }
  catch (error) {
    console.error("QORZ Customer account push Firebase authentication failed", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Firebase authentication failed" }, 502);
  }
  const results = await Promise.all(tokens.map(async (token) => {
    const key = await makeEventKey({ table, eventId, userId, token, type });
    const { error: claimError } = await admin.from("qorz_push_notification_events").insert({ event_key: key });
    if (claimError?.code === "23505") return { token, ok: true, duplicate: true, result: {} };
    if (claimError) return { token, ok: false, duplicate: false, result: { error: { message: "Could not claim push delivery" } } };
    try {
      const response = await fetch("https://fcm.googleapis.com/v1/projects/" + account.project_id + "/messages:send", {
        method: "POST", headers: { Authorization: "Bearer " + access, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token, notification: { title, body },
          data: { type, event_id: eventId, title, body },
          android: { priority: "HIGH", ttl: "86400s", notification: { channel_id: "qorz_customer_updates", sound: "default" } },
        } }),
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) await admin.from("qorz_push_notification_events").delete().eq("event_key", key);
      if (result?.error?.details?.some((detail: any) => detail?.errorCode === "UNREGISTERED")) {
        await admin.from("customer_push_tokens").delete().eq("fcm_token", token);
      }
      return { token, ok: response.ok, duplicate: false, result };
    } catch (error) {
      await admin.from("qorz_push_notification_events").delete().eq("event_key", key);
      return { token, ok: false, duplicate: false, result: { error: { message: error instanceof Error ? error.message : "FCM request failed" } } };
    }
  }));
  const sent = results.filter((item) => item.ok && !item.duplicate).length;
  const duplicates = results.filter((item) => item.duplicate).length;
  const failed = results.filter((item) => !item.ok).length;
  console.log("QORZ Customer account push", { table, event_id: eventId, type, token_count: tokens.length, sent, duplicates, failed });
  return json({ ok: sent + duplicates > 0, sent, duplicates, failed }, failed && !sent && !duplicates ? 502 : 200);
});
