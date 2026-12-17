import { t } from '../i18n/index.js';
// Личные заметки о людях: текст и цветная метка, видны только владельцу аккаунта.
// Пока хранятся на этом устройстве (localStorage, отдельно для каждого аккаунта) и на сервер
// не уходят. Формат одной записи – { text, mark, updatedAt }: его же можно будет шифровать
// и синхронизировать между устройствами, когда появится серверное хранилище.
import { state } from '../state.js';

const STORAGE_PREFIX = 'shine-people-notes-v1:';
const MAX_TEXT = 2000;
export const PEOPLE_NOTES_EVENT = 'shine-people-notes-updated';

// Цвет метки задаёт CSS (--note-mark-<id>), здесь только порядок и подписи для экранного диктора.
export const NOTE_MARKS = [
  { id: 'green', get label() { return t('remaining.note_markers.green_marker'); } },
  { id: 'yellow', get label() { return t('remaining.note_markers.yellow_marker'); } },
  { id: 'red', get label() { return t('remaining.note_markers.red_marker'); } },
  { id: 'blue', get label() { return t('remaining.note_markers.blue_marker'); } },
  { id: 'violet', get label() { return t('remaining.note_markers.purple_marker'); } },
];
const MARK_IDS = new Set(NOTE_MARKS.map((mark) => mark.id));

function ownerLogin() {
  return String(state.session?.login || '').trim().toLowerCase();
}

function personKey(login) {
  return String(login || '').trim().toLowerCase();
}

function readAll() {
  const owner = ownerLogin();
  if (!owner) return {};
  try {
    const raw = JSON.parse(localStorage.getItem(STORAGE_PREFIX + owner) || '{}');
    return raw && typeof raw === 'object' && !Array.isArray(raw) ? raw : {};
  } catch {
    return {};
  }
}

function writeAll(all) {
  const owner = ownerLogin();
  if (!owner) return;
  try {
    localStorage.setItem(STORAGE_PREFIX + owner, JSON.stringify(all));
  } catch {
    // Приватный режим или переполненное хранилище: заметка проживёт до перезагрузки вкладки.
  }
  window.dispatchEvent(new CustomEvent(PEOPLE_NOTES_EVENT));
}

function normalizeNote(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const text = String(raw.text || '').slice(0, MAX_TEXT);
  const mark = MARK_IDS.has(raw.mark) ? raw.mark : '';
  if (!text.trim() && !mark) return null;
  return { text, mark, updatedAt: Number(raw.updatedAt) || 0 };
}

export function getPersonNote(login) {
  return normalizeNote(readAll()[personKey(login)]);
}

// Пустой текст без метки удаляет заметку.
export function setPersonNote(login, { text = '', mark = '' } = {}) {
  const key = personKey(login);
  if (!key) return;
  const all = readAll();
  const note = normalizeNote({ text, mark, updatedAt: Date.now() });
  if (note) all[key] = note;
  else delete all[key];
  writeAll(all);
}

// Все заметки аккаунта: логин → запись. Карта связей читает их одним вызовом.
export function getAllPersonNotes() {
  const out = new Map();
  for (const [key, raw] of Object.entries(readAll())) {
    const note = normalizeNote(raw);
    if (note) out.set(key, note);
  }
  return out;
}

export const PERSON_NOTE_MAX_TEXT = MAX_TEXT;
