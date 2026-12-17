import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { state } from '../state.js';
import { base64ToBytes, bytesToBase58 } from '../services/crypto-utils.js';
import { extractSeed32FromPkcs8B64 } from '../services/client-key-utils.js';

export const pageMeta = { id: 'registration-draft-keys-view', get title() { return t('screens.registration_draft_keys_view.text_001'); }, showAppChrome: false };

function makeSecretField({ label, value }) {
  const wrap = document.createElement('div');
  wrap.className = 'stack';

  const labelEl = document.createElement('span');
  labelEl.className = 'field-label';
  labelEl.textContent = label;

  const row = document.createElement('div');
  row.className = 'inline-input-row';
  const eyeIcon = `
    <svg class="key-toggle-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <path d="M2.4 12s3.6-6.5 9.6-6.5S21.6 12 21.6 12s-3.6 6.5-9.6 6.5S2.4 12 2.4 12Z" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
      <circle cx="12" cy="12" r="2.9" fill="none" stroke="currentColor" stroke-width="1.8"/>
    </svg>
  `;
  const eyeOffIcon = `
    <svg class="key-toggle-icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
      <path d="M3 4l18 16" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/>
      <path d="M2.4 12s3.6-6.5 9.6-6.5c2.4 0 4.5.8 6.1 1.9" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
      <path d="M21.6 12s-3.6 6.5-9.6 6.5c-2.4 0-4.5-.8-6.1-1.9" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"/>
    </svg>
  `;

  const input = document.createElement('input');
  input.className = 'input key-input';
  input.type = 'password';
  input.readOnly = true;
  input.value = value;

  const toggleBtn = document.createElement('button');
  toggleBtn.className = 'icon-btn key-toggle-btn';
  toggleBtn.type = 'button';
  toggleBtn.innerHTML = eyeOffIcon;
  toggleBtn.setAttribute('aria-label', t('screens.registration_draft_keys_view.text_017'));
  toggleBtn.title = t('screens.registration_draft_keys_view.text_002');
  toggleBtn.addEventListener('click', () => {
    if (input.type === 'password') {
      input.type = 'text';
      toggleBtn.innerHTML = eyeIcon;
      toggleBtn.setAttribute('aria-label', t('screens.registration_draft_keys_view.text_018'));
      toggleBtn.title = t('screens.registration_draft_keys_view.text_003');
    } else {
      input.type = 'password';
      toggleBtn.innerHTML = eyeOffIcon;
      toggleBtn.setAttribute('aria-label', t('screens.registration_draft_keys_view.text_019'));
      toggleBtn.title = t('screens.registration_draft_keys_view.text_004');
    }
  });

  row.append(input, toggleBtn);
  wrap.append(labelEl, row);
  return wrap;
}

function makePublicField({ label, value }) {
  const wrap = document.createElement('div');
  wrap.className = 'stack';

  const labelEl = document.createElement('span');
  labelEl.className = 'field-label';
  labelEl.textContent = label;

  const input = document.createElement('input');
  input.className = 'input key-input';
  input.type = 'text';
  input.readOnly = true;
  input.value = value;

  wrap.append(labelEl, input);
  return wrap;
}

export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  const keyBundle = state.registrationDraft.preGeneratedKeyBundle;

  const card = document.createElement('div');
  card.className = 'card stack';

  if (!keyBundle) {
    const msg = document.createElement('p');
    msg.className = 'status-line is-unavailable';
    msg.textContent = t('screens.registration_draft_keys_view.text_005');
    card.append(msg);
  } else {
    const warning = document.createElement('p');
    warning.className = 'meta-muted';
    warning.textContent =
      t('screens.registration_draft_keys_view.text_006');

    card.append(warning);

    // Master secret
    let secretB58 = '';
    try {
      secretB58 = bytesToBase58(base64ToBytes(keyBundle.masterSecretB64));
    } catch {
      secretB58 = t('screens.registration_draft_keys_view.text_016');
    }
    card.append(makeSecretField({ label: t('screens.registration_draft_keys_view.text_007'), value: secretB58 }));

    // Root key
    const rootSep = document.createElement('p');
    rootSep.className = 'field-label';
    rootSep.textContent = 'Root key (recovery)';
    card.append(rootSep);
    card.append(makePublicField({
      label: t('screens.registration_draft_keys_view.text_008'),
      value: bytesToBase58(base64ToBytes(keyBundle.rootPair.publicKeyB64)),
    }));
    card.append(makeSecretField({
      label: t('screens.registration_draft_keys_view.text_009'),
      value: bytesToBase58(extractSeed32FromPkcs8B64(keyBundle.rootPair.privatePkcs8B64)),
    }));

    // Blockchain key
    const bchSep = document.createElement('p');
    bchSep.className = 'field-label';
    bchSep.textContent = 'Blockchain key (= Solana wallet)';
    card.append(bchSep);
    card.append(makePublicField({
      label: t('screens.registration_draft_keys_view.text_010'),
      value: bytesToBase58(base64ToBytes(keyBundle.blockchainPair.publicKeyB64)),
    }));
    card.append(makeSecretField({
      label: t('screens.registration_draft_keys_view.text_011'),
      value: bytesToBase58(extractSeed32FromPkcs8B64(keyBundle.blockchainPair.privatePkcs8B64)),
    }));

    // Client key
    const devSep = document.createElement('p');
    devSep.className = 'field-label';
    devSep.textContent = 'Client key';
    card.append(devSep);
    card.append(makePublicField({
      label: t('screens.registration_draft_keys_view.text_012'),
      value: bytesToBase58(base64ToBytes(keyBundle.clientPair.publicKeyB64)),
    }));
    card.append(makeSecretField({
      label: t('screens.registration_draft_keys_view.text_013'),
      value: bytesToBase58(extractSeed32FromPkcs8B64(keyBundle.clientPair.privatePkcs8B64)),
    }));
  }

  const actions = document.createElement('div');
  actions.className = 'auth-footer-actions';

  const backButton = document.createElement('button');
  backButton.className = 'ghost-btn';
  backButton.type = 'button';
  backButton.textContent = t('screens.registration_draft_keys_view.text_014');
  backButton.addEventListener('click', () => navigate('registration-payment-view'));

  actions.append(backButton);

  screen.append(
    createTopBar({
      title: t('screens.registration_draft_keys_view.text_015'),
      back: { label: '←', onClick: () => navigate('registration-payment-view') },
    }),
    card,
    actions,
  );

  return screen;
}
