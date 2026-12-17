import { confirmDialog } from './confirm-dialog.js';
import { findUploadedFile } from '../services/arweave-history.js';
import { preparePublicFile, PIECES_THRESHOLD } from '../services/file-preparation-service.js';
import { formatDateTime, formatNumber } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import {
  buildArweaveDataUrl,
  getArweaveUploadPrice,
  loadArweaveFileMetadata,
  sha256HexFromArrayBuffer,
  uploadArweaveFile,
  validateArweaveTxId,
} from '../services/arweave-file-service.js';
import { addArweaveWalletSecret, getArweaveBalance, getArweaveWalletChoices } from '../services/arweave-wallet-service.js';
import { escapeHtml, formatBytes, normalizeAttachment } from '../services/attachment-format.js';
import { getStoredSolanaWalletChoices } from '../services/solana-wallet-service.js';
import { iconHtml } from './ui-icon.js';
import {
  estimateTurboUploadPrice,
  formatTurboCredits,
  getFreeTurboUploadBytesLimit,
  getTurboBalanceForStoredSolanaKey,
  topUpTurboWithSolana,
  uploadFileWithTurbo,
} from '../services/turbo-upload-service.js';

import { addArweaveAttachmentToHistory, readArweaveAttachmentHistory } from '../services/arweave-history.js';
export { addArweaveAttachmentToHistory, readArweaveAttachmentHistory, clearArweaveAttachmentHistory, markArweaveAttachmentPlaced } from '../services/arweave-history.js';

const LAST_WALLET_KEY_PREFIX = 'shine-ui-arweave-last-wallet-v1:';
const RECENT_UPLOAD_MS = 20 * 60 * 1000;

export function formatArweaveHistoryTime(ms) {
  const value = Number(ms || 0);
  if (!Number.isFinite(value) || value <= 0) return '–';
  const diffMs = Date.now() - value;
  if (diffMs >= 0 && diffMs < RECENT_UPLOAD_MS) {
    const minutes = Math.max(1, Math.floor(diffMs / 60000));
    return t('screens.arweave_attachment_manager.text_065', { value1: minutes });
  }
  return formatDateTime(new Date(value));
}

export function formatArweaveHistoryDateTime(ms) {
  const value = Number(ms || 0);
  if (!Number.isFinite(value) || value <= 0) return '–';
  return formatDateTime(new Date(value));
}

export async function getArweaveAttachmentAvailability({ gateway, attachment } = {}) {
  const item = normalizeAttachment(attachment);
  const url = buildArweaveDataUrl({ gateway, txId: item.ar });
  try {
    const response = await fetch(url, { method: 'HEAD', cache: 'no-store' });
    if (response.ok) return { status: 'available', label: t('screens.arweave_attachment_manager.text_001'), url };
  } catch {
    // gateway может временно не отвечать или блокировать HEAD; для UI это всё равно недоступно.
  }
  const ageMs = Date.now() - Number(item.uploadedAtMs || 0);
  if (Number.isFinite(ageMs) && ageMs >= 0 && ageMs < RECENT_UPLOAD_MS) {
    return { status: 'pending', label: t('screens.arweave_attachment_manager.text_002'), url };
  }
  return { status: 'unavailable', label: t('screens.arweave_attachment_manager.text_003'), url };
}

function setText(node, text) {
  if (node) node.textContent = String(text || '');
}

function shortAddress(value) {
  const raw = String(value || '').trim();
  if (raw.length <= 16) return raw;
  return `${raw.slice(0, 8)}...${raw.slice(-6)}`;
}

function lastWalletStorageKey(login) {
  return `${LAST_WALLET_KEY_PREFIX}${String(login || '').trim().toLowerCase() || 'anonymous'}`;
}

function readLastWalletId(login) {
  try {
    return sessionStorage.getItem(lastWalletStorageKey(login)) || '';
  } catch {
    return '';
  }
}

function writeLastWalletId(login, walletId) {
  try {
    const clean = String(walletId || '').trim();
    if (clean) sessionStorage.setItem(lastWalletStorageKey(login), clean);
  } catch {
    // Если sessionStorage недоступен, выбор сохраняется хотя бы в текущем окне менеджера.
  }
}

export async function prepareAvatarImageFile(file) {
  const source = file instanceof File ? file : null;
  if (!source) throw new Error(t('screens.arweave_attachment_manager.text_045'));
  const dataUrl = await new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error(t('screens.arweave_attachment_manager.text_046')));
    reader.readAsDataURL(source);
  });
  const image = await new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => reject(new Error(t('screens.arweave_attachment_manager.text_047')));
    img.src = dataUrl;
  });
  const side = Math.min(image.naturalWidth || image.width, image.naturalHeight || image.height);
  if (!side || side <= 0) throw new Error(t('screens.arweave_attachment_manager.text_048'));
  const canvas = document.createElement('canvas');
  canvas.width = 512;
  canvas.height = 512;
  const ctx = canvas.getContext('2d');
  if (!ctx) throw new Error(t('screens.arweave_attachment_manager.text_049'));
  const sx = Math.max(0, ((image.naturalWidth || image.width) - side) / 2);
  const sy = Math.max(0, ((image.naturalHeight || image.height) - side) / 2);
  ctx.drawImage(image, sx, sy, side, side, 0, 0, 512, 512);
  const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.9));
  if (!blob) throw new Error(t('screens.arweave_attachment_manager.text_050'));
  return new File([blob], 'avatar.jpg', { type: 'image/jpeg', lastModified: Date.now() });
}

export function openArweaveAttachmentManager({
  login,
  storagePwd,
  gateway,
  onSelect,
  selectedTxIds = [],
  historyOnly = false,
  persistToHistory = true,
  allowHistorySelection = true,
  allowExistingTxInput = true,
  mode = 'attachment',
  historyPurpose = '',
  uploadTransport = 'turbo',
  turboKeySource = 'blockchain',
  dialogTitle = '',
  uploadButtonLabel = '',
  deferUpload = false,
  initialPrepared = null,
  initialFile = null,
  initialSha256 = '',
  initialName = '',
  fixedFile = false,
  autoOpenFileDialog = false,
  shineType = '',
  extraUploadTags = [],
  signal = null,
  hostElement = null,
  embedded = false,
} = {}) {
  const cleanLogin = String(login || '').trim();
  const cleanStoragePwd = String(storagePwd || '').trim();
  const cleanGateway = String(gateway || 'https://arweave.net').trim();
  if (!cleanLogin || !cleanStoragePwd) return Promise.reject(new Error(t('screens.arweave_attachment_manager.text_051')));

  const embeddedHost = hostElement instanceof HTMLElement ? hostElement : null;
  const isEmbedded = Boolean(embeddedHost || embedded);
  const root = embeddedHost || document.createElement('div');
  if (!embeddedHost) {
    root.className = 'ar-attachment-manager-root';
    document.body.append(root);
  } else {
    root.classList.add('ar-attachment-manager-embedded-root');
  }

  let closed = false;
  let wallets = [];
  let turboKeyChoices = [];
  let selectedWalletId = readLastWalletId(cleanLogin) || 'derived-blockchain-key';
  const selectedTurboKeySource = 'blockchain';
  let selectedUploadTransport = String(uploadTransport || '').trim().toLowerCase() === 'arweave' ? 'arweave' : 'turbo';
  let uploading = false;
  let selection = 0;
  let selectedFile = null;
  let selectedSha256 = '';
  let selectedPrepared = null;
  let priceInfo = null;
  let balanceInfo = null;
  let autoOpenedFileDialogOnce = false;
  const isAvatarMode = String(mode || '') === 'avatar';
  if (isAvatarMode && !String(uploadTransport || '').trim()) {
    selectedUploadTransport = 'turbo';
  }
  const historyPurposeMode = String(historyPurpose || '').trim();
  const purposeFilter = isAvatarMode || historyPurposeMode === 'avatar' ? 'avatar' : 'attachment';
  const selectedTxIdSet = new Set((Array.isArray(selectedTxIds) ? selectedTxIds : []).map((item) => String(item || '').trim()).filter(Boolean));
  const effectiveDialogTitle = String(dialogTitle || '').trim();
  const effectiveUploadButtonLabel = String(uploadButtonLabel || '').trim();
  const forcedShineType = String(shineType || '').trim();
  const normalizedExtraUploadTags = Array.isArray(extraUploadTags)
    ? extraUploadTags.filter((item) => item?.name && item?.value)
    : [];
  if (initialFile instanceof File) {
    selectedFile = initialFile;
    selectedPrepared = initialPrepared;
    if (initialSha256) selectedSha256 = String(initialSha256 || '').trim().toLowerCase();
  }

  function isTurboUpload() {
    return selectedUploadTransport === 'turbo';
  }

  function selectedWallet() {
    return wallets.find((item) => String(item.id) === String(selectedWalletId)) || wallets[0] || null;
  }

  function close(resolve, result = null) {
    if (closed) return;
    closed = true;
    if (embeddedHost) root.replaceChildren();
    else root.remove();
    resolve(result);
  }

  async function finish(resolve, attachment, { pendingPlacement } = {}) {
    let item;
    try {
      item = persistToHistory
        ? await addArweaveAttachmentToHistory(cleanLogin, attachment, { pendingPlacement })
        : { ...attachment, ...normalizeAttachment(attachment) };
    } catch (error) {
      if (closed) return;
      const message = document.createElement('p');
      message.className = 'meta-muted inline-error';
      message.textContent = t('screens.arweave_attachment_manager.history_write_error') + ' ' + attachment.ar;
      const retry = document.createElement('button');
      retry.type = 'button';
      retry.className = 'primary-btn';
      retry.textContent = t('screens.arweave_attachment_manager.history_retry');
      retry.onclick = () => {
        retry.disabled = true;
        void finish(resolve, attachment, { pendingPlacement });
      };
      const card = root.querySelector('.ar-attachment-manager-card') || root;
      card.querySelectorAll('button:not([data-action="cancel"]),input,select').forEach(el => { el.disabled = true; });
      card.querySelector('[data-save-retry]')?.remove();
      const panel = document.createElement('div');
      panel.dataset.saveRetry = 'true';
      panel.append(message, retry);
      card.prepend(panel);
      return;
    }
    if (closed) return;
    if (!historyOnly && typeof onSelect === 'function') onSelect(item);
    close(resolve, item);
  }

  return new Promise((resolve) => {
    const onAbort = () => close(resolve, null);
    if (signal?.aborted) { onAbort(); return; }
    signal?.addEventListener('abort', onAbort, { once: true });
    const shellOpen = (extraClass = '') => isEmbedded
      ? `<div class="stack ar-attachment-manager-card ar-attachment-manager-card--embedded ${extraClass}">`
      : `<div class="modal" data-ar-attach-modal="true"><div class="modal-card stack ar-attachment-manager-card ${extraClass}">`;
    const shellClose = () => isEmbedded ? '</div>' : '</div></div>';
    const bindBackdrop = () => {
      if (isEmbedded) return;
      const modal = root.querySelector('[data-ar-attach-modal="true"]');
      modal?.addEventListener('click', (event) => {
        if (!uploading && event.target === modal) close(resolve, null);
      });
    };

    const renderWalletOptions = () => wallets.map((wallet) => (
      `<option value="${escapeHtml(wallet.id)}">${escapeHtml(wallet.isDefault ? t('screens.arweave_attachment_manager.text_013') : wallet.label)} · ${escapeHtml(shortAddress(wallet.address))}</option>`
    )).join('');

    const loadWallets = async (errorEl = null) => {
      try {
        wallets = await getArweaveWalletChoices({ login: cleanLogin, storagePwd: cleanStoragePwd });
        if (!wallets.some((item) => String(item.id) === String(selectedWalletId))) {
          selectedWalletId = String(wallets[0]?.id || 'derived-blockchain-key');
        }
        writeLastWalletId(cleanLogin, selectedWalletId);
      } catch (error) {
        setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_052'));
      }
    };

    const loadTurboKeyChoices = async (errorEl = null) => {
      try {
        turboKeyChoices = await getStoredSolanaWalletChoices({
          login: cleanLogin,
          storagePwd: cleanStoragePwd,
        });
        if (!turboKeyChoices.some((item) => String(item.keySource) === 'blockchain')) {
          throw new Error(t('screens.arweave_attachment_manager.text_053'));
        }
      } catch (error) {
        setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_054'));
      }
    };

    const updateBalanceButton = () => {
      const button = root.querySelector('[data-action="check-balance"]');
      if (!button) return;
      if (isTurboUpload()) {
        button.textContent = balanceInfo
          ? t('screens.arweave_attachment_manager.text_066', { value1: formatTurboCredits(balanceInfo.effectiveCredits, 6) })
          : t('screens.arweave_attachment_manager.text_014');
        return;
      }
      button.textContent = balanceInfo
        ? t('screens.arweave_attachment_manager.text_067', { value1: formatNumber(Number(balanceInfo.ar || 0), { maximumFractionDigits: 6 }) })
        : t('screens.arweave_attachment_manager.text_015');
    };

    const renderTurboMeta = (mainMetaEl) => {
      updateBalanceButton();
      if (!mainMetaEl) return;
      if (!selectedFile) {
        mainMetaEl.innerHTML = '';
        return;
      }
      const uploadPrice = priceInfo ? `${formatTurboCredits(priceInfo.credits, 6)} credits` : '';
      const fileSize = formatBytes(selectedFile.size);
      const isFreeSize = Number(selectedFile.size || 0) <= getFreeTurboUploadBytesLimit();
      mainMetaEl.innerHTML = `
        ${fixedFile ? '<div>' + escapeHtml(initialName || selectedFile.name) + '</div>' : ''}
        <div class="ar-attachment-summary">${th('remaining.file_upload.size')}${escapeHtml(fileSize)} · ${isFreeSize
          ? t('screens.arweave_attachment_manager.text_016')
          : (uploadPrice ? t('screens.arweave_attachment_manager.text_068', { value1: escapeHtml(uploadPrice) }) : t('screens.arweave_attachment_manager.text_017'))}</div>
        <details class="ar-attachment-details">
          <summary>${th('screens.arweave_attachment_manager.text_070')}</summary>
          <div>SHA-256: ${escapeHtml(selectedSha256 || '–')}</div>
          ${uploadPrice ? `<div>${th('remaining.file_upload.turbo_price')}${escapeHtml(uploadPrice)}</div>` : ''}
          <div>${th('remaining.file_upload.free_up_to')}${escapeHtml(formatBytes(getFreeTurboUploadBytesLimit()))}</div>
        </details>
      `;
    };

    const refreshTurboBalance = async (mainMetaEl, errorEl) => {
      try {
        balanceInfo = await getTurboBalanceForStoredSolanaKey({
          login: cleanLogin,
          storagePwd: cleanStoragePwd,
          keySource: selectedTurboKeySource,
        });
        renderTurboMeta(mainMetaEl);
        if (errorEl && String(errorEl.textContent || '').includes('Turbo balance')) {
          setText(errorEl, '');
        }
      } catch (error) {
        setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_055'));
      }
    };

    const promptTurboTopUp = async (mainMetaEl, errorEl) => {
      await refreshTurboBalance(mainMetaEl, errorEl);
      const previous = document.getElementById('turbo-topup-modal');
      previous?.remove();
      const overlay = document.createElement('div');
      overlay.id = 'turbo-topup-modal';
      overlay.className = 'modal ar-balance-modal';
      const sol = String(balanceInfo?.solBalance ?? '–');
      const credits = balanceInfo ? formatTurboCredits(balanceInfo.effectiveCredits, 6) : '–';
      const address = String(balanceInfo?.address || '').trim();
      overlay.innerHTML = `
        <div class="modal-card stack ar-balance-modal__card" role="dialog" aria-modal="true">
          <h3 class="modal-title">${t('dialogs.modals.arweave_attachment_manager.label_001')}</h3>
          <p class="ar-attachment-note">${t('dialogs.modals.arweave_attachment_manager.label_002')}</p>
          <div class="ar-balance-grid">
            <div><span>${t('dialogs.modals.arweave_attachment_manager.label_003')}</span><strong>${escapeHtml(shortAddress(address || '–'))}</strong></div>
            <div><span>${t('dialogs.modals.arweave_attachment_manager.label_004')}</span><strong>${escapeHtml(sol)} SOL</strong></div>
            <div><span>${t('dialogs.modals.arweave_attachment_manager.label_005')}</span><strong>${escapeHtml(credits)}</strong></div>
          </div>
          <label class="form-field"><span>${t('dialogs.modals.arweave_attachment_manager.label_006')}</span><input class="input" data-role="amount" inputmode="decimal" value="0.01" /></label>
          <p class="inline-error" data-role="topup-error"></p>
          <div class="form-actions-grid">
            <button class="secondary-btn" type="button" data-action="cancel">${t('dialogs.modals.arweave_attachment_manager.label_007')}</button>
            <button class="primary-btn" type="button" data-action="confirm">${t('dialogs.modals.arweave_attachment_manager.label_008')}</button>
          </div>
        </div>`;
      document.body.append(overlay);
      await new Promise((done) => {
        const finish = () => { overlay.remove(); done(); };
        overlay.querySelector('[data-action="cancel"]')?.addEventListener('click', finish);
        overlay.addEventListener('click', (event) => { if (event.target === overlay) finish(); });
        overlay.querySelector('[data-action="confirm"]')?.addEventListener('click', async () => {
          const amount = String(overlay.querySelector('[data-role="amount"]')?.value || '').trim();
          const localError = overlay.querySelector('[data-role="topup-error"]');
          const btn = overlay.querySelector('[data-action="confirm"]');
          if (btn) btn.disabled = true;
          setText(localError, t('screens.arweave_attachment_manager.text_004'));
          try {
            const result = await topUpTurboWithSolana({
              login: cleanLogin,
              storagePwd: cleanStoragePwd,
              keySource: selectedTurboKeySource,
              amountSol: amount,
            });
            await refreshTurboBalance(mainMetaEl, errorEl);
            setText(errorEl, t('screens.arweave_attachment_manager.text_069', { value1: result.txId || t('screens.arweave_attachment_manager.text_056') }));
            finish();
          } catch (error) {
            setText(localError, error?.message || t('screens.arweave_attachment_manager.text_057'));
            if (btn) btn.disabled = false;
          }
        });
      });
    };

    const showArweaveTopUp = async (mainMetaEl, errorEl) => {
      const wallet = selectedWallet();
      if (!wallet?.address) {
        setText(errorEl, t('screens.arweave_attachment_manager.text_005'));
        return;
      }
      try {
        balanceInfo = await getArweaveBalance({ gateway: cleanGateway, address: wallet.address });
        renderArweaveMeta(mainMetaEl);
      } catch {
        // Адрес всё равно можно показать для пополнения.
      }
      const previous = document.getElementById('arweave-topup-modal');
      previous?.remove();
      const overlay = document.createElement('div');
      overlay.id = 'arweave-topup-modal';
      overlay.className = 'modal ar-balance-modal';
      overlay.innerHTML = `
        <div class="modal-card stack ar-balance-modal__card" role="dialog" aria-modal="true">
          <h3 class="modal-title">${t('dialogs.modals.arweave_attachment_manager.label_009')}</h3>
          <p class="ar-attachment-note">${t('dialogs.modals.arweave_attachment_manager.label_010')}</p>
          <div class="ar-wallet-address" data-role="address">${escapeHtml(wallet.address)}</div>
          <div class="ar-balance-grid"><div><span>${t('dialogs.modals.arweave_attachment_manager.label_011')}</span><strong>${escapeHtml(formatNumber(Number(balanceInfo?.ar || 0), { maximumFractionDigits: 6 }))} AR</strong></div></div>
          <div class="form-actions-grid">
            <button class="secondary-btn" type="button" data-action="copy">${t('dialogs.modals.arweave_attachment_manager.label_012')}</button>
            <button class="primary-btn" type="button" data-action="close">${t('dialogs.modals.arweave_attachment_manager.label_013')}</button>
          </div>
        </div>`;
      document.body.append(overlay);
      overlay.querySelector('[data-action="copy"]')?.addEventListener('click', async () => {
        try { await navigator.clipboard.writeText(wallet.address); } catch { /* ignore */ }
      });
      const closeOverlay = () => overlay.remove();
      overlay.querySelector('[data-action="close"]')?.addEventListener('click', closeOverlay);
      overlay.addEventListener('click', (event) => { if (event.target === overlay) closeOverlay(); });
    };

    const renderArweaveMeta = (mainMetaEl) => {
      updateBalanceButton();
      if (!mainMetaEl) return;
      if (!selectedFile) {
        mainMetaEl.innerHTML = '';
        return;
      }
      mainMetaEl.innerHTML = `
        ${isAvatarMode ? '' : `<div>${th('remaining.file_upload.name')}${escapeHtml(selectedFile.name || 'file')}</div>`}
        <div>${th('remaining.file_upload.size_label')}${escapeHtml(formatBytes(selectedFile.size || 0))}</div>
        <div>SHA-256: ${escapeHtml(selectedSha256 || '–')}</div>
        ${priceInfo ? `<div>${th('remaining.file_upload.price')}${escapeHtml(formatNumber(Number(priceInfo.ar || 0), { maximumFractionDigits: 6 }))} AR</div>` : ''}
      `;
    };

    const recalculateArweaveState = async (mainMetaEl, errorEl, uploadBtn) => {
      uploadBtn.disabled = true;
      priceInfo = null;
      balanceInfo = null;
      setText(errorEl, '');
      if (!selectedFile || !selectedSha256) {
        setText(mainMetaEl, '');
        return;
      }
      const wallet = selectedWallet();
      if (!wallet?.address) {
        setText(errorEl, t('screens.arweave_attachment_manager.text_058'));
        return;
      }
      const mainPrice = await getArweaveUploadPrice({ gateway: cleanGateway, byteLength: selectedFile.size });
      const totalWinston = BigInt(mainPrice.winston);
      balanceInfo = await getArweaveBalance({ gateway: cleanGateway, address: wallet.address });
      priceInfo = {
        ar: Number(totalWinston) / 1e12,
        winston: totalWinston.toString(),
      };
      renderArweaveMeta(mainMetaEl);
      const hasFunds = BigInt(balanceInfo.winston) >= totalWinston;
      if (!hasFunds) {
        setText(errorEl, t('screens.arweave_attachment_manager.text_006'));
        return;
      }
      uploadBtn.disabled = false;
    };

    const refreshTurboStateForCurrentFile = async (mainMetaEl, errorEl, uploadBtn) => {
      uploadBtn.disabled = true;
      priceInfo = null;
      balanceInfo = null;
      setText(errorEl, '');
      if (!selectedFile || !selectedSha256) {
        renderTurboMeta(mainMetaEl);
        return;
      }
      try {
        const mainPrice = await estimateTurboUploadPrice({
          login: cleanLogin,
          storagePwd: cleanStoragePwd,
          keySource: selectedTurboKeySource,
          byteLength: selectedFile.size,
        });
        const totalWinc = BigInt(mainPrice.winc);
        priceInfo = {
          ...mainPrice,
          byteLength: Number(selectedFile.size || 0),
          isFree: Number(selectedFile.size || 0) <= getFreeTurboUploadBytesLimit(),
          winc: totalWinc.toString(),
          credits: Number(totalWinc) / 1_000_000_000_000,
        };
        balanceInfo = await getTurboBalanceForStoredSolanaKey({
          login: cleanLogin,
          storagePwd: cleanStoragePwd,
          keySource: selectedTurboKeySource,
        });
        renderTurboMeta(mainMetaEl);
        if (!priceInfo.isFree && BigInt(balanceInfo.effectiveWinc) < BigInt(priceInfo.winc)) {
          setText(errorEl, t('screens.arweave_attachment_manager.text_007'));
          return;
        }
        uploadBtn.disabled = false;
      } catch (error) {
        setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_059'));
      }
    };

    const showUpload = async () => {
      const turboMode = isTurboUpload();
      const titleText = effectiveDialogTitle
        || (isAvatarMode ? t('screens.arweave_attachment_manager.text_018') : (historyOnly ? t('screens.arweave_attachment_manager.text_019') : t('screens.arweave_attachment_manager.text_020')));
      const uploadText = effectiveUploadButtonLabel || (historyOnly ? t('screens.arweave_attachment_manager.text_021') : t('screens.arweave_attachment_manager.text_022'));
      const canShowHistory = allowHistorySelection;
      const canShowExisting = allowExistingTxInput;
      root.innerHTML = `${shellOpen()}
            ${isEmbedded ? '' : `<div class="ar-attachment-manager-head">
              <h3 class="modal-title">${escapeHtml(titleText)}</h3>
              <button class="icon-btn ar-attachment-manager-close" type="button" data-action="cancel" aria-label="${t('dialogs.remaining.components.arweave_attachment_manager.markup.zakryt')}">${iconHtml('close')}</button>
            </div>`}
            ${deferUpload ? '' : `<div class="tabs tabs--auto" role="radiogroup" aria-label="${t('dialogs.remaining.components.arweave_attachment_manager.markup.sposob_zagruzki')}">
              <button class="tab-btn" role="radio" aria-checked="${turboMode}" type="button" data-action="switch-turbo">Turbo</button>
              <button class="tab-btn" role="radio" aria-checked="${!turboMode}" type="button" data-action="switch-arweave">${t('dialogs.remaining.components.arweave_attachment_manager.markup.napryamuyu_v_arweave')}</button>
            </div>
            ${turboMode
              ? `
                <p class="ar-attachment-note"><strong>Turbo</strong> ${th('screens.arweave_attachment_manager.text_071')}</p>
              `
              : `
                <div class="form-field">
                  <label for="ar-attach-wallet">${th('screens.arweave_attachment_manager.text_072')}</label>
                  <select class="select ar-attachment-wallet-select" id="ar-attach-wallet"></select>
                  <button class="text-btn ar-attachment-link" type="button" data-action="add-wallet">${th('screens.arweave_attachment_manager.text_073')}</button>
                </div>
                <p class="ar-attachment-note">${th('screens.arweave_attachment_manager.text_074')}</p>${isAvatarMode ? t('screens.arweave_attachment_manager.text_023') : ''}
              `}
`}
            ${canShowHistory || canShowExisting ? `
              <div class="ar-attachment-alt-sources">
                ${canShowHistory ? `<button class="text-btn ar-attachment-link" type="button" data-action="history-top">${isAvatarMode ? t('screens.arweave_attachment_manager.text_024') : t('screens.arweave_attachment_manager.text_025')}</button>` : ''}
                ${canShowExisting ? `<button class="text-btn ar-attachment-link" type="button" data-action="existing-top">${isAvatarMode ? t('screens.arweave_attachment_manager.text_026') : t('screens.arweave_attachment_manager.text_027')}</button>` : ''}
              </div>` : ''}
            ${fixedFile ? '' : `<label class="ar-attachment-file-picker">
              <input class="ar-attachment-file-input" id="ar-attach-file" type="file" ${isAvatarMode ? 'accept="image/*"' : ''} />
              <span class="ar-attachment-file-btn">${th('screens.arweave_attachment_manager.text_075')}</span>
              <span class="ar-attachment-file-name" data-file-name="true">${th('screens.arweave_attachment_manager.text_076')}</span>
            </label>`}
            <div class="ar-attachment-meta" data-meta-main="true"></div>
            <p class="meta-muted inline-error" data-error="true"></p>
            ${deferUpload ? '' : `<div class="form-actions-grid">
              ${turboMode ? t('screens.arweave_attachment_manager.text_028') : t('screens.arweave_attachment_manager.text_029')}
              <button class="primary-btn" type="button" data-action="upload" disabled>${escapeHtml(uploadText)}</button>
            </div>
`}
          ${shellClose()}
      `;
      bindBackdrop();
      const walletEl = root.querySelector('#ar-attach-wallet');
      const fileEl = root.querySelector('#ar-attach-file');
      const mainMetaEl = root.querySelector('[data-meta-main="true"]');
      const errorEl = root.querySelector('[data-error="true"]');
      const uploadBtn = root.querySelector('[data-action="upload"]');

      root.querySelector('[data-action="switch-arweave"]')?.addEventListener('click', async () => {
        if (selectedUploadTransport === 'arweave') return;
        selectedUploadTransport = 'arweave';
        if (!fixedFile) {
          selectedFile = null;
          selectedSha256 = '';
          selectedPrepared = null;
        }
        priceInfo = null;
        balanceInfo = null;
        await showUpload();
      });
      root.querySelector('[data-action="switch-turbo"]')?.addEventListener('click', async () => {
        if (selectedUploadTransport === 'turbo') return;
        selectedUploadTransport = 'turbo';
        if (!fixedFile) {
          selectedFile = null;
          selectedSha256 = '';
          selectedPrepared = null;
        }
        priceInfo = null;
        balanceInfo = null;
        await showUpload();
      });
      root.querySelector('[data-action="history-top"]')?.addEventListener('click', showHistory);
      root.querySelector('[data-action="existing-top"]')?.addEventListener('click', showExisting);

      root.querySelectorAll('[data-action="cancel"]').forEach((btn) => btn.addEventListener('click', () => close(resolve, null)));
      if (!deferUpload && turboMode) {
        await loadTurboKeyChoices(errorEl);
        if (!selectedFile) await refreshTurboStateForCurrentFile(mainMetaEl, errorEl, uploadBtn);
      } else if (!deferUpload) {
        await loadWallets(errorEl);
        if (walletEl) {
          walletEl.innerHTML = renderWalletOptions();
          walletEl.value = selectedWalletId;
          walletEl.addEventListener('change', () => {
            selectedWalletId = String(walletEl.value || '');
            writeLastWalletId(cleanLogin, selectedWalletId);
            uploadBtn.disabled = true;
            if (fixedFile) {
              void recalculateArweaveState(mainMetaEl, errorEl, uploadBtn)
                .catch(error => setText(errorEl, error.message));
              return;
            }
            selectedFile = null;
            selectedSha256 = '';
                priceInfo = null;
            balanceInfo = null;
            if (fileEl) fileEl.value = '';
            setText(mainMetaEl, '');
          });
        }
      }

      root.querySelector('[data-action="topup"]')?.addEventListener('click', async () => {
        await promptTurboTopUp(mainMetaEl, errorEl);
        if (turboMode && selectedFile && selectedSha256) {
          await refreshTurboStateForCurrentFile(mainMetaEl, errorEl, uploadBtn);
        }
      });
      root.querySelector('[data-action="check-balance"]')?.addEventListener('click', async () => {
        if (turboMode) {
          await refreshTurboBalance(mainMetaEl, errorEl);
          if (selectedFile && selectedSha256) await refreshTurboStateForCurrentFile(mainMetaEl, errorEl, uploadBtn);
        } else {
          const wallet = selectedWallet();
          if (!wallet?.address) { setText(errorEl, t('screens.arweave_attachment_manager.text_008')); return; }
          try {
            balanceInfo = await getArweaveBalance({ gateway: cleanGateway, address: wallet.address });
            renderArweaveMeta(mainMetaEl);
            setText(errorEl, '');
          } catch (error) {
            setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_060'));
          }
        }
      });
      root.querySelector('[data-action="arweave-topup"]')?.addEventListener('click', async () => {
        await showArweaveTopUp(mainMetaEl, errorEl);
      });
      if (!turboMode) {
        root.querySelector('[data-action="add-wallet"]')?.addEventListener('click', showAddWallet);
      }

      fileEl?.addEventListener('change', () => {
        const nameEl = root.querySelector('[data-file-name="true"]');
        if (nameEl) nameEl.textContent = fileEl.files?.[0]?.name || t('dialogs.modals.arweave_attachment_manager.label_014');
      });
      fileEl?.addEventListener('change', async () => {
        selectedFile = fileEl.files?.[0] || null;
        selectedSha256 = '';
        selectedPrepared = null;
        priceInfo = null;
        balanceInfo = null;
        if (uploadBtn) uploadBtn.disabled = true;
        setText(errorEl, '');
        setText(mainMetaEl, '');
        if (!selectedFile) return;

        try {
          if (isAvatarMode && !String(selectedFile.type || '').startsWith('image/')) {
            throw new Error(t('screens.arweave_attachment_manager.text_061'));
          }
          const revision = ++selection;
          const original = selectedFile;
          const current = () => !closed && revision === selection && root.contains(fileEl) && fileEl.files?.[0] === original;
          const file = isAvatarMode ? await prepareAvatarImageFile(original) : original;
          if (!current()) return;
          const sha = await sha256HexFromArrayBuffer(await file.arrayBuffer());
          const prepared = await preparePublicFile(file, { includeRoot: isAvatarMode || file.size > PIECES_THRESHOLD });
          if (!current()) return;
          if (persistToHistory) {
            const match = await findUploadedFile(cleanLogin, sha, file.size, purposeFilter);
            if (!current()) return;
            if (match && !selectedTxIdSet.has(match.ar) && (!match.pr || !prepared.pr || match.pr === prepared.pr)) {
              const reuse = await confirmDialog({
                title: t('screens.arweave_attachment_manager.duplicate'),
                text: match.name + ' · ' + match.ar,
                confirmLabel: t('screens.arweave_attachment_manager.reuse'),
                cancelLabel: t('screens.arweave_attachment_manager.new_upload'),
                aboveEditor: true, signal,
              });
              if (!current()) return;
              if (reuse) {
                await finish(resolve, { ...match, name: isAvatarMode ? match.name : file.name, pr: prepared.pr, mm: prepared.mm });
                return;
              }
            }
          }
          if (deferUpload) {
            close(resolve, { name: file.name, size: file.size, sha256: sha, localFile: file, prepared });
            return;
          }
          selectedFile = file;
          selectedSha256 = sha;
          selectedPrepared = prepared;
          if (turboMode) {
            await refreshTurboStateForCurrentFile(mainMetaEl, errorEl, uploadBtn);
          } else {
            await recalculateArweaveState(mainMetaEl, errorEl, uploadBtn);
          }
        } catch (error) {
          setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_062'));
        }
      });


      uploadBtn?.addEventListener('click', async () => {
        if (uploading || closed || !root.contains(uploadBtn)) return;
        if (!selectedFile || !selectedSha256) {
          setText(errorEl, t('screens.arweave_attachment_manager.text_009'));
          return;
        }
        if (!turboMode) {
          const wallet = selectedWallet();
          if (!wallet?.jwk) {
            setText(errorEl, t('screens.arweave_attachment_manager.text_010'));
            return;
          }
        }
        uploading = true;
        const controls = [...root.querySelectorAll('input:not(:disabled),select:not(:disabled),button:not(:disabled):not([data-action="cancel"])')];
        controls.forEach(control => { control.disabled = true; });
        uploadBtn.disabled = true;
        setText(errorEl, turboMode ? t('screens.arweave_attachment_manager.text_030') : t('screens.arweave_attachment_manager.text_031'));
        try {
          const uploadingFile = selectedFile;
          const uploadingHash = selectedSha256;
          const prepared = selectedPrepared || await preparePublicFile(uploadingFile, {
            includeRoot: isAvatarMode || uploadingFile.size > PIECES_THRESHOLD,
          });
          const uploaded = turboMode
            ? await uploadFileWithTurbo({
              login: cleanLogin,
              storagePwd: cleanStoragePwd,
              keySource: selectedTurboKeySource,
              file: uploadingFile,
              shineType: forcedShineType || (isAvatarMode ? 'avatar' : 'attachment'),
              tags: [
                { name: 'SHiNE-Login', value: cleanLogin },
                { name: isAvatarMode ? 'SHiNE-Avatar' : 'SHiNE-Attachment-Name', value: isAvatarMode ? '1' : (uploadingFile.name || 'file') },
                ...normalizedExtraUploadTags,
              ],
            })
            : await uploadArweaveFile({
              gateway: cleanGateway,
              jwk: selectedWallet()?.jwk,
              file: uploadingFile,
              shineType: forcedShineType || (isAvatarMode ? 'avatar' : 'attachment'),
              tags: [
                { name: 'SHiNE-Login', value: cleanLogin },
                { name: isAvatarMode ? 'SHiNE-Avatar' : 'SHiNE-Attachment-Name', value: isAvatarMode ? '1' : (uploadingFile.name || 'file') },
                ...normalizedExtraUploadTags,
              ],
            });
          if (!validateArweaveTxId(uploaded.id)) throw new Error(t('remaining.attachment_errors.invalid_arweave_transaction_id'));
          await finish(resolve, {
            pr: prepared.pr, mm: prepared.mm,
            name: isAvatarMode ? t('screens.arweave_attachment_manager.text_032') : (initialName || uploadingFile.name || 'file'),
            size: uploadingFile.size,
            sha256: uploadingHash,
            ar: uploaded.id,
            uploadTransport: turboMode ? 'turbo' : 'arweave',
            uploadedAtMs: Date.now(),
            purpose: isAvatarMode ? 'avatar' : 'attachment',
          }, { pendingPlacement: true });
        } catch (error) {
          uploading = false;
          controls.forEach(control => { control.disabled = false; });
          uploadBtn.disabled = false;
          setText(errorEl, error?.message || (turboMode ? t('screens.arweave_attachment_manager.text_033') : t('screens.arweave_attachment_manager.text_034')));
        }
      });

      if (selectedFile && selectedSha256) {
        if (turboMode) {
          await refreshTurboStateForCurrentFile(mainMetaEl, errorEl, uploadBtn);
        } else {
          await recalculateArweaveState(mainMetaEl, errorEl, uploadBtn)
            .catch(error => setText(errorEl, error.message));
        }
      }

      if (!fixedFile && autoOpenFileDialog && !autoOpenedFileDialogOnce) {
        autoOpenedFileDialogOnce = true;
        window.setTimeout(() => fileEl?.click(), 0);
      }
    };

    const showExisting = () => {
      root.innerHTML = `${shellOpen()}
            <h3 class="modal-title">${isAvatarMode ? t('screens.arweave_attachment_manager.text_035') : t('screens.arweave_attachment_manager.text_036')}</h3>
            <label class="meta-muted" for="ar-existing-txid">Transaction ID</label>
            <input class="input" id="ar-existing-txid" type="text" maxlength="64" placeholder="${t('dialogs.remaining.components.arweave_attachment_manager.markup.43_simvola_txid')}" />
            ${isAvatarMode ? '' : `
            <label class="meta-muted" for="ar-existing-name">${th('screens.arweave_attachment_manager.text_077')}</label>
            <input class="input" id="ar-existing-name" type="text" maxlength="180" placeholder="${th('screens.arweave_attachment_manager.text_078')}" />
            `}
            <div class="ar-attachment-meta" data-meta="true"></div>
            <p class="meta-muted inline-error" data-error="true"></p>
            <div class="form-actions-grid">
              <button class="secondary-btn" type="button" data-action="back">${t('dialogs.remaining.components.arweave_attachment_manager.markup.nazad')}</button>
              <button class="primary-btn" type="button" data-action="check">${t('dialogs.remaining.components.arweave_attachment_manager.markup.skachat_i_proverit')}</button>
            </div>
          ${shellClose()}
      `;
      bindBackdrop();
      const txEl = root.querySelector('#ar-existing-txid');
      const nameEl = root.querySelector('#ar-existing-name');
      const metaEl = root.querySelector('[data-meta="true"]');
      const errorEl = root.querySelector('[data-error="true"]');
      const checkBtn = root.querySelector('[data-action="check"]');
      root.querySelector('[data-action="back"]')?.addEventListener('click', showUpload);
      checkBtn?.addEventListener('click', async () => {
        const txId = String(txEl?.value || '').trim();
        const name = isAvatarMode ? t('screens.arweave_attachment_manager.text_037') : (String(nameEl?.value || '').trim() || 'arweave-file');
        if (!validateArweaveTxId(txId)) {
          setText(errorEl, t('screens.arweave_attachment_manager.text_011'));
          return;
        }
        checkBtn.disabled = true;
        setText(errorEl, t('screens.arweave_attachment_manager.text_012'));
        setText(metaEl, '');
        try {
          const meta = await loadArweaveFileMetadata({ gateway: cleanGateway, txId });
          const item = normalizeAttachment({
            name,
            size: meta.sizeBytes,
            sha256: meta.sha256Hex,
            ar: txId,
            uploadedAtMs: Date.now(),
            purpose: isAvatarMode ? 'avatar' : 'attachment',
          });
          metaEl.innerHTML = `
            <div>${th('remaining.file_upload.size_label')}${escapeHtml(formatBytes(item.size))}</div>
            <div>SHA-256: ${escapeHtml(item.sha256)}</div>
          `;
          setText(errorEl, '');
          const addBtn = document.createElement('button');
          addBtn.className = 'primary-btn';
          addBtn.type = 'button';
          addBtn.textContent = isAvatarMode ? t('dialogs.modals.arweave_attachment_manager.label_015') : (historyOnly ? t('screens.arweave_attachment_manager.text_038') : t('screens.arweave_attachment_manager.text_039'));
          addBtn.addEventListener('click', () => finish(resolve, { ...item, purpose: isAvatarMode ? 'avatar' : 'attachment' }, { pendingPlacement: historyOnly && !isAvatarMode }));
          metaEl.append(addBtn);
        } catch (error) {
          setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_063'));
          checkBtn.disabled = false;
        }
      });
      window.setTimeout(() => txEl?.focus(), 0);
    };

    const showHistory = async () => {
      const current = root.querySelector('[data-action="history-top"]');
      let history;
      try {
        history = await readArweaveAttachmentHistory(cleanLogin);
      } catch {
        setText(root.querySelector('[data-error]'), t('screens.arweave_attachment_manager.history_error'));
        return;
      }
      if (closed || !root.contains(current)) return;
      const rows = history
        .filter((item) => purposeFilter === 'avatar' ? item.purpose === 'avatar' : item.purpose !== 'avatar')
        .slice()
        .reverse();
      root.innerHTML = `${shellOpen('ar-attachment-manager-card--wide')}
            <h3 class="modal-title">${t('dialogs.remaining.components.arweave_attachment_manager.markup.zhurnal_zagruzhennyh_faylov')}</h3>
            <p class="meta-muted">${t('dialogs.remaining.components.arweave_attachment_manager.markup.zhurnal_hranitsya_tolko_v_etoy_brauzernoy_sessii')}</p>
            <div class="ar-attachment-history-tiles" data-history-scroll="true">
              ${rows.length ? rows.map((item, index) => {
                const isSelected = selectedTxIdSet.has(item.ar);
                return `
                  <article class="ar-attachment-history-tile${isSelected ? ' is-selected' : ''}" data-history-tile="${index}">
                    <strong class="ar-attachment-history-name">${escapeHtml(item.name)}${item.purpose === 'avatar' ? t('screens.arweave_attachment_manager.text_040') : ''}</strong>
                    <div class="ar-attachment-history-meta-row">
                      <span>${escapeHtml(formatBytes(item.size))}</span>
                      <span>${escapeHtml(formatArweaveHistoryTime(item.uploadedAtMs))}</span>
                      <span class="ar-attachment-status ar-attachment-status--pending" data-status="${index}">${th('screens.arweave_attachment_manager.text_079')}</span>
                      ${item.pendingPlacement ? t('screens.arweave_attachment_manager.text_041') : ''}
                    </div>
                    <div class="mono-cell ar-attachment-history-txid">${escapeHtml(item.ar)}</div>
                    <button class="${isSelected ? 'secondary-btn' : 'ghost-btn'}" type="button" data-pick="${index}" ${isSelected ? 'disabled' : ''}>${isSelected ? t('screens.arweave_attachment_manager.text_042') : t('screens.arweave_attachment_manager.text_043')}</button>
                  </article>
                `;
              }).join('') : t('screens.arweave_attachment_manager.text_044')}
            </div>
            <div class="form-actions-grid">
              <button class="secondary-btn" type="button" data-action="back">${t('dialogs.remaining.components.arweave_attachment_manager.markup.nazad')}</button>
            </div>
          ${shellClose()}
      `;
      bindBackdrop();
      const scrollEl = root.querySelector('[data-history-scroll="true"]');
      window.setTimeout(() => {
        if (scrollEl) scrollEl.scrollTop = scrollEl.scrollHeight;
      }, 0);
      root.querySelector('[data-action="back"]')?.addEventListener('click', showUpload);
      root.querySelectorAll('[data-pick]').forEach((button) => {
        button.addEventListener('click', () => {
          const index = Number(button.getAttribute('data-pick'));
          const item = rows[index];
          if (item) finish(resolve, item);
        });
      });
      observeUploadStatuses(root.querySelectorAll('[data-status]'), rows, cleanGateway);
    };

    const showAddWallet = () => {
      root.innerHTML = `${shellOpen()}
            <h3 class="modal-title">${t('dialogs.remaining.components.arweave_attachment_manager.markup.dobavit_arweave_koshelyok')}</h3>
            <p class="meta-muted">${t('dialogs.remaining.components.arweave_attachment_manager.markup.vstavte_json_jwk_ili_korotkuyu_stroku_base64url_json_jwk_kly')}</p>
            <label class="meta-muted" for="ar-wallet-label">${t('dialogs.remaining.components.arweave_attachment_manager.markup.nazvanie')}</label>
            <input class="input" id="ar-wallet-label" type="text" maxlength="80" placeholder="${t('dialogs.remaining.components.arweave_attachment_manager.markup.naprimer_osnovnoy_ar')}" />
            <label class="meta-muted" for="ar-wallet-secret">${t('dialogs.remaining.components.arweave_attachment_manager.markup.sekret_arweave')}</label>
            <textarea class="input" id="ar-wallet-secret" rows="7" placeholder="${t('dialogs.remaining.components.arweave_attachment_manager.markup.json_jwk_ili_base64url_json')}"></textarea>
            <p class="meta-muted inline-error" data-error="true"></p>
            <div class="form-actions-grid">
              <button class="secondary-btn" type="button" data-action="back">${t('dialogs.remaining.components.arweave_attachment_manager.markup.nazad')}</button>
              <button class="primary-btn" type="button" data-action="save">${t('dialogs.remaining.components.arweave_attachment_manager.markup.dobavit')}</button>
            </div>
          ${shellClose()}
      `;
      bindBackdrop();
      const labelEl = root.querySelector('#ar-wallet-label');
      const secretEl = root.querySelector('#ar-wallet-secret');
      const errorEl = root.querySelector('[data-error="true"]');
      const saveBtn = root.querySelector('[data-action="save"]');
      root.querySelector('[data-action="back"]')?.addEventListener('click', showUpload);
      saveBtn?.addEventListener('click', async () => {
        saveBtn.disabled = true;
        setText(errorEl, '');
        try {
          const wallet = await addArweaveWalletSecret({
            login: cleanLogin,
            storagePwd: cleanStoragePwd,
            label: String(labelEl?.value || '').trim(),
            secret: String(secretEl?.value || '').trim(),
          });
          selectedWalletId = wallet.id;
          writeLastWalletId(cleanLogin, selectedWalletId);
          await showUpload();
        } catch (error) {
          saveBtn.disabled = false;
          setText(errorEl, error?.message || t('screens.arweave_attachment_manager.text_064'));
        }
      });
    };

    void showUpload();
  });
}

// A 2,000-entry journal must not start 2,000 gateway requests on open.
export function observeUploadStatuses(nodes, rows, gateway) {
  const update = async node => {
    const item = rows[Number(node.dataset.status ?? node.dataset.statusIndex)];
    const result = await getArweaveAttachmentAvailability({ gateway, attachment: item })
      .catch(() => ({ status: 'unavailable', label: t('screens.arweave_attachment_manager.text_003') }));
    node.className = 'ar-attachment-status ar-attachment-status--' + result.status;
    node.textContent = result.label;
  };
  if (typeof IntersectionObserver !== 'function') {
    Array.from(nodes).slice(-30).forEach(update);
    return;
  }
  const observer = new IntersectionObserver(entries => {
    for (const entry of entries) {
      if (!entry.target.isConnected) observer.unobserve(entry.target);
      else if (entry.isIntersecting) {
        observer.unobserve(entry.target);
        void update(entry.target);
      }
    }
  });
  nodes.forEach(node => observer.observe(node));
}
