// Public counter represents declared Primary accounts, not verified unique people.
function safeCount(raw) {
  const n = Number(raw);
  return Number.isFinite(n) ? Math.max(0, Math.trunc(n)) : 0;
}

export function publicLikeCount(message) {
  return safeCount(message?.primaryLikesCount);
}

export function hasLikeStatistics(message) {
  return publicLikeCount(message) > 0 || safeCount(message?.likesCount) > 0;
}
