import test from 'node:test';
import { expandRussian } from './i18n-source-helper.mjs';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const read = p => expandRussian(readFileSync(new URL(`../../${p}`, import.meta.url), 'utf8'));
const ui = read('shine-UI/js/pages/key-rotation-view.js');
const app = read('shine-UI/js/app.js');
const client = read('shine-UI/js/services/key-rotation-service.js');
const server = read('SHiNE-server/shine-server-net-protocol/src/main/java/server/logic/ws_protocol/JSON/handlers/keyRotation/Net_KeyRotationRotatePda_Handler.java');

test('после начала смены в шапке нет кнопки назад и нет abort в UI', () => {
  assert.match(ui, /const canExit=status==='NONE' \|\| status==='COMPLETE'/);
  assert.match(ui, /updateTopbar\(stateNow\.rotationStatus\)/);
  assert.doesNotMatch(ui, /client\.abort\(/);
  assert.match(app, /keyRotationRouteLock && state\.session\.isAuthorized/);
  assert.match(app, /navigate\('key-rotation-view'\)/);
});
test('при восстановлении проверяются оба введённых пароля относительно ключей ротации', () => {
  assert.match(ui, /await derive\(oldP\.el\.value\)/);
  assert.match(ui, /await derive\(newP\.el\.value\)/);
  assert.match(ui, /Старый пароль выводит другой blockchain key/);
  assert.match(ui, /Новый пароль выводит другой client key/);
});
test('серверное уведомление PDA идемпотентно на всех этапах после PDA', () => {
  for (const stage of ['PDA_ROTATED','REBUILDING_SERVER','WALLET_MIGRATION','MESSAGE_MIGRATION','FINALIZING']) {
    assert.match(server, new RegExp('KeyRotationStatus\\.' + stage));
  }
  assert.match(server, /KEY_ROTATION_PDA_SIGNATURE_CONFLICT/);
});
test('повторное обращение не отправляет новый Solana tx, если PDA уже обновлена', () => {
  assert.match(client, /const pda=await readShineUserPda/);
  assert.match(client, /if\(matchesNew\)/);
  assert.match(client, /if\(!matchesOld\)throw new Error/);
  assert.ok(client.indexOf('if(matchesNew)') < client.indexOf('updateShineUserPdaOnSolana({'));
  assert.ok(client.indexOf('await saveNewKeys();\n    try{return await this.notifyPdaRotation(signature)') > 0);
});
test('полное завершение снимает блокировку навигации', () => {
  assert.match(ui, /function exitAfterComplete\(\)\{updateTopbar\('COMPLETE'\);navigate\('access-keys-view'\);\}/);
  assert.match(ui, /shine-key-rotation-active/);
  assert.match(app, /keyRotationRouteLock = Boolean\(event\.detail\?\.active\)/);
});
