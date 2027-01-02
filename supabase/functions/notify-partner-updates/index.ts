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
async function eventKey(value: unknown) {
  const bytes = new TextEncoder().encode(JSON.stringify(value));
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  return Array.from(digest).map((b) => b.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const firebaseRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!supabaseUrl || !serviceRoleKey) return json({ error: "Supabase environment is incomplete" }, 500);
  const suppliedSecret = req.headers.get("x-qorz-scheduled-dispatch") || "";
  if (!suppliedSecret) return json({ error: "Internal notification authorization required" }, 401);
  const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authorized, error: authError } = await admin.rpc("qorz_validate_scheduled_dispatch_secret", { p_secret: suppliedSecret });
  if (authError || authorized !== true) return json({ error: "Notification authorization failed" }, 401);
  if (!firebaseRaw) return json({ error: "FIREBASE_SERVICE_ACCOUNT_JSON is not configured" }, 503);
  let account: any;
  try { account = JSON.parse(firebaseRaw); } catch { return json({ error: "Firebase service-account JSON is invalid" }, 500); }
  if (!account.project_id || !account.client_email || !account.private_key) return json({ error: "Firebase service account is incomplete" }, 500);
  let payload: any;
  try { payload = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }

  const accessToken = await firebaseAccessToken(account);
  const send = async (userId: string, data: Record<string, string>, keyValue: unknown) => {
    const key = await eventKey(keyValue);
    const { error: claimError } = await admin.from("qorz_push_notification_events").insert({ event_key: key });
    if (claimError?.code === "23505") return { sent: 0, duplicate: true };
    if (claimError) throw new Error("Could not claim notification event");
    const { data: tokenRows, error: tokenError } = await admin.from("partner_push_tokens").select("token").eq("user_id", userId);
    if (tokenError) { await admin.from("qorz_push_notification_events").delete().eq("event_key", key); throw new Error("Could not load Hero push tokens"); }
    const tokens = Array.from(new Set((tokenRows || []).map((row: any) => String(row.token || "").trim()).filter(Boolean)));
    if (!tokens.length) { await admin.from("qorz_push_notification_events").delete().eq("event_key", key); return { sent: 0, noTokens: true }; }
    const results = await Promise.all(tokens.map(async (token) => {
      const response = await fetch("https://fcm.googleapis.com/v1/projects/" + account.project_id + "/messages:send", {
        method: "POST", headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
        body: JSON.stringify({ message: { token, data, android: { priority: "HIGH", ttl: "86400s" } } }),
      });
      const result = await response.json().catch(() => ({}));
      return { token, ok: response.ok, result };
    }));
    const sent = results.filter((r) => r.ok).length;
    const failedDetails = results.filter((r) => !r.ok).slice(0, 5).map((r) => ({
      status: String(r.result?.error?.status || "UNKNOWN"),
      message: String(r.result?.error?.message || "FCM send failed").slice(0, 180),
      errorCodes: Array.isArray(r.result?.error?.details)
        ? r.result.error.details.map((detail: any) => String(detail?.errorCode || "")).filter(Boolean).slice(0, 4)
        : [],
    }));
    console.log("QORZ Hero push delivery", { type: data.type || "unknown", event_key: key, registered_tokens: tokens.length, sent, failed: tokens.length - sent, failed_details: failedDetails });
    const invalid = results.filter((r) => r.result?.error?.details?.some((d: any) => d?.errorCode === "UNREGISTERED")).map((r) => r.token);
    if (invalid.length) await admin.from("partner_push_tokens").delete().in("token", invalid);
    if (!sent) await admin.from("qorz_push_notification_events").delete().eq("event_key", key);
    return { sent, failed: results.length - sent };
  };

  if (payload?.type === "document_expiry") {
    const today = new Date();
    const from = new Date(Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate() + 2)).toISOString().slice(0, 10);
    const to = new Date(Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate() + 3)).toISOString().slice(0, 10);
    const { data: profiles, error } = await admin.from("driver_profiles")
      .select("user_id,full_name,rc_expiry_date,insurance_expiry_date,fitness_expiry_date,road_tax_expiry_date,permit_expiry_date")
      .or("rc_expiry_date.gte." + from + ",insurance_expiry_date.gte." + from + ",fitness_expiry_date.gte." + from + ",road_tax_expiry_date.gte." + from + ",permit_expiry_date.gte." + from);
    if (error) return json({ error: "Could not load Hero document expiry dates" }, 500);
    let sent = 0, failed = 0;
    const docs = [
      ["RC", "rc_expiry_date"], ["Insurance", "insurance_expiry_date"], ["Fitness Certificate", "fitness_expiry_date"],
      ["Road Tax", "road_tax_expiry_date"], ["Permit", "permit_expiry_date"],
    ] as const;
    for (const profile of profiles || []) for (const [label, field] of docs) {
      const expiry = String((profile as any)[field] || "");
      if (!expiry || expiry < from || expiry > to) continue;
      const body = label + " expires on " + expiry + ". Please renew it before expiry.";
      const result = await send(String(profile.user_id), {
        type: "vehicle_document_expiry_reminder", event_key: "document:" + profile.user_id + ":" + field + ":" + expiry,
        document_type: label, expiry_date: expiry, title: "Vehicle document expiry reminder", body,
      }, { type: "document_expiry", user_id: profile.user_id, document: field, expiry });
      sent += result.sent || 0; if (result.failed) failed += result.failed;
    }
    return json({ ok: true, sent, failed, window: { from, to } });
  }

  const record = payload?.record || {};
  const old = payload?.old_record || {};
  if (payload?.table !== "bookings" || !record.id) return json({ error: "Unsupported booking update payload" }, 400);
  const bookingId = String(record.id);
  const status = String(record.status || "").toLowerCase();
  const oldStatus = String(old.status || "").toLowerCase();
  let type = "";
  const cancellationReason = String(record.booking_details?.cancellation_reason || "").trim();
  if (status === "cancelled" && oldStatus !== "cancelled" && cancellationReason.length >= 5) {
    type = "customer_booking_cancelled";
  } else {
    // booking_details also contains volatile app metadata. Only alert Heroes
    // when customer-visible trip instructions or booking configuration change.
    const relevantDetailKeys = [
      "pickup_note", "drop_note", "booking_mode", "scheduled_at",
      "driver_start_date", "driver_end_date", "driver_start_time", "driver_end_time",
      "driver_trip_area", "driver_trip_direction", "driver_vehicle_type",
      "driver_transmission", "rental_package", "rental_days", "rental_package_index",
      "ac_preference", "passenger_count", "seats",
      "pickup_lat", "pickup_lng", "drop_lat", "drop_lng", "distance_km",
    ];
    const oldDetails = old.booking_details || {};
    const newDetails = record.booking_details || {};
    const bookingDetailsChanged = relevantDetailKeys.some((field) =>
      JSON.stringify(newDetails[field] ?? null) !== JSON.stringify(oldDetails[field] ?? null)
    );
    const changed = [
      "pickup", "dropoff", "service_type", "vehicle_type",
      "estimated_fare", "final_fare", "payment_amount", "distance_km",
      "pickup_lat", "pickup_lng", "drop_lat", "drop_lng", "scheduled_at",
    ].some((field) => JSON.stringify(record[field] ?? null) !== JSON.stringify(old[field] ?? null))
      || bookingDetailsChanged;
    if (changed) type = "booking_details_changed";
  }
  const heroId = String(record.assigned_driver_id || old.assigned_driver_id || "");
  if (!type || !heroId) return json({ ok: true, sent: 0, reason: "No assigned Hero or relevant booking change" });
  const title = type === "customer_booking_cancelled" ? "Booking cancelled by Customer" : "Booking details updated";
  const body = type === "customer_booking_cancelled"
    ? "Customer cancelled booking " + String(record.booking_code || bookingId) + "."
    : "Booking " + String(record.booking_code || bookingId) + " details have changed. Please review the updated booking.";
  const uniqueEventId = String(payload?.event_id || await eventKey({
    bookingId, status, pickup: record.pickup, dropoff: record.dropoff,
    details: record.booking_details, fare: record.estimated_fare,
    scheduled: record.scheduled_at, cancelled_at: record.cancelled_at,
  }));
  const data = {
    type, booking_id: bookingId, event_key: uniqueEventId, title, body,
  };
  const result = await send(heroId, data, { type, event_id: uniqueEventId });
  return json({ ok: (result.sent || 0) > 0, booking_id: bookingId, ...result }, (result.sent || 0) > 0 || result.duplicate ? 200 : 502);
});
