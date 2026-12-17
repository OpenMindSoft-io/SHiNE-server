// Компании карты связей на этом устройстве: свои названия и кого куда перенесли вручную.
// Отдельно для аккаунта и для каждой карты (человека в центре). Сами компании каждый раз
// находятся заново по знакомствам (communities.js); здесь – только то, что владелец решил сам:
// названная компания узнаётся по составу, перенесённый человек остаётся там, куда его поставили.
import { state } from '../../state.js';
import { REST_GROUP } from './communities.js';

const PREFIX = 'shine-network-companies-v1:';
const MAX_MAPS = 20;
const MAX_NAME = 40;

function ownerLogin() {
  return String(state.session?.login || '').trim().toLowerCase();
}

function readAll() {
  const owner = ownerLogin();
  if (!owner) return {};
  try {
    const raw = JSON.parse(localStorage.getItem(PREFIX + owner) || '{}');
    return raw && typeof raw === 'object' && !Array.isArray(raw) ? raw : {};
  } catch {
    return {};
  }
}

function writeAll(all) {
  const owner = ownerLogin();
  if (!owner) return;
  const keys = Object.keys(all);
  if (keys.length > MAX_MAPS) {
    keys.sort((a, b) => (all[a]?.updatedAt || 0) - (all[b]?.updatedAt || 0))
      .slice(0, keys.length - MAX_MAPS)
      .forEach((key) => { delete all[key]; });
  }
  try {
    localStorage.setItem(PREFIX + owner, JSON.stringify(all));
  } catch {
    // Нет места или приватный режим – названия проживут до закрытия экрана.
  }
}

function emptyEntry() {
  return { groups: {}, assign: {}, updatedAt: 0 };
}

function entryOf(all, centerKey) {
  const entry = all[centerKey];
  if (!entry || typeof entry !== 'object') return emptyEntry();
  return {
    groups: entry.groups && typeof entry.groups === 'object' ? entry.groups : {},
    assign: entry.assign && typeof entry.assign === 'object' ? entry.assign : {},
    updatedAt: Number(entry.updatedAt) || 0,
  };
}

function save(centerKey, entry) {
  if (!centerKey) return;
  const all = readAll();
  // Компания без названия и без перенесённых в неё людей больше ничего не значит.
  const used = new Set(Object.values(entry.assign));
  Object.keys(entry.groups).forEach((id) => {
    if (!String(entry.groups[id]?.name || '').trim() && !used.has(id)) delete entry.groups[id];
  });
  if (!Object.keys(entry.groups).length && !Object.keys(entry.assign).length) delete all[centerKey];
  else all[centerKey] = { ...entry, updatedAt: Date.now() };
  writeAll(all);
}

function newId() {
  return `u${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
}

/** Что владелец решил сам: { groups: [{ id, name, members, color }], assign: Map(человек → компания) }. */
export function getCompanySettings(centerKey) {
  const entry = entryOf(readAll(), centerKey);
  return {
    groups: Object.entries(entry.groups).map(([id, group]) => ({
      id,
      name: String(group?.name || '').slice(0, MAX_NAME),
      members: Array.isArray(group?.members) ? group.members.map(String) : [],
      color: Number.isInteger(group?.color) ? group.color : undefined,
    })),
    assign: new Map(Object.entries(entry.assign).map(([id, group]) => [id, String(group)])),
  };
}

/** Снимок для «Отменить»: вернуть всё как было – restoreCompanySettings. */
export function snapshotCompanySettings(centerKey) {
  return JSON.parse(JSON.stringify(entryOf(readAll(), centerKey)));
}

export function restoreCompanySettings(centerKey, snapshot) {
  if (!snapshot) return;
  save(centerKey, entryOf({ [centerKey]: snapshot }, centerKey));
}

// Компания, найденная автоматически, становится «своей» (с постоянным id), как только ей
// дали название или перенесли в неё человека: дальше её узнают по составу.
function ensureSaved(entry, group) {
  if (entry.groups[group.id]) return group.id;
  const id = newId();
  entry.groups[id] = {
    name: '',
    members: group.members.filter((personId) => !entry.assign[personId]),
    color: Number.isInteger(group.color) && group.color >= 0 ? group.color : undefined,
  };
  return id;
}

/** Название компании (пустое – вернуть автоматическое). Возвращает id компании. */
export function setCompanyName(centerKey, group, name) {
  const entry = entryOf(readAll(), centerKey);
  const id = ensureSaved(entry, group);
  entry.groups[id].name = String(name || '').trim().slice(0, MAX_NAME);
  save(centerKey, entry);
  return id;
}

/** Перенести человека в компанию (group – из buildCompanies или { id: REST_GROUP }). */
export function assignToCompany(centerKey, personId, group) {
  const entry = entryOf(readAll(), centerKey);
  if (group.id === REST_GROUP) {
    entry.assign[personId] = REST_GROUP;
  } else {
    const id = ensureSaved(entry, group);
    entry.assign[personId] = id;
  }
  save(centerKey, entry);
}

/** Новая компания с одним человеком. Возвращает её id. */
export function createCompany(centerKey, name, personId) {
  const entry = entryOf(readAll(), centerKey);
  const id = newId();
  entry.groups[id] = { name: String(name || '').trim().slice(0, MAX_NAME), members: [], color: undefined };
  entry.assign[personId] = id;
  save(centerKey, entry);
  return id;
}

/** Обновить состав и цвет узнанных компаний (чтобы узнавать их и дальше). */
export function updateCompanySnapshots(centerKey, snapshots) {
  if (!snapshots?.length) return;
  const entry = entryOf(readAll(), centerKey);
  let changed = false;
  for (const row of snapshots) {
    const group = entry.groups[row.id];
    if (!group) continue;
    group.members = row.members;
    if (Number.isInteger(row.color)) group.color = row.color;
    changed = true;
  }
  if (changed) save(centerKey, entry);
}
