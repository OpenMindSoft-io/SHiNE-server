import { buildDmFileTechBlock } from './dm-tech-blocks.js';
import { decryptJsonWithStoragePwd, encryptJsonWithStoragePwd } from './crypto-utils.js';
import { sealDraftFile, openDraftFile } from './dm-draft-files.js';
import { state } from '../state.js';

const DB_NAME = 'shine-ui-dm-outbox-v1';
const STORE = 'messages';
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
const ownerKey = () => `${String(state.session.login || '').trim().toLowerCase()}\n${state.session.sessionId || ''}`;

const mine = async () => (await list()).filter(row => row.owner === ownerKey());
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

export function createDmOutboxStore({ password }) {
  const owner = ownerKey();
  const matches = (row, item) => row?.owner === owner && (row.version || 0) === item.version;

  async function encode(item, size) {
    const encryptedDraft = await encryptJsonWithStoragePwd(item, password);
    return { id: item.id, owner, size, version: item.version, encryptedDraft };
  }

  async function decode(row) {
    const draft = await decryptJsonWithStoragePwd(row.encryptedDraft, password);
    if (row.version) return draft;
    // Очередь 0.9.0 хранит уже подписанную пару отдельно. Повторяем именно её.
    const { text, meta = [], reply = '', uploads = [], voice } = draft;
    const finalText = reply + uploads.map(buildDmFileTechBlock).join('') + text;
    return {
      id: row.id, version: 0, createdAt: row.createdAtMs, chatId: row.toLogin,
      finalText: text, replyBlock: reply, files: meta, uploaded: uploads,
      voice: voice?.kind === "voice" ? { ...voice, waveform: Array.isArray(voice.waveform) ? voice.waveform.join("") : voice.waveform } : null, attempts: row.attempts || 0, failed: row.status === 'failed',
      pair: row.pair && { ...row.pair, localBaseKey: row.baseKey, finalText },
    };
  }

  // Сравнение версии и запись выполняются в одной транзакции даже при нескольких вкладках.
  async function change(item, next) {
    const encoded = next && await encode(next);
    let changed = false;
    await operation('readwrite', (store, files) => {
      const request = store.get(item.id);
      request.onsuccess = () => {
        if (!matches(request.result, item) || ownerKey() !== owner) return;
        if (encoded) store.put({ ...encoded, size: request.result.size });
        else {
          store.delete(item.id);
          files.delete(item.id);
        }
        changed = true;
      };
    });
    return changed;
  }

  return {
    owner,
    async list() {
      const rows = (await list()).filter(row => row.owner === owner);
      const items = await Promise.all(rows.map(decode));
      return items.sort((a, b) => a.createdAt - b.createdAt);
    },
    async add(data, files) {
      const item = { ...data, version: 1, files: files.map(({ name, size, type }) => ({ name, size, type })) };
      const sealed = [];
      for (const file of files) sealed.push(await sealDraftFile(file, password, item.id + ':' + sealed.length));
      const row = await encode(item, sealed.reduce((n, blob) => n + blob.size, 0));
      if (ownerKey() !== owner) throw new Error('SESSION_CHANGED');
      await operation('readwrite', (store, blobs) => {
        if (sealed.length) blobs.add(sealed, item.id);
        store.add(row);
      });
      return item;
    },
    async file(item, index) {
      const blobs = await operation('readonly', (_, files) => files.get(item.id));
      return openDraftFile(blobs[index], item.files[index], password, item.id + ':' + index);
    },
    async matches(item) {
      return matches(await operation('readonly', store => store.get(item.id)), item);
    },
    async update(item) {
      const next = { ...item, version: item.version + 1 };
      return await change(item, next) ? next : null;
    },
    remove: item => change(item, null),
  };
}
