import { buildArweaveDataUrl, validateArweaveTxId } from './arweave-file-service.js';
import { preparePublicFile } from './file-preparation-service.js';
import { validatePublicPiecesRoot } from './public-pieces-root.js';

import { readCachedFile, saveCachedFile, clearFileCache } from './file-cache.js';
import { t } from '../i18n/index.js';

async function verifyBlobPr(blob, expectedPr) {
  if (!validatePublicPiecesRoot(expectedPr) || !(blob instanceof Blob)) return false;
  return (await preparePublicFile(blob)).pr === expectedPr;
}

async function fetchAvatarBlob({ gateway, txId }) {
  const url = buildArweaveDataUrl({ gateway, txId });
  const response = await fetch(url, { method: 'GET' });
  if (!response.ok) {
    throw new Error(`Не удалось загрузить аватар (${response.status} ${response.statusText})`);
  }
  const sourceBlob = await response.blob();
  const sourceType = String(sourceBlob?.type || '').toLowerCase();
  if (sourceType.startsWith('image/')) {
    return sourceBlob;
  }

  const bytes = new Uint8Array(await sourceBlob.arrayBuffer());
  const detectedType = detectImageMime(bytes);
  if (detectedType) {
    return new Blob([bytes], { type: detectedType });
  }

  // Старые аватары могли быть загружены без корректного Content-Type.
  // Возвращаем исходный blob, чтобы браузер попробовал декодировать сам.
  return sourceBlob;
}

function detectImageMime(bytes) {
  if (!(bytes instanceof Uint8Array) || bytes.length < 12) return '';
  if (
    bytes[0] === 0x89
    && bytes[1] === 0x50
    && bytes[2] === 0x4e
    && bytes[3] === 0x47
    && bytes[4] === 0x0d
    && bytes[5] === 0x0a
    && bytes[6] === 0x1a
    && bytes[7] === 0x0a
  ) return 'image/png';
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return 'image/jpeg';
  if (
    bytes[0] === 0x52
    && bytes[1] === 0x49
    && bytes[2] === 0x46
    && bytes[3] === 0x46
    && bytes[8] === 0x57
    && bytes[9] === 0x45
    && bytes[10] === 0x42
    && bytes[11] === 0x50
  ) return 'image/webp';
  return '';
}

async function getBlobFromCacheOrGateway({ gateway, txId, expectedPr }) {
  if (!validatePublicPiecesRoot(expectedPr)) throw new Error('Некорректный PR аватара');
  const key = 'avatar:' + expectedPr;
  const saved = await readCachedFile(key);
  if (saved && await verifyBlobPr(saved.blob, expectedPr)) return saved.blob;
  const blob = await fetchAvatarBlob({ gateway, txId });
  if (!await verifyBlobPr(blob, expectedPr)) throw new Error('AVATAR_PR_MISMATCH');
  await saveCachedFile(key, blob, 'avatars');
  return blob;
}

export async function getCachedAvatarObjectUrl({ gateway, txId, expectedPr }) {
  const cleanTxId = String(txId || '').trim();
  if (!validateArweaveTxId(cleanTxId)) throw new Error(t('remaining.avatar_errors.invalid_arweave_transaction_id'));
  const blob = await getBlobFromCacheOrGateway({ gateway, txId: cleanTxId, expectedPr });
  return URL.createObjectURL(blob);
}

export async function clearAvatarCache() {
  await clearFileCache('avatars');
}
