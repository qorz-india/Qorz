export function classifyPendingDispatch(existing, now = Date.now()) {
  const expiresAt = Number(existing?.expiresAt);
  if (!existing || !Number.isFinite(expiresAt) || expiresAt <= now) return "new";
  return existing.activeUserId ? "active" : "resume";
}
