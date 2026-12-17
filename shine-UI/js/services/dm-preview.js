import { parseDmTechBlocks } from './dm-tech-blocks.js';

const normalize = (value) => String(value || '').trim().toLowerCase();
export const sameDmLogin = (a, b) => !!normalize(a) && normalize(a) === normalize(b);

// Never display raw technical inserts (in particular attachment encryption keys).
export function dmPreviewText(raw) {
  const parsed = parseDmTechBlocks(raw);
  if (parsed.callSummary || /^<(?:SHiNE|S):/u.test(parsed.visibleText)) return '';
  const text = parsed.visibleText.trim();
  const chars = Array.from(text);
  return chars.slice(0, 240).join('') + (chars.length > 240 ? '…' : '');
}

export function dmPreviewTarget(payload, login) {
  const messageKey = String(payload?.messageKey || '').trim();
  const [from, to, timestamp, nonce, type, ...extra] = messageKey.split('|');
  const timeMs = Number(timestamp);
  if (extra.length || type !== '1' || !/^\d+$/.test(timestamp || '') || !/^\d+$/.test(nonce || '')
      || !Number.isSafeInteger(timeMs) || timeMs <= 0 || timeMs >= Number.MAX_SAFE_INTEGER
      || !sameDmLogin(payload?.toLogin, login) || !sameDmLogin(to, login)
      || !sameDmLogin(from, payload?.fromLogin)) return null;
  return { messageKey, peerLogin: String(payload.fromLogin).trim(), beforeTimeMs: timeMs + 1 };
}

// The read-only history API does not mark a message read or acknowledge delivery.
export async function fetchDmPreview({ auth, payload, login, storagePwd, getDirectMessages, trace = () => {} }) {
  const target = dmPreviewTarget(payload, login);
  if (!target || !storagePwd) return '';
  const result = await getDirectMessages({ peerLogin: target.peerLogin, beforeTimeMs: target.beforeTimeMs, limit: 50 });
  const item = result?.messages?.find((row) => row.messageKey === target.messageKey);
  if (!item?.blobB64) { trace('message_missing'); return ''; }
  if (Number(item.readAtMs || 0) > 0) { trace('message_already_read'); return ''; }
  trace('message_loaded');
  const parsed = auth.parseSignedMessageBlob(item.blobB64);
  if (parsed.messageKey !== target.messageKey || parsed.messageType !== 1 || parsed.deleted
      || !sameDmLogin(parsed.toLogin, login) || !sameDmLogin(parsed.fromLogin, target.peerLogin)) return '';
  trace('decrypt_start');
  const decrypted = await auth.decryptSignedMessageContent({ parsed, login, storagePwd });
  const preview = dmPreviewText(decrypted.text);
  trace(preview ? 'decrypt_ready' : 'no_displayable_text');
  return preview;
}
