// Единый кэш графов для обеих версий экрана «Связи».
// Через две минуты запись устаревает; пока экран открыт, он сам перечитывает граф.
// После любого подтверждённого изменения отношения кэш целиком сбрасывается.
export const CONNECTIONS_GRAPH_CHANGED = 'shine:connections-graph-changed';
import { readOfflineData, writeOfflineData } from './offline-data-store.js';
export const CONNECTIONS_GRAPH_TTL_MS = 2 * 60 * 1000;
const CACHE_LIMIT = 240;
const cache = new Map();
const inflight = new Map();
let generation = 0;

function cacheKey(service, login) {
  const server = String(service?.serverUrl || '').trim().toLowerCase();
  return `${server}|${String(login || '').trim().toLowerCase()}`;
}

export function cachedConnectionsGraph(service, login) {
  const entry = cache.get(cacheKey(service, login));
  return entry && Date.now() - entry.savedAt < CONNECTIONS_GRAPH_TTL_MS ? entry.graph : null;
}

// invalidate делается после подтверждения записи, но до любого повторного запроса графа.
// generation не даёт устаревшему ответу незавершённого запроса вернуться в кэш.
export function invalidateConnectionsGraphCache() {
  generation += 1;
  cache.clear();
  inflight.clear();
  // Сбрасываем и локальные снимки дополнительного слоя (12 ч), даже если Modern UI
  // ещё не открывали в этой вкладке. Старые versions удаляются одновременно.
  try {
    for (let index = localStorage.length - 1; index >= 0; index -= 1) {
      const key = localStorage.key(index);
      if (/^shine-network-(ties|subs|cities)-v\d+:/.test(key)) localStorage.removeItem(key);
    }
  } catch { /* storage может быть недоступен */ }
  if (typeof window !== 'undefined') window.dispatchEvent(new Event(CONNECTIONS_GRAPH_CHANGED));
}

export async function getConnectionsGraphCached(service, login, { force = false, retries = 0 } = {}) {
  const clean = String(login || '').trim();
  if (!clean) throw new Error('LOGIN_REQUIRED');
  const key = cacheKey(service, clean);
  const persistedKey = `graph|${key}`;
  if (!force) {
    const graph = cachedConnectionsGraph(service, clean);
    if (graph) return graph;
    try {
      const saved = await readOfflineData(persistedKey);
      if (saved?.schema === 1 && saved.data) {
        cache.set(key, { graph: saved.data, savedAt: saved.savedAt });
        if (Date.now() - saved.savedAt >= CONNECTIONS_GRAPH_TTL_MS) {
          void getConnectionsGraphCached(service, clean, { force: true, retries }).catch(() => {});
        }
        return saved.data;
      }
    } catch { /* IndexedDB is optional for online graph loading */ }
  }
  // Включая принудительную загрузку: не запускаем параллельных запросов одного графа.
  if (inflight.has(key)) return inflight.get(key);

  const startedAtGeneration = generation;
  const request = (async () => {
    let lastError = null;
    for (let attempt = 0; attempt <= Math.max(0, retries); attempt += 1) {
      try {
        const graph = await service.getUserConnectionsGraph(clean);
        if (startedAtGeneration !== generation) {
          // Запись произошла во время запроса: нельзя возвращать старый снимок.
          return getConnectionsGraphCached(service, clean, { force: true, retries });
        }
        cache.delete(key);
        cache.set(key, { graph, savedAt: Date.now() });
        void writeOfflineData(persistedKey, graph).catch(() => {});
        while (cache.size > CACHE_LIMIT) cache.delete(cache.keys().next().value);
        return graph;
      } catch (error) {
        lastError = error;
        if (attempt < retries) await new Promise((resolve) => setTimeout(resolve, 120 * (attempt + 1)));
      }
    }
    throw lastError || new Error('GRAPH_LOAD_FAILED');
  })();

  inflight.set(key, request);
  try { return await request; }
  finally { if (inflight.get(key) === request) inflight.delete(key); }
}
