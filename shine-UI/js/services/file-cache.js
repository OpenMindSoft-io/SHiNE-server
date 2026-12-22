// В каталоге видны только полностью записанные объекты. Очередь DM хранится отдельно.
const GB = 1024 ** 3;
let opening;
let tail = Promise.resolve();
let owner = '';
export function setFileCacheOwner(login) { owner = String(login || '').trim().toLowerCase(); }
export function dmCacheKey(id) { return owner && id ? `dm:${owner}:${id}` : ''; }

function database() {
  if (!opening) opening = new Promise((resolve, reject) => {
    const req = indexedDB.open('shine-file-cache-v1', 1);
    req.onupgradeneeded = () => {
      for (const name of ['catalog', 'files', 'settings']) req.result.createObjectStore(name);
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
  return opening;
}

async function transaction(run) {
  const db = await database();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(['catalog', 'files', 'settings'], 'readwrite');
    const req = run(tx.objectStore('catalog'), tx.objectStore('files'), tx.objectStore('settings'));
    tx.oncomplete = () => resolve(req?.result);
    tx.onabort = () => reject(tx.error);
  });
}

function exclusive(run) {
  if (globalThis.navigator?.locks?.request) return navigator.locks.request('shine-file-cache', run);
  const next = tail.then(run);
  tail = next.catch(() => {});
  return next;
}

async function directory() {
  const root = await navigator.storage.getDirectory();
  return root.getDirectoryHandle('shine-cache-v1', { create: true });
}

const entries = () => transaction(c => c.getAll());
const limit = async () => (await transaction((c, f, s) => s.get('limit'))) || 5;
async function discard(row) {
  await transaction((c, f) => { c.delete(row.key); f.delete(row.key); });
  if (row.path) await (await directory()).removeEntry(row.path).catch(() => {});
}

export function evictionList(rows, budget) {
  let total = rows.reduce((sum, row) => sum + row.size, 0);
  const victims = [];
  for (const row of [...rows].sort((a,b) => a.used - b.used)) {
    if (total <= budget) break;
    victims.push(row);
    total -= row.size;
  }
  return victims;
}

async function trim(budget) {
  for (const row of evictionList(await entries(), budget)) await discard(row);
}

export function setCacheLimit(gb) {
  if (!Number.isInteger(gb * 2) || gb < 0.5 || gb > 20) throw new RangeError('CACHE_LIMIT');
  return exclusive(async () => {
    await transaction((c, f, s) => s.put(gb, 'limit'));
    await trim(gb * GB);
  });
}

export function clearFileCache(category) {
  return exclusive(async () => {
    for (const row of await entries()) if (!category || row.category === category) await discard(row);
    if (!category || category === 'avatars') indexedDB.deleteDatabase('shine-ui-avatar-cache');
    if (!category && navigator.storage?.getDirectory) {
      const root = await navigator.storage.getDirectory();
      await root.removeEntry('shine-cache-v1', { recursive: true }).catch(() => {});
    }
  });
}

export async function cacheStats() {
  const sizes = {};
  let total = 0;
  for (const row of await entries()) {
    sizes[row.category] = (sizes[row.category] || 0) + row.size;
    total += row.size;
  }
  const estimate = await navigator.storage?.estimate?.().catch(() => null);
  return { sizes, total, limit: await limit(), quota: estimate?.quota };
}

export async function readCachedFile(key) {
  if (!key || !globalThis.indexedDB) return null;
  return exclusive(async () => {
    const row = await transaction(c => c.get(key));
    if (!row) return null;
    try {
      const file = row.path ? await (await (await directory()).getFileHandle(row.path)).getFile()
        : await transaction((c,f) => f.get(key));
      if (file?.size !== row.size) throw new Error('CACHE_SIZE');
      row.used = Date.now();
      await transaction(c => c.put(row, key));
      return { blob: file.slice(0, file.size, row.type), url: row.url };
    } catch { await discard(row); return null; }
  }).catch(() => null);
}

export async function saveCachedFile(key, blob, category, url = '') {
  if (!key || !blob.size || !globalThis.indexedDB) return;
  await exclusive(async () => {
    const budget = await limit() * GB;
    if (blob.size > budget) return;
    const old = await transaction(c => c.get(key));
    if (old) await discard(old);
    await trim(budget - blob.size);
    const row = { key, size: blob.size, type: blob.type, used: Date.now(), category, url };
    if (navigator.storage?.getDirectory) {
      const path = crypto.randomUUID();
      let dir;
      try {
        dir = await directory();
        const handle = await dir.getFileHandle(path, { create: true });
        const stream = await handle.createWritable();
        await blob.stream().pipeTo(stream);
        row.path = path;
        await transaction(c => c.put(row, key));
        return;
      } catch (error) {
        await dir?.removeEntry(path).catch(() => {});
        if (error.name === 'QuotaExceededError') return;
        delete row.path;
      }
    }
    await transaction((c,f) => { f.put(blob, key); c.put(row, key); });
  }).catch(() => {}); // Сбой кэша не должен прерывать просмотр.
}
