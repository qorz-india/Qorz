import { DurableObject } from "cloudflare:workers";

const SUPABASE_URL = "https://wuoxlqhjguyvbehfhlot.supabase.co";
const SUPABASE_ANON_KEY = "sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-";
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

async function authenticate(accessToken) {
  if (!accessToken) return null;
  const response = await fetch(SUPABASE_URL + "/auth/v1/user", {
    headers: { "apikey": SUPABASE_ANON_KEY, "Authorization": "Bearer " + accessToken },
  });
  if (!response.ok) return null;
  return response.json();
}

async function readRows(table, query, accessToken) {
  const response = await fetch(SUPABASE_URL + "/rest/v1/" + table + "?" + query, {
    headers: {
      "apikey": SUPABASE_ANON_KEY,
      "Authorization": "Bearer " + accessToken,
      "Accept": "application/json",
    },
  });
  if (!response.ok) throw new Error("Supabase " + table + " query failed: " + response.status);
  return response.json();
}

async function callRpc(functionName, args, accessToken) {
  const response = await fetch(SUPABASE_URL + "/rest/v1/rpc/" + functionName, {
    method: "POST",
    headers: {
      "apikey": SUPABASE_ANON_KEY,
      "Authorization": "Bearer " + accessToken,
      "Content-Type": "application/json",
      "Accept": "application/json",
    },
    body: JSON.stringify(args),
  });
  if (!response.ok) throw new Error("Supabase RPC " + functionName + " failed: " + response.status);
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
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders(request) });
    if (url.pathname === "/ws/health" && request.method === "GET") return json(request, { ok: true, service: "qorz-hero-realtime" });

    if (url.pathname === "/ws/partner") {
      if (request.method !== "GET" || request.headers.get("Upgrade")?.toLowerCase() !== "websocket") {
        return json(request, { error: "WebSocket upgrade required." }, 426);
      }
      const accessToken = bearer(request);
      const user = await authenticate(accessToken);
      if (!user?.id) return json(request, { error: "Partner session expired." }, 401);

      const profileResponse = await fetch("https://hero.qorz.in/api/partner/native-dashboard", {
        headers: { "Authorization": "Bearer " + accessToken, "Accept": "application/json" },
      });
      const profileBody = await profileResponse.json().catch(() => ({}));
      const profile = profileBody.partner;
      if (!profileResponse.ok || !profile) return json(request, { error: profileBody.error || "QORZ Hero profile not found." }, 403);
      if (profile.isOnline !== true) return json(request, { error: "Set Hero status to ONLINE before connecting." }, 409);
      if (profile.isActive !== true || profile.isBlocked === true || profile.approvalStatus !== "approved") {
        return json(request, { error: "This Hero account is not eligible to receive bookings." }, 403);
      }
      if (profile.walletOnlineBlocked === true || Number(profile.walletBalance ?? 0) < -200) {
        return json(request, { error: "Hero wallet is blocked from going online." }, 403);
      }

      const id = env.PARTNER_HUB.idFromName("qorz-global-live-heroes");
      const stub = env.PARTNER_HUB.get(id);
      const forwarded = new Request(request);
      forwarded.headers.set("x-qorz-user-id", user.id);
      forwarded.headers.set("x-qorz-user-name", profile.name || "QORZ Hero");
      forwarded.headers.set("x-qorz-access-token", accessToken);
      return stub.fetch(forwarded);
    }

    if (url.pathname === "/ws/dispatch" && request.method === "POST") {
      const accessToken = bearer(request);
      const user = await authenticate(accessToken);
      if (!user?.id) return json(request, { error: "Customer session expired." }, 401);
      const body = await request.json().catch(() => ({}));
      const bookingId = String(body.booking_id || "");
      if (!/^[0-9a-f-]{36}$/i.test(bookingId)) return json(request, { error: "Valid booking_id is required." }, 400);

      const rows = await readRows("bookings",
        "select=id,user_id,booking_code,service_type,pickup,dropoff,estimated_fare,booking_details,status,scheduled_at&id=eq." + encodeURIComponent(bookingId) + "&limit=1", accessToken);
      const booking = rows[0];
      if (!booking || booking.user_id !== user.id) return json(request, { error: "Booking not found for this customer." }, 404);
      const details = booking.booking_details || {};
      const serviceLabel = String(booking.service_type || "") + " " + String(details.service || "");
      const isDriverBooking = /spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)/i.test(serviceLabel);
      if (!["requested", "searching"].includes(String(booking.status).toLowerCase()) || (booking.scheduled_at && !isDriverBooking)) {
        return json(request, { error: "This is not an active immediate or Driver Booking request." }, 409);
      }
      const eligiblePartnerIds = isDriverBooking
        ? (await callRpc("qorz_driver_booking_eligible_heroes", { p_booking_id: bookingId }, accessToken))
          .map((row) => String(row.partner_user_id || "")).filter(Boolean)
        : [];
      const pickupLat = Number(details.pickup_lat);
      const pickupLng = Number(details.pickup_lng);
      if (!Number.isFinite(pickupLat) || !Number.isFinite(pickupLng)) {
        return json(request, { error: "Booking pickup GPS coordinates are missing." }, 422);
      }

      const customers = await readRows("customers",
        "select=full_name&id=eq." + encodeURIComponent(user.id) + "&limit=1", accessToken).catch(() => []);
      const customerName = customers[0]?.full_name || "QORZ Customer";
      const payload = {
        type: "DISPATCH_BOOKING",
        booking: {
          booking_id: booking.id,
          booking_code: booking.booking_code || "",
          service_type: booking.service_type || "",
          vehicle_type: details.driver_vehicle_category || booking.vehicle_type || "",
          transmission: details.transmission || "",
          scheduled_at: booking.scheduled_at || "",
          is_driver_booking: isDriverBooking,
          eligible_partner_ids: eligiblePartnerIds,
          pickup: booking.pickup || "Pickup",
          drop: booking.dropoff || "Drop",
          fare: Number(booking.estimated_fare || 0),
          distance: Number(details.distance_km ?? details.distance ?? 0),
          customer_name: customerName,
          pickup_lat: pickupLat,
          pickup_lng: pickupLng,
          customer_access_token: accessToken,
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
      const accessToken = bearer(request);
      const user = await authenticate(accessToken);
      if (!user?.id) return json(request, { error: "Customer session expired." }, 401);
      const body = await request.json().catch(() => ({}));
      const bookingId = String(body.booking_id || "");
      if (!/^[0-9a-f-]{36}$/i.test(bookingId)) return json(request, { error: "Valid booking_id is required." }, 400);
      const rows = await readRows("bookings",
        "select=id,user_id&id=eq." + encodeURIComponent(bookingId) + "&limit=1", accessToken);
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
      const accessToken = request.headers.get("x-qorz-access-token") || "";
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
        userId, userName, accessToken, isOnline: true, lat: null, lng: null,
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
      if (existing?.activeUserId) {
        this.sendToUser(existing.activeUserId, { type: "BOOKING_CLOSED", booking_id: booking.booking_id, status: "restarted" });
      }
      const pending = {
        booking,
        attempted: [],
        activeUserId: null,
        pendingAction: null,
        actionUserId: null,
        expiresAt: Date.now() + 90000,
      };
      await this.ctx.storage.put(key, pending);
      await this.ctx.storage.setAlarm(pending.expiresAt);
      const delivered = await this.dispatchNext(booking.booking_id);
      return Response.json({
        ok: true,
        queued: true,
        dispatched: delivered,
        message: delivered
          ? (booking.is_driver_booking
            ? "Driver Booking alert sent to eligible nearby Heroes; the request remains open for voluntary acceptance."
            : "Booking sent to the nearest connected Hero.")
          : "Waiting for an ONLINE connected Hero within 5 km.",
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
    const body = { action: "presence", online };
    if (online && Number.isFinite(state.lat) && Number.isFinite(state.lng)) {
      body.latitude = state.lat;
      body.longitude = state.lng;
      body.bearing = Number(state.bearing || 0);
      body.speed = Number(state.speed || 0);
    }
    const response = await fetch("https://hero.qorz.in/api/partner/native-push", {
      method: "POST",
      headers: {
        "Authorization": "Bearer " + state.accessToken,
        "Content-Type": "application/json",
        "Accept": "application/json",
      },
      body: JSON.stringify(body),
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
      const previousLat = Number(state.lat);
      const previousLng = Number(state.lng);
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
      if (data.type === "heartbeat") {
        console.log("BOOKING: Heartbeat received", state.userId);
        await this.dispatchPendingForConnectedHeroes();
      } else {
        const movedKm = Number.isFinite(previousLat) && Number.isFinite(previousLng)
          ? distanceKm(previousLat, previousLng, lat, lng)
          : Infinity;
        if (movedKm >= 0.1) await this.dispatchPendingForConnectedHeroes();
      }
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

  async bookingStillOpen(pending) {
    const token = pending?.booking?.customer_access_token;
    if (!token) return true;
    try {
      const response = await fetch(SUPABASE_URL + "/rest/v1/bookings?id=eq." +
        encodeURIComponent(pending.booking.booking_id) + "&select=status,scheduled_at,service_type,booking_details&limit=1", {
          headers: { "apikey": SUPABASE_ANON_KEY, "Authorization": "Bearer " + token, "Accept": "application/json" },
        });
      if (!response.ok) {
        console.error("BOOKING: Could not revalidate active booking", response.status);
        return true;
      }
      const rows = await response.json();
      if (rows.length === 0 || !["requested", "searching"].includes(String(rows[0].status || "").toLowerCase())) return false;
      const details = rows[0].booking_details || {};
      const serviceLabel = String(rows[0].service_type || "") + " " + String(details.service || "");
      const isDriverBooking = /spare[ _-]?driver|chauffeur|(^|[^a-z])driver([^a-z]|$)/i.test(serviceLabel);
      if (!isDriverBooking) return !rows[0].scheduled_at;
      return !rows[0].scheduled_at || new Date(rows[0].scheduled_at).getTime() >= Date.now() - 30 * 60 * 1000;
    } catch (error) {
      console.error("BOOKING: Booking status revalidation failed", String(error));
      return true;
    }
  }

  async dispatchPendingForConnectedHeroes() {
    const pendingRows = await this.ctx.storage.list({ prefix: "pending:" });
    for (const [key, pending] of pendingRows) {
      if (!(await this.bookingStillOpen(pending))) {
        if (pending.activeUserId) this.sendToUser(pending.activeUserId, {
          type: "BOOKING_CLOSED", booking_id: pending.booking.booking_id, status: "cancelled",
        });
        if (pending.booking.is_driver_booking === true) {
          for (const userId of pending.attempted || []) {
            this.sendToUser(userId, {
              type: "BOOKING_CLOSED", booking_id: pending.booking.booking_id, status: "closed",
            });
          }
        }
        await this.ctx.storage.delete(key);
        continue;
      }
      await this.dispatchNext(key.slice("pending:".length));
    }
    await this.scheduleNextAlarm();
  }

  async dispatchNext(bookingId) {
    const key = "pending:" + bookingId;
    const pending = await this.ctx.storage.get(key);
    if (!pending || pending.expiresAt <= Date.now() || pending.activeUserId) return false;
    if (!(await this.bookingStillOpen(pending))) {
      if (pending.booking.is_driver_booking === true) {
        for (const userId of pending.attempted || []) {
          this.sendToUser(userId, {
            type: "BOOKING_CLOSED", booking_id: pending.booking.booking_id, status: "closed",
          });
        }
      }
      await this.ctx.storage.delete(key);
      await this.scheduleNextAlarm();
      return false;
    }

    const attempted = new Set(pending.attempted || []);
    const allPending = await this.ctx.storage.list({ prefix: "pending:" });
    const busyUsers = new Set([...allPending.values()].filter((item) => item.activeUserId && item.booking?.booking_id !== bookingId).map((item) => item.activeUserId));
    const candidates = [];
    const eligibleDriverIds = pending.booking.is_driver_booking === true
      ? new Set(pending.booking.eligible_partner_ids || [])
      : null;
    for (const ws of this.ctx.getWebSockets()) {
      const state = ws.deserializeAttachment() || {};
      if (!state.userId || attempted.has(state.userId) || busyUsers.has(state.userId) || !state.isOnline) continue;
      if (eligibleDriverIds && !eligibleDriverIds.has(state.userId)) continue;
      if (!Number.isFinite(state.lat) || !Number.isFinite(state.lng)) continue;
      if (Date.now() - Number(state.lastHeartbeat || 0) > 25000) continue;
      const distance = distanceKm(state.lat, state.lng, pending.booking.pickup_lat, pending.booking.pickup_lng);
      if (distance <= 5) candidates.push({ ws, state, distance });
    }
    candidates.sort((a, b) => a.distance - b.distance);

    if (pending.booking.is_driver_booking === true) {
      // Driver Booking is a voluntary marketplace request: alert every eligible
      // nearby Hero once, without reserving the booking for the first recipient.
      let sent = 0;
      const notified = new Set(pending.attempted || []);
      const notifiedThisPass = new Set();
      for (const candidate of candidates) {
        if (notifiedThisPass.has(candidate.state.userId)) continue;
        try {
          candidate.ws.send(JSON.stringify({
            type: "NEW_BOOKING",
            booking_id: pending.booking.booking_id,
            booking_code: pending.booking.booking_code,
            service_type: pending.booking.service_type || "",
            vehicle_type: pending.booking.vehicle_type || "",
            transmission: pending.booking.transmission || "",
            scheduled_at: pending.booking.scheduled_at || "",
            pickup: pending.booking.pickup,
            drop: pending.booking.drop,
            fare: String(pending.booking.fare),
            distance: Number(pending.booking.distance || 0).toFixed(1),
            customer_name: pending.booking.customer_name,
            pickup_distance_km: candidate.distance.toFixed(1),
            is_driver_booking: true,
          }));
          notified.add(candidate.state.userId);
          notifiedThisPass.add(candidate.state.userId);
          sent++;
        } catch (error) {
          console.warn("BOOKING: Driver Booking alert failed", pending.booking.booking_id, String(error));
        }
      }
      pending.attempted = [...notified];
      await this.ctx.storage.put(key, pending);
      await this.scheduleNextAlarm();
      return sent > 0;
    }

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
