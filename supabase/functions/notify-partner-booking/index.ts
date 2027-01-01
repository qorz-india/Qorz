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
  if (internalScheduledDispatch) {
    const scheduledAt = booking.scheduled_at ? new Date(booking.scheduled_at).getTime() : NaN;
    const now = Date.now();
    if (!Number.isFinite(scheduledAt) || scheduledAt < now - 30 * 60 * 1000 || scheduledAt > now + 10 * 60 * 1000) {
      return json({ message: "Scheduled booking is outside the approved dispatch window", sent: 0 }, 409);
    }
  } else if (booking.scheduled_at) {
    return json({ message: "Booking is not an immediate open request", sent: 0 });
  }

  // Immediate bookings use the live WebSocket path; scheduled dispatch is FCM-only.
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

  const { data: targets, error: targetsError } = await admin.rpc("qorz_partner_dispatch_targets", { p_booking_id: bookingId });
  if (targetsError) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, error: "Could not calculate eligible Partner targets: " + targetsError.message }, realtimeOk ? 200 : 500);
  const calculatedTargetIds = Array.from(new Set<string>((targets || []).flatMap((row: any) => typeof row?.user_id === "string" && row.user_id.length > 0 ? [row.user_id] : [])));
  if (!calculatedTargetIds.length) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, message: "No eligible online Partner within 5 km; nearest matching Partner not available", sent: 0 });
  // A Partner who manually rejected or timed out this booking must not be notified again.
  const { data: declines, error: declineLookupError } = await admin
    .from("partner_booking_responses")
    .select("partner_user_id")
    .eq("booking_id", bookingId)
    .in("partner_user_id", calculatedTargetIds);
  if (declineLookupError) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, error: "Could not filter previously declined Partners: " + declineLookupError.message }, realtimeOk ? 200 : 500);
  const declinedIds = new Set((declines || []).map((row: any) => String(row.partner_user_id)));
  const targetIds = calculatedTargetIds.filter((id: string) => !declinedIds.has(String(id)));
  if (!targetIds.length) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, message: "All eligible Partners have already declined this booking", eligible_partners: 0, sent: 0 });

  const { data: tokens, error: tokenError } = await admin
    .from("partner_push_tokens")
    .select("user_id,token")
    .in("user_id", targetIds);
  if (tokenError) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, error: "Could not load Partner push tokens: " + tokenError.message }, realtimeOk ? 200 : 500);
  const distanceByUser = new Map((targets || []).map((row: any) => [row.user_id, Number(row.distance_km)]));
  const tokenRows = (tokens || []).map((row: any) => ({ user_id: row.user_id, token: String(row.token || "") })).filter((row: any) => row.token);
  const uniqueTokens = Array.from(new Map(tokenRows.map((row: any) => [row.token, row])).values());
  if (!uniqueTokens.length) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, message: "Eligible Partners are online but have not registered an FCM token", targets: targetIds.length, sent: 0 });

  if (!serviceAccountRaw) return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, error: "FIREBASE_SERVICE_ACCOUNT_JSON secret is not configured" }, realtimeOk ? 200 : 503);
  let serviceAccount: any;
  try { serviceAccount = JSON.parse(serviceAccountRaw); } catch { return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, error: "FIREBASE_SERVICE_ACCOUNT_JSON must contain valid service-account JSON" }, realtimeOk ? 200 : 500); }
  if (!serviceAccount.project_id || !serviceAccount.client_email || !serviceAccount.private_key) {
    return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, error: "Firebase service account is missing project_id, client_email or private_key" }, realtimeOk ? 200 : 500);
  }

  try {
    const accessToken = await firebaseAccessToken(serviceAccount);
    let deliveryTokens = uniqueTokens;
    if (internalScheduledDispatch) {
      const candidateUsers = Array.from(new Set(uniqueTokens.map((row: any) => String(row.user_id))));
      const { data: claimed, error: claimError } = await admin.rpc("qorz_claim_scheduled_dispatch_targets", {
        p_booking_id: bookingId,
        p_partner_user_ids: candidateUsers,
        p_cooldown_seconds: 300,
      });
      if (claimError) return json({ error: "Could not safely claim scheduled Hero notifications" }, 500);
      const claimedUsers = new Set((claimed || []).map((row: any) => String(row.partner_user_id)));
      deliveryTokens = uniqueTokens.filter((row: any) => claimedUsers.has(String(row.user_id)));
      if (!deliveryTokens.length) {
        return json({ booking_id: bookingId, scheduled: true, eligible_partners: targetIds.length,
          registered_tokens: uniqueTokens.length, attempted_tokens: 0, sent: 0, failed: 0,
          skipped_recently_notified: candidateUsers.length });
      }
    }
    const km = Number(booking.booking_details?.distance_km ?? booking.booking_details?.distance ?? 0);
    const data = {
      type: "new_booking",
      qorz_booking: "true",
      booking_id: booking.id,
      booking_code: booking.booking_code || "",
      title: "New QORZ Booking",
      pickup: booking.pickup || "Pickup",
      drop: booking.dropoff || "Drop",
      fare: String(booking.estimated_fare || 0),
      km: Number.isFinite(km) ? km.toFixed(1) : "—",
      vehicle_type: booking.vehicle_type || "",
    };
    const results = await Promise.all(deliveryTokens.map(async (tokenRow: any) => {
      const response = await fetch(`https://fcm.googleapis.com/v1/projects/${serviceAccount.project_id}/messages:send`, {
        method: "POST",
        headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
        body: JSON.stringify({
          message: {
            token: tokenRow.token,
            data: { ...data, pickup_distance_km: Number.isFinite(distanceByUser.get(tokenRow.user_id)) ? Number(distanceByUser.get(tokenRow.user_id)).toFixed(1) : "—" },
            android: { priority: "HIGH", ttl: internalScheduledDispatch ? "3600s" : "60s" },
          },
        }),
      });
      const result = await response.json().catch(() => ({}));
      return { user_id: String(tokenRow.user_id), ok: response.ok, result, token: tokenRow.token };
    }));
    if (internalScheduledDispatch) {
      const successfulUsers = new Set(results.filter((result) => result.ok).map((result) => result.user_id));
      const claimedUsers = Array.from(new Set(deliveryTokens.map((row: any) => String(row.user_id))));
      const retryUsers = claimedUsers.filter((userId) => !successfulUsers.has(userId));
      if (retryUsers.length) {
        const { error: releaseError } = await admin.from("scheduled_booking_dispatch_attempts")
          .delete().eq("booking_id", bookingId).in("partner_user_id", retryUsers);
        if (releaseError) return json({ error: "FCM delivery failed and retry claims could not be released" }, 502);
      }
    }
    const sent = results.filter((result) => result.ok).length;
    const failedRows = results.filter((result) => !result.ok);
    const failures = failedRows.slice(0, 5).map(({ result }: any) => ({
      status: result?.error?.status || "UNKNOWN",
      code: result?.error?.details?.find((item: any) => item?.errorCode)?.errorCode || null,
      message: result?.error?.message || "FCM send failed",
    }));
    console.error("QORZ FCM booking dispatch", {
      booking_id: bookingId,
      realtime_ok: realtimeOk,
      realtime_status: realtimeStatus,
      eligible_partners: targetIds.length,
      registered_tokens: uniqueTokens.length,
      sent,
      failed: failedRows.length,
      failures,
    });
    const invalidTokens = failedRows
      .filter(({ result }: any) => result?.error?.details?.some((item: any) => item?.errorCode === "UNREGISTERED"))
      .map(({ token }: any) => token);
    if (invalidTokens.length) {
      const { error: cleanupError } = await admin.from("partner_push_tokens").delete().in("token", invalidTokens);
      if (cleanupError) console.error("QORZ stale FCM token cleanup failed", cleanupError.message);
    }
    if (internalScheduledDispatch) {
      return json({
        ok: sent > 0,
        booking_id: bookingId,
        scheduled: true,
        eligible_partners: targetIds.length,
        registered_tokens: uniqueTokens.length,
        attempted_tokens: deliveryTokens.length,
        sent,
        failed: failedRows.length,
        failures,
      }, failedRows.length ? 502 : 200);
    }
    const delivered = realtimeOk || sent > 0;
    return json({
      ok: delivered,
      booking_id: bookingId,
      channel: "realtime_websocket+fcm",
      realtime_ok: realtimeOk,
      realtime_status: realtimeStatus,
      eligible_partners: targetIds.length,
      registered_tokens: uniqueTokens.length,
      sent,
      failed: failedRows.length,
      failures,
    }, delivered ? 200 : 502);
  } catch (error) {
    const message = error instanceof Error ? error.message : "FCM delivery failed";
    console.error("QORZ FCM booking dispatch failed", { booking_id: bookingId, message, realtime_ok: realtimeOk });
    return json({ booking_id: bookingId, realtime_ok: realtimeOk, realtime_status: realtimeStatus, push_error: message }, realtimeOk ? 200 : 502);
  }
});
