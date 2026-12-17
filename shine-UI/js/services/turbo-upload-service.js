import { bytesToBase64Url, ed25519Pkcs8FromSeed, sha256Bytes } from './crypto-utils.js';
import { createAns104DataItem } from './ans104-data-item.js';
import { t } from '../i18n/index.js';
import { formatNumber } from '../i18n/format.js';
import { getBalanceSol, getStoredSolanaWalletChoices, encodeSolanaSecretKeyBase58, formatSol } from './solana-wallet-service.js';
import { state } from '../state.js';

const FREE_TURBO_UPLOAD_BYTES = 100 * 1024;
const WINC_PER_CREDIT = 1_000_000_000_000n;

let turboLibPromise = null;

function parseSolToLamports(amountSol) {
  const raw = String(amountSol ?? '').trim().replace(',', '.');
  const match = raw.match(/^(\d+)(?:\.(\d+))?$/);
  if (!match) {
    throw new Error(t('remaining.turbo.top_up_amount_must_be_a_number'));
  }
  const intPart = BigInt(match[1] || '0');
  const frac = String(match[2] || '');
  if (frac.length > 9) {
    throw new Error(t('remaining.turbo.too_many_decimal_places_for_sol'));
  }
  const fracPadded = `${frac}${'0'.repeat(9 - frac.length)}`;
  const lamports = (intPart * 1_000_000_000n) + BigInt(fracPadded || '0');
  if (lamports <= 0n) {
    throw new Error(t('remaining.turbo.top_up_amount_must_be_greater_than_zero'));
  }
  return lamports.toString();
}

function normalizeKeySource() {
  return 'blockchain';
}

async function loadTurboLib() {
  if (!turboLibPromise) {
    turboLibPromise = import('../vendor/turbo-sdk.web.bundle.js');
  }
  return turboLibPromise;
}

async function getTurboWalletChoice({ login, storagePwd, keySource = 'blockchain' } = {}) {
  const normalizedKeySource = normalizeKeySource(keySource);
  const choices = await getStoredSolanaWalletChoices({ login, storagePwd });
  const selected = choices.find((item) => item.keySource === normalizedKeySource) || choices[0] || null;
  if (!selected?.keypair) {
    throw new Error(t('remaining.turbo.blockchain_key_for_turbo_not_found_on_this_device'));
  }
  return selected;
}

async function createTurboClientFromWalletChoice(choice) {
  const moduleRef = await loadTurboLib();
  const TurboFactory = moduleRef?.TurboFactory;
  if (!TurboFactory?.authenticated) {
    throw new Error(t('remaining.turbo.could_not_initialize_turbo_sdk'));
  }
  const privateKey = await encodeSolanaSecretKeyBase58(choice.keypair.secretKey);
  return TurboFactory.authenticated({
    privateKey,
    token: 'solana',
  });
}

function creditsFromWinc(winc) {
  const value = BigInt(String(winc || '0'));
  return Number(value) / Number(WINC_PER_CREDIT);
}

function shortAddress(value) {
  const raw = String(value || '').trim();
  if (raw.length <= 16) return raw;
  return `${raw.slice(0, 8)}...${raw.slice(-6)}`;
}

export function isFreeTurboUploadSize(byteLength) {
  const bytes = Number(byteLength || 0);
  return Number.isFinite(bytes) && bytes > 0 && bytes <= FREE_TURBO_UPLOAD_BYTES;
}

export function getFreeTurboUploadBytesLimit() {
  return FREE_TURBO_UPLOAD_BYTES;
}

export function formatTurboCredits(value, digits = 6) {
  const n = Number(value);
  if (!Number.isFinite(n)) return '0';
  return formatNumber(n, {
    minimumFractionDigits: 0,
    maximumFractionDigits: digits,
  });
}

export async function getTurboContextForStoredSolanaKey({ login, storagePwd, keySource = 'blockchain' } = {}) {
  const choice = await getTurboWalletChoice({ login, storagePwd, keySource });
  const turbo = await createTurboClientFromWalletChoice(choice);
  return {
    turbo,
    address: choice.address,
    keySource: choice.keySource,
    label: choice.label,
    keypair: choice.keypair,
    shortAddress: shortAddress(choice.address),
  };
}

export async function getTurboBalanceForStoredSolanaKey({ login, storagePwd, keySource = 'blockchain' } = {}) {
  const ctx = await getTurboContextForStoredSolanaKey({ login, storagePwd, keySource });
  const balance = await ctx.turbo.getBalance(ctx.address);
  const solanaBalance = await getBalanceSol({
    endpoint: state.registrationPayment?.endpoint || state.entrySettings?.solanaRpc || undefined,
    address: ctx.address,
  });
  return {
    ...ctx,
    controlledWinc: String(balance.controlledWinc || '0'),
    spendableWinc: String(balance.winc || '0'),
    effectiveWinc: String(balance.effectiveBalance || '0'),
    controlledCredits: creditsFromWinc(balance.controlledWinc || '0'),
    spendableCredits: creditsFromWinc(balance.winc || '0'),
    effectiveCredits: creditsFromWinc(balance.effectiveBalance || '0'),
    solBalance: solanaBalance.sol,
    solLamports: solanaBalance.lamports,
  };
}

export async function estimateTurboUploadPrice({ login, storagePwd, keySource = 'blockchain', byteLength } = {}) {
  const bytes = Number(byteLength);
  if (!Number.isInteger(bytes) || bytes <= 0) {
    throw new Error(t('remaining.turbo.invalid_file_size_for_turbo'));
  }
  const ctx = await getTurboContextForStoredSolanaKey({ login, storagePwd, keySource });
  const rows = await ctx.turbo.getUploadCosts({ bytes: [bytes] });
  const price = Array.isArray(rows) ? rows[0] : null;
  if (!price) {
    throw new Error(t('remaining.turbo.turbo_did_not_return_an_upload_price'));
  }
  const winc = String(price.winc || '0');
  return {
    ...ctx,
    byteLength: bytes,
    isFree: isFreeTurboUploadSize(bytes),
    winc,
    credits: creditsFromWinc(winc),
  };
}

export async function uploadFileWithTurbo({
  login,
  storagePwd,
  keySource = 'blockchain',
  file,
  tags = [],
  shineType = 'attachment',
  onProgress,
} = {}) {
  if (!(file instanceof File)) {
    throw new Error(t('remaining.turbo.select_a_file_to_upload_through_turbo'));
  }
  const ctx = await getTurboContextForStoredSolanaKey({ login, storagePwd, keySource });
  const uploadTags = [
    { name: 'Content-Type', value: String(file.type || 'application/octet-stream') },
    { name: 'App-Name', value: 'SHiNE' },
    { name: 'SHiNE-Type', value: String(shineType || 'attachment') },
    ...((Array.isArray(tags) ? tags : []).filter(item => item?.name && item?.value)),
  ];
  const result = shineType === 'blockchain-snapshot'
    ? await ctx.turbo.uploadFile({ file, dataItemOpts: { tags: uploadTags }, events: typeof onProgress === 'function' ? { onProgress } : undefined })
    : await sendSignedFile(ctx, file, uploadTags, onProgress);
  return {
    ...ctx,
    id: String(result?.id || '').trim(),
    owner: String(result?.owner || '').trim(),
    winc: String(result?.winc || '0'),
    credits: creditsFromWinc(result?.winc || '0'),
  };
}

/** Загружает готовый подписанный DataItem, сохраняя исходные bytes и ID. */
export async function uploadSignedBlockDataItem({ login, storagePwd, bytes, expectedId }) {
  if (!(bytes instanceof Uint8Array) || bytes.length === 0) throw new Error('Empty signed DataItem');
  const alreadyUploaded = async () => {
    try {
      const response = await fetch(`https://turbo.ardrive.io/tx/${encodeURIComponent(expectedId)}/status`);
      if (!response.ok) return false;
      const status = String((await response.json())?.status || '').toUpperCase();
      return ['PENDING', 'CONFIRMED', 'BUNDLED', 'FINALIZED'].includes(status);
    } catch { return false; }
  };
  if (await alreadyUploaded()) return { id: expectedId, alreadyUploaded: true };
  const { turbo } = await getTurboContextForStoredSolanaKey({ login, storagePwd });
  let result;
  try {
    result = await turbo.uploadSignedDataItem({
      dataItemStreamFactory: () => new ReadableStream({
        start(controller) { controller.enqueue(bytes); controller.close(); },
      }),
      dataItemSizeFactory: () => bytes.length,
    });
  } catch (error) {
    // Потерянный ответ Turbo или повтор того же DataItem не создаёт новый блок.
    if (await alreadyUploaded()) return { id: expectedId, alreadyUploaded: true };
    if (/data item exists|already exists/i.test(String(error?.message || error))) {
      return { id: expectedId, alreadyUploaded: true };
    }
    throw error;
  }
  if (String(result?.id || '') !== expectedId) throw new Error('Turbo returned another DataItem ID');
  return result;
}

export async function topUpTurboWithSolana({
  login,
  storagePwd,
  keySource = 'blockchain',
  amountSol,
  turboCreditDestinationAddress = '',
} = {}) {
  const ctx = await getTurboContextForStoredSolanaKey({ login, storagePwd, keySource });
  const tokenAmount = parseSolToLamports(amountSol);
  const result = await ctx.turbo.topUpWithTokens({
    tokenAmount,
    turboCreditDestinationAddress: String(turboCreditDestinationAddress || '').trim() || undefined,
  });
  return {
    ...ctx,
    amountSol: formatSol(amountSol, 9),
    lamports: tokenAmount,
    txId: String(result?.id || '').trim(),
    target: String(result?.target || '').trim(),
    rewardWinc: String(result?.reward || '0'),
    rewardCredits: creditsFromWinc(result?.reward || '0'),
  };
}

// File bytes and signature live only for this call. No pending record or background retry.
export async function sendSignedFile({ turbo, keypair }, file, tags, onProgress) {
  const privateKey = await crypto.subtle.importKey('pkcs8', ed25519Pkcs8FromSeed(keypair.secretKey.slice(0, 32)),
    'Ed25519', false, ['sign']);
  const bytes = await createAns104DataItem({
    owner32: keypair.publicKey.toBytes(), privateKey, tags, data: new Uint8Array(await file.arrayBuffer()),
  });
  const expectedId = bytesToBase64Url(await sha256Bytes(bytes.subarray(2, 66)));
  const result = await turbo.uploadSignedDataItem({
    dataItemStreamFactory: () => new ReadableStream({
      start(controller) { controller.enqueue(bytes); controller.close(); },
    }),
    dataItemSizeFactory: () => bytes.length,
    events: typeof onProgress === 'function' ? { onProgress } : undefined,
  });
  if (result?.id !== expectedId) throw new Error('Turbo returned another DataItem ID');
  return result;
}
