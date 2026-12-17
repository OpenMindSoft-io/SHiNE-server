import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { createVisiblePasswordField, createExpandablePasswordTextarea } from '../components/visible-password-field.js';
import { createSecretGenerationOverlay } from '../components/secret-generation-overlay.js';
import {
  authService,
  authorizeSession,
  clearAuthMessages,
  resetRegistrationFlow,
  consumeAuthReturnPage,
  refreshSessions,
  setAuthBusy,
  setAuthError,
  setAuthInfo,
  state,
} from '../state.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import { clearStoredMessages } from '../services/message-store.js';
import { emptyPasswordWords, PASSWORD_MAX_LENGTH } from '../services/password-words.js';

export const pageMeta = { id: 'login-password-view', get title() { return t('screens.login_password_view.text_001'); }, showAppChrome: false };

function setStatus(statusEl, message) {
  statusEl.textContent = message;
  statusEl.style.display = message ? '' : 'none';
}

export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack auth-screen auth-screen--lower';

  clearAuthMessages();

  const login = String(state.loginDraft.login || '').trim();
  if (!login) {
    window.setTimeout(() => navigate('login-view'), 0);
  }

  const panel = document.createElement('section');
  panel.className = 'login-panel stack';

  const title = document.createElement('h1');
  title.className = 'login-panel-title';
  title.textContent = t('screens.login_password_view.text_003');

  const passwordField = document.createElement('label');
  passwordField.className = 'stack';

  const passwordInput = createExpandablePasswordTextarea();
  passwordInput.name = 'shine-login-password';
  passwordInput.autocomplete = 'current-password';
  passwordInput.autocapitalize = 'off';
  passwordInput.spellcheck = false;
  passwordInput.maxLength = PASSWORD_MAX_LENGTH;
  passwordInput.placeholder = t('screens.login_password_view.text_004');
  passwordInput.value = '';

  passwordField.append(createVisiblePasswordField(passwordInput));

  const status = document.createElement('p');
  status.className = 'status-line is-unavailable';
  status.style.display = 'none';

  const enterButton = document.createElement('button');
  enterButton.className = 'primary-btn';
  enterButton.type = 'button';
  enterButton.textContent = t('screens.login_password_view.text_005');

  const actions = document.createElement('div');
  actions.className = 'auth-footer-actions';
  actions.append(enterButton);

  const keyGeneration = createSecretGenerationOverlay();

  const submit = async () => {
    const currentLogin = String(state.loginDraft.login || '').trim();
    const password = String(passwordInput.value || '');
    setStatus(status, '');

    if (!currentLogin) {
      navigate('login-view');
      return;
    }
    if (password.length > PASSWORD_MAX_LENGTH) {
      setStatus(status, t('screens.login_password_view.text_009', { value1: PASSWORD_MAX_LENGTH }));
      return;
    }

    state.loginDraft.password = password;
    state.loginDraft.passwordMode = 'single';
    state.loginDraft.passwordWords = emptyPasswordWords();

    setAuthBusy(true);
    setAuthError('');
    enterButton.disabled = true;

    try {
      authService.resetConnection(state.entrySettings.shineServer, { clearSessionContext: true });

      // Повторная проверка защищает UI от смены access server между первым экраном и входом.
      const resolved = await authService.resolveLoginForAuth(currentLogin);
      if (String(resolved?.resolution || '').toUpperCase() !== 'LOCAL') {
        state.loginDraft.login = String(resolved?.login || currentLogin).trim();
        navigate('login-view');
        return;
      }

      keyGeneration.show();
      await new Promise(resolve => setTimeout(resolve, 40));
      const keyBundle = await authService.derivePasswordKeyBundle(currentLogin, password);
      keyGeneration.hide();

      enterButton.textContent = t('screens.login_password_view.text_006');
      const result = await authService.createAuthSession(currentLogin, keyBundle);

      // В текущей модели оба рабочих ключа всегда сохраняются автоматически.
      // Recovery/root private key остаётся только в памяти этого шага и в key-vault не попадает.
      await authService.persistSelectedKeys(result.login, result.storagePwd, keyBundle);
      await authService.persistSessionMaterial(result.login, result.sessionMaterial);
      await clearStoredMessages(result.login).catch(() => {});

      authorizeSession({
        login: result.login,
        sessionId: result.sessionId,
        storagePwd: result.storagePwd,
      });
      state.loginDraft.login = result.login;
      state.loginDraft.password = '';
      // Clear the actual textarea as soon as login succeeds, before route change.
      passwordInput.clearPasswordField();
      state.loginDraft.passwordMode = 'single';
      state.loginDraft.passwordWords = emptyPasswordWords();
      resetRegistrationFlow();

      await refreshSessions();
      setAuthInfo(t('screens.login_password_view.text_010', { value1: result.login }));
      navigate(consumeAuthReturnPage('profile-view'));
    } catch (error) {
      keyGeneration.hide();
      const message = toUserMessage(error, t('screens.login_password_view.text_008'));
      setAuthError(message);
      setStatus(status, message);
      passwordInput.select();
    } finally {
      setAuthBusy(false);
      enterButton.disabled = false;
      enterButton.textContent = t('screens.login_password_view.text_007');
    }
  };

  enterButton.addEventListener('click', submit);
  passwordInput.addEventListener('keydown', (event) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
      event.preventDefault();
      void submit();
    }
  });

  panel.append(title, passwordField, status, actions);

  screen.append(
    createTopBar({
      title: '',
      back: { label: '←', onClick: () => navigate('login-view') },
    }),
    panel,
    keyGeneration.overlay,
  );

  window.setTimeout(() => { passwordInput.resizePasswordField(); passwordInput.focus(); }, 0);
  return screen;
}
