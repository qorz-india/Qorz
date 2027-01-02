import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-qorz-scheduled-dispatch",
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
function encodeText(value: string) {
  return base64Url(new TextEncoder().encode(value));
}
function pemBytes(pem: string) {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const binary = atob(body);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}
async function firebaseAccessToken(serviceAccount: any) {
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
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned)));
  const assertion = unsigned + "." + base64Url(signature);
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  const result = await response.json();
  if (!response.ok || !result.access_token) throw new Error("Firebase OAuth token exchange failed: " + JSON.stringify(result));
  return result.access_token as string;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "POST required" }, 405);

  const authorization = req.headers.get("Authorization") || "";
  const suppliedSecret = req.headers.get("x-qorz-scheduled-dispatch") || "";
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const serviceAccountRaw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!supabaseUrl || !anonKey || !serviceRoleKey) return json({ error: "Supabase function environment is incomplete" }, 500);

  const admin = createClient(supabaseUrl, serviceRoleKey, { auth: { persistSession: false, autoRefreshToken: false } });
  let internalScheduledDispatch = false;
  let customerUserId: string | null = null;
  if (suppliedSecret) {
    const { data: authorized, error: authError } = await admin.rpc(
      "qorz_validate_scheduled_dispatch_secret",
      { p_secret: suppliedSecret },
    );
    if (authError || authorized !== true) return json({ error: "Scheduled dispatch authorization failed" }, 401);
    internalScheduledDispatch = true;
  } else {
    if (!authorization.startsWith("Bearer ")) return json({ error: "Authentication required" }, 401);
    const userClient = createClient(supabaseUrl, anonKey, { global: { headers: { Authorization: authorization } } });
    const { data: userResult, error: userError } = await userClient.auth.getUser();
    if (userError || !userResult.user) return json({ error: "Invalid customer session" }, 401);
    customerUserId = userResult.user.id;
  }

  let body: any;
  try { body = await req.json(); } catch { return json({ error: "Invalid JSON body" }, 400); }
  const bookingId = String(body?.booking_id || "");
  if (!bookingId) return json({ error: "booking_id is required" }, 400);

  let bookingQuery = admin
    .from("bookings")
    .select("id,user_id,booking_code,service_type,vehicle_type,pickup,dropoff,estimated_fare,booking_details,status,assigned_driver_id,scheduled_at,created_at")
    .eq("id", bookingId);
  if (customerUserId) bookingQuery = bookingQuery.eq("user_id", customerUserId);
  const { data: booking, error: bookingError } = await bookingQuery.maybeSingle();
  if (bookingError || !booking) return json({ error: "Booking not found or not accessible" }, 404);
  const openStatus = ["requested", "searching"].includes(String(booking.status).toLowerCase());
  if (booking.assigned_driver_id || !openStatus) return json({ message: "Booking is not an open request", sent: 0 });
  const bookingDetails = booking.booking_details && typeof booking.booking_details === "object"
    ? booking.booking_details as Record<string, unknown>
    : {};
  const serviceLabel = String(booking.service_type || "") + " " + String(bookingDetails.service || "");
  const isDriverBooking = /spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)/i.test(serviceLabel);
  if (internalScheduledDispatch) {
    const scheduledAt = booking.scheduled_at ? new Date(booking.scheduled_at).getTime() : NaN;
    const now = Date.now();
    if (!Number.isFinite(scheduledAt) || scheduledAt < now - 30 * 60 * 1000 || scheduledAt > now + 10 * 60 * 1000) {
      return json({ message: "Scheduled booking is outside the approved dispatch window", sent: 0 }, 409);
    }
  } else if (booking.scheduled_at && !isDriverBooking) {
    return json({ message: "Booking is not an immediate open request", sent: 0 });
  }

  // Immediate Cab bookings and Driver Booking marketplace requests use the live WebSocket path.
  // Timed scheduled Cab dispatch remains on its separate scheduled workflow.
  let realtimeOk = false;
  let realtimeStatus = 0;
  let realtimeBody: any = {};
  if (!internalScheduledDispatch) {
    try {
      const realtimeResponse = await fetch("https://hero.qorz.in/ws/dispatch", {
        method: "POST",
        headers: {
          "Authorization": authorization,
          "Content-Type": "application/json",
          "Accept": "application/json",
        },
        body: JSON.stringify({ booking_id: bookingId }),
      });
      realtimeBody = await realtimeResponse.json().catch(() => ({}));
      realtimeStatus = realtimeResponse.status;
      realtimeOk = realtimeResponse.ok;
      if (!realtimeOk) {
        console.error("QORZ realtime booking dispatch failed", {
          booking_id: bookingId,
          status: realtimeResponse.status,
          error: realtimeBody?.error || "WebSocket dispatch failed",
        });
      }
    } catch (error) {
      console.error("QORZ realtime booking dispatch request failed", {
        booking_id: bookingId,
        message: error instanceof Error ? error.message : "Unknown error",
      });
    }
  
  
  }

  // Hero booking invitations are delivered by the live WebSocket and the
  // foreground-service overlay/recovery flow. Do not send new-booking FCM
  // notifications to Hero devices; Customer status notifications use the
  // separate customer_push_tokens pipeline.
  if (internalScheduledDispatch) {
    return json({
      ok: true,
      booking_id: bookingId,
      scheduled: true,
      channel: "hero_overlay_recovery",
      sent: 1,
      fcm_disabled: true,
    });
  }
  return json({
    ok: realtimeOk,
    booking_id: bookingId,
    channel: "hero_websocket_overlay",
    realtime_ok: realtimeOk,
    realtime_status: realtimeStatus,
    sent: realtimeOk ? 1 : 0,
    failed: realtimeOk ? 0 : 1,
  }, realtimeOk ? 200 : 502);
});
