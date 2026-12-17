import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { authService, state } from '../state.js';
import { base64ToBytes, bytesToBase58, publicKeyB64FromPkcs8Ed25519 } from '../services/crypto-utils.js';
import { loadEncryptedUserSecrets } from '../services/key-vault.js';
import { resolveShineServerByServerLogin } from '../services/shine-server-resolver.js';
import { readShineUserPda, updateShineUserPdaOnSolana } from '../services/shine-user-pda-service.js';
import { getTopupSiteUrl } from '../services/solana-wallet-service.js';
import { actionErrorText } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'access-servers-view', get title() { return t('screens.access_servers_view.text_001'); } };
const MAX_ACCESS_SERVERS = 1;

function escapeHtml(value) {
  return String(value || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function normalizeLogin(value) {
  return String(value || '').trim().toLowerCase();
}

function equalBytes(a, b) {
  const left = a instanceof Uint8Array ? a : new Uint8Array(a || []);
  const right = b instanceof Uint8Array ? b : new Uint8Array(b || []);
  if (left.length !== right.length) return false;
  for (let i = 0; i < left.length; i += 1) {
    if (left[i] !== right[i]) return false;
  }
  return true;
}

function uniqueLogins(values) {
  const seen = new Set();
  const result = [];
  (Array.isArray(values) ? values : []).forEach((value) => {
    const login = normalizeLogin(value);
    if (!login || seen.has(login)) return;
    seen.add(login);
    result.push(login);
    if (result.length >= MAX_ACCESS_SERVERS) return;
  });
  return result.slice(0, MAX_ACCESS_SERVERS);
}

function shortenSignature(value) {
  const text = String(value || '').trim();
  if (text.length <= 16) return text;
  return `${text.slice(0, 8)}...${text.slice(-8)}`;
}

function isInsufficientFundsForRentError(error) {
  const text = [
    error?.message,
    error?.transactionMessage,
    Array.isArray(error?.logs) ? error.logs.join('\n') : '',
    Array.isArray(error?.transactionLogs) ? error.transactionLogs.join('\n') : '',
    Array.isArray(error?.simulationLogs) ? error.simulationLogs.join('\n') : '',
  ].filter(Boolean).join('\n').toLowerCase();
  return text.includes('insufficient funds') && text.includes('rent');
}

function clientAddressFromPublicB64(publicKeyB64) {
  const bytes = base64ToBytes(publicKeyB64);
  if (bytes.length !== 32) throw new Error(t('screens.access_servers_view.text_006'));
  return bytesToBase58(bytes);
}

async function clientAddressFromPrivatePkcs8(privatePkcs8B64) {
  return clientAddressFromPublicB64(await publicKeyB64FromPkcs8Ed25519(privatePkcs8B64));
}

function createConfirmModal() {
  const root = document.getElementById('modal-root');
  if (!(root instanceof HTMLElement)) return null;

  let onConfirm = null;
  let onCancel = null;

  const close = () => {
    root.innerHTML = '';
    onConfirm = null;
    onCancel = null;
  };

  return {
    open({
      title,
      text,
      note = '',
      confirmLabel = t('dialogs.remaining.pages.access_servers_view.createconfirmmodal.da'),
      cancelLabel = t('dialogs.remaining.pages.access_servers_view.createconfirmmodal.net'),
      onConfirm: confirmHandler,
      onCancel: cancelHandler,
    }) {
      root.innerHTML = `
        <div class="modal" id="access-servers-confirm-modal">
          <div class="modal-card stack">
            <h3 class="modal-title" id="access-servers-dialog-title"></h3>
            <p class="meta-muted" id="access-servers-dialog-text" style="white-space:pre-wrap; line-height:1.45;"></p>
            <p class="meta-muted" id="access-servers-dialog-note"${note ? '' : ' hidden'} style="white-space:pre-wrap; line-height:1.45;"></p>
            <div class="auth-footer-actions">
              <button class="ghost-btn" type="button" id="access-servers-dialog-cancel"></button>
              <button class="primary-btn" type="button" id="access-servers-dialog-confirm"></button>
            </div>
          </div>
        </div>
      `;
      const modal = root.querySelector('#access-servers-confirm-modal');
      const titleEl = root.querySelector('#access-servers-dialog-title');
      const textEl = root.querySelector('#access-servers-dialog-text');
      const noteEl = root.querySelector('#access-servers-dialog-note');
      const cancelBtn = root.querySelector('#access-servers-dialog-cancel');
      const confirmBtn = root.querySelector('#access-servers-dialog-confirm');
      if (!(modal instanceof HTMLElement)
        || !(titleEl instanceof HTMLElement)
        || !(textEl instanceof HTMLElement)
        || !(noteEl instanceof HTMLElement)
        || !(cancelBtn instanceof HTMLButtonElement)
        || !(confirmBtn instanceof HTMLButtonElement)) {
        close();
        return;
      }

      titleEl.textContent = String(title || t('dialogs.modals.access_servers_view.label_006'));
      textEl.textContent = String(text || '');
      if (note) {
        noteEl.hidden = false;
        noteEl.textContent = String(note);
      } else {
        noteEl.hidden = true;
        noteEl.textContent = '';
      }
      cancelBtn.textContent = String(cancelLabel || t('dialogs.modals.access_servers_view.label_007'));
      confirmBtn.textContent = String(confirmLabel || t('dialogs.modals.access_servers_view.label_008'));
      onConfirm = confirmHandler || null;
      onCancel = cancelHandler || null;

      modal.addEventListener('click', (event) => {
        if (event.target === modal) close();
      });
      cancelBtn.addEventListener('click', async () => {
        const handler = onCancel;
        close();
        if (typeof handler === 'function') await handler();
      });
      confirmBtn.addEventListener('click', async () => {
        const handler = onConfirm;
        close();
        if (typeof handler === 'function') await handler();
      });
    },
    destroy() {
      close();
    },
  };
}

function createPasswordModal() {
  const root = document.getElementById('modal-root');
  if (!(root instanceof HTMLElement)) return null;

  return {
    open({ title, text, note = '' }) {
      root.innerHTML = `
        <div class="modal" id="access-servers-password-modal">
          <div class="modal-card stack">
            <h3 class="modal-title" id="access-servers-password-title"></h3>
            <p class="meta-muted" id="access-servers-password-text" style="white-space:pre-wrap; line-height:1.45;"></p>
            <p class="meta-muted" id="access-servers-password-note"${note ? '' : ' hidden'} style="white-space:pre-wrap; line-height:1.45;"></p>
            <label class="stack" style="gap:0.35rem;">
              <span class="field-label">${t('dialogs.modals.access_servers_view.label_002')}</span>
              <input class="input" id="access-servers-password-input" type="password" autocomplete="current-password" placeholder="${t('dialogs.modals.access_servers_view.label_001')}" />
            </label>
            <p class="meta-muted">${t('dialogs.modals.access_servers_view.label_003')}</p>
            <div class="form-actions-grid">
              <button class="secondary-btn" type="button" id="access-servers-password-cancel">${t('dialogs.modals.access_servers_view.label_004')}</button>
              <button class="primary-btn" type="button" id="access-servers-password-confirm">${t('dialogs.modals.access_servers_view.label_005')}</button>
            </div>
          </div>
        </div>
      `;

      return new Promise((resolve) => {
        const modal = root.querySelector('#access-servers-password-modal');
        const titleEl = root.querySelector('#access-servers-password-title');
        const textEl = root.querySelector('#access-servers-password-text');
        const noteEl = root.querySelector('#access-servers-password-note');
        const inputEl = root.querySelector('#access-servers-password-input');
        const cancelBtn = root.querySelector('#access-servers-password-cancel');
        const confirmBtn = root.querySelector('#access-servers-password-confirm');
        if (!(modal instanceof HTMLElement)
          || !(titleEl instanceof HTMLElement)
          || !(textEl instanceof HTMLElement)
          || !(noteEl instanceof HTMLElement)
          || !(inputEl instanceof HTMLInputElement)
          || !(cancelBtn instanceof HTMLButtonElement)
          || !(confirmBtn instanceof HTMLButtonElement)) {
          root.innerHTML = '';
          resolve(null);
          return;
        }

        titleEl.textContent = String(title || t('dialogs.modals.access_servers_view.label_001'));
        textEl.textContent = String(text || '');
        if (note) {
          noteEl.hidden = false;
          noteEl.textContent = String(note);
        } else {
          noteEl.hidden = true;
          noteEl.textContent = '';
        }

        const close = (result = null) => {
          root.innerHTML = '';
          resolve(result);
        };

        modal.addEventListener('click', (event) => {
          if (event.target === modal) close(null);
        });
        cancelBtn.addEventListener('click', () => close(null));
        inputEl.addEventListener('keydown', (event) => {
          if (event.key === 'Enter') {
            event.preventDefault();
            confirmBtn.click();
          }
        });
        confirmBtn.addEventListener('click', () => {
          const password = String(inputEl.value || '');
          if (!password.trim()) {
            inputEl.focus();
            return;
          }
          close({ password });
        });
        window.setTimeout(() => inputEl.focus(), 0);
      });
    },
    destroy() {
      root.innerHTML = '';
    },
  };
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  const sessionLogin = normalizeLogin(state.session.login);
  const solanaEndpoint = String(state.entrySettings.solanaServer || '').trim();
  const storagePwd = String(state.session.storagePwdInMemory || '').trim();

  let disposed = false;
  let operationBusy = false;
  let currentAccessServers = [];
  let selectedCandidate = null;
  let suggestionsLoading = false;

  const confirmModal = createConfirmModal();
  const passwordModal = createPasswordModal();

  const introCard = document.createElement('div');
  introCard.className = 'settings-intro';
  introCard.innerHTML = `
    <strong>${th('screens.access_servers_view.text_020')}</strong>
    <p class="meta-muted">${th('screens.access_servers_view.text_021')}</p>
    <p class="meta-muted">${th('screens.access_servers_view.text_022')}</p>
  `;

  const listCard = document.createElement('div');
  listCard.className = 'card stack';
  const listTitle = document.createElement('p');
  listTitle.className = 'field-label';
  listTitle.textContent = t('dialogs.modals.access_servers_view.label_009');
  const listHint = document.createElement('p');
  listHint.className = 'meta-muted';
  listHint.textContent = sessionLogin
    ? t('screens.access_servers_view.text_017', { value1: sessionLogin })
    : t('screens.access_servers_view.text_003');
  const listBody = document.createElement('div');
  listBody.className = 'stack';
  const listStatus = document.createElement('p');
  listStatus.className = 'meta-muted';
  listStatus.textContent = t('dialogs.modals.access_servers_view.label_010');
  listCard.append(listTitle, listHint, listBody, listStatus);

  const addCard = document.createElement('div');
  addCard.className = 'card stack';
  const addTitle = document.createElement('p');
  addTitle.className = 'field-label';
  addTitle.textContent = t('dialogs.modals.access_servers_view.label_011');
  const addHint = document.createElement('p');
  addHint.className = 'meta-muted';
  addHint.textContent = t('dialogs.modals.access_servers_view.label_012');
  const addInput = document.createElement('input');
  addInput.className = 'input';
  addInput.type = 'text';
  addInput.autocomplete = 'off';
  addInput.placeholder = t('dialogs.modals.access_servers_view.label_013');
  const suggestEl = document.createElement('div');
  suggestEl.className = 'profile-relative-search-suggest';
  suggestEl.hidden = true;
  const addStatus = document.createElement('p');
  addStatus.className = 'meta-muted';
  addStatus.textContent = t('dialogs.modals.access_servers_view.label_014');
  const addButton = document.createElement('button');
  addButton.className = 'primary-btn';
  addButton.type = 'button';
  addButton.textContent = t('dialogs.modals.access_servers_view.label_015');
  addButton.disabled = true;
  addCard.append(addTitle, addHint, addInput, suggestEl, addStatus, addButton);
  addCard.hidden = true;
  const changeServerToggle = document.createElement('button');
  changeServerToggle.type = 'button';
  changeServerToggle.className = 'secondary-btn';
  changeServerToggle.textContent = t('dialogs.modals.access_servers_view.label_016');
  changeServerToggle.setAttribute('aria-expanded', 'false');
  changeServerToggle.addEventListener('click', () => {
    addCard.hidden = !addCard.hidden;
    changeServerToggle.setAttribute('aria-expanded', String(!addCard.hidden));
  });

  const refreshAddButton = () => {
    addButton.disabled = operationBusy
      || (!selectedCandidate && !normalizeLogin(addInput.value));
  };

  const setOperationBusy = (busy) => {
    operationBusy = busy;
    addInput.disabled = busy;
    refreshAddButton();
    listBody.querySelectorAll('button').forEach((button) => {
      button.disabled = busy;
    });
  };

  const setSelectedCandidate = (candidate) => {
    selectedCandidate = candidate;
    refreshAddButton();
    if (candidate) {
      addInput.value = candidate.login;
      addStatus.textContent = t('screens.access_servers_view.text_018', { value1: candidate.login, value2: candidate.url ? ` (${candidate.url})` : '' });
    } else {
      addStatus.textContent = t('dialogs.modals.access_servers_view.label_017');
    }
  };

  const renderServerList = () => {
    listBody.innerHTML = '';
    if (!currentAccessServers.length) {
      const empty = document.createElement('p');
      empty.className = 'meta-muted';
      empty.textContent = t('dialogs.modals.access_servers_view.label_018');
      listBody.append(empty);
      return;
    }

    currentAccessServers.forEach((server) => {
      const row = document.createElement('div');
      row.innerHTML = `
        <span style="display:block; text-align:left;">
          <strong>${escapeHtml(server.login)}</strong>
          <span class="meta-muted" style="display:block; margin-top:0.2rem;">${escapeHtml(server.url || t('screens.access_servers_view.text_007'))}</span>
        </span>
      `;
      listBody.append(row);
    });
  };

  const loadCurrentServers = async () => {
    if (!sessionLogin) {
      currentAccessServers = [];
      renderServerList();
      listStatus.textContent = t('dialogs.modals.access_servers_view.label_019');
      return;
    }
    if (!solanaEndpoint) {
      currentAccessServers = [];
      renderServerList();
      listStatus.textContent = t('dialogs.modals.access_servers_view.label_020');
      return;
    }

    listStatus.textContent = t('dialogs.modals.access_servers_view.label_021');
    try {
      const parsed = await readShineUserPda({ login: sessionLogin, solanaEndpoint });
      const logins = uniqueLogins(parsed?.accessServers);
      const rows = [];
      for (const login of logins) {
        try {
          const resolved = await resolveShineServerByServerLogin({ serverLogin: login, solanaEndpoint });
          rows.push({ login: resolved.serverLogin, url: resolved.httpBase });
        } catch {
          rows.push({ login, url: '' });
        }
      }
      currentAccessServers = rows;
      renderServerList();
      refreshAddButton();
      listStatus.textContent = rows.length
        ? t('screens.access_servers_view.text_004')
        : t('screens.access_servers_view.text_005');
    } catch (error) {
      currentAccessServers = [];
      renderServerList();
      refreshAddButton();
      listStatus.textContent = actionErrorText(t('dialogs.modals.access_servers_view.label_022'), error);
    }
  };

  const renderSuggestions = (items) => {
    suggestEl.innerHTML = '';
    if (!items.length) {
      suggestEl.hidden = true;
      return;
    }
    suggestEl.hidden = false;
    suggestEl.innerHTML = items.map((item) => (
      `<button type="button" class="ui-button profile-relative-suggest-item" data-login="${escapeHtml(item.login)}" data-url="${escapeHtml(item.url || '')}">
        ${escapeHtml(item.login)}
        <span class="meta-muted" style="display:block; margin-top:0.2rem;">${escapeHtml(item.url || t('screens.access_servers_view.text_008'))}</span>
      </button>`
    )).join('');
  };

  const showTopupRequiredStatus = (target, clientAddress) => {
    const address = String(clientAddress || '').trim();
    const topupUrl = address ? getTopupSiteUrl(address) : '/devnet-topup';
    target.innerHTML = `
      <span style="display:block; margin-bottom:0.55rem;">
        ${th('screens.access_servers_view.text_023')}
      </span>
      ${address ? `<span style="display:block; overflow-wrap:anywhere; margin-bottom:0.55rem;">${th('remaining.html_access_servers_view.wallet')}${escapeHtml(address)}</span>` : ''}
      <a class="primary-btn" href="${escapeHtml(topupUrl)}" target="_blank" rel="noopener" style="display:inline-flex; text-decoration:none;">${th('screens.access_servers_view.text_024')}</a>
    `;
  };

  const loadSuggestions = async () => {
    const prefix = normalizeLogin(addInput.value);
    if (suggestionsLoading || prefix.length < 2 || operationBusy) {
      suggestEl.hidden = true;
      suggestEl.innerHTML = '';
      return;
    }
    suggestionsLoading = true;
    try {
      const logins = await authService.searchUsers(prefix, { isServer: true });
      const items = [];
      for (const login of logins.slice(0, 6)) {
        try {
          const resolved = await resolveShineServerByServerLogin({ serverLogin: login, solanaEndpoint });
          items.push({ login: resolved.serverLogin, url: resolved.httpBase });
        } catch {
          // Если server PDA повреждена, не показываем подсказку.
        }
      }
      if (!disposed) renderSuggestions(items);
    } catch (error) {
      if (!disposed) {
        suggestEl.hidden = true;
        suggestEl.innerHTML = '';
        addStatus.textContent = actionErrorText(t('dialogs.modals.access_servers_view.label_023'), error);
      }
    } finally {
      suggestionsLoading = false;
    }
  };

  const resolveAccessServerSigningMaterial = async (currentPda) => {
    if (!sessionLogin) throw new Error(t('screens.access_servers_view.text_009'));
    if (!storagePwd) throw new Error(t('screens.access_servers_view.text_010'));

    let saved = null;
    try {
      saved = await loadEncryptedUserSecrets(sessionLogin, storagePwd);
    } catch {
      saved = null;
    }

    const savedRoot = String(saved?.rootKey || '').trim();
    const savedBlockchain = String(saved?.blockchainKey || '').trim();
    const savedClient = String(saved?.clientKey || '').trim();
    if (savedRoot && savedBlockchain && savedClient) {
      return {
        rootPrivatePkcs8B64: savedRoot,
        blockchainPrivatePkcs8B64: savedBlockchain,
        clientPrivatePkcs8B64: savedClient,
        payerAddress: await clientAddressFromPrivatePkcs8(savedBlockchain),
      };
    }

    const passwordResult = await passwordModal?.open({
      title: t('dialogs.final.server.password_needed_title'),
      text: t('dialogs.final.server.password_needed_text'),
      note: savedClient
        ? t('dialogs.final.server.saved_access_key')
        : t('dialogs.final.server.missing_keys'),
    });
    if (!passwordResult) {
      throw new Error(t('screens.access_servers_view.text_011'));
    }

    const keyBundle = await authService.derivePasswordKeyBundle(sessionLogin, passwordResult.password);
    const derivedBlockchainPublic = base64ToBytes(keyBundle.blockchainPair.publicKeyB64);
    const derivedClientPublic = base64ToBytes(keyBundle.clientPair.publicKeyB64);
    const activeBlockchain = currentPda.forks?.at(-1)?.blockchainKey;
    if (!activeBlockchain || !equalBytes(derivedBlockchainPublic, activeBlockchain)) {
      throw new Error(t('screens.access_servers_view.text_012'));
    }
    if (!equalBytes(derivedClientPublic, currentPda.clientKey)) {
      throw new Error(t('screens.access_servers_view.text_013'));
    }
    if (!equalBytes(base64ToBytes(keyBundle.rootPair.publicKeyB64), currentPda.rootKey)) {
      throw new Error('Root Key не соответствует PDA');
    }

    await authService.persistSelectedKeys(sessionLogin, storagePwd, keyBundle);

    return {
      rootPrivatePkcs8B64: keyBundle.rootPair.privatePkcs8B64,
      blockchainPrivatePkcs8B64: keyBundle.blockchainPair.privatePkcs8B64,
      clientPrivatePkcs8B64: keyBundle.clientPair.privatePkcs8B64,
      payerAddress: clientAddressFromPublicB64(keyBundle.blockchainPair.publicKeyB64),
    };
  };

  const updateAccessServers = async (nextLogins, {
    statusTarget,
    successText,
    inFlightText,
  } = {}) => {
    const target = statusTarget instanceof HTMLElement ? statusTarget : listStatus;
    if (!sessionLogin) throw new Error(t('screens.access_servers_view.text_014'));
    if (!solanaEndpoint) throw new Error(t('screens.access_servers_view.text_015'));
    if (operationBusy) return;

    const normalizedList = uniqueLogins(nextLogins);
    if (normalizedList.length > 1) {
      throw new Error(t('screens.access_servers_view.text_016'));
    }
    setOperationBusy(true);
    target.textContent = String(inFlightText || t('dialogs.modals.access_servers_view.label_024'));
    let signingMaterial = null;
    try {
      const currentPda = await readShineUserPda({ login: sessionLogin, solanaEndpoint });
      signingMaterial = await resolveAccessServerSigningMaterial(currentPda);
      const tx = await updateShineUserPdaOnSolana({
        login: sessionLogin,
        solanaEndpoint,
        rootPrivatePkcs8B64: signingMaterial.rootPrivatePkcs8B64,
        blockchainPrivatePkcs8B64: signingMaterial.blockchainPrivatePkcs8B64,
        clientPrivatePkcs8B64: signingMaterial.clientPrivatePkcs8B64,
        accessServers: normalizedList,
      });
      await loadCurrentServers();
      target.textContent = `${String(successText || t('dialogs.modals.access_servers_view.label_025'))} Tx: ${shortenSignature(tx?.signature)}`;
      setSelectedCandidate(null);
      suggestEl.hidden = true;
      suggestEl.innerHTML = '';
      refreshAddButton();
    } catch (error) {
      if (isInsufficientFundsForRentError(error)) {
        showTopupRequiredStatus(target, signingMaterial?.payerAddress);
      } else {
        target.textContent = actionErrorText(t('dialogs.modals.access_servers_view.label_026'), error);
      }
      throw error;
    } finally {
      setOperationBusy(false);
    }
  };

  addInput.addEventListener('input', () => {
    setSelectedCandidate(null);
    refreshAddButton();
    void loadSuggestions();
  });
  addInput.addEventListener('focus', () => {
    void loadSuggestions();
  });
  suggestEl.addEventListener('click', (event) => {
    const target = event.target instanceof HTMLElement ? event.target.closest('[data-login]') : null;
    if (!(target instanceof HTMLElement)) return;
    setSelectedCandidate({
      login: String(target.dataset.login || ''),
      url: String(target.dataset.url || ''),
    });
    suggestEl.hidden = true;
    suggestEl.innerHTML = '';
  });

  addButton.addEventListener('click', async () => {
    if (operationBusy) return;
    const login = normalizeLogin(selectedCandidate?.login || addInput.value);
    if (!login) {
      setSelectedCandidate(null);
      addStatus.textContent = t('dialogs.modals.access_servers_view.label_027');
      return;
    }
    if (currentAccessServers.some((item) => item.login === login)) {
      addStatus.textContent = t('screens.access_servers_view.text_019', { value1: login });
      return;
    }

    try {
      const resolved = await resolveShineServerByServerLogin({ serverLogin: login, solanaEndpoint });
      confirmModal?.open({
        title: t('dialogs.final.server.change_server_title'),
        text: t('dialogs.final.server.change_server_text', { server: resolved.serverLogin }),
        note: resolved.httpBase
          ? t('dialogs.final.server.server_note_with_address', { url: resolved.httpBase })
          : t('dialogs.final.server.server_note_without_address'),
        onConfirm: async () => {
          const nextList = [resolved.serverLogin];
          try {
            await updateAccessServers(nextList, {
              statusTarget: addStatus,
              successText: t('dialogs.final.server.server_updated', { server: resolved.serverLogin }),
              inFlightText: t('dialogs.final.server.server_updating', { server: resolved.serverLogin }),
            });
          } catch {
            // Сообщение уже показано в статусе.
          }
        },
      });
    } catch (error) {
      addStatus.textContent = actionErrorText(t('dialogs.modals.access_servers_view.label_028'), error);
    }
  });

  chrome?.setTopbar(createTopBar({
      title: t('screens.access_servers_view.text_002'),
      back: { label: '←', onClick: () => navigate('settings-servers-view') },
    }));
  screen.append(
    introCard,
    listCard,
    changeServerToggle,
    addCard,
  );

  void loadCurrentServers();

  screen.cleanup = () => {
    disposed = true;
    confirmModal?.destroy();
    passwordModal?.destroy();
  };

  return screen;
}
