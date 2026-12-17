import { validateArweaveTxId } from './arweave-file-service.js';
import { validatePublicPiecesRoot } from './public-pieces-root.js';

const AVATAR_TAG_RE = /^<S:ava;([^>]*)>$/u;
function parseFields(raw = '') {
  const out = {};
  for (const part of String(raw).split(';')) {
    const eq = part.indexOf('=');
    if (eq > 0) out[part.slice(0, eq).trim()] = part.slice(eq + 1).trim();
  }
  return out;
}

export function buildAvatarReference({ size, pr, ar = '' } = {}) {
  const cleanPr = String(pr || '').trim(); // Base58 is case-sensitive. NEVER lowercase.
  const cleanAr = String(ar || '').trim();
  const cleanSize = Number(size || 0);
  if (!Number.isSafeInteger(cleanSize) || cleanSize <= 0) throw new Error('Некорректный размер аватара.');
  if (!validatePublicPiecesRoot(cleanPr)) throw new Error('Некорректный PR аватара.');
  if (!validateArweaveTxId(cleanAr)) throw new Error('Некорректный Arweave txId аватара.');
  return `<S:ava;v=2;sz=${cleanSize};pr=${cleanPr}${cleanAr ? `;ar=${cleanAr}` : ''}>`;
}

export function parseAvatarReference(value) {
  const raw = String(value || '').trim();
  const invalid = { ok: false, source: '', ar: '', txId: '', pr: '', size: 0, value: raw };
  const tag = raw.match(AVATAR_TAG_RE);
  if (!tag) return invalid; // old v1 / SHA256 / hex deliberately not supported.
  const fields = parseFields(tag[1]);
  const pr = String(fields.pr || '').trim();
  const ar = String(fields.ar || '').trim();
  const size = Number(fields.sz || '');
  if (fields.v !== '2' || !validatePublicPiecesRoot(pr) || !Number.isSafeInteger(size) || size <= 0) return invalid;
  if (!validateArweaveTxId(ar)) return invalid;
  return { ok: true, source: ar ? 'arweave' : 'r2', ar, txId: ar, pr, size, value: raw };
}

export function avatarReferenceToRenderModel(value) {
  const parsed = typeof value === 'string' ? parseAvatarReference(value) : value;
  if (!parsed?.ok) return null;
  return { ar: String(parsed.ar || parsed.txId || '').trim(), pr: String(parsed.pr || '').trim(),
    size: Number(parsed.size || 0), source: String(parsed.source || '') };
}
