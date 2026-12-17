import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { createRegistrationStepper } from '../components/registration-stepper.js';
import { state } from '../state.js';
import { checkRegistrationEmail, startFreeRegistration, confirmFreeRegistration } from '../services/registration-api.js';
import { completeRegistrationLogin } from './registration-payment-view.js';

export const pageMeta = { id: 'registration-email-view', get title() { return t('screens.registration_email_view.text_001'); }, showAppChrome: false };
export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack registration-screen signup-wizard';
  const form = document.createElement('div');
  form.className = 'card stack registration-form signup-wizard__body';
  const draft = state.registrationDraft;
  if (!state.registrationDraft.licensesAccepted) {
    queueMicrotask(() => navigate('registration-licenses-view')); return screen;
  }
  if (![0, 1, 2, 3, 4].includes(draft.accountType) || !draft.preGeneratedKeyBundle) {
    queueMicrotask(() => navigate('register-view')); return screen;
  }

  const title = document.createElement('h1');
  title.className = 'signup-title';
  title.textContent = t('screens.registration_email_view.text_002');
  const lead = document.createElement('p');
  lead.className = 'signup-lead';
  lead.textContent = t('screens.registration_email_view.text_003');
  const inputLabel = document.createElement('label');
  inputLabel.className = 'stack';
  const inputName = document.createElement('span');
  inputName.className = 'field-label';
  inputName.textContent = t('screens.registration_email_view.text_004');
  const input = document.createElement('input');
  input.className = 'input';
  input.type = 'email';
  input.autocomplete = 'email';
  input.placeholder = 'example@gmail.com';
  input.value = draft.email || '';
  inputLabel.append(inputName, input);
  const info = document.createElement('div');
  info.className = 'signup-guidance';
  info.innerHTML = `
    <strong>${th('screens.registration_email_view.text_034')}</strong>
    <p>${th('screens.registration_email_view.text_035')}</p>
    <p>${th('screens.registration_email_view.text_036')}</p>
  `;
  const status = document.createElement('p');
  status.className = 'status-line';
  status.setAttribute('aria-live','polite');
  const next = document.createElement('button');
  next.type = 'button';
  next.className = 'primary-btn signup-next';
  next.textContent = t('screens.registration_email_view.text_005');

  const codeLabel = document.createElement('label');
  codeLabel.className = 'stack';
  const codeHeading = document.createElement('span');
  codeHeading.className = 'field-label';
  codeHeading.textContent = t('screens.registration_email_view.text_006');
  const code = document.createElement('input');
  code.className = 'input signup-code-input';
  code.inputMode = 'numeric';
  code.pattern = '[0-9]*';
  code.placeholder = '000000';
  code.maxLength = 6;
  code.autocomplete = 'one-time-code';
  codeLabel.append(codeHeading, code);
  const codeInfo = document.createElement('p');
  codeInfo.className = 'meta-muted';
  codeInfo.textContent = t('screens.registration_email_view.text_007');
  const confirm = document.createElement('button');
  confirm.type = 'button';
  confirm.className = 'primary-btn signup-next';
  confirm.textContent = t('screens.registration_email_view.text_008');
  const resend = document.createElement('button');
  resend.type = 'button';
  resend.className = 'secondary-btn';
  resend.textContent = t('screens.registration_email_view.text_010');
  const edit = document.createElement('button');
  edit.type = 'button';
  edit.className = 'ghost-btn';
  edit.textContent = t('screens.registration_email_view.text_011');

  form.append(createRegistrationStepper(state.registrationDraft.accountType === 1 ? 5 : 4, state.registrationDraft.accountType === 1 ? 5 : 4), title, lead, inputLabel, info, status, next, codeLabel, codeInfo, confirm, resend, edit);
  let disposed = false;
  let emailRequestId = 0;
  let confirming = false;
  function showCode() {
    inputLabel.hidden = true;
    info.hidden = true;
    next.hidden = true;
    codeLabel.hidden = false;
    codeInfo.hidden = false;
    confirm.hidden = false;
    resend.hidden = false;
    edit.hidden = false;
    lead.textContent = t('screens.registration_email_view.text_032', { value1: draft.email });
  }
  function showEmail() {
    inputLabel.hidden = false;
    info.hidden = false;
    next.hidden = false;
    codeLabel.hidden = true;
    codeInfo.hidden = true;
    confirm.hidden = true;
    resend.hidden = true;
    edit.hidden = true;
    lead.textContent = t('screens.registration_email_view.text_012');
  }
  next.addEventListener('click', async () => {
    if (draft.flowType !== 'free' || !draft.preGeneratedKeyBundle) {
      status.textContent = t('screens.registration_email_view.text_013');
      return;
    }
    const address = input.value.trim();
    if (!input.checkValidity() || !address) { status.textContent = t('screens.registration_email_view.text_014'); return; }
    const requestId = ++emailRequestId;
    next.disabled = true;
    status.textContent = t('screens.registration_email_view.text_015');
    try {
      const available = await checkRegistrationEmail(address);
      if (!available.emailAvailable) {
        if (available.emailStatus === 'DOMAIN_NOT_ALLOWED') {
          throw new Error(t('screens.registration_email_view.text_026'));
        }
        if (available.emailStatus === 'ALREADY_REGISTERED') {
          throw new Error(t('screens.registration_email_view.text_027'));
        }
        throw new Error(t('screens.registration_email_view.text_028'));
      }
      status.textContent = t('screens.registration_email_view.text_016');
      const started = await startFreeRegistration({ fullLogin: draft.login, keyBundle: draft.preGeneratedKeyBundle, email: address });
      if (!screen.isConnected || disposed || requestId !== emailRequestId) return;
      draft.email = address;
      draft.challengeId = started.challengeId;
      draft.challengeExpiresAtMs = started.expiresAtMs;
      showCode();
      status.textContent = t('screens.registration_email_view.text_017');
      code.focus();
    } catch (error) { if (screen.isConnected && !disposed) status.textContent = error.message || t('screens.registration_email_view.text_029'); }
    finally { next.disabled = false; }
  });
  resend.addEventListener('click', async () => {
    resend.disabled = true;
    status.textContent = t('screens.registration_email_view.text_018');
    try {
      const started = await startFreeRegistration({ fullLogin: draft.login, keyBundle: draft.preGeneratedKeyBundle, email: draft.email });
      if (!screen.isConnected || disposed) return;
      draft.challengeId = started.challengeId;
      draft.challengeExpiresAtMs = started.expiresAtMs;
      code.value = '';
      status.textContent = t('screens.registration_email_view.text_019');
    } catch (error) { if (screen.isConnected && !disposed) status.textContent = error.message || t('screens.registration_email_view.text_030'); }
    finally { resend.disabled = false; }
  });
  edit.addEventListener('click', () => {
    emailRequestId += 1;
    draft.challengeId = '';
    draft.challengeExpiresAtMs = 0;
    draft.email = '';
    input.value = '';
    code.value = '';
    status.textContent = '';
    input.setCustomValidity('');
    next.disabled = false;
    showEmail();
    input.focus();
  });
  async function submit() {
    if (confirming) return;
    if (!draft.challengeId) { status.textContent = t('screens.registration_email_view.text_020'); return; }
    if (!/^[0-9]{6}$/.test(code.value.trim())) { status.textContent = t('screens.registration_email_view.text_021'); return; }
    confirming = true;
    confirm.disabled = true;
    status.textContent = t('screens.registration_email_view.text_022');
    try {
      // Подтверждение email идемпотентно на уровне сценария: после первого
      // успешного ответа повторяем только финальный вход, а не AuthChallenge
      // регистрации. Иначе предыдущий CreateAuthSession мог оставить сокет
      // авторизованным, и сервер вернёт ALREADY_AUTHED.
      if (!draft.dataItemId) {
        const result = await confirmFreeRegistration(draft.challengeId, code.value.trim());
        draft.dataItemId = result.dataItemId;
      }
      if (!screen.isConnected || disposed) return;
      status.textContent = t('screens.registration_email_view.text_023');
      await completeRegistrationLogin({ navigate, keyBundle: draft.preGeneratedKeyBundle });
    } catch (error) {
      if (screen.isConnected && !disposed) {
        status.textContent = t('screens.registration_email_view.text_033', { value1: error.message || t('screens.registration_email_view.text_031') });
        // Одна и та же кнопка продолжает завершение: отдельная кнопка Retry
        // создавала два визуально одинаковых действия.
        confirm.textContent = t('screens.registration_email_view.text_009');
      }
    } finally { confirming = false; confirm.disabled = false; }
  }
  confirm.addEventListener('click', submit);
  code.addEventListener('input', () => {
    code.value = code.value.replace(/\D/g, '').slice(0,6);
    confirm.textContent = t('screens.registration_email_view.text_008');
    if (code.value.length === 6) void submit();
  });
  input.addEventListener('input', () => {
    status.textContent = '';
    input.setCustomValidity('');
  });
  if (draft.challengeId && draft.challengeExpiresAtMs > Date.now()) {
    showCode();
    status.textContent = t('screens.registration_email_view.text_024');
  } else {
    showEmail();
  }
  screen.append(createTopBar({ title: t('screens.registration_email_view.text_025'), back: { label: '←', onClick: () => { draft.uiStep = draft.accountType === 1 ? 4 : 3; navigate('register-view'); } } }), form);
  return screen;
}
