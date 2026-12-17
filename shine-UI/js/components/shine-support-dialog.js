import { confirmDialog } from './confirm-dialog.js';
import { t } from '../i18n/index.js';
import { authService, state } from '../state.js';
import { readShineUserPda, supportShineUserOnSolana, supportShineDaoOnSolana } from '../services/shine-user-pda-service.js';
import { loadEncryptedUserSecrets } from '../services/key-vault.js';
import { getWalletFromStoredBlockchainKey, transferSolLamports, solanaAddressFromPublicKeyBase64 } from '../services/solana-wallet-service.js';
import { bytesToBase58 } from '../services/crypto-utils.js';
import { parseStarCents, formatStars, formatExactStars, splitStarCents, starCentsToLamports, formatLamportsSol } from '../services/shine-support-amount.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import { getStarsQuoteFromRpc } from '../services/shine-stars-pyth.js';

/** One shared payment dialog for profiles, posts and donations to the SHiNE economy. */
export function openShineSupportDialog({ recipientLogin = '', target = { type: 0 }, onSuccess = () => {} } = {}) {
  const dao = !recipientLogin;
  const login = String(state.session.login || '').trim();
  if (!login) { void confirmDialog({ infoOnly: true, text: t('screens.support_phase2.login_required'), confirmLabel: t('app_panel.close') }); return; }
  if (!dao && login.toLowerCase() === String(recipientLogin).trim().toLowerCase()) {
    void confirmDialog({ infoOnly: true, text: t('screens.support_phase2.self_support'), confirmLabel: t('app_panel.close') }); return;
  }
  const overlay = document.createElement('div');
  overlay.className = 'shine-support-dialog-overlay';
  overlay.style.cssText = 'position:fixed;inset:0;z-index:60;background:rgba(0,0,0,.66);display:flex;align-items:center;justify-content:center;padding:16px;';
  const panel = document.createElement('section');
  panel.className = 'card stack shine-support-dialog';
  panel.style.cssText = 'width:min(100%,440px);max-height:90vh;overflow:auto;padding:20px;gap:12px;';
  const header = document.createElement('h2');
  header.textContent = dao ? t('screens.support_phase2.donate_shine') : t('screens.support_phase2.donate');
  const description = document.createElement('p');
  description.className = 'meta-muted';
  description.textContent = dao ? t('screens.support_phase2.dao_info') : `${t('screens.support_phase2.to')} ${recipientLogin}`;
  const amountLabel = document.createElement('label');
  amountLabel.textContent = t('screens.support_phase2.amount');
  const input = document.createElement('input');
  input.className = 'input';
  input.type = 'text';
  input.inputMode = 'decimal';
  input.autocomplete = 'off';
  input.placeholder = '0.1';
  const details = document.createElement('p');
  details.className = 'meta-muted';
  const status = document.createElement('p');
  status.setAttribute('role', 'status');
  status.className = 'meta-muted';
  const donate = document.createElement('button');
  donate.type = 'button';
  donate.className = 'primary-btn';
  donate.textContent = t('screens.support_phase2.donate');
  const direct = document.createElement('button');
  direct.type = 'button';
  direct.className = 'secondary-btn';
  direct.textContent = t('screens.support_phase2.direct');
  const cancel = document.createElement('button');
  cancel.type = 'button';
  cancel.className = 'text-btn';
  cancel.textContent = t('screens.support_phase2.close');
  panel.append(header, description, amountLabel, input, details, status, donate);
  // Direct transfers bypass Stars accounting and must not appear in the support dialog.
  panel.append(cancel);
  overlay.append(panel);
  document.body.append(overlay);
  let quote = null;
  let busy = false;
  let closed = false;
  const close = () => { if (busy) return; closed = true; overlay.remove(); };
  cancel.addEventListener('click', close);
  overlay.addEventListener('click', (event) => { if (event.target === overlay) close(); });
  const update = () => {
    try {
      const cents = parseStarCents(input.value);
      const split = splitStarCents(cents);
      const sol = quote ? ` · ≈ ${formatLamportsSol(starCentsToLamports(cents, quote.solUsdE8, quote.usdtUsdE8))} SOL` : '';
      details.textContent = dao ? `${formatStars(cents)}${sol}` :
        `${t('screens.support_phase2.recipient')}: ${formatExactStars(split.author)} · ${t('screens.support_phase2.fund')}: ${formatExactStars(split.dao)}${sol}`;
    } catch { details.textContent = 'Минимум 0,1 ⭐'; }
  };
  input.addEventListener('input', update);
  amountLabel.textContent = 'Сумма поддержки, ⭐';
  update();
  void getStarsQuoteFromRpc({ solanaEndpoint: state.entrySettings.solanaServer }).then((value) => { quote = value; if (!closed) update(); })
    .catch(() => { if (!closed) details.textContent = 'Курс недоступен. Повторите попытку позднее.'; });
  const send = async (isDirect) => {
    if (busy || closed) return;
    let amount, cents;
    try {
      cents = parseStarCents(input.value);
      if (isDirect) throw new Error('Прямой перевод не учитывается в Stars');
    } catch (error) { status.textContent = error.message; return; }
    if (isDirect && !await confirmDialog({ text: t('screens.support_phase2.direct_warning'), aboveEditor: true })) return;
    if (busy || closed) return;
    busy = true;
    donate.disabled = direct.disabled = cancel.disabled = input.disabled = true;
    status.textContent = t('screens.support_phase2.sending');
    try {
      // Fetch a fresh quote immediately before signing; Pyth on-chain check is authoritative.
      quote = await getStarsQuoteFromRpc({ solanaEndpoint: state.entrySettings.solanaServer });
      amount = starCentsToLamports(cents, quote.solUsdE8, quote.usdtUsdE8);
      const { storagePwdInMemory: password } = state.session;
      const endpoint = state.entrySettings.solanaServer;
      let result;
      if (isDirect) {
        let address = '';
        try {
          const pda = await readShineUserPda({ login: recipientLogin, solanaEndpoint: endpoint });
          address = bytesToBase58(pda.forks.at(-1).blockchainKey);
        } catch {
          const recipient = await authService.getUser(recipientLogin);
          if (!recipient?.exists) throw new Error(t('screens.support_phase2.unavailable'));
          address = solanaAddressFromPublicKeyBase64(recipient.blockchainKey);
        }
        const wallet = await getWalletFromStoredBlockchainKey({ login, storagePwd: password });
        result = await transferSolLamports({ endpoint, fromKeypair: wallet.keypair, toAddress: address, amountLamports: amount });
      } else {
        const secrets = await loadEncryptedUserSecrets(login, password);
        if (!secrets?.blockchainKey || !secrets?.clientKey) throw new Error(t('screens.support_phase2.keys_required'));
        const args = { senderLogin: login, amountLamports: amount, starCents: cents,
          oracleAccounts: { solUsd: quote.solOracleAccount, usdtUsd: quote.usdtOracleAccount },
          solanaEndpoint: endpoint, blockchainPrivatePkcs8B64: secrets.blockchainKey, clientPrivatePkcs8B64: secrets.clientKey };
        result = dao ? await supportShineDaoOnSolana(args) : await supportShineUserOnSolana({ ...args, recipientLogin, target });
      }
      status.textContent = `${t('screens.support_phase2.success')} ${result.signature || ''}`;
      try { onSuccess(result); } catch { /* page may have been closed */ }
      donate.hidden = true;
      direct.hidden = true;
      cancel.disabled = false;
      cancel.textContent = t('screens.support_phase2.close');
    } catch (error) {
      status.textContent = toUserMessage(error, t('screens.support_phase2.failed'));
    } finally {
      busy = false;
      donate.disabled = direct.disabled = cancel.disabled = input.disabled = false;
    }
  };
  donate.addEventListener('click', () => void send(false));
  direct.addEventListener('click', () => void send(true));
  input.focus();
  return overlay;
}
