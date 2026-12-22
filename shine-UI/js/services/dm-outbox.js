import { decryptJsonWithStoragePwd, encryptJsonWithStoragePwd } from './crypto-utils.js';
import { sealDraftFile, openDraftFile } from './dm-draft-files.js';
import { encryptAndUploadDmFile } from './dm-file-service.js';
import { buildDmFileTechBlock } from './dm-tech-blocks.js';
import { getChatMessages, addOutgoingPendingMessage, authService, markOutgoingSent, removeOutgoingPending, state } from '../state.js';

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
    const request = indexedDB.open(DB_NAME, 2);
    request.onupgradeneeded = () => {
      if (!request.result.objectStoreNames.contains(STORE)) request.result.createObjectStore(STORE, { keyPath: 'id' });
      request.result.createObjectStore('files');
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('DM_OUTBOX_UNAVAILABLE'));
  });
}

async function operation(mode, callback) {
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction([STORE, 'files'], mode);
      const request = callback(tx.objectStore(STORE), tx.objectStore('files'));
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
const remove = id => operation('readwrite', (store, files) => { files.delete(id); store.delete(id); });
const ownerKey = () => `${String(state.session.login || '').trim().toLowerCase()}\n${state.session.sessionId || ''}`;

const ready = () => state.session.isServerAuthorized && authService.ws.isSessionReady();
const active = owner => owner === ownerKey() && ready();
const mine = async () => (await list()).filter(row => row.owner === ownerKey());
const lock = run => globalThis.navigator?.locks?.request ? navigator.locks.request('shine-dm-outbox', run) : run();
const notify = chatId => window.dispatchEvent(new CustomEvent('shine-chat-messages-updated', { detail: { chatId } }));

export async function outboxStats() {
  const rows = await mine();
  return { count: rows.length, size: rows.reduce((n, r) => n + (r.size || 0), 0) };
}

export async function resolveDraftMedia({ draftId, index, name, size, type }) {
  const owner = ownerKey();
  const row = await operation('readonly', store => store.get(draftId));
  if (!row || row.owner !== owner || owner !== ownerKey()) throw new Error('DRAFT_UNAVAILABLE');
  const password = state.session.storagePwdInMemory;
  const blobs = await operation('readonly', (store, files) => files.get(draftId));
  const file = await openDraftFile(blobs[index], { name, size, type }, password, draftId + ':' + index);
  if (owner !== ownerKey()) throw new Error('SESSION_CHANGED');
  return { url: URL.createObjectURL(file), objectUrl: true };
}

function status(row, value, text, meta) {
  if (ownerKey() !== row.owner) return;
  const msg = getChatMessages(row.toLogin).find(m => m.tempId === row.id);
  if (!msg) return;
  msg.outboxStatus = value;
  if (meta) msg.draftFiles = meta.map((file, index) => ({ ...file, index, draftId: row.id, mm: file.type }));
  if (!value) delete msg.draftFiles;
  msg.canCancel = !row.pair && value !== 'sending';
  msg.createdAtMs = row.createdAtMs;
  if (text) msg.text = text;
  notify(row.toLogin);
}

let pendingWrites = Promise.resolve();
let previousTime = 0;
export function queueOfflineDm(...args) {
  const owner = ownerKey();
  const next = pendingWrites.then(() => {
    if (ownerKey() !== owner) throw new Error('SESSION_CHANGED');
    return storeDraft(...args);
  });
  pendingWrites = next.catch(() => {});
  return next;
}

async function storeDraft(toLogin, text, files = [], reply = '', voice = {}) {
  const password = state.session.storagePwdInMemory;
  if (!state.session.isAuthorized || !password) throw new Error('LOCAL_SESSION_REQUIRED');
  const owner = ownerKey();
  const createdAtMs = previousTime = Math.max(Date.now(), previousTime + 1);
  const id = `tmp-${createdAtMs}-${crypto.randomUUID()}`;
  const meta = files.map(({ name, size, type }) => ({ name, size, type }));
  const encryptedDraft = await encryptJsonWithStoragePwd({ text, meta, reply, voice }, password);
  const sealed = [];
  for (const file of files) sealed.push(await sealDraftFile(file, password, id + ':' + sealed.length));
  if (owner !== ownerKey()) throw new Error('SESSION_CHANGED');
  const row = { id, owner, toLogin, createdAtMs, nonce: crypto.getRandomValues(new Uint32Array(1))[0],
    encryptedDraft, size: sealed.reduce((n, blob) => n + blob.size, 0), status: 'queued' };
  await operation('readwrite', (store, data) => {
    if (sealed.length) data.add(sealed, id);
    store.add(row);
  });
  if (owner !== ownerKey()) return;
  addOutgoingPendingMessage(toLogin, reply + text, id);
  status(row, 'queued', null, meta);
  if (ready()) scheduleRetry(0);
  return row;
}

export async function hydrateDmOutbox() {
  if (!state.session.isAuthorized) return;
  for (const row of await mine()) {
    try {
      const draft = await decryptJsonWithStoragePwd(row.encryptedDraft, state.session.storagePwdInMemory);
      if (row.owner !== ownerKey()) return;
      addOutgoingPendingMessage(row.toLogin, (draft.reply || '') + draft.text, row.id);
      status(row, row.status === 'failed' ? 'failed' : 'queued', null, draft.meta);
    } catch { /* Недоступный черновик остаётся в хранилище. */ }
  }
}

export function cancelQueuedDm(id) {
  return lock(async () => {
    const row = (await mine()).find(item => item.id === id);
    if (!row || row.pair) return false;
    await remove(id);
    removeOutgoingPending(id);
    notify(row.toLogin);
    scheduleRetry(0);
    return true;
  });
}

export function retryQueuedDm(id) {
  return lock(async () => {
    const row = (await mine()).find(item => item.id === id);
    if (!row || row.status !== 'failed') return;
    await put({ ...row, status: 'queued', attempts: 0, nextAttemptAtMs: 0 });
    status(row, 'queued');
    scheduleRetry(0);
  });
}

async function prepare(row) {
  const { login, sessionId, storagePwdInMemory: password } = state.session;
  const draft = await decryptJsonWithStoragePwd(row.encryptedDraft, password);
  const files = row.size ? await operation('readonly', (store, data) => data.get(row.id)) : [];
  draft.uploads ||= [];
  for (let i = draft.uploads.length; i < (draft.meta?.length || 0); i++) {
    const file = await openDraftFile(files[i], draft.meta[i], password, row.id + ':' + i);
    if (!active(row.owner)) throw new Error('SESSION_CHANGED');
    const attachment = await encryptAndUploadDmFile({ file, login, sessionId, wsUrl: authService.serverUrl,
      kind: draft.voice.kind, durationMs: draft.voice.durationMs });
    draft.uploads.push({ ...attachment, waveform: draft.voice.waveform });
    row.encryptedDraft = await encryptJsonWithStoragePwd(draft, password);
    await put(row);
  }
  if (!active(row.owner)) throw new Error('SESSION_CHANGED');
  const text = (draft.reply || '') + draft.uploads.map(a => buildDmFileTechBlock(a)).join('') + draft.text;
  const prepared = await authService.sendDirectMessageRevision({
    login, toLogin: row.toLogin, text, storagePwd: password, timeMs: row.createdAtMs,
    nonce: row.nonce, prepareOnly: true,
  });
  row.pair = prepared.pair;
  row.baseKey = prepared.localBaseKey;
  row.status = 'prepared';
  await put(row);
}

async function drainUnlocked() {
  if (!ready()) return;
  const blocked = new Set();
  let next = Infinity;
  for (const row of (await mine()).sort((a,b) => a.createdAtMs - b.createdAtMs)) {
    if (!active(row.owner)) return;
    const peer = row.toLogin.toLowerCase();
    if (blocked.has(peer)) continue;
    if (row.status === 'failed' || row.nextAttemptAtMs > Date.now()) {
      blocked.add(peer);
      if (row.status !== 'failed') next = Math.min(next, row.nextAttemptAtMs);
      continue;
    }
    try {
      status(row, 'sending');
      if (!row.pair) await prepare(row);
      if (!active(row.owner)) return;
      const result = await authService.sendMessagePair(row.pair);
      if (!result?.outgoingKey) throw new Error('DM_ACK_MISSING');
      if (ownerKey() !== row.owner) return;
      const draft = await decryptJsonWithStoragePwd(row.encryptedDraft, state.session.storagePwdInMemory);
      if (ownerKey() !== row.owner) return;
      status(row, '', (draft.reply || '') + (draft.uploads || []).map(a => buildDmFileTechBlock(a)).join('') + draft.text);
      markOutgoingSent(row.id, { messageKey: result.outgoingKey, baseKey: result.baseKey || row.baseKey,
        deliveryState: result.deliveryState || 'accepted' });
      await remove(row.id);
      notify(row.toLogin);
    } catch {
      blocked.add(peer);
      row.attempts = (row.attempts || 0) + 1;
      row.nextAttemptAtMs = Date.now() + Math.min(60000, 1000 * 2 ** row.attempts);
      if (row.attempts >= 7) row.status = 'failed';
      else next = Math.min(next, row.nextAttemptAtMs);
      await put(row);
      status(row, row.status === 'failed' ? 'failed' : 'queued');
    }
  }
  if (Number.isFinite(next)) scheduleRetry(Math.max(0, next - Date.now()));
}

export function drainDmOutbox() {
  if (draining) return draining.then(drainDmOutbox);
  draining = lock(drainUnlocked).finally(() => { draining = null; });
  return draining;
}
