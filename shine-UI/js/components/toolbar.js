import { t } from '../i18n/index.js';
import { resolveToolbarActive } from '../router.js';
import { state, authService } from '../state.js';
import { openAuthRequiredModal } from '../services/auth-required-modal.js';
import { SHINE_CONNECTIONS_LOGO_SRC } from './shine-logo.js';

const TOOLBAR_ICONS = {
  'messages-list': '<g transform="translate(12 12) scale(.88) translate(-11.5 -13)"><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5H4l-2 2v-9.5A8.5 8.5 0 0 1 10.5 4H13a8 8 0 0 1 8 7.5Z"/><circle cx="8" cy="12" r="1.05" class="toolbar-svg-dot"/><circle cx="11.7" cy="12" r="1.05" class="toolbar-svg-dot"/><circle cx="15.4" cy="12" r="1.05" class="toolbar-svg-dot"/></g>',
  'channels-list': '<rect x="4" y="3" width="16" height="18" rx="3"/><path d="M8 8h8M8 12h8M8 16h5"/>',
  'notifications-view': '<path d="M6.2 16.8V11a5.8 5.8 0 0 1 11.6 0v5.8l1.7 1.7h-15Z"/><path d="M10.2 21a2 2 0 0 0 3.6 0"/>',
  'profile-view': '<circle cx="12" cy="6.8" r="3.6"/><path d="M4.4 21v-2.1a5.6 5.6 0 0 1 5.6-5.6h4a5.6 5.6 0 0 1 5.6 5.6V21Z"/>',
};

const ITEMS = [
  { pageId: 'messages-list', get label() { return t('screens.toolbar.text_001'); } },
  { pageId: 'channels-list', get label() { return t('screens.toolbar.text_002'); } },
  { pageId: 'network-view', get label() { return t('screens.toolbar.text_003'); }, mandala: true },
  { pageId: 'notifications-view', get label() { return t('screens.toolbar.text_004'); } },
  { pageId: 'profile-view', get label() { return t('screens.toolbar.text_005'); } },
];

function iconHtml(item, extra = '') {
  const glyph = item.mandala
    ? `<img class="toolbar-mandala" src="${SHINE_CONNECTIONS_LOGO_SRC}" alt="" aria-hidden="true" />`
    : `<svg class="toolbar-svg" viewBox="0 0 24 24" aria-hidden="true">${TOOLBAR_ICONS[item.pageId]}</svg>`;
  return `<span class="toolbar-icon${item.mandala ? ' toolbar-icon--mandala' : ''}">${glyph}${extra}</span>`;
}

function normalizeCounters(payload = {}) {
  const notifications = payload?.notifications || {};
  const notificationTotal = Math.max(0, Number(payload?.notificationsUnreadCount ?? (
    Number(notifications.replies || 0) + Number(notifications.connections || 0) + Number(notifications.events || 0)
  )) || 0);
  return {
    dmUnreadCount: Math.max(0, Number(payload?.dmUnreadCount || 0) || 0),
    channelsUnreadCount: Math.max(0, Number(payload?.channelsUnreadCount || 0) || 0),
    notificationsUnreadCount: notificationTotal,
    notifications: {
      replies: Math.max(0, Number(notifications.replies ?? payload?.notificationRepliesUnreadCount ?? 0) || 0),
      connections: Math.max(0, Number(notifications.connections ?? payload?.notificationConnectionsUnreadCount ?? 0) || 0),
      events: Math.max(0, Number(notifications.events ?? payload?.notificationEventsUnreadCount ?? 0) || 0),
    },
  };
}

function setCounterState(payload = {}) {
  state.userCounters = normalizeCounters(payload);
  state.notificationUnreadTotal = state.userCounters.notificationsUnreadCount;
}

function renderBadge(btn, count, ariaLabel, extraClass = '') {
  if (!btn) return;
  let badge = btn.querySelector('.toolbar-unread-badge');
  if (count <= 0) { badge?.remove(); return; }
  if (!badge) {
    badge = document.createElement('span');
    badge.className = `toolbar-unread-badge${extraClass ? ` ${extraClass}` : ''}`;
    (btn.querySelector('.toolbar-icon') || btn).append(badge);
  }
  badge.textContent = count > 99 ? '99+' : String(count);
  badge.setAttribute('aria-label', `${ariaLabel}: ${count}`);
}

function applyCountersToMountedToolbars() {
  const c = normalizeCounters(state.userCounters);
  document.querySelectorAll('.toolbar').forEach((toolbar) => {
    renderBadge(toolbar.querySelector('[data-toolbar-page="messages-list"]'), c.dmUnreadCount, t('screens.toolbar.text_009'));
    renderBadge(toolbar.querySelector('[data-toolbar-page="channels-list"]'), c.channelsUnreadCount, t('screens.toolbar.text_010'));
    renderBadge(toolbar.querySelector('[data-toolbar-page="notifications-view"]'), c.notificationsUnreadCount, t('screens.toolbar.text_011'), 'notification-toolbar-badge');
  });
}

if (typeof window !== 'undefined') window.addEventListener('shine:server-environment', () => {
  document.querySelectorAll('.toolbar-test-indicator').forEach(el => { el.hidden = state.serverEnvironment?.testMode !== true; });
});
let countersPushBound = false;
function ensureCountersPushBound() {
  if (countersPushBound) return;
  countersPushBound = true;
  authService.onEvent('UserCountersChanged', (event) => {
    setCounterState(event?.payload || {});
    applyCountersToMountedToolbars();
  });
}

async function refreshUserCounters() {
  if (!state.session.isAuthorized) return;
  try {
    setCounterState(await authService.getUserCounters());
    applyCountersToMountedToolbars();
  } catch {
    // Keep the last known counters; realtime push or the next refresh can recover.
  }
}

function navigateWithGuestRules(pageId, navigate) {
  if (state.session.isAuthorized) {
    navigate(pageId);
    return;
  }
  if (pageId === 'messages-list') {
    openAuthRequiredModal({
      title: t('screens.toolbar.text_006'),
      text: t('screens.toolbar.text_015'),
    });
    return;
  }
  if (pageId === 'profile-view') {
    openAuthRequiredModal({
      title: t('screens.toolbar.text_007'),
      text: t('screens.toolbar.text_016'),
    });
    return;
  }
  if (pageId === 'notifications-view') {
    openAuthRequiredModal({
      title: t('screens.toolbar.text_008'),
      text: t('screens.toolbar.text_017'),
    });
    return;
  }
  navigate(pageId);
}

export function renderToolbar(currentPageId, navigate) {
  const root = document.createElement('nav');
  root.className = 'toolbar';
  const active = resolveToolbarActive(currentPageId);
  ensureCountersPushBound();
  const counters = normalizeCounters(state.userCounters);

  ITEMS.forEach((item) => {
    const btn = document.createElement('button');
    const isProfile = item.pageId === 'profile-view';
    const isMessages = item.pageId === 'messages-list';
    const isNetwork = item.pageId === 'network-view';
    const isNotifications = item.pageId === 'notifications-view';
    btn.type = 'button';
    if (item.pageId === active) btn.setAttribute('aria-current', 'page');
    btn.dataset.toolbarPage = item.pageId;
    btn.className = `toolbar-btn${item.pageId === active ? ' active' : ''}${isProfile ? ' toolbar-btn-profile' : ''}${isMessages ? ' toolbar-btn-messages' : ''}${isNetwork ? ' toolbar-btn-network' : ''}${item.hero ? ' toolbar-btn-hero' : ''}`;
    if (isProfile) {
      btn.innerHTML = `
        ${iconHtml(item, `<span id="toolbar-test-indicator" class="toolbar-test-indicator"${state.serverEnvironment?.testMode === true ? '' : ' hidden'}>Test</span>`)}
        <span class="sr-only">${item.label}</span>
      `;
    } else if (isNetwork) {
      btn.innerHTML = `${iconHtml(item)}<span class="sr-only">${item.label}</span>`;
    } else {
      btn.innerHTML = `${iconHtml(item)}<span class="sr-only">${item.label}</span>`;
    }
    btn.title = item.label;
    if (isMessages) renderBadge(btn, counters.dmUnreadCount, t('screens.toolbar.text_012'));
    if (item.pageId === 'channels-list') renderBadge(btn, counters.channelsUnreadCount, t('screens.toolbar.text_013'));
    if (isNotifications) renderBadge(btn, counters.notificationsUnreadCount, t('screens.toolbar.text_014'), 'notification-toolbar-badge');
    if (item.pageId === 'channels-list') {
      btn.addEventListener('click', () => navigate('channels-list'));
    } else if (isNetwork) {
      btn.addEventListener('click', () => {
        // Каждый вход через основную вкладку начинает новое исследование сети.
        // Переключение между V1–V4 внутри вкладки этот сброс не вызывает.
        if (state.session.isAuthorized) window.dispatchEvent(new Event('shine:network-tab-enter'));
        navigateWithGuestRules(item.pageId, navigate);
      });
    } else {
      btn.addEventListener('click', () => navigateWithGuestRules(item.pageId, navigate));
    }
    root.append(btn);
  });

  if (state.session.isAuthorized) void refreshUserCounters();

  return root;
}
