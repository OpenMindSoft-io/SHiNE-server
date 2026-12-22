import test from 'node:test';
import assert from 'node:assert/strict';

globalThis.window = new EventTarget();
const db = new Map();
globalThis.localStorage = {
  getItem: key => db.get(key) ?? null,
  setItem: (key, value) => db.set(key, value),
  removeItem: key => db.delete(key),
};
const { state, authService } = await import('../js/state.js');
const prefs = await import('../js/services/dm-chat-prefs.js');
const { startSettingsSync, bindSettingsSync } = await import('../js/services/user-settings-service.js');

test('синхронизация закреплений, конфликт, без звука и подписанное удаление', async () => {
  state.session = { login: 'alice', sessionId: 'aa', isAuthorized: true, isServerAuthorized: true };
  const rows = new Map();
  let version = 1;
  let event;
  let conflict = true;
  let verified = 0;
  authService.onEvent = (_, handler) => { event = handler; };
  authService.listUserSettings = async (login, hash) => ({
    login, settings_hash: String(version), settings: hash === String(version) ? [] : [...rows.values()],
  });
  authService.verifyUserSettings = async () => { verified++; };
  authService.upsertUserSetting = async change => {
    if (conflict) {
      conflict = false;
      rows.set('ordered', { setting_type: 2, setting_key: 'ordered', signature: 'remote', value_text: '["bob"]' });
      version++;
      throw Object.assign(new Error(), { status: 409 });
    }
    assert.equal(change.baseSignature, rows.get(change.settingKey)?.signature || '');
    rows.set(change.settingKey, { setting_type: change.settingType, setting_key: change.settingKey,
      signature: String(++version), value_text: change.valueText, deleted: change.deleting });
  };
  bindSettingsSync();
  await startSettingsSync();
  await startSettingsSync();
  assert.equal(verified, 1);
  prefs.setDmChatPinned('carol', true);
  await startSettingsSync();
  assert.deepEqual(prefs.getPinnedDmChats(), ['bob','carol']);
  prefs.setDmChatMuted('bob', true);
  await startSettingsSync();
  assert.equal(rows.get('bob').deleted, false);
  prefs.setDmChatMuted('bob', false);
  await startSettingsSync();
  assert.equal(rows.get('bob').deleted, true);
  rows.get('ordered').value_text = '["carol"]';
  event({payload:{ settings_hash: String(++version) }});
  await startSettingsSync();
  assert.deepEqual(prefs.getPinnedDmChats(), ['carol']);
});

test('подпись настройки и проверка снимка с настоящим clientKey', async () => {
  const { AuthService } = await import('../js/services/auth-service.js');
  const { saveEncryptedUserSecrets } = await import('../js/services/key-vault.js');
  const { createHash } = await import('node:crypto');
  const key = await crypto.subtle.generateKey('Ed25519', true, ['sign', 'verify']);
  const clientKey = Buffer.from(await crypto.subtle.exportKey('pkcs8', key.privateKey)).toString('base64');
  const login = 'test-user';
  const password = 'example-storage-password';
  await saveEncryptedUserSecrets(login, password, { clientKey });
  let row;
  const service = Object.create(AuthService.prototype);
  service.ws = { request: async (_, payload) => { row = payload; return { status: 200 }; } };
  await service.upsertUserSetting({ login, storagePwd: password, settingType: 2,
    settingKey: 'ordered', valueText: '["a","b"]', timeMs: 42 });
  const hash = createHash('sha256').update(row.signature + '\n').digest('hex');
  await service.verifyUserSettings(login, password, [row], hash);
  await assert.rejects(service.verifyUserSettings(login, password, [row], 'wrong'), /hash/);
  await assert.rejects(service.verifyUserSettings(login, password, [{...row,value_text:'[]'}], hash), /signature/);
});
