import { dmCacheKey } from '../services/file-cache.js';
import { t } from '../i18n/index.js';
// Вложения личных сообщений: превью картинок и видео после расшифровки и карточка файла со «Скачать».
// Общие для ленты чата и экрана «Медиа и файлы».
import { decryptDmFileToBlob, downloadAndDecryptDmFile, isDmFileExpired } from '../services/dm-file-service.js';
import { formatBytes, getAttachmentKind } from '../services/attachment-format.js';
import { showToast } from '../services/channels-ux.js';
import { iconHtml } from './ui-icon.js';
import { createSpinner } from './feedback.js';
import { actionErrorText } from '../services/ui-error-texts.js';

// Картинки и видео в личке показываются так же, как в каналах (карусель + просмотрщик),
// только файл сначала расшифровывается. Большие файлы остаются карточками со «Скачать»,
// чтобы не тратить трафик на автозагрузку.
const DM_INLINE_MEDIA_MAX_BYTES = 20 * 1024 * 1024;
const DM_MEDIA_MIME = { jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', gif: 'image/gif', webp: 'image/webp', avif: 'image/avif', bmp: 'image/bmp', svg: 'image/svg+xml', mp4: 'video/mp4', m4v: 'video/mp4', webm: 'video/webm', mov: 'video/quicktime', ogv: 'video/ogg' };
const dmMediaBlobs = new Map();
const DM_MEDIA_CACHE_LIMIT = 40;

export function isDmInlineMedia(attachment) {
  if (attachment?.kind === 'voice' || isDmFileExpired(attachment)) return false;
  const size = Number(attachment?.size || 0);
  if (!(size > 0 && size <= DM_INLINE_MEDIA_MAX_BYTES)) return false;
  const kind = getAttachmentKind(attachment);
  return kind === 'image' || kind === 'video';
}

// Расшифрованный файл держим в памяти: лента перерисовывается на каждое новое сообщение,
// и без кэша картинка расшифровывалась бы и мигала заново.
export function resolveDmMediaUrl(attachment) {
  if (isDmFileExpired(attachment)) return Promise.reject(new Error('DM_FILE_EXPIRED'));
  const key = dmCacheKey(attachment?.id || attachment?.url) || attachment;
  let pending = dmMediaBlobs.get(key);
  if (!pending) {
    const ext = String(attachment?.name || '').split('.').pop().toLowerCase();
    pending = decryptDmFileToBlob(attachment)
      .then((blob) => new Blob([blob], { type: DM_MEDIA_MIME[ext] || blob.type || 'application/octet-stream' }));
    pending.catch(() => dmMediaBlobs.delete(key));
    dmMediaBlobs.set(key, pending);
    if (dmMediaBlobs.size > DM_MEDIA_CACHE_LIMIT) dmMediaBlobs.delete(dmMediaBlobs.keys().next().value);
  }
  return pending.then((blob) => ({ url: URL.createObjectURL(blob), objectUrl: true }));
}

export function createDmExpiredAttachmentCard(attachment) {
  const card = document.createElement('div');
  card.className = 'dm-file-card';
  const copy = document.createElement('span');
  copy.className = 'dm-file-card__copy';
  const name = document.createElement('strong');
  name.className = 'dm-file-card__name';
  name.textContent = attachment?.name || 'file';
  const info = document.createElement('span');
  info.className = 'dm-file-card__meta';
  info.textContent = t('screens.dm_attachments.file_expired');
  copy.append(name, info);
  card.append(copy);
  return card;
}

export function createDmFileAttachmentCard(attachment) {
  if (isDmFileExpired(attachment)) return createDmExpiredAttachmentCard(attachment);
  const fileCard = document.createElement('div');
  fileCard.className = 'dm-file-card';

  const fileIcon = document.createElement('span');
  fileIcon.className = 'dm-file-card__icon';
  fileIcon.setAttribute('aria-hidden', 'true');
  fileIcon.innerHTML = iconHtml('doc');

  const fileCopy = document.createElement('span');
  fileCopy.className = 'dm-file-card__copy';
  const fileName = document.createElement('strong');
  fileName.className = 'dm-file-card__name';
  fileName.textContent = attachment.name || 'file';
  const fileMeta = document.createElement('span');
  fileMeta.className = 'dm-file-card__meta';
  const metaParts = [formatBytes(attachment.size)];
  if (Number(attachment?.version || 1) === 2) metaParts.push('BitTorrent v2');
  fileMeta.textContent = metaParts.join(' · ');
  fileCopy.append(fileName, fileMeta);

  // Круглая кнопка со стрелкой; пока файл качается и расшифровывается – проценты в ней же.
  const downloadBtn = document.createElement('button');
  downloadBtn.type = 'button';
  downloadBtn.className = 'dm-file-card__download';
  downloadBtn.title = t('screens.dm_attachments.text_001');
  downloadBtn.setAttribute('aria-label', t('screens.dm_attachments.text_007', { value1: attachment.name || t('screens.dm_attachments.text_006') }));
  const showDownloadIcon = () => {
    downloadBtn.classList.remove('is-busy');
    downloadBtn.innerHTML = iconHtml('download');
  };
  showDownloadIcon();
  downloadBtn.addEventListener('click', async (event) => {
    event.stopPropagation();
    if (downloadBtn.disabled) return;
    downloadBtn.disabled = true;
    downloadBtn.classList.add('is-busy');
    downloadBtn.replaceChildren(createSpinner({ size: 'sm', label: t('screens.dm_attachments.text_002') }));
    try {
      const result = await downloadAndDecryptDmFile(attachment, {
        onProgress: ({ processedBytes, totalBytes }) => {
          if (!totalBytes) return;
          const percent = Math.min(100, Math.max(0, Math.round((processedBytes / totalBytes) * 100)));
          downloadBtn.textContent = `${percent}%`;
        },
      });
      if (!result?.cancelled) {
        // Сохранён сразу на диск (по частям) или отдан браузеру – для человека это одно и то же.
        showToast(result?.streamed ? t('screens.dm_attachments.text_004') : t('screens.dm_attachments.text_005'), { timeoutMs: 1600 });
      }
    } catch (error) {
      showToast(actionErrorText(t('screens.dm_attachments.text_003'), error), { kind: 'error' });
    } finally {
      downloadBtn.disabled = false;
      showDownloadIcon();
    }
  });

  fileCard.append(fileIcon, fileCopy, downloadBtn);
  return fileCard;
}
