export function classifyPendingDispatch(existing, now = Date.now()) {
  const expiresAt = Number(existing?.expiresAt);
  if (!existing || !Number.isFinite(expiresAt) || expiresAt <= now) return "new";
  return existing.activeUserId ? "active" : "resume";
}

/** Serialize async state transitions for one booking within this Durable Object. */
export async function withKeyedLock(locks, key, operation) {
  const lockKey = String(key);
  const previous = locks.get(lockKey) || Promise.resolve();
  let release;
  const gate = new Promise((resolve) => { release = resolve; });
  const current = previous.catch(() => undefined).then(() => gate);
  locks.set(lockKey, current);
  await previous.catch(() => undefined);
  try { return await operation(); }
  finally { release(); if (locks.get(lockKey) === current) locks.delete(lockKey); }
}
