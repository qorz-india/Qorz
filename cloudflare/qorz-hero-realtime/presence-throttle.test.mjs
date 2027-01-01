import test from "node:test";
import assert from "node:assert/strict";
import { shouldPersistPresence, PRESENCE_PERSIST_INTERVAL_MS } from "./presence-throttle.js";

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
