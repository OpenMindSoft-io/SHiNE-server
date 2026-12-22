import { decryptJsonWithStoragePwd, encryptJsonWithStoragePwd } from './crypto-utils.js';
import { addOutgoingPendingMessage, authService, markOutgoingSent, removeOutgoingPending, state } from '../state.js';

const DB_NAME = 'shine-ui-dm-outbox-v1';
const STORE = 'messages';
let draining = null;
let retryTimer = null;

function scheduleRetry(delayMs) {
  if (retryTimer) clearTimeout(retryTimer);
  retryTimer = setTimeout(() => {
    retryTimer = null;
    void drainDmOutbox().catch(() => {});
  }, delayMs);
}

function openDb() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => request.result.createObjectStore(STORE, { keyPath: 'id' });
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('DM_OUTBOX_UNAVAILABLE'));
  });
}

async function operation(mode, callback) {
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, mode);
      const request = callback(tx.objectStore(STORE));
      let value;
      if (request) {
        request.onsuccess = () => { value = request.result; };
        request.onerror = () => reject(request.error);
      }
      tx.oncomplete = () => resolve(value);
      tx.onerror = () => reject(tx.error);
      tx.onabort = () => reject(tx.error);
    });
  } finally { db.close(); }
}

const list = () => operation('readonly', store => store.getAll());
const put = row => operation('readwrite', store => store.put(row));
const remove = id => operation('readwrite', store => store.delete(id));
const ownerKey = () => `${String(state.session.login || '').trim().toLowerCase()}\n${state.session.sessionId || ''}`;

export async function queueOfflineDm(toLogin, text) {
  if (!state.session.isAuthorized || !state.session.storagePwdInMemory) throw new Error('LOCAL_SESSION_REQUIRED');
  const createdAtMs = Date.now();
  const id = `tmp-${createdAtMs}-${crypto.randomUUID()}`;
  const encryptedDraft = await encryptJsonWithStoragePwd({ text }, state.session.storagePwdInMemory);
  const row = { id, owner: ownerKey(), toLogin, createdAtMs, nonce: crypto.getRandomValues(new Uint32Array(1))[0],
    encryptedDraft, pair: null, baseKey: '', status: 'queued' };
  await put(row);
  return row;
}

export async function hydrateDmOutbox() {
  if (!state.session.isAuthorized) return;
  const rows = await list();
  for (const row of rows.filter(item => item.owner === ownerKey())) {
    try {
      const draft = await decryptJsonWithStoragePwd(row.encryptedDraft, state.session.storagePwdInMemory);
      addOutgoingPendingMessage(row.toLogin, draft.text, row.id);
    } catch { /* неверный или недоступный пароль не раскрывает черновик */ }
  }
}

export async function cancelQueuedDm(id) {
  if (authService.ws.isSessionReady()) return false;
  const row = (await list()).find(item => item.id === id && item.owner === ownerKey());
  if (!row || row.status !== 'queued') return false;
  await remove(id);
  removeOutgoingPending(id);
  window.dispatchEvent(new CustomEvent('shine-chat-messages-updated', { detail: { chatId: row.toLogin } }));
  return true;
}

async function drainUnlocked() {
  if (!state.session.isServerAuthorized || !authService.ws.isSessionReady()) return;
  const owner = ownerKey();
  const rows = (await list()).filter(row => row.owner === owner).sort((a, b) => a.createdAtMs - b.createdAtMs);
  for (const row of rows) {
    if (!state.session.isServerAuthorized || ownerKey() !== owner) return;
    if (Number(row.nextAttemptAtMs || 0) > Date.now()) {
      scheduleRetry(row.nextAttemptAtMs - Date.now());
      return;
    }
    let current = row;
    try {
      let pair = row.pair;
      let baseKey = row.baseKey;
      if (!pair) {
        const draft = await decryptJsonWithStoragePwd(row.encryptedDraft, state.session.storagePwdInMemory);
        const prepared = await authService.sendDirectMessageRevision({
          login: state.session.login, toLogin: row.toLogin, text: draft.text,
          storagePwd: state.session.storagePwdInMemory, timeMs: row.createdAtMs,
          nonce: row.nonce, prepareOnly: true,
        });
        pair = prepared.pair;
        baseKey = prepared.localBaseKey;
        current = { ...row, pair, baseKey, status: 'prepared' };
        await put(current);
      }
      if (!state.session.isServerAuthorized || ownerKey() !== owner || !authService.ws.isSessionReady()) return;
      const result = await authService.sendMessagePair(pair);
      if (ownerKey() !== owner) return;
      markOutgoingSent(row.id, { messageKey: result.outgoingKey, baseKey: result.baseKey || baseKey,
        deliveryState: result.deliveryState || 'accepted' });
      await remove(row.id);
      window.dispatchEvent(new CustomEvent('shine-chat-messages-updated', { detail: { chatId: row.toLogin } }));
    } catch {
      const attempts = Number(current.attempts || 0) + 1;
      const delayMs = Math.min(60_000, 1000 * (2 ** Math.min(attempts, 6)));
      await put({ ...current, attempts, nextAttemptAtMs: Date.now() + delayMs }).catch(() => {});
      scheduleRetry(delayMs);
      return; // порядок внутри каждого диалога сохраняется; следующая попытка при reconnect
    }
  }
}

export function drainDmOutbox() {
  if (draining) return draining;
  draining = (globalThis.navigator?.locks?.request
    ? navigator.locks.request('shine-dm-outbox', drainUnlocked)
    : drainUnlocked()).finally(() => { draining = null; });
  return draining;
}
