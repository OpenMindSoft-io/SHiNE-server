import { authService } from '../state.js';
import { formatStars } from './shine-support-amount.js';

// Один запрос на канал; только сервер проверяет привязку транзакции к блоку.
const cache = new Map();
const pending = new Map();
export function loadVerifiedSupportTotals(selector) {
  const number = Number(selector?.channelRootBlockNumber);
  const hash = String(selector?.channelRootBlockHash || '').toLowerCase();
  if (!Number.isSafeInteger(number) || !/^[0-9a-f]{64}$/.test(hash)) return Promise.resolve(null);
  const key = `${number}:${hash}`;
  if (pending.has(key)) return pending.get(key);
  if (!cache.has(key)) return refreshVerifiedSupportTotals(selector);
  return cache.get(key);
}

export function refreshVerifiedSupportTotals(selector) {
  const number = Number(selector?.channelRootBlockNumber);
  const hash = String(selector?.channelRootBlockHash || '').toLowerCase();
  if (!Number.isSafeInteger(number) || !/^[0-9a-f]{64}$/.test(hash)) return Promise.resolve(null);
  const key = `${number}:${hash}`;
  if (pending.has(key)) return pending.get(key);
  const promise = authService.getSupportTotals({ channelRootBlockNumber: number, channelRootBlockHash: hash })
    .then((response) => {
      const messages = new Map();
      for (const row of response?.messages || []) {
        const id = `${String(row.blockNumber)}:${String(row.blockHash).toLowerCase()}`;
        messages.set(id, String(row.receivedStarCents));
      }
      const totals = { channelReceivedStarCents: String(response?.channelReceivedStarCents || '0'), messages };
      cache.set(key, totals);
      return totals;
    })
    .catch(() => null)
    .finally(() => pending.delete(key));
  pending.set(key, promise);
  return promise;
}

export function formatVerifiedSupportStars(value) {
  try {
    const n = BigInt(value);
    return formatStars(n);
  } catch { return null; }
}
