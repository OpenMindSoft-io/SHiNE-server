// Only device preferences and the active session locator; never keys or plaintext.
const CACHE = 'shine-dm-preview-v1';
const key = (name) => new URL(`/__shine/dm-preview/${name}`, globalThis.location.origin).href;
let sessionWrites = Promise.resolve();
async function read(name) {
  const cache = await caches.open(CACHE);
  const row = await cache.match(key(name));
  return row ? await row.json() : null;
}
async function write(name, value) {
  const cache = await caches.open(CACHE);
  await cache.put(key(name), new Response(JSON.stringify(value), { headers: { 'Content-Type': 'application/json' } }));
}
export async function isDmPreviewHidden() {
  try { return (await read('preferences'))?.hidden === true; }
  catch { return true; } // storage unavailable: fail closed
}
export async function setDmPreviewHidden(hidden) {
  await write('preferences', { hidden: Boolean(hidden) });
}
export function setDmPreviewSession(session = null) {
  const locator = session?.login && session?.sessionId && session?.serverUrl ? {
    login: String(session.login), sessionId: String(session.sessionId), serverUrl: String(session.serverUrl),
  } : null;
  sessionWrites = sessionWrites.catch(() => {}).then(() => write('session', locator));
  return sessionWrites;
}
export async function getDmPreviewSession() {
  try { return await read('session'); } catch { return null; }
}
export const dmPreviewLockName = (sessionId) => `shine-dm-preview-session:${sessionId}`;

// One bounded local trace, containing only fixed stage names, time and numeric status.
export async function saveDmPreviewDiagnostics(trace) {
  await write('diagnostics', trace);
}
export async function getDmPreviewDiagnostics() {
  try { return await read('diagnostics'); } catch { return null; }
}
