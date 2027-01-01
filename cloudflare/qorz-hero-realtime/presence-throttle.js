export const PRESENCE_PERSIST_INTERVAL_MS = 5000;

/**
 * Persist the first online location immediately, then no more than once per
 * interval while location/heartbeat events continue. Offline transitions bypass
 * this helper and are always persisted immediately.
 */
export function shouldPersistPresence(lastPersistedAt, now = Date.now()) {
  const last = Number(lastPersistedAt || 0);
  return !Number.isFinite(last) || last <= 0 || now - last >= PRESENCE_PERSIST_INTERVAL_MS;
}
