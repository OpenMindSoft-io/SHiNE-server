import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import {
  isDmFileTransferEnabled,
  setDmFileTransferEnabled,
} from '../services/feature-settings.js';

export const pageMeta = { id: 'advanced-settings-view', get title() { return t('screens.advanced_settings_view.text_001'); } };

function createToggleRow({ id, title, hint, checked }) {
  const label = document.createElement('label');
  label.className = 'card settings-feature-toggle-row';
  label.htmlFor = id;
  label.innerHTML = `
    <span class="settings-feature-toggle-copy">
      <strong class="settings-feature-toggle-title">${title}</strong>
      <span class="settings-feature-toggle-hint">${hint}</span>
    </span>
    <input class="switch" id="${id}" type="checkbox" ${checked ? 'checked' : ''} />
  `;
  return label;
}

export function render({ navigate, chrome }) {
  const screen = document.createElement('section');
  screen.className = 'stack advanced-settings-screen';

  chrome?.setTopbar(createTopBar({
    title: t('screens.advanced_settings_view.text_002'),
    back: { label: '←', onClick: () => navigate('settings-view') },
  }));

  const intro = document.createElement('div');
  intro.className = 'settings-intro';
  intro.innerHTML = `
    <p class="meta-muted">${th('screens.advanced_settings_view.text_007')}</p>
  `;

  const filesRow = createToggleRow({
    id: 'advanced-dm-files',
    title: t('screens.advanced_settings_view.text_004'),
    hint: t('screens.advanced_settings_view.text_006'),
    checked: isDmFileTransferEnabled(),
  });

  const filesInput = filesRow.querySelector('#advanced-dm-files');
  filesInput?.addEventListener('change', () => setDmFileTransferEnabled(filesInput.checked));

  screen.append(intro, filesRow);
  return screen;
}
