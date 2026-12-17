import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';

export const pageMeta = { id: 'registration-intro-view', get title() { return t('screens.registration_intro_view.text_001'); }, showAppChrome: false };

export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack registration-screen signup-intro';

  const hero = document.createElement('div');
  hero.className = 'signup-intro__hero';
  const artwork = document.createElement('img');
  artwork.className = 'signup-intro__artwork';
  artwork.src = './img/registration-sunrise-space.png';
  artwork.alt = t('screens.registration_intro_view.text_002');
  const brand = document.createElement('div');
  brand.className = 'signup-intro__brand';
  const logo = document.createElement('img');
  logo.src = './img/logo.svg';
  logo.alt = t('screens.registration_intro_view.text_003');
  const title = document.createElement('div');
  title.className = 'signup-intro__wordmark';
  title.textContent = t('screens.registration_intro_view.text_004');
  brand.append(logo, title);
  hero.append(artwork, brand);

  const heading = document.createElement('h1');
  heading.className = 'signup-title';
  heading.textContent = t('screens.registration_intro_view.text_005');
  const intro = document.createElement('p');
  intro.className = 'signup-lead';
  intro.textContent = t('screens.registration_intro_view.text_006');

  const benefits = document.createElement('div');
  benefits.className = 'signup-benefits';
  const items = [
    ['◇', t('screens.registration_intro_view.text_009'), t('screens.registration_intro_view.text_010')],
    ['☆', t('screens.registration_intro_view.text_011'), t('screens.registration_intro_view.text_012')],
    ['⦿', t('screens.registration_intro_view.text_013'), t('screens.registration_intro_view.text_014')],
    ['∞', t('screens.registration_intro_view.text_015'), t('screens.registration_intro_view.text_016')],
  ];
  for (const [icon, label, detail] of items) {
    const item = document.createElement('div');
    item.className = 'signup-benefit';
    const iconEl = document.createElement('span');
    iconEl.className = 'signup-benefit__icon';
    iconEl.textContent = icon;
    const copy = document.createElement('div');
    const strong = document.createElement('strong');
    strong.textContent = label;
    const p = document.createElement('p');
    p.textContent = detail;
    copy.append(strong, p);
    item.append(iconEl, copy);
    benefits.append(item);
  }
  const action = document.createElement('button');
  action.type = 'button';
  action.className = 'primary-btn signup-next';
  action.textContent = t('screens.registration_intro_view.text_007');
  action.addEventListener('click', () => navigate('registration-choice-view'));
  screen.append(createTopBar({ title: t('screens.registration_intro_view.text_008'), back: { label: '←', onClick: () => navigate('start-view') } }), hero, heading, intro, benefits, action);
  return screen;
}
