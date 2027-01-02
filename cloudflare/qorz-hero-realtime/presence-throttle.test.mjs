import test from "node:test";
import assert from "node:assert/strict";
import { shouldPersistPresence, PRESENCE_PERSIST_INTERVAL_MS, queuePresenceWrite } from "./presence-throttle.js";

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
  assert.equal(writes.has("hero-1"), false);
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
  assert.equal(writes.has("hero-2"), false);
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
  assert.equal(writes.has("hero-3"), false);
});

test("successful online write releases the lock for the next GPS update", async () => {
  const writes = new Map();
  const order = [];
  const first = queuePresenceWrite(writes, "hero-4", true, async () => {
    order.push("online-1");
    return "saved-1";
  });
  assert.equal(await first, "saved-1");
  assert.equal(writes.has("hero-4"), false);
  const second = queuePresenceWrite(writes, "hero-4", true, async () => {
    order.push("online-2");
    return "saved-2";
  });
  assert.equal(await second, "saved-2");
  assert.deepEqual(order, ["online-1", "online-2"]);
  assert.equal(writes.has("hero-4"), false);
});

test("failed online write also releases the lock for a later retry", async () => {
  const writes = new Map();
  const failed = queuePresenceWrite(writes, "hero-5", true, async () => {
    throw new Error("temporary failure");
  });
  await assert.rejects(failed);
  assert.equal(writes.has("hero-5"), false);
  const retry = queuePresenceWrite(writes, "hero-5", true, async () => "retried");
  assert.equal(await retry, "retried");
  assert.equal(writes.has("hero-5"), false);
});
