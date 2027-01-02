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
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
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
const statusText: Record<string, string> = {
  requested: "Your booking request has been received.",
  searching: "We are finding a QORZ Hero for your booking.",
  accepted: "Your QORZ Hero has accepted the booking.",
  assigned: "A QORZ Hero has been assigned to your booking.",
  driver_assigned: "A QORZ Hero has been assigned to your booking.",
  driver_arrived: "Your QORZ Hero has arrived at the pickup location.",
  arrived: "Your QORZ Hero has arrived at the pickup location.",
  trip_started: "Your trip has started. Have a safe journey!",
  in_progress: "Your trip is in progress.",
  ongoing: "Your trip is in progress.",
  completed: "Your QORZ trip is complete. Your bill is ready.",
  cancelled: "Your QORZ booking has been cancelled.",
  rejected: "Your QORZ booking request was not accepted.",
  expired: "Your QORZ booking request has expired.",
};

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const firebaseRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!supabaseUrl || !serviceRoleKey) return json({ error: "Supabase function environment is incomplete" }, 500);
  const suppliedSecret = req.headers.get("x-qorz-scheduled-dispatch") || "";
  if (!suppliedSecret) return json({ error: "Internal notification authorization required" }, 401);

  const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authorized, error: authError } = await admin.rpc("qorz_validate_scheduled_dispatch_secret", { p_secret: suppliedSecret });
  if (authError || authorized !== true) return json({ error: "Notification authorization failed" }, 401);
  if (!firebaseRaw) return json({ error: "FIREBASE_SERVICE_ACCOUNT_JSON secret is not configured" }, 503);

  let payload: any;
  try { payload = await req.json(); } catch { return json({ error: "Invalid webhook payload" }, 400); }
  const record = payload?.record || {};
  const oldRecord = payload?.old_record || {};
  const bookingId = String(record.id || "");
  const status = String(record.status || "").toLowerCase();
  const previousStatus = String(oldRecord.status || "").toLowerCase();
  const statusChanged = status !== previousStatus;
  const finalFareChanged = String(record.final_fare ?? "") !== String(oldRecord.final_fare ?? "");
  const paymentAmountChanged = String(record.payment_amount ?? "") !== String(oldRecord.payment_amount ?? "");
  const billAmount = Number(record.final_fare ?? record.payment_amount ?? 0);
  const billReady = !statusChanged &&
    ["completed", "paid"].includes(status) &&
    (finalFareChanged || paymentAmountChanged) &&
    Number.isFinite(billAmount) && billAmount > 0;
  if (payload?.table !== "bookings" || !bookingId || !status || (!statusChanged && !billReady)) {
    return json({ ok: true, sent: 0, reason: "No customer-visible booking event in payload" });
  }
  const eventStatus = billReady ? "bill_ready" : status;

  const { data: booking, error: bookingError } = await admin.from("bookings")
    .select("id,user_id,booking_code,status")
    .eq("id", bookingId).maybeSingle();
  if (bookingError || !booking) return json({ error: "Booking could not be loaded" }, 404);
  const { data: tokenRows, error: tokenError } = await admin.from("customer_push_tokens")
    .select("fcm_token").eq("user_id", booking.user_id);
  if (tokenError) return json({ error: "Customer push tokens could not be loaded" }, 500);
  const tokens = Array.from(new Set((tokenRows || []).map((row: any) => String(row.fcm_token || "").trim()).filter(Boolean)));
  if (!tokens.length) return json({ ok: true, sent: 0, reason: "No registered Customer devices" });

  let account: any;
  try { account = JSON.parse(firebaseRaw); } catch { return json({ error: "Firebase service-account JSON is invalid" }, 500); }
  if (!account.project_id || !account.client_email || !account.private_key) return json({ error: "Firebase service account is incomplete" }, 500);
  try {
    const accessToken = await firebaseAccessToken(account);
    const title = billReady ? "Your QORZ bill is ready" : "QORZ Booking Update";
    const body = billReady
      ? "Your final trip bill is ready. Open QORZ to view the bill."
      : statusText[status] || "Your QORZ booking has been updated.";
    const eventKey = [bookingId, previousStatus || "created", eventStatus,
      String(record.final_fare ?? ""), String(record.payment_amount ?? "")].join(":");
    const results = await Promise.all(tokens.map(async (token) => {
      const response = await fetch("https://fcm.googleapis.com/v1/projects/" + account.project_id + "/messages:send", {
        method: "POST", headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token, notification: { title, body },
          data: { type: "booking_update", event_type: eventStatus, booking_id: bookingId, booking_code: String(booking.booking_code || ""), previous_status: previousStatus, status: eventStatus, booking_status: status, event_key: eventKey, title, body },
          android: { priority: "HIGH", ttl: "86400s", notification: { channel_id: "qorz_customer_updates", sound: "default" } },
        } }),
      });
      const result = await response.json().catch(() => ({}));
      return { token, ok: response.ok, result };
    }));
    const sent = results.filter((item) => item.ok).length;
    // Record provider rejection reasons without ever logging device tokens or credentials.
    const failedDetails = results.filter((item) => !item.ok).slice(0, 5).map((item) => ({
      status: String(item.result?.error?.status || "UNKNOWN"),
      message: String(item.result?.error?.message || "FCM send failed").slice(0, 180),
      errorCodes: Array.isArray(item.result?.error?.details)
        ? item.result.error.details.map((detail: any) => String(detail?.errorCode || "")).filter(Boolean).slice(0, 4)
        : [],
    }));
    const invalid = results.filter((item) => item.result?.error?.details?.some((detail: any) => detail?.errorCode === "UNREGISTERED")).map((item) => item.token);
    if (invalid.length) {
      const { error } = await admin.from("customer_push_tokens").delete().in("fcm_token", invalid);
      if (error) console.error("QORZ stale Customer booking token cleanup failed", error.message);
    }
    console.log("QORZ Customer booking push", { booking_id: bookingId, from: previousStatus, to: status, registered_tokens: tokens.length, sent, failed: tokens.length - sent, failed_details: failedDetails });
    return json({ ok: sent > 0, booking_id: bookingId, sent, failed: tokens.length - sent }, sent > 0 ? 200 : 502);
  } catch (error) {
    console.error("QORZ Customer booking push failed", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Customer booking push delivery failed" }, 502);
  }
});
