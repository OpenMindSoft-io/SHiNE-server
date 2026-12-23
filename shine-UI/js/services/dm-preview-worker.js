import { getStoredDmEnvelope } from './message-store.js';
import { loadOfflineSession } from './offline-session.js';
import { AuthService } from './auth-service.js';
import { importPkcs8Ed25519, signBase64 } from './crypto-utils.js';
import { loadSessionMaterial } from './key-vault.js';
import { dmPreviewLockName, getDmPreviewSession, isDmPreviewHidden } from './dm-preview-settings.js';
import { dmPreviewTarget, fetchDmPreview, sameDmLogin } from './dm-preview.js';

export const DM_PREVIEW_TIMEOUT_MS = 8000;

const windows = () => self.clients.matchAll({ type: 'window', includeUncontrolled: true });
const check = (signal) => { if (signal.aborted) throw new Error('preview cancelled'); };

// A deliberately short-lived read-only transport: never reconnects, acknowledges
// delivery, marks read, or publishes anything. One deadline covers ALL operations.
function temporarySocket(url, signal, onRealtimeEvent, trace) {
  check(signal);
  const socket = new WebSocket(url);
  let rejectOpen;
  let pending = null;
  let sequence = 0;
  const opened = new Promise((resolve, reject) => {
    rejectOpen = reject;
    socket.addEventListener('open', () => { trace('ws_open'); resolve(); }, { once: true });
  });
  // Avoid unhandled rejection if cancelled before the first request.
  opened.catch(() => {});
  function fail() {
    const error = new Error('preview websocket closed');
    rejectOpen(error);
    if (pending) { pending.reject(error); pending = null; }
  }
  function close() {
    fail();
    try { socket.close(); } catch {}
    signal.removeEventListener('abort', close);
  }
  socket.addEventListener('error', () => { trace('ws_error'); close(); });
  socket.addEventListener('close', fail);
  signal.addEventListener('abort', close, { once: true });
  socket.addEventListener('message', (event) => {
    try {
      const message = JSON.parse(event.data);
      if (message.event === true) { onRealtimeEvent?.(message); return; }
      if (!pending || message.requestId !== pending.id) return;
      const slot = pending;
      pending = null;
      trace(`${slot.op}_response`, Number(message.status));
      if (Number(message.status) !== 200) slot.reject(new Error('preview request refused'));
      else slot.resolve(message.payload || {});
    } catch { /* ignore unsolicited/malformed events */ }
  });
  return { close, async request(op, payload) {
    await opened;
    check(signal);
    if (socket.readyState !== WebSocket.OPEN || pending) throw new Error('preview socket unavailable');
    return new Promise((resolve, reject) => {
      const id = `dm-preview-${Date.now()}-${++sequence}`;
      pending = { id, op, resolve, reject };
      trace(`${op}_request`);
      try { socket.send(JSON.stringify({ op, requestId: id, payload })); }
      catch (error) { pending = null; reject(error); }
    });
  } };
}

async function askWindow(client, payload, signal, trace) {
  const channel = new MessageChannel();
  return new Promise((resolve) => {
    let timer;
    const finish = (text = '') => {
      clearTimeout(timer);
      signal.removeEventListener('abort', cancel);
      channel.port1.close();
      channel.port2.close();
      resolve(typeof text === 'string' ? text : '');
    };
    const cancel = () => finish();
    if (signal.aborted) return finish();
    signal.addEventListener('abort', cancel, { once: true });
    timer = setTimeout(() => { trace('window_timeout'); cancel(); }, 7500);
    channel.port1.onmessage = (event) => { trace(event.data?.text ? 'window_preview_ready' : 'window_no_preview'); finish(event.data?.text); };
    try { client.postMessage({ type: 'SHINE_DM_PREVIEW_REQUEST', payload }, [channel.port2]); }
    catch { finish(); }
  });
}

// Translate live events received while this session is temporarily registered
// as online. Otherwise the server has already skipped their ordinary push.
export function realtimeNotification(event, session) {
  const p = event?.payload || {};
  if (!sameDmLogin(p.toLogin, session.login)) return null;
  if (event.op === 'SignedMessageArrived' && !p.backlog && Number(p.messageType) === 1) {
    try {
      const auth = new AuthService(session.serverUrl);
      const parsed = auth.parseSignedMessageBlob(p.blobB64);
      if (parsed.revisionTimeMs || parsed.messageType !== 1 || parsed.messageKey !== p.messageKey
          || !dmPreviewTarget(p, session.login)) return null;
      return { kind: 'new_message', toLogin: p.toLogin, fromLogin: p.fromLogin, messageKey: p.messageKey,
        unreadCount: p.unreadCount, notificationVersionMs: p.notificationVersionMs };
    } catch { return null; }
  }
  const signalType = String(p.signalType || '');
  const invite = (event.op === 'IncomingCallInvite' && Number(p.type) === 100)
    || (event.op === 'IncomingSignal' && signalType === 'call_invite');
  const stop = (event.op === 'IncomingCallSignal' && [130, 140, 150].includes(Number(p.type)))
    || (event.op === 'IncomingSignal' && ['call_decline_busy', 'call_timeout', 'call_hangup'].includes(signalType));
  const callId = String(p.callId || p.signalRequestId || '').trim();
  if ((!invite && !stop) || !callId || !p.fromLogin) return null;
  const sentAtMs = Number(p.timeMs) || Date.now();
  return { kind: invite ? 'incoming_call' : 'stop_call', callId, fromLogin: p.fromLogin,
    fromSessionId: p.fromSessionId, toLogin: p.toLogin, targetSessionId: session.sessionId,
    sentAtMs, expiresAtMs: invite ? sentAtMs + 10000 : 0,
    text: invite ? `Вам звонит ${p.fromLogin}` : '', reason: stop ? signalType || 'terminal_call_signal' : '' };
}

async function getBackgroundPreview(payload, session, signal, onRealtimeEvent, trace) {
  const target = dmPreviewTarget(payload, session.login);
  if (!target) { trace('invalid_target'); return ''; }
  const url = new URL(session.serverUrl);
  // Never send a session signature to an unencrypted endpoint in production.
  if (url.protocol !== 'wss:' || url.username || url.password) { trace('unsafe_endpoint'); return ''; }
  trace('session_material_load');
  const material = await loadSessionMaterial(session.login, session.sessionId);
  if (material?.sessionId !== session.sessionId || !material?.sessionKey || !material?.sessionPrivPkcs8) { trace('session_material_missing'); return ''; }
  trace('session_material_ready');
  const privateKey = await importPkcs8Ed25519(material.sessionPrivPkcs8);
  async function stillAllowed() {
    check(signal);
    const current = await getDmPreviewSession();
    if (current?.sessionId !== session.sessionId || current?.login !== session.login
        || current?.serverUrl !== session.serverUrl || await isDmPreviewHidden() || (await windows()).length) throw new Error('preview no longer allowed');
    check(signal);
  }
  await stillAllowed();
  trace('ws_connect');
  const ws = temporarySocket(url.href, signal, event => {
    const notification = realtimeNotification(event, session);
    if (notification?.kind === 'new_message') {
      // Only the local callback receives this promise. Never serialize the blob into push data.
      const preview = loadOfflineSession(session.login, session.sessionId).then(saved => fetchDmPreview({
        auth: new AuthService(url.href), payload: notification, login: session.login, storagePwd: saved?.storagePwd,
        getDirectMessages: async () => ({ messages: [event.payload] }),
      })).catch(() => '');
      onRealtimeEvent(notification, preview);
    } else if (notification) onRealtimeEvent(notification);
  }, trace);
  try {
    const { nonce } = await ws.request('SessionChallenge', { sessionId: session.sessionId });
    if (!nonce) { trace('challenge_missing'); return ''; }
    const timeMs = Date.now();
    const signatureB64 = await signBase64(privateKey, `SESSION_LOGIN:${session.sessionId}:${timeMs}:${nonce}`);
    await stillAllowed();
    const { storagePwd } = await ws.request('SessionLogin', {
      sessionId: session.sessionId, sessionKey: material.sessionKey, timeMs, signatureB64,
      sessionType: 1, clientPlatform: 'Web', clientInfo: String(navigator.userAgent || 'Web').slice(0, 50),
    });
    if (!storagePwd) { trace('storage_password_missing'); return ''; }
    trace('session_authorized');
    await stillAllowed();
    const auth = new AuthService(url.href);
    const text = await fetchDmPreview({ auth, payload, login: session.login, storagePwd,
      getDirectMessages: (params) => ws.request('GetDirectMessages', params), trace });
    await stillAllowed();
    return text;
  } finally { ws.close(); trace('ws_closed'); }
}

export async function resolveDmPushPreview(payload, onRealtimeEvent = () => {}, trace = () => {}) {
  const controller = new AbortController();
  const { signal } = controller;
  let timer;
  const deadline = new Promise((resolve) => { timer = setTimeout(() => { trace('deadline'); controller.abort(); resolve(''); }, DM_PREVIEW_TIMEOUT_MS); });
  try {
    return await Promise.race([deadline, (async () => {
      if (await isDmPreviewHidden()) { trace('disabled'); return ''; }
      const session = await getDmPreviewSession();
      if (!session) { trace('session_locator_missing'); return ''; }
      if (!dmPreviewTarget(payload, session.login)) { trace('invalid_target'); return ''; }
      // A suspended page may already have persisted the incoming envelope.
      const cached = await getStoredDmEnvelope(session.login, payload.messageKey).catch(() => null);
      check(signal);
      if (cached?.readAtMs) { trace('message_already_read'); return ''; }
      if (cached && !(payload.unreadCount > 1)) {
        const saved = await loadOfflineSession(session.login, session.sessionId).catch(() => null);
        const local = await fetchDmPreview({ auth: new AuthService(session.serverUrl), payload,
          login: session.login, storagePwd: saved?.storagePwd,
          getDirectMessages: async () => ({ messages: [cached] }),
        }).catch(() => '');
        if (local) { trace('local_preview_ready'); return local; }
      }
      check(signal);
      const pages = await windows();
      if (pages.length) {
        // If a page exists but is suspended/unavailable, fall back; don't take over its session.
        const candidates = pages.slice().sort((a,b) => Number(b.focused) - Number(a.focused)).slice(0, 3);
        trace('window_request');
        return Promise.any(candidates.map(async page => {
          const text = await askWindow(page, payload, signal, trace);
          if (!text) throw new Error('no preview');
          return text;
        })).catch(() => '');
      }
      // Web Locks also serializes page resumeSession with the worker's login.
      // Without it, don't risk stealing the live connection on page launch.
      if (!navigator.locks?.request) { trace('web_locks_unavailable'); return ''; }
      return navigator.locks.request(dmPreviewLockName(session.sessionId), { ifAvailable: true },
        (lock) => {
          if (!lock) { trace('session_lock_busy'); return ''; }
          trace('session_lock_acquired');
          return Promise.race([deadline, getBackgroundPreview(payload, session, signal, onRealtimeEvent, trace)]);
        });
    })().catch(() => { if (!signal.aborted) trace('preview_failed'); return ''; })]);
  } finally { clearTimeout(timer); controller.abort(); }
}
