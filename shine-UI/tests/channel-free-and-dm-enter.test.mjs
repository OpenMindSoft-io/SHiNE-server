import { expandRussian } from './i18n-source-helper.mjs';
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { handleDmEnter, isDmMobileDevice, isDmSendEnter } from '../js/services/dm-composer-keys.js';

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
  assert.match(chat, /input\.addEventListener\('keydown', \(event\) => \{[\s\S]*?handleDmEnter\(event, input, mobile\)[\s\S]*?form\.requestSubmit\(\)/);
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

test('ЛС: Enter на телефоне остаётся клавиатуре, на ПК отправляет, Ctrl+Enter заменяет выделение переносом', () => {
  const android = isDmMobileDevice({ userAgent: 'Linux; Android 15' });
  assert.equal(android, true);
  assert.equal(isDmMobileDevice({ userAgent: 'iPhone' }), true);
  assert.equal(isDmMobileDevice({ platform: 'MacIntel', maxTouchPoints: 5 }), true);
  assert.equal(isDmMobileDevice({ userAgent: 'Windows NT', maxTouchPoints: 5 }), false);
  let prevented = 0;
  const event = { key: 'Enter', preventDefault() { prevented++; } };
  const input = {
    value: 'a b', selectionStart: 1, selectionEnd: 2, maxLength: 3,
    setRangeText(value, start, end, mode) {
      assert.equal(mode, 'end');
      this.value = this.value.slice(0, start) + value + this.value.slice(end);
    },
    dispatchEvent(e) { assert.equal(e.type, 'input'); },
  };
  assert.equal(handleDmEnter(event, input, android), false);
  assert.equal(handleDmEnter({ ...event, keyCode: 229 }, input, false), false);
  assert.equal(handleDmEnter({ ...event, shiftKey: true }, input, false), false);
  assert.equal(prevented, 0);
  assert.equal(handleDmEnter(event, input, false), true);
  assert.equal(handleDmEnter({ ...event, ctrlKey: true }, input, false), false);
  assert.equal(input.value, 'a\nb');
  assert.equal(prevented, 2);
});

test('ЛС: кнопка отправки найдена до подключения записи голосовых', () => {
  const chat = read('../js/pages/chat-view.js');
  assert.match(chat, /<button class="dm-send-btn [^"]*"[\s\S]*?const sendBtn = form\.querySelector\('\.dm-send-btn'\);[\s\S]*?voice = createDmVoiceRecorder\(\{[\s\S]*?button: sendBtn,/);
});
