import { saveShare } from './js/services/share-inbox.js';
import { resolveDmPushPreview } from './js/services/dm-preview-worker.js';
import { isDmPreviewHidden, saveDmPreviewDiagnostics, getDmPreviewSession } from './js/services/dm-preview-settings.js';

const SHINE_SHELL_BUILD = 'source';
const SHINE_SHELL_PREFIX = 'shine-app-shell-';
const SHINE_SHELL_CACHE = SHINE_SHELL_PREFIX + SHINE_SHELL_BUILD;
const SHINE_READY_KEY = '/__shine/offline-ready';

async function cacheShell() {
  const manifestResponse = await fetch('/offline-assets.json', { cache: 'no-store' });
  if (!manifestResponse.ok) throw new Error('OFFLINE_MANIFEST_UNAVAILABLE');
  const manifest = await manifestResponse.json();
  if (!Array.isArray(manifest.assets) || manifest.version !== SHINE_SHELL_BUILD) throw new Error('OFFLINE_MANIFEST_VERSION');
  const cache = await caches.open(SHINE_SHELL_CACHE);
  const shell = await fetch('/', { cache: 'no-store' });
  if (!shell.ok || !shell.headers.get('content-type')?.includes('text/html')) throw new Error('OFFLINE_SHELL_UNAVAILABLE');
  const html = await shell.clone().text();
  if (!html.includes(`window.__SHINE_BUILD_HASH__ = '${SHINE_SHELL_BUILD}'`)) throw new Error('OFFLINE_SHELL_VERSION');
  await cache.put('/', shell);
  await cache.put('/offline-assets.json', new Response(JSON.stringify(manifest), { headers: { 'Content-Type': 'application/json' } }));
  // Готовим полный комплект в install: это работает даже если app.js не успел
  // запуститься на открытой странице. Маркер ставится лишь после всех файлов.
  for (let index = 0; index < manifest.assets.length; index += 8) {
    await Promise.all(manifest.assets.slice(index, index + 8).map(async path => {
      const saved = await cache.match(path);
      if (saved && !saved.headers.get('content-type')?.includes('text/html')) return;
      const url = new URL(path, self.location.origin);
      if (url.origin !== self.location.origin) throw new Error('OFFLINE_ASSET_ORIGIN');
      const response = await fetch(url, { cache: 'no-store' });
      if (!response.ok || response.type !== 'basic' || response.headers.get('content-type')?.includes('text/html')) throw new Error(`OFFLINE_ASSET_FAILED:${path}`);
      await cache.put(path, response);
    }));
  }
  await cache.put(SHINE_READY_KEY, new Response(SHINE_SHELL_BUILD));
}

let preparation;
function prepareShell() {
  if (!preparation) preparation = cacheShell().finally(() => { preparation = null; });
  return preparation;
}

self.addEventListener('install', event => {
  event.waitUntil(prepareShell().then(() => self.skipWaiting()));
});

self.addEventListener('activate', event => {
  event.waitUntil((async () => {
    const old = (await caches.keys()).filter(name => name.startsWith(SHINE_SHELL_PREFIX) && name !== SHINE_SHELL_CACHE);
    // Предыдущая версия нужна вкладкам, которые ещё используют её URL ресурсов.
    await Promise.all(old.slice(0, -1).map(name => caches.delete(name)));
    await self.clients.claim();
  })());
});

// При пропавшей связи TCP может зависнуть ещё до загрузки index.html.
async function fetchForLaunch(request) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 3000);
  try {
    return await fetch(request, { cache: 'no-store', signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}

let sourceServerAvailable = false;
self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;
  // Принудительное чтение никогда не должно подменяться оболочкой приложения.
  const publicPath = url.pathname.startsWith('/SHiNE/');
  if (publicPath && url.searchParams.get('html') === '1') return;
  const isNavigation = event.request.mode === 'navigate';
  const isSpaPath = url.pathname === '/' || url.pathname === '/index.html'
    || /^\/(?:start|entry-settings|register|topup|devnet-topup|login|profile|profiles|messages|contacts|search|chat|channels|channel|thread|network|notifications|settings|wallet|quene|devices|remote-addblock-session|SHiNE|user)(?:\/|$)/.test(url.pathname);
  const isAsset = /^(?:\/app\/|\/js\/|\/styles\/|\/img\/|\/assets\/|\/manifest\.webmanifest$)/.test(url.pathname);
  if (!isAsset && !(isNavigation && isSpaPath)) return;
  event.respondWith((async () => {
    const active = await caches.open(SHINE_SHELL_CACHE);
    if (isNavigation) {
      try {
        const fresh = await fetchForLaunch(event.request);
        if (publicPath) { sourceServerAvailable = true; return fresh; }
        if (fresh.ok && fresh.headers.get('content-type')?.includes('text/html')) {
          sourceServerAvailable = true;
          return fresh;
        }
      } catch { /* offline: use the last complete shell */ }
      sourceServerAvailable = false;
      const shell = await active.match('/');
      if (shell && await active.match(SHINE_READY_KEY)) return shell;
      return new Response('<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>SHiNE</title><p>Для первого автономного запуска откройте SHiNE с подключением к интернету и дождитесь завершения загрузки приложения.</p><p>To finish offline setup, open SHiNE with an internet connection and wait for the app download to complete.</p>', { status: 503, headers: { 'Content-Type': 'text/html; charset=utf-8' } });
    }
    // В исходниках нет уникальной версии на каждую правку.
    if (SHINE_SHELL_BUILD === 'source' && sourceServerAvailable && self.navigator.onLine) {
      try {
        const fresh = await fetchForLaunch(event.request);
        if (fresh.ok && !fresh.headers.get('content-type')?.includes('text/html')) return fresh;
      } catch { /* use the installed source snapshot */ }
    }
    const saved = await active.match(event.request, { ignoreSearch: SHINE_SHELL_BUILD === 'source' });
    if (saved) return saved;
    for (const name of (await caches.keys()).filter(key => key.startsWith(SHINE_SHELL_PREFIX))) {
      const older = await (await caches.open(name)).match(event.request);
      if (older) return older;
    }
    return fetch(event.request);
  })());
});
self.__shineStoppedCalls = self.__shineStoppedCalls || new Map();
self.__shineDmPushQueues = self.__shineDmPushQueues || new Map();

// A manifest share POST is consumed locally; never fall back to uploading it.
self.addEventListener('fetch', event => {
  const url = new URL(event.request.url);
  if (event.request.method !== 'POST' || url.origin !== new URL(self.registration.scope).origin || url.pathname !== '/share-target') return;
  event.respondWith((async () => {
    try {
      const id = await saveShare(await event.request.formData());
      return Response.redirect(new URL(`/contacts?shine-share=${encodeURIComponent(id)}`, url.origin).href, 303);
    } catch (error) {
      const code = ['empty', 'limit'].includes(error?.message) ? error.message : 'storage';
      return Response.redirect(new URL(`/contacts?shine-share-error=${code}`, url.origin).href, 303);
    }
  })());
});

self.addEventListener('message', (event) => {
  const data = event?.data || {};
  if (data.type === 'SKIP_WAITING') {
    self.skipWaiting();
  } else if (data.type === 'SHINE_OFFLINE_STATUS') {
    event.waitUntil((async () => {
      const cache = await caches.open(SHINE_SHELL_CACHE);
      if (data.build === SHINE_SHELL_BUILD && !await cache.match(SHINE_READY_KEY)) {
        await prepareShell().catch(() => {});
      }
      event.ports?.[0]?.postMessage({ build: SHINE_SHELL_BUILD,
        ready: Boolean(await cache.match(SHINE_READY_KEY)) });
    })());
  } else if (data.type === 'SHINE_DM_READ') {
    event.waitUntil(clearDirectMessageNotification(data.toLogin, data.fromLogin, data.latestSeenVersionMs));
  }
});

async function broadcastToClients(payload) {
  const clients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
  clients.forEach((client) => {
    client.postMessage({
      type: 'SHINE_WEB_PUSH_EVENT',
      payload,
    });
  });
}

async function broadcastCallActionToClients(action, payload) {
  const clients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
  clients.forEach((client) => {
    client.postMessage({
      type: 'SHINE_CALL_PUSH_ACTION',
      action,
      payload,
    });
  });
}

function rememberStoppedCall(callId, sentAtMs = 0) {
  if (!callId) return;
  const now = Date.now();
  const markAtMs = Number.isFinite(Number(sentAtMs)) ? Number(sentAtMs) : now;
  self.__shineStoppedCalls.set(callId, Math.max(now, markAtMs));
  const cutoff = now - 10 * 60 * 1000;
  for (const [id, ts] of self.__shineStoppedCalls.entries()) {
    if (Number(ts || 0) < cutoff) self.__shineStoppedCalls.delete(id);
  }
}

function isCallStopped(callId, sentAtMs = 0) {
  if (!callId) return false;
  const stoppedAt = Number(self.__shineStoppedCalls.get(callId) || 0);
  if (!stoppedAt) return false;
  const incomingAt = Number.isFinite(Number(sentAtMs)) ? Number(sentAtMs) : 0;
  return incomingAt <= 0 || incomingAt <= stoppedAt;
}

async function closeCallNotification(callId) {
  if (!callId) return;
  const list = await self.registration.getNotifications({ tag: callId });
  list.forEach((n) => {
    try { n.close(); } catch {}
  });
}

function decodePushJson(rawText) {
  try {
    if (!rawText) return {};
    return JSON.parse(rawText);
  } catch {
    return {};
  }
}

function encodeCallPushPayloadForUrl(payload) {
  try {
    return encodeURIComponent(JSON.stringify(payload || {}));
  } catch {
    return '';
  }
}

// Чаты «без звука» (пишет приложение, см. js/services/dm-chat-prefs.js):
// { владелец: { собеседник: срок в мс, 0 – навсегда } }; прежний формат – { владелец: [собеседники] }.
async function isMutedDirectMessage(toLogin, fromLogin) {
  try {
    const owner = String(toLogin || '').trim().toLowerCase();
    const peer = String(fromLogin || '').trim().toLowerCase();
    if (!peer) return false;
    const cache = await caches.open('shine-dm-prefs');
    const response = await cache.match('/__shine/dm-muted.json');
    if (!response) return false;
    const muted = await response.json();
    // Сервер сейчас не кладёт в push получателя: тогда смотрим списки всех аккаунтов этого устройства.
    const lists = owner ? [muted?.[owner]] : Object.values(muted || {});
    const now = Date.now();
    return lists.some((list) => {
      if (Array.isArray(list)) return list.includes(peer);
      if (!list || typeof list !== 'object' || !Object.prototype.hasOwnProperty.call(list, peer)) return false;
      const until = Number(list[peer] || 0);
      return !until || until > now;
    });
  } catch {
    return false;
  }
}

// Идентификатор совпадает с UI, включая профиль получателя.
function dmNotificationTag(toLogin, fromLogin) {
  return `shine-dm:${encodeURIComponent(String(toLogin || '').trim().toLowerCase())}:${encodeURIComponent(String(fromLogin || '').trim().toLowerCase())}`;
}

function dmUnreadLabel(count) {
  const n = Math.max(1, Math.trunc(Number(count) || 1));
  const lastTwo = n % 100;
  const last = n % 10;
  if (!(lastTwo >= 11 && lastTwo <= 14) && last === 1) return `${n} непрочитанное сообщение`;
  if (!(lastTwo >= 11 && lastTwo <= 14) && last >= 2 && last <= 4) return `${n} непрочитанных сообщения`;
  return `${n} непрочитанных сообщений`;
}

function queueDmAction(tag, task) {
  const preceding = self.__shineDmPushQueues.get(tag) || Promise.resolve();
  const next = preceding.catch(() => {}).then(task);
  self.__shineDmPushQueues.set(tag, next);
  void next.finally(() => {
    if (self.__shineDmPushQueues.get(tag) === next) self.__shineDmPushQueues.delete(tag);
  }).catch(() => {});
  return next;
}

const DM_PUSH_CACHE = 'shine-dm-notification-state-v1';

async function getDmPushState(tag) {
  try {
    const cache = await caches.open(DM_PUSH_CACHE);
    const key = new URL(`./__shine/dm-push-state?tag=${encodeURIComponent(tag)}`, self.registration.scope).toString();
    const response = await cache.match(key);
    const state = response ? await response.json() : {};
    return { cache, key, state };
  } catch {
    // При запрете Cache Storage не теряем само уведомление.
    return { cache: null, key: null, state: {} };
  }
}

async function saveDmPushState(cache, key, state) {
  if (!cache || !key) return;
  try {
    await cache.put(key, new Response(JSON.stringify(state), {
      headers: { 'Content-Type': 'application/json' },
    }));
  } catch {
    // Best effort: уведомление уже показано, отказ кэша не должен ломать push.
  }
}

async function clearDirectMessageNotification(toLogin, fromLogin, latestSeenVersionMs = 0) {
  if (!toLogin || !fromLogin) return;
  const tag = dmNotificationTag(toLogin, fromLogin);
  await queueDmAction(tag, async () => {
    const { cache, key, state } = await getDmPushState(tag);
    state.lastReadVersionMs = Math.max(
      Number(state.lastReadVersionMs || 0), Number(state.versionMs || 0), Number(latestSeenVersionMs || 0),
    );
    state.unreadCount = 0;
    await saveDmPushState(cache, key, state);
    const shown = await self.registration.getNotifications({ tag });
    shown.forEach((notification) => notification.close());
  });
}

async function showDirectMessageNotification(json, { livePreview = null, onRealtimeEvent = () => {} } = {}) {
  const toLogin = String(json.toLogin || '').trim();
  const fromLogin = String(json.fromLogin || '').trim();
  if (!fromLogin) return;
  const silent = await isMutedDirectMessage(toLogin, fromLogin);
  const tag = dmNotificationTag(toLogin, fromLogin);
  const initial = await queueDmAction(tag, async () => {
    const { cache, key, state } = await getDmPushState(tag);
    const messageKey = String(json.messageKey || '').trim();
    const version = Math.max(0, Number(json.notificationVersionMs || 0));
    // Уведомление могло быть создано клиентом по живому WS, а не этим Service Worker.
    const shown = await self.registration.getNotifications({ tag });
    const visible = shown.reduce((latest, row) => Number(row.data?.notificationVersionMs || 0) >= Number(latest?.data?.notificationVersionMs || 0)
      ? row : latest, null);
    const visibleVersion = Number(visible?.data?.notificationVersionMs || 0);
    if (visibleVersion > Number(state.versionMs || 0)) {
      state.versionMs = visibleVersion;
      state.unreadCount = Number(visible?.data?.unreadCount || state.unreadCount || 0);
    }
    const previouslySeen = Array.isArray(state.seenMessageKeys) ? state.seenMessageKeys : [];
    if (messageKey && previouslySeen.includes(messageKey)) return;
    // Запоздавший push после прочтения не должен заново открывать уже закрытое уведомление.
    if (version && Number(state.lastReadVersionMs || 0) >= version) return;
    const remoteCount = Number(json.unreadCount);
    const validCount = Number.isInteger(remoteCount) && remoteCount >= 0;
    const latestVersion = Number(state.versionMs || 0);
    let count = validCount ? remoteCount : Math.max(1, Number(state.unreadCount || 0) + 1);
    if (count <= 0) return;
    // Ранние пуши иногда доставляются позже новых: число на карточке не должно уменьшаться.
    if (!version && Number(state.unreadCount || 0) > count) count = Number(state.unreadCount);
    // Never let an older push overwrite a more recent visible notification.
    if (version && latestVersion > version) return;
    if (messageKey && visible?.data?.messageKey === messageKey) {
      // A WS placeholder can arrive before push. Complete it without another alert.
      if (!visible.data.previewPending) return;
      return { title: visible.title, data: visible.data };
    }
    const title = `Сообщение от ${fromLogin}`;
    const data = {
      kind: 'new_message', fromLogin, toLogin, messageKey,
      unreadCount: count, notificationVersionMs: version,
      previewPending: Boolean(messageKey),
    };
    await self.registration.showNotification(title, {
      body: dmUnreadLabel(count), tag, renotify: !silent, silent, data,
    });
    state.unreadCount = count;
    state.versionMs = Math.max(latestVersion, version);
    state.seenMessageKeys = messageKey
      ? [...previouslySeen, messageKey].slice(-64)
      : previouslySeen;
    await saveDmPushState(cache, key, state);
    return { title, data };
  });
  if (!initial?.data.previewPending) return;

  // Do not hold the per-chat notification queue while doing network/crypto.
  // Read events and later pushes must be able to close/replace the card immediately.
  const startedAtMs = Date.now();
  const steps = [];
  const trace = (stage, status) => {
    if (steps.length < 40) steps.push({ stage, elapsedMs: Date.now() - startedAtMs,
      ...(Number.isInteger(status) ? { status } : {}) });
  };
  trace('notification_shown');
  try {
    if (await isDmPreviewHidden()) { trace('disabled'); return; }
    const session = await getDmPreviewSession();
    let preview = await (livePreview || resolveDmPushPreview(json, onRealtimeEvent, trace));
    if (!preview && !livePreview && steps.some(step =>
      ['session_lock_busy', 'window_no_preview', 'window_timeout', 'ws_error', 'deadline', 'message_missing'].includes(step.stage))) {
      await new Promise(resolve => setTimeout(resolve, 750));
      const rows = await self.registration.getNotifications({ tag });
      if (!rows.some(row => row.data?.previewPending && row.data.messageKey === initial.data.messageKey)
          || (await getDmPreviewSession())?.sessionId !== session?.sessionId || await isDmPreviewHidden()) return;
      trace('retry');
      preview = await resolveDmPushPreview(json, onRealtimeEvent, trace);
    }
    if (!preview) return;
    await queueDmAction(tag, async () => {
      if (await isDmPreviewHidden()) {
        trace('disabled_before_update'); return;
      }
      const current = await getDmPreviewSession();
      if (!session || current?.sessionId !== session.sessionId || current?.login !== session.login
          || current?.serverUrl !== session.serverUrl) { trace('session_changed'); return; }
      const { state } = await getDmPushState(tag);
      const { messageKey, notificationVersionMs: version } = initial.data;
      if ((version && Number(state.lastReadVersionMs || 0) >= version)
          || (version && Number(state.versionMs || 0) > version)) { trace('obsolete'); return; }
      const shown = await self.registration.getNotifications({ tag });
      if (!shown.some(row => row.data?.previewPending === true && row.data.messageKey === messageKey
          && Number(row.data.notificationVersionMs || 0) === version)) { trace('dismissed_or_replaced'); return; }
      await self.registration.showNotification(initial.data.unreadCount > 1
        ? initial.title + ' · ' + initial.data.unreadCount : initial.title, {
        body: preview, tag, renotify: false, silent: true,
        data: { ...initial.data, previewPending: false },
      });
      trace('notification_updated');
    });
  } catch { trace('preview_error'); }
  finally { await saveDmPreviewDiagnostics({ startedAtMs, steps }).catch(() => {}); }
}

function handlePushEvent(event) {
  let body = '';
  let rawText = '';
  let kind = '';
  let fromLogin = '';
  let title = '';
  try {
    if (event.data) {
      const text = event.data.text();
      rawText = text || '';
      const json = decodePushJson(rawText);
      kind = String(json.kind || '');
      title = String(json.title || '');
      body = String(json.text || '');
      fromLogin = String(json.fromLogin || '');
      if (!kind && rawText) {
        body = rawText || '';
      }
    }
  } catch {
    // ignore
  }

  const json = decodePushJson(rawText);
  // DM обрабатывается отдельно от звонков: персональный tag, серверный unreadCount и защита от повтора.
  if (kind === 'new_message') {
    event.waitUntil(Promise.all([
      (async () => {
        const live = [];
        await showDirectMessageNotification(json, { onRealtimeEvent: (item, preview) => {
          // Start delivery immediately: a call may expire during the 8s preview.
          // Never recursively open a second connection for these WS events.
          if (item.kind === 'new_message') live.push(showDirectMessageNotification(item, { livePreview: preview || Promise.resolve('') }).catch(() => {}));
          else {
            const pending = [];
            handlePushEvent({ data: { text: () => JSON.stringify(item) }, waitUntil: p => pending.push(p) });
            live.push(Promise.allSettled(pending));
          }
        } });
        await Promise.allSettled(live);
      })(),
      broadcastToClients({ ...json, receivedAt: Date.now() }),
    ]));
    return;
  }
  const callId = String(json.callId || '').trim();
  const fromSessionId = String(json.fromSessionId || '').trim();
  const targetSessionId = String(json.targetSessionId || '').trim();
  const toLogin = String(json.toLogin || '').trim();
  const reason = String(json.reason || '').trim();
  const sentAtMs = Number(json.sentAtMs || 0);
  const expiresAtMs = Number(json.expiresAtMs || 0);
  const nowMs = Date.now();

  if (kind === 'stop_call' && callId) {
    rememberStoppedCall(callId, sentAtMs || nowMs);
  }

  const isExpiredIncomingCall = kind === 'incoming_call'
    && Number.isFinite(expiresAtMs)
    && expiresAtMs > 0
    && nowMs > expiresAtMs;
  const isIncomingCallAlreadyStopped = kind === 'incoming_call' && callId && isCallStopped(callId, sentAtMs || nowMs);

  const shouldNotify = (
    kind === 'test_push'
    || (kind === 'incoming_call' && !isExpiredIncomingCall && !isIncomingCallAlreadyStopped)
    || (!kind && body)
  );
  const notificationTitle = kind === 'test_push'
    ? (title || 'SHiNE: тестовый push')
    : (kind === 'incoming_call'
      ? 'SHiNE: входящий звонок'
      : 'SHiNE: входящее сообщение');

  const notifyPromise = shouldNotify
    ? self.registration.showNotification(notificationTitle, {
      body: body || (fromLogin ? `Новое сообщение от ${fromLogin}` : 'Новое сообщение'),
      tag: callId || (kind === 'test_push' ? 'shine-test-push' : 'shine-direct-message'),
      renotify: true,
      requireInteraction: kind === 'incoming_call',
      data: {
        kind,
        callId,
        fromLogin,
        fromSessionId,
        targetSessionId,
        toLogin,
        sentAtMs,
        expiresAtMs,
        reason,
      },
      actions: kind === 'incoming_call'
        ? [
          { action: 'accept', title: 'Ответить' },
          { action: 'decline', title: 'Сбросить' },
        ]
        : [],
    })
    : Promise.resolve();

  const closeOnStopPromise = kind === 'stop_call' && callId
    ? closeCallNotification(callId)
    : Promise.resolve();

  event.waitUntil(Promise.all([
    notifyPromise,
    closeOnStopPromise,
    broadcastToClients({
      kind,
      body,
      fromLogin,
      fromSessionId,
      targetSessionId,
      toLogin,
      callId,
      sentAtMs,
      expiresAtMs,
      reason,
      stale: isExpiredIncomingCall || isIncomingCallAlreadyStopped,
      rawText,
      receivedAt: nowMs,
    }),
  ]));
}
self.addEventListener('push', handlePushEvent);

self.addEventListener('notificationclick', (event) => {
  event.notification?.close();
  const action = String(event?.action || '').trim().toLowerCase();
  const data = event?.notification?.data || {};
  const payload = {
    kind: String(data.kind || '').trim(),
    callId: String(data.callId || '').trim(),
    fromLogin: String(data.fromLogin || '').trim(),
    fromSessionId: String(data.fromSessionId || '').trim(),
    targetSessionId: String(data.targetSessionId || '').trim(),
    toLogin: String(data.toLogin || '').trim(),
    sentAtMs: Number(data.sentAtMs || 0),
    expiresAtMs: Number(data.expiresAtMs || 0),
    reason: String(data.reason || '').trim(),
  };

  event.waitUntil((async () => {
    if ((action === 'accept' || action === 'decline') && payload.callId) {
      await broadcastCallActionToClients(action, payload);
    }

    const allClients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    const existing = allClients[0] || null;

    const openUrlBase = './index.html';
    const encodedPayload = encodeCallPushPayloadForUrl(payload);
    const openUrl = (action === 'accept' || action === 'decline')
      ? `${openUrlBase}?callPushAction=${encodeURIComponent(action)}&callPushPayload=${encodedPayload}`
      : `${openUrlBase}?pushOpenPayload=${encodedPayload}`;

    if (existing) {
      try {
        if (action === 'accept' || action === 'decline') {
          existing.postMessage({
            type: 'SHINE_CALL_PUSH_ACTION',
            action,
            payload,
          });
        } else {
          existing.postMessage({
            type: 'SHINE_NOTIFICATION_CLICK',
            payload,
          });
        }
      } catch {}
      await existing.focus();
      return;
    }

    await self.clients.openWindow(openUrl);
  })());
});
