import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';

export const pageMeta = { id: 'settings-servers-view', get title() { return t('screens.settings_servers_view.text_001'); } };

export function render({ navigate, chrome }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  chrome?.setTopbar(createTopBar({
    title: t('screens.settings_servers_view.text_002'),
    back: { label: '←', onClick: () => navigate('my-blockchain-view') },
  }));
  const list = document.createElement('div');
  list.className = 'nav-list';
  const entries = [
    [t('screens.settings_servers_view.text_003'), 'access-servers-view'],
    [t('screens.settings_servers_view.text_004'), 'server-settings-view'],
  ];
  for (const [label, pageId] of entries) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'nav-row';
    button.innerHTML = `<span class="nav-row__label">${label}</span>`;
    button.addEventListener('click', () => navigate(pageId));
    list.append(button);
  }
  screen.append(list);
  return screen;
}
