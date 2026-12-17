import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';

export const pageMeta = { id: 'remote-addblock-session-view', get title() { return t('screens.my_blockchain_view.text_009'); } };

export function render({ navigate, chrome }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  chrome?.setTopbar(createTopBar({
    title: t('screens.remote_addblock_session_view.external_title'),
    back: { label: '←', onClick: () => navigate('my-blockchain-view') },
  }));
  const card = document.createElement('div');
  card.className = 'card stack';
  const heading = document.createElement('strong');
  heading.textContent = t('screens.remote_addblock_session_view.development_title');
  card.append(heading);
  for (const text of [
    t('screens.remote_addblock_session_view.client_key'),
    t('screens.remote_addblock_session_view.blockchain_key'),
    t('screens.remote_addblock_session_view.external_status'),
  ]) {
    const paragraph = document.createElement('p');
    paragraph.textContent = text;
    card.append(paragraph);
  }
  screen.append(card);
  return screen;
}
