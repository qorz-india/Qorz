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
async function eventKey(value: unknown) {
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
  const suppliedSecret = req.headers.get("x-qorz-scheduled-dispatch") || "";
  if (!suppliedSecret) return json({ error: "Internal notification authorization required" }, 401);

  const admin = createClient(url, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });
  const { data: authorized, error: authError } = await admin.rpc("qorz_validate_scheduled_dispatch_secret", { p_secret: suppliedSecret });
  if (authError || authorized !== true) return json({ error: "Notification authorization failed" }, 401);
  if (!firebaseRaw) return json({ error: "FIREBASE_SERVICE_ACCOUNT_JSON is not configured" }, 503);

  let payload: any;
  try { payload = await req.json(); } catch { return json({ error: "Invalid webhook payload" }, 400); }
  const row = payload?.record || {};
  const notificationId = String(row.id || "");
  const district = String(row.recipient_district || "").trim();
  if (payload?.table !== "qorz_notifications" || !notificationId ||
      String(row.recipient_group || "").toLowerCase() !== "driver" ||
      row.recipient_user_id || !district || district.length > 100) {
    return json({ error: "A valid district Hero announcement is required" }, 400);
  }

  let account: any;
  try { account = JSON.parse(firebaseRaw); } catch { return json({ error: "Firebase service-account JSON is invalid" }, 500); }
  if (!account.project_id || !account.client_email || !account.private_key) return json({ error: "Firebase service account is incomplete" }, 500);

  const userIds: string[] = [];
  for (let offset = 0; ; offset += 1000) {
    const { data: profiles, error: profileError } = await admin.from("driver_profiles")
      .select("user_id")
      .eq("district", district)
      .eq("approval_status", "approved")
      .eq("is_active", true)
      .eq("is_blocked", false)
      .order("user_id")
      .range(offset, offset + 999);
    if (profileError) return json({ error: "Could not load Heroes for the selected district" }, 500);
    const page = (profiles || []).map((profile: any) => String(profile.user_id || "")).filter(Boolean);
    userIds.push(...page);
    if (page.length < 1000) break;
  }
  const uniqueUserIds = Array.from(new Set(userIds));
  if (!uniqueUserIds.length) {
    await admin.from("qorz_notifications").update({ delivery_status: "no_recipients" }).eq("id", notificationId);
    return json({ ok: true, sent: 0, failed: 0, reason: "No approved active Heroes have this verified district" });
  }

  const tokenRows: any[] = [];
  for (let offset = 0; offset < uniqueUserIds.length; offset += 200) {
    const { data, error } = await admin.from("partner_push_tokens")
      .select("user_id,token").in("user_id", uniqueUserIds.slice(offset, offset + 200));
    if (error) return json({ error: "Could not load Hero push tokens" }, 500);
    tokenRows.push(...(data || []));
  }
  const uniqueTokens = Array.from(new Set(tokenRows.map((row: any) => String(row.token || "").trim()).filter(Boolean)));
  if (!uniqueTokens.length) {
    await admin.from("qorz_notifications").update({ delivery_status: "no_tokens" }).eq("id", notificationId);
    return json({ ok: true, sent: 0, failed: 0, reason: "No registered Hero devices in this district" });
  }

  const title = String(row.title || "QORZ Hero Update").trim().slice(0, 120);
  const body = String(row.message || "You have a new QORZ update.").trim().slice(0, 300);
  let accessToken: string;
  try { accessToken = await firebaseAccessToken(account); }
  catch (error) {
    console.error("QORZ Hero district push Firebase authentication failed", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Firebase authentication failed" }, 502);
  }

  const results: Array<{ token: string; ok: boolean; duplicate: boolean; result: any }> = [];
  for (let offset = 0; offset < uniqueTokens.length; offset += 100) {
    const batch = await Promise.all(uniqueTokens.slice(offset, offset + 100).map(async (token) => {
    const key = await eventKey({ type: "hero-district-announcement", notificationId, token });
    const { error: claimError } = await admin.from("qorz_push_notification_events").insert({ event_key: key });
    if (claimError?.code === "23505") return { token, ok: true, duplicate: true, result: {} };
    if (claimError) return { token, ok: false, duplicate: false, result: { error: { message: "Could not claim push delivery" } } };
    try {
      const response = await fetch("https://fcm.googleapis.com/v1/projects/" + account.project_id + "/messages:send", {
        method: "POST",
        headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token,
          data: { type: "district_announcement", notification_id: notificationId, district, title, body, event_key: key },
          android: { priority: "HIGH", ttl: "86400s" },
        } }),
      });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) await admin.from("qorz_push_notification_events").delete().eq("event_key", key);
      if (result?.error?.details?.some((detail: any) => detail?.errorCode === "UNREGISTERED")) {
        await admin.from("partner_push_tokens").delete().eq("token", token);
      }
      return { token, ok: response.ok, duplicate: false, result };
    } catch (error) {
      await admin.from("qorz_push_notification_events").delete().eq("event_key", key);
      return { token, ok: false, duplicate: false, result: { error: { message: error instanceof Error ? error.message : "FCM request failed" } } };
    }
    }));
    results.push(...batch);
  }

  const sent = results.filter((item) => item.ok && !item.duplicate).length;
  const duplicates = results.filter((item) => item.duplicate).length;
  const failed = results.filter((item) => !item.ok).length;
  const deliveryStatus = uniqueTokens.length === 0 ? "no_tokens" : failed ? (sent + duplicates ? "partial" : "failed") : "sent";
  const { error: statusError } = await admin.from("qorz_notifications").update({ delivery_status: deliveryStatus }).eq("id", notificationId);
  if (statusError) console.error("QORZ Hero district announcement status update failed", statusError.message);
  console.log("QORZ Hero district announcement", { notification_id: notificationId, district, hero_count: uniqueUserIds.length, token_count: uniqueTokens.length, sent, duplicates, failed });
  return json({ ok: sent + duplicates > 0, sent, duplicates, failed, delivery_status: deliveryStatus }, failed && !sent && !duplicates ? 502 : 200);
});
