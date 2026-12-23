import { isFullShineLogin } from './shine-routes.js';
import { t } from '../i18n/index.js';
import { decodeWaveform } from '../components/dm-voice-waveform.js';
function defaultParsed(rawText = '') {
  const text = String(rawText || '');
  return {
    rawText: text,
    prefixText: '',
    visibleText: text,
    displayText: text,
    blocks: [],
    replyRef: null,
    callSummary: null,
    fileAttachment: null,
    fileAttachments: [],
  };
}

function hasTechPrefix(text = '', offset = 0) {
  return String(text || '').startsWith('<SHiNE:', offset) || String(text || '').startsWith('<S:', offset);
}

function getTechPrefixLength(text = '', offset = 0) {
  if (String(text || '').startsWith('<SHiNE:', offset)) return 7;
  if (String(text || '').startsWith('<S:', offset)) return 3;
  return 0;
}

function parseReplyId(value = '') {
  const parts = String(value || '').split('|');
  if (parts.length !== 4) return null;
  const fromLogin = String(parts[0] || '').trim();
  const toLogin = String(parts[1] || '').trim();
  const timeMs = Number(parts[2] || 0);
  const nonce = Number(parts[3] || 0);
  if (!fromLogin || !toLogin || !Number.isFinite(timeMs) || timeMs <= 0 || !Number.isFinite(nonce) || nonce < 0) {
    return null;
  }
  return {
    fromLogin,
    toLogin,
    timeMs,
    nonce,
    baseKey: `${fromLogin}|${toLogin}|${timeMs}|${nonce}`,
  };
}

function formatCallDuration(totalSeconds) {
  const total = Math.max(0, Math.floor(Number(totalSeconds || 0)));
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  const seconds = total % 60;
  if (hours > 0) {
    return `${hours}:${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;
  }
  return `${minutes}:${String(seconds).padStart(2, '0')}`;
}

function buildCallDisplayText(callSummary) {
  if (!callSummary) return '';
  if (callSummary.status === 'completed') {
    return t('remaining.call_history.call_length', { duration: formatCallDuration(callSummary.durationSec) });
  }
  const reason = String(callSummary.reason || '').trim().toLowerCase();
  if (reason === 'offline') return t('remaining.call_history.user_is_offline');
  if (reason === 'no_answer') return t('remaining.call_history.no_answer');
  if (reason === 'connect_failed') return t('remaining.call_history.could_not_establish_a_connection');
  if (reason === 'busy') return t('remaining.call_history.user_is_busy');
  if (reason === 'declined') return t('remaining.call_history.call_declined');
  return t('remaining.call_history.call_was_not_completed');
}

export function sanitizeUserDmTextForSend(rawText = '') {
  const text = String(rawText || '');
  if (text.startsWith('<SHiNE:')) return `< SHiNE:${text.slice(7)}`;
  if (text.startsWith('<S:')) return `< S:${text.slice(3)}`;
  return text;
}

export function buildDmCallTechBlock({ status = '', durationSec = 0, reason = '' } = {}) {
  const cleanStatus = String(status || '').trim().toLowerCase();
  if (cleanStatus === 'completed') {
    return `<S:call;v=1;status=completed;duration=${Math.max(0, Math.floor(Number(durationSec || 0)))}>`;
  }
  const cleanReason = String(reason || '').trim().toLowerCase();
  return `<S:call;v=1;status=failed;reason=${cleanReason || 'connect_failed'}>`;
}

export function buildDmReplyTechBlock({ baseKey = '' } = {}) {
  const cleanBaseKey = String(baseKey || '').trim();
  if (!cleanBaseKey) return '';
  return `<S:reply;v=1;id=${cleanBaseKey}>`;
}

function decodeFileField(value = '') {
  try {
    return decodeURIComponent(String(value || ''));
  } catch {
    return String(value || '');
  }
}

function normalizeFileAttachment(fields = {}) {
  const version = Number(fields.v || 0);
  const id = String(fields.id || '').trim();
  const url = decodeFileField(fields.url || '').trim();
  const keyB64Url = String(fields.key || '').trim();
  const name = decodeFileField(fields.name || '').trim() || 'file';
  const mime = decodeFileField(fields.mime || '').trim() || 'application/octet-stream';
  const size = Number(fields.size || 0);
  const encryptedSize = Number(fields.encsize || 0);
  const r2 = version === 0.9 || version === 3;
  if (!id || (!r2 && !url) || !keyB64Url || !Number.isFinite(size) || size < 0) return null;

  if (r2 || version === 2) {
    const ivPrefixB64Url = String(fields.ivp || '').trim();
    if (!ivPrefixB64Url) return null;
    const chunkSize = Number(fields.chunk || 0);
    const chunkCount = Number(fields.chunks || 0);
    const kind = String(fields.kind || 'file').trim().toLowerCase() === 'voice' ? 'voice' : 'file';
    const durationMs = Math.max(0, Math.floor(Number(fields.dur || 0)));
    return {
      version,
      id,
      url,
      keyB64Url,
      ivPrefixB64Url,
      name,
      mime,
      size,
      encryptedSize: Number.isFinite(encryptedSize) && encryptedSize > 0 ? encryptedSize : 0,
      chunkSize: Number.isFinite(chunkSize) && chunkSize > 0 ? chunkSize : 0,
      chunkCount: Number.isFinite(chunkCount) && chunkCount >= 0 ? Math.floor(chunkCount) : 0,
      ...(version === 2 ? {
        torrentV2InfoHashB64Url: String(fields.th || '').trim(),
        torrentV2PiecesRootB64Url: String(fields.pr || '').trim(),
      } : {}),
      kind,
      durationMs,
      // Волна голосового (wf) — недоверенный ввод собеседника: берём только валидную упаковку.
      waveform: kind === 'voice' && decodeWaveform(fields.wf) ? fields.wf : '',
      uploadedAtMs: Number(fields.at || 0) || 0,
    };
  }

  const ivB64Url = String(fields.iv || '').trim();
  if (!ivB64Url) return null;
  return {
    version: version || 1,
    id,
    url,
    keyB64Url,
    ivB64Url,
    name,
    mime,
    size,
    encryptedSize: Number.isFinite(encryptedSize) && encryptedSize > 0 ? encryptedSize : 0,
    kind: 'file',
    durationMs: 0,
  };
}

// Новые файлы и голосовые используют только V3. V1/V2 устарели и нужны
// лишь для совместимости при чтении и пересылке старой переписки.
// V3 — временный формат вложений, независимый от доставки самого сообщения.
export function buildDmFileTechBlock(attachment = {}) {
  const version = Number(attachment?.version || 1);
  const id = String(attachment?.id || '').trim();
  const url = String(attachment?.url || '').trim();
  const keyB64Url = String(attachment?.keyB64Url || '').trim();
  const size = Math.max(0, Math.floor(Number(attachment?.size || 0)));
  const encryptedSize = Math.max(0, Math.floor(Number(attachment?.encryptedSize || 0)));
  const r2 = version === 0.9 || version === 3;
  if (!id || (!r2 && !url) || !keyB64Url) throw new Error('Не хватает данных для технического блока файла');
  const name = encodeURIComponent(String(attachment?.name || 'file'));
  const mime = encodeURIComponent(String(attachment?.mime || 'application/octet-stream'));
  const encodedUrl = encodeURIComponent(url);

  if (r2 || version === 2) {
    const ivPrefix = String(attachment?.ivPrefixB64Url || '').trim();
    if (!ivPrefix) throw new Error('Не хватает IV prefix для chunked-файла');
    const chunkSize = Math.max(0, Math.floor(Number(attachment?.chunkSize || 0)));
    const chunkCount = Math.max(0, Math.floor(Number(attachment?.chunkCount || 0)));
    const torrentHash = String(attachment?.torrentV2InfoHashB64Url || '').trim();
    const piecesRoot = String(attachment?.torrentV2PiecesRootB64Url || '').trim();
    const kind = String(attachment?.kind || 'file') === 'voice' ? 'voice' : 'file';
    const durationMs = Math.max(0, Math.floor(Number(attachment?.durationMs || 0)));
    const waveform = String(attachment?.waveform || '');
    const waveformField = kind === 'voice' && decodeWaveform(waveform) ? `;wf=${waveform}` : '';
    const torrentFields = version === 2 ? `;th=${torrentHash};pr=${piecesRoot}` : '';
    // Новые DM 0.9: в E2EE передаём идентификаторы и ключи, а домен — через senderLogin.
    // URL ранее созданных v3 и legacy v2/v1 продолжаем читать без изменения.
    const urlField = r2 ? '' : `;url=${encodedUrl}`;
    const uploadTime = r2 ? `;at=${Math.max(0, Math.floor(Number(attachment?.uploadedAtMs || 0)))}` : '';
    return `<S:file;v=${version};id=${id}${urlField};key=${keyB64Url};ivp=${ivPrefix};name=${name};mime=${mime};size=${size};encsize=${encryptedSize};chunk=${chunkSize};chunks=${chunkCount}${torrentFields};kind=${kind};dur=${durationMs}${waveformField}${uploadTime}>`;
  }

  const ivB64Url = String(attachment?.ivB64Url || '').trim();
  if (!ivB64Url) throw new Error('Не хватает IV для файла v1');
  return `<S:file;v=1;id=${id};url=${encodedUrl};key=${keyB64Url};iv=${ivB64Url};name=${name};mime=${mime};size=${size};encsize=${encryptedSize}>`;
}

export function buildDmContactTechBlock(login) {
  if (!isFullShineLogin(login) || login !== String(login).trim()) throw new Error('INVALID_CONTACT');
  return `<S:contact;v=1;login=${login}>`;
}

export function parseDmTechBlocks(rawText = '') {
  const text = String(rawText || '');
  if (!hasTechPrefix(text)) return defaultParsed(text);

  const blocks = [];
  let cursor = 0;
  let replyRef = null;
  let callSummary = null;
  let fileAttachment = null;
  const fileAttachments = [];

  while (hasTechPrefix(text, cursor)) {
    const end = text.indexOf('>', cursor);
    if (end < 0) {
      if (!blocks.length) return defaultParsed(text);
      break;
    }

    const prefixLength = getTechPrefixLength(text, cursor);
    if (!prefixLength) break;
    const inner = text.slice(cursor + prefixLength, end);
    const segments = inner.split(';').map((part) => String(part || '').trim()).filter(Boolean);
    if (!segments.length) {
      if (!blocks.length) return defaultParsed(text);
      break;
    }

    const kind = String(segments[0] || '').trim().toLowerCase();
    const fields = {};
    for (let i = 1; i < segments.length; i += 1) {
      const part = segments[i];
      const eq = part.indexOf('=');
      if (eq <= 0) continue;
      const key = part.slice(0, eq).trim().toLowerCase();
      const value = part.slice(eq + 1).trim();
      if (key) fields[key] = value;
    }

    const block = { kind, version: Number(fields.v || 0), fields };
    blocks.push(block);

    if (kind === 'reply' && !replyRef) {
      replyRef = parseReplyId(fields.id || '');
    } else if (kind === 'call' && !callSummary) {
      const status = String(fields.status || '').trim().toLowerCase();
      if (status === 'completed') {
        const durationSec = Math.max(0, Math.floor(Number(fields.duration || 0)));
        callSummary = {
          status: 'completed',
          durationSec,
        };
      } else {
        callSummary = {
          status: 'failed',
          reason: String(fields.reason || '').trim().toLowerCase(),
        };
      }
    } else if (kind === 'file') {
      const attachment = normalizeFileAttachment(fields);
      if (attachment) {
        fileAttachments.push(attachment);
        if (!fileAttachment) fileAttachment = attachment;
      }
    }

    cursor = end + 1;
  }

  const visibleText = text.slice(cursor);
  const contact = blocks.find(block => block.kind === 'contact');
  const contactLogin = contact?.version === 1 && isFullShineLogin(contact.fields.login)
    && blocks.every(block => block === contact || block.kind === 'reply') ? contact.fields.login : '';
  const displayText = contactLogin ? [`👤 ${contactLogin}`, visibleText].filter(Boolean).join('\n')
    : callSummary ? buildCallDisplayText(callSummary) : visibleText;
  return {
    rawText: text,
    prefixText: text.slice(0, cursor),
    visibleText,
    displayText,
    contactLogin,
    blocks,
    replyRef,
    callSummary,
    fileAttachment,
    fileAttachments,
  };
}
