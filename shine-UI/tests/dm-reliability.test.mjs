import test from 'node:test';
import assert from 'node:assert/strict';
import * as authModule from '../js/services/auth-service.js';
import * as voice from '../js/components/dm-voice-recorder.js';
import { generateEd25519Pair, exportPkcs8B64, exportEd25519PublicKeyB64 } from '../js/services/crypto-utils.js';
import { saveEncryptedUserSecrets } from '../js/services/key-vault.js';
import { buildDmReplyTechBlock } from '../js/services/dm-tech-blocks.js';
import {
  addSignedMessageToChat, getChatMessages,
  deleteSignedMessageByBaseKey, updateDmOutboxRow,
} from '../js/state.js';

const login = 'alice', toLogin = 'bob';
const baseKey = 'alice|bob|1700000000000|42';
const messageKey = baseKey + '|2';
const outgoing = { chatId: toLogin, from: 'out', messageType: 2, baseKey, messageKey, text: 'Привет' };

test('история раньше подтверждения — одна копия, доставка и прочтение сохранены', () => {
  const pending = { id: 'one', chatId: toLogin, createdAt: 1700000000000,
    finalText: outgoing.text, pair: { localBaseKey: baseKey } };
  updateDmOutboxRow(pending, 'sending');
  addSignedMessageToChat({ ...outgoing, deliveryState: 'delivered', readAtMs: 1700000000010 });
  assert.equal(getChatMessages(toLogin).length, 1);
  updateDmOutboxRow(pending, 'removed');
  addSignedMessageToChat({ ...outgoing, deliveryState: 'accepted' });
  const rows = getChatMessages(toLogin);
  assert.equal(rows.length, 1);
  assert.equal(rows[0].deliveryState, 'delivered');
  assert.equal(rows[0].readAtMs, 1700000000010);
  assert.equal(rows[0].tempId, undefined);
});

test('запоздавшая история убирает предложение повтора только для подтверждённого сообщения', () => {
  const chatId = 'late';
  const rows = getChatMessages(chatId);
  for (const localBaseKey of [baseKey, 'other']) {
    updateDmOutboxRow({ chatId, id: localBaseKey, createdAt: Date.now(),
      finalText: outgoing.text, pair: { localBaseKey } }, 'waiting');
  }
  addSignedMessageToChat({ ...outgoing, chatId });
  assert.equal(rows.length, 2);
  assert.equal(rows.find(row => row.outboxId).outboxKey, 'other');
});

test('подтверждение удаления после правки удаляет только нужный ключ, повтор безопасен', () => {
  const chatId = 'carol';
  addSignedMessageToChat({ ...outgoing, chatId, revisionTimeMs: 10 });
  addSignedMessageToChat({ ...outgoing, chatId, messageKey: 'other', baseKey: 'other' });
  assert.equal(deleteSignedMessageByBaseKey(chatId, baseKey), true);
  assert.equal(deleteSignedMessageByBaseKey(chatId, baseKey), false);
  assert.deepEqual(getChatMessages(chatId).map(row => row.messageKey), ['other']);
});

test('превышение лимита включает разметку ответа, кириллицу и целые эмодзи', () => {
  const excess = authModule.dmTextOverflow;
  assert.equal(excess('я'.repeat(8158)), 0);
  assert.equal(excess('я'.repeat(8159)), 1);
  assert.equal(excess('A'.repeat(12000)), 0);
  assert.equal(excess('я'.repeat(8157) + '🌍a'), 2);
  assert.ok(excess(buildDmReplyTechBlock({ baseKey }) + 'я'.repeat(8158)) > 0);
});

test('при потере ответа повторяются исходные подписанные байты обеих копий', async () => {
  Object.defineProperty(globalThis, 'location', { configurable: true, value: new URL('https://test.invalid/') });
  const cache = new Map();
  globalThis.caches = { async open() { return {
    async match(k) { return cache.get(k)?.clone(); },
    async put(k, v) { cache.set(k, v); },
  }; } };
  const auth = new authModule.AuthService('wss://test.invalid/ws');
  const storagePwd = crypto.randomUUID();
  const sender = await generateEd25519Pair(), recipient = await generateEd25519Pair();
  await saveEncryptedUserSecrets(login, storagePwd, { clientKey: await exportPkcs8B64(sender.privateKey) });
  auth.getUser = async () => ({ exists: true, clientKey: await exportEd25519PublicKeyB64(recipient.publicKey) });
  const attempts = [];
  auth.ws.isSessionReady = () => true;
  auth.ws.request = async (method, body) => {
    attempts.push({ ...body });
    if (attempts.length === 1) throw Error('timeout');
    return { status: 200, payload: { deliveryState: 'accepted' } };
  };
  const pair = await auth.prepareDirectMessage({ login, toLogin, storagePwd, text: 'Привет' });
  await assert.rejects(auth.sendPreparedDirectMessage(pair), /timeout/);
  const result = await auth.sendPreparedDirectMessage(pair);
  assert.equal(attempts.length, 2);
  assert.deepEqual(attempts[0], attempts[1]);
  assert.equal(result.localBaseKey, auth.parseSignedMessageBlob(attempts[0].outgoingBlobB64).baseKey);
});

test('потеря микрофона прерывает запись, после очистки события игнорируются', () => {
  const track = new EventTarget();
  let calls = 0;
  const stop = voice.watchDmMicrophone(track, () => { calls++; });
  track.dispatchEvent(new Event('ended'));
  assert.equal(calls, 1);
  stop();
  track.dispatchEvent(new Event('ended'));
  assert.equal(calls, 1);
});
