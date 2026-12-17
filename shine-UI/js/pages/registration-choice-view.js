import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { resetRegistrationFlow, state } from '../state.js';
import { registrationNamespaceOptions, formatRegistrationFee } from '../services/registration-namespace-options.js';
import { getRegistrationNamespaces } from '../services/registration-api.js';

export const pageMeta = { id: 'registration-choice-view', get title() { return t('screens.registration_choice_view.text_001'); }, showAppChrome: false };

export function render({ navigate }) {
  // Экран выбора начинает новую регистрацию. Старый незавершённый черновик
  // нельзя переносить в новый сценарий, особенно после неудачной попытки.
  resetRegistrationFlow();
  const screen = document.createElement('section');
  screen.className = 'stack registration-screen signup-choice';
  const title = document.createElement('h1');
  title.className = 'signup-title';
  title.textContent = t('screens.registration_choice_view.text_002');
  const intro = document.createElement('p');
  intro.className = 'signup-lead';
  intro.textContent = t('screens.registration_choice_view.text_003');

  function card({ type, icon, heading, price, lead, perks, button }) {
    const box = document.createElement('article');
    box.className = `signup-plan signup-plan--${type}`;
    const top = document.createElement('div');
    top.className = 'signup-plan__top';
    const symbol = document.createElement('span');
    symbol.className = 'signup-plan__symbol';
    symbol.textContent = icon;
    const header = document.createElement('div');
    const name = document.createElement('h2');
    name.textContent = heading;
    const cost = document.createElement('p');
    cost.className = 'signup-plan__price';
    cost.textContent = price;
    header.append(name, cost);
    top.append(symbol, header);
    const description = document.createElement('p');
    description.className = 'signup-plan__lead';
    description.textContent = lead;
    const list = document.createElement('ul');
    for (const perk of perks) {
      const li = document.createElement('li');
      li.textContent = perk;
      list.append(li);
    }
    const action = document.createElement('button');
    action.type = 'button';
    action.className = type === 'paid' ? 'primary-btn' : 'secondary-btn';
    action.textContent = button;
    action.addEventListener('click', () => {
      const draft = state.registrationDraft;
      draft.flowType = type;
      draft.uiStep = 1;
      navigate('register-view');
    });
    box.append(top, description, list, action);
    return box;
  }
  const topBar = createTopBar({ title: t('screens.registration_choice_view.text_004'), back: { label: '←', onClick: () => navigate('registration-intro-view') } });
  const plans = document.createElement('div');
  plans.className = 'stack';
  const paidCard = card({
      type: 'paid', icon: '◇', heading: t('screens.registration_choice_view.text_005'),
      price: t('screens.registration_choice_view.price_loading'),
      lead: t('screens.registration_choice_view.text_008'),
      perks: [t('screens.registration_choice_view.text_009'), t('screens.registration_choice_view.text_010'), t('screens.registration_choice_view.text_011')],
      button: t('screens.registration_choice_view.text_012'),
    });
  plans.append(paidCard);
  screen.append(topBar, title, intro, plans);

  // Бесплатная регистрация доступна только если текущий сервер сам объявил
  // привязанный к нему type-2 namespace. При ошибке запроса безопасно оставляем
  // только платный сценарий.
  const paidPrice = paidCard.querySelector('.signup-plan__price');
  void getRegistrationNamespaces().then(({ namespaces }) => {
    if (!screen.isConnected) return;
    const paid = registrationNamespaceOptions(namespaces, 'paid');
    const price = formatRegistrationFee(paid[0]);
    paidPrice.textContent = price === null ? t('screens.registration_choice_view.price_unavailable') : t('screens.registration_choice_view.price_from', { value1: price });
    if (!Array.isArray(namespaces) || !namespaces.some(n => Number(n.type) === 2)) return;
    plans.append(card({
      type: 'free', icon: '♧', heading: t('screens.registration_choice_view.text_006'),
      price: t('screens.registration_choice_view.text_013'),
      lead: t('screens.registration_choice_view.text_014'),
      perks: [t('screens.registration_choice_view.text_015'), t('screens.registration_choice_view.text_016'), t('screens.registration_choice_view.text_017')],
      button: t('screens.registration_choice_view.text_018'),
    }));
  }).catch(() => {
    if (screen.isConnected) paidPrice.textContent = t('screens.registration_choice_view.price_unavailable');
  });
  return screen;
}
