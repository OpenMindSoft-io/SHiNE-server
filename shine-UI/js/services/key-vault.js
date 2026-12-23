import { t } from '../i18n/index.js';
import { clearOfflineSessions } from './offline-session.js';
import {
  decryptJsonWithStoragePwd,
  encryptJsonWithStoragePwd,
} from './crypto-utils.js';

const DB_NAME = 'shine-ui-auth';
const DB_VERSION = 2;
const STORE_SECRETS = 'encrypted-secrets';
const STORE_SESSIONS = 'session-keys';
const STORE_SESSIONS_V2 = 'session-keys-by-id';
const FALLBACK_SECRETS_KEY = 'shine-ui-auth-secrets-fallback-v1';
const FALLBACK_SESSIONS_KEY = 'shine-ui-auth-sessions-fallback-v1';

// Некоторые браузеры/расширения временно ломают IndexedDB и возвращают
// только «UnknownError: Internal error». В памяти держим только текущие
// значения, а в localStorage — те же зашифрованные secrets и session material,
// которые раньше хранились в IndexedDB.
const memorySecrets = new Map();
const memorySessions = new Map();

function normalizeLoginStorageKey(login) {
  return String(login || '').trim().toLowerCase();
}

function normalizeSessionStorageKey(login, sessionId) {
  const cleanSessionId = String(sessionId || '').trim();
  return cleanSessionId ? `${normalizeLoginStorageKey(login)}\n${cleanSessionId}` : '';
}

function readFallbackRow(storageKey, login) {
  try {
    if (typeof localStorage === 'undefined') return null;
    const rows = JSON.parse(localStorage.getItem(storageKey) || '{}');
    return rows?.[normalizeLoginStorageKey(login)] || null;
  } catch {
    return null;
  }
}

function writeFallbackRow(storageKey, login, row) {
  try {
    if (typeof localStorage === 'undefined') return;
    const rows = JSON.parse(localStorage.getItem(storageKey) || '{}');
    rows[normalizeLoginStorageKey(login)] = row;
    localStorage.setItem(storageKey, JSON.stringify(rows));
  } catch {
    // Память остаётся последним fallback для текущей вкладки.
  }
}

function deleteFallbackRows(storageKey) {
  try { localStorage?.removeItem(storageKey); } catch {}
}

function sanitizePersistentSecrets(keys) {
  const source = keys && typeof keys === 'object' ? keys : {};
  const safe = { ...source };
  // Recovery/root private key is intentionally ephemeral: it may exist in RAM
  // during a protected operation, but must never be persisted on the device.
  delete safe.rootKey;
  return safe;
}

function openDb() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = () => {
      const db = request.result;
      if (!db.objectStoreNames.contains(STORE_SECRETS)) {
        db.createObjectStore(STORE_SECRETS, { keyPath: 'login' });
      }
      if (!db.objectStoreNames.contains(STORE_SESSIONS)) {
        db.createObjectStore(STORE_SESSIONS, { keyPath: 'login' });
      }
      if (!db.objectStoreNames.contains(STORE_SESSIONS_V2)) {
        db.createObjectStore(STORE_SESSIONS_V2, { keyPath: 'key' });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error(t('remaining.key_storage.indexeddb_is_unavailable')));
  });
}

async function put(storeName, value) {
  const db = await openDb();
  await new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, 'readwrite');
    tx.objectStore(storeName).put(value);
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error || new Error(t('remaining.key_storage.could_not_write_to_indexeddb')));
  });
  db.close();
}

async function get(storeName, key) {
  const db = await openDb();
  const result = await new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, 'readonly');
    const req = tx.objectStore(storeName).get(key);
    req.onsuccess = () => resolve(req.result || null);
    req.onerror = () => reject(req.error || new Error(t('remaining.key_storage.could_not_read_from_indexeddb')));
  });
  db.close();
  return result;
}

export async function saveEncryptedUserSecrets(login, storagePwd, keys) {
  const safeKeys = sanitizePersistentSecrets(keys);
  const encrypted = await encryptJsonWithStoragePwd(safeKeys, storagePwd);
  const normalizedLogin = normalizeLoginStorageKey(login);
  const row = {
    login: normalizedLogin,
    encrypted,
    updatedAtMs: Date.now(),
  };
  memorySecrets.set(normalizedLogin, row);
  try {
    await put(STORE_SECRETS, row);
  } catch {
    writeFallbackRow(FALLBACK_SECRETS_KEY, normalizedLogin, row);
  }
}

export async function loadEncryptedUserSecrets(login, storagePwd) {
  const normalizedLogin = normalizeLoginStorageKey(login);
  let row = null;
  try { row = await get(STORE_SECRETS, normalizedLogin); } catch {}
  row = row || memorySecrets.get(normalizedLogin) || readFallbackRow(FALLBACK_SECRETS_KEY, normalizedLogin);
  if (!row?.encrypted && normalizedLogin !== String(login || '').trim()) {
    try { row = await get(STORE_SECRETS, String(login || '').trim()); } catch {}
  }
  if (!row?.encrypted) {
    throw new Error('На устройстве нет сохранённых ключей для этого логина');
  }

  const decrypted = await decryptJsonWithStoragePwd(row.encrypted, storagePwd);
  const safe = sanitizePersistentSecrets(decrypted);

  // Одноразовая очистка контейнеров, созданных старыми версиями UI, где rootKey
  // мог быть сохранён. Перезаписываем тем же storagePwd уже без Recovery private key.
  if (decrypted && typeof decrypted === 'object' && Object.prototype.hasOwnProperty.call(decrypted, 'rootKey')) {
    const encrypted = await encryptJsonWithStoragePwd(safe, storagePwd);
    const cleanedRow = {
      login: normalizedLogin,
      encrypted,
      updatedAtMs: Date.now(),
    };
    memorySecrets.set(normalizedLogin, cleanedRow);
    try { await put(STORE_SECRETS, cleanedRow); } catch { writeFallbackRow(FALLBACK_SECRETS_KEY, normalizedLogin, cleanedRow); }
  }

  return safe;
}

export async function updateEncryptedUserSecrets(login, storagePwd, updater) {
  if (typeof updater !== 'function') {
    throw new Error('updateEncryptedUserSecrets: updater должен быть функцией');
  }

  const current = await loadEncryptedUserSecrets(login, storagePwd);
  const next = await updater(current);
  if (!next || typeof next !== 'object') {
    throw new Error('updateEncryptedUserSecrets: updater должен вернуть объект secrets');
  }
  const safe = sanitizePersistentSecrets(next);
  await saveEncryptedUserSecrets(login, storagePwd, safe);
  return safe;
}

export async function saveSessionMaterial(login, material) {
  const normalizedLogin = normalizeLoginStorageKey(login);
  const sessionId = String(material?.sessionId || '').trim();
  if (!sessionId) throw new Error('Нельзя сохранить session material без sessionId');
  const row = {
    login: normalizedLogin,
    ...material,
    sessionId,
    updatedAtMs: Date.now(),
  };
  const sessionKey = normalizeSessionStorageKey(normalizedLogin, sessionId);
  const indexedRow = { ...row, key: sessionKey };
  memorySessions.set(sessionKey, row);
  memorySessions.set(normalizedLogin, row);
  try {
    // Старая запись нужна только чтобы resumeSession(login) мог выбрать
    // последнюю сессию без sessionId. Подписывающий код всегда берёт V2 по id.
    await Promise.all([
      put(STORE_SESSIONS_V2, indexedRow),
      put(STORE_SESSIONS, row),
    ]);
  } catch {
    writeFallbackRow(FALLBACK_SESSIONS_KEY, sessionKey, row);
    writeFallbackRow(FALLBACK_SESSIONS_KEY, normalizedLogin, row);
  }
}

export async function loadSessionMaterial(login, sessionId = '') {
  const normalizedLogin = normalizeLoginStorageKey(login);
  const cleanSessionId = String(sessionId || '').trim();
  const sessionKey = normalizeSessionStorageKey(normalizedLogin, cleanSessionId);
  if (sessionKey) {
    let row = null;
    try { row = await get(STORE_SESSIONS_V2, sessionKey); } catch {}
    row = row || memorySessions.get(sessionKey) || readFallbackRow(FALLBACK_SESSIONS_KEY, sessionKey);
    if (row) return row;

    // Совместимость с единственной записью старых версий: использовать её
    // можно только для того же sessionId, чтобы не подписать запрос чужим ключом.
    let legacyRow = null;
    try { legacyRow = await get(STORE_SESSIONS, normalizedLogin); } catch {}
    legacyRow = legacyRow || readFallbackRow(FALLBACK_SESSIONS_KEY, normalizedLogin);
    return String(legacyRow?.sessionId || '').trim() === cleanSessionId ? legacyRow : null;
  }

  // Вызовы без sessionId оставлены только для выбора единственной старой
  // сессии при авто-входе. Подписи всегда должны передавать sessionId.
  let row = null;
  try { row = await get(STORE_SESSIONS, normalizedLogin); } catch {}
  row = row || memorySessions.get(normalizedLogin) || readFallbackRow(FALLBACK_SESSIONS_KEY, normalizedLogin);
  if (row || normalizedLogin === String(login || '').trim()) return row;
  try { return await get(STORE_SESSIONS, String(login || '').trim()); } catch { return null; }
}

export async function clearClientAuthData() {
  await clearOfflineSessions().catch(() => {});
  memorySecrets.clear();
  memorySessions.clear();
  deleteFallbackRows(FALLBACK_SECRETS_KEY);
  deleteFallbackRows(FALLBACK_SESSIONS_KEY);
  await new Promise((resolve, reject) => {
    const request = indexedDB.deleteDatabase(DB_NAME);
    request.onsuccess = () => resolve();
    request.onerror = () => reject(request.error || new Error('Не удалось очистить IndexedDB'));
    request.onblocked = () => reject(new Error('Очистка IndexedDB заблокирована открытыми соединениями'));
  });
}
