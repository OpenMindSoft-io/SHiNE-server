import test from 'node:test';
import assert from 'node:assert/strict';
import { buildDmContactTechBlock, parseDmTechBlocks, sanitizeUserDmTextForSend } from '../js/services/dm-tech-blocks.js';
import { contactIndex } from '../js/components/dm-contact.js';
import { dmPreviewText } from '../js/services/dm-preview.js';

test('Визитка с подписью, без подписи и в ответе', () => {
  const block = buildDmContactTechBlock('aidar@shine');
  assert.equal(block, '<S:contact;v=1;login=aidar@shine>');
  assert.equal(dmPreviewText(block), '👤 aidar@shine');
  const msg = parseDmTechBlocks('<S:reply;v=1;id=a@shine|b@shine|1234567890123|77>' + block + 'Привет');
  assert.ok(msg.replyRef);
  assert.equal(msg.contactLogin, 'aidar@shine');
  assert.equal(msg.visibleText, 'Привет');
  assert.equal(msg.displayText, '👤 aidar@shine\nПривет');
  assert.equal(buildDmContactTechBlock(msg.contactLogin) + msg.visibleText, block + 'Привет');
});

test('Обычный текст, неизвестная версия, два контакта и неверный логин не создают карточку', () => {
  const block = buildDmContactTechBlock('a@shine');
  for (const raw of ['a@shine', sanitizeUserDmTextForSend(block), block + block,
    block.replace('v=1','v=2'), block.replace('a@','a/@')]) {
    assert.ok(!parseDmTechBlocks(raw).contactLogin);
  }
  assert.throws(() => buildDmContactTechBlock('a@shine>text'));
});

test('Только собственные связи, без себя и дублей, самая близкая категория первой', () => {
  const index = contactIndex({
    allUsers: [{login:'a@shine',firstName:'Айдар'}, {login:'other@shine'}],
    outFriends:['a@shine','me@shine'], outContacts:['A@shine'], outCloseFriends:['a@shine'],
    outParents:['b@shine'], inFriends:['other@shine'],
  }, 'ME@shine');
  assert.deepEqual([...index.values()].filter(p => p.rank != null).map(p => p.login), ['a@shine','b@shine']);
  assert.equal(index.get('a@shine').kind,'close');
  assert.equal(index.get('a@shine').name,'Айдар');
});
