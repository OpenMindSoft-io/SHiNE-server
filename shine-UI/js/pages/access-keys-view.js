import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { navigateUp } from '../router.js';
import { showToast } from '../services/channels-ux.js';

export const pageMeta = { id: 'access-keys-view', get title() { return t('screens.access_keys_view.text_001'); } };

function renderHelp(screen) {
  const tr = key => t(`key_help.${key}`);
  const article = document.createElement('article');
  article.className = 'card stack key-help';
  const add = (tag, value, cls) => {
    const el = document.createElement(tag); el.textContent = value; if (cls) el.className = cls; article.append(el); return el;
  };
  add('h2', tr('architecture'));
  add('p', tr('intro'));
  add('p', tr('derivation'));
  const diagram = document.createElement('div'); diagram.className = 'key-help__diagram';
  for (const label of ['diagram_password', 'diagram_argon', 'diagram_master']) {
    const node = document.createElement('div'); node.className = 'key-help__node'; node.textContent = tr(label); diagram.append(node);
    const arrow = document.createElement('span'); arrow.className = 'key-help__arrow'; arrow.textContent = '↓'; arrow.setAttribute('aria-hidden', 'true'); diagram.append(arrow);
  }
  const branches = document.createElement('div'); branches.className = 'key-help__branches';
  for (const key of ['access', 'blockchain', 'account']) {
    const node = document.createElement('div'); node.className = 'key-help__node'; node.textContent = tr(key); branches.append(node);
  }
  diagram.append(branches); article.append(diagram);
  for (const key of ['access', 'blockchain', 'account', 'public_private']) {
    add('h3', tr(key)); add('p', tr(`${key}_help`));
  }
  screen.append(article);
}

export function render({ navigate, chrome, route }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  if (route?.params?.help) {
    chrome?.setTopbar(createTopBar({ title: t('key_help.title'), back: { onClick: () => navigateUp(parent => ['show-keys-view', 'access-keys-view'].includes(parent.pageId) && !parent.params?.help, 'settings/keys') } }));
    renderHelp(screen);
    return screen;
  }
  chrome?.setTopbar(createTopBar({ title: t('screens.access_keys_view.text_002'), back: { label: '←', onClick: () => navigate('settings-view') } }));
  const actions = document.createElement('div');
  actions.className = 'nav-list';
  actions.innerHTML = `
    <button type="button" class="nav-row" id="access-keys-show"><span class="nav-row__label">${th('screens.access_keys_view.text_003')}</span><span class="nav-row__hint">${th('key_help.show_hint')}</span></button>
    <button type="button" class="nav-row" id="access-keys-rotate"><span class="nav-row__label">${th('screens.access_keys_view.text_005')}</span><span class="nav-row__hint">${th('screens.access_keys_view.text_006')}</span></button>
    <button type="button" class="nav-row" id="access-keys-help"><span class="nav-row__label">${th('key_help.title')}</span></button>
  `;
  actions.querySelector('#access-keys-show').addEventListener('click', () => navigate('show-keys-view'));
  actions.querySelector('#access-keys-rotate').addEventListener('click', () => showToast(t('key_help.temporarily_unavailable'), { kind: 'error' }));
  actions.querySelector('#access-keys-help').addEventListener('click', () => navigate('settings/keys/help'));
  screen.append(actions);
  return screen;
}
