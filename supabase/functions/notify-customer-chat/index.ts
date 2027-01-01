import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const activeStatuses = ["accepted", "assigned", "driver_assigned", "driver_arrived", "arrived", "trip_started", "in_progress", "ongoing"];

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}
function base64Url(bytes: Uint8Array) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function pemBytes(pem: string) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
async function firebaseAccessToken(account: any) {
  const now = Math.floor(Date.now() / 1000);
  const encode = (value: unknown) => base64Url(new TextEncoder().encode(JSON.stringify(value)));
  const unsigned = encode({ alg: "RS256", typ: "JWT" }) + "." + encode({
    iss: account.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  });
  const key = await crypto.subtle.importKey("pkcs8", pemBytes(account.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned)));
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: unsigned + "." + base64Url(signature) }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) throw new Error("Firebase OAuth token exchange failed");
  return String(result.access_token);
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const accountRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  // This webhook authenticates with the dispatch secret or service-role key;
  // it does not create an anon client, so SUPABASE_ANON_KEY is not required.
  if (!supabaseUrl || !serviceRoleKey) return json({ error: "Supabase function environment is incomplete" }, 500);
  const authorization = req.headers.get("Authorization") || "";
  const serviceAuthenticated = authorization === "Bearer " + serviceRoleKey && req.headers.get("apikey") === serviceRoleKey;
  const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false, autoRefreshToken: false } });
  if (!serviceAuthenticated) {
    const suppliedSecret = req.headers.get("x-qorz-scheduled-dispatch") || "";
    if (!suppliedSecret) return json({ error: "Service authentication required" }, 401);
    const { data: authorized, error: authError } = await admin.rpc("qorz_validate_scheduled_dispatch_secret", { p_secret: suppliedSecret });
    if (authError || authorized !== true) return json({ error: "Service authentication required" }, 401);
  }
  if (!accountRaw) return json({ error: "FIREBASE_SERVICE_ACCOUNT_JSON secret is not configured" }, 503);

  let body: any;
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const messageId = String(body?.message_id || body?.record?.id || "");
  if (!messageId) return json({ error: "message_id is required" }, 400);

  let account: any;
  try { account = JSON.parse(accountRaw); } catch { return json({ error: "Firebase service account secret is invalid JSON" }, 500); }
  if (!account.project_id || !account.client_email || !account.private_key) return json({ error: "Firebase service account is incomplete" }, 500);

  const { data: message, error: messageError } = await admin
    .from("chat_messages")
    .select("id,booking_id,sender_id,sender_type,message_type,quick_reply_id,original_text,english_text")
    .eq("id", messageId)
    .maybeSingle();
  if (messageError || !message) return json({ error: "Chat message not found" }, 404);

  const { data: booking, error: bookingError } = await admin
    .from("bookings")
    .select("id,user_id,assigned_driver_id,booking_code,status")
    .eq("id", message.booking_id)
    .maybeSingle();
  if (bookingError || !booking) return json({ error: "Booking not found" }, 404);
  if (!activeStatuses.includes(String(booking.status || "").toLowerCase())) {
    return json({ ok: true, sent: 0, reason: "Booking chat is closed" });
  }

  const senderType = String(message.sender_type || "").toLowerCase();
  if (senderType === "driver" && booking.assigned_driver_id !== message.sender_id) {
    return json({ error: "Message sender is not the assigned Hero" }, 403);
  }
  if (senderType === "customer" && booking.user_id !== message.sender_id) {
    return json({ error: "Message sender is not the booking Customer" }, 403);
  }
  const customerRecipient = senderType === "driver";
  const recipientId = customerRecipient ? booking.user_id : senderType === "customer" ? booking.assigned_driver_id : null;
  if (!recipientId) return json({ ok: true, sent: 0, reason: "No valid chat recipient" });

  const tokenTable = customerRecipient ? "customer_push_tokens" : "partner_push_tokens";
  const tokenColumn = customerRecipient ? "fcm_token" : "token";
  const { data: tokenRows, error: tokenError } = await admin
    .from(tokenTable)
    .select(tokenColumn)
    .eq("user_id", recipientId);
  if (tokenError) return json({ error: "Could not load recipient push tokens" }, 500);
  const tokens = Array.from(new Set((tokenRows || []).map((row: any) => String(row[tokenColumn] || "").trim()).filter(Boolean)));
  if (!tokens.length) return json({ ok: true, sent: 0, reason: "Recipient has no registered push token" });

  const text = String(message.english_text || message.original_text || message.quick_reply_id || "New chat message").trim().slice(0, 180);
  const title = customerRecipient ? "New message from your QORZ Hero" : "New message from your QORZ Customer";
  let accessToken: string;
  try {
    accessToken = await firebaseAccessToken(account);
  } catch (error) {
    console.error("QORZ chat push Firebase authentication failed", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Firebase authentication failed" }, 502);
  }
  let results: any[];
  try {
    results = await Promise.all(tokens.map(async (token) => {
    const response = await fetch("https://fcm.googleapis.com/v1/projects/" + account.project_id + "/messages:send", {
      method: "POST",
      headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
      body: JSON.stringify({
        message: {
          token,
          // Data-only so Customer and Hero clients handle foreground/background consistently.
          data: {
            type: "chat_message",
            booking_id: String(booking.id),
            booking_code: String(booking.booking_code || ""),
            message_id: String(message.id),
            title,
            body: text,
          },
          android: { priority: "HIGH", ttl: "86400s", notification: { channel_id: "qorz_chat", sound: "default" } },
        },
      }),
    });
    const result = await response.json().catch(() => ({}));
    return { token, ok: response.ok, result };
    }));
  } catch (error) {
    console.error("QORZ chat push FCM request failed", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Firebase message delivery failed" }, 502);
  }
  const sent = results.filter((result) => result.ok).length;
  const invalidTokens = results.filter((result) => result.result?.error?.details?.some((item: any) => item?.errorCode === "UNREGISTERED")).map((result) => result.token);
  if (invalidTokens.length) {
    const { error } = await admin.from(tokenTable).delete().in(tokenColumn, invalidTokens);
    if (error) console.error("QORZ stale chat token cleanup failed", error.message);
  }
  const failures = results.filter((result) => !result.ok).map((result) => ({
    status: result.result?.error?.status || "UNKNOWN",
    message: result.result?.error?.message || "FCM send failed",
  }));
  console.log("QORZ chat push delivery", { message_id: messageId, recipient_type: customerRecipient ? "customer" : "hero", token_count: tokens.length, sent, failed: failures.length });
  return json({ ok: sent > 0, sent, failed: failures.length, failures: failures.slice(0, 3) }, sent > 0 ? 200 : 502);
});
