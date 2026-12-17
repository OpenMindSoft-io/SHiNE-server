import { t, th } from '../i18n/index.js';
// UNUSED FOR NOW: настройка дополнительного пароля для подключения другого устройства
// сохранена в коде, но не показывается в активном UI. Текущий UX всегда без пароля.
import { createTopBar } from '../components/topbar.js';
import { createLoadingState } from '../components/feedback.js';
import { authService, setAuthError, setAuthInfo, state } from '../state.js';
import { deriveEspPairingPasswordHash } from '../services/device-pairing-service.js';
import { toUserMessage } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'trusted-device-login-settings-view', get title() { return t('screens.trusted_device_login_settings_view.text_001'); } };

function setStatus(statusEl, message, kind = 'info') {
  statusEl.classList.toggle('is-unavailable', kind === 'error');
  statusEl.classList.toggle('is-available', kind !== 'error');
  statusEl.textContent = message;
  statusEl.style.display = message ? '' : 'none';
}

function describeState(settings) {
  if (!settings?.enabled) return t('screens.trusted_device_login_settings_view.text_016');
  if (settings?.hasPassword) return t('screens.trusted_device_login_settings_view.text_017');
  return t('screens.trusted_device_login_settings_view.text_018');
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  const card = document.createElement('div');
  card.className = 'card stack';

  const summary = document.createElement('div');
  summary.className = 'auth-copy';
  summary.append(createLoadingState({ label: t('screens.trusted_device_login_settings_view.text_002') }));

  const hint = document.createElement('p');
  hint.className = 'meta-muted';
  hint.textContent = t('screens.trusted_device_login_settings_view.text_003');

  const status = document.createElement('p');
  status.className = 'status-line is-unavailable';
  status.style.display = 'none';

  const actions = document.createElement('div');
  actions.className = 'stack trusted-login-actions';

  const enableToggleBtn = document.createElement('button');
  enableToggleBtn.className = 'primary-btn';
  enableToggleBtn.type = 'button';

  const noPasswordBtn = document.createElement('button');
  noPasswordBtn.className = 'secondary-btn';
  noPasswordBtn.type = 'button';
  noPasswordBtn.textContent = t('screens.trusted_device_login_settings_view.text_004');

  const passwordForm = document.createElement('div');
  passwordForm.className = 'stack';
  passwordForm.innerHTML = `
    <label class="stack">
      <span class="field-label">${th('screens.trusted_device_login_settings_view.text_023')}</span>
      <input class="input" id="trusted-login-password" type="password" autocomplete="new-password" placeholder="${th('screens.trusted_device_login_settings_view.text_024')}" />
    </label>
    <label class="stack">
      <span class="field-label">${th('screens.trusted_device_login_settings_view.text_025')}</span>
      <input class="input" id="trusted-login-password-confirm" type="password" autocomplete="new-password" placeholder="${th('screens.trusted_device_login_settings_view.text_026')}" />
    </label>
    <button class="primary-btn" type="button" id="trusted-login-password-save">${th('screens.trusted_device_login_settings_view.text_027')}</button>
  `;

  const passwordInput = passwordForm.querySelector('#trusted-login-password');
  const passwordConfirmInput = passwordForm.querySelector('#trusted-login-password-confirm');
  const savePasswordBtn = passwordForm.querySelector('#trusted-login-password-save');

  card.append(summary, hint, actions, passwordForm, status);

  let settings = { enabled: true, hasPassword: false };
  let busy = false;

  const setBusy = (flag) => {
    busy = flag;
    enableToggleBtn.disabled = flag;
    noPasswordBtn.disabled = flag || !settings.enabled || !settings.hasPassword;
    noPasswordBtn.hidden = !settings.enabled || !settings.hasPassword;
    savePasswordBtn.disabled = flag;
    passwordInput.disabled = flag;
    passwordConfirmInput.disabled = flag;
  };

  const renderUi = () => {
    summary.textContent = describeState(settings);
    enableToggleBtn.textContent = settings.enabled
      ? t('screens.trusted_device_login_settings_view.text_019')
      : t('screens.trusted_device_login_settings_view.text_020');
    enableToggleBtn.className = settings.enabled ? 'destructive-btn' : 'primary-btn';

    actions.innerHTML = '';
    actions.append(enableToggleBtn);
    if (settings.enabled) {
      actions.append(noPasswordBtn);
    }
    passwordForm.style.display = settings.enabled ? '' : 'none';
    noPasswordBtn.disabled = busy || !settings.hasPassword;
    setBusy(busy);
  };

  const reloadSettings = async () => {
    settings = await authService.getTrustedDeviceLoginSettings();
    renderUi();
  };

  enableToggleBtn.addEventListener('click', async () => {
    setStatus(status, '', 'info');
    setBusy(true);
    try {
      settings = await authService.upsertTrustedDeviceLoginSettings({
        enabled: !settings.enabled,
        passwordHash: '',
      });
      renderUi();
      setAuthInfo(settings.enabled
        ? t('screens.trusted_device_login_settings_view.text_021')
        : t('screens.trusted_device_login_settings_view.text_022'));
      setStatus(status, describeState(settings), 'info');
    } catch (error) {
      const message = toUserMessage(error, t('screens.trusted_device_login_settings_view.text_006'));
      setAuthError(message);
      setStatus(status, message, 'error');
    } finally {
      setBusy(false);
    }
  });

  noPasswordBtn.addEventListener('click', async () => {
    setStatus(status, '', 'info');
    setBusy(true);
    try {
      settings = await authService.upsertTrustedDeviceLoginSettings({
        enabled: true,
        passwordHash: '',
      });
      renderUi();
      setAuthInfo(t('screens.trusted_device_login_settings_view.text_007'));
      setStatus(status, t('screens.trusted_device_login_settings_view.text_008'), 'info');
    } catch (error) {
      const message = toUserMessage(error, t('screens.trusted_device_login_settings_view.text_009'));
      setAuthError(message);
      setStatus(status, message, 'error');
    } finally {
      setBusy(false);
    }
  });

  savePasswordBtn.addEventListener('click', async () => {
    setStatus(status, '', 'info');
    const password = String(passwordInput.value || '');
    const confirm = String(passwordConfirmInput.value || '');
    if (!password || !confirm) {
      setStatus(status, t('screens.trusted_device_login_settings_view.text_010'), 'error');
      return;
    }
    if (password !== confirm) {
      setStatus(status, t('screens.trusted_device_login_settings_view.text_011'), 'error');
      return;
    }

    setBusy(true);
    try {
      const finalHash = await deriveEspPairingPasswordHash(
        String(state.session.login || ''),
        password,
      );
      settings = await authService.upsertTrustedDeviceLoginSettings({
        enabled: true,
        passwordHash: finalHash,
      });
      passwordInput.value = '';
      passwordConfirmInput.value = '';
      renderUi();
      setAuthInfo(t('screens.trusted_device_login_settings_view.text_012'));
      setStatus(status, t('screens.trusted_device_login_settings_view.text_013'), 'info');
    } catch (error) {
      const message = toUserMessage(error, t('screens.trusted_device_login_settings_view.text_014'));
      setAuthError(message);
      setStatus(status, message, 'error');
    } finally {
      setBusy(false);
    }
  });

  chrome?.setTopbar(createTopBar({
      title: t('screens.trusted_device_login_settings_view.text_005'),
      back: { label: '←', onClick: () => navigate('device-pairing-view') },
    }));
  screen.append(
    card,
  );

  void reloadSettings().catch((error) => {
    const message = toUserMessage(error, t('screens.trusted_device_login_settings_view.text_015'));
    setAuthError(message);
    setStatus(status, message, 'error');
  });

  return screen;
}
