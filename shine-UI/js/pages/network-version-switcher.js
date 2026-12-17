import { t, th } from '../i18n/index.js';
import * as modernNetworkView from './network-view.js';
import * as legacyNetworkView from './network-legacy/network-view.js';
import * as explorerNetworkView from './network-explorer/network-view.js';
import * as explorerCanvasView from './network-canvas-v4/network-view.js';
import { isDeveloperToolsEnabled } from '../services/feature-settings.js';

const NETWORK_VERSION_STORAGE_KEY = 'shine.network.version';
const MODES = new Set(['legacy', 'modern', 'explorer', 'explorer-canvas']);
const DEFAULT_MODE = 'explorer-canvas';

// Нижняя вкладка сбрасывает только исследованный граф V3/V4, не изображения и не V1/V2.
window.addEventListener('shine:network-tab-enter', explorerNetworkView.resetExplorerOnTabEntry);

export const pageMeta = modernNetworkView.pageMeta;

function selectedMode() {
  if (!isDeveloperToolsEnabled()) return DEFAULT_MODE;
  try {
    const saved = window.localStorage.getItem(NETWORK_VERSION_STORAGE_KEY);
    return MODES.has(saved) ? saved : DEFAULT_MODE;
  } catch {
    return DEFAULT_MODE;
  }
}

function saveMode(mode) {
  try {
    window.localStorage.setItem(NETWORK_VERSION_STORAGE_KEY, mode);
  } catch {
    // Браузер может запретить хранилище в приватном режиме: экран всё равно переключается.
  }
}

function createModeSwitcher(mode, navigate) {
  const label = document.createElement('label');
  label.className = 'network-version-switcher network-version-switcher--topbar';
  label.innerHTML = t('screens.network_version_switcher.text_001');

  const select = document.createElement('select');
  select.setAttribute('aria-label', t('screens.network_version_switcher.text_004'));
  select.innerHTML = `
    <option value="legacy">${th('screens.network_version_switcher.text_002')}</option>
    <option value="modern">${th('screens.network_version_switcher.text_003')}</option>
    <option value="explorer">${th('screens.network_version_switcher.text_005')}</option>
    <option value="explorer-canvas">V4 · Canvas</option>
  `;
  select.value = mode;
  select.addEventListener('change', () => {
    const nextMode = MODES.has(select.value) ? select.value : DEFAULT_MODE;
    saveMode(nextMode);
    navigate?.('network-view');
  });
  label.append(select);
  return label;
}

export function render(context = {}) {
  const mode = selectedMode();
  const implementation = mode === 'legacy' ? legacyNetworkView : (mode === 'explorer' ? explorerNetworkView : (mode === 'explorer-canvas' ? explorerCanvasView : modernNetworkView));
  const screen = implementation.render(context);
  screen.classList.add(`network-screen--${mode}`);

  const attachSwitcher = () => {
    const topbarLeft = document.querySelector('#topbar-slot .topbar__left');
    if (!topbarLeft || topbarLeft.querySelector('.network-version-switcher')) return;
    topbarLeft.append(createModeSwitcher(mode, context.navigate));
  };
  if (isDeveloperToolsEnabled()) attachSwitcher();

  const topbarSlot = document.getElementById('topbar-slot');
  const observer = typeof MutationObserver === 'function' && topbarSlot
    ? new MutationObserver(attachSwitcher)
    : null;
  observer?.observe(topbarSlot, { childList: true, subtree: true });

  const pageCleanup = screen.cleanup;
  screen.cleanup = () => {
    observer?.disconnect();
    pageCleanup?.();
  };
  return screen;
}
