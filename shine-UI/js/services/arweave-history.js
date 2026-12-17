import { normalizeAttachment } from './attachment-format.js';

const LEGACY = 'shine-ui-arweave-attachment-history-v1';
const STORE = 'history';
const LIMIT = 2000;

function normalize(input) {
  const placedInShineAtMs = Number(input.placedInShineAtMs) || 0;
  return {
    ...normalizeAttachment(input),
    purpose: input.purpose === 'avatar' ? 'avatar' : 'attachment',
    pendingPlacement: input.pendingPlacement === true && !placedInShineAtMs,
    placedInShineAtMs,
  };
}

function legacyRows(key) {
  try {
    const rows = JSON.parse(sessionStorage.getItem(LEGACY))?.[key];
    return Array.isArray(rows) ? rows : [];
  } catch { return []; }
}

function forgetLegacy(key) {
  try {
    const data = JSON.parse(sessionStorage.getItem(LEGACY));
    if (!data || !Object.hasOwn(data, key)) return;
    delete data[key];
    if (Object.keys(data).length) sessionStorage.setItem(LEGACY, JSON.stringify(data));
    else sessionStorage.removeItem(LEGACY);
  } catch { /* IndexedDB is authoritative after migration. */ }
}

// One transaction per operation, including the first import. An empty array
// after clear prevents another tab from reimporting its session copy.
function update(login, change) {
  return new Promise((resolve, reject) => {
    const key = String(login || '').trim().toLowerCase();
    if (!key) throw new Error('Missing history owner');
    const open = indexedDB.open('shine-arweave-uploads', 1);
    open.onupgradeneeded = () => open.result.createObjectStore(STORE);
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const db = open.result;
      try {
        const tx = db.transaction(STORE, 'readwrite');
        const store = tx.objectStore(STORE);
        const get = store.get(key);
        let result, failure;
        tx.onabort = () => reject(failure || tx.error || new Error('History transaction aborted'));
        tx.oncomplete = () => {
          forgetLegacy(key);
          resolve(result);
        };
        get.onsuccess = () => {
          try {
            const rows = get.result ?? [];
            if (get.result === undefined) {
              for (const raw of legacyRows(key)) {
                try {
                  const item = normalize(raw);
                  if (!rows.some(row => row.ar === item.ar)) rows.push(item);
                  if (rows.length >= LIMIT) break;
                } catch { /* Skip malformed legacy entries individually. */ }
              }
            }
            result = change ? change(rows) : rows;
            if (change || get.result === undefined) store.put(rows.slice(0, LIMIT), key);
          } catch (error) {
            failure = error;
            tx.abort();
          }
        };
      } catch (error) { reject(error); } finally { db.close(); }
    };
  });
}

export const readArweaveAttachmentHistory = login => update(login);
export const clearArweaveAttachmentHistory = login => update(login, rows => { rows.length = 0; });

export function addArweaveAttachmentToHistory(login, attachment, { pendingPlacement, markPlaced = false } = {}) {
  return update(login, rows => {
    const item = normalize(attachment);
    const index = rows.findIndex(row => row.ar === item.ar);
    const existing = index < 0 ? {} : rows.splice(index, 1)[0];
    item.placedInShineAtMs = existing.placedInShineAtMs || item.placedInShineAtMs || (markPlaced ? Date.now() : 0);
    item.pendingPlacement = !item.placedInShineAtMs && (pendingPlacement ?? existing.pendingPlacement ?? false);
    item.sha256 ||= existing.sha256 || '';
    item.pr ||= existing.pr || '';
    item.purpose = attachment.purpose || existing.purpose || item.purpose;
    item.uploadedAtMs = existing.uploadedAtMs || item.uploadedAtMs;
    rows.unshift(item);
    return item;
  });
}

// Publication has already succeeded. A local status failure must not trigger a second AddBlock.
export async function markArweaveAttachmentPlaced(login, attachment) {
  try {
    return await addArweaveAttachmentToHistory(login, attachment, { markPlaced: true });
  } catch (error) { console.warn('Cannot update upload history after publication', error); }
}

export async function findUploadedFile(login, sha256, size, purpose) {
  if (!sha256) return null;
  const rows = await readArweaveAttachmentHistory(login);
  return rows.find(row => row.sha256 === sha256 && row.size === size && row.purpose === purpose) || null;
}
