import { getDmPreviewDiagnostics } from '../services/dm-preview-settings.js';
import { formatDateTime, formatTime } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { authService, state } from '../state.js';
import { canInstallPwa, isStandalonePwaMode } from '../services/pwa-install-service.js';

export const pageMeta = { id: 'pwa-diagnostics-view', get title() { return t('screens.pwa_diagnostics_view.text_001'); } };

const LS_SUBSCRIPTION_KEY = 'shine-ui-webpush-subscription-v1';
const LS_SUBSCRIPTION_UPDATED_AT_KEY = 'shine-ui-webpush-subscription-updated-at-v1';
const LS_LAST_TEST_STATUS_KEY = 'shine-ui-last-test-push-status-v1';
const LS_LAST_TEST_AT_KEY = 'shine-ui-last-test-push-at-v1';
const LS_LAST_PUSH_PAYLOAD_KEY = 'shine-ui-last-push-payload-v1';

function vapidBase64ToUint8Array(base64String) {
  const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
  const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
  const rawData = window.atob(base64);
  const outputArray = new Uint8Array(rawData.length);
  for (let i = 0; i < rawData.length; i += 1) {
    outputArray[i] = rawData.charCodeAt(i);
  }
  return outputArray;
}

function formatTs(ts) {
  const num = Number(ts);
  if (!Number.isFinite(num) || num <= 0) return '–';
  try {
    return formatDateTime(new Date(num));
  } catch {
    return String(num);
  }
}

function detectLaunchMode() {
  try {
    if (window.matchMedia?.('(display-mode: standalone)')?.matches || window.navigator?.standalone === true) {
      return 'standalone';
    }
    if (window.matchMedia?.('(display-mode: fullscreen)')?.matches) {
      return 'fullscreen';
    }
    if (window.matchMedia?.('(display-mode: browser)')?.matches) {
      return 'browser';
    }
    return 'unknown';
  } catch {
    return 'unknown';
  }
}

function detectIosSafari() {
  const ua = String(navigator.userAgent || '').toLowerCase();
  const isIos = /iphone|ipad|ipod/.test(ua);
  const isSafari = /safari/.test(ua) && !/crios|fxios|edgios|opr\//.test(ua);
  return isIos && isSafari;
}

function buildInstallState({ launchMode, manifestOk, swRegistered }) {
  if (launchMode === 'standalone' || launchMode === 'fullscreen') return 'installed';
  if (canInstallPwa()) return 'prompt';
  if (!window.isSecureContext || !manifestOk || !swRegistered) return 'unavailable';
  return 'unknown';
}

function installStateText(code) {
  const keys = { installed: 'text_023', prompt: 'text_024', unavailable: 'text_025', unknown: 'text_026' };
  return t(`screens.pwa_diagnostics_view.${keys[code] || 'text_026'}`);
}

// Разрешения браузера и статусы диагностики — коды, а не переводимые подписи.
// Старые сохранённые значения push (русские слова) читаем ради совместимости.
function normalizeTestPushCode(value) {
  const code = String(value || '').trim().toLowerCase();
  if (code === 'отправлен' || code === 'sent') return 'sent';
  if (code === 'доставлен' || code === 'delivered') return 'delivered';
  if (code === 'ошибка' || code === 'error') return 'error';
  return 'never';
}

function testPushText(code) {
  const keys = { sent: 'test_push_sent', delivered: 'test_push_delivered', error: 'test_push_error' };
  return keys[code] ? t(`screens.pwa_diagnostics_view.${keys[code]}`) : t('screens.pwa_diagnostics_view.text_033');
}

function toneFor(code, type = 'binary') {
  if (type === 'permission') return { granted: 'ok', default: 'warn', denied: 'bad' }[code] || 'neutral';
  if (type === 'testPush') return { delivered: 'ok', sent: 'warn', error: 'bad' }[code] || 'neutral';
  if (type === 'install') return { installed: 'ok', prompt: 'ok', unavailable: 'warn', unknown: 'warn' }[code] || 'neutral';
  if (type === 'launchMode') return ['standalone', 'fullscreen', 'browser'].includes(code) ? 'ok' : 'neutral';
  if (['yes', 'found', 'registered', 'supported', 'present'].includes(code)) return 'ok';
  if (['no', 'missing', 'not_registered', 'error', 'unavailable'].includes(code)) return 'bad';
  return 'neutral';
}

function rowEl(label, value, tone) {
  const row = document.createElement('div');
  row.className = 'pwa-diag-row';

  const left = document.createElement('span');
  left.className = 'pwa-diag-key';
  left.textContent = label;

  const right = document.createElement('span');
  right.className = 'pwa-diag-value';
  right.textContent = String(value || '–');

  const indicator = document.createElement('span');
  indicator.className = `pwa-diag-indicator is-${tone || 'neutral'}`;

  row.append(left, right, indicator);
  return row;
}

async function collectDiagnostics() {
  const result = {
    secureContext: window.isSecureContext === true,
    manifestStatus: t('screens.pwa_diagnostics_view.text_027'),
    manifestCode: 'missing',
    manifestUrl: '',
    swStatus: t('screens.pwa_diagnostics_view.text_028'),
    swCode: 'not_registered',
    swError: '',
    launchMode: detectLaunchMode(),
    installAvailability: t('screens.pwa_diagnostics_view.text_029'),
    installCode: 'unknown',
    notificationsApi: t('screens.pwa_diagnostics_view.text_030'),
    notificationsApiCode: 'no',
    pushApi: t('screens.pwa_diagnostics_view.text_031'),
    pushApiCode: 'no',
    notificationPermission: 'default',
    pushSubscription: t('screens.pwa_diagnostics_view.text_032'),
    subscriptionCode: 'no',
    subscriptionEndpoint: '',
    subscriptionUpdatedAtMs: 0,
    lastTestPush: t('screens.pwa_diagnostics_view.text_033'),
    lastTestPushCode: 'never',
    lastTestPushAtMs: 0,
    lastPushPayload: null,
    iosSafariHint: false,
    tech: {},
  };

  result.notificationsApiCode = 'Notification' in window ? 'supported' : 'no';
  result.notificationsApi = 'Notification' in window ? t('screens.pwa_diagnostics_view.text_034') : t('screens.pwa_diagnostics_view.text_035');
  result.pushApiCode = 'PushManager' in window ? 'supported' : 'no';
  result.pushApi = 'PushManager' in window ? t('screens.pwa_diagnostics_view.text_036') : t('screens.pwa_diagnostics_view.text_037');
  if ('Notification' in window) {
    result.notificationPermission = String(Notification.permission || 'default');
  }

  try {
    const linkEl = document.querySelector('link[rel="manifest"]');
    const href = String(linkEl?.getAttribute('href') || '').trim();
    if (href) {
      const url = new URL(href, window.location.href).toString();
      const resp = await fetch(url, { cache: 'no-store' });
      result.manifestCode = resp.ok ? 'found' : 'missing';
      result.manifestStatus = resp.ok ? t('screens.pwa_diagnostics_view.text_038') : t('screens.pwa_diagnostics_view.text_039');
      result.manifestUrl = url;
    } else {
      result.manifestStatus = t('screens.pwa_diagnostics_view.text_048');
    }
  } catch {
    result.manifestStatus = t('screens.pwa_diagnostics_view.text_049');
  }

  let registration = null;
  if ('serviceWorker' in navigator) {
    try {
      registration = await navigator.serviceWorker.getRegistration();
      result.swCode = registration ? 'registered' : 'not_registered';
      result.swStatus = registration ? t('screens.pwa_diagnostics_view.text_040') : t('screens.pwa_diagnostics_view.text_041');
    } catch (error) {
      result.swCode = 'error';
      result.swStatus = t('screens.pwa_diagnostics_view.text_050');
      result.swError = error?.message || 'unknown';
    }
  } else {
    result.swStatus = t('screens.pwa_diagnostics_view.text_051');
  }

  result.installCode = buildInstallState({
    launchMode: result.launchMode,
    manifestOk: result.manifestCode === 'found',
    swRegistered: result.swCode === 'registered',
  });
  result.installAvailability = installStateText(result.installCode);

  if (registration && ('PushManager' in window)) {
    try {
      const subscription = await registration.pushManager.getSubscription();
      if (subscription) {
        result.subscriptionCode = 'present';
        result.pushSubscription = t('screens.pwa_diagnostics_view.text_052');
        result.subscriptionEndpoint = String(subscription.endpoint || '');
      } else {
        result.pushSubscription = t('screens.pwa_diagnostics_view.text_053');
      }
    } catch (error) {
        result.subscriptionCode = 'error';
        result.pushSubscription = t('screens.pwa_diagnostics_view.text_054');
      result.swError = result.swError || (error?.message || 'unknown');
    }
  }

  try {
    const updatedAt = Number(localStorage.getItem(LS_SUBSCRIPTION_UPDATED_AT_KEY) || 0);
    result.subscriptionUpdatedAtMs = Number.isFinite(updatedAt) ? updatedAt : 0;
  } catch {
    result.subscriptionUpdatedAtMs = 0;
  }

  try {
    const st = String(localStorage.getItem(LS_LAST_TEST_STATUS_KEY) || '').trim();
    const at = Number(localStorage.getItem(LS_LAST_TEST_AT_KEY) || 0);
    if (st) {
      result.lastTestPushCode = normalizeTestPushCode(st);
      result.lastTestPush = testPushText(result.lastTestPushCode);
    }
    if (Number.isFinite(at) && at > 0) result.lastTestPushAtMs = at;
  } catch {
    // ignore
  }

  try {
    const raw = localStorage.getItem(LS_LAST_PUSH_PAYLOAD_KEY);
    if (raw) result.lastPushPayload = JSON.parse(raw);
  } catch {
    result.lastPushPayload = null;
  }

  result.iosSafariHint = detectIosSafari() && !isStandalonePwaMode();

  result.tech = {
    secureContext: window.isSecureContext,
    hasServiceWorkerApi: 'serviceWorker' in navigator,
    hasPushManagerApi: 'PushManager' in window,
    hasNotificationsApi: 'Notification' in window,
    notificationPermission: result.notificationPermission,
    launchMode: result.launchMode,
    canInstallPrompt: canInstallPwa(),
    swStatus: result.swStatus,
    swCode: result.swCode,
    swError: result.swError,
    manifestStatus: result.manifestStatus,
    manifestCode: result.manifestCode,
    manifestUrl: result.manifestUrl,
    pushSubscription: result.pushSubscription,
    subscriptionCode: result.subscriptionCode,
    installCode: result.installCode,
    subscriptionEndpoint: result.subscriptionEndpoint,
    subscriptionUpdatedAtMs: result.subscriptionUpdatedAtMs,
    lastTestPush: result.lastTestPush,
    lastTestPushCode: result.lastTestPushCode,
    lastTestPushAtMs: result.lastTestPushAtMs,
    lastPushPayload: result.lastPushPayload,
    dmPreviewLastAttempt: await getDmPreviewDiagnostics(),
  };

  return result;
}

function buildRecommendations(diag) {
  const rows = [];
  if (!diag.secureContext) {
    rows.push(t('screens.pwa_diagnostics_view.text_068'));
  }
  if (diag.manifestCode !== 'found') {
    rows.push(t('screens.pwa_diagnostics_view.text_069'));
  }
  if (diag.swCode !== 'registered') {
    rows.push(t('screens.pwa_diagnostics_view.text_070'));
  }
  if (diag.notificationPermission === 'default') {
    rows.push(t('screens.pwa_diagnostics_view.text_071'));
  } else if (diag.notificationPermission === 'denied') {
    rows.push(t('screens.pwa_diagnostics_view.text_072'));
  }
  if (diag.subscriptionCode !== 'present') {
    rows.push(t('screens.pwa_diagnostics_view.text_073'));
  }
  if (diag.installCode === 'prompt') {
    rows.push(t('screens.pwa_diagnostics_view.text_074'));
  }
  if (diag.iosSafariHint) {
    rows.push(t('screens.pwa_diagnostics_view.text_075'));
  }
  if (!rows.length) {
    rows.push(t('screens.pwa_diagnostics_view.text_076'));
  }
  return rows;
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  chrome?.setTopbar(createTopBar({
      title: t('screens.pwa_diagnostics_view.text_002'),
      back: { label: '←', onClick: () => navigate('developer-settings-view') },
    }));

  const statusCard = document.createElement('div');
  statusCard.className = 'card stack';
  const statusList = document.createElement('div');
  statusList.className = 'stack pwa-diag-list';
  statusCard.append(statusList);

  const actionsCard = document.createElement('div');
  actionsCard.className = 'card stack';
  const actions = document.createElement('div');
  actions.className = 'pwa-diag-actions';
  actions.innerHTML = `
    <button class="text-btn" type="button" id="diag-refresh">${th('screens.pwa_diagnostics_view.text_062')}</button>
    <button class="text-btn" type="button" id="diag-notif">${th('screens.pwa_diagnostics_view.text_063')}</button>
    <button class="text-btn" type="button" id="diag-subscribe">${th('screens.pwa_diagnostics_view.text_064')}</button>
    <button class="text-btn" type="button" id="diag-unsubscribe">${th('screens.pwa_diagnostics_view.text_065')}</button>
    <button class="text-btn" type="button" id="diag-testpush">${th('screens.pwa_diagnostics_view.text_066')}</button>
    <button class="text-btn" type="button" id="diag-toggle-details">${th('screens.pwa_diagnostics_view.text_067')}</button>
  `;
  actionsCard.append(actions);

  const recommendationsCard = document.createElement('div');
  recommendationsCard.className = 'card stack';
  const recommendationsTitle = document.createElement('strong');
  recommendationsTitle.textContent = t('screens.pwa_diagnostics_view.text_003');
  const recommendationsList = document.createElement('div');
  recommendationsList.className = 'stack pwa-diag-recommendations';
  recommendationsCard.append(recommendationsTitle, recommendationsList);

  const detailsCard = document.createElement('div');
  detailsCard.className = 'card stack';
  detailsCard.hidden = true;
  const detailsTitle = document.createElement('strong');
  detailsTitle.textContent = t('screens.pwa_diagnostics_view.text_004');
  const detailsPre = document.createElement('pre');
  detailsPre.className = 'pwa-diag-json';
  detailsCard.append(detailsTitle, detailsPre);

  const info = document.createElement('div');
  info.className = 'meta-muted';

  screen.append(statusCard, actionsCard, recommendationsCard, detailsCard, info);

  let latestDiag = null;
  let lastTestResponse = null;

  const setInfo = (text) => {
    info.textContent = String(text || '');
  };

  const rerender = () => {
    if (!latestDiag) return;
    statusList.innerHTML = '';

    statusList.append(
      rowEl('HTTPS', latestDiag.secureContext ? t('screens.pwa_diagnostics_view.text_042') : t('screens.pwa_diagnostics_view.text_043'), toneFor(latestDiag.secureContext ? 'yes' : 'no')),
      rowEl('Manifest', latestDiag.manifestStatus, toneFor(latestDiag.manifestCode)),
      rowEl('Service Worker', latestDiag.swStatus, toneFor(latestDiag.swCode)),
      rowEl(t('screens.pwa_diagnostics_view.text_006'), latestDiag.launchMode === 'browser' ? t('screens.pwa_diagnostics_view.text_022') : latestDiag.launchMode, toneFor(latestDiag.launchMode, 'launchMode')),
      rowEl(t('screens.pwa_diagnostics_view.text_007'), latestDiag.installAvailability, toneFor(latestDiag.installCode, 'install')),
      rowEl('Notifications API', latestDiag.notificationsApi, toneFor(latestDiag.notificationsApiCode)),
      rowEl('Push API', latestDiag.pushApi, toneFor(latestDiag.pushApiCode)),
      rowEl(t('screens.pwa_diagnostics_view.text_008'), latestDiag.notificationPermission, toneFor(latestDiag.notificationPermission, 'permission')),
      rowEl('Push subscription', latestDiag.pushSubscription, toneFor(latestDiag.subscriptionCode)),
      rowEl(t('screens.pwa_diagnostics_view.text_009'), latestDiag.lastTestPush, toneFor(latestDiag.lastTestPushCode, 'testPush')),
    );

    if (latestDiag.subscriptionEndpoint) {
      statusList.append(rowEl(t('screens.pwa_diagnostics_view.text_010'), latestDiag.subscriptionEndpoint, 'neutral'));
    }
    if (latestDiag.subscriptionUpdatedAtMs) {
      statusList.append(rowEl(t('screens.pwa_diagnostics_view.text_011'), formatTs(latestDiag.subscriptionUpdatedAtMs), 'neutral'));
    }
    if (latestDiag.lastTestPushAtMs) {
      statusList.append(rowEl(t('screens.pwa_diagnostics_view.text_012'), formatTs(latestDiag.lastTestPushAtMs), 'neutral'));
    }

    recommendationsList.innerHTML = '';
    buildRecommendations(latestDiag).forEach((entry) => {
      const p = document.createElement('p');
      p.className = 'meta-muted';
      p.textContent = `• ${entry}`;
      recommendationsList.append(p);
    });

    const details = {
      diagnostics: latestDiag.tech || {},
      lastTestPushResponse: lastTestResponse,
      login: state.session.login || '',
      sessionId: state.session.sessionId || '',
    };
    detailsPre.textContent = JSON.stringify(details, null, 2);
  };

  const reloadStatuses = async () => {
    setInfo(t('screens.pwa_diagnostics_view.text_013'));
    latestDiag = await collectDiagnostics();
    rerender();
    if (latestDiag.swError) {
      setInfo(t('screens.pwa_diagnostics_view.text_055', { value1: latestDiag.swError }));
    } else {
      setInfo(t('screens.pwa_diagnostics_view.text_056', { value1: formatTime(new Date()) }));
    }
  };

  const withButtonBusy = async (btn, fn) => {
    btn.disabled = true;
    try {
      await fn();
    } finally {
      btn.disabled = false;
    }
  };

  actions.querySelector('#diag-refresh').addEventListener('click', async (event) => {
    await withButtonBusy(event.currentTarget, reloadStatuses);
  });

  actions.querySelector('#diag-notif').addEventListener('click', async (event) => {
    await withButtonBusy(event.currentTarget, async () => {
      if (!('Notification' in window)) {
        setInfo(t('screens.pwa_diagnostics_view.text_014'));
        return;
      }
      const permission = await Notification.requestPermission();
      setInfo(t('screens.pwa_diagnostics_view.text_057', { value1: permission }));
      await reloadStatuses();
    });
  });

  actions.querySelector('#diag-subscribe').addEventListener('click', async (event) => {
    await withButtonBusy(event.currentTarget, async () => {
      if (!('serviceWorker' in navigator) || !('PushManager' in window)) {
        setInfo(t('screens.pwa_diagnostics_view.text_015'));
        return;
      }
      const vapidPublicKey = String(window.__SHINE_WEBPUSH_VAPID_PUBLIC_KEY__ || '').trim();
      if (!vapidPublicKey) {
        setInfo(t('screens.pwa_diagnostics_view.text_016'));
        return;
      }

      const registration = await navigator.serviceWorker.register('./firebase-messaging-sw.js', { type: 'module', updateViaCache: 'none' });
      let permission = String(Notification.permission || 'default');
      if (permission !== 'granted') {
        permission = await Notification.requestPermission();
      }
      if (permission !== 'granted') {
        setInfo(t('screens.pwa_diagnostics_view.text_058', { value1: permission }));
        await reloadStatuses();
        return;
      }

      let sub = await registration.pushManager.getSubscription();
      if (!sub) {
        sub = await registration.pushManager.subscribe({
          userVisibleOnly: true,
          applicationServerKey: vapidBase64ToUint8Array(vapidPublicKey),
        });
      }
      const json = sub.toJSON();
      await authService.upsertPushToken({
        endpoint: json.endpoint || '',
        p256dhKey: json.keys?.p256dh || '',
        authKey: json.keys?.auth || '',
        platform: 'web',
        userAgent: navigator.userAgent || '',
      });
      const now = Date.now();
      try {
        localStorage.setItem(LS_SUBSCRIPTION_KEY, JSON.stringify(sub));
        localStorage.setItem(LS_SUBSCRIPTION_UPDATED_AT_KEY, String(now));
      } catch {
        // ignore local storage errors
      }
      setInfo(t('screens.pwa_diagnostics_view.text_017'));
      await reloadStatuses();
    });
  });

  actions.querySelector('#diag-unsubscribe').addEventListener('click', async (event) => {
    await withButtonBusy(event.currentTarget, async () => {
      if (!('serviceWorker' in navigator)) {
        setInfo(t('screens.pwa_diagnostics_view.text_018'));
        return;
      }
      const registration = await navigator.serviceWorker.getRegistration();
      if (!registration || !registration.pushManager) {
        setInfo(t('screens.pwa_diagnostics_view.text_019'));
        await reloadStatuses();
        return;
      }
      const sub = await registration.pushManager.getSubscription();
      if (!sub) {
        setInfo(t('screens.pwa_diagnostics_view.text_020'));
        await reloadStatuses();
        return;
      }
      await sub.unsubscribe();
      try {
        localStorage.removeItem(LS_SUBSCRIPTION_KEY);
        localStorage.setItem(LS_SUBSCRIPTION_UPDATED_AT_KEY, String(Date.now()));
      } catch {
        // ignore
      }
      setInfo(t('screens.pwa_diagnostics_view.text_021'));
      await reloadStatuses();
    });
  });

  actions.querySelector('#diag-testpush').addEventListener('click', async (event) => {
    await withButtonBusy(event.currentTarget, async () => {
      try {
        localStorage.setItem(LS_LAST_TEST_STATUS_KEY, 'sent');
        localStorage.setItem(LS_LAST_TEST_AT_KEY, String(Date.now()));
      } catch {
        // ignore
      }
      const resp = await authService.sendTestWebPush({
        login: state.session.login || '',
        title: t('screens.pwa_diagnostics_view.text_005'),
        text: t('screens.pwa_diagnostics_view.text_059', { value1: state.session.login || 'unknown' }),
      });
      lastTestResponse = resp;
      setInfo(t('screens.pwa_diagnostics_view.text_060', { value1: Number(resp?.delivered || 0) }));
      await reloadStatuses();
    }).catch(async (error) => {
      try {
        localStorage.setItem(LS_LAST_TEST_STATUS_KEY, 'error');
        localStorage.setItem(LS_LAST_TEST_AT_KEY, String(Date.now()));
      } catch {
        // ignore
      }
      setInfo(t('screens.pwa_diagnostics_view.text_061', { value1: error?.message || 'unknown' }));
      await reloadStatuses();
    });
  });

  actions.querySelector('#diag-toggle-details').addEventListener('click', (event) => {
    detailsCard.hidden = !detailsCard.hidden;
    event.currentTarget.textContent = detailsCard.hidden ? t('screens.pwa_diagnostics_view.text_046') : t('screens.pwa_diagnostics_view.text_047');
  });

  const onPushDiagUpdate = async () => {
    await reloadStatuses();
  };
  window.addEventListener('shine-push-diagnostics-update', onPushDiagUpdate);

  void reloadStatuses();

  screen.cleanup = () => {
    window.removeEventListener('shine-push-diagnostics-update', onPushDiagUpdate);
  };

  return screen;
}
