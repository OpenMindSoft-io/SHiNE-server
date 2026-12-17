import { t, th } from '../i18n/index.js';
import { getSolanaCluster } from '../services/solana-rpc-gateway.js';
import { createTopBar } from '../components/topbar.js';
import { createRegistrationStepper } from '../components/registration-stepper.js';
import {
  authService,
  authorizeSession,
  refreshSessions,
  resetRegistrationFlow,
  setAuthError,
  setAuthInfo,
  state,
} from '../state.js';
import { clearStoredMessages } from '../services/message-store.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import {
  createSolanaWalletFromPrivateBase58,
  formatSol,
  getBalanceSol,
  transferSol,
} from '../services/solana-wallet-service.js';
import { loadSolanaWeb3 } from '../vendor/solana-web3-loader.js';
import {
  checkLoginExistsOnSolana,
  formatSolanaErrorDetails,
  isSolanaRpcUnavailableError,
  isUserAlreadyExistsSolanaError,
  registerUserOnSolana,
} from '../services/solana-register-service.js';
import { defaultServerLogin } from '../deploy-config.js';
import { getNamespace, normalizeFullLogin } from '../services/shine-namespace-service.js';
import { calculateRegistrationFunding, USER_PDA_SPACE, solFromLamports, UPGRADE_TEST_TOPUP_SOL } from '../services/registration-upgrade-helpers.js';

export const pageMeta = { id: 'registration-payment-view', get title() { return t('screens.registration_payment_view.text_001'); }, showAppChrome: false };
const TEST_TOPUP_AMOUNT_SOL = UPGRADE_TEST_TOPUP_SOL;
const DEVNET_ENDPOINT = 'https://api.devnet.solana.com';
const TEST_TOPUP_SENDER_PRIVATE_32_BASE58 = '6xqAuKYvA8qrCdAkcw7Y8aMgvBnYk8JLxWLma5BzbAvu';
const AUTO_LOGIN_INITIAL_DELAY_MS = 1000;
const AUTO_LOGIN_RETRY_MS = 2000;
const REGISTRATION_PROGRESS_DURATION_MS = 12000;
const REGISTRATION_POLL_START_DELAY_MS = 4000;
const REGISTRATION_POLL_INTERVAL_MS = 2000;
const REGISTRATION_CONFIRM_TIMEOUT_MS = 25000;
const REGISTRATION_SUCCESS_SETTLE_DELAY_MS = 2000;
const EMPTY_PASSWORD_WORDS = Array.from({ length: 12 }, () => '');

function getExplorerClusterName(endpoint) {
  const source = String(endpoint || '').trim().toLowerCase();
  if (!source) return 'mainnet-beta';
  if (source.includes('devnet')) return 'devnet';
  if (source.includes('testnet')) return 'testnet';
  return 'mainnet-beta';
}

function isTestRegistrationContour() {
  return getSolanaCluster() === 'devnet';
}

function makeSolanaExplorerTxUrl(signature, endpoint) {
  const cleanSignature = String(signature || '').trim();
  if (!cleanSignature) return '';
  const cluster = getSolanaCluster() || getExplorerClusterName(endpoint);
  const url = new URL(`https://explorer.solana.com/tx/${encodeURIComponent(cleanSignature)}`);
  if (cluster !== 'mainnet-beta') {
    url.searchParams.set('cluster', cluster);
  }
  return url.toString();
}

function parseBalanceSol(value) {
  const parsed = Number.parseFloat(String(value || '').replace(',', '.'));
  return Number.isFinite(parsed) ? parsed : 0;
}

function registrationAccessServerLogin() {
  const configured = String(state.entrySettings.shineServerLogin || defaultServerLogin || '').trim().toLowerCase();
  if (!configured) return '';
  return normalizeFullLogin(configured.includes('@') ? configured : `${configured}@shine`);
}

function getCryptoRuntimeState() {
  const hasCrypto = Boolean(globalThis.crypto);
  const hasGetRandomValues = Boolean(globalThis.crypto && typeof globalThis.crypto.getRandomValues === 'function');
  const hasSubtle = Boolean(globalThis.crypto && (globalThis.crypto.subtle || globalThis.crypto.webkitSubtle));
  const secureContext = window.isSecureContext === true;
  return { hasCrypto, hasGetRandomValues, hasSubtle, secureContext };
}

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

export async function completeRegistrationLogin({ navigate, keyBundle }) {
  const draft = state.registrationDraft;
  if (!draft.licensesAccepted) throw new Error('Registration licenses not accepted');
  if (![0, 1, 2, 3, 4].includes(draft.accountType)) throw new Error('Missing registration account type');
  // Финальный вход регистрации нельзя повторять на сокете, который мог
  // стать авторизованным после частично успешной предыдущей попытки.
  authService.resetConnection(state.entrySettings.shineServer, { clearSessionContext: true });
  const result = await authService.createSessionForExistingUser(
    state.registrationDraft.login,
    state.registrationDraft.password,
  );

  // CreateAuthSession уже авторизовал текущий WebSocket. Не запускаем поверх
  // него второй SessionChallenge/SessionLogin: это не восстановление, а новый
  // handshake на уже авторизованном соединении. Сначала фиксируем состояние
  // UI, чтобы локальный сбой IndexedDB не оставлял пользователя «гостем».
  const resumedLogin = result.login;
  const resumedSessionId = result.sessionId;
  const resumedStoragePwd = result.storagePwd;
  authorizeSession({
    login: resumedLogin,
    sessionId: resumedSessionId,
    storagePwd: resumedStoragePwd,
  });

  // После регистрации оба рабочих ключа сохраняются автоматически.
  // Приватный Recovery/root key не записывается на устройство.
  try {
    await authService.persistSelectedKeys(result.login, result.storagePwd, keyBundle, {
      saveRoot: true, saveBlockchain: true,
      headerIdentity: { accountType: draft.accountType, previousAccounts: [...draft.previousAccounts] },
    });
  } catch (error) {
    console.warn('Не удалось сохранить рабочие ключи после регистрации; текущая сессия продолжает работать', error);
  }
  try {
    await authService.persistSessionMaterial(result.login, result.sessionMaterial);
  } catch (error) {
    console.warn('Не удалось сохранить ключ сессии после регистрации; текущая сессия продолжает работать', error);
  }
  await clearStoredMessages(state.registrationDraft.login).catch(() => {});

  // Создаём HEADER сразу после успешной регистрации (Solana и Arweave).
  // При сбое регистрация остаётся успешной: перед первым блоком AddBlock
  // повторно создаст отсутствующий HEADER существующим механизмом.
  try {
    await authService.ensureBlockchainHeader(resumedLogin, resumedStoragePwd);
  } catch (error) {
    console.warn('Не удалось создать HEADER после регистрации; повторим перед первым блоком', error);
  }

  state.loginDraft.login = resumedLogin;
  state.loginDraft.password = '';
  state.loginDraft.passwordMode = 'single';
  state.loginDraft.passwordWords = EMPTY_PASSWORD_WORDS.slice();

  const completedFlowType = state.registrationDraft.flowType;
  resetRegistrationFlow();
  state.registrationSuccess = { flowType: completedFlowType, login: resumedLogin };

  try {
    await refreshSessions();
  } catch (error) {
    console.warn('Не удалось обновить список сессий после регистрации', error);
  }
  setAuthInfo(t('screens.registration_payment_view.text_060', { value1: resumedLogin }));

  const nextHash = String(state.authReturnHash || '').trim();
  state.authReturnHash = '';
  if (nextHash.startsWith('/')) {
    navigate(nextHash.slice(1));
  } else {
    navigate('registration-success-view');
  }
}

export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  if (!state.registrationDraft.licensesAccepted) {
    queueMicrotask(() => navigate('registration-licenses-view')); return screen;
  }
  if (![0, 1, 2, 3, 4].includes(state.registrationDraft.accountType) || !state.registrationDraft.preGeneratedKeyBundle) {
    queueMicrotask(() => navigate('register-view')); return screen;
  }

  const card = document.createElement('div');
  card.className = 'card stack registration-payment-card';
  let funding = null;
  let pricingValid = false;

  const status = document.createElement('p');
  status.className = 'status-line is-unavailable';
  status.style.display = 'none';

  const walletValue = document.createElement('input');
  walletValue.className = 'input';
  walletValue.type = 'text';
  walletValue.value = state.registrationPayment.walletAddress || '';
  walletValue.readOnly = true;
  walletValue.style.width = '100%';

  const walletRow = document.createElement('div');
  walletRow.className = 'registration-payment-wallet';

  const copyButton = document.createElement('button');
  copyButton.className = 'secondary-btn registration-payment-action registration-payment-copy-btn';
  copyButton.type = 'button';
  copyButton.textContent = t('screens.registration_payment_view.text_002');
  copyButton.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(walletValue.value);
      copyButton.textContent = t('screens.registration_payment_view.text_003');
      window.setTimeout(() => {
        copyButton.textContent = t('screens.registration_payment_view.text_004');
      }, 1500);
    } catch {
      status.className = 'status-line is-unavailable';
      status.textContent = t('screens.registration_payment_view.text_005');
      status.style.display = '';
    }
  });

  const walletHeading = document.createElement('h4');
  walletHeading.className = 'registration-payment-wallet-heading';
  walletHeading.textContent = t('screens.registration_payment_view.text_006');
  const walletHint = document.createElement('p');
  walletHint.className = 'meta-muted registration-payment-wallet-hint';
  walletHint.textContent = t('screens.registration_payment_view.text_007');
  const walletLabel = document.createElement('label');
  walletLabel.className = 'field-label';
  walletLabel.textContent = t('screens.registration_payment_view.text_008');
  walletRow.append(walletHeading, walletHint, walletLabel, walletValue, copyButton);

  const balanceRow = document.createElement('div');
  balanceRow.className = 'registration-payment-balance';

  const balanceValue = document.createElement('strong');
  balanceValue.className = 'registration-payment-balance-value';
  balanceValue.setAttribute('aria-live', 'polite');
  balanceValue.textContent = `${formatSol(parseBalanceSol(state.registrationPayment.balanceSOL), 6)} SOL`;

  const refreshButton = document.createElement('button');
  refreshButton.className = 'secondary-btn registration-payment-action registration-payment-refresh-btn';
  refreshButton.type = 'button';
  refreshButton.textContent = t('screens.registration_payment_view.text_009');
  refreshButton.title = t('screens.registration_payment_view.text_010');

  // Коротко и по-человечески; технические подробности — во всплывающей подсказке.
  const showWalletError = (error, fallback) => {
    status.className = 'status-line is-unavailable';
    status.textContent = error?.code === 'NO_KEYS'
      ? t('screens.registration_payment_view.text_049')
      : fallback;
    status.title = error?.message || '';
    status.style.display = '';
  };

  const refreshBalance = async ({ showError = true, addressOverride = '' } = {}) => {
    const address = String(addressOverride || walletValue.value || '').trim();
    if (!address) return null;
    refreshButton.disabled = true;
    refreshButton.textContent = t('screens.registration_payment_view.text_011');
    try {
      const balance = await getBalanceSol({
        endpoint: state.entrySettings.solanaServer,
        address,
      });
      state.registrationPayment.balanceSOL = String(balance.sol);
      balanceValue.textContent = `${formatSol(balance.sol, 6)} SOL`;
      return BigInt(balance.lamports);
    } catch (error) {
      if (showError) showWalletError(error, t('screens.registration_payment_view.text_046'));
      return null;
    } finally {
      refreshButton.disabled = false;
      refreshButton.textContent = t('screens.registration_payment_view.text_012');
    }
  };

  const deriveUserWalletAddress = async () => {
    const keyBundle = state.registrationDraft.preGeneratedKeyBundle;
    if (!keyBundle) throw new Error(t('screens.registration_payment_view.text_051'));
    const { publicKeyB64 } = keyBundle.blockchainPair;
    const raw = atob(publicKeyB64);
    const bytes = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) bytes[i] = raw.charCodeAt(i);
    const { PublicKey } = await loadSolanaWeb3();
    const address = new PublicKey(bytes).toBase58();
    state.registrationPayment.walletAddress = address;
    walletValue.value = address;
    return address;
  };

  refreshButton.addEventListener('click', () => {
    void refreshBalance();
  });

  const balanceInfo = document.createElement('div');
  balanceInfo.className = 'registration-payment-balance-info';
  const balanceLabel = document.createElement('span');
  balanceLabel.className = 'registration-payment-balance-label';
  balanceLabel.textContent = t('screens.registration_payment_view.text_013');
  balanceInfo.append(balanceLabel, balanceValue);
  balanceRow.append(balanceInfo, refreshButton);

  const isTestContour = isTestRegistrationContour();
  const topupButton = document.createElement('button');
  topupButton.className = 'secondary-btn registration-payment-action registration-payment-topup-btn';
  topupButton.type = 'button';
  topupButton.textContent = t('screens.registration_payment_view.text_061', { value1: TEST_TOPUP_AMOUNT_SOL });
  topupButton.addEventListener('click', async () => {
    status.style.display = 'none';
    topupButton.disabled = true;
    const defaultText = t('screens.registration_payment_view.text_062', { value1: TEST_TOPUP_AMOUNT_SOL });
    topupButton.textContent = t('screens.registration_payment_view.text_014');
    try {
      const address = await deriveUserWalletAddress();
      const sender = await createSolanaWalletFromPrivateBase58(TEST_TOPUP_SENDER_PRIVATE_32_BASE58);
      await transferSol({
        endpoint: DEVNET_ENDPOINT,
        fromKeypair: sender.keypair,
        toAddress: address,
        amountSol: TEST_TOPUP_AMOUNT_SOL,
      });
      const balance = await getBalanceSol({
        endpoint: DEVNET_ENDPOINT,
        address,
      });
      state.registrationPayment.balanceSOL = String(balance.sol);
      balanceValue.textContent = `${formatSol(balance.sol, 6)} SOL`;
      status.className = 'status-line is-available';
      status.textContent = t('screens.registration_payment_view.text_063', { value1: TEST_TOPUP_AMOUNT_SOL, value2: formatSol(balance.sol, 6) });
      status.style.display = '';
    } catch (error) {
      showWalletError(error, t('screens.registration_payment_view.text_047'));
    } finally {
      topupButton.disabled = false;
      topupButton.textContent = defaultText;
    }
  });

  const submitButton = document.createElement('button');
  submitButton.className = 'primary-btn';
  submitButton.type = 'button';
  submitButton.textContent = t('screens.registration_payment_view.text_015');
  submitButton.addEventListener('click', async () => {
    status.style.display = 'none';

    const cryptoState = getCryptoRuntimeState();
    if (!cryptoState.hasCrypto || !cryptoState.hasGetRandomValues || !cryptoState.hasSubtle) {
      status.className = 'status-line is-unavailable';
      status.textContent = t('screens.registration_payment_view.text_016');
      status.style.display = '';
      return;
    }

    try {
      submitButton.disabled = true;
      submitButton.textContent = t('screens.registration_payment_view.text_017');

      if (!pricingValid) throw new Error(t('screens.registration_payment_view.text_052'));
      const walletAddress = await deriveUserWalletAddress();
      const currentBalance = await refreshBalance({ showError: true, addressOverride: walletAddress });
      if (currentBalance == null) return;
      // Получаем цену из namespace-PDA непосредственно перед отправкой, а не из черновика.
      funding = await loadFunding();
      if (currentBalance < funding.requiredLamports) {
        const shortage = funding.requiredLamports - currentBalance;
        status.className = 'status-line is-unavailable';
        status.textContent = t('screens.registration_payment_view.text_064', { value1: solFromLamports(shortage), value2: solFromLamports(funding.namespaceFee) });
        if (isTestContour) status.textContent += t('screens.registration_payment_view.text_065');
        status.style.display = '';
        return;
      }

      const keyBundle = state.registrationDraft.preGeneratedKeyBundle;
      if (!keyBundle) throw new Error(t('screens.registration_payment_view.text_053'));

      // Перед on-chain регистрацией перепроверяем логин ещё раз:
      // между экраном выбора логина и оплатой его мог занять кто-то другой.
      const loginStateBeforeRegister = await checkLoginExistsOnSolana({
        login: state.registrationDraft.login,
        solanaEndpoint: state.entrySettings.solanaServer,
      });
      if (loginStateBeforeRegister?.exists) {
        throw new Error(t('screens.registration_payment_view.text_054'));
      }

      // Регистрация на Solana (смарт контракт)
      submitButton.textContent = t('screens.registration_payment_view.text_018');
      let registrationTxId = '';
      try {
        const registrationResult = await registerUserOnSolana({
          login: state.registrationDraft.login,
          keyBundle,
          solanaEndpoint: state.entrySettings.solanaServer,
          accessServers: [registrationAccessServerLogin()],
        });
        registrationTxId = String(registrationResult?.signature || '').trim();
      } catch (solanaError) {
        const solanaMsg = formatSolanaErrorDetails(solanaError);
        if (solanaMsg.includes('already') || isUserAlreadyExistsSolanaError(solanaError)) {
          throw new Error(t('screens.registration_payment_view.text_055'));
        }
        if (isSolanaRpcUnavailableError(solanaError)) {
          throw new Error(t('screens.registration_payment_view.text_056'));
        }
        throw new Error(t('screens.registration_payment_view.text_066', { value1: solanaMsg }));
      }

      renderSolanaRegistrationStage({ navigate, status, keyBundle, registrationTxId });
    } catch (error) {
      const message = isSolanaRpcUnavailableError(error)
        ? t('screens.registration_payment_view.text_050')
        : toUserMessage(error, t('screens.registration_payment_view.text_048'));
      setAuthError(message);
      status.className = 'status-line is-unavailable';
      status.textContent = message;
      status.style.display = '';
    } finally {
      submitButton.disabled = false;
      submitButton.textContent = t('screens.registration_payment_view.text_019');
    }
  });

  card.innerHTML = `
    <h1 class="signup-title">${th('screens.registration_payment_view.text_069')}</h1>
    <p class="auth-copy">${th('screens.registration_payment_view.text_070')}</p>
  `;
  const priceLine = document.createElement('p');
  priceLine.className = 'registration-payment-fees';
  priceLine.textContent = t('screens.registration_payment_view.text_020');
  card.append(priceLine);
  submitButton.disabled = true;
  const loadFunding = async () => {
    const fullLogin = String(state.registrationDraft.login || '').trim();
    const name = fullLogin.split('@')[1];
    if (!name) throw new Error(t('screens.registration_payment_view.text_057'));
    const solanaEndpoint = state.entrySettings.solanaServer;
    const [namespace, solana] = await Promise.all([
      getNamespace({ namespace: name, solanaEndpoint }),
      loadSolanaWeb3(),
    ]);
    const connection = new solana.Connection(solanaEndpoint, 'confirmed');
    const rentLamports = await connection.getMinimumBalanceForRentExemption(USER_PDA_SPACE, 'confirmed');
    const latestFunding = calculateRegistrationFunding({ namespaceFeeLamports: namespace.registrationFeeLamports, rentLamports });
    funding = latestFunding;
    priceLine.textContent = t('screens.registration_payment_view.text_067', { value1: solFromLamports(funding.namespaceFee), value2: solFromLamports(funding.requiredLamports) });
    return funding;
  };
  card.append(walletRow, balanceRow);
  if (isTestContour) {
    card.append(topupButton);
    const testHint = document.createElement('p');
    testHint.className = 'meta-muted registration-payment-test-hint';
    testHint.textContent = t('screens.registration_payment_view.text_021');
    card.append(testHint);
  }
  card.append(submitButton, status);
  card.prepend(createRegistrationStepper(state.registrationDraft.accountType === 1 ? 5 : 4, state.registrationDraft.accountType === 1 ? 5 : 4));

  screen.append(
    createTopBar({
      title: t('screens.registration_payment_view.text_022'),
      back: { label: '←', onClick: () => {
        if (parseBalanceSol(state.registrationPayment.balanceSOL) > 0 && !window.confirm(t('screens.registration_payment_view.text_071'))) return;
        state.registrationDraft.uiStep = state.registrationDraft.accountType === 1 ? 4 : 3; navigate('register-view');
      } },
    }),
    card,
  );

  (async () => {
    try {
      const walletAddress = await deriveUserWalletAddress();
      await refreshBalance({ addressOverride: walletAddress });
      await loadFunding();
      pricingValid = true;
      submitButton.disabled = false;
    } catch (error) {
      status.className = 'status-line is-unavailable';
      status.textContent = t('screens.registration_payment_view.text_068', { value1: error?.message || 'unknown' });
      status.style.display = '';
    }
  })();

  return screen;
}

function renderSolanaRegistrationStage({ navigate, status, keyBundle, registrationTxId = '' }) {
  const screen = document.querySelector('section.stack');
  if (!screen) return;
  const headerBackButton = screen.querySelector('.topbar .topbar__back');
  const card = screen.querySelector('.card.stack');
  if (!card) return;
  card.classList.add('registration-finish-card');

  let progressTimerId = null;
  let pollStartTimerId = null;
  let pollTimerId = null;
  let successTimerId = null;
  let confirmationInFlight = false;
  let stageClosed = false;
  let successPending = false;
  let timeoutShown = false;
  const stageStartedAt = Date.now();
  const txExplorerUrl = makeSolanaExplorerTxUrl(registrationTxId, state.entrySettings.solanaServer);

  const title = document.createElement('h2');
  title.className = 'registration-finish-title';
  title.textContent = t('screens.registration_payment_view.text_023');

  const hint = document.createElement('p');
  hint.className = 'auth-copy registration-finish-text';
  hint.textContent = t('screens.registration_payment_view.text_024');

  const txIdLine = document.createElement('p');
  txIdLine.className = 'meta-muted registration-finish-tx';
  if (registrationTxId && txExplorerUrl) {
    const txLabel = document.createElement('span');
    txLabel.textContent = t('screens.registration_payment_view.text_025');
    const txLink = document.createElement('a');
    txLink.className = 'registration-finish-tx-link';
    txLink.href = txExplorerUrl;
    txLink.target = '_blank';
    txLink.rel = 'noopener noreferrer';
    txLink.textContent = registrationTxId;
    txIdLine.append(txLabel, txLink);
  } else {
    txIdLine.textContent = t('screens.registration_payment_view.text_026');
  }

  const progressWrap = document.createElement('div');
  progressWrap.className = 'registration-progress';

  const progressBar = document.createElement('div');
  progressBar.className = 'registration-progress-bar';
  progressWrap.append(progressBar);

  const progress = document.createElement('p');
  progress.className = 'meta-muted registration-finish-progress';
  progress.textContent = t('screens.registration_payment_view.text_027');

  const pollStatus = document.createElement('p');
  pollStatus.className = 'meta-muted registration-finish-progress';
  pollStatus.textContent = t('screens.registration_payment_view.text_028');

  const stopTimers = () => {
    if (progressTimerId) {
      window.clearInterval(progressTimerId);
      progressTimerId = null;
    }
    if (pollStartTimerId) {
      window.clearTimeout(pollStartTimerId);
      pollStartTimerId = null;
    }
    if (pollTimerId) {
      window.clearInterval(pollTimerId);
      pollTimerId = null;
    }
    if (successTimerId) {
      window.clearTimeout(successTimerId);
      successTimerId = null;
    }
  };

  const updateVisualProgress = () => {
    const elapsed = Date.now() - stageStartedAt;
    let widthPercent = 0;
    if (elapsed <= REGISTRATION_PROGRESS_DURATION_MS) {
      const phaseRatio = clamp(elapsed / REGISTRATION_PROGRESS_DURATION_MS, 0, 1);
      widthPercent = 100 * (1 - ((1 - phaseRatio) ** 1.85));
    } else {
      const extraRatio = 1 - Math.exp(-(elapsed - REGISTRATION_PROGRESS_DURATION_MS) / 9000);
      widthPercent = 88 + (10 * clamp(extraRatio, 0, 1));
    }
    progressBar.style.width = `${clamp(widthPercent, 0, 98)}%`;

    if (elapsed < REGISTRATION_POLL_START_DELAY_MS) {
      progress.textContent = t('screens.registration_payment_view.text_029');
      return;
    }
    if (elapsed < REGISTRATION_CONFIRM_TIMEOUT_MS) {
      progress.textContent = t('screens.registration_payment_view.text_030');
      return;
    }
    progress.textContent = t('screens.registration_payment_view.text_031');
  };

  const finalizeSuccess = () => {
    if (stageClosed || successPending) return;
    successPending = true;
    stopTimers();
    progress.textContent = t('screens.registration_payment_view.text_032');
    pollStatus.textContent = t('screens.registration_payment_view.text_033');
    status.style.display = 'none';
    progressBar.style.transition = `width ${REGISTRATION_SUCCESS_SETTLE_DELAY_MS}ms ease-out`;
    progressBar.style.width = '100%';
    successTimerId = window.setTimeout(() => {
      if (stageClosed) return;
      stageClosed = true;
      renderSolanaDoneStage({ navigate, status, keyBundle, registrationTxId });
    }, REGISTRATION_SUCCESS_SETTLE_DELAY_MS);
  };

  const showTimeoutState = () => {
    if (timeoutShown || stageClosed) return;
    timeoutShown = true;
    status.className = 'status-line is-unavailable';
    status.textContent = t('screens.registration_payment_view.text_034');
    status.style.display = '';
    pollStatus.textContent = t('screens.registration_payment_view.text_035');
  };

  const tryCheckRegistration = async () => {
    if (stageClosed || confirmationInFlight) return;
    confirmationInFlight = true;
    progress.textContent = t('screens.registration_payment_view.text_036');
    status.style.display = timeoutShown ? '' : 'none';
    try {
      const result = await checkLoginExistsOnSolana({
        login: state.registrationDraft.login,
        solanaEndpoint: state.entrySettings.solanaServer,
      });
      if (result?.exists) {
        finalizeSuccess();
        return;
      }
      pollStatus.textContent = t('screens.registration_payment_view.text_037');
      if ((Date.now() - stageStartedAt) >= REGISTRATION_CONFIRM_TIMEOUT_MS) {
        showTimeoutState();
      }
    } catch (error) {
      console.warn('Registration confirmation check failed', toUserMessage(error, 'registration-confirmation'));
      pollStatus.textContent = t('screens.registration_payment_view.text_038');
      if ((Date.now() - stageStartedAt) >= REGISTRATION_CONFIRM_TIMEOUT_MS) {
        showTimeoutState();
      }
    } finally {
      confirmationInFlight = false;
    }
  };

  if (headerBackButton) {
    const replacement = headerBackButton.cloneNode(true);
    replacement.addEventListener('click', () => {
      stageClosed = true;
      stopTimers();
      resetRegistrationFlow();
      navigate('start-view');
    });
    headerBackButton.replaceWith(replacement);
  }

  card.innerHTML = '';
  status.style.display = 'none';
  card.append(title, hint, txIdLine, progressWrap, progress, pollStatus, status);

  updateVisualProgress();
  progressTimerId = window.setInterval(() => {
    if (stageClosed) return;
    updateVisualProgress();
    if ((Date.now() - stageStartedAt) >= REGISTRATION_CONFIRM_TIMEOUT_MS) {
      showTimeoutState();
    }
  }, 160);

  pollStartTimerId = window.setTimeout(() => {
    if (stageClosed) return;
    void tryCheckRegistration();
    pollTimerId = window.setInterval(() => {
      void tryCheckRegistration();
    }, REGISTRATION_POLL_INTERVAL_MS);
  }, REGISTRATION_POLL_START_DELAY_MS);
}

function renderSolanaDoneStage({ navigate, status, keyBundle, registrationTxId = '' }) {
  const screen = document.querySelector('section.stack');
  if (!screen) return;
  const headerBackButton = screen.querySelector('.topbar .topbar__back');
  const card = screen.querySelector('.card.stack');
  if (!card) return;
  card.classList.add('registration-finish-card');

  let initialDelayId = null;
  let retryTimerId = null;
  let loginInFlight = false;
  let loginCompleted = false;
  const txExplorerUrl = makeSolanaExplorerTxUrl(registrationTxId, state.entrySettings.solanaServer);

  const title = document.createElement('h2');
  title.className = 'registration-finish-title';
  title.textContent = t('screens.registration_payment_view.text_039');

  const hint = document.createElement('p');
  hint.className = 'auth-copy registration-finish-text';
  hint.textContent = t('screens.registration_payment_view.text_040');

  const txIdLine = document.createElement('p');
  txIdLine.className = 'meta-muted registration-finish-tx';
  if (registrationTxId && txExplorerUrl) {
    const txLabel = document.createElement('span');
    txLabel.textContent = t('screens.registration_payment_view.text_041');
    const txLink = document.createElement('a');
    txLink.className = 'registration-finish-tx-link';
    txLink.href = txExplorerUrl;
    txLink.target = '_blank';
    txLink.rel = 'noopener noreferrer';
    txLink.textContent = registrationTxId;
    txIdLine.append(txLabel, txLink);
  } else {
    txIdLine.textContent = t('screens.registration_payment_view.text_042');
  }

  const progress = document.createElement('p');
  progress.className = 'meta-muted registration-finish-progress';
  progress.textContent = t('screens.registration_payment_view.text_043');

  const stopAutoLogin = () => {
    if (initialDelayId) {
      window.clearTimeout(initialDelayId);
      initialDelayId = null;
    }
    if (retryTimerId) {
      window.clearInterval(retryTimerId);
      retryTimerId = null;
    }
  };

  const tryAutoLogin = async () => {
    if (loginCompleted || loginInFlight) return;
    loginInFlight = true;
    progress.textContent = t('screens.registration_payment_view.text_044');
    status.style.display = 'none';
    try {
      await completeRegistrationLogin({ navigate, keyBundle });
      loginCompleted = true;
      stopAutoLogin();
    } catch (error) {
      if (!loginCompleted) {
        progress.textContent = t('screens.registration_payment_view.text_045');
        console.warn('Auto login after registration is not ready yet', toUserMessage(error, 'auto-login-wait'));
      }
    } finally {
      loginInFlight = false;
    }
  };

  if (headerBackButton) {
    const replacement = headerBackButton.cloneNode(true);
    replacement.addEventListener('click', () => {
      loginCompleted = true;
      stopAutoLogin();
      resetRegistrationFlow();
      navigate('start-view');
    });
    headerBackButton.replaceWith(replacement);
  }

  card.innerHTML = '';
  card.append(title, hint, txIdLine, progress, status);

  initialDelayId = window.setTimeout(() => {
    if (loginCompleted) return;
    void tryAutoLogin();
    retryTimerId = window.setInterval(() => {
      void tryAutoLogin();
    }, AUTO_LOGIN_RETRY_MS);
  }, AUTO_LOGIN_INITIAL_DELAY_MS);
}

/** Тот же тестовый источник +0.4 devnet SOL, что используется обычной регистрацией.
 * Экспорт добавлен для FREE_CERT → Solana upgrade; поведение обычной регистрации не изменяется.
 * Никогда не используйте этот встроенный devnet-кошелёк для реальных средств.
 */
export async function fundDevnetRegistrationWallet(address) {
  if (!isTestRegistrationContour()) throw new Error(t('screens.registration_payment_view.text_058'));
  const cleanAddress = String(address || '').trim();
  if (!cleanAddress) throw new Error(t('screens.registration_payment_view.text_059'));
  const sender = await createSolanaWalletFromPrivateBase58(TEST_TOPUP_SENDER_PRIVATE_32_BASE58);
  await transferSol({
    endpoint: DEVNET_ENDPOINT,
    fromKeypair: sender.keypair,
    toAddress: cleanAddress,
    amountSol: TEST_TOPUP_AMOUNT_SOL,
  });
  return getBalanceSol({ endpoint: DEVNET_ENDPOINT, address: cleanAddress });
}
