import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });
}
function base64Url(bytes: Uint8Array) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function encodeText(value: string) { return base64Url(new TextEncoder().encode(value)); }
function pemBytes(pem: string) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
async function firebaseAccessToken(account: Record<string, string>) {
  const issued = Math.floor(Date.now() / 1000);
  const unsigned = encodeText(JSON.stringify({ alg: "RS256", typ: "JWT" })) + "." +
    encodeText(JSON.stringify({ iss: account.client_email, scope: "https://www.googleapis.com/auth/firebase.messaging", aud: "https://oauth2.googleapis.com/token", iat: issued, exp: issued + 3600 }));
  const key = await crypto.subtle.importKey("pkcs8", pemBytes(account.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned)));
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: unsigned + "." + base64Url(signature) }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) throw new Error("Firebase OAuth exchange failed");
  return result.access_token as string;
}
const activeStatuses = ["accepted", "assigned", "driver_assigned", "driver_arrived", "arrived", "trip_started", "in_progress"];
const customerQuickReplies: Record<string, string> = {
  customer_here: "I'm here.",
  customer_2min: "I'll be there in 2 minutes.",
  customer_at_gate: "I'm at the gate.",
  customer_cant_see: "I can't see you.",
};

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);
  const authorization = req.headers.get("Authorization") || "";
  if (!authorization.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const rawAccount = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!supabaseUrl || !anonKey || !serviceRoleKey) return json({ error: "Supabase environment is incomplete" }, 500);
  if (!rawAccount) return json({ error: "Firebase service account secret is unavailable" }, 503);

  let body: Record<string, unknown>;
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON" }, 400); }
  const messageId = String(body.message_id || "");
  if (!messageId) return json({ error: "message_id is required" }, 400);

  const userClient = createClient(supabaseUrl, anonKey, { global: { headers: { Authorization: authorization } } });
  const { data: authData, error: authError } = await userClient.auth.getUser();
  if (authError || !authData.user) return json({ error: "Invalid Customer session" }, 401);
  const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false, autoRefreshToken: false } });

  const { data: message, error: messageError } = await admin.from("chat_messages")
    .select("id,booking_id,sender_id,sender_type,message_type,quick_reply_id,original_text,english_text")
    .eq("id", messageId).maybeSingle();
  if (messageError || !message) return json({ error: "Chat message not found" }, 404);
  if (message.sender_type !== "customer" || message.sender_id !== authData.user.id) {
    return json({ error: "Only the Customer author can dispatch this notification" }, 403);
  }
  const { data: booking, error: bookingError } = await admin.from("bookings")
    .select("id,user_id,assigned_driver_id,status,booking_code")
    .eq("id", message.booking_id).maybeSingle();
  if (bookingError || !booking) return json({ error: "Booking not found" }, 404);
  if (booking.user_id !== authData.user.id || !booking.assigned_driver_id ||
      !activeStatuses.includes(String(booking.status).toLowerCase())) {
    return json({ error: "Booking has no active assigned Hero for this Customer" }, 403);
  }

  const { data: tokenRows, error: tokenError } = await admin.from("partner_push_tokens")
    .select("token").eq("user_id", booking.assigned_driver_id);
  if (tokenError) return json({ error: "Could not load Hero push tokens" }, 500);
  const tokens = Array.from(new Set((tokenRows || []).map((row: { token: string }) => String(row.token || "")).filter(Boolean)));
  if (!tokens.length) return json({ booking_id: booking.id, registered_tokens: 0, sent: 0, failed: 0 });

  let account: Record<string, string>;
  try { account = JSON.parse(rawAccount); } catch { return json({ error: "Firebase service account JSON is invalid" }, 500); }
  if (!account.project_id || !account.client_email || !account.private_key) return json({ error: "Firebase service account is incomplete" }, 500);

  try {
    const accessToken = await firebaseAccessToken(account);
    const text = String(message.original_text || message.english_text || customerQuickReplies[String(message.quick_reply_id || "")] || "New customer chat message").trim();
    const title = "New message from your QORZ Customer";
    const notificationBody = text.length > 140 ? text.slice(0, 137) + "..." : text;
    const results = await Promise.all(tokens.map(async (token) => {
      const response = await fetch(`https://fcm.googleapis.com/v1/projects/${account.project_id}/messages:send`, {
        method: "POST",
        headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token, notification: { title, body: notificationBody },
          data: { type: "customer_chat_message", qorz_booking: "true", booking_id: String(booking.id), booking_code: String(booking.booking_code || ""), message_id: String(message.id), title, body: notificationBody },
          android: { priority: "HIGH", ttl: "86400s", notification: { channel_id: "qorz_chat_messages", sound: "default", click_action: "QORZ_OPEN_CHAT" } },
        } }),
      });
      const result = await response.json().catch(() => ({}));
      return { ok: response.ok, errorCode: result?.error?.details?.[0]?.errorCode || result?.error?.status || null };
    }));
    return json({ booking_id: booking.id, registered_tokens: tokens.length, sent: results.filter(x => x.ok).length, failed: results.filter(x => !x.ok).length });
  } catch {
    return json({ error: "FCM delivery failed" }, 502);
  }
});
