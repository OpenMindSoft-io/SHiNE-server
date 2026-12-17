import { t, th } from '../i18n/index.js';
import { openPaletteEditor } from '../components/palette-editor.js';
import { resolveThemeMode } from '../services/theme-service.js';
import { createTopBar } from '../components/topbar.js';
import { openSheet } from '../components/sheet.js';
import { showToast } from '../services/channels-ux.js';
import { addAppLogEntry, authService, state } from '../state.js';
import {
  canInstallPwa,
  isStandalonePwaMode,
  onPwaInstallAvailabilityChange,
  promptPwaInstall,
} from '../services/pwa-install-service.js';
import { initPwaPush } from '../services/pwa-push-service.js';
import { defaultServerAddress, defaultServerHttp } from '../deploy-config.js';
import { isDeveloperToolsEnabled, setDeveloperToolsEnabled } from '../services/feature-settings.js';

export const pageMeta = { id: 'developer-settings-view', get title() { return t('screens.developer_settings_view.text_001'); } };

function formatBuildStamp(rawValue) {
  const value = String(rawValue || '').trim();
  if (!/^\d{14}$/.test(value)) return value;
  return `${value.slice(6, 8)}.${value.slice(4, 6)}.${value.slice(0, 4)}, ${value.slice(8, 10)}:${value.slice(10, 12)}`;
}

function formatVersionForUi(rawValue) {
  const value = String(rawValue || '').trim();
  if (!value) return 'n/a';
  const formatted = formatBuildStamp(value);
  return formatted && formatted !== value ? formatted : value;
}

async function loadServerVersion() {
  try {
    const pingResp = await authService.ws.request('Ping', { ts: Date.now() }, 7000);
    const value = String(pingResp?.payload?.serverVersion || pingResp?.serverVersion || '').trim();
    if (value) return value;
  } catch {
    // ниже — запасной запрос для старого сервера
  }
  const infoResp = await authService.ws.request('GetServerInfo', {});
  return String(infoResp?.payload?.version || '').trim();
}

function openAboutSheet() {
  let disposed = false;
  return openSheet({
    title: t('dialogs.modals.settings_view.label_001'),
    className: 'about-sheet',
    onClose: () => { disposed = true; },
    content: () => {
      const list = document.createElement('div');
      list.className = 'nav-list';
      const rows = [
        [t('dialogs.remaining.pages.settings_view.openaboutsheet.versiya_prilozheniya'), formatVersionForUi(window.__SHINE_CLIENT_VERSION__)],
        [t('dialogs.remaining.pages.settings_view.openaboutsheet.sborka'), formatVersionForUi(window.__SHINE_BUILD_HASH__)],
        [t('dialogs.remaining.pages.settings_view.openaboutsheet.server'), t('dialogs.remaining.pages.settings_view.openaboutsheet.uznayu')],
        [t('dialogs.remaining.pages.settings_view.openaboutsheet.server_dostupa'), String(state.entrySettings?.shineServerLogin || '').trim() || '—'],
      ];
      const values = rows.map(([label, value]) => {
        const row = document.createElement('div');
        row.className = 'nav-row nav-row--static';
        row.innerHTML = '<span class="nav-row__hint"></span><span class="nav-row__label"></span>';
        row.querySelector('.nav-row__hint').textContent = label;
        row.querySelector('.nav-row__label').textContent = value;
        list.append(row);
        return row.querySelector('.nav-row__label');
      });
      void loadServerVersion()
        .then((value) => { if (!disposed) values[2].textContent = formatVersionForUi(value) || '—'; })
        .catch(() => { if (!disposed) values[2].textContent = t('dialogs.modals.settings_view.label_002'); });
      const copy = document.createElement('button');
      copy.type = 'button';
      copy.className = 'secondary-btn about-sheet__copy';
      copy.textContent = t('dialogs.modals.settings_view.label_003');
      copy.addEventListener('click', async () => {
        const text = rows.map(([label], index) => `${label}: ${values[index].textContent}`).join('\n');
        try {
          await navigator.clipboard.writeText(text);
          showToast(t('dialogs.remaining.pages.settings_view.openaboutsheet.svedeniya_skopirovany'));
        } catch {
          showToast(t('dialogs.remaining.pages.settings_view.openaboutsheet.ne_udalos_skopirovat'), { kind: 'error' });
        }
      });
      const box = document.createElement('div');
      box.className = 'stack';
      box.append(list, copy);
      return box;
    },
  });
}

function createDeveloperToolsToggle() {
  const label = document.createElement('label');
  label.className = 'card settings-feature-toggle-row';
  label.htmlFor = 'developer-show-test-functions';
  label.innerHTML = `
    <span class="settings-feature-toggle-copy">
      <strong class="settings-feature-toggle-title">${t('screens.developer_settings_view.text_024')}</strong>
      <span class="settings-feature-toggle-hint">${t('screens.developer_settings_view.text_025')}</span>
    </span>
    <input class="switch" id="developer-show-test-functions" type="checkbox" ${isDeveloperToolsEnabled() ? 'checked' : ''} />
  `;
  const input = label.querySelector('#developer-show-test-functions');
  input?.addEventListener('change', () => setDeveloperToolsEnabled(input.checked));
  return label;
}

async function forceUiUpdateNow() {
  try {
    window.history.replaceState({}, '', '/settings');
    window.dispatchEvent(new PopStateEvent('popstate'));
  } catch {}
  if (!('serviceWorker' in navigator)) {
    window.location.reload();
    return;
  }
  try {
    const registrations = await navigator.serviceWorker.getRegistrations();
    await Promise.all(registrations.map(async (registration) => {
      try { await registration.update(); } catch {}
      if (registration.waiting) {
        try { registration.waiting.postMessage({ type: 'SKIP_WAITING' }); } catch {}
      }
    }));
  } catch {}
  window.setTimeout(() => window.location.reload(), 450);
}

function showClientUpdateHelp() {
  window.alert(
    t('dialogs.final.developer.pwa_refresh_help', { serverAddress: defaultServerAddress, serverUrl: defaultServerHttp })
  );
}

function openUiErrorReportingModal() {
  const root = document.getElementById('modal-root');
  if (!root) return;

  root.innerHTML = `
    <div class="modal" id="settings-ui-error-reporting-modal">
      <div class="modal-card stack">
        <h3 class="modal-title">${t('dialogs.modals.developer_settings_view.label_009')}</h3>
        <p class="meta-muted">${t('dialogs.modals.developer_settings_view.label_010')}</p>
        <div class="form-actions-grid">
          <button class="primary-btn" id="ui-error-reporting-cancel" type="button">${t('dialogs.modals.developer_settings_view.label_006')}</button>
        </div>
      </div>
    </div>
  `;

  const close = () => { root.innerHTML = ''; };
  root.querySelector('#ui-error-reporting-cancel')?.addEventListener('click', close);
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  let aboutSheet = null;

  chrome?.setTopbar(createTopBar({
      title: t('screens.developer_settings_view.text_002'),
      back: { label: '←', onClick: () => navigate('settings-view') },
    }));

  const card = document.createElement('div');
  card.className = 'nav-list settings-developer-card';
  card.innerHTML = `
    <button class="nav-row" type="button" id="settings-theme-editor"><span class="nav-row__label">${th('screens.developer_settings_view.text_014')}</span></button>
    <button class="nav-row" type="button" id="settings-force-ui-update"><span class="nav-row__label">${th('screens.developer_settings_view.text_015')}</span></button>
    <button class="nav-row" type="button" id="settings-force-update-help"><span class="nav-row__label">${th('screens.developer_settings_view.text_016')}</span></button>
    <button class="nav-row" type="button" id="settings-ui-error-reporting"><span class="nav-row__label">${th('screens.developer_settings_view.text_017')}</span></button>
    <button class="nav-row" type="button" id="settings-solana-rpc-check"><span class="nav-row__label">${th('screens.developer_settings_view.text_019')}</span></button>
    <button class="nav-row" type="button" id="settings-app-log"><span class="nav-row__label">${th('screens.developer_settings_view.text_020')}</span></button>
    <button class="nav-row" type="button" id="settings-pwa-diagnostics"><span class="nav-row__label">${th('screens.developer_settings_view.text_021')}</span></button>
    <button class="nav-row" type="button" id="settings-pwa-install"><span class="nav-row__label">${th('screens.developer_settings_view.text_022')}</span></button>
    <button class="nav-row" type="button" id="settings-startup-diagnostics"><span class="nav-row__label">${th('screens.startup_diagnostics.title')}</span></button>
    <button class="nav-row" type="button" id="settings-about"><span class="nav-row__label">${th('screens.settings_view.text_017')}</span><span class="nav-row__hint">${th('screens.settings_view.text_025', { value1: window.__SHINE_CLIENT_VERSION__ || '—' })}</span></button>
  `;

  screen.append(createDeveloperToolsToggle());

  card.querySelector('#settings-theme-editor').addEventListener('click', () => openPaletteEditor({ theme: resolveThemeMode() }));
  const appLogBtn = card.querySelector('#settings-app-log');
  const diagnosticsBtn = card.querySelector('#settings-pwa-diagnostics');
  const pwaInstallBtn = card.querySelector('#settings-pwa-install');
  const forceUpdateBtn = card.querySelector('#settings-force-ui-update');
  const forceUpdateHelpBtn = card.querySelector('#settings-force-update-help');
  const uiErrorReportingBtn = card.querySelector('#settings-ui-error-reporting');
  const solanaRpcCheckBtn = card.querySelector('#settings-solana-rpc-check');
  const aboutBtn = card.querySelector('#settings-about');

  appLogBtn?.addEventListener('click', () => navigate('app-log-view'));
  solanaRpcCheckBtn?.addEventListener('click', () => navigate('solana-rpc-check-view'));
  aboutBtn?.addEventListener('click', () => {
    aboutSheet?.close();
    aboutSheet = openAboutSheet();
  });
  card.querySelector('#settings-startup-diagnostics')?.addEventListener('click', () => navigate('startup-diagnostics-view'));
  diagnosticsBtn?.addEventListener('click', () => navigate('pwa-diagnostics-view'));
  forceUpdateHelpBtn?.addEventListener('click', showClientUpdateHelp);
  uiErrorReportingBtn?.addEventListener('click', openUiErrorReportingModal);

  forceUpdateBtn?.addEventListener('click', async () => {
    forceUpdateBtn.disabled = true;
    try {
      addAppLogEntry({
        level: 'info',
        source: 'ui-update',
        message: t('screens.developer_settings_view.text_003'),
      });
      await forceUiUpdateNow();
    } finally {
      forceUpdateBtn.disabled = false;
    }
  });

  // Меняем только подпись строки: textContent на самой кнопке стирал .nav-row__label, и строка выбивалась по кеглю.
  const setPwaLabel = (text) => {
    const labelEl = pwaInstallBtn.querySelector('.nav-row__label');
    if (labelEl) labelEl.textContent = text;
    else pwaInstallBtn.textContent = text;
  };
  const syncPwaButtonLabel = () => {
    if (isStandalonePwaMode()) {
      setPwaLabel(t('screens.developer_settings_view.text_005'));
      return;
    }
    if (canInstallPwa()) {
      setPwaLabel(t('screens.developer_settings_view.text_006'));
      return;
    }
    setPwaLabel(t('screens.developer_settings_view.text_007'));
  };

  const unsubscribeInstallAvailability = onPwaInstallAvailabilityChange(() => {
    syncPwaButtonLabel();
  });
  syncPwaButtonLabel();

  pwaInstallBtn.addEventListener('click', async () => {
    pwaInstallBtn.disabled = true;
    try {
      await initPwaPush({
        authService,
        onLog: (entry) => addAppLogEntry(entry),
      });

      if (canInstallPwa()) {
        const result = await promptPwaInstall();
        const accepted = result.outcome === 'accepted';
        addAppLogEntry({
          level: 'info',
          source: 'pwa-install',
          message: accepted ? t('screens.developer_settings_view.text_012') : t('screens.developer_settings_view.text_013'),
          details: { outcome: result.outcome || 'unknown' },
        });
        if (accepted) {
          window.alert(t('dialogs.pages.developer_settings_view.alert_001'));
        }
      } else if (!isStandalonePwaMode()) {
        window.alert(t('dialogs.pages.developer_settings_view.alert_002'));
      } else {
        window.alert(t('dialogs.pages.developer_settings_view.alert_003'));
      }
    } catch (error) {
      addAppLogEntry({
        level: 'warn',
        source: 'pwa-install',
        message: t('screens.developer_settings_view.text_004'),
        details: { error: error?.message || 'unknown' },
      });
      window.alert(t('dialogs.pages.developer_settings_view.alert_004', { value1: error?.message || 'unknown' }));
    } finally {
      pwaInstallBtn.disabled = false;
      syncPwaButtonLabel();
    }
  });

  screen.cleanup = () => {
    unsubscribeInstallAvailability();
    aboutSheet?.close();
  };
  screen.append(card);
  return screen;
}
