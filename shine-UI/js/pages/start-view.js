import { t } from '../i18n/index.js';
import { clearStartHint } from '../state.js';
import { createShineWordmark } from '../components/shine-wordmark.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { canInstallPwa, isStandalonePwaMode, promptPwaInstall } from '../services/pwa-install-service.js';

export const pageMeta = { id: 'start-view', get title() { return t('screens.start_view.text_001'); }, showAppChrome: false };

export function render({ navigate }) {
  clearStartHint();

  const screen = document.createElement('section');
  screen.className = 'auth-screen auth-screen--welcome';

  const logoWrap = document.createElement('div');
  logoWrap.className = 'auth-logo-wrap';
  // Сияние каждый раз начинается с новой фазы (периоды — как в preauth.css).
  [83, 7.3, 127, 11.9].forEach((period, i) => {
    logoWrap.style.setProperty(`--halo-phase-${i + 1}`, `${(-Math.random() * period).toFixed(2)}s`);
  });

  const logo = document.createElement('img');
  logo.className = 'auth-logo';
  logo.src = './img/logo.svg';
  logo.alt = t('screens.start_view.text_002');
  logoWrap.append(logo);

  const brandBlock = document.createElement('div');
  brandBlock.className = 'stack auth-brand-block';

  const title = document.createElement('h1');
  title.className = 'auth-brand';
  title.append(createShineWordmark());

  const siteName = document.createElement('p');
  siteName.className = 'meta-muted auth-site-name';
  siteName.textContent = window.location.host || window.location.hostname || 'shineup.me';

  brandBlock.append(title, siteName);

  const actions = document.createElement('div');
  actions.className = 'auth-actions shine-actions';

  const loginButton = document.createElement('button');
  loginButton.className = 'shine-btn shine-btn--primary';
  loginButton.type = 'button';
  loginButton.textContent = t('screens.start_view.text_003');
  loginButton.addEventListener('click', () => navigate('login-view'));

  const registerButton = document.createElement('button');
  registerButton.className = 'secondary-btn shine-btn--register';
  registerButton.type = 'button';
  registerButton.textContent = t('screens.start_view.text_004');
  registerButton.addEventListener('click', () => navigate('registration-intro-view'));

  const installGuideButton = document.createElement('button');
  installGuideButton.className = 'secondary-btn start-install-guide';
  installGuideButton.type = 'button';
  installGuideButton.textContent = t('screens.start_view.install_guide_button');
  installGuideButton.hidden = isStandalonePwaMode();
  installGuideButton.addEventListener('click', async () => {
    const available = canInstallPwa();
    const install = await confirmDialog({
      title: t('screens.start_view.install_guide_title'),
      text: t('screens.start_view.install_guide_text'),
      confirmLabel: t(available ? 'screens.start_view.install_now' : 'screens.start_view.got_it'),
      cancelLabel: t('screens.start_view.close'),
      infoOnly: !available,
    });
    if (available && install) {
      const result = await promptPwaInstall();
      if (result.outcome === 'accepted') installGuideButton.hidden = true;
    }
  });

  const languageButton = document.createElement('button');
  languageButton.className = 'text-btn start-language-link';
  languageButton.type = 'button';
  languageButton.textContent = t('language.menu');
  languageButton.addEventListener('click', () => {
    sessionStorage.setItem('shine-language-return-page', 'start-view');
    navigate('language-view');
  });

  const settingsButton = document.createElement('button');
  settingsButton.className = 'text-btn start-settings-link';
  settingsButton.type = 'button';
  settingsButton.textContent = t('screens.start_view.text_005');
  settingsButton.addEventListener('click', () => navigate('entry-settings-view'));

  actions.append(loginButton, registerButton, installGuideButton, languageButton, settingsButton);
  screen.append(logoWrap, brandBlock, actions);
  // Экран монтируется сразу после render – тогда и подхватываем анимацию знака с заставки.
  queueMicrotask(() => continueSplashAnimations(logoWrap));
  return screen;
}

// Заставка рисует тот же знак: продолжаем её сияние с той же фазы, чтобы при смене не было скачка.
function continueSplashAnimations(logoWrap) {
  const splashWrap = document.querySelector('#initial-splash .auth-logo-wrap');
  if (!splashWrap || !logoWrap.isConnected) return;
  const keyOf = (animation) => {
    const target = animation.effect?.target;
    const part = target?.classList?.contains('auth-logo') ? 'logo' : 'wrap';
    return `${part}${animation.effect?.pseudoElement || ''}|${animation.animationName || ''}`;
  };
  const source = new Map(splashWrap.getAnimations({ subtree: true }).map((animation) => [keyOf(animation), animation]));
  logoWrap.getAnimations({ subtree: true }).forEach((animation) => {
    const match = source.get(keyOf(animation));
    if (match && match.currentTime != null) animation.currentTime = match.currentTime;
  });
}
