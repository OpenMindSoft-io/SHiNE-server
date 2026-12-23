import { bytesToBase64Url, base64UrlToBytes, base58ToBytes } from './crypto-utils.js';
import { encodePublicPiecesRoot } from './public-pieces-root.js';
import { cachedPublicBlob, loadPublicBlob } from './public-file-cache.js';
import { verifyPublicAttachment } from './file-preparation-service.js';

function decodeDigest(value) {
  if (!/^[A-Za-z0-9_-]{43}$/.test(value)) throw new Error('Invalid digest');
  const bytes = base64UrlToBytes(value);
  if (bytes.length !== 32 || bytesToBase64Url(bytes) !== value) throw new Error('Non-canonical digest');
  return bytes;
}
import { bindFileMedia, requestFile, fileEndpointPair } from './file-transport.js';
import { t, th } from '../i18n/index.js';
import { formatNumber } from '../i18n/format.js';
import { openMediaViewer } from '../components/media-viewer.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { buildArweaveDataUrl, sha256HexFromArrayBuffer, validateArweaveTxId, validateSha256Hex } from './arweave-file-service.js';
import { resolvePublicFileUrl } from './public-file-service.js';
import { updatedUserFileUrlAfterError } from './user-file-server-service.js';
import { validatePublicPiecesRoot } from './public-pieces-root.js';

const ATTACH_BLOCK_RE = /^<(?:SHiNE|S):(attach|att);([^>\n]{1,2048})>\n?/u;
// В v=2 ASCII-разделители и управляющие синтаксисом символы экранируются, UTF-8 остаётся как есть.
const V2_RESERVED = /[%<>=;\r\n]/g;
const V2_ESCAPE = { '%': '%25', '<': '%3C', '>': '%3E', '=': '%3D', ';': '%3B', '\r': '%0D', '\n': '%0A' };
const ATTACH_ALLOWED_FIELDS = new Set(['v', 'nm', 'sz', 'pr', 'sha256', 'mm', 'ar']);
export const MAX_MESSAGE_ATTACHMENTS = 10;
const RECENT_UNAVAILABLE_MS = 20 * 60 * 1000;
const IMAGE_EXTENSIONS = new Set(['apng', 'avif', 'bmp', 'gif', 'jpeg', 'jpg', 'png', 'svg', 'webp']);
const VIDEO_EXTENSIONS = new Set(['avi', 'm4v', 'mkv', 'mov', 'mp4', 'mpeg', 'mpg', 'ogg', 'ogv', 'webm']);

export function escapeHtml(text) {
  return String(text || '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

// Размер файла по-русски: «83 Б», «93 КБ», «1,4 МБ»; после 10 – без дробной части.
export function formatBytes(bytes) {
  const value = Number(bytes || 0);
  if (!Number.isFinite(value) || value <= 0) return t('remaining.attachments.text_0_b');
  for (const [unit, size] of [[t('remaining.attachments.gb'), 1024 ** 3], [t('remaining.attachments.mb'), 1024 ** 2], [t('remaining.attachments.kb'), 1024]]) {
    if (value < size) continue;
    const amount = value / size;
    return `${formatNumber(amount, { maximumFractionDigits: amount >= 10 ? 0 : 1 })} ${unit}`;
  }
  return t('remaining.attachments.bytes', { count: Math.round(value) });
}

function normalizeName(name) {
  const clean = String(name || 'file')
    .replace(/[\u0000-\u001f\u007f]/g, '')
    .replace(/[\\/]/g, '_')
    .trim();
  return clean || 'file';
}

export function normalizeAttachment(input = {}) {
  const txId = String(input.ar || input.txId || '').trim();
  const sha256Hex = String(input.sha256 || input.sha256Hex || '').trim().toLowerCase();
  const pr = String(input.pr || '').trim();
  const mm = String(input.mm || '').trim();
  const size = Number(input.sz || input.size || input.sizeBytes || 0);
  const name = normalizeName(input.nm || input.name || input.fileName || 'file');
  if (new TextEncoder().encode(name).length > 255) throw new Error('Имя файла превышает 255 байт UTF-8');
  if (!validateArweaveTxId(txId)) throw new Error(t('remaining.attachment_errors.invalid_arweave_transaction_id'));
  if (!validatePublicPiecesRoot(pr) && !validateSha256Hex(sha256Hex)) throw new Error('Некорректный идентификатор файла');
  if (sha256Hex && !validateSha256Hex(sha256Hex)) throw new Error('Invalid SHA-256');
  if (pr && !validatePublicPiecesRoot(pr)) throw new Error('Некорректный Pieces Root');
  if (mm && (!/^[a-z0-9!#$&^_.+-]+\/[a-z0-9!#$&^_.+-]+$/i.test(mm) || mm.length > 127)) throw new Error('Некорректный MIME');
  if (!Number.isSafeInteger(size) || size <= 0) throw new Error(t('remaining.attachment_errors.invalid_file_size'));
  return { v: input.v === 3 ? 3 : 2, name, size, sha256: sha256Hex, pr, mm, ar: txId, uploadedAtMs: Number(input.uploadedAtMs || 0) || Date.now() };
}

export function buildAttachmentBlock(attachment) {
  const item = normalizeAttachment(attachment);
  const encodedName = item.name.replace(V2_RESERVED, (char) => V2_ESCAPE[char]);
  const version = item.sha256 || item.v === 3 ? 3 : 2;
  const sha = item.sha256 ? bytesToBase64Url(Uint8Array.from(item.sha256.match(/../g), hex => parseInt(hex, 16))) : '';
  const root = item.pr && version === 3 ? bytesToBase64Url(base58ToBytes(item.pr)) : item.pr;
  const id = (sha ? ';sha256=' + sha : '') + (root ? ';pr=' + root : '');
  const mmPart = item.mm ? `;mm=${item.mm}` : '';
  const arPart = item.ar ? `;ar=${item.ar}` : '';
  return `<S:att;v=${version};nm=${encodedName};sz=${item.size}${id}${mmPart}${arPart}>`;
}

export function composeMessageWithAttachments(text, attachments = []) {
  const cleanText = String(text || '').trim();
  const rows = (Array.isArray(attachments) ? attachments : [])
    .slice(0, MAX_MESSAGE_ATTACHMENTS)
    .map(buildAttachmentBlock);
  if (!rows.length) return cleanText;
  return `${rows.join('\n')}${cleanText ? `\n${cleanText}` : ''}`;
}

function parseFields(rawFields) {
  const parts = String(rawFields || '').split(';');
  const fields = Object.create(null);
  // Для v=1 сохраняем прежний мягкий разбор. Для v=2 и v=3 проверяем поля строго.
  const strict = parts.some((part) => /^v\s*=\s*(?:0*[23])$/u.test(part));
  for (const part of parts) {
    const eq = part.indexOf('=');
    if (eq <= 0) {
      if (strict) throw new Error('Некорректное поле вложения');
      continue;
    }
    const key = part.slice(0, eq).trim();
    const value = part.slice(eq + 1).trim();
    if (parts[0] === 'v=3' && (!value || key !== part.slice(0, eq) || part.indexOf('=', eq + 1) >= 0 ||
        (key !== 'nm' && value !== part.slice(eq + 1)))) throw new Error('Invalid v3 field');
    if (strict && (!ATTACH_ALLOWED_FIELDS.has(key) || Object.hasOwn(fields, key))) {
      throw new Error('Дублированное либо неизвестное поле вложения');
    }
    if (key) fields[key] = value;
  }
  if (strict) {
    if (!fields.nm || !fields.sz || !(fields.pr || fields.sha256) || (fields.v !== '3' && fields.pr && fields.sha256)) {
      throw new Error('Отсутствует обязательное поле вложения');
    }
    if (!/^(?:[^%]|%(?:25|3[bBcCdDeE]|0[aAdD]))*$/u.test(fields.nm)) {
      // Неизвестные и неполные %-коды запрещаем; это исключает неоднозначное толкование.
      throw new Error('Неканоническое экранирование имени файла');
    }
  }
  return fields;
}

export function parseMessageAttachments(rawText) {
  let rest = String(rawText || '');
  const attachments = [];

  while (true) {
    const match = rest.match(ATTACH_BLOCK_RE);
    if (!match) break;
    try {
      const fields = parseFields(match[2]);
      const version = Number(fields.v || 0);
      if (![1, 2, 3].includes(version)) {
        throw new Error('unsupported attachment version');
      }
      if (version >= 2 && fields.v !== String(version)) throw new Error('Неканоническая версия');
      if (version >= 2 && (/[<>=;]/u.test(fields.nm) || !/^[1-9][0-9]*$/u.test(fields.sz))) {
        throw new Error('Неканонические поля вложения');
      }
      if (version === 3) {
        if (!match[2].startsWith('v=3;') || !fields.ar || /%0[ad]/i.test(fields.nm)) throw new Error('Invalid v3 marker');
        if (fields.sha256) fields.sha256 = Array.from(decodeDigest(fields.sha256), b => b.toString(16).padStart(2, '0')).join('');
        if (fields.pr) fields.pr = encodePublicPiecesRoot(decodeDigest(fields.pr));
      }
      const name = decodeURIComponent(String(fields.nm || fields.name || 'file'));
      if (version >= 2 && /[\u0000-\u001f\u007f]/u.test(name)) throw new Error('Управляющий символ в имени файла');
      attachments.push(normalizeAttachment({
        v: version, nm: name,
        sz: fields.sz || fields.size,
        sha256: fields.sha256,
        pr: fields.pr,
        mm: fields.mm,
        ar: fields.ar,
      }));
    } catch {
      // Битый attach-блок скрываем из UI, но не ломаем отображение текста.
    }
    rest = rest.slice(match[0].length);
  }

  return {
    attachments,
    text: rest.replace(/^\n+/u, ''),
  };
}

export function getAttachmentExtension(name) {
  const clean = String(name || '').trim().toLowerCase();
  const dot = clean.lastIndexOf('.');
  if (dot < 0 || dot === clean.length - 1) return '';
  return clean.slice(dot + 1).replace(/[^a-z0-9]/g, '');
}

export function getAttachmentKind(attachment = {}) {
  // Для новых публичных файлов доверяем mm: имя файла может не иметь расширения
  // или не совпадать с MIME, записанным при загрузке в R2/Arweave.
  // Для старых вложений (и зашифрованных DM) остаётся проверка расширения.
  const mime = String(attachment.mm || '').trim().toLowerCase();
  if (mime && mime !== 'application/octet-stream') {
    if (mime.startsWith('image/')) return 'image';
    if (mime.startsWith('video/')) return 'video';
    return 'file';
  }
  const ext = getAttachmentExtension(attachment.name);
  if (IMAGE_EXTENSIONS.has(ext)) return 'image';
  if (VIDEO_EXTENSIONS.has(ext)) return 'video';
  return 'file';
}

// HTML/SVG и похожие активные файлы не показываем встроенным медиаплеером.
// Проверяем как MIME, так и расширение: оба значения сообщает сам отправитель.
const ACTIVE_FILE_EXTENSIONS = new Set(['html', 'htm', 'xhtml', 'svg', 'js', 'mjs', 'xml']);
const ACTIVE_FILE_MIMES = new Set([
  'text/html', 'application/xhtml+xml', 'image/svg+xml', 'text/javascript',
  'application/javascript', 'application/xml', 'text/xml',
]);
export function isPotentiallyActiveAttachment(item = {}) {
  const mime = String(item.mm || '').trim().toLowerCase().split(';')[0];
  return ACTIVE_FILE_MIMES.has(mime) || ACTIVE_FILE_EXTENSIONS.has(getAttachmentExtension(item.name));
}

// Один наблюдатель на все видео, чтобы лента с сотней сообщений не создавалa
// сотню сетевых запросов и отдельных IntersectionObserver.
const pendingPublicVideoLoads = new Map();
let publicVideoObserver = null;
let publicVideoRemovalObserver = null;
function stopUnusedVideoObservers() {
  if (pendingPublicVideoLoads.size) return;
  publicVideoObserver?.disconnect();
  publicVideoRemovalObserver?.disconnect();
  publicVideoObserver = null;
  publicVideoRemovalObserver = null;
}
function preparePublicVideoLazyLoad(video, start) {
  if (typeof IntersectionObserver !== 'function') {
    // Старые браузеры сохраняют обычное поведение.
    video.preload = 'metadata';
    start();
    return;
  }
  if (!publicVideoObserver) {
    publicVideoObserver = new IntersectionObserver((entries) => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        const source = pendingPublicVideoLoads.get(entry.target);
        if (!source) continue;
        pendingPublicVideoLoads.delete(entry.target);
        publicVideoObserver?.unobserve(entry.target);
        if (entry.target.isConnected) {
          entry.target.preload = 'metadata';
          source();
        }
      }
      stopUnusedVideoObservers();
    }, { rootMargin: '240px 0px' });
  }
  pendingPublicVideoLoads.set(video, start);
  publicVideoObserver.observe(video);
  // Отписка для удалённых из DOM видео: observer иначе держит ссылки на них.
  if (!publicVideoRemovalObserver && typeof MutationObserver === 'function' && document.documentElement) {
    publicVideoRemovalObserver = new MutationObserver(() => {
      for (const pending of pendingPublicVideoLoads.keys()) {
        if (pending.isConnected) continue;
        publicVideoObserver?.unobserve(pending);
        pendingPublicVideoLoads.delete(pending);
      }
      stopUnusedVideoObservers();
    });
    publicVideoRemovalObserver.observe(document.documentElement, { childList: true, subtree: true });
  }
}

function isRecentMessage(messageTimestampMs) {
  const ts = Number(messageTimestampMs || 0);
  if (!Number.isFinite(ts) || ts <= 0) return false;
  return Date.now() - ts < RECENT_UNAVAILABLE_MS;
}

function attachmentStorage(item) {
  return item?.ar ? 'arweave' : 'server';
}

function buildCurrentServerDebugUrl(item) {
  const sha = String(item?.sha256 || '').trim().toLowerCase();
  if (!validateSha256Hex(sha)) return '';
  return `${window.location.origin.replace(/\/$/, '')}/files/${sha}`;
}

function createUnavailableBlock(messageTimestampMs, storage = 'arweave', detail = null) {
  const block = document.createElement('div');
  block.className = 'message-attachment-unavailable';
  if (storage === 'server') {
    block.textContent = t('remaining.attachments.the_file_is_unavailable_on_the_author_s_access_server');
  } else {
    block.textContent = isRecentMessage(messageTimestampMs)
      ? t('remaining.attachments.the_file_may_not_have_propagated_to_arweave_yet_please_try')
      : t('remaining.attachments.file_unavailable');
  }
  return block;
}

function stopVideos(root) {
  root.querySelectorAll('video').forEach((video) => {
    try {
      video.pause();
      video.currentTime = 0;
    } catch {
      // Если браузер не даёт управлять видео, просто продолжаем перелистывание.
    }
  });
}

function replaceWithUnavailable(slide, messageTimestampMs, storage = 'arweave', detail = null) {
  if (!slide || slide.dataset.unavailable === '1') return;
  slide.dataset.unavailable = '1';
  slide.replaceChildren(createUnavailableBlock(messageTimestampMs, storage, detail));
}

function createFileCard({ item, url, messageTimestampMs, slide, warnOnOpen = false, onLoadError = null }) {
  const card = document.createElement('div');
  card.className = 'message-attachment-file-card';
  card.role = 'button';
  card.tabIndex = 0;
  card.title = t('remaining.attachments.download_file');
  card.innerHTML = `
    <div class="message-attachment-file-ext">${th('remaining.html_attachment_format.file_div')}
    <div class="message-attachment-file-main">
      <div class="message-attachment-name">${escapeHtml(item.name)}</div>
      <div class="message-attachment-meta">${escapeHtml(formatBytes(item.size))}</div>
    </div>
  `;
  let downloading = false;
  const openFile = async () => {
    if (warnOnOpen && isPotentiallyActiveAttachment(item)) {
      const confirmed = await confirmDialog({
        title: t('remaining.attachments.external_file_title'),
        text: t('remaining.attachments.external_file_warning'),
        confirmLabel: t('remaining.attachments.open_external_file'),
      });
      if (!confirmed) return;
      if (!await available) return;
      // Public Arweave files are saved only after checking their declared digests.
      if (!item.ar && !url.startsWith('blob:')) { window.location.assign(url); return; }
    }
    if (!item.ar && !url.startsWith('blob:') && !fileEndpointPair(url)) { window.open(url, '_blank', 'noopener,noreferrer'); return; }
    if (downloading) return;
    downloading = true;
    card.setAttribute('aria-busy', 'true');
    try {
      const blob = await loadPublicBlob(item, url, item.mm?.startsWith('audio/') ? 'audio' : 'documents');
      if (item.ar && !await verifyPublicAttachment(blob, item)) {
        window.alert(t('screens.arweave_attachment_manager.verify_error'));
        return;
      }
      const objectUrl = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = objectUrl; link.download = normalizeName(item.name); link.rel = 'noopener noreferrer';
      document.body.append(link); link.click(); link.remove();
      window.setTimeout(() => URL.revokeObjectURL(objectUrl), 30000);
    } catch {
      if (card.isConnected) {
        if (!onLoadError || !await onLoadError(url)) replaceWithUnavailable(slide, messageTimestampMs, attachmentStorage(item));
      }
    } finally { downloading = false; card.setAttribute('aria-busy', 'false'); }
  };
  card.addEventListener('click', (event) => {
    event.stopPropagation();
    openFile();
  });
  card.addEventListener('keydown', (event) => {
    if (event.key !== 'Enter' && event.key !== ' ') return;
    event.preventDefault();
    openFile();
  });
  const available = item.ar || url.startsWith('blob:') ? Promise.resolve(true) : requestFile(url, { method: 'HEAD', cache: 'no-store', credentials: 'omit', referrerPolicy: 'no-referrer' })
    .then((found) => { url = found.url; return true; })
    .catch(async () => {
      if (onLoadError && await onLoadError(url)) return false;
      if (card.isConnected) replaceWithUnavailable(slide, messageTimestampMs, attachmentStorage(item));
      return false;
    });
  return card;
}

function formatVideoDuration(seconds) {
  if (!Number.isFinite(seconds) || seconds < 0) return '';
  const wholeSeconds = Math.floor(seconds);
  const hours = Math.floor(wholeSeconds / 3600);
  const minutes = Math.floor((wholeSeconds % 3600) / 60);
  const secondsPart = String(wholeSeconds % 60).padStart(2, '0');
  return hours > 0
    ? `${hours}:${String(minutes).padStart(2, '0')}:${secondsPart}`
    : `${String(minutes).padStart(2, '0')}:${secondsPart}`;
}

function createMediaSlide({ item, url, kind, messageTimestampMs, slide, onOpen, onError = null, onSource = null, lazyVideo = false }) {
  const frame = document.createElement('div');
  frame.className = `message-attachment-media-frame message-attachment-media-frame--${kind}`;
  frame.role = 'button';
  frame.tabIndex = 0;
  frame.title = kind === 'video' ? t('remaining.attachments.open_video') : t('remaining.attachments.open_image');
  const handleError = (failedUrl) => {
    if (onError) onError(failedUrl);
    else replaceWithUnavailable(slide, messageTimestampMs, attachmentStorage(item));
  };
  frame.addEventListener('click', (event) => {
    event.stopPropagation();
    onOpen?.();
  });
  frame.addEventListener('keydown', (event) => {
    if (event.key !== 'Enter' && event.key !== ' ') return;
    event.preventDefault();
    onOpen?.();
  });

  // Горизонтальное фото или видео занимает свою высоту, а не рамку 20rem с пустыми полосами.
  const applyMediaLayout = (media, width, height) => {
    const isLandscape = width > 0 && height > 0 && width > height;
    media.classList.toggle('is-landscape', isLandscape);
    frame.classList.toggle('is-landscape', isLandscape);
    slide.classList.toggle('has-landscape-media', isLandscape);
    slide.parentElement?.classList.toggle('has-landscape-media', isLandscape);
  };
  const bindImageLayout = (img) => {
    img.addEventListener('load', () => {
      frame.classList.add('is-loaded');
      applyMediaLayout(img, Number(img.naturalWidth || 0), Number(img.naturalHeight || 0));
    }, { once: true });
  };

  if (kind === 'image') {
    const img = document.createElement('img');
    img.className = 'message-attachment-media';
    img.alt = item.name;
    img.loading = 'lazy';
    img.referrerPolicy = 'no-referrer';
    bindImageLayout(img);
    let mounted = false;
    const bind = source => bindFileMedia(img, source, { onError: handleError, onSource, isActive: () => {
      mounted ||= frame.isConnected; return !mounted || frame.isConnected;
    } });
    if (!item.ar || url.startsWith('blob:')) bind(url);
    else preparePublicVideoLazyLoad(img, async () => {
      try {
        const blob = await loadPublicBlob(item, url, 'images');
        if (!frame.isConnected) return;
        const local = URL.createObjectURL(blob);
        registerAttachmentObjectUrl(frame, local);
        bind(local);
      } catch (error) {
        if (error.message === 'Digest mismatch') handleError(url);
        else if (frame.isConnected) bind(url);
      }
    });
    frame.append(img);
  } else {
    const video = document.createElement('video');
    video.className = 'message-attachment-media';
    video.preload = 'none';
    video.muted = true;
    video.playsInline = true;
    video.referrerPolicy = 'no-referrer';
    video.addEventListener('loadedmetadata', () => frame.classList.add('is-loaded'), { once: true });

    // Размер известен из S:att, длительность появляется после получения метаданных.
    // <video> сам запрашивает небольшие диапазоны через HTTP Range, без fetch всего файла.
    const info = document.createElement('span');
    info.className = 'message-attachment-video-info';
    const videoSize = formatBytes(item.size);
    info.textContent = videoSize;
    video.addEventListener('loadedmetadata', () => {
      applyMediaLayout(video, Number(video.videoWidth || 0), Number(video.videoHeight || 0));
      const duration = formatVideoDuration(video.duration);
      info.textContent = duration ? `${videoSize} · ${duration}` : videoSize;
      // Metadata сама по себе не гарантирует первого кадра. Переход к самому
      // началу видео побуждает браузер запросить только нужные части файла.
      if (video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA && Number.isFinite(video.duration) && video.duration > 0) {
        try { video.currentTime = Math.min(0.05, video.duration); } catch { /* зависит от кодека */ }
      }
    }, { once: true });
    let mounted = false;
    const start = () => bindFileMedia(video, url, { onError: handleError, onSource, isActive: () => {
      mounted ||= frame.isConnected; return !mounted || frame.isConnected;
    } });
    if (lazyVideo) preparePublicVideoLazyLoad(video, start);
    else { video.preload = 'metadata'; start(); }
    const play = document.createElement('span');
    play.className = 'message-attachment-play';
    play.textContent = '▶';
    frame.append(video, play, info);
  }

  return frame;
}

function mimeTypeForAttachment(item, kind) {
  const ext = getAttachmentExtension(item?.name);
  if (kind === 'image') {
    if (ext === 'svg') return 'image/svg+xml';
    if (ext === 'jpg' || ext === 'jpeg') return 'image/jpeg';
    if (ext === 'png') return 'image/png';
    if (ext === 'gif') return 'image/gif';
    if (ext === 'webp') return 'image/webp';
    if (ext === 'avif') return 'image/avif';
    if (ext === 'bmp') return 'image/bmp';
    if (ext === 'apng') return 'image/apng';
    return 'application/octet-stream';
  }
  if (kind === 'video') {
    if (ext === 'mp4' || ext === 'm4v') return 'video/mp4';
    if (ext === 'webm') return 'video/webm';
    if (ext === 'ogg' || ext === 'ogv') return 'video/ogg';
    if (ext === 'mov') return 'video/quicktime';
    if (ext === 'mpeg' || ext === 'mpg') return 'video/mpeg';
    if (ext === 'avi') return 'video/x-msvideo';
    if (ext === 'mkv') return 'video/x-matroska';
  }
  return 'application/octet-stream';
}

const attachmentObjectUrls = new Map();
let attachmentObjectUrlObserver = null;

function registerAttachmentObjectUrl(owner, url) {
  if (!owner || !url) return;
  if (!owner.isConnected) {
    URL.revokeObjectURL(url);
    return;
  }
  const urls = attachmentObjectUrls.get(owner) || new Set();
  urls.add(url);
  attachmentObjectUrls.set(owner, urls);
  if (attachmentObjectUrlObserver) return;
  attachmentObjectUrlObserver = new MutationObserver(() => {
    attachmentObjectUrls.forEach((ownedUrls, element) => {
      if (element.isConnected) return;
      ownedUrls.forEach((ownedUrl) => URL.revokeObjectURL(ownedUrl));
      attachmentObjectUrls.delete(element);
    });
    if (!attachmentObjectUrls.size) {
      attachmentObjectUrlObserver.disconnect();
      attachmentObjectUrlObserver = null;
    }
  });
  attachmentObjectUrlObserver.observe(document.documentElement, { childList: true, subtree: true });
}

async function resolveAttachmentDisplayUrl(item, options = {}) {
  const saved = await cachedPublicBlob(item);
  if (saved) return { url: URL.createObjectURL(saved), objectUrl: true };
  if (item.ar) {
    return { url: buildArweaveDataUrl({ gateway: options.gateway, txId: item.ar }), objectUrl: false };
  }

  const serverUrl = await resolvePublicFileUrl({
    sha256: item.sha256,
    pr: item.pr,
    authorLogin: options.authorLogin,
    solanaEndpoint: options.solanaEndpoint,
    fallbackServerLogin: options.fallbackServerLogin,
  });
  // Прямая ссылка для R2 (pr) или совместимого старого SHA-256 сервера.
  // Отображение в <img>/<video> не требует полной загрузки через JS.
  return { url: serverUrl, objectUrl: false };
}

export function createAttachmentCarouselElement(attachments = [], {
  gateway = '',
  messageTimestampMs = 0,
  authorLogin = '',
  solanaEndpoint = '',
  fallbackServerLogin = '',
  // Свой источник файла: async (item) => ({ url, objectUrl }). Нужен личным сообщениям,
  // где вложение зашифровано и описано не S:att, а своим тех-блоком (без sha256).
  resolveUrl = null,
} = {}) {
  const items = (Array.isArray(attachments) ? attachments : [])
    .slice(0, MAX_MESSAGE_ATTACHMENTS)
    .map((raw) => {
      if (resolveUrl) return raw && typeof raw === 'object' ? { ...raw, name: normalizeName(raw.name), size: Number(raw.size || 0) } : null;
      try {
        return normalizeAttachment(raw);
      } catch {
        return null;
      }
    })
    .filter(Boolean);
  const wrap = document.createElement('div');
  wrap.className = 'message-attachments message-attachment-carousel';
  wrap.addEventListener('click', (event) => event.stopPropagation());
  if (!items.length) return wrap;

  // Публичные вложения отображаются списком: медиа — непосредственно в сообщении,
  // остальные файлы — карточками. DM по-прежнему используют отдельную карусель
  // и переданный извне resolveUrl (расшифровка на устройстве).
  if (!resolveUrl) {
    wrap.className = 'message-attachments message-attachment-list';
    const options = { gateway, authorLogin, solanaEndpoint, fallbackServerLogin };
    const resolvedUrls = new Map();
    const openPublicViewer = (selectedIndex) => {
      const media = items.flatMap((entry, i) => {
        const kind = isPotentiallyActiveAttachment(entry) ? 'file' : getAttachmentKind(entry);
        const url = resolvedUrls.get(i);
        return url && (kind === 'image' || kind === 'video')
          ? [{ i, kind, url, name: entry.name, attachment: entry }]
          : [];
      });
      const viewerIndex = media.findIndex((entry) => entry.i === selectedIndex);
      if (viewerIndex >= 0) openMediaViewer(media, viewerIndex);
    };
    items.forEach((item, index) => {
      const slot = document.createElement('div');
      slot.className = 'message-attachment-item';
      slot.textContent = t('remaining.attachments.loading_file');
      wrap.append(slot);
      void resolveAttachmentDisplayUrl(item, options)
        .then(({ url, objectUrl }) => {
          if (objectUrl) registerAttachmentObjectUrl(wrap, url);
          const kind = isPotentiallyActiveAttachment(item) ? 'file' : getAttachmentKind(item);
          const refresh = async (failedUrl) => {
            if (item.ar || !options.authorLogin || !item.pr) return null;
            try {
              return await updatedUserFileUrlAfterError({
                login: options.authorLogin, id: item.pr, previousUrl: failedUrl,
              });
            } catch { return null; }
          };
          const showCard = (candidate, retry = true) => createFileCard({
            item, url: candidate, messageTimestampMs, slide: slot, warnOnOpen: true,
            onLoadError: retry ? async (failed) => {
              const updated = await refresh(failed);
              if (!updated || !slot.isConnected) return false;
              resolvedUrls.set(index, updated);
              slot.replaceChildren(showCard(updated, false));
              return true;
            } : null,
          });
          const showMedia = (candidate, retry = true) => createMediaSlide({
            item, url: candidate, kind, messageTimestampMs, slide: slot, lazyVideo: true,
            onOpen: () => openPublicViewer(index),
            onSource: (actual) => resolvedUrls.set(index, actual),
            onError: (failedUrl) => {
              if (!slot.isConnected) return;
              // Сразу оставляем скачивание доступным при неподдерживаемом кодеке.
              // Если проблема в старом адресе сервера — фоновая проверка вернёт media.
              slot.replaceChildren(showCard(failedUrl || candidate, false));
              if (!retry) return;
              void refresh(failedUrl || candidate).then((updated) => {
                if (!updated || !slot.isConnected) return;
                resolvedUrls.set(index, updated);
                slot.replaceChildren(showMedia(updated, false));
              });
            },
          });
          resolvedUrls.set(index, url);
          const content = kind === 'file' ? showCard(url) : showMedia(url);
          slot.replaceChildren(content);
        })
        .catch(() => {
          slot.replaceChildren(createUnavailableBlock(messageTimestampMs, attachmentStorage(item)));
        });
    });
    return wrap;
  }

  let index = 0;
  let pointerStartX = 0;
  let renderGeneration = 0;
  const resolved = new Map();
  const pending = new Map();
  const options = { gateway, authorLogin, solanaEndpoint, fallbackServerLogin };

  const viewport = document.createElement('div');
  viewport.className = 'message-attachment-carousel-viewport';
  const slide = document.createElement('div');
  slide.className = 'message-attachment-slide';
  const prev = document.createElement('button');
  prev.type = 'button';
  prev.className = 'ui-button message-attachment-arrow message-attachment-arrow--prev';
  prev.textContent = '‹';
  prev.setAttribute('aria-label', t('remaining.attachments.previous_attachment'));
  const next = document.createElement('button');
  next.type = 'button';
  next.className = 'ui-button message-attachment-arrow message-attachment-arrow--next';
  next.textContent = '›';
  next.setAttribute('aria-label', t('remaining.attachments.next_attachment'));
  const counter = document.createElement('div');
  counter.className = 'message-attachment-counter';
  wrap.classList.toggle('has-single-attachment', items.length <= 1);

  const getResolved = (itemIndex) => {
    if (resolved.has(itemIndex)) return Promise.resolve(resolved.get(itemIndex));
    if (pending.has(itemIndex)) return pending.get(itemIndex);
    const promise = Promise.resolve(resolveUrl ? resolveUrl(items[itemIndex]) : resolveAttachmentDisplayUrl(items[itemIndex], options))
      .then((value) => {
        resolved.set(itemIndex, value);
        pending.delete(itemIndex);
        if (value.objectUrl) registerAttachmentObjectUrl(wrap, value.url);
        return value;
      })
      .catch((error) => {
        pending.delete(itemIndex);
        throw error;
      });
    pending.set(itemIndex, promise);
    return promise;
  };

  const openViewer = (itemIndex) => {
    const entries = items
      .map((item, i) => {
        const kind = getAttachmentKind(item);
        if (kind !== 'image' && kind !== 'video') return null;
        if (item.ar) return { i, kind, url: buildArweaveDataUrl({ gateway, txId: item.ar }), name: item.name };
        const cached = resolved.get(i);
        return cached ? { i, kind, url: cached.url, name: item.name } : null;
      })
      .filter(Boolean);
    const viewerIndex = Math.max(0, entries.findIndex((entry) => entry.i === itemIndex));
    if (entries.length) openMediaViewer(entries, viewerIndex);
  };

  const render = () => {
    const generation = ++renderGeneration;
    stopVideos(wrap);
    const item = items[index];
    const currentIndex = index;
    const kind = getAttachmentKind(item);
    viewport.classList.remove('has-landscape-media');
    slide.className = 'message-attachment-slide';
    slide.dataset.unavailable = '0';
    slide.replaceChildren();

    const loading = document.createElement('div');
    loading.className = 'message-attachment-unavailable';
    loading.textContent = t('remaining.attachments.loading_file');
    slide.append(loading);

    void getResolved(currentIndex)
      .then(({ url }) => {
        if (generation !== renderGeneration || currentIndex !== index || !wrap.isConnected) return;
        slide.replaceChildren(!resolveUrl
          ? createFileCard({ item, url, messageTimestampMs, slide })
          : (kind === 'file' ? createFileCard({ item, url, messageTimestampMs, slide })
             : createMediaSlide({ item, url, kind, messageTimestampMs, slide, onOpen: () => openViewer(currentIndex) })));
      })
      .catch((error) => {
        if (generation !== renderGeneration || currentIndex !== index || !wrap.isConnected) return;
        replaceWithUnavailable(slide, messageTimestampMs, attachmentStorage(item), {
          name: item?.name || '',
          sha256: item?.sha256 || '',
          url: buildCurrentServerDebugUrl(item) || error?.message?.match(/https?:\/\/\S+/)?.[0] || '',
          error: error?.message || String(error || ''),
        });
      });

    prev.hidden = items.length <= 1 || index <= 0;
    next.hidden = items.length <= 1 || index >= items.length - 1;
    counter.hidden = items.length <= 1;
    counter.textContent = items.length > 1 ? t('remaining.attachments.counter', { current: index + 1, total: items.length }) : '';
  };

  const move = (delta) => {
    const nextIndex = Math.max(0, Math.min(items.length - 1, index + delta));
    if (nextIndex === index) return;
    index = nextIndex;
    render();
  };

  prev.addEventListener('click', (event) => { event.stopPropagation(); move(-1); });
  next.addEventListener('click', (event) => { event.stopPropagation(); move(1); });
  viewport.addEventListener('pointerdown', (event) => { pointerStartX = event.clientX; });
  viewport.addEventListener('pointerup', (event) => {
    const dx = event.clientX - pointerStartX;
    if (Math.abs(dx) >= 40) move(dx < 0 ? 1 : -1);
  });

  viewport.append(slide, prev, next);
  wrap.append(viewport, counter);
  render();
  return wrap;
}

export function createAttachmentListElement(attachments = [], options = {}) {
  return createAttachmentCarouselElement(attachments, options);
}
