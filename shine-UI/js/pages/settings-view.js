import { getLanguageName, t, th } from '../i18n/index.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { isDeveloperToolsEnabled } from '../services/feature-settings.js';
import { getRegistrationStatus } from '../services/registration-api.js';
import { createTopBar } from '../components/topbar.js';
import { addAppLogEntry, closeSavedProfile, state } from '../state.js';
import { PALETTE_PRESETS, getPaletteSettings, getThemeMode } from '../services/theme-service.js';
import {
  canInstallPwa,
  isStandalonePwaMode,
  onPwaInstallAvailabilityChange,
  promptPwaInstall,
} from '../services/pwa-install-service.js';

export const pageMeta = { id: 'settings-view', get title() { return t('screens.settings_view.text_001'); } };

const THEME_LABELS = { get system() { return t('screens.settings_view.text_026'); }, get light() { return t('screens.settings_view.text_027'); }, get dark() { return t('screens.settings_view.text_028'); } };

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  let isDisposed = false;

  const topbar = createTopBar({
    title: t('screens.settings_view.text_002'),
    back: { label: '←', onClick: () => navigate('profile-view') },
  });
  chrome?.setTopbar(topbar);

  const logoWrap = document.createElement('div');
  logoWrap.className = 'auth-logo-wrap settings-logo-wrap';
  [83, 7.3, 127, 11.9].forEach((period, i) => {
    logoWrap.style.setProperty(`--halo-phase-${i + 1}`, `${(-Math.random() * period).toFixed(2)}s`);
  });
  const logo = document.createElement('img');
  logo.className = 'auth-logo';
  logo.src = './img/logo.svg';
  logo.alt = t('screens.start_view.text_002');
  logoWrap.append(logo);

  // Скрытый вход в «Дополнительные настройки»: пять быстрых нажатий на заголовок.
  let titleTapCount = 0;
  let lastTitleTapAt = 0;
  topbar.querySelector('.topbar__title')?.addEventListener('click', () => {
    const now = Date.now();
    titleTapCount = now - lastTitleTapAt <= 900 ? titleTapCount + 1 : 1;
    lastTitleTapAt = now;
    if (titleTapCount < 5) return;
    titleTapCount = 0;
    navigate('advanced-settings-view');
  });

  // Отдельный скрытый вход в настройки разработчика: пять нажатий на логотип.
  let logoTapCount = 0;
  let lastLogoTapAt = 0;
  logo.addEventListener('click', () => {
    const now = Date.now();
    logoTapCount = now - lastLogoTapAt <= 900 ? logoTapCount + 1 : 1;
    lastLogoTapAt = now;
    if (logoTapCount < 5) return;
    logoTapCount = 0;
    navigate('developer-settings-view');
  });

  const card = document.createElement('div');
  card.className = 'stack settings-sections';
  const row = (id, label, hint) => `<button class="nav-row" type="button" id="${id}"><span class="nav-row__label">${label}</span>${hint ? `<span class="nav-row__hint">${hint}</span>` : ''}</button>`;
  const palette = PALETTE_PRESETS[getPaletteSettings().preset]?.label || '';
  const appearanceHint = t('screens.settings_view.text_023', {
    value1: THEME_LABELS[getThemeMode()] || t('screens.settings_view.text_022'),
    value2: palette ? t('screens.settings_view.text_024', { value1: palette }) : '',
  });
  card.innerHTML = `
    <div class="nav-list" id="settings-account-tier" hidden></div>
    <div class="nav-list">
      ${row('settings-appearance', t('screens.settings_view.text_004'), appearanceHint)}
      ${row('settings-notifications', t('screens.settings_view.text_005'), t('screens.settings_view.text_006'))}
      ${row('settings-application', t('screens.settings_view.text_007'), t('screens.settings_view.text_008'))}
      ${row('settings-language', t('language.menu'), getLanguageName())}
    </div>
    <div class="nav-list">
      ${row('settings-device', t('screens.settings_view.text_009'), t('screens.settings_view.text_010'))}
      ${row('settings-my-blockchain', t('screens.settings_view.text_011'), t('screens.settings_view.text_012'))}
      ${row('settings-access-keys', t('screens.settings_view.text_015'), t('screens.settings_view.text_016'))}
      ${row('settings-about', t('screens.settings_view.text_017'), t('screens.about_app_view.hint'))}
      ${isDeveloperToolsEnabled() ? row('settings-developer', t('screens.developer_settings_view.text_001')) : ''}
    </div>
    <div class="nav-list" id="settings-install-list" hidden></div>
    <div class="nav-list">
      <button class="nav-row nav-row--danger" type="button" id="settings-signout"><span class="nav-row__label">${th('screens.settings_view.text_029')}</span></button>
    </div>
  `;

  // Плашка показывается только FREE_CERT; у всех пользователей с PDA Solana её нет.
  const accountTier = card.querySelector('#settings-account-tier');
  const currentLogin = String(state.session?.login || '');
  if (currentLogin.includes('@')) {
    void getRegistrationStatus(currentLogin).then(info => {
      // Не отображаем устаревший ответ после смены аккаунта или размонтирования экрана.
      if (isDisposed || String(state.session?.login || '') !== currentLogin) return;
      if (info.registrationStatus !== 'FREE_CERT') return;
      const button = document.createElement('button');
      button.id = 'settings-solana-upgrade';
      button.type = 'button';
      button.className = 'nav-row';
      const title = document.createElement('span');
      title.className = 'nav-row__label';
      title.textContent = t('dialogs.modals.settings_view.label_004');
      const hint = document.createElement('span');
      hint.className = 'nav-row__hint';
      hint.textContent = t('dialogs.modals.settings_view.label_005');
      button.append(title, hint);
      button.addEventListener('click', () => navigate('registration-upgrade-view'));
      accountTier.replaceChildren(button);
      accountTier.hidden = false;
    }).catch(() => {
      // Если статус неизвестен, нельзя ошибочно предлагать новую оплату.
    });
  }
  card.querySelector('#settings-appearance').addEventListener('click', () => navigate('appearance-view'));
  card.querySelector('#settings-notifications').addEventListener('click', () => navigate('notification-settings-view'));
  card.querySelector('#settings-application').addEventListener('click', () => navigate('application-settings-view'));
  card.querySelector('#settings-device').addEventListener('click', () => navigate('device-view'));
  card.querySelector('#settings-my-blockchain').addEventListener('click', () => navigate('my-blockchain-view'));
  card.querySelector('#settings-access-keys').addEventListener('click', () => navigate('access-keys-view'));
  card.querySelector('#settings-about').addEventListener('click', () => navigate('about-app-view'));
  card.querySelector('#settings-developer')?.addEventListener('click', () => navigate('developer-settings-view'));
  card.querySelector('#settings-language').addEventListener('click', () => {
    sessionStorage.setItem('shine-language-return-page', 'settings-view');
    navigate('language-view');
  });

  const installList = card.querySelector('#settings-install-list');
  const syncInstallAction = () => {
    const available = !isStandalonePwaMode() && canInstallPwa();
    installList.hidden = !available;
    if (!available) {
      installList.replaceChildren();
      return;
    }
    if (installList.querySelector('#settings-install-pwa')) return;

    installList.innerHTML = row(
      'settings-install-pwa',
      t('screens.settings_view.text_020'),
      t('screens.settings_view.text_021'),
    );
    installList.querySelector('#settings-install-pwa')?.addEventListener('click', async (event) => {
      const button = event.currentTarget;
      button.disabled = true;
      try {
        await promptPwaInstall();
      } finally {
        syncInstallAction();
      }
    });
  };
  const unsubscribeInstallAvailability = onPwaInstallAvailabilityChange(syncInstallAction);
  syncInstallAction();

  const signOutBtn = card.querySelector('#settings-signout');
  signOutBtn.addEventListener('click', async () => {
    const confirmed = await confirmDialog({
      title: t('dialogs.pages.settings_view.title_001'),
      text: t('dialogs.pages.settings_view.text_002'),
      confirmLabel: t('dialogs.pages.settings_view.confirmLabel_003'),
      danger: true,
    });
    if (!confirmed) return;

    signOutBtn.disabled = true;
    try {
      addAppLogEntry({
        level: 'info',
        source: 'session',
        message: t('screens.settings_view.text_003'),
      });
      const result = await closeSavedProfile(state.session.login);
      window.location.assign(result?.nextProfile ? '/profile' : '/start');
    } finally {
      signOutBtn.disabled = false;
    }
  });

  screen.append(logoWrap, card);

  screen.cleanup = () => {
    if (isDisposed) return;
    isDisposed = true;
    unsubscribeInstallAvailability();
  };
  return screen;
}
