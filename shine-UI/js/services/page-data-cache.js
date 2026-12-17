// Последние загруженные данные экранов каналов и обсуждений – только в памяти вкладки.
// При возврате на экран он сразу рисуется из кэша, а свежие данные подтягиваются тихо.
import { state } from '../state.js';

const MAX_ENTRIES = 60;
const entries = new Map();

function fullKey(kind, key) {
  return `${String(state.session.login || '').toLowerCase()}|${kind}|${String(key || '').toLowerCase()}`;
}

export function readPageData(kind, key) {
  const id = fullKey(kind, key);
  const entry = entries.get(id);
  if (!entry) return null;
  // Свежепрочитанное поднимаем в конец, чтобы вытеснялось давно не открытое.
  entries.delete(id);
  entries.set(id, entry);
  return entry;
}

export function writePageData(kind, key, data) {
  const id = fullKey(kind, key);
  const signature = safeSignature(data);
  entries.delete(id);
  entries.set(id, { data, signature, savedAt: Date.now() });
  while (entries.size > MAX_ENTRIES) entries.delete(entries.keys().next().value);
  return signature;
}

export function pageDataAge(kind, key) {
  const entry = entries.get(fullKey(kind, key));
  return entry ? Date.now() - entry.savedAt : Infinity;
}

export function dropPageData(kind, key) {
  entries.delete(fullKey(kind, key));
}

// Подпись нужна, чтобы не перерисовывать экран, если сервер вернул то же самое.
export function safeSignature(data) {
  try {
    return JSON.stringify(data);
  } catch {
    return `${Date.now()}:${Math.random()}`;
  }
}
