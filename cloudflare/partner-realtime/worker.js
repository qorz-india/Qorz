import { DurableObject } from "cloudflare:workers";

const SUPABASE_URL = "https://wuoxlqhjguyvbehfhlot.supabase.co";
const CORS_ORIGINS = new Set([
  "https://qorz.in",
  "https://www.qorz.in",
  "https://hero.qorz.in",
]);

function corsHeaders(request) {
  const origin = request.headers.get("Origin") || "";
  return {
    "Access-Control-Allow-Origin": CORS_ORIGINS.has(origin) ? origin : "https://qorz.in",
    "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
    "Access-Control-Allow-Headers": "authorization,content-type",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin",
  };
}

function json(request, body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders(request), "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

function bearer(request) {
  const value = request.headers.get("Authorization") || "";
  return value.match(/^Bearer\s+(.+)$/i)?.[1] || "";
}

async function supabaseFetch(env, path, init = {}) {
  const headers = new Headers(init.headers || {});
  headers.set("apikey", env.SUPABASE_SERVICE_ROLE_KEY);
  headers.set("Authorization", "Bearer " + env.SUPABASE_SERVICE_ROLE_KEY);
  headers.set("Accept", "application/json");
  return fetch(SUPABASE_URL + path, { ...init, headers });
}

async function authenticate(env, accessToken) {
  if (!accessToken) return null;
  const response = await fetch(SUPABASE_URL + "/auth/v1/user", {
    headers: {
      "apikey": env.SUPABASE_SERVICE_ROLE_KEY,
      "Authorization": "Bearer " + accessToken,
    },
  });
  if (!response.ok) return null;
  return response.json();
}

async function readRows(env, table, query) {
  const response = await supabaseFetch(env, "/rest/v1/" + table + "?" + query);
  if (!response.ok) throw new Error("Supabase " + table + " query failed: " + response.status);
  return response.json();
}

function distanceKm(aLat, aLng, bLat, bLng) {
  const rad = (value) => value * Math.PI / 180;
  const dLat = rad(bLat - aLat);
  const dLng = rad(bLng - aLng);
  const h = Math.sin(dLat / 2) ** 2 +
    Math.cos(rad(aLat)) * Math.cos(rad(bLat)) * Math.sin(dLng / 2) ** 2;
  return 6371 * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders(request) });\n    if (url.pathname === "/ws/health" && request.method === "GET") return json(request, { ok: true, service: "qorz-hero-realtime" });

    if (url.pathname === "/ws/partner") {
      if (request.method !== "GET" || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return json(request, { error: "WebSocket upgrade required." }, 426);
      }
      const accessToken = bearer(request);
      const user = await authenticate(env, accessToken);
      if (!user?.id) return json(request, { error: "Partner session expired." }, 401);

      const profiles = await readRows(env, "driver_profiles",
        "select=user_id,full_name,is_online,is_active,is_blocked,approval_status&user_id=eq." + encodeURIComponent(user.id) + "&limit=1");
      const profile = profiles[0];
      if (!profile) return json(request, { error: "QORZ Hero profile not found." }, 403);
      if (profile.is_online !== true) return json(request, { error: "Set Hero status to ONLINE before connecting." }, 409);
      if (profile.is_active !== true || profile.is_blocked === true || profile.approval_status !== "approved") {
        return json(request, { error: "This Hero account is not eligible to receive bookings." }, 403);
      }
      const wallets = await readRows(env, "driver_wallets",
        "select=balance,is_online_blocked&driver_user_id=eq." + encodeURIComponent(user.id) + "&limit=1");
      if (wallets[0]?.is_online_blocked === true || Number(wallets[0]?.balance ?? 0) < -200) {
        return json(request, { error: "Hero wallet is blocked from going online." }, 403);
      }

      const id = env.PARTNER_HUB.idFromName("qorz-global-live-heroes");
      const stub = env.PARTNER_HUB.get(id);
      const forwarded = new Request(request);
      forwarded.headers.set("x-qorz-user-id", user.id);
      forwarded.headers.set("x-qorz-user-name", profile.full_name || "QORZ Hero");
      return stub.fetch(forwarded);
    }

    if (url.pathname === "/ws/dispatch" && request.method === "POST") {
      const user = await authenticate(env, bearer(request));
      if (!user?.id) return json(request, { error: "Customer session expired." }, 401);
      const body = await request.json().catch(() => ({}));
      const bookingId = String(body.booking_id || "");
      if (!/^[0-9a-f-]{36}$/i.test(bookingId)) return json(request, { error: "Valid booking_id is required." }, 400);

      const rows = await readRows(env, "bookings",
        "select=id,user_id,booking_code,pickup,dropoff,estimated_fare,booking_details,status,scheduled_at&id=eq." + encodeURIComponent(bookingId) + "&limit=1");
      const booking = rows[0];
      if (!booking || booking.user_id !== user.id) return json(request, { error: "Booking not found for this customer." }, 404);
      if (!["requested", "searching"].includes(String(booking.status).toLowerCase()) || booking.scheduled_at) {
        return json(request, { error: "This is not an active immediate booking." }, 409);
      }
      const details = booking.booking_details || {};
      const pickupLat = Number(details.pickup_lat);
      const pickupLng = Number(details.pickup_lng);
      if (!Number.isFinite(pickupLat) || !Number.isFinite(pickupLng)) {
        return json(request, { error: "Booking pickup GPS coordinates are missing." }, 422);
      }

      const customers = await readRows(env, "customers",
        "select=full_name&id=eq." + encodeURIComponent(user.id) + "&limit=1");
      const customerName = customers[0]?.full_name || "QORZ Customer";
      const payload = {
        type: "DISPATCH_BOOKING",
        booking: {
          booking_id: booking.id,
          booking_code: booking.booking_code || "",
          pickup: booking.pickup || "Pickup",
          drop: booking.dropoff || "Drop",
          fare: Number(booking.estimated_fare || 0),
          distance: Number(details.distance_km ?? details.distance ?? 0),
          customer_name: customerName,
          pickup_lat: pickupLat,
          pickup_lng: pickupLng,
        },
      };
      const stub = env.PARTNER_HUB.get(env.PARTNER_HUB.idFromName("qorz-global-live-heroes"));
      const result = await stub.fetch("https://qorz-hub.internal/dispatch", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      const dispatch = await result.json();
      return json(request, dispatch, result.status);
    }

    if (url.pathname === "/ws/cancel" && request.method === "POST") {
      const user = await authenticate(env, bearer(request));
      if (!user?.id) return json(request, { error: "Customer session expired." }, 401);
      const body = await request.json().catch(() => ({}));
      const bookingId = String(body.booking_id || "");
      if (!/^[0-9a-f-]{36}$/i.test(bookingId)) return json(request, { error: "Valid booking_id is required." }, 400);
      const rows = await readRows(env, "bookings",
        "select=id,user_id&id=eq." + encodeURIComponent(bookingId) + "&limit=1");
      if (!rows[0] || rows[0].user_id !== user.id) return json(request, { error: "Booking not found." }, 404);
      const stub = env.PARTNER_HUB.get(env.PARTNER_HUB.idFromName("qorz-global-live-heroes"));
      const result = await stub.fetch("https://qorz-hub.internal/cancel", {
        method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ booking_id: bookingId }),
      });
      return json(request, await result.json(), result.status);
    }

    return json(request, { error: "Not found." }, 404);
  },
};

export class PartnerHub extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.ctx = ctx;
    this.env = env;
  }

  async fetch(request) {
    const url = new URL(request.url);
    if (url.pathname === "/ws/partner") {
      const userId = request.headers.get("x-qorz-user-id");
      const userName = request.headers.get("x-qorz-user-name") || "QORZ Hero";
      if (!userId || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return new Response("Invalid WebSocket session.", { status: 400 });
      }

      for (const ws of this.ctx.getWebSockets()) {
        const state = ws.deserializeAttachment() || {};
        if (state.userId === userId) {
          try { ws.close(4001, "Replaced by a newer QORZ connection"); } catch {}
        }
      }

      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      this.ctx.acceptWebSocket(server, [userId]);
      server.serializeAttachment({
        userId, userName, isOnline: true, lat: null, lng: null,
        bearing: 0, speed: 0, lastHeartbeat: 0, connectedAt: Date.now(),
      });
      console.log("BOOKING: WebSocket Connected", userId);
      return new Response(null, { status: 101, webSocket: client });
    }

    if (url.pathname === "/dispatch" && request.method === "POST") {
      const body = await request.json();
      const booking = body.booking;
      if (!booking?.booking_id || !Number.isFinite(booking.pickup_lat) || !Number.isFinite(booking.pickup_lng)) {
        return Response.json({ error: "Invalid booking dispatch payload." }, { status: 400 });
      }
      const key = "pending:" + booking.booking_id;
      const existing = await this.ctx.storage.get(key);
      const pending = existing || {
        booking,
        attempted: [],
        activeUserId: null,
        expiresAt: Date.now() + 90000,
      };
      pending.booking = booking;
      await this.ctx.storage.put(key, pending);
      await this.ctx.storage.setAlarm(pending.expiresAt);\n      const delivered = await this.dispatchNext(booking.booking_id);
      return Response.json({
        ok: true,
        queued: true,
        dispatched: delivered,
        message: delivered ? "Booking sent to the nearest connected Hero." : "Waiting for an ONLINE connected Hero within 5 km.",
      });
    }

    if (url.pathname === "/cancel" && request.method === "POST") {
      const body = await request.json();
      const bookingId = String(body.booking_id || "");
      const key = "pending:" + bookingId;
      const pending = await this.ctx.storage.get(key);
      if (pending?.activeUserId) this.sendToUser(pending.activeUserId, { type: "BOOKING_CLOSED", booking_id: bookingId, status: "cancelled" });
      await this.ctx.storage.delete(key);
      await this.scheduleNextAlarm();
      return Response.json({ ok: true, cancelled: true });
    }

    return new Response("Not found", { status: 404 });
  }

  async persistLocation(state, online) {
    const patch = {
      is_online: online,
      last_seen_at: new Date().toISOString(),
    };
    if (online && Number.isFinite(state.lat) && Number.isFinite(state.lng)) {
      patch.current_lat = state.lat;
      patch.current_lng = state.lng;
      patch.current_bearing = Number(state.bearing || 0);
      patch.current_speed = Number(state.speed || 0);
      patch.location_updated_at = new Date().toISOString();
    }
    const response = await supabaseFetch(this.env,
      "/rest/v1/driver_profiles?user_id=eq." + encodeURIComponent(state.userId), {
        method: "PATCH",
        headers: { "Content-Type": "application/json", "Prefer": "return=minimal" },
        body: JSON.stringify(patch),
      });
    if (!response.ok) console.error("BOOKING: Presence update failed", state.userId, response.status);
  }

  async webSocketMessage(ws, message) {
    let data;
    try { data = JSON.parse(typeof message === "string" ? message : new TextDecoder().decode(message)); }
    catch { ws.send(JSON.stringify({ type: "ERROR", message: "Invalid JSON message." })); return; }
    const state = ws.deserializeAttachment() || {};
    if (!state.userId) return;

    if (data.type === "heartbeat" || data.type === "location") {
      const lat = Number(data.lat);
      const lng = Number(data.lng);
      const bearing = Number(data.bearing || 0);
      const speed = Number(data.speed || 0);
      if (!Number.isFinite(lat) || !Number.isFinite(lng) || Math.abs(lat) > 90 || Math.abs(lng) > 180) {
        ws.send(JSON.stringify({ type: "ERROR", message: "Valid GPS coordinates are required." }));
        return;
      }
      state.lat = lat;
      state.lng = lng;
      state.bearing = bearing;
      state.speed = speed;
      state.isOnline = data.is_online === true;
      state.lastHeartbeat = Date.now();
      ws.serializeAttachment(state);
      await this.persistLocation(state, state.isOnline);
      if (data.type === "heartbeat") console.log("BOOKING: Heartbeat received", state.userId);
      await this.dispatchPendingForConnectedHeroes();
      return;
    }

    if (data.type === "offline") {
      state.isOnline = false;
      ws.serializeAttachment(state);
      await this.persistLocation(state, false);
      try { ws.send(JSON.stringify({ type: "OFFLINE_ACK" })); } catch {}
      try { ws.close(1000, "Hero went offline"); } catch {}
      return;
    }

    if (data.type === "ACCEPT" || data.type === "REJECT") {
      const bookingId = String(data.booking_id || "");
      const key = "pending:" + bookingId;
      const pending = await this.ctx.storage.get(key);
      if (!pending || pending.activeUserId !== state.userId) {
        ws.send(JSON.stringify({ type: "ACTION_RESULT", booking_id: bookingId, success: false, message: "This booking is no longer assigned to this Hero." }));
        return;
      }
      pending.pendingAction = data.type;
      pending.actionUserId = state.userId;
      await this.ctx.storage.put(key, pending);
      ws.send(JSON.stringify({ type: "ACTION_ACK", action: data.type, booking_id: bookingId }));
      return;
    }

    if (data.type === "ACTION_RESULT") {
      const bookingId = String(data.booking_id || "");
      const key = "pending:" + bookingId;
      const pending = await this.ctx.storage.get(key);
      if (!pending || pending.activeUserId !== state.userId || pending.actionUserId !== state.userId) return;
      if (data.success === true && data.action === "ACCEPT") {
        await this.ctx.storage.delete(key);
        this.broadcast({ type: "BOOKING_CLOSED", booking_id: bookingId, status: "accepted" });
        return;
      }
      pending.attempted = [...new Set([...(pending.attempted || []), state.userId])];
      pending.activeUserId = null;
      pending.pendingAction = null;
      pending.actionUserId = null;
      await this.ctx.storage.put(key, pending);
      await this.dispatchNext(bookingId);
      return;
    }
  }

  async webSocketClose(ws, code, reason) {
    const state = ws.deserializeAttachment() || {};
    console.log("BOOKING: WebSocket Disconnected - Reconnecting", state.userId || "unknown", code);
    if (code >= 1000 && code < 5000 && ![1004, 1005, 1006, 1015].includes(code)) {
      try { ws.close(code, reason); } catch {}
    }
    for (const [key, value] of await this.ctx.storage.list({ prefix: "pending:" })) {
      if (value.activeUserId === state.userId) {
        if (code !== 4001) value.attempted = [...new Set([...(value.attempted || []), state.userId])];
        value.activeUserId = null;
        value.pendingAction = null;
        value.actionUserId = null;
        await this.ctx.storage.put(key, value);
        if (code !== 4001) await this.dispatchNext(key.slice("pending:".length));
      }
    }
  }

  async webSocketError(ws, error) {
    const state = ws.deserializeAttachment() || {};
    console.error("BOOKING: WebSocket error", state.userId || "unknown", String(error));
  }

  sendToUser(userId, payload) {
    for (const ws of this.ctx.getWebSockets()) {
      const state = ws.deserializeAttachment() || {};
      if (state.userId === userId) {
        try { ws.send(JSON.stringify(payload)); } catch {}
      }
    }
  }

  async scheduleNextAlarm() {
    const rows = await this.ctx.storage.list({ prefix: "pending:" });
    const deadlines = [...rows.values()]
      .map((item) => item.activeUserId ? item.deadline : item.expiresAt)
      .filter((value) => Number.isFinite(value));
    if (deadlines.length) await this.ctx.storage.setAlarm(Math.min(...deadlines));
    else await this.ctx.storage.deleteAlarm();
  }

  broadcast(payload) {
    const message = JSON.stringify(payload);
    for (const ws of this.ctx.getWebSockets()) {
      try { ws.send(message); } catch {}
    }
  }

  async dispatchPendingForConnectedHeroes() {
    const pending = await this.ctx.storage.list({ prefix: "pending:" });
    for (const key of pending.keys()) {
      await this.dispatchNext(key.slice("pending:".length));
    }
  }

  async dispatchNext(bookingId) {
    const key = "pending:" + bookingId;
    const pending = await this.ctx.storage.get(key);
    if (!pending || pending.expiresAt <= Date.now() || pending.activeUserId) return false;

    const attempted = new Set(pending.attempted || []);
    const allPending = await this.ctx.storage.list({ prefix: "pending:" });
    const busyUsers = new Set([...allPending.values()].filter((item) => item.activeUserId && item.booking?.booking_id !== bookingId).map((item) => item.activeUserId));
    const candidates = [];
    for (const ws of this.ctx.getWebSockets()) {
      const state = ws.deserializeAttachment() || {};
      if (!state.userId || attempted.has(state.userId) || busyUsers.has(state.userId) || !state.isOnline) continue;
      if (!Number.isFinite(state.lat) || !Number.isFinite(state.lng)) continue;
      if (Date.now() - Number(state.lastHeartbeat || 0) > 25000) continue;
      const distance = distanceKm(state.lat, state.lng, pending.booking.pickup_lat, pending.booking.pickup_lng);
      if (distance <= 5) candidates.push({ ws, state, distance });
    }
    candidates.sort((a, b) => a.distance - b.distance);

    const next = candidates[0];
    if (!next) {
      await this.scheduleNextAlarm();
      return false;
    }

    pending.activeUserId = next.state.userId;
    pending.activeDistanceKm = next.distance;
    pending.deadline = Date.now() + 25000;
    await this.ctx.storage.put(key, pending);
    try {
      next.ws.send(JSON.stringify({
        type: "NEW_BOOKING",
        booking_id: pending.booking.booking_id,
        booking_code: pending.booking.booking_code,
        pickup: pending.booking.pickup,
        drop: pending.booking.drop,
        fare: String(pending.booking.fare),
        distance: Number(pending.booking.distance || 0).toFixed(1),
        customer_name: pending.booking.customer_name,
        pickup_distance_km: next.distance.toFixed(1),
      }));
      console.log("BOOKING: NEW BOOKING sent", pending.booking.booking_id, next.state.userId, next.distance);
      await this.scheduleNextAlarm();
      return true;
    } catch (error) {
      pending.attempted = [...new Set([...(pending.attempted || []), next.state.userId])];
      pending.activeUserId = null;
      await this.ctx.storage.put(key, pending);
      return this.dispatchNext(bookingId);
    }
  }

  async alarm() {
    const now = Date.now();
    const pendingRows = await this.ctx.storage.list({ prefix: "pending:" });
    for (const [key, pending] of pendingRows) {
      if (pending.expiresAt <= now) {
        await this.ctx.storage.delete(key);
        continue;
      }
      if (pending.deadline && pending.deadline <= now && pending.activeUserId) {
        pending.attempted = [...new Set([...(pending.attempted || []), pending.activeUserId])];
        pending.activeUserId = null;
        pending.pendingAction = null;
        pending.actionUserId = null;
        await this.ctx.storage.put(key, pending);
        await this.dispatchNext(key.slice("pending:".length));
      } else if (!pending.activeUserId) {
        await this.dispatchNext(key.slice("pending:".length));
      }
    }
    await this.scheduleNextAlarm();
  }
}
