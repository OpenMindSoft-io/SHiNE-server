// Снимок списка диалогов текущего аккаунта.
import { readOfflineData, writeOfflineData, deleteOfflineData } from './offline-data-store.js';
let snapshot = null;
export function readDmListSnapshot(login) { return snapshot?.login === login ? snapshot.items : null; }
function key(login) { return `dm-list|${String(login || '').trim().toLowerCase()}`; }
export async function hydrateDmListSnapshot(login) {
  if (snapshot?.login === login) return snapshot.items;
  try {
    const stored = await readOfflineData(key(login));
    if (!Array.isArray(stored?.data)) return null;
    snapshot = { login, items: stored.data };
    return stored.data;
  } catch { return null; }
}
export function writeDmListSnapshot(login, items) {
  snapshot = { login, items };
  void writeOfflineData(key(login), items).catch(() => {});
}
export function invalidateDmListSnapshot(login) {
  if (snapshot?.login === login) snapshot = null;
  void deleteOfflineData(key(login)).catch(() => {});
}
