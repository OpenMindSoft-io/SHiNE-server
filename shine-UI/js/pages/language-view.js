import { createTopBar } from '../components/topbar.js';
import { saveEntryLanguage, state } from '../state.js';
import { getLanguage, getLanguages, t } from '../i18n/index.js';

export const pageMeta = { id: 'language-view', get title() { return t('screens.language_view.text_001'); } };

function resolveReturnPage() {
  const stored = String(sessionStorage.getItem('shine-language-return-page') || '').trim();
  return stored === 'start-view' ? 'start-view' : 'settings-view';
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack language-screen';
  const returnPage = resolveReturnPage();
  let pendingLanguage = getLanguage();

  const topbar = createTopBar({
      title: t('language.menu'),
      back: { label: '←', onClick: () => {
        sessionStorage.removeItem('shine-language-return-page');
        navigate(returnPage);
      } },
    });
  const embedTopbar = !state.session.isAuthorized;
  if (!embedTopbar) chrome?.setTopbar(topbar);

  const card = document.createElement('div');
  card.className = 'nav-list language-list';
  card.setAttribute('role', 'radiogroup');
  card.setAttribute('aria-label', t('language.selector'));
  getLanguages().forEach(({ code, name: label }) => {
    const row = document.createElement('button');
    row.type = 'button';
    row.className = 'nav-row language-row';
    row.setAttribute('role', 'radio');
    row.setAttribute('aria-checked', String(pendingLanguage === code));
    row.innerHTML = `<span class="nav-row__label"></span>`;
    row.querySelector('.nav-row__label').textContent = label;
    row.addEventListener('click', async () => {
      if (card.dataset.switching === 'true') return;
      card.dataset.switching = 'true';
      const applied = await saveEntryLanguage(code);
      if (!applied) {
        delete card.dataset.switching;
        return;
      }
      pendingLanguage = code;
      sessionStorage.removeItem('shine-language-return-page');
      navigate(returnPage);
    });
    card.append(row);
  });

  if (embedTopbar) screen.append(topbar);
  screen.append(card);
  return screen;
}
