import { t } from '../i18n/index.js';
import { state } from '../state.js';

export const pageMeta = { id: 'registration-success-view', get title() { return t('screens.registration_success_view.text_001'); }, showAppChrome: false };

export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack signup-success';
  const paid = state.registrationSuccess?.flowType === 'paid';
  const login = state.registrationSuccess?.login || state.session.login || '';
  const symbol = document.createElement('div');
  symbol.className = 'signup-success__check';
  symbol.textContent = '✓';
  const title = document.createElement('h1');
  title.textContent = t('screens.registration_success_view.text_002');
  const lead = document.createElement('p');
  lead.className = 'signup-lead';
  lead.textContent = t('screens.registration_success_view.text_011', { value1: login });
  const card = document.createElement('div');
  card.className = 'signup-success__card';
  const lines = paid ? [
    t('screens.registration_success_view.text_004'),
    t('screens.registration_success_view.text_005'),
    t('screens.registration_success_view.text_006'),
  ] : [
    t('screens.registration_success_view.text_007'),
    t('screens.registration_success_view.text_008'),
    t('screens.registration_success_view.text_009'),
  ];
  for (const item of lines) {
    const p = document.createElement('p');
    p.textContent = `✓ ${item}`;
    card.append(p);
  }
  const warning = document.createElement('div');
  warning.className = 'signup-guidance signup-success__warning';
  warning.innerHTML = t('screens.registration_success_view.text_010');
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'primary-btn signup-next';
  button.textContent = t('screens.registration_success_view.text_003');
  button.addEventListener('click', () => {
    state.registrationSuccess = null;
    navigate('profile-view');
  });
  screen.append(symbol, title, lead, card, warning, button);
  return screen;
}
