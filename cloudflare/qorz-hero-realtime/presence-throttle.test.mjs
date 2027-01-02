import test from "node:test";
import assert from "node:assert/strict";
import { shouldPersistPresence, PRESENCE_PERSIST_INTERVAL_MS, queuePresenceWrite } from "./presence-throttle.js";
import { classifyPendingDispatch, classifyBookingLookup } from "./dispatch-idempotency.js";

test("persists the first online location immediately", () => {
  assert.equal(shouldPersistPresence(0, 1000), true);
});

test("skips writes inside the five-second interval", () => {
  assert.equal(shouldPersistPresence(1000, 5999), false);
});

test("persists again at the five-second boundary", () => {
  assert.equal(shouldPersistPresence(1000, 6000), true);
});

test("persists when the previous timestamp is absent or invalid", () => {
  assert.equal(shouldPersistPresence(undefined, 1000), true);
  assert.equal(shouldPersistPresence(Number.NaN, 1000), true);
});

test("exports the configured interval", () => {
  assert.equal(PRESENCE_PERSIST_INTERVAL_MS, 5000);
});

test("offline transition is queued behind an in-flight online write", async () => {
  const writes = new Map();
  let releaseOnline;
  const order = [];
  const online = queuePresenceWrite(writes, "hero-1", true, async () => {
    order.push("online-start");
    await new Promise((resolve) => { releaseOnline = resolve; });
    order.push("online-end");
  });
  const offline = queuePresenceWrite(writes, "hero-1", false, async () => {
    order.push("offline");
  });
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(writes.get("hero-1"), offline);
  assert.equal(queuePresenceWrite(writes, "hero-1", true, async () => {
    order.push("stale-online");
  }), null);
  releaseOnline();
  await Promise.all([online, offline]);
  assert.deepEqual(order, ["online-start", "online-end", "offline"]);
});

test("offline write still runs if the preceding online write rejects", async () => {
  const writes = new Map();
  const order = [];
  const online = queuePresenceWrite(writes, "hero-2", true, async () => {
    order.push("online");
    throw new Error("temporary failure");
  });
  const offline = queuePresenceWrite(writes, "hero-2", false, async () => {
    order.push("offline");
    return "saved";
  });
  await assert.rejects(online);
  assert.equal(await offline, "saved");
  assert.deepEqual(order, ["online", "offline"]);
});

test("two offline transitions remain serialized", async () => {
  const writes = new Map();
  const order = [];
  const first = queuePresenceWrite(writes, "hero-3", false, async () => {
    order.push("offline-1");
  });
  const second = queuePresenceWrite(writes, "hero-3", false, async () => {
    order.push("offline-2");
  });
  await Promise.all([first, second]);
  assert.deepEqual(order, ["offline-1", "offline-2"]);
});

test("a booking already offered to a Hero is not restarted", () => {
  assert.equal(classifyPendingDispatch({ activeUserId: "hero-1", expiresAt: 5000 }, 1000), "active");
});

test("a queued booking resumes without resetting its attempted-Hero set", () => {
  assert.equal(classifyPendingDispatch({ activeUserId: null, attempted: ["hero-1"], expiresAt: 5000 }, 1000), "resume");
});

test("missing, invalid, and expired pending dispatches start a fresh round", () => {
  assert.equal(classifyPendingDispatch(null, 1000), "new");
  assert.equal(classifyPendingDispatch({ expiresAt: "invalid" }, 1000), "new");
  assert.equal(classifyPendingDispatch({ expiresAt: 1000 }, 1000), "new");
});


test("serializes concurrent state transitions for the same booking", async () => {
  const { withKeyedLock } = await import("./dispatch-idempotency.js");
  const locks = new Map(); const order = []; let releaseFirst;
  const first = withKeyedLock(locks, "booking-1", async () => { order.push("first-start"); await new Promise((resolve) => { releaseFirst = resolve; }); order.push("first-end"); return "first"; });
  const second = withKeyedLock(locks, "booking-1", async () => { order.push("second"); return "second"; });
  const unrelated = withKeyedLock(locks, "booking-2", async () => { order.push("unrelated"); });
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(order, ["first-start", "unrelated"]);
  releaseFirst();
  assert.deepEqual(await Promise.all([first, second, unrelated]), ["first", "second", undefined]);
  assert.deepEqual(order, ["first-start", "unrelated", "first-end", "second"]);
  assert.equal(locks.size, 0);
});


test("missing booking ID or access token fails closed", () => {
  assert.equal(classifyBookingLookup({ hasCredentials: false, responseOk: true, rows: [{ status: "requested" }] }), false);
});

test("Supabase lookup failures are unknown and must not authorize dispatch", () => {
  assert.equal(classifyBookingLookup({ hasCredentials: true, responseOk: false, rows: null }), null);
});

test("missing or terminal bookings fail closed", () => {
  assert.equal(classifyBookingLookup({ hasCredentials: true, responseOk: true, rows: [] }), false);
  assert.equal(classifyBookingLookup({ hasCredentials: true, responseOk: true, rows: [{ status: "completed" }] }), false);
  assert.equal(classifyBookingLookup({ hasCredentials: true, responseOk: true, rows: [{ status: "requested", scheduled_at: "2027-01-02T12:00:00Z" }] }), false);
});

test("only an authenticated immediate open booking is dispatchable", () => {
  assert.equal(classifyBookingLookup({ hasCredentials: true, responseOk: true, rows: [{ status: "requested", scheduled_at: null }] }), true);
  assert.equal(classifyBookingLookup({ hasCredentials: true, responseOk: true, rows: [{ status: "searching", scheduled_at: null }] }), true);
});
