const DB_NAME = 'shine-ui-screen-cache-v1';
const STORE = 'screens';

function openDb() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, 1);
    request.onupgradeneeded = () => request.result.createObjectStore(STORE, { keyPath: 'key' });
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error || new Error('OFFLINE_CACHE_UNAVAILABLE'));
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

export function readOfflineData(key) {
  return operation('readonly', store => store.get(key));
}

export function writeOfflineData(key, data) {
  return operation('readwrite', store => store.put({ key, data, savedAt: Date.now(), schema: 1 }));
}

export function deleteOfflineData(key) {
  return operation('readwrite', store => store.delete(key));
}
