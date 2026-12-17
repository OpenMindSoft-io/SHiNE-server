// UI-only snapshot, scoped to the current account; mutations invalidate it.
let snapshot = null;
export function readDmListSnapshot(login) { return snapshot?.login === login ? snapshot.items : null; }
export function writeDmListSnapshot(login, items) { snapshot = { login, items }; }
export function invalidateDmListSnapshot(login) { if (snapshot?.login === login) snapshot = null; }
