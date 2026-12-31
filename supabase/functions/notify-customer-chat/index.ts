import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

function base64Url(bytes: Uint8Array) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\\+/g, "-").replace(/\\//g, "_");
}

function encodeText(value: string) {
  return base64Url(new TextEncoder().encode(value));
}

function pemBytes(pem: string) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\\s/g, "");
  const binary = atob(body);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

async function firebaseAccessToken(serviceAccount: Record<string, string>) {
  const issued = Math.floor(Date.now() / 1000);
  const header = encodeText(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = encodeText(JSON.stringify({
    iss: serviceAccount.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: issued,
    exp: issued + 3600,
  }));
  const unsigned = header + "." + claims;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemBytes(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsigned),
  ));
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: unsigned + "." + base64Url(signature),
    }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) {
    throw new Error("Firebase OAuth token exchange failed.");
  }
  return result.access_token as string;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);

  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const authorization = req.headers.get("Authorization") || "";
  if (!serviceRoleKey || authorization !== "Bearer " + serviceRoleKey) {
    return json({ error: "Internal service authentication required." }, 401);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const firebaseRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!supabaseUrl || !firebaseRaw) {
    return json({ error: "Customer chat push service is not configured." }, 503);
  }

  let body: { message_id?: unknown };
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON body." }, 400); }
  const messageId = typeof body.message_id === "string" ? body.message_id.trim() : "";
  if (!messageId) return json({ error: "message_id is required." }, 400);

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const { data: message, error: messageError } = await admin
    .from("chat_messages")
    .select("id,booking_id,sender_id,sender_type,original_text,english_text,message_type,quick_reply_id")
    .eq("id", messageId)
    .maybeSingle();
  if (messageError) return json({ error: "Could not load the chat message." }, 500);
  if (!message || message.sender_type !== "driver") {
    return json({ error: "Hero chat message not found." }, 404);
  }

  const { data: booking, error: bookingError } = await admin
    .from("bookings")
    .select("id,user_id,booking_code,assigned_driver_id")
    .eq("id", message.booking_id)
    .maybeSingle();
  if (bookingError) return json({ error: "Could not load the booking owner." }, 500);
  if (!booking || booking.assigned_driver_id !== message.sender_id) {
    return json({ error: "The message sender is not the assigned Hero." }, 403);
  }

  const { data: tokens, error: tokenError } = await admin
    .from("customer_push_tokens")
    .select("fcm_token")
    .eq("user_id", booking.user_id);
  if (tokenError) return json({ error: "Could not load Customer push tokens." }, 500);
  const uniqueTokens = Array.from(new Set((tokens || [])
    .map((row: { fcm_token?: string }) => String(row.fcm_token || "").trim())
    .filter(Boolean)));
  if (!uniqueTokens.length) return json({ ok: true, sent: 0, reason: "No registered Customer devices." });

  let serviceAccount: Record<string, string>;
  try { serviceAccount = JSON.parse(firebaseRaw); } catch {
    return json({ error: "Firebase service-account JSON is invalid." }, 500);
  }
  if (!serviceAccount.project_id || !serviceAccount.client_email || !serviceAccount.private_key) {
    return json({ error: "Firebase service account is incomplete." }, 500);
  }

  try {
    const accessToken = await firebaseAccessToken(serviceAccount);
    const bodyText = String(message.original_text || message.english_text ||
      (message.quick_reply_id ? "Your QORZ Hero sent you a message." : "You have a new chat message.")).slice(0, 1000);
    const data = {
      type: "chat_message",
      booking_id: String(booking.id),
      booking_code: String(booking.booking_code || ""),
      message_id: String(message.id),
      title: "New message from your QORZ Hero",
      body: bodyText,
    };
    const results = await Promise.all(uniqueTokens.map(async (token) => {
      const response = await fetch(
        `https://fcm.googleapis.com/v1/projects/${serviceAccount.project_id}/messages:send`,
        {
          method: "POST",
          headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
          body: JSON.stringify({
            message: {
              token,
              data,
              android: { priority: "HIGH", ttl: "60s" },
            },
          }),
        },
      );
      const result = await response.json().catch(() => ({}));
      return { ok: response.ok, status: response.status, result };
    }));
    const sent = results.filter((result) => result.ok).length;
    return json({
      ok: true,
      booking_id: booking.id,
      registered_devices: uniqueTokens.length,
      sent,
      failed: uniqueTokens.length - sent,
    });
  } catch (error) {
    console.error("QORZ Customer chat FCM delivery failed", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Customer chat push delivery failed." }, 502);
  }
});
