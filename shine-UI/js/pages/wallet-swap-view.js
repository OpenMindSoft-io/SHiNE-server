import { createHelpButton } from '../components/help-dialog.js';
import { confirmDialog } from '../components/confirm-dialog.js';
/** SHiNE wallet beta swap — in-app Jupiter routing, user's blockchainKey signs locally. */
import { createTopBar } from '../components/topbar.js';
import { authService, state } from '../state.js';
import { t } from '../i18n/index.js';
import { getBalanceSol, getWalletFromStoredBlockchainKey } from '../services/solana-wallet-service.js';
import { getUsdtBalance, formatAtomicAmount } from '../services/solana-usdt-service.js';
import { getSolanaCluster } from '../services/solana-rpc-gateway.js';
import { quoteSwap, swapPair, validateSwapBuildResponse, executeJupiterSwap, getPendingSwapSignature } from '../services/jupiter-swap-service.js';

export const pageMeta = { id: 'wallet-swap-view', get title() { return t('wallet_swap.title'); } };

export function render({ navigate, chrome }) {
  chrome?.setTopbar(createTopBar({ title: t('wallet_swap.title'), back: { label: '←', onClick: () => navigate('wallet') } }));
  const dialogs = new AbortController();
  const { signal } = dialogs;
  const screen = document.createElement('section');
  screen.className = 'stack wallet-transfer-screen wallet-swap-screen';
  const card = document.createElement('div');
  card.className = 'card stack wallet-transfer-card wallet-swap-card';
  card.innerHTML = `
    <h2 data-heading></h2>
    <p class="wallet-swap-beta-tag" data-beta></p>
    <div class="wallet-transfer-balances">
      <div class="wallet-transfer-balance"><span>SOL</span><strong data-balance-sol>—</strong></div>
      <div class="wallet-transfer-balance"><span>USDT</span><strong data-balance-usdt>—</strong></div>
    </div>
    <label class="wallet-transfer-field"><span data-from-label></span><select class="input wallet-transfer-select" data-from><option value="SOL">SOL → USDT</option><option value="USDT">USDT → SOL</option></select></label>
    <label><input type="checkbox" data-output /> <span data-target></span></label>
    <label class="wallet-transfer-field"><span data-amount-label></span><input class="input" inputmode="decimal" autocomplete="off" data-amount type="text" placeholder="0.01" /></label>
    <p class="meta-muted wallet-swap-limit" data-limit></p>
    <button type="button" class="secondary-btn wallet-swap-quote-button" data-quote></button>
    <div class="wallet-swap-quote-box" data-preview hidden>
      <div><span data-pay-label></span><strong data-pay></strong></div>
      <div><span data-receive-label></span><strong data-receive>—</strong></div>
      <div><span data-min-label></span><strong data-min>—</strong></div>
      <div><span data-route-label></span><strong>Jupiter Metis</strong></div>
      <p class="meta-muted" data-preview-hint></p>
    </div>
    <label class="wallet-transfer-notice wallet-swap-consent" data-consent-row hidden><input type="checkbox" data-consent /><span data-consent-label></span></label>
    <button type="button" class="primary-btn wallet-swap-confirm" data-confirm hidden disabled></button>
    <p class="meta-muted wallet-transfer-status" data-status role="status" aria-live="polite"></p>
    <a data-explorer target="_blank" rel="noopener noreferrer" class="wallet-swap-explorer" hidden></a>
    <button type="button" class="secondary-btn wallet-swap-check" data-check hidden></button>
  `;
  const el = (name) => card.querySelector(`[data-${name}]`);
  el('heading').textContent = t('wallet_swap.title');
  el('beta').textContent = t('wallet_swap.beta');
  el('heading').append(createHelpButton({
    title: t('wallet_swap.help'),
    text: [t('wallet_swap.fees'), t('wallet_swap.warning')].join('\n\n'), signal,
  }));
  el('from-label').textContent = t('wallet_swap.direction');
  el('pay-label').textContent = t('wallet_swap.amount');
  el('target').textContent = t('wallet_swap.target');
  el('quote').textContent = t('wallet_swap.get_quote');
  el('receive-label').textContent = t('wallet_swap.expected');
  el('min-label').textContent = t('wallet_swap.minimum');
  el('route-label').textContent = t('wallet_swap.route');
  el('preview-hint').textContent = t('wallet_swap.quote_note');
  el('consent-label').textContent = t('wallet_swap.accept_risk');
  el('confirm').textContent = t('wallet_swap.execute');
  el('check').textContent = t('wallet_swap.check_status');
  screen.append(card);
  const mainnet = getSolanaCluster() === 'mainnet-beta';
  const endpoint = state.entrySettings.solanaServer;
  let destroyed = false;
  let busy = false;
  let walletAddress = '';
  let balances = { solLamports: null, usdtAtomic: null };
  let lastQuote = null;
  let lastAmount = '';
  let lastCurrency = '';
  let blocked = false;

  const status = (s) => { if (!destroyed) el('status').textContent = s || ''; };
  const showExplorer = (signature) => {
    const link = el('explorer');
    if (!signature || !/^[1-9A-HJ-NP-Za-km-z]{80,100}$/.test(signature)) { link.hidden = true; return; }
    link.href = `https://solscan.io/tx/${encodeURIComponent(signature)}`;
    link.textContent = `${t('wallet_swap.transaction')}: ${signature}`;
    link.hidden = false;
  };
  let refreshTimer;
  const resetQuote = () => {
    clearInterval(refreshTimer);
    refreshTimer = undefined;
    lastQuote = null;
    el('preview').hidden = true;
    el('consent-row').hidden = true;
    el('consent').checked = false;
    el('confirm').hidden = true;
    el('confirm').disabled = true;
  };
  const setBusy = (value) => {
    busy = value;
    el('output').disabled = value || !mainnet;
    el('amount').disabled = value || !mainnet;
    el('from').disabled = value || !mainnet;
    el('quote').disabled = value || !mainnet || blocked;
    el('confirm').disabled = value || !lastQuote || blocked || !el('consent').checked;
  };
  const updateLimit = () => {
    const pair = swapPair(el('from').value);
    const output = el('output').checked;
    el('amount-label').textContent = (output ? t('wallet_swap.expected') : t('wallet_swap.amount')) + ' · ' +
      (output ? pair.outputCurrency : pair.inputCurrency);
    el('amount').value = '';
    el('limit').textContent = t('wallet_swap.reserve');
    resetQuote();
  };
  el('output').addEventListener('change', updateLimit);
  el('from').addEventListener('change', updateLimit);
  el('amount').addEventListener('input', resetQuote);
  el('consent').addEventListener('change', () => { el('confirm').disabled = !el('consent').checked || blocked || busy; });
  updateLimit();

  async function refreshBalances() {
    const login = state.session.login;
    const storagePwd = state.session.storagePwdInMemory;
    if (!login || !storagePwd) throw new Error(t('wallet_swap.session_required'));
    const wallet = await getWalletFromStoredBlockchainKey({ login, storagePwd });
    walletAddress = wallet.address;
    const [sol, usdt] = await Promise.all([getBalanceSol({ endpoint, address: walletAddress }), getUsdtBalance({ endpoint, address: walletAddress })]);
    if (destroyed) return;
    balances = { solLamports: BigInt(sol.lamports), usdtAtomic: usdt.atomic };
    el('balance-sol').textContent = `${sol.sol.toFixed(6)} SOL`;
    el('balance-usdt').textContent = `${usdt.text} USDT`;
  }

  async function checkPrevious() {
    const pending = await getPendingSwapSignature(endpoint);
    if (destroyed) return;
    const wasBlocked = blocked;
    blocked = Boolean(pending);
    el('check').hidden = !pending;
    if (pending) {
      status(t('wallet_swap.pending'));
      showExplorer(pending);
    } else if (wasBlocked) {
      status(t('wallet_swap.pending_resolved'));
    }
    setBusy(false);
  }
  el('check').addEventListener('click', () => { void checkPrevious().catch((error) => status(error.message || String(error))); });
  if (!mainnet) {
    status(t('wallet_swap.devnet_unavailable'));
    setBusy(false);
  } else {
    void (async () => {
      setBusy(true);
      try { await refreshBalances(); await checkPrevious(); }
      catch (error) { status(error.message || String(error)); setBusy(false); }
    })();
  }

  async function calculate(automatic = false) {
    if (!authService.ws.isSessionReady()) return status(t('storage.online'));
    if (busy || destroyed || blocked || !mainnet) return;
    if (!automatic) resetQuote();
    showExplorer('');
    try {
      setBusy(true);
      if (!automatic) status(t('wallet_swap.fetching'));
      await refreshBalances();
      if (destroyed) return;
      const prepared = await quoteSwap({
        inputCurrency: el('from').value, text: el('amount').value,
        byOutput: el('output').checked, balances, walletAddress,
      });
      if (!prepared) throw new Error(t('wallet_swap.retry'));
      const { pair, amount } = prepared;
      if (destroyed) return;
      const checked = validateSwapBuildResponse(prepared.response, pair, amount);
      lastQuote = prepared;
      lastAmount = el('amount').value;
      lastCurrency = el('from').value;
      el('pay').textContent = formatAtomicAmount(amount, pair.inputDecimals) + ' ' + pair.inputCurrency;
      el('receive').textContent = `${formatAtomicAmount(checked.expected, pair.outputDecimals)} ${pair.outputCurrency}`;
      el('min').textContent = `${formatAtomicAmount(checked.minimum, pair.outputDecimals)} ${pair.outputCurrency}`;
      el('preview').hidden = false;
      el('consent-row').hidden = false;
      el('confirm').hidden = false;
      status(t('wallet_swap.review'));
      refreshTimer ??= setInterval(() => {
        if (!document.hidden) void calculate(true);
      }, 15_000);
    } catch (error) {
      // Never leave a previously valid quote actionable after a failed refresh.
      lastQuote = null;
      el('preview').hidden = el('consent-row').hidden = el('confirm').hidden = true;
      el('consent').checked = false;
      status(error.message || String(error));
    } finally { if (!destroyed) setBusy(false); }
  }
  el('quote').addEventListener('click', () => void calculate());
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden && refreshTimer != null) void calculate(true);
  }, { signal });

  el('confirm').addEventListener('click', async () => {
    if (!authService.ws.isSessionReady()) return status(t('storage.online'));
    if (busy || blocked || !lastQuote || !el('consent').checked || destroyed) return;
    if (lastCurrency !== el('from').value || lastAmount !== el('amount').value) { resetQuote(); return; }
    if (Date.now() - lastQuote.fetchedAt >= 30_000) return calculate(true);
    const checked = validateSwapBuildResponse(lastQuote.response, lastQuote.pair, lastQuote.amount);
    const info = `${formatAtomicAmount(lastQuote.amount, lastQuote.pair.inputDecimals)} ${lastQuote.pair.inputCurrency} → ${formatAtomicAmount(checked.expected, lastQuote.pair.outputDecimals)} ${lastQuote.pair.outputCurrency}\n${t('wallet_swap.minimum')}: ${formatAtomicAmount(checked.minimum, lastQuote.pair.outputDecimals)} ${lastQuote.pair.outputCurrency}`;
    const confirmedQuote = lastQuote;
    setBusy(true);
    const expiry = new AbortController();
    const remaining = confirmedQuote.fetchedAt + 30_000 - Date.now();
    const timeout = setTimeout(() => expiry.abort(), remaining);
    const accepted = await confirmDialog({
      title: t('wallet_swap.final_question'),
      text: info + '\n\n' + t('wallet_swap.final_warning'),
      confirmLabel: t('wallet_swap.execute'),
      signal: AbortSignal.any([signal, expiry.signal]),
    });
    clearTimeout(timeout);
    if (destroyed) return;
    if (expiry.signal.aborted || Date.now() - confirmedQuote.fetchedAt >= 30_000) {
      setBusy(false);
      return calculate();
    }
    if (!accepted || lastQuote !== confirmedQuote) { setBusy(false); return; }
    resetQuote(); // One-shot, even if signing or RPC fails.
    status(t('wallet_swap.executing'));
    try {
      if (await getPendingSwapSignature(endpoint)) throw new Error(t('wallet_swap.pending'));
      const wallet = await getWalletFromStoredBlockchainKey({ login: state.session.login, storagePwd: state.session.storagePwdInMemory });
      if (wallet.address !== walletAddress) throw new Error(t('wallet_swap.wallet_changed'));
      const result = await executeJupiterSwap({ endpoint, fromKeypair: wallet.keypair, prepared: confirmedQuote });
      if (!destroyed) {
        showExplorer(result.signature);
        blocked = true; // No one-click repeat from this page after success.
        status(t('wallet_swap.success'));
        await refreshBalances();
      }
    } catch (error) {
      if (!destroyed) {
        status(error.message || String(error));
        if (error.signature) { blocked = true; showExplorer(error.signature); el('check').hidden = false; }
      }
    } finally { if (!destroyed) setBusy(false); }
  });
  screen.cleanup = () => {
    destroyed = true;
    clearInterval(refreshTimer);
    dialogs.abort();
  };
  return screen;
}
