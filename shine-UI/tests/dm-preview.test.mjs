import test from 'node:test';
import assert from 'node:assert/strict';
import { AuthService } from '../js/services/auth-service.js';
import { generateEd25519Pair, exportPkcs8B64, exportEd25519PublicKeyB64, base64ToBytes, utf8Bytes } from '../js/services/crypto-utils.js';
import { saveEncryptedUserSecrets, saveSessionMaterial } from '../js/services/key-vault.js';
import { dmPreviewTarget, dmPreviewText, fetchDmPreview } from '../js/services/dm-preview.js';
import { isDmPreviewHidden, setDmPreviewHidden, setDmPreviewSession, getDmPreviewSession } from '../js/services/dm-preview-settings.js';
import { resolveDmPushPreview, realtimeNotification, DM_PREVIEW_TIMEOUT_MS } from '../js/services/dm-preview-worker.js';
import { WsJsonClient } from '../js/services/ws-client.js';

const fromLogin = 'alice@free', toLogin = 'bob@free', timeMs = 1700000000000, nonce = 42;
const messageKey = `${fromLogin}|${toLogin}|${timeMs}|${nonce}|1`;
const payload = { kind: 'new_message', fromLogin, toLogin, messageKey, unreadCount: 1, notificationVersionMs: timeMs };
const session = { login: toLogin, sessionId: 'session-preview-test', serverUrl: 'wss://test.invalid/ws' };
const storagePwd = 'local-test-password';
const text = 'Привет, мир! 🌍';

let pages = [], locksEnabled = true, held = false, responseMode = 'ok', sockets = [], ops = [], liveEvent = null;
const rows = new Map();
const cache = { async match(k) { return rows.get(k)?.clone() || null; }, async put(k, v) { rows.set(k, v); } };
Object.defineProperty(globalThis, 'location', { configurable: true, value: new URL('https://test.invalid/') });
globalThis.caches = { async open() { return cache; } };
globalThis.self = { clients: { async matchAll() { return pages; } } };
const lockApi = { async request(_name, options, callback) {
  if (typeof options === 'function') { callback = options; options = {}; }
  if (held) { assert.equal(options.ifAvailable, true); return callback(null); }
  held = true;
  try { return await callback({ name: _name }); } finally { held = false; }
} };
Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { userAgent: 'test', get locks() { return locksEnabled ? lockApi : undefined; } } });

const auth = new AuthService(session.serverUrl);
const sender = await generateEd25519Pair();
const recipient = await generateEd25519Pair();
const sessionPair = await generateEd25519Pair();
const sessionKey = await exportEd25519PublicKeyB64(sessionPair.publicKey);
await saveEncryptedUserSecrets(fromLogin, storagePwd, { clientKey: await exportPkcs8B64(sender.privateKey) });
await saveEncryptedUserSecrets(toLogin, storagePwd, { clientKey: await exportPkcs8B64(recipient.privateKey) });
await saveSessionMaterial(toLogin, { sessionId: session.sessionId, sessionKey, sessionPrivPkcs8: await exportPkcs8B64(sessionPair.privateKey) });
auth.getUser = async () => ({ exists: true, clientKey: await exportEd25519PublicKeyB64(recipient.publicKey) });
auth.sendMessagePair = async () => ({});
const encrypted = await auth.sendDirectMessageRevision({ login: fromLogin, toLogin, text, storagePwd, timeMs, nonce });
const item = { messageKey, blobB64: encrypted.localIncomingBlobB64, readAtMs: 0 };

class FakeSocket extends EventTarget {
  static OPEN = 1;
  constructor(url) {
    super(); this.url = url; this.readyState = 0; sockets.push(this);
    queueMicrotask(() => { if (this.readyState === 0) { this.readyState = 1; this.dispatchEvent(new Event('open')); } });
  }
  close() { if (this.readyState === 3) return; this.readyState = 3; this.dispatchEvent(new Event('close')); }
  send(raw) {
    const request = JSON.parse(raw); ops.push(request.op);
    void (async () => {
      let answer = {};
      if (request.op === 'SessionChallenge') {
        assert.equal(request.payload.sessionId, session.sessionId);
        answer = { nonce: 'challenge' };
      } else if (request.op === 'SessionLogin') {
        const p = request.payload;
        assert.equal(p.sessionKey, sessionKey);
        assert.equal(p.sessionId, session.sessionId);
        assert(await crypto.subtle.verify('Ed25519', sessionPair.publicKey, base64ToBytes(p.signatureB64),
          utf8Bytes(`SESSION_LOGIN:${session.sessionId}:${p.timeMs}:challenge`)));
        answer = { storagePwd };
      } else if (request.op === 'GetDirectMessages') {
        assert.equal(request.payload.peerLogin, fromLogin);
        assert.equal(request.payload.beforeTimeMs, timeMs + 1);
        if (responseMode === 'hang') return;
        if (responseMode === 'slow') await new Promise(resolve => setTimeout(resolve, 5000));
        answer = { messages: responseMode === 'missing' ? [] : [item] };
        if (liveEvent) this.dispatchEvent(new MessageEvent('message', { data: JSON.stringify(liveEvent) }));
      } else assert.fail(`unexpected ${request.op}`);
      if (this.readyState === 1) this.dispatchEvent(new MessageEvent('message', {
        data: JSON.stringify({ requestId: request.requestId, status: 200, payload: answer }),
      }));
    })();
  }
}
globalThis.WebSocket = FakeSocket;

test('exact message target and display-safe preview', async () => {
  assert.equal(dmPreviewTarget(payload, toLogin).beforeTimeMs, timeMs + 1);
  assert.equal(dmPreviewTarget(payload, fromLogin), null);
  assert.equal(dmPreviewTarget({ ...payload, messageKey: messageKey.replace(/\|1$/, '|2') }, toLogin), null);
  assert.equal(dmPreviewTarget({ ...payload, fromLogin: 'other@free' }, toLogin), null);
  assert.equal(dmPreviewText('<S:reply;v=1;id=alice@free|bob@free|100|2>Привет'), 'Привет');
  assert.equal(dmPreviewText('<S:file;v=3;key=SECRET>'), '');
  assert.equal(dmPreviewText('<S:file;v=3;key=SECRET>Подпись'), 'Подпись');
  assert.equal(dmPreviewText('<S:file;v=3;key=SECRET'), '');
  assert.equal(dmPreviewText('<S:call;v=1;status=completed;duration=2>'), '');
  assert.equal(Array.from(dmPreviewText('🙂'.repeat(250))).length, 241);
  assert.equal(await fetchDmPreview({ auth, payload, login: toLogin, storagePwd,
    getDirectMessages: async () => ({ messages: [{ ...item, messageKey: 'wrong' }] }) }), '');
  assert.equal(await fetchDmPreview({ auth, payload, login: toLogin, storagePwd,
    getDirectMessages: async () => ({ messages: [{ ...item, readAtMs: 1 }] }) }), '');
});

test('default preview, real Ed25519 login and E2EE decryption with temporary read-only WS', async () => {
  assert.equal(await isDmPreviewHidden(), false);
  await setDmPreviewSession(session);
  assert.deepEqual(await getDmPreviewSession(), session);
  ops = []; sockets = [];
  assert.equal(await resolveDmPushPreview(payload), text);
  assert.deepEqual(ops, ['SessionChallenge', 'SessionLogin', 'GetDirectMessages']);
  assert.equal(sockets.length, 1);
  assert.equal(sockets[0].readyState, 3);
  assert.equal(held, false);
  const persisted = await Promise.all([...rows.values()].map(row => row.clone().text()));
  assert(!persisted.join('').includes(text));
  assert(!persisted.join('').includes(storagePwd));
});

test('opt-out, wrong owner, missing session and unavailable locks do not connect', async () => {
  const count = sockets.length;
  await setDmPreviewHidden(true);
  assert.equal(await resolveDmPushPreview(payload), '');
  assert.equal(sockets.length, count);
  await setDmPreviewHidden(false);
  assert.equal(await resolveDmPushPreview({ ...payload, toLogin: 'other@free' }), '');
  locksEnabled = false;
  assert.equal(await resolveDmPushPreview(payload), '');
  locksEnabled = true;
  await setDmPreviewSession(null);
  assert.equal(await resolveDmPushPreview(payload), '');
  assert.equal(sockets.length, count);
  await setDmPreviewSession(session);
});

test('open window receives preview request, no competing connection', async () => {
  const count = sockets.length;
  pages = [{ focused: true, postMessage(request, [port]) {
    assert.equal(request.type, 'SHINE_DM_PREVIEW_REQUEST');
    assert.equal(request.payload.messageKey, messageKey);
    port.postMessage({ text });
  } }];
  assert.equal(await resolveDmPushPreview(payload), text);
  await setDmPreviewHidden(true);
  assert.equal(await resolveDmPushPreview(payload), '');
  await setDmPreviewHidden(false);
  assert.equal(sockets.length, count);
  pages = [];
});

test('server-missing message falls back and live events do not need a new request', async () => {
  responseMode = 'missing';
  assert.equal(await resolveDmPushPreview(payload), '');
  responseMode = 'ok';
  const event = { event: true, op: 'SignedMessageArrived', payload: { ...payload, messageType: 1, blobB64: item.blobB64, backlog: false } };
  assert.deepEqual(realtimeNotification(event, session), payload);
  assert.equal(realtimeNotification({ ...event, payload: { ...event.payload, backlog: true } }, session), null);
  const call = { event: true, op: 'IncomingSignal', payload: { toLogin, fromLogin, signalType: 'call_invite', signalRequestId: 'call', timeMs } };
  liveEvent = call;
  const events = [];
  assert.equal(await resolveDmPushPreview(payload, e => events.push(e)), text);
  assert.equal(events[0].kind, 'incoming_call');
  assert.equal(events[0].targetSessionId, session.sessionId);
  liveEvent = null;
});

test('a response later than the former 4.5s limit still yields the real decrypted preview', async () => {
  responseMode = 'slow';
  const start = Date.now();
  try {
    assert.equal(await resolveDmPushPreview(payload), text);
    assert(Date.now() - start >= 5000);
    assert.equal(sockets.at(-1).readyState, 3);
  } finally { responseMode = 'ok'; }
});

test('deadline aborts the temporary socket and releases lock; existing-only page request cannot reconnect', async () => {
  responseMode = 'hang';
  assert.equal(DM_PREVIEW_TIMEOUT_MS, 8000);
  const trace = [];
  assert.equal(await resolveDmPushPreview(payload, undefined, (stage) => trace.push(stage)), '');
  assert(trace.includes('deadline'));
  assert(trace.includes('GetDirectMessages_request'));
  assert.equal(sockets.at(-1).readyState, 3);
  assert.equal(held, false);
  responseMode = 'ok';
  const client = new WsJsonClient(session.serverUrl);
  const count = sockets.length;
  await assert.rejects(client.request('GetDirectMessages', {}, 10, { existingOnly: true }));
  assert.equal(sockets.length, count);
});

test('ten unread messages use one history request and decrypt only the last three', async () => {
  const messages = Array.from({ length: 10 }, (_, index) => {
    const key = messageKey.replace(String(timeMs), String(timeMs - index));
    return { messageKey: key, blobB64: key };
  });
  const calls = [];
  let requests = 0;
  const preview = await fetchDmPreview({
    payload: { ...payload, unreadCount: 10 }, login: toLogin, storagePwd,
    getDirectMessages: async () => { requests++; return { messages }; },
    auth: {
      parseSignedMessageBlob: key => ({ messageKey: key, messageType: 1, fromLogin, toLogin }),
      decryptSignedMessageContent: async ({ parsed }) => {
        calls.push(parsed.messageKey);
        return { text: String(10 - messages.findIndex(row => row.messageKey === parsed.messageKey)) };
      },
    },
  });
  assert.equal(preview, '8\n9\n10');
  assert.equal(requests, 1);
  assert.equal(calls.length, 3);
});

test('a responsive second tab can supply the preview while the first is frozen', async () => {
  pages = [{ focused: true, postMessage() {} },
    { focused: false, postMessage(_, [port]) { port.postMessage({ text }); } }];
  try { assert.equal(await resolveDmPushPreview(payload), text); } finally { pages = []; }
});
