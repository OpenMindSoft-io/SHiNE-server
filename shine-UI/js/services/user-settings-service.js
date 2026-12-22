import { authService, state, normalizeDmChatId } from '../state.js';
import { applyDmSettings, getPinnedDmChats, getMutedDmChats, PIN_LIMIT, DM_PREF_CHANGE } from './dm-chat-prefs.js';
import { showToast } from './channels-ux.js';
import { t } from '../i18n/index.js';

const DM_MUTE = 1;
const DM_PINS = 2;
const DELETED = 'SHiNe/UserSettings:Deleted/v1';
let chain = Promise.resolve();
let snapshot;

function scope() {
  return JSON.stringify([authService.serverUrl, state.session.login?.toLowerCase()]);
}

function pinsOf(row) {
  if (!row || row.value_text === DELETED) return [];
  const pins = JSON.parse(row.value_text);
  if (!Array.isArray(pins) || pins.length > PIN_LIMIT || pins.some(id =>
    typeof id !== 'string' || !id || normalizeDmChatId(id) !== id) || new Set(pins).size !== pins.length) {
    throw new Error('Invalid pinned chats');
  }
  return pins;
}

async function synchronize(owner, sessionId) {
  const valid = () => scope() === owner && state.session.sessionId === sessionId &&
    state.session.isServerAuthorized && !state.session.isLocalDemo;
  if (!valid()) return;
  const { login, storagePwdInMemory: storagePwd } = state.session;
  const queueKey = 'shine-dm-changes:' + owner;
  const read = () => JSON.parse(localStorage.getItem(queueKey) || '[]');
  const cacheKey = 'shine-settings-snapshot:' + owner;
  if (snapshot?.owner !== owner || snapshot.sessionId !== sessionId) {
    try {
      const cached = JSON.parse(localStorage.getItem(cacheKey));
      if (cached?.hash && Array.isArray(cached.rows)) {
        await authService.verifyUserSettings(login, storagePwd, cached.rows, cached.hash);
        if (!valid()) return;
        snapshot = { owner, sessionId, hash: cached.hash, rows: cached.rows };
      }
    } catch {
      // Повреждённая или подписанная прежним ключом копия требует полной загрузки.
      snapshot = null;
    }
  }
  let conflicts = 0;
  while (valid()) {
    const cached = snapshot?.owner === owner && snapshot.sessionId === sessionId ? snapshot : null;
    const result = await authService.listUserSettings(login, cached?.hash);
    if (!valid()) return;
    if (!result.settings_hash) throw new Error('Settings sync unavailable');
    if (result.settings_hash !== cached?.hash) {
      await authService.verifyUserSettings(login, storagePwd, result.settings, result.settings_hash);
      if (!valid()) return;
      snapshot = { owner, sessionId, hash: result.settings_hash, rows: result.settings };
    }
    const rows = snapshot.rows;
    const pinRow = rows.find(row => row.setting_type === DM_PINS && row.setting_key === 'ordered');
    const pins = pinsOf(pinRow);
    const muteRows = rows.filter(row => row.setting_type === DM_MUTE);
    const muted = muteRows.filter(row => row.value_text !== DELETED).map(row => row.setting_key);
    const queue = read();
    const migration = 'shine-dm-imported:' + login.toLowerCase();
    if (!localStorage.getItem(migration)) {
      const initial = [];
      if (!pinRow) {
        const ids = getPinnedDmChats().slice(0, PIN_LIMIT);
        if (ids.length) initial.push({ kind: 'import', ids });
      }
      for (const { chatId, until } of getMutedDmChats()) {
        if (!until && !muteRows.some(row => row.setting_key === chatId)) {
          initial.push({ kind: 'importMute', id: chatId, enabled: true });
        }
      }
      queue.unshift(...initial);
      localStorage.setItem(queueKey, JSON.stringify(queue));
      localStorage.setItem(migration, '1');
    }
    const change = queue[0];
    if (!change) {
      try {
        localStorage.setItem(cacheKey, JSON.stringify({ hash: snapshot.hash, rows }));
      } catch {
        // При нехватке места проверенный снимок остаётся в памяти вкладки.
      }
      applyDmSettings(pins, muted);
      return;
    }
    const isPin = change.kind === 'pin' || change.kind === 'import';
    const current = isPin ? pinRow : muteRows.find(row => row.setting_key === change.id);
    let next = pins;
    if (change.kind === 'import' && !pinRow) next = change.ids;
    if (change.kind === 'pin' && pins.includes(change.id) !== change.enabled) {
      if (change.enabled && pins.length >= PIN_LIMIT) showToast(t('screens.dm_mute_menu.pin_limit'));
      else next = change.enabled ? [...pins, change.id] : pins.filter(id => id !== change.id);
    }
    const changed = isPin ? next !== pins :
      !(change.kind === 'importMute' && current) && muted.includes(change.id) !== change.enabled;
    if (changed) {
      const deleting = isPin ? !next.length : !change.enabled;
      try {
        await authService.upsertUserSetting({
          login: result.login, storagePwd, settingType: isPin ? DM_PINS : DM_MUTE,
          settingKey: isPin ? 'ordered' : change.id, deleting,
          valueText: deleting ? DELETED : isPin ? JSON.stringify(next) : '',
          valueNum: isPin || deleting ? 0 : -1,
          timeMs: Math.max(Date.now(), Number(current?.time_ms || 0) + 1),
          baseSignature: current?.signature || '',
        });
      } catch (error) {
        if (error.status === 409 && ++conflicts <= 3) continue;
        throw error;
      }
    }
    const pending = read();
    if (JSON.stringify(pending[0]) === JSON.stringify(change)) {
      localStorage.setItem(queueKey, JSON.stringify(pending.slice(1)));
    }
  }
}

export function startSettingsSync() {
  const owner = scope();
  const id = state.session.sessionId;
  const run = () => synchronize(owner, id);
  chain = chain.then(() => navigator.locks?.request
    ? navigator.locks.request('shine-settings:' + owner, run) : run())
    .catch(() => { if (owner === scope()) showToast(t('screens.dm_mute_menu.sync_error')); });
  return chain;
}

export function bindSettingsSync() {
  authService.onEvent('UserSettingsChanged', evt => {
    if (snapshot?.owner !== scope() || snapshot?.hash !== evt.payload?.settings_hash) void startSettingsSync();
  });
  window.addEventListener(DM_PREF_CHANGE, ({ detail }) => {
    if (!state.session.isAuthorized || state.session.isLocalDemo) return;
    const key = 'shine-dm-changes:' + scope();
    try {
      const queue = JSON.parse(localStorage.getItem(key) || '[]');
      localStorage.setItem(key, JSON.stringify([...queue, detail]));
      void startSettingsSync();
    } catch {
      showToast(t('screens.dm_mute_menu.sync_error'));
    }
  });
}
