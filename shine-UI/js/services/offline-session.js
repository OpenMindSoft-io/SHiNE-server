// Локальное восстановление сессии. storagePwd сохраняется только после SessionLogin.
const DB_NAME = 'shine-ui-offline-v1';
const STORE = 'sessions';

function openDb() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => request.result.createObjectStore(STORE, { keyPath: 'key' });
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('OFFLINE_STORAGE_UNAVAILABLE'));
  });
}

function sessionKey(login, sessionId) {
  return `${String(login || '').trim().toLowerCase()}\n${String(sessionId || '').trim()}`;
}

async function transaction(mode, run) {
  const db = await openDb();
  try {
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE, mode);
      const request = run(tx.objectStore(STORE));
      let value;
      if (request) {
        request.onsuccess = () => { value = request.result; };
        request.onerror = () => reject(request.error);
      }
      tx.oncomplete = () => resolve(value);
      tx.onerror = () => reject(tx.error);
      tx.onabort = () => reject(tx.error);
    });
  } finally {
    db.close();
  }
}

export async function saveOfflineSession(login, sessionId, storagePwd) {
  if (!login || !sessionId || !storagePwd) throw new Error('OFFLINE_SESSION_INCOMPLETE');
  await transaction('readwrite', store => store.put({
    key: sessionKey(login, sessionId), login, sessionId, storagePwd, savedAtMs: Date.now(),
  }));
}

export async function loadOfflineSession(login, sessionId) {
  if (!login || !sessionId) return null;
  return (await transaction('readonly', store => store.get(sessionKey(login, sessionId)))) || null;
}

export async function deleteOfflineSession(login, sessionId) {
  if (!login || !sessionId) return;
  await transaction('readwrite', store => store.delete(sessionKey(login, sessionId)));
}

export async function clearOfflineSessions() {
  await transaction('readwrite', store => store.clear());
}
