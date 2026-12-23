import { createFileCacheSettings } from '../components/file-cache-settings.js';
import { getFileTransportMode, setFileTransportMode } from '../services/file-transport.js';
import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { getShowCallWarning, setShowCallWarning } from '../services/call-warning-preference.js';
import { getShowPublicHistoryWarning, setShowPublicHistoryWarning } from '../services/public-history-consent.js';

export const pageMeta = { id: 'application-settings-view', get title() { return t('screens.application_settings_view.text_001'); } };

export function render({ navigate, chrome }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  chrome?.setTopbar(createTopBar({
    title: t('screens.application_settings_view.text_002'),
    back: { label: '←', onClick: () => navigate('settings-view') },
  }));
  const section = document.createElement('div');
  section.className = 'nav-list';
  const row = document.createElement('label');
  row.className = 'nav-row nav-row--switch';
  row.innerHTML = `
    <span class="nav-row__text">
      <span class="nav-row__label">${th('screens.application_settings_view.text_003')}</span>
      <span class="nav-row__hint">${th('screens.application_settings_view.text_004')}</span>
    </span>
    <input class="switch" type="checkbox" />
  `;
  const input = row.querySelector('input');
  input.checked = getShowPublicHistoryWarning();
  input.addEventListener('change', () => setShowPublicHistoryWarning(input.checked));
  section.append(row);
  const callRow = document.createElement('label');
  callRow.className = 'nav-row nav-row--switch';
  callRow.innerHTML = `
    <span class="nav-row__text">
      <span class="nav-row__label">${th('screens.application_settings_view.call_warning')}</span>
      <span class="nav-row__hint">${th('screens.application_settings_view.call_hint')}</span>
    </span>
    <input class="switch" type="checkbox" />
  `;
  const callInput = callRow.querySelector('input');
  callInput.checked = getShowCallWarning();
  callInput.addEventListener('change', () => setShowCallWarning(callInput.checked));
  section.append(callRow);
  const fileRow = document.createElement('label');
  fileRow.className = 'nav-row';
  fileRow.innerHTML = `
    <span class="nav-row__text">
      <span class="nav-row__label">${th('screens.application_settings_view.file_transport')}</span>
      <span class="nav-row__hint">${th('screens.application_settings_view.file_transport_hint')}</span>
    </span>
    <select class="select" aria-label="${th('screens.application_settings_view.file_transport')}">
      <option value="auto">${th('screens.application_settings_view.file_transport_auto')}</option>
      <option value="primary">${th('screens.application_settings_view.file_transport_primary')}</option>
      <option value="fallback">${th('screens.application_settings_view.file_transport_fallback')}</option>
    </select>`;
  const fileMode = fileRow.querySelector('select');
  fileMode.value = getFileTransportMode();
  fileMode.addEventListener('change', () => setFileTransportMode(fileMode.value));
  section.append(fileRow);
  screen.append(section, createFileCacheSettings());
  return screen;
}
