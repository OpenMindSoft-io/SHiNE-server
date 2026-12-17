import { buildArweaveDataUrl, validateArweaveTxId } from './arweave-file-service.js';
import { preparePublicFile } from './file-preparation-service.js';
import { validatePublicPiecesRoot } from './public-pieces-root.js';

const DB_NAME = 'shine-ui-avatar-cache';
const DB_VERSION = 1;
const STORE = 'avatars';
const MAX_ITEMS = 200;
const MAX_BYTES = 50 * 1024 * 1024;

function openDb() {
  return new Promise((resolve, reject) => {
    if (typeof indexedDB === 'undefined') {
      reject(new Error(t('remaining.avatar_errors.indexeddb_is_unavailable')));
      return;
    }
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE)) {
        db.createObjectStore(STORE, { keyPath: 'txId' });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error(t('remaining.avatar_errors.could_not_open_indexeddb')));
  });
}

async function withStore(mode, runner) {
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, mode);
      const store = tx.objectStore(STORE);
      const result = runner(store, tx, resolve, reject);
      if (result !== undefined) resolve(result);
      tx.onerror = () => reject(tx.error || new Error(t('remaining.avatar_errors.indexeddb_transaction_failed')));
    });
  } finally {
    db.close();
  }
}

async function getRecord(txId) {
  return withStore('readonly', (store, _tx, resolve, reject) => {
    const req = store.get(txId);
    req.onsuccess = () => resolve(req.result || null);
    req.onerror = () => reject(req.error || new Error(t('remaining.avatar_errors.could_not_read_avatar_cache')));
  });
}

async function putRecord(record) {
  return withStore('readwrite', (store, tx, resolve, reject) => {
    store.put(record);
    tx.oncomplete = () => resolve(true);
    tx.onerror = () => reject(tx.error || new Error(t('remaining.avatar_errors.could_not_write_avatar_cache')));
  });
}

async function verifyBlobPr(blob, expectedPr) {
  if (!validatePublicPiecesRoot(expectedPr) || !(blob instanceof Blob)) return false;
  return (await preparePublicFile(blob)).pr === expectedPr;
}

async function getAllRecords() {
  return withStore('readonly', (store, _tx, resolve, reject) => {
    const req = store.getAll();
    req.onsuccess = () => resolve(Array.isArray(req.result) ? req.result : []);
    req.onerror = () => reject(req.error || new Error(t('remaining.avatar_errors.could_not_read_avatar_cache_entries')));
  });
}

async function deleteRecords(keys) {
  if (!Array.isArray(keys) || !keys.length) return;
  await withStore('readwrite', (store, tx, resolve, reject) => {
    keys.forEach((key) => store.delete(key));
    tx.oncomplete = () => resolve(true);
    tx.onerror = () => reject(tx.error || new Error(t('remaining.avatar_errors.could_not_clear_avatar_cache')));
  });
}

async function ensureCacheLimits() {
  const records = await getAllRecords();
  if (!records.length) return;

  let totalBytes = 0;
  records.forEach((row) => {
    totalBytes += Number(row?.sizeBytes || row?.blob?.size || 0);
  });
  if (records.length <= MAX_ITEMS && totalBytes <= MAX_BYTES) return;

  const ordered = [...records].sort((a, b) => Number(a?.cachedAtMs || 0) - Number(b?.cachedAtMs || 0));
  const deleteKeys = [];
  let keepCount = records.length;
  let keepBytes = totalBytes;
  for (let i = 0; i < ordered.length; i += 1) {
    if (keepCount <= MAX_ITEMS && keepBytes <= MAX_BYTES) break;
    const row = ordered[i];
    deleteKeys.push(String(row?.txId || ''));
    keepCount -= 1;
    keepBytes -= Number(row?.sizeBytes || row?.blob?.size || 0);
  }

  await deleteRecords(deleteKeys.filter(Boolean));
}

async function fetchAvatarBlob({ gateway, txId }) {
  const url = buildArweaveDataUrl({ gateway, txId });
  const response = await fetch(url, { method: 'GET' });
  if (!response.ok) {
    throw new Error(`Не удалось загрузить аватар (${response.status} ${response.statusText})`);
  }
  const sourceBlob = await response.blob();
  const sourceType = String(sourceBlob?.type || '').toLowerCase();
  if (sourceType.startsWith('image/')) {
    return sourceBlob;
  }

  const bytes = new Uint8Array(await sourceBlob.arrayBuffer());
  const detectedType = detectImageMime(bytes);
  if (detectedType) {
    return new Blob([bytes], { type: detectedType });
  }

  // Старые аватары могли быть загружены без корректного Content-Type.
  // Возвращаем исходный blob, чтобы браузер попробовал декодировать сам.
  return sourceBlob;
}

function detectImageMime(bytes) {
  if (!(bytes instanceof Uint8Array) || bytes.length < 12) return '';
  if (
    bytes[0] === 0x89
    && bytes[1] === 0x50
    && bytes[2] === 0x4e
    && bytes[3] === 0x47
    && bytes[4] === 0x0d
    && bytes[5] === 0x0a
    && bytes[6] === 0x1a
    && bytes[7] === 0x0a
  ) return 'image/png';
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return 'image/jpeg';
  if (
    bytes[0] === 0x52
    && bytes[1] === 0x49
    && bytes[2] === 0x46
    && bytes[3] === 0x46
    && bytes[8] === 0x57
    && bytes[9] === 0x45
    && bytes[10] === 0x42
    && bytes[11] === 0x50
  ) return 'image/webp';
  return '';
}

async function getBlobFromCacheOrGateway({ gateway, txId, expectedPr }) {
  if (!validatePublicPiecesRoot(expectedPr)) throw new Error('Некорректный PR аватара');
  try {
    const cached = await getRecord(txId);
    if (cached?.blob instanceof Blob) {
      if (await verifyBlobPr(cached.blob, expectedPr)) return cached.blob;
      await deleteRecords([txId]);
    }
  } catch { /* cache is optional */ }

  const blob = await fetchAvatarBlob({ gateway, txId });
  if (!(await verifyBlobPr(blob, expectedPr))) throw new Error('AVATAR_PR_MISMATCH');
  try {
    await putRecord({ txId, blob, contentType: String(blob.type || 'application/octet-stream'),
      sizeBytes: Number(blob.size || 0), pr: expectedPr, cachedAtMs: Date.now() });
    await ensureCacheLimits();
  } catch { /* cache is optional */ }
  return blob;
}

export async function getCachedAvatarObjectUrl({ gateway, txId, expectedPr }) {
  const cleanTxId = String(txId || '').trim();
  if (!validateArweaveTxId(cleanTxId)) throw new Error(t('remaining.avatar_errors.invalid_arweave_transaction_id'));
  const blob = await getBlobFromCacheOrGateway({ gateway, txId: cleanTxId, expectedPr });
  return URL.createObjectURL(blob);
}

export async function clearAvatarCache() {
  await withStore('readwrite', (store, tx, resolve, reject) => {
    store.clear();
    tx.oncomplete = () => resolve(true);
    tx.onerror = () => reject(tx.error || new Error(t('remaining.avatar_errors.could_not_clear_avatar_cache')));
  });
}
