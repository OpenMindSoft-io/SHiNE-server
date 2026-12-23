import { pruneDmBanners, showDmBanner } from './components/dm-banners.js';
window.__SHINE_STARTUP_MARKS__?.mark('main_js_start');
import { restoreShare, activateShare, allowShareNavigation, restoreSharePath, checkShareOwner, getPendingShare, finishShare, isShareSending } from './services/share-flow.js';
import { isDmPreviewHidden } from './services/dm-preview-settings.js';
import { dmPreviewTarget, dmPreviewText, fetchDmPreview } from './services/dm-preview.js';
import { isVoiceRecordingActive, onVoiceRecordingIdle } from './components/dm-voice-recorder.js';
import { initI18n, onLanguageChange, t } from './i18n/index.js';
import { confirmDialog } from './components/confirm-dialog.js';
import { preventPagePinchZoom } from './services/pwa-viewport-gestures.js';
preventPagePinchZoom();
import {
  navigate,
  getRoute,
  PRE_AUTH_PAGES,
  syncTrackedRouteHistory,
  consumeHistoryLayerPop,
} from './router.js?v=2026102311015';
import { renderToolbar } from './components/toolbar.js';
import {
  captureClientError,
  getLastClientErrorPayload,
  setClientErrorSentNotifier,
  setClientErrorTransport,
} from './services/client-error-reporter.js';
import { attachScrollToBottomButton } from './components/scroll-to-bottom-button.js';
import { initPwaInstallPromptHandling } from './services/pwa-install-service.js';
import { initPwaPush } from './services/pwa-push-service.js';
import { dmNotificationTag, dmUnreadLabel } from './services/dm-push-notifications.js';
import { initCallUiOverlay } from './services/call-ui-service.js';
import { showToast } from './services/channels-ux.js';
import { toUserMessage } from './services/ui-error-texts.js';
import { unlockDmAudio, playDmSignal } from './services/dm-audio.js';
import { KeyRotationClient } from './services/key-rotation-service.js';
import {
  handleCallPushAction,
  handleIncomingCallInvite,
  handleIncomingCallPush,
  handleIncomingCallSignal,
  handleIncomingCallSignalViaSendSignal,
  handleStopCallPush,
  setCallDebugReporter,
  startDebugConnectionAsInitiator,
  startDebugConnectionAsResponder,
} from './services/call-service.js';
import { parseDmTechBlocks } from './services/dm-tech-blocks.js';
import {
  authService,
  addAppLogEntry,
  authorizeSession,
  unlockOfflineSession,
  hydrateMessagesFromStore,
  isSessionInvalidError,
  refreshSessions,
  setSessionAuthorizedHandler,
  setSessionResetHandler,
  state,
  terminateCurrentSession,
  addSignedMessageToChat,
  deleteConversationMessagesBefore,
  deleteSignedMessageByBaseKey,
  markIncomingReadByBaseKey,
  getChatMessages,
  markOutgoingDeliveryState,
  markOutgoingReadByBaseKey,
  normalizeDmChatId,
  applyUrlServerLoginOverrideIfNeeded,
  hasUrlEntrySettingsOverride,
  setContacts,
} from './state.js';
import { loadOfflineSession } from './services/offline-session.js';
import { loadEncryptedUserSecrets } from './services/key-vault.js';
import { setWalletSessionCheck } from './services/solana-rpc-gateway.js';
import { resumeDmOutbox, startDmOutbox, stopDmOutbox } from './services/dm-outbox-runtime.js';
import { prepareOfflineShell } from './services/offline-shell.js';


import * as startView from './pages/start-view.js?v=20261104';
import * as entrySettingsView from './pages/entry-settings-view.js?v=202609260900';
import * as registerView from './pages/register-view.js?v=20261104';
import * as registrationIntroView from './pages/registration-intro-view.js';
import * as registrationChoiceView from './pages/registration-choice-view.js';
import * as registrationSuccessView from './pages/registration-success-view.js';
import * as registrationEmailView from './pages/registration-email-view.js?v=20261104';
import * as registrationLicensesView from './pages/registration-licenses-view.js';
import * as registrationUpgradeView from './pages/registration-upgrade-view.js';
import * as registrationFaqView from './pages/registration-faq-view.js?v=202610072303';
import * as registrationPaymentView from './pages/registration-payment-view.js?v=20261104';
import * as registrationDraftKeysView from './pages/registration-draft-keys-view.js';
import * as topupView from './pages/topup-view.js';
import * as devnetTopupView from './pages/devnet-topup-view.js';
import * as loginView from './pages/login-view.js?v=202609260900';
import * as loginCameraView from './pages/login-camera-view.js';
import * as loginOtherDeviceView from './pages/login-other-device-view.js?v=202610072303';
import * as loginPasswordView from './pages/login-password-view.js?v=202606201650';
import * as publicSupportQueueView from './pages/public-support-queue-view.js';

import * as profileView from './pages/profile-view.js?v=20261110-pwa-avatar';
import * as profileEditView from './pages/profile-edit-view.js';
import * as profilesView from './pages/profiles-view.js';
import * as walletView from './pages/wallet-view.js?v=202611170124';
import * as walletTransferView from './pages/wallet-transfer-view.js';
import * as walletSwapView from './pages/wallet-swap-view.js';
import * as settingsView from './pages/settings-view.js';
import * as aboutAppView from './pages/about-app-view.js';
import * as accessKeysView from './pages/access-keys-view.js';
import * as myBlockchainView from './pages/my-blockchain-view.js';
import * as myBlockchainHistoryView from './pages/my-blockchain-history-view.js';
import * as keyRotationView from './pages/key-rotation-view.js';
import * as accessServersView from './pages/access-servers-view.js';
import * as settingsServersView from './pages/settings-servers-view.js';
import * as developerSettingsView from './pages/developer-settings-view.js';
import * as advancedSettingsView from './pages/advanced-settings-view.js';
import * as serverSettingsView from './pages/server-settings-view.js?v=202609260900';
import * as arweaveUploadsView from './pages/arweave-uploads-view.js';
import * as remoteAddBlockSessionView from './pages/remote-addblock-session-view.js?v=202606281300';
import * as deviceView from './pages/device-view.js?v=202610072303';
import * as connectDeviceView from './pages/connect-device-view.js?v=202610072303';
import * as clientPairingView from './pages/device-pairing-view.js?v=202610072303';
import * as trustedDeviceLoginSettingsView from './pages/trusted-device-login-settings-view.js?v=202610072303';
import { applyThemeMode, watchSystemTheme } from './services/theme-service.js';
import * as deviceQrView from './pages/device-qr-view.js';
import * as deviceCameraView from './pages/device-camera-view.js';
import * as showKeysView from './pages/show-keys-view.js';
import * as clientSessionView from './pages/device-session-view.js?v=202606131435';
import * as languageView from './pages/language-view.js';
import * as appearanceView from './pages/appearance-view.js';
import * as notificationSettingsView from './pages/notification-settings-view.js';
import * as applicationSettingsView from './pages/application-settings-view.js';
import * as appLogView from './pages/app-log-view.js';
import * as pwaDiagnosticsView from './pages/pwa-diagnostics-view.js';
import * as startupDiagnosticsView from './pages/startup-diagnostics-view.js';
import * as solanaUsersInitView from './pages/solana-users-init-view.js';
import * as solanaRpcCheckView from './pages/solana-rpc-check-view.js';
import * as messagesList from './pages/messages-list.js?v=202610130400';
import * as contactSearchView from './pages/contact-search-view.js';
import * as chatView from './pages/chat-view.js?v=202611170124';
import * as chatMediaView from './pages/chat-media-view.js';
import { bindSettingsSync, startSettingsSync } from './services/user-settings-service.js';
import { isDmChatMuted } from './services/dm-chat-prefs.js';
import { isDeveloperToolsEnabled } from './services/feature-settings.js';
import * as userProfileView from './pages/user-profile-view.js?v=20261110-pwa-avatar';
import * as userProfileListView from './pages/user-profile-list-view.js';
import * as userRelationManageView from './pages/user-relation-manage-view.js';
import * as channelsList from './pages/channels-list.js?v=20261011-search';
import * as searchView from './pages/search-view.js';
import * as channelView from './pages/channel-view.js';
import * as channelAboutView from './pages/channel-about-view.js';
import * as channelDonateView from './pages/channel-donate-view.js';
import * as channelThreadView from './pages/channel-thread-view.js';
import * as addChannelView from './pages/add-channel-view.js';
import * as addPersonalPublicChatView from './pages/add-personal-public-chat-view.js';
import * as networkView from './pages/network-version-switcher.js?v=20261119-graph-v4b';
import * as notificationsView from './pages/notifications-view.js?v=202610130400';

const CONVERSATION_CLEAR_NOTICE_TEXT = 'История переписки очищена с этого места';
const DM_UNSUPPORTED_FORMAT_TEXT = 'Формат сообщения не поддерживается';
const DM_DECRYPT_FAILED_TEXT = 'Не удалось расшифровать сообщение';
const DM_CORRUPTED_TEXT = 'Сообщение повреждено';

function dmDecryptFallbackText(error) {
  const kind = authService.classifyDmDecryptFailure(error);
  if (kind === 'unsupported_format') return DM_UNSUPPORTED_FORMAT_TEXT;
  if (kind === 'corrupted') return DM_CORRUPTED_TEXT;
  return DM_DECRYPT_FAILED_TEXT;
}

const routes = {
  'start-view': startView,
  'entry-settings-view': entrySettingsView,
  'register-view': registerView,
  'registration-intro-view': registrationIntroView,
  'registration-choice-view': registrationChoiceView,
  'registration-success-view': registrationSuccessView,
  'registration-email-view': registrationEmailView,
  'registration-licenses-view': registrationLicensesView,
  'registration-upgrade-view': registrationUpgradeView,
  'registration-faq-view': registrationFaqView,
  'registration-payment-view': registrationPaymentView,
  'registration-draft-keys-view': registrationDraftKeysView,
  'topup-view': topupView,
  'devnet-topup-view': devnetTopupView,
  'login-view': loginView,
  'login-camera-view': loginCameraView,
  'login-other-device-view': loginOtherDeviceView,
  'login-password-view': loginPasswordView,
  queue: publicSupportQueueView,
  'profile-view': profileView,
  'profile-edit-view': profileEditView,
  'profiles-view': profilesView,
  'wallet-view': walletView,
  'wallet-transfer-view': walletTransferView,
  'wallet-swap-view': walletSwapView,
  'settings-view': settingsView,
  'about-app-view': aboutAppView,
  'access-keys-view': accessKeysView,
  'my-blockchain-view': myBlockchainView,
  'my-blockchain-history-view': myBlockchainHistoryView,
  'key-rotation-view': keyRotationView,
  'access-servers-view': accessServersView,
  'settings-servers-view': settingsServersView,
  'developer-settings-view': developerSettingsView,
  'advanced-settings-view': advancedSettingsView,
  'server-settings-view': serverSettingsView,
  'arweave-uploads-view': arweaveUploadsView,
  'remote-addblock-session-view': remoteAddBlockSessionView,
  'device-view': deviceView,
  'connect-device-view': connectDeviceView,
  'device-pairing-view': clientPairingView,
  'trusted-device-login-settings-view': trustedDeviceLoginSettingsView,
  'device-qr-view': deviceQrView,
  'device-camera-view': deviceCameraView,
  'show-keys-view': showKeysView,
  'device-session-view': clientSessionView,
  'language-view': languageView,
  'appearance-view': appearanceView,
  'notification-settings-view': notificationSettingsView,
  'application-settings-view': applicationSettingsView,
  'app-log-view': appLogView,
  'pwa-diagnostics-view': pwaDiagnosticsView,
  'startup-diagnostics-view': startupDiagnosticsView,
  'solana-users-init-view': solanaUsersInitView,
  'solana-rpc-check-view': solanaRpcCheckView,
  'messages-list': messagesList,
  'contact-search-view': contactSearchView,
  'chat-view': chatView,
  'chat-media-view': chatMediaView,
  user: userProfileView,
  'user-profile-list-view': userProfileListView,
  'user-relation-manage-view': userRelationManageView,
  'channels-list': channelsList,
  'search-view': searchView,
  'channel-view': channelView,
  'channel-about-view': channelAboutView,
  'channel-donate-view': channelDonateView,
  'channel-thread-view': channelThreadView,
  'add-channel-view': addChannelView,
  'add-personal-public-chat-view': addPersonalPublicChatView,
  'network-view': networkView,
  'notifications-view': notificationsView,
};

const screenEl = document.getElementById('app-screen');
const topbarEl = document.getElementById('topbar-slot');
const composerEl = document.getElementById('composer-slot');
const toolbarEl = document.getElementById('toolbar-slot');
const appShellEl = document.querySelector('.app-shell');
const initialSplashEl = document.getElementById('initial-splash');

const CONNECTION_CHECK_INTERVAL_MS = 20 * 1000;
const SIGNED_DM_DECRYPT_CONTEXT_WAIT_MS = 2000;
const SIGNED_DM_DECRYPT_CONTEXT_POLL_MS = 50;
const UI_VERSION_PERIODIC_CHECK_MS = 5 * 60 * 1000;
const CURRENT_BUILD_HASH = String(window.__SHINE_BUILD_HASH__ || '').trim();
const UI_BUILD_HASH_PATTERN = /window\.__SHINE_BUILD_HASH__\s*=\s*'([^']+)'/;

let currentCleanup = null;
// Путь смонтированного экрана: повторный рендер того же экрана во время записи голосового откладывается.
let mountedPath = '';
let renderDeferredByVoice = false;
let pingIntervalId = null;
let reconnectIntervalId = null;
let channelsPrefetchTimerId = null;
let channelsPrefetchEpoch = 0;
const CHANNELS_PREFETCH_INTERVAL_MS = 60_000;

// Раз в минуту, пока вкладка на экране, подтягиваем каналы в память, чтобы они открывались сразу.
function startChannelsPrefetch() {
  stopChannelsPrefetch();
  const epoch = ++channelsPrefetchEpoch;
  let running = false;
  const tick = async () => {
    if (running || document.visibilityState !== 'visible' || !wsIsOpen()) return;
    running = true;
    try {
      await channelsList.refreshChannelsInBackground({ isCurrent: () => epoch === channelsPrefetchEpoch });
    } catch {
      // Сеть недоступна – попробуем на следующем круге.
    } finally {
      running = false;
    }
  };
  channelsPrefetchTimerId = window.setInterval(() => void tick(), CHANNELS_PREFETCH_INTERVAL_MS);
  window.setTimeout(() => { if (epoch === channelsPrefetchEpoch) void tick(); }, 3_000);
}

function stopChannelsPrefetch() {
  channelsPrefetchEpoch += 1;
  if (channelsPrefetchTimerId) window.clearInterval(channelsPrefetchTimerId);
  channelsPrefetchTimerId = null;
}
let sessionRuntimeStarted = false;
let pwaPushStarted = false;
let connectionState = '';
let connectionStatusText = '';
let connectionRetryBannerEl = null;
let connectionStatusCountdownId = null;
let connectionNextRetryAtMs = 0;
let connectionCheckInFlight = false;
let wsSessionRestoreInFlight = null;
let uiUpdateReloadScheduled = false;
let pwaUpdateCheckAttempted = false;
let uiVersionCheckInFlight = false;
let uiVersionPeriodicIntervalId = null;
let initialConnectionCompleted = false;
let orientationLockInFlight = false;
let currentChromeCleanup = null;
const CALL_PUSH_PENDING_ACTION_KEY = 'shine-ui-call-push-pending-action-v1';
const SCROLL_TO_BOTTOM_PAGE_IDS = new Set([
  'chat-view',
  'channel-view',
  'channel-thread-view',
]);

function isLocalPreviewHost() {
  const host = String(window.location.hostname || '').toLowerCase();
  return host === 'localhost' || host === '127.0.0.1' || host === '::1';
}

const FILLED_ACTION_BUTTON_PAGE_IDS = new Set([
  ...PRE_AUTH_PAGES.filter((pageId) => pageId !== 'entry-settings-view'),
  'settings-view',
  'profiles-view',
]);

const SETTINGS_BORDERED_ACTION_PAGE_IDS = new Set([
  'access-servers-view',
  'settings-servers-view',
  'server-settings-view',
  'arweave-uploads-view',
  'developer-settings-view',
  'advanced-settings-view',
  'trusted-device-login-settings-view',
  'device-view',
  'device-session-view',
  'connect-device-view',
  'device-pairing-view',
  'device-qr-view',
  'device-camera-view',
  'show-keys-view',
  'remote-addblock-session-view',
  'app-log-view',
  'pwa-diagnostics-view',
  'startup-diagnostics-view',
  'solana-users-init-view',
  'solana-rpc-check-view',
]);

const GUEST_ALLOWED_PAGES = new Set([
  'start-view',
  'entry-settings-view',
  'language-view',
  'network-view',
  'channels-list',
  'search-view',
  'channel-view',
  'channel-about-view',
  'user-profile-list-view',
  'channel-thread-view',
  'user',
  'contact-search-view',
  'queue',
]);

setClientErrorTransport((payload) => authService.reportClientError(payload));
setClientErrorSentNotifier((payload) => {
  // Для сбоев операций показываем подтверждение. Глобальные ошибки и сбои
  // отрисовки показывают свой статус отдельно, без второго уведомления.
  if (payload.kind === 'global_error' || payload.kind === 'unhandled_rejection'
    || payload.kind === 'page_render_failure') return;
  if (payload.kind === 'api_server_error' || isDeveloperToolsEnabled()) {
    showToast(t('remaining.app.error_report_received', { id: payload.errorId }), { kind: 'info' });
  }
});
window.__SHINE_SEND_CLIENT_ERROR_TO_SERVER__ = (payload) => authService.reportClientError(payload);
window.__SHINE_SEND_CLIENT_ERROR__ = window.__SHINE_SEND_CLIENT_ERROR_TO_SERVER__;
window.__SHINE_GET_LAST_CLIENT_ERROR__ = () => getLastClientErrorPayload();
window.__SHINE_SHOW_TOAST__ = (message, kind = 'success') => showToast(message, { kind });
initPwaInstallPromptHandling();
initCallUiOverlay();
setCallDebugReporter((payload) => authService.reportClientDebug(payload));

function setShellMetricVar(name, valuePx) {
  if (!appShellEl) return;
  const value = `${Math.max(0, Math.ceil(Number(valuePx || 0)))}px`;
  if (appShellEl.style.getPropertyValue(name) !== value) appShellEl.style.setProperty(name, value);
}

function setKeyboardOffsetPx(valuePx = 0) {
  setShellMetricVar('--keyboard-offset', valuePx);
}

let stableViewportHeightPx = Math.max(
  1,
  Math.round(window.innerHeight || document.documentElement?.clientHeight || window.visualViewport?.height || 0),
);

function isTextEntryFocused() {
  const active = document.activeElement;
  return active instanceof HTMLTextAreaElement
    || (active instanceof HTMLInputElement && !['button', 'checkbox', 'radio', 'range', 'file', 'submit', 'reset'].includes(active.type));
}

function syncViewportMetrics() {
  if (!appShellEl) return;
  const viewport = window.visualViewport || null;
  const currentLayoutHeightPx = Math.max(
    1,
    Math.round(window.innerHeight || document.documentElement?.clientHeight || viewport?.height || 0),
  );
  const widthPx = Math.max(1, Math.round(window.innerWidth || viewport?.width || 0));
  const offsetLeftPx = Math.max(0, Math.round(viewport?.offsetLeft || 0));
  const textEntryFocused = isTextEntryFocused();

  // Android Chrome/Firefox могут уменьшать и visualViewport, и innerHeight.
  // Поэтому высоту экрана до открытия клавиатуры запоминаем отдельно и во
  // время ввода НЕ переписываем ею app-shell. Иначе toolbar тоже поднимется.
  if (!textEntryFocused) {
    stableViewportHeightPx = Math.max(stableViewportHeightPx, currentLayoutHeightPx);
    // После поворота/реального resize разрешаем уменьшить базу, но только
    // когда никакое текстовое поле не держит экранную клавиатуру.
    if (Math.abs(stableViewportHeightPx - currentLayoutHeightPx) > 220) {
      stableViewportHeightPx = currentLayoutHeightPx;
    }
  } else if (currentLayoutHeightPx > stableViewportHeightPx) {
    stableViewportHeightPx = currentLayoutHeightPx;
  }

  const visualBottomPx = viewport
    ? Math.round((viewport.offsetTop || 0) + viewport.height)
    : currentLayoutHeightPx;
  const rawKeyboardOffsetPx = Math.max(
    0,
    stableViewportHeightPx - Math.min(currentLayoutHeightPx, visualBottomPx),
  );
  // Address bar Android обычно даёт небольшую дельту; клавиатура – заметно больше.
  const keyboardOffsetPx = textEntryFocused && rawKeyboardOffsetPx >= 100
    ? rawKeyboardOffsetPx
    : 0;

  setShellMetricVar('--app-viewport-width', widthPx);
  setShellMetricVar('--app-viewport-height', keyboardOffsetPx > 0 ? stableViewportHeightPx : currentLayoutHeightPx);
  setShellMetricVar('--app-viewport-offset-top', 0);
  setShellMetricVar('--app-viewport-offset-left', offsetLeftPx);
  setKeyboardOffsetPx(keyboardOffsetPx);
  appShellEl.classList.toggle('keyboard-open', keyboardOffsetPx > 0);
}

function attachSlotHeightObserver(slotEl, cssVarName) {
  if (!slotEl || typeof ResizeObserver !== 'function') return null;
  const sync = () => {
    const visible = !slotEl.hidden && slotEl.childElementCount > 0;
    setShellMetricVar(cssVarName, visible ? slotEl.offsetHeight : 0);
  };
  // Изменение высоты панелей влияет на соседние слоты. Пишем после цикла измерений.
  let frame = null;
  const observer = new ResizeObserver(() => {
    if (frame !== null) return;
    frame = requestAnimationFrame(() => {
      frame = null;
      sync();
    });
  });
  observer.observe(slotEl);
  sync();
  return { observer, sync };
}

const topbarHeightObserver = attachSlotHeightObserver(topbarEl, '--topbar-height');
const composerHeightObserver = attachSlotHeightObserver(composerEl, '--composer-height');
const toolbarHeightObserver = attachSlotHeightObserver(toolbarEl, '--toolbar-height');

syncViewportMetrics();
window.visualViewport?.addEventListener('resize', syncViewportMetrics);
window.visualViewport?.addEventListener('scroll', syncViewportMetrics);
window.addEventListener('resize', syncViewportMetrics);
document.addEventListener('focusin', () => {
  requestAnimationFrame(syncViewportMetrics);
  // Samsung One UI / Firefox can finish the OSK viewport transition several
  // frames after focus. Re-sample through the animation instead of trusting
  // the first resize event.
  window.setTimeout(syncViewportMetrics, 80);
  window.setTimeout(syncViewportMetrics, 180);
  window.setTimeout(syncViewportMetrics, 320);
});
document.addEventListener('focusout', () => {
  window.setTimeout(syncViewportMetrics, 80);
  window.setTimeout(syncViewportMetrics, 220);
});

// Optional on-device viewport diagnostics: append ?keyboard-debug=1 to the URL.
if (new URLSearchParams(window.location.search).get('keyboard-debug') === '1') {
  const debugEl = document.createElement('pre');
  debugEl.id = 'keyboard-viewport-debug';
  Object.assign(debugEl.style, {
    position: 'fixed', top: '4px', right: '4px', zIndex: '999999', margin: '0',
    maxWidth: '94vw', padding: '6px 8px', fontSize: '10px', lineHeight: '1.25',
    color: '#fff', background: 'rgba(0,0,0,.82)', pointerEvents: 'none',
    whiteSpace: 'pre-wrap',
  });
  document.body.append(debugEl);
  const syncDebug = () => {
    const vv = window.visualViewport;
    debugEl.textContent = [
      `innerHeight=${window.innerHeight}`,
      `clientHeight=${document.documentElement.clientHeight}`,
      `vv.height=${vv ? Math.round(vv.height) : 'n/a'}`,
      `vv.offsetTop=${vv ? Math.round(vv.offsetTop) : 'n/a'}`,
      `stable=${stableViewportHeightPx}`,
      `keyboard=${getComputedStyle(appShellEl).getPropertyValue('--keyboard-offset').trim()}`,
      `focused=${isTextEntryFocused()}`,
    ].join(' | ');
  };
  window.visualViewport?.addEventListener('resize', syncDebug);
  window.visualViewport?.addEventListener('scroll', syncDebug);
  window.addEventListener('resize', syncDebug);
  document.addEventListener('focusin', () => window.setTimeout(syncDebug, 330));
  document.addEventListener('focusout', () => window.setTimeout(syncDebug, 230));
  syncDebug();
}

const MANAGED_SHELL_CLASSES = [
  'app-shell--wide',
  'app-shell--top-fade',
  'app-shell--bottom-fade',
  'app-shell--bottom-fade-composer',
  'app-shell--bottom-fade-toolbar',
  'app-shell--fade-edge',
  'app-shell--content-under-topbar',
  'app-shell--content-under-bottom',
  'app-shell--scroll-nested',
  'app-shell--scroll-locked',
  'app-shell--scrollbar-hidden',
];

const MANAGED_SCREEN_CLASSES = [
  'no-app-chrome',
  'preauth-flow',
  'filled-action-buttons',
  'settings-bordered-actions',
];

const DEFAULT_SHELL_MODE = Object.freeze({
  topFade: true,
  bottomFade: false,
  bottomFadeAnchor: 'composer',
  fadeProfile: 'standard',
  contentUnderTopbar: true,
  contentUnderBottom: false,
  scrollContainer: 'screen',
  scrollbar: 'hidden', // как в мобильных приложениях: прокрутка есть, полосы нет и контент не прыгает
});

function normalizeShellMode(mode = {}, showAppChrome = true) {
  const source = mode && typeof mode === 'object' ? mode : {};
  const normalized = { ...DEFAULT_SHELL_MODE, ...source };
  if (!showAppChrome) {
    normalized.topFade = false;
    normalized.bottomFade = false;
    normalized.contentUnderTopbar = false;
    normalized.contentUnderBottom = false;
  }
  normalized.bottomFadeAnchor = normalized.bottomFadeAnchor === 'toolbar' ? 'toolbar' : 'composer';
  normalized.fadeProfile = normalized.fadeProfile === 'edge' ? 'edge' : 'standard';
  normalized.scrollContainer = ['screen', 'nested', 'locked'].includes(normalized.scrollContainer)
    ? normalized.scrollContainer
    : 'screen';
  normalized.scrollbar = normalized.scrollbar === 'hidden' ? 'hidden' : 'auto';
  return normalized;
}

function applyShellMode(mode, showAppChrome = true) {
  if (!appShellEl) return normalizeShellMode(mode, showAppChrome);
  const normalized = normalizeShellMode(mode, showAppChrome);
  appShellEl.classList.toggle('app-shell--wide', normalized.contentWidth === 'wide');
  appShellEl.classList.toggle('app-shell--top-fade', Boolean(normalized.topFade));
  appShellEl.classList.toggle('app-shell--bottom-fade', Boolean(normalized.bottomFade));
  appShellEl.classList.toggle('app-shell--bottom-fade-composer', Boolean(normalized.bottomFade) && normalized.bottomFadeAnchor === 'composer');
  appShellEl.classList.toggle('app-shell--bottom-fade-toolbar', Boolean(normalized.bottomFade) && normalized.bottomFadeAnchor === 'toolbar');
  appShellEl.classList.toggle('app-shell--fade-edge', normalized.fadeProfile === 'edge');
  appShellEl.classList.toggle('app-shell--content-under-topbar', Boolean(normalized.contentUnderTopbar));
  appShellEl.classList.toggle('app-shell--content-under-bottom', Boolean(normalized.contentUnderBottom));
  appShellEl.classList.toggle('app-shell--scroll-nested', normalized.scrollContainer === 'nested');
  appShellEl.classList.toggle('app-shell--scroll-locked', normalized.scrollContainer === 'locked');
  appShellEl.classList.toggle('app-shell--scrollbar-hidden', normalized.scrollbar === 'hidden');
  return normalized;
}

function resetShellMode() {
  appShellEl?.classList.remove(...MANAGED_SHELL_CLASSES);
}

function resetManagedScreenClasses() {
  screenEl?.classList.remove(...MANAGED_SCREEN_CLASSES);
}

function clearSlot(slotEl, cssVarName, presenceClass = '') {
  if (!slotEl) return;
  slotEl.innerHTML = '';
  slotEl.hidden = true;
  if (presenceClass) appShellEl?.classList.remove(presenceClass);
  setShellMetricVar(cssVarName, 0);
}

function mountSlot(slotEl, cssVarName, node, presenceClass = '') {
  if (!slotEl) return;
  slotEl.innerHTML = '';
  if (node instanceof Node) {
    slotEl.append(node);
    slotEl.hidden = false;
  } else {
    slotEl.hidden = true;
  }
  if (presenceClass) appShellEl?.classList.toggle(presenceClass, !slotEl.hidden);
  setShellMetricVar(cssVarName, !slotEl.hidden ? slotEl.offsetHeight : 0);
}

function createChromeController(showAppChrome, initialShellMode = {}) {
  let topbarNode = null;
  let composerNode = null;

  const cleanupOwnedNode = (node) => {
    if (node && typeof node.cleanup === 'function') node.cleanup();
  };
  let shellMode = normalizeShellMode(initialShellMode, showAppChrome);
  let disposed = false;

  const apply = () => {
    if (disposed) return;
    applyShellMode(shellMode, showAppChrome);
    if (!showAppChrome) {
      clearSlot(topbarEl, '--topbar-height', 'app-shell--has-topbar');
      clearSlot(composerEl, '--composer-height', 'app-shell--has-composer');
      return;
    }
    mountSlot(topbarEl, '--topbar-height', topbarNode, 'app-shell--has-topbar');
    mountSlot(composerEl, '--composer-height', composerNode, 'app-shell--has-composer');
    topbarHeightObserver?.sync?.();
    composerHeightObserver?.sync?.();
  };

  apply();

  return {
    setTopbar(node = null) {
      const nextTopbar = node instanceof Node ? node : null;
      if (topbarNode && topbarNode !== nextTopbar) cleanupOwnedNode(topbarNode);
      topbarNode = nextTopbar;
      apply();
    },
    setComposer(node = null) {
      const nextComposer = node instanceof Node ? node : null;
      if (composerNode && composerNode !== nextComposer) cleanupOwnedNode(composerNode);
      composerNode = nextComposer;
      apply();
    },
    setShellMode(nextMode = {}) {
      shellMode = normalizeShellMode({ ...shellMode, ...(nextMode || {}) }, showAppChrome);
      apply();
    },
    clear() {
      cleanupOwnedNode(topbarNode);
      cleanupOwnedNode(composerNode);
      topbarNode = null;
      composerNode = null;
      apply();
    },
    suspend() {
      clearSlot(topbarEl, '--topbar-height', 'app-shell--has-topbar');
      clearSlot(composerEl, '--composer-height', 'app-shell--has-composer');
    },
    resume() {
      apply();
    },
    dispose() {
      cleanupOwnedNode(topbarNode);
      cleanupOwnedNode(composerNode);
      topbarNode = null;
      composerNode = null;
      disposed = true;
      clearSlot(topbarEl, '--topbar-height', 'app-shell--has-topbar');
      clearSlot(composerEl, '--composer-height', 'app-shell--has-composer');
      resetShellMode();
    },
  };
}

function clearKeepAliveEntries() {
  if (typeof currentCleanup === 'function') {
    currentCleanup();
    currentCleanup = null;
  }
  if (typeof currentChromeCleanup === 'function') {
    currentChromeCleanup();
    currentChromeCleanup = null;
  }
}

async function tryLockPortraitOrientation() {
  if (orientationLockInFlight) return false;

  const orientationApi = window.screen?.orientation;
  if (!orientationApi?.lock) return false;

  orientationLockInFlight = true;
  try {
    await orientationApi.lock('portrait');
    return true;
  } catch {
    return false;
  } finally {
    orientationLockInFlight = false;
  }
}

function visibleDmChat() {
  const route = getRoute();
  return route.pageId === 'chat-view' ? normalizeDmChatId(route.params?.chatId) : '';
}

function unreadDmRows(login) {
  return getChatMessages(login).filter(row => row.from === 'in' && row.unread && Number(row.messageType) === 1);
}

async function notifyHiddenIncomingMessage(fromLogin, toLogin, unreadCount, messageKey, notificationVersionMs, plaintext = '', silent = false) {
  const title = t('remaining.app.message_from_login', { login: fromLogin });
  let body = (!await isDmPreviewHidden() && plaintext) || dmUnreadLabel(unreadCount);
  try {
    const registration = await navigator.serviceWorker?.getRegistration?.();
    if (registration?.showNotification) {
      const tag = dmNotificationTag(toLogin, fromLogin);
      const existing = await registration.getNotifications({ tag });
      const duplicate = existing.find(row => row.data?.messageKey === messageKey);
      if (duplicate && (!duplicate.data.previewPending || !plaintext)) return;
      if (existing.some(row => Number(row.data?.notificationVersionMs || 0) > notificationVersionMs)) return;
      if (await isDmPreviewHidden()) body = dmUnreadLabel(unreadCount);
      await registration.showNotification(unreadCount > 1 ? title + ' · ' + unreadCount : title, {
        body,
        tag: dmNotificationTag(toLogin, fromLogin),
        renotify: !silent && !duplicate,
        silent: silent || Boolean(duplicate),
        data: {
          kind: 'new_message',
          fromLogin,
          toLogin,
          messageKey,
          unreadCount,
          notificationVersionMs,
          previewPending: !plaintext,
        },
      });
      if (duplicate) return;
    } else {
      new Notification(title, { body, silent });
    }
  } catch {
    // ignore notification errors
  }

  if (silent) return;
  try {
    if (typeof navigator.vibrate === 'function') {
      navigator.vibrate([140, 80, 220, 90, 180]);
    }
  } catch {
    // ignore vibration errors
  }

  void playDmSignal({ extended: true });
}

function ensureConnectionIndicatorEl() {
  return document.getElementById('toolbar-test-indicator');
}

function ensureConnectionRetryBannerEl() {
  if (connectionRetryBannerEl) return connectionRetryBannerEl;
  if (!appShellEl) return null;
  const el = document.createElement('div');
  el.id = 'connection-retry-banner';
  el.className = 'connection-retry-banner is-connecting';
  el.textContent = t('remaining.app.connecting');
  el.addEventListener('click', () => {
    void triggerImmediateConnectionRetry();
  });
  appShellEl.append(el);
  connectionRetryBannerEl = el;
  return el;
}

function stopConnectionCountdown() {
  if (connectionStatusCountdownId) {
    window.clearInterval(connectionStatusCountdownId);
    connectionStatusCountdownId = null;
  }
}

function getConnectionRetrySecondsLeft() {
  const leftMs = Math.max(0, Number(connectionNextRetryAtMs || 0) - Date.now());
  return Math.ceil(leftMs / 1000);
}

function refreshConnectionUi() {
  const state = String(connectionState || 'connecting').trim();

  const indicatorEl = ensureConnectionIndicatorEl();
  if (indicatorEl) {
    indicatorEl.hidden = authService.serverEnvironment?.testMode !== true;
  }

  const bannerEl = ensureConnectionRetryBannerEl();
  if (!bannerEl) return;

  if (!initialConnectionCompleted) {
    bannerEl.hidden = true;
    return;
  }

  if (state === 'connected' || state === 'updating') {
    bannerEl.hidden = true;
    stopConnectionCountdown();
    return;
  }

  bannerEl.hidden = false;
  bannerEl.classList.remove('is-connected', 'is-disconnected', 'is-connecting', 'is-updating');
  bannerEl.classList.add(`is-${state}`);

  if (connectionStatusText) {
    bannerEl.textContent = connectionStatusText;
    return;
  }

  if (state === 'connecting') {
    bannerEl.textContent = t('remaining.app.connecting_tap_to_retry_now');
    return;
  }

  if (state === 'disconnected') {
    const secs = getConnectionRetrySecondsLeft();
    bannerEl.textContent = t('remaining.app.disconnected_retrying_in_secs_s_tap_to_retry_now', { secs });
    return;
  }

  bannerEl.textContent = t('remaining.app.connection_problem_tap_to_retry');
}

function finishInitialConnectionSplash() {
  if (initialConnectionCompleted) return;
  initialConnectionCompleted = true;
  if (!initialSplashEl) {
    refreshConnectionUi();
    return;
  }

  window.__SHINE_STARTUP_MARKS__?.mark('splash_leave');
  initialSplashEl.classList.add('is-leaving');
  const removeSplash = () => {
    if (!initialSplashEl.isConnected) return;
    initialSplashEl.remove();
    window.__SHINE_STARTUP_MARKS__?.mark('splash_removed');
  };
  initialSplashEl.addEventListener('transitionend', removeSplash, { once: true });
  window.setTimeout(removeSplash, 100);
  refreshConnectionUi();
}

function startConnectionCountdown() {
  if (connectionStatusCountdownId) return;
  connectionStatusCountdownId = window.setInterval(() => {
    if (connectionState !== 'disconnected') return;
    const secs = getConnectionRetrySecondsLeft();
    if (secs <= 0 && !connectionCheckInFlight) {
      connectionStatusText = '';
      setConnectionStatus('connecting', t('remaining.app.connecting'));
      void checkConnectionHealth();
      return;
    }
    refreshConnectionUi();
  }, 1000);
}

function savePendingCallPushAction(action, payload = {}) {
  try {
    const item = {
      action: String(action || '').trim().toLowerCase(),
      payload: payload || {},
      savedAtMs: Date.now(),
    };
    localStorage.setItem(CALL_PUSH_PENDING_ACTION_KEY, JSON.stringify(item));
  } catch {
    // ignore localStorage errors
  }
}

function isCallPushTargetForCurrentSession(payload = {}) {
  const targetSessionId = String(payload?.targetSessionId || '').trim();
  if (!targetSessionId) return true;
  const currentSessionId = String(state?.session?.sessionId || '').trim();
  return Boolean(currentSessionId) && currentSessionId === targetSessionId;
}

function loadPendingCallPushAction() {
  try {
    const raw = localStorage.getItem(CALL_PUSH_PENDING_ACTION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    const action = String(parsed?.action || '').trim().toLowerCase();
    if (action !== 'accept' && action !== 'decline') return null;
    return {
      action,
      payload: parsed?.payload || {},
    };
  } catch {
    return null;
  }
}

function clearPendingCallPushAction() {
  try {
    localStorage.removeItem(CALL_PUSH_PENDING_ACTION_KEY);
  } catch {
    // ignore localStorage errors
  }
}

function consumeCallPushActionFromUrlIfAny() {
  try {
    const params = new URLSearchParams(window.location.search || '');
    const action = String(params.get('callPushAction') || '').trim().toLowerCase();
    const rawPayload = String(params.get('callPushPayload') || '');
    if (action !== 'accept' && action !== 'decline') return;
    let payload = {};
    if (rawPayload) {
      try {
        payload = JSON.parse(decodeURIComponent(rawPayload));
      } catch {
        payload = {};
      }
    }
    savePendingCallPushAction(action, payload);
    params.delete('callPushAction');
    params.delete('callPushPayload');
    const nextQuery = params.toString();
    const nextUrl = `${window.location.pathname}${nextQuery ? `?${nextQuery}` : ''}`;
    window.history.replaceState({}, '', nextUrl);
  } catch {
    // ignore URL parsing errors
  }
}


function pushTargetLogin(payload = {}) {
  return String(payload?.toLogin || '').trim();
}

function pushTargetPath(payload = {}) {
  const kind = String(payload?.kind || '').trim();
  const fromLogin = String(payload?.fromLogin || '').trim();
  if (kind === 'new_message' && fromLogin) return `/chat/${encodeURIComponent(fromLogin)}`;
  return '/profile';
}

// Multi-profile switching is disabled; never open a notification for another login.
async function ensurePushTargetProfile(payload = {}) {
  const targetLogin = pushTargetLogin(payload);
  const currentLogin = String(state.session.login || '').trim();
  if (!targetLogin || targetLogin.toLowerCase() === currentLogin.toLowerCase()) return true;
  showToast(t('screens.registration_identity.other_profile_notification'), { kind: 'info' });
  return false;
}

async function handleNotificationClick(payload = {}) {
  const canOpen = await ensurePushTargetProfile(payload);
  if (!canOpen) return;
  const path = pushTargetPath(payload);
  navigate(path.replace(/^\//, ''));
}

function consumeNotificationOpenFromUrlIfAny() {
  try {
    const params = new URLSearchParams(window.location.search || '');
    const rawPayload = String(params.get('pushOpenPayload') || '');
    if (!rawPayload) return null;
    let payload = {};
    try { payload = JSON.parse(decodeURIComponent(rawPayload)); } catch {}
    params.delete('pushOpenPayload');
    const nextQuery = params.toString();
    window.history.replaceState({}, '', `${window.location.pathname}${nextQuery ? `?${nextQuery}` : ''}`);
    return payload;
  } catch {
    return null;
  }
}

async function processPendingCallPushActionIfPossible() {
  if (!state.session.isAuthorized) return;
  const pending = loadPendingCallPushAction();
  if (!pending) return;
  if (!isCallPushTargetForCurrentSession(pending.payload || {})) return;
  clearPendingCallPushAction();
  try {
    await handleCallPushAction(pending.action, pending.payload || {});
  } catch (error) {
    addAppLogEntry({
      level: 'warn',
      source: 'web-push',
      message: 'Не удалось выполнить действие звонка из push',
      details: { action: pending.action, error: error?.message || 'unknown' },
    });
  }
}

function setConnectionStatus(nextState, text = '') {
  const state = String(nextState || '').trim();
  if (!state) return;
  if (state === 'connected' && connectionState !== state) resumeDmOutbox();
  connectionState = state;
  connectionStatusText = String(text || '').trim();
  if (state === 'connected') {
    window.__SHINE_STARTUP_MARKS__?.mark('connection_ready');
    finishInitialConnectionSplash();
  }
  if (state === 'disconnected') {
    if (!connectionNextRetryAtMs || connectionNextRetryAtMs <= Date.now()) {
      connectionNextRetryAtMs = Date.now() + CONNECTION_CHECK_INTERVAL_MS;
    }
    startConnectionCountdown();
  } else {
    stopConnectionCountdown();
  }
  refreshConnectionUi();
}

async function triggerImmediateConnectionRetry() {
  if (connectionCheckInFlight) return;
  connectionNextRetryAtMs = Date.now() + CONNECTION_CHECK_INTERVAL_MS;
  setConnectionStatus('connecting', t('remaining.app.connecting'));
  await checkConnectionHealth();
}

function extractBuildHashFromHtml(htmlText) {
  const html = String(htmlText || '');
  if (!html) return '';
  const match = html.match(UI_BUILD_HASH_PATTERN);
  return String(match?.[1] || '').trim();
}

async function fetchCurrentHostUiBuildHash() {
  try {
    const url = `./index.html?build_probe=${Date.now()}`;
    const response = await fetch(url, { cache: 'no-store' });
    if (!response?.ok) return '';
    const html = await response.text();
    return extractBuildHashFromHtml(html);
  } catch {
    return '';
  }
}

async function checkAndReloadIfUiUpdated(remoteHashRaw) {
  const remoteHash = String(remoteHashRaw || '').trim();
  if (!remoteHash || !CURRENT_BUILD_HASH || remoteHash === CURRENT_BUILD_HASH) return;
  if (uiVersionCheckInFlight) return;

  uiVersionCheckInFlight = true;
  try {
    const latestHostHash = await fetchCurrentHostUiBuildHash();
    if (!latestHostHash || latestHostHash === CURRENT_BUILD_HASH) {
      addAppLogEntry({
        level: 'info',
        source: 'version-check',
        message: `Ping сообщил другую версию UI (${remoteHash}), но текущий хост всё ещё отдаёт ${CURRENT_BUILD_HASH}. Reload пропущен, чтобы избежать цикла.`,
      });
      return;
    }

    scheduleUiReload({
      source: 'version-check',
      message: `Обнаружена новая версия UI: ${CURRENT_BUILD_HASH} -> ${latestHostHash} (ping: ${remoteHash})`,
      delayMs: 600,
      activateWaitingWorker: true,
    });
  } finally {
    uiVersionCheckInFlight = false;
  }
}

async function refreshServiceWorkers({ activateWaitingWorker = false } = {}) {
  if (!('serviceWorker' in navigator)) return;
  try {
    const registrations = await navigator.serviceWorker.getRegistrations();
    await Promise.all(registrations.map(async (registration) => {
      try {
        await registration.update();
      } catch {}
      if (activateWaitingWorker && registration.waiting) {
        try {
          registration.waiting.postMessage({ type: 'SKIP_WAITING' });
        } catch {}
      }
    }));
  } catch {
    // ignore service worker update failures
  }
}

function scheduleUiReload({
  source = 'ui-update',
  message = 'Запрошено обновление интерфейса',
  delayMs = 700,
  activateWaitingWorker = true,
} = {}) {
  if (uiUpdateReloadScheduled || getPendingShare()) return;
  uiUpdateReloadScheduled = true;
  addAppLogEntry({
    level: 'info',
    source,
    message,
  });
  setConnectionStatus('updating');
  void refreshServiceWorkers({ activateWaitingWorker });

  const ms = Math.min(15_000, Math.max(200, Number(delayMs || 700)));
  window.setTimeout(() => {
    window.location.reload();
  }, ms);
}

async function tryUpdatePwaOnFirstConnectedPing() {
  if (pwaUpdateCheckAttempted) return;
  pwaUpdateCheckAttempted = true;
  // Обновление Service Worker не должно удерживать заставку после успешного Ping.
  void refreshServiceWorkers({ activateWaitingWorker: false })
    .finally(() => window.__SHINE_STARTUP_MARKS__?.mark('health_update_done'));
}

async function runPeriodicUiVersionCheck() {
  if (uiUpdateReloadScheduled) return;
  if (uiVersionCheckInFlight) return;
  try {
    const latestHostHash = await fetchCurrentHostUiBuildHash();
    if (!latestHostHash || !CURRENT_BUILD_HASH || latestHostHash === CURRENT_BUILD_HASH) return;
    scheduleUiReload({
      source: 'ui-periodic-version-check',
      message: `Найдена новая версия UI: ${CURRENT_BUILD_HASH} -> ${latestHostHash}`,
      delayMs: 600,
      activateWaitingWorker: true,
    });
  } catch {
    // ignore periodic check errors
  }
}

function startPeriodicUiVersionCheck() {
  if (uiVersionPeriodicIntervalId) return;
  // ВРЕМЕННО: частая проверка обновления UI (каждые 5 минут) для диагностики проблем с обновлением клиента.
  // Позже интервал нужно увеличить или вернуть проверку только по ручному действию.
  uiVersionPeriodicIntervalId = window.setInterval(() => {
    void runPeriodicUiVersionCheck();
  }, UI_VERSION_PERIODIC_CHECK_MS);
}

async function checkConnectionHealth() {
  if (state.session.isLocalDemo) {
    setConnectionStatus('connected');
    return;
  }
  if (connectionCheckInFlight) return;
  connectionCheckInFlight = true;
  window.__SHINE_STARTUP_MARKS__?.mark('health_start');
  if (connectionState !== 'connected') {
    setConnectionStatus('connecting');
  }
  try {
    const wasOpen = wsIsOpen();
    if (!wasOpen) {
      await authService.ws.open();
      const restored = await ensureSessionAfterWsReconnect();
      if (!restored) {
        connectionStatusText = '';
        setConnectionStatus('disconnected');
        return;
      }
    }
    if (authService.environmentGeneration !== authService.ws.connectionGeneration || !authService.serverEnvironment) await authService.getServerEnvironment();
    const pingResp = await authService.ws.request('Ping', { ts: Date.now() }, 7000);
    window.__SHINE_STARTUP_MARKS__?.mark('health_ping_done');
    const remoteUiBuildHash = pingResp?.payload?.uiBuildHash || pingResp?.uiBuildHash || '';
    void checkAndReloadIfUiUpdated(remoteUiBuildHash);
    void tryUpdatePwaOnFirstConnectedPing();
    setConnectionStatus('connected');
  } catch {
    connectionStatusText = '';
    setConnectionStatus('disconnected');
  } finally {
    connectionCheckInFlight = false;
  }
}

function startConnectionMonitor() {
  if (state.session.isLocalDemo) {
    setConnectionStatus('connected');
    return;
  }
  if (pingIntervalId) {
    window.clearInterval(pingIntervalId);
    pingIntervalId = null;
  }

  connectionNextRetryAtMs = Date.now() + CONNECTION_CHECK_INTERVAL_MS;
  void checkConnectionHealth();

  pingIntervalId = window.setInterval(() => {
    connectionNextRetryAtMs = Date.now() + CONNECTION_CHECK_INTERVAL_MS;
    if (connectionState === 'disconnected') {
      refreshConnectionUi();
    }
    void checkConnectionHealth();
  }, CONNECTION_CHECK_INTERVAL_MS);
}

function isReconnectAllowedNow() {
  const pageId = getRoute().pageId || '';
  return !PRE_AUTH_PAGES.includes(pageId);
}

function wsIsOpen() {
  const ws = authService?.ws?.ws;
  return !!(ws && ws.readyState === WebSocket.OPEN);
}

function sleep(ms) {
  return new Promise((resolve) => {
    window.setTimeout(resolve, ms);
  });
}

async function waitForSignedDmDecryptContext(timeoutMs = SIGNED_DM_DECRYPT_CONTEXT_WAIT_MS) {
  const startedAtMs = Date.now();
  while ((Date.now() - startedAtMs) < timeoutMs) {
    const login = String(state.session?.login || '').trim();
    const storagePwd = String(state.session?.storagePwdInMemory || '').trim();
    if (login && storagePwd) {
      return { login, storagePwd };
    }
    await sleep(SIGNED_DM_DECRYPT_CONTEXT_POLL_MS);
  }
  return {
    login: String(state.session?.login || '').trim(),
    storagePwd: String(state.session?.storagePwdInMemory || '').trim(),
  };
}

function resolveSignedDmChatId({ parsed, login }) {
  const parsedBlock = parsed || {};
  const messageType = Number(parsedBlock.messageType || 0);
  const fromLogin = String(parsedBlock.fromLogin || '').trim();
  const toLogin = String(parsedBlock.toLogin || '').trim();
  const currentLogin = String(login || '').trim().toLowerCase();

  if (messageType === 1) return normalizeDmChatId(fromLogin);
  if (messageType === 2) return normalizeDmChatId(toLogin);

  if (currentLogin && currentLogin === fromLogin.toLowerCase()) {
    return normalizeDmChatId(toLogin);
  }
  return normalizeDmChatId(fromLogin);
}

async function ensureSessionAfterWsReconnect() {
  if (!state.session.isAuthorized) return true;
  if (wsSessionRestoreInFlight) return wsSessionRestoreInFlight;

  wsSessionRestoreInFlight = (async () => {
    try {
      const resumed = await authService.resumeSession(state.session.login, state.session.sessionId);
      authorizeSession({
        login: resumed.login || state.session.login,
        sessionId: resumed.sessionId || state.session.sessionId,
        storagePwd: resumed.storagePwd || state.session.storagePwdInMemory,
      });
      addAppLogEntry({
        level: 'info',
        source: 'ws-reconnect',
        message: 'Сессия восстановлена после переподключения WS',
      });
      return true;
    } catch (error) {
      if (isSessionInvalidError(error)) {
        await terminateCurrentSession({
          infoMessage: t('remaining.app.your_session_has_expired_please_sign_in_again'),
        });
        return false;
      }
      throw error;
    }
  })().finally(() => {
    wsSessionRestoreInFlight = null;
  });

  return wsSessionRestoreInFlight;
}

// Без инструментов разработчика показываем простой итог отправки, не чаще раза в 30 сек.
let lastCrashNoticeAt = 0;
function showGlobalErrorAlert(title, details = {}, sent = false, reportId = '') {
  if (!isDeveloperToolsEnabled()) {
    const now = Date.now();
    if (now - lastCrashNoticeAt < 30000) return;
    lastCrashNoticeAt = now;
    showToast(sent
      ? t('remaining.app.error_report_received', { id: reportId })
      : t('remaining.app.error_report_not_sent'), { kind: 'error' });
    return;
  }
  const lines = [title];
  if (details.message) lines.push(`Сообщение: ${details.message}`);
  if (details.pageId) lines.push(`Экран: ${details.pageId}`);
  if (details.sourceUrl) lines.push(`Источник: ${details.sourceUrl}`);
  if (Number.isFinite(details.lineNumber)) lines.push(`Строка: ${details.lineNumber}`);
  if (Number.isFinite(details.columnNumber)) lines.push(`Колонка: ${details.columnNumber}`);
  if (details.reasonType) lines.push(`Тип: ${details.reasonType}`);
  if (details.stack) lines.push(`Stack:\n${details.stack}`);
  window.alert(lines.join('\n'));
}

window.addEventListener('error', (event) => {
  const pageId = getRoute().pageId || '';
  addAppLogEntry({
    level: 'error',
    source: 'global_error',
    message: event.message || 'Global JS error',
    details: {
      pageId,
      sourceUrl: event.filename || '',
      line: event.lineno,
      column: event.colno,
      stack: event.error?.stack || '',
    },
  });
  const reportPromise = captureClientError({
    kind: 'global_error',
    message: event.message || 'Global JS error',
    stack: event.error?.stack || '',
    sourceUrl: event.filename || '',
    lineNumber: event.lineno,
    columnNumber: event.colno,
    context: {
      pageId,
    },
  });

  // Кросс-ориджин ошибки приходят как «Script error.» без файла/строки/стека –
  // алертом такие не показываем (в лог и captureClientError выше уже записаны).
  const isOpaqueCrossOriginError = String(event.message || '') === 'Script error.'
    && !event.filename && !(event.error?.stack);
  // Браузер перенёс часть измерений на следующий кадр. Оставляем диагностику без модального окна.
  const deferredResize = !event.error && !event.lineno && !event.colno &&
    (event.message === 'ResizeObserver loop completed with undelivered notifications.' ||
     event.message === 'ResizeObserver loop limit exceeded');
  if (isOpaqueCrossOriginError || deferredResize) return;

  const reportId = getLastClientErrorPayload()?.errorId || '';
  const details = {
    message: event.message || 'Global JS error',
    stack: event.error?.stack || '',
    sourceUrl: event.filename || '',
    lineNumber: event.lineno,
    columnNumber: event.colno,
    pageId,
  };
  if (isDeveloperToolsEnabled()) showGlobalErrorAlert('Поймана глобальная ошибка UI', details);
  else void reportPromise.then((sent) => showGlobalErrorAlert('Ошибка UI', details, sent, reportId));
});

window.addEventListener('unhandledrejection', (event) => {
  const reason = event.reason;
  const pageId = getRoute().pageId || '';
  addAppLogEntry({
    level: 'error',
    source: 'unhandled_rejection',
    message: reason?.message || String(reason || 'Unhandled promise rejection'),
    details: {
      pageId,
      reasonType: reason?.constructor?.name || typeof reason,
      stack: reason?.stack || '',
    },
  });
  const reportPromise = captureClientError({
    kind: 'unhandled_rejection',
    message: reason?.message || String(reason || 'Unhandled promise rejection'),
    stack: reason?.stack || '',
    context: {
      pageId,
      reasonType: reason?.constructor?.name || typeof reason,
    },
  });

  const reportId = getLastClientErrorPayload()?.errorId || '';
  const details = {
    message: reason?.message || String(reason || 'Unhandled promise rejection'),
    stack: reason?.stack || '',
    pageId,
    reasonType: reason?.constructor?.name || typeof reason,
  };
  if (isDeveloperToolsEnabled()) showGlobalErrorAlert('Пойман необработанный Promise reject', details);
  else void reportPromise.then((sent) => showGlobalErrorAlert('Ошибка UI', details, sent, reportId));
});

// BOOT ERROR нужен только до подключения штатных глобальных обработчиков приложения.
window.__SHINE_APP_ERROR_HANDLERS_READY__ = true;

function renderPageFailureFallback(pageId, error) {
  const reportPromise = captureClientError({
    kind: 'page_render_failure',
    message: error?.message || 'Page render failed',
    stack: error?.stack || '',
    context: {
      pageId,
      routeHash: window.location.pathname || '',
    },
  });

  screenEl.innerHTML = '';
  const wrap = document.createElement('section');
  wrap.className = 'stack';

  const card = document.createElement('div');
  card.className = 'card stack channels-status';

  const title = document.createElement('strong');
  title.textContent = t('remaining.app.could_not_display_this_screen');

  const details = document.createElement('p');
  details.className = 'meta-muted';
  details.textContent = t('remaining.app.screen_render', { page: pageId || t('remaining.app.unknown') });

  const reportStatus = document.createElement('p');
  reportStatus.className = 'meta-muted';
  reportStatus.textContent = t('remaining.app.error_report_pending');
  const reportId = getLastClientErrorPayload()?.errorId || '';
  void reportPromise.then((sent) => {
    if (reportStatus.isConnected) reportStatus.textContent = sent
      ? t('remaining.app.error_report_received', { id: reportId })
      : t('remaining.app.error_report_not_sent');
  });

  const retry = document.createElement('button');
  retry.type = 'button';
  retry.className = 'primary-btn';
  retry.textContent = t('remaining.app.retry');
  retry.addEventListener('click', () => renderApp());

  card.append(title, details, reportStatus, retry);
  wrap.append(card);
  screenEl.append(wrap);

  resetManagedScreenClasses();
  screenEl.classList.toggle('no-app-chrome', false);
  if (typeof currentChromeCleanup === 'function') {
    currentChromeCleanup();
    currentChromeCleanup = null;
  }
  clearSlot(topbarEl, '--topbar-height', 'app-shell--has-topbar');
  clearSlot(composerEl, '--composer-height', 'app-shell--has-composer');
  clearSlot(toolbarEl, '--toolbar-height');
  toolbarHeightObserver?.sync?.();
  refreshConnectionUi();
}

function attachPageScrollToBottom(pageId, screen) {
  if (!SCROLL_TO_BOTTOM_PAGE_IDS.has(pageId)) return null;

  return attachScrollToBottomButton({
    scrollContainer: () => screen.querySelector('.dm-chat-wrap') || screenEl,
  });
}

let keyRotationRouteLock = false;

async function redirectToActiveKeyRotationIfNeeded() {
  if (!state.session.isAuthorized || state.session.isLocalDemo) return false;
  try {
    const rotation = await new KeyRotationClient(authService).status();
    const status = String(rotation?.rotationStatus || 'NONE');
    keyRotationRouteLock = status !== 'NONE' && status !== 'COMPLETE';
    if (keyRotationRouteLock && getRoute().pageId !== 'key-rotation-view') {
      navigate('key-rotation-view');
      return true;
    }
  } catch (error) {
    // Бесплатная регистрация не поддерживает ротацию Solana-ключей — это
    // штатный ответ сервера, а не неисправность восстановления сессии.
    if (String(error?.code || '').toUpperCase() === 'KEY_ROTATION_PAID_ONLY') return false;
    console.warn('[key-rotation] status check failed', error);
  }
  return false;
}

function renderApp() {
  pruneDmBanners(state.session.isAuthorized && state.session.sessionId, visibleDmChat());
  // Avoid remounting the composer while an encrypted share upload is in progress.
  if (state.session.isAuthorized && isShareSending()) return;
  // Перемонтирование того же экрана оборвало бы запись или отправку голосового (например,
  // обновление после старта сессии при плохой сети). Ждём конца записи; переход на другой
  // маршрут не откладывается — уход со страницы прерывает запись штатно.
  if (isVoiceRecordingActive() && window.location.pathname === mountedPath) {
    renderDeferredByVoice = true;
    return;
  }
  renderDeferredByVoice = false;
  if (state.session.isAuthorized && !keyRotationRouteLock) {
    checkShareOwner(state.session.login);
    if (activateShare(state.session.login) && window.location.pathname !== '/contacts') { navigate('contacts'); return; }
  }
  if (keyRotationRouteLock && state.session.isAuthorized && getRoute().pageId !== 'key-rotation-view') {
    if (getPendingShare()) finishShare();
    // Нельзя покинуть начатую ротацию через browser back, прямую ссылку или меню.
    navigate('key-rotation-view');
    return;
  }
  syncTrackedRouteHistory(window.location.pathname || '/');
  const route = getRoute();
  if (state.session.isAuthorized) {
    const returnPath = window.sessionStorage.getItem('shine-public-return-path');
    if (!getPendingShare() && returnPath && /^\/shine\//i.test(returnPath)) {
      window.sessionStorage.removeItem('shine-public-return-path');
      navigate(returnPath);
      return;
    }
  }
  const pageId = route.pageId || (state.session.isAuthorized ? 'messages-list' : 'start-view');

  if (!state.session.isAuthorized && !PRE_AUTH_PAGES.includes(pageId) && !GUEST_ALLOWED_PAGES.has(pageId)) {
    if (['channel-donate-view', 'user-relation-manage-view'].includes(pageId) && /^\/shine\//i.test(window.location.pathname)) {
      state.authReturnHash = window.location.pathname;
      navigate('login-view');
      return;
    }
    navigate('start-view');
    return;
  }

  const addingProfile = false; // Multi-profile mode temporarily disabled.
  if (state.session.isAuthorized && PRE_AUTH_PAGES.includes(pageId) && !addingProfile) {
    navigate('messages-list');
    return;
  }

  const page = routes[pageId] || routes['start-view'];
  const showAppChrome = page.pageMeta?.showAppChrome !== false
    && !(pageId === 'language-view' && !state.session.isAuthorized);
  if (typeof currentCleanup === 'function') {
    currentCleanup();
    currentCleanup = null;
  }
  if (typeof currentChromeCleanup === 'function') {
    currentChromeCleanup();
    currentChromeCleanup = null;
  }

  // Сначала полностью очищаем page-owned UI предыдущего маршрута, затем
  // применяем новый shell mode и только после этого монтируем следующий экран.
  screenEl.innerHTML = '';
  resetManagedScreenClasses();
  clearSlot(toolbarEl, '--toolbar-height');
  screenEl.classList.toggle('no-app-chrome', !showAppChrome);
  screenEl.classList.toggle('preauth-flow', PRE_AUTH_PAGES.includes(pageId));
  screenEl.classList.toggle('filled-action-buttons', FILLED_ACTION_BUTTON_PAGE_IDS.has(pageId));
  screenEl.classList.toggle('settings-bordered-actions', SETTINGS_BORDERED_ACTION_PAGE_IDS.has(pageId));

  try {
    const chrome = createChromeController(showAppChrome, page.pageMeta?.shellMode);
    currentChromeCleanup = () => chrome.dispose();
    // Нижняя панель видна везде, кроме экранов с pageMeta.hideToolbar (например, смена ключей).
    if (showAppChrome && !page.pageMeta?.hideToolbar) {
      mountSlot(toolbarEl, '--toolbar-height', renderToolbar(page.pageMeta.id, navigate));
      toolbarHeightObserver?.sync?.();
    }
    const screen = page.render({ route, navigate, chrome });
    if (!(screen instanceof Node)) {
      throw new Error('Page render returned invalid node');
    }

    screenEl.append(screen);
    // Первый экран уже смонтирован. Доступ к нему не зависит от Ping или WebSocket:
    // при запуске без сети заставка иначе навсегда закрывает локальные данные.
    finishInitialConnectionSplash();
    if (!window.__SHINE_STARTUP_MARKS__?.marks.some(item => item.name === 'first_dom_render')) {
      window.__SHINE_STARTUP_MARKS__?.mark('first_dom_render');
    }
    mountedPath = window.location.pathname;
    const pageCleanup = typeof screen.cleanup === 'function' ? screen.cleanup : null;
    const scrollToBottomControl = attachPageScrollToBottom(pageId, screen);
    currentCleanup = () => {
      pageCleanup?.();
      scrollToBottomControl?.cleanup();
    };

    refreshConnectionUi();
  } catch (error) {
    console.error('[renderApp] controlled fallback', error);
    renderPageFailureFallback(pageId, error);
  }
}

function refreshToolbarOnly() {
  const route = getRoute();
  const pageId = route.pageId || (state.session.isAuthorized ? 'messages-list' : 'start-view');
  const page = routes[pageId] || routes['start-view'];
  const showAppChrome = page.pageMeta?.showAppChrome !== false
    && !(pageId === 'language-view' && !state.session.isAuthorized);

  clearSlot(toolbarEl, '--toolbar-height');
  if (showAppChrome && !page.pageMeta?.hideToolbar) {
    mountSlot(toolbarEl, '--toolbar-height', renderToolbar(page.pageMeta.id, navigate));
  }
  toolbarHeightObserver?.sync?.();
  refreshConnectionUi();
}

function refreshUnreadUi() {
  const pageId = getRoute().pageId || '';
  if (pageId === 'messages-list') {
    renderApp();
    return;
  }
  refreshToolbarOnly();
}

async function refreshSessionLists() {
  await refreshSessions();
  window.__SHINE_STARTUP_MARKS__?.mark('sessions_loaded');
  try {
    const contacts = await authService.listContacts();
    setContacts(contacts.contacts || []);
    window.__SHINE_STARTUP_MARKS__?.mark('contacts_loaded');
  } catch {}
}

async function tryAutoLogin() {
  if (state.session.isLocalDemo) return;
  if (!state.session.login || !state.session.sessionId) return;
  try {
    window.__SHINE_STARTUP_MARKS__?.mark('session_connect_start');
    await authService.reconnect(state.entrySettings.shineServer);
    window.__SHINE_STARTUP_MARKS__?.mark('session_socket_ready');
    const resumed = await authService.resumeSession(state.session.login, state.session.sessionId);
    authorizeSession(resumed);
    window.__SHINE_STARTUP_MARKS__?.mark('session_restored');
    await refreshSessionLists();
  } catch (error) {
    window.__SHINE_STARTUP_MARKS__?.mark('session_restore_failed');
    if (isSessionInvalidError(error)) {
      await terminateCurrentSession({
        infoMessage: t('remaining.app.this_session_has_ended_on_this_device_please_sign_in_agai'),
      });
    }
  }
}

async function tryOfflineUnlock() {
  const { login, sessionId } = state.session;
  if (!login || !sessionId || state.session.isLocalDemo) return false;
  try {
    const saved = await loadOfflineSession(login, sessionId);
    if (!saved?.storagePwd) return false;
    await loadEncryptedUserSecrets(login, saved.storagePwd);
    unlockOfflineSession(saved);
    await hydrateMessagesFromStore();
    await startDmOutbox();
    renderApp();
    return true;
  } catch (error) {
    addAppLogEntry({ level: 'warn', source: 'offline-session', message: 'Локальный вход недоступен',
      details: { error: error?.message || 'unknown' } });
    return false;
  }
}

async function ensureSessionRuntimeStarted() {
  if (state.session.isLocalDemo) return;
  if (!state.session.isAuthorized || sessionRuntimeStarted) return;
  sessionRuntimeStarted = true;

  startConnectionMonitor();
  if (state.session.isServerAuthorized) startChannelsPrefetch();

  if (reconnectIntervalId) {
    window.clearInterval(reconnectIntervalId);
    reconnectIntervalId = null;
  }
  reconnectIntervalId = window.setInterval(async () => {
    if (!state.session.isAuthorized) return;
    if (!isReconnectAllowedNow()) return;
    if (wsIsOpen() && authService.ws.isSessionReady()) return;

    try {
      await authService.ws.open();
      const restored = await ensureSessionAfterWsReconnect();
      if (!restored) return;
      addAppLogEntry({
        level: 'info',
        source: 'ws-reconnect',
        message: 'WS переподключен автоматически',
      });
    } catch (error) {
      addAppLogEntry({
        level: 'warn',
        source: 'ws-reconnect',
        message: 'Попытка автопереподключения не удалась',
        details: { error: error?.message || 'unknown' },
      });
    }
  }, 15_000);

  await processPendingCallPushActionIfPossible();
}

export async function init(publicSession = null) {
  window.__SHINE_STARTUP_MARKS__?.mark('app_init_start');
  const shareReady = publicSession ? null : restoreShare();
  const languageReady = initI18n();
  // App остаётся единственным владельцем полного mount/unmount страниц.
  onLanguageChange(() => {
    if (getRoute().pageId !== 'language-view') renderApp();
  });
  applyThemeMode();
  watchSystemTheme();
  if (!publicSession) consumeCallPushActionFromUrlIfAny();
  const initialNotificationOpenPayload = publicSession ? null : consumeNotificationOpenFromUrlIfAny();
  void tryLockPortraitOrientation();

  if (state.session.isLocalDemo) {
    setConnectionStatus('connected');
  }

  addAppLogEntry({
    level: 'info',
    source: 'app',
    message: 'Инициализация UI запущена',
  });

  setSessionResetHandler(() => {
    stopDmOutbox();
    // Keep an incoming share during initial sign-in, but discard a draft bound to a logged-out user.
    checkShareOwner('');
    keyRotationRouteLock = false;
    sessionRuntimeStarted = false;
    pwaPushStarted = false;
    stopChannelsPrefetch();
    startConnectionMonitor();
    clearKeepAliveEntries();
    if (reconnectIntervalId) {
      window.clearInterval(reconnectIntervalId);
      reconnectIntervalId = null;
    }
    navigate('start-view');
  });

  window.addEventListener('shine-key-rotation-active', event => {
    keyRotationRouteLock = Boolean(event.detail?.active);
  });

  setWalletSessionCheck(() => !state.session.isAuthorized || authService.ws.isSessionReady());
  bindSettingsSync();
  setSessionAuthorizedHandler(() => {
    void startSettingsSync();
    void startDmOutbox();
    if (!isLocalPreviewHost() && !pwaPushStarted) {
      pwaPushStarted = true;
      void initPwaPush({ authService, onLog: entry => addAppLogEntry(entry) }).catch(() => { pwaPushStarted = false; });
    }
    startChannelsPrefetch();
    void ensureSessionRuntimeStarted();
    void processPendingCallPushActionIfPossible();
    void redirectToActiveKeyRotationIfNeeded();
  });

  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.addEventListener('message', (event) => {
      const data = event?.data || {};
      if (data.type === 'SHINE_DM_PREVIEW_REQUEST') {
        const port = event.ports?.[0];
        if (!port) return;
        void (async () => {
          let text = '';
          try {
            const { login, sessionId, storagePwdInMemory: storagePwd } = state.session;
            const payload = data.payload || {};
            if (state.session.isAuthorized && dmPreviewTarget(payload, login) && !await isDmPreviewHidden()) {
              const password = storagePwd || (await loadOfflineSession(login, sessionId))?.storagePwd;
              const messages = unreadDmRows(payload.fromLogin).filter(row => row.rawBlobB64)
                .map(row => ({ ...row, blobB64: row.rawBlobB64 }));
              text = await fetchDmPreview({ auth: authService, payload, login, storagePwd: password,
                getDirectMessages: (params) => {
                  if (messages.some(row => row.messageKey === payload.messageKey)) return { messages };
                  // Guard against a concurrent logout/reconnect; never reconnect for a preview.
                  if (state.session.sessionId !== sessionId || !wsIsOpen() || !authService.ws.isSessionReady()) return {};
                  return authService.ws.request('GetDirectMessages', params, 7000, { existingOnly: true })
                    .then(response => response.status === 200 ? response.payload : {});
                } });
              if (state.session.sessionId !== sessionId || !state.session.isAuthorized || await isDmPreviewHidden()) text = '';
            }
          } catch { text = ''; }
          try { port.postMessage({ text }); } catch {} finally { port.close(); }
        })();
        return;
      }
      if (data.type === 'SHINE_CALL_PUSH_ACTION') {
        const action = String(data.action || '').trim().toLowerCase();
        const payload = data.payload || {};
        if (action === 'accept' || action === 'decline') {
          void (async () => {
            const canHandle = await ensurePushTargetProfile(payload, { action });
            if (!canHandle) return;
            if (!isCallPushTargetForCurrentSession(payload)) return;
            savePendingCallPushAction(action, payload);
            await processPendingCallPushActionIfPossible();
          })();
        }
        return;
      }
      if (data.type === 'SHINE_NOTIFICATION_CLICK') {
        void handleNotificationClick(data.payload || {});
        return;
      }
      if (data.type !== 'SHINE_WEB_PUSH_EVENT') return;

      const payload = data.payload || {};
      if (!isCallPushTargetForCurrentSession(payload)) return;
      const kind = String(payload.kind || '').trim();
      const now = Date.now();
      try {
        localStorage.setItem('shine-ui-last-push-at-v1', String(now));
        localStorage.setItem('shine-ui-last-push-payload-v1', JSON.stringify(payload || {}));
        if (kind === 'test_push') {
          localStorage.setItem('shine-ui-last-test-push-status-v1', 'delivered');
          localStorage.setItem('shine-ui-last-test-push-at-v1', String(now));
        }
      } catch {
        // ignore localStorage errors
      }
      addAppLogEntry({
        level: 'info',
        source: 'web-push',
        message: 'Получено push-событие в service worker',
        details: payload,
      });
      if (kind === 'incoming_call' && !payload.stale && state.session.isAuthorized) {
        void handleIncomingCallPush(payload);
      } else if (kind === 'stop_call' && state.session.isAuthorized) {
        void handleStopCallPush(payload);
      }
      window.dispatchEvent(new CustomEvent('shine-push-diagnostics-update', { detail: payload }));
    });
  }

  authService.onEvent('SessionRevoked', async () => {
    await terminateCurrentSession({ notifySessionReset: false });
    window.location.assign('/start');
  });

  authService.onEvent('ForceUiReload', async (evt) => {
    const payload = evt?.payload || {};
    const reason = String(payload.reason || 'server_debug_api').trim() || 'server_debug_api';
    const reloadAfterMs = Number(payload.reloadAfterMs || 700);
    scheduleUiReload({
      source: 'server-ui-reload',
      message: `Сервер запросил обновление UI (${reason})`,
      delayMs: reloadAfterMs,
      activateWaitingWorker: true,
    });
  });

  authService.onEvent('DmDeliveryStateChanged', (evt) => {
    const payload = evt?.payload || {};
    const changed = markOutgoingDeliveryState({
      outgoingKey: payload.outgoingKey,
      baseKey: payload.baseKey,
      deliveryState: payload.deliveryState,
    });
    if (!changed) return;
    window.dispatchEvent(new CustomEvent('shine-dm-delivery-updated', { detail: payload }));
  });

  authService.onEvent('SignedMessageArrived', async (evt) => {
    const payload = evt?.payload || {};
    const messageKey = String(payload.messageKey || '').trim();
    const blobB64 = String(payload.blobB64 || '').trim();
    if (!messageKey || !blobB64) return;

    let parsed;
    try {
      parsed = authService.parseSignedMessageBlob(blobB64);
    } catch (error) {
      addAppLogEntry({
        level: 'warn',
        source: 'signed-dm',
        message: 'Не удалось распарсить входящий signed message',
        details: { messageKey, error: error?.message || 'unknown' },
      });
      return;
    }

    const fromLogin = parsed.fromLogin || '';
    const toLogin = parsed.toLogin || '';
    const messageType = Number(parsed.messageType || 0);
    let shouldAckSessionDelivery = true;
    let text = '';
    let decryptedForPreview = false;
    let sessionLoginForRouting = String(state.session?.login || '').trim();
    if (messageType === 1 || messageType === 2) {
      const decryptContext = await waitForSignedDmDecryptContext();
      if (!decryptContext.login || !decryptContext.storagePwd) {
        shouldAckSessionDelivery = false;
        addAppLogEntry({
          level: 'warn',
          source: 'signed-dm',
          message: 'Отложена обработка DM: decrypt-контекст сессии ещё не готов',
          details: { messageKey, baseKey: parsed.baseKey, messageType },
        });
        return;
      }
      sessionLoginForRouting = decryptContext.login;
      try {
        const decrypted = await authService.decryptSignedMessageContent({
          parsed,
          login: decryptContext.login,
          storagePwd: decryptContext.storagePwd,
        });
        text = String(decrypted?.text || '');
        decryptedForPreview = true;
      } catch (error) {
        text = dmDecryptFallbackText(error);
        addAppLogEntry({
          level: 'warn',
          source: 'signed-dm',
          message: 'Не удалось расшифровать DM',
          details: {
            messageKey,
            baseKey: parsed.baseKey,
            error: error?.message || 'unknown',
            fallbackText: text,
          },
        });
      }
    }
    const chatId = resolveSignedDmChatId({
      parsed,
      login: sessionLoginForRouting,
    });

    let shouldRefreshToolbarUnread = false;

    if (messageType === 1 || messageType === 2) {
      const isIncomingForCurrent = messageType === 1;
      const added = addSignedMessageToChat({
        chatId,
        messageKey,
        baseKey: parsed.baseKey,
        from: isIncomingForCurrent ? 'in' : 'out',
        text,
        messageType,
        unread: isIncomingForCurrent,
        rawBlobB64: blobB64,
        revisionTimeMs: Number(parsed.revisionTimeMs || 0),
        deleted: Boolean(parsed.deleted),
      });
      if (added) {
        addAppLogEntry({
          level: 'info',
          source: 'signed-dm',
          message: isIncomingForCurrent
            ? `Обновлено входящее сообщение от ${fromLogin}`
            : `Синхронизирована исходящая копия в чате ${chatId}`,
          details: { messageKey, baseKey: parsed.baseKey, messageType, revisionTimeMs: parsed.revisionTimeMs || 0, deleted: !!parsed.deleted },
        });
      }
      if (added && isIncomingForCurrent) {
        shouldRefreshToolbarUnread = true;
      }
      // Чат «без звука»: сообщение и счётчик непрочитанных приходят как обычно, уведомление показывается без сигнала.
      if (added && isIncomingForCurrent && !payload.backlog && !parsed.revisionTimeMs && !parsed.deleted) {
        const silent = isDmChatMuted(chatId);
        const parsedText = parseDmTechBlocks(text);
        const suppressHiddenNotification = parsedText.callSummary?.status === 'completed';
        const toLogin = String(state.session.login || payload.toLogin || '').trim();
        const serverUnread = Number(payload.unreadCount);
        const rows = unreadDmRows(chatId);
        const unreadCount = Number.isFinite(serverUnread) && serverUnread > 0
          ? serverUnread : Math.max(1, rows.length);
        const latest = decryptedForPreview && dmPreviewText(text);
        const preview = latest ? rows.slice(-Math.min(3, unreadCount))
          .map(row => dmPreviewText(row.text).replace(/\s+/gu, ' ')).filter(Boolean).join('\n') : '';
        if (document.visibilityState === 'visible') {
          if (visibleDmChat() !== chatId && !suppressHiddenNotification) {
            const sessionId = state.session.sessionId;
            showDmBanner({ id: chatId, login: fromLogin, sessionId, count: unreadCount,
              body: preview || dmUnreadLabel(unreadCount),
              open: () => {
                if (state.session.sessionId === sessionId) navigate('chat/' + encodeURIComponent(fromLogin));
              },
            });
            if (!silent) void playDmSignal({ extended: false });
          }
        } else if (Notification.permission === 'granted' && !suppressHiddenNotification) {
          void notifyHiddenIncomingMessage(
            fromLogin, toLogin, unreadCount, messageKey, Number(payload.notificationVersionMs || 0),
            preview, silent,
          );
        } else if (!silent && !suppressHiddenNotification) {
          void playDmSignal({ extended: true });
        }
      }
    } else if (messageType === 3 || messageType === 4) {
      let refBaseKey = String(payload.receiptRefBaseKey || '').trim();
      if (!refBaseKey) {
        try {
          const ref = parsed.readReceiptPayload || authService.parseReadReceiptPayload(parsed.payloadBytes);
          refBaseKey = `${ref.refFromLogin}|${ref.refToLogin}|${ref.refTimeMs}|${ref.refNonce}`;
        } catch {}
      }
      if (refBaseKey) {
        if (messageType === 3) {
          markOutgoingReadByBaseKey(refBaseKey, Number(parsed.timeMs || 0));
        } else {
          if (markIncomingReadByBaseKey(refBaseKey)) {
            shouldRefreshToolbarUnread = true;
          }
        }
      }
      addAppLogEntry({
        level: 'info',
        source: 'signed-dm',
        message: 'Получено подтверждение прочтения',
        details: { messageKey, baseKey: parsed.baseKey, messageType },
      });
    } else if (messageType === 5 || messageType === 6) {
      const changed = deleteSignedMessageByBaseKey(chatId, parsed.baseKey);
      if (changed) shouldRefreshToolbarUnread = true;
      addAppLogEntry({
        level: 'info',
        source: 'signed-dm',
        message: 'Получено удаление сообщения',
        details: { messageKey, baseKey: parsed.baseKey, messageType, changed },
      });
    } else if (messageType === 7 || messageType === 8) {
      const removed = deleteConversationMessagesBefore(chatId, Number(parsed.timeMs || 0));
      addSignedMessageToChat({
        chatId,
        messageKey,
        baseKey: parsed.baseKey,
        from: messageType === 8 ? 'out' : 'in',
        text: CONVERSATION_CLEAR_NOTICE_TEXT,
        messageType,
        unread: false,
        rawBlobB64: blobB64,
      });
      if (removed > 0) shouldRefreshToolbarUnread = true;
      addAppLogEntry({
        level: 'info',
        source: 'signed-dm',
        message: 'Получено удаление истории переписки',
        details: { messageKey, baseKey: parsed.baseKey, messageType, removed, boundaryTimeMs: Number(parsed.timeMs || 0) },
      });
    }

    if (shouldAckSessionDelivery) {
      try {
        await authService.ackSessionDelivery(messageKey);
      } catch (error) {
        addAppLogEntry({
          level: 'warn',
          source: 'signed-dm',
          message: 'Не удалось отправить ACK доставки по сессии',
          details: { messageKey, error: error?.message || 'unknown' },
        });
      }
    }

    const pageId = getRoute().pageId || '';
    if (pageId === 'chat-view') {
      window.dispatchEvent(new CustomEvent('shine-chat-messages-updated', {
        detail: {
          chatId,
          messageType,
          messageKey,
        },
      }));
      if (shouldRefreshToolbarUnread) {
        refreshToolbarOnly();
      }
    } else if (pageId === 'messages-list' || shouldRefreshToolbarUnread) {
      renderApp();
    }
  });

  authService.onEvent('IncomingCallInvite', async (evt) => {
    try { await handleIncomingCallInvite(evt); } catch {}
  });

  window.addEventListener('shine-unread-state-updated', refreshUnreadUi);

  authService.onEvent('IncomingCallSignal', async (evt) => {
    try { await handleIncomingCallSignal(evt); } catch {}
  });

  authService.onEvent('IncomingSignal', async (evt) => {
    try { await handleIncomingCallSignalViaSendSignal(evt); } catch {}
  });

  authService.onEvent('DebugConnectPrepareResponder', async (evt) => {
    try {
      const p = evt?.payload || {};
      await startDebugConnectionAsResponder({
        runId: p.runId,
        callId: p.callId,
        peerLogin: p.peerLogin,
        peerSessionId: p.peerSessionId,
      });
      addAppLogEntry({
        level: 'info',
        source: 'debug-connect',
        message: 'Получена команда debug responder',
        details: p,
      });
    } catch (error) {
      addAppLogEntry({
        level: 'error',
        source: 'debug-connect',
        message: 'Ошибка запуска debug responder',
        details: { error: error?.message || 'unknown' },
      });
      await authService.reportClientDebug({
        runId: evt?.payload?.runId || '',
        level: 'error',
        message: 'debug_responder_failed',
        details: error?.message || 'unknown',
      });
    }
  });

  authService.onEvent('DebugConnectStartInitiator', async (evt) => {
    try {
      const p = evt?.payload || {};
      await startDebugConnectionAsInitiator({
        runId: p.runId,
        callId: p.callId,
        peerLogin: p.peerLogin,
        peerSessionId: p.peerSessionId,
      });
      addAppLogEntry({
        level: 'info',
        source: 'debug-connect',
        message: 'Получена команда debug initiator',
        details: p,
      });
    } catch (error) {
      addAppLogEntry({
        level: 'error',
        source: 'debug-connect',
        message: 'Ошибка запуска debug initiator',
        details: { error: error?.message || 'unknown' },
      });
      await authService.reportClientDebug({
        runId: evt?.payload?.runId || '',
        level: 'error',
        message: 'debug_initiator_failed',
        details: error?.message || 'unknown',
      });
    }
  });

  // Словари загружаются до первого экрана, без вспышки неправильного языка.
  await languageReady;
  if (publicSession) {
    window.sessionStorage.removeItem('shine-public-return-path');
    authorizeSession(publicSession);
  }
  const shareError = await shareReady;
  if (shareError) showToast(t(`remaining.share.error_${shareError}`), { kind: 'error' });
  if ('serviceWorker' in navigator) {
    void prepareOfflineShell(CURRENT_BUILD_HASH)
      .then(() => {
        window.__SHINE_OFFLINE_READY__ = true;
        const noticeKey = 'shine-offline-ready-notified-build';
        let notified = false;
        try { notified = localStorage.getItem(noticeKey) === CURRENT_BUILD_HASH; } catch {}
        if (!notified) {
          showToast(t('remaining.offline_shell.ready'), { kind: 'success' });
          try { localStorage.setItem(noticeKey, CURRENT_BUILD_HASH); } catch {}
        }
      })
      .catch(error => {
        window.__SHINE_OFFLINE_READY__ = false;
        addAppLogEntry({ level: 'warn', source: 'offline-shell', message: 'Не удалось сохранить приложение для автономной работы',
          details: { error: error?.message || 'unknown' } });
        showToast(t('remaining.offline_shell.failed'), { kind: 'error' });
      });
  }

  // Важно: сначала всегда отрисовываем UI (чтобы не было "чёрного экрана"),
  // а сетевые/авторизационные шаги выполняем фоном.
  if (!window.location.pathname || window.location.pathname === '/' || window.location.pathname === '/index.html') {
    navigate(state.session.isAuthorized ? 'messages-list' : 'start-view');
  }
  renderApp();

  void (async () => {
    try {
      if (publicSession) {
        await hydrateMessagesFromStore();
        startConnectionMonitor();
        startPeriodicUiVersionCheck();
        try { await refreshSessionLists(); }
        catch (error) { console.warn('SHiNE: session lists unavailable', error); }
        return;
      }
      if (!hasUrlEntrySettingsOverride()) await tryOfflineUnlock();
      void ensureSessionRuntimeStarted();
      let urlEntrySettingsReady = true;
      try {
        await applyUrlServerLoginOverrideIfNeeded();
      } catch (error) {
        urlEntrySettingsReady = false;
        addAppLogEntry({
          level: 'warn',
          source: 'entry-settings',
          message: 'Не удалось применить сервер из URL',
          details: { error: error?.message || 'unknown' },
        });
      }
      if (hasUrlEntrySettingsOverride() && !urlEntrySettingsReady) return;
      // Public server info: one UI build for both devnet and mainnet.
      try {
        window.__SHINE_STARTUP_MARKS__?.mark('network_start');
        await authService.reconnect(state.entrySettings.shineServer);
        window.__SHINE_STARTUP_MARKS__?.mark('network_socket_ready');
        await authService.getServerEnvironment();
        window.__SHINE_STARTUP_MARKS__?.mark('server_environment_ready');
      } catch (error) {
        console.warn('Failed to read SHiNE Solana cluster', error);
      }
      await tryAutoLogin();
      if (initialNotificationOpenPayload) {
        await handleNotificationClick(initialNotificationOpenPayload);
      }
      if (state.session.isAuthorized) await hydrateMessagesFromStore();
      if (!state.session.isLocalDemo) {
        startConnectionMonitor();
        startPeriodicUiVersionCheck();
      }
      await ensureSessionRuntimeStarted();
    } finally {
      if (!publicSession) renderApp();
    }
  })();

  window.addEventListener('popstate', (event) => {
    if (event.isTrusted && consumeHistoryLayerPop()) return;
    if (!allowShareNavigation(window.location.pathname)) { restoreSharePath(); return; }
    renderApp();
  });
  onVoiceRecordingIdle(() => {
    if (renderDeferredByVoice) renderApp();
  });
  document.addEventListener('pointerdown', () => {
    void unlockDmAudio();
  }, { passive: true });
  document.addEventListener('keydown', () => {
    void unlockDmAudio();
  }, { passive: true });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState !== 'visible') return pruneDmBanners();
    void tryLockPortraitOrientation();
    void checkConnectionHealth();
  });
  window.addEventListener('orientationchange', () => {
    void tryLockPortraitOrientation();
  });
}

const SESSION_HANDSHAKE_OPS = new Set([
  'AuthChallenge',
  'CreateAuthSession',
  'SessionChallenge',
  'SessionLogin',
]);

authService.ws.setRequestGuard(async (op) => {
  if (op === 'ClientErrorLog' || op === 'GetServerInfo' || SESSION_HANDSHAKE_OPS.has(op)) return;
  if (!state.session.isAuthorized || authService.ws.isSessionReady()) return;
  await ensureSessionAfterWsReconnect();
});
