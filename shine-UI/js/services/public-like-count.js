// Сияющие входят в Primary. В строке действий показываем две непересекающиеся группы.
function safeCount(raw) {
  const n = Number(raw);
  return Number.isFinite(n) ? Math.max(0, Math.trunc(n)) : 0;
}

export function publicLikeCount(message) {
  return Math.max(0, safeCount(message?.primaryLikesCount) - safeCount(message?.shiningLikesCount));
}

export function hasLikeStatistics(message) {
  return publicLikeCount(message) > 0 || safeCount(message?.likesCount) > 0;
}
