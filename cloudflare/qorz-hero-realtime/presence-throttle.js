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

/**
 * Serialize writes for one Hero. Online GPS updates are dropped while another
 * write is in flight; offline transitions are queued immediately behind it.
 * The promise is stored before awaiting, so a concurrent online event cannot
 * slip into the gap between an offline wait and its own write registration.
 */
export function queuePresenceWrite(writes, userId, online, operation) {
  const previous = writes.get(userId);
  if (online && previous) return null;
  const queued = Promise.resolve(previous).catch(() => null).then(operation);
  writes.set(userId, queued);
  return queued;
}
