import { expandRussian } from './i18n-source-helper.mjs';
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { isDmSendEnter } from '../js/services/dm-composer-keys.js';

const read = (relative) => expandRussian(fs.readFileSync(new URL(relative, import.meta.url), 'utf8'));

test('обычный Enter отправляет, модификаторы и IME не отправляют', () => {
  const normal = { key: 'Enter', shiftKey: false, ctrlKey: false, altKey: false, metaKey: false, isComposing: false };
  assert.equal(isDmSendEnter(normal), true);
  for (const modifier of ['shiftKey', 'ctrlKey', 'altKey', 'metaKey', 'isComposing']) {
    assert.equal(isDmSendEnter({ ...normal, [modifier]: true }), false, modifier);
  }
  assert.equal(isDmSendEnter({ ...normal, keyCode: 229 }), false);
  assert.equal(isDmSendEnter({ ...normal, key: 'a' }), false);
});

test('Enter использует существующий submit, кнопка продолжает использовать его же', () => {
  const chat = read('../js/pages/chat-view.js');
  assert.match(chat, /input\.addEventListener\('keydown', \(event\) => \{[\s\S]*?isDmSendEnter\(event\)[\s\S]*?event\.preventDefault\(\)[\s\S]*?form\.requestSubmit\(\)/);
  assert.match(chat, /form\.addEventListener\('submit', async \(event\) =>/);
});

test('регистрация использует Alice из пяти символов', () => {
  const registration = read('../js/pages/register-view.js');
  assert.match(registration, /Например, Alice/);
  assert.match(registration, /Alice и alice/);
  assert.doesNotMatch(registration, /Например, Alex/);
});

test('список каналов учитывает бесплатные идентичности и нормализованный регистр подписок', () => {
  const handler = read('../../SHiNE-server/shine-server-net-protocol/src/main/java/server/logic/ws_protocol/JSON/handlers/channels/Net_ListSubscriptionsFeed_Handler.java');
  const support = read('../../SHiNE-server/shine-server-net-protocol/src/main/java/server/logic/ws_protocol/JSON/handlers/channels/ChannelsReadSupport.java');
  assert.match(handler, /SELECT blockchain_name FROM user_identity_current WHERE LOWER\(login\)=LOWER\(\?\)/);
  assert.match(handler, /WHERE LOWER\(cs\.login\)=LOWER\(\?\) AND cs\.rel_type=\?/);
  assert.match(handler, /FROM user_identity_current su WHERE LOWER\(su\.login\)=LOWER\(cs\.to_login\)/);
  assert.doesNotMatch(handler, /FROM solana_user_pda_current/);
  assert.doesNotMatch(support, /FROM solana_user_pda_current/);
});
