import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { formatChannelAddress, makeShineChannelShortRoute, makeShineMessageRoute } from '../js/services/shine-routes.js';
import { validateChannelDisplayName, validateNewPublicChannelAddress, channelNameErrorText } from '../js/services/channel-name-rules.js';

const source = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');

test('новый канал: 1–3 символа запрещены, 4 и 32 разрешены, 33 запрещены', () => {
  for (const value of ['a', 'ab', 'abc', ' АБВ ']) {
    assert.equal(validateChannelDisplayName(value).ok, false, value);
  }
  for (const value of ['abcd', 'tantra', 'ABC_', 'x'.repeat(32)]) {
    assert.equal(validateChannelDisplayName(value).ok, true, value);
  }
  assert.equal(validateChannelDisplayName('x'.repeat(33)).code, 'too_long');
  assert.equal(validateChannelDisplayName('1234').code, 'digits_only');
  assert.equal(validateChannelDisplayName('a.bc').code, 'bad_chars');
  const ru = JSON.parse(source('../js/i18n/locales/ru.json'));
  assert.equal(ru.remaining.channel_validation.channel_name_is_too_short_minimum_4_characters, 'Название слишком короткое: минимум 4 символа.');
  assert.equal(channelNameErrorText('too_short'), 'remaining.channel_validation.channel_name_is_too_short_minimum_4_characters'); // no browser i18n bootstrap in this unit test
});

test('адрес канала не получает лишнюю @, даже если логин начинается с @', () => {
  for (const ownerLogin of ['Alice@free', '@Alice@free', '@@Alice@free']) {
    assert.equal(formatChannelAddress({ ownerLogin, channelName: 'tantra' }), 'Alice@free/tantra');
  }
  assert.equal(formatChannelAddress({ ownerLogin: 'Alice@shine', channelName: 'course' }), 'Alice@shine/course');
  assert.equal(formatChannelAddress({ ownerLogin: 'Alice@free' }), 'Alice@free');
  assert.equal(makeShineChannelShortRoute({ ownerLogin: '@Alice@free', channelName: 'tantra' }), 'SHiNE/Alice@free/tantra');
});

test('адрес используется в шапке, списке, о канале, обсуждении, поиске, донате', () => {
  for (const path of [
    '../js/pages/channel-view.js',
    '../js/pages/channels-list.js',
    '../js/pages/channel-about-view.js',
    '../js/pages/channel-thread-view.js',
    '../js/pages/search-view.js',
    '../js/pages/channel-donate-view.js',
  ]) {
    assert.match(source(path), /formatChannelAddress\(/, path);
  }
  const list = source('../js/pages/channels-list.js');
  assert.match(list, /technical\.textContent = channel\.technicalLabel/);
  assert.doesNotMatch(list, /technical\.hidden = !!channel\.isOwnChannel/);
});

test('сервер проверяет 4–32 при AddBlock, но декодер исторических блоков не ограничивает минимум', () => {
  const rules = source('../../SHiNE-server/shine-server-db/src/main/java/shine/db/channels/ChannelNameRules.java');
  const handler = source('../../SHiNE-server/shine-server-net-protocol/src/main/java/server/logic/ws_protocol/JSON/handlers/blockchain/Net_AddBlock_Handler.java');
  const body = source('../../SHiNE-server/shine-server-blockchain/src/main/java/blockchain/body/CreateChannelBody.java');
  assert.match(rules, /MIN_DISPLAY_NAME_LENGTH = 4;/);
  assert.match(rules, /channelName length must be 4\.\.32/);
  assert.match(handler, /ChannelNameRules\.requireValidPublicDisplayNameForCreate\(createChannelBody\.channelName\)/);
  assert.match(handler, /"bad_channel_name"/);
  assert.match(body, /MIN_NAME_LENGTH_FOR_CREATE = 4/);
  assert.match(body, /checkForCreate\(\)/);
  assert.match(body, /public byte\[\] toBytes\(\) \{[\s\S]*?checkForCreate\(\)/);
  assert.match(handler, /createChannelBody\.checkForCreate\(\)/);
  assert.match(handler, /legacyReplayName = replayMode/);
  assert.match(handler, /if \(legacyReplayName\)/);
  assert.doesNotMatch(body.slice(body.indexOf('public CreateChannelBody check()'), body.indexOf('public CreateChannelBody checkForCreate()')), /length < MIN_NAME_LENGTH_FOR_CREATE/);
  const auth = source('../js/services/auth-service.js');
  assert.match(auth, /length < 4 \|\| length > 20/);
});

test('ручной адрес нового публичного канала: исходный регистр, canonical slug и независимые имена', () => {
  const caps = validateNewPublicChannelAddress('My-Channel');
  const lower = validateNewPublicChannelAddress('my-channel');
  assert.equal(caps.ok, true);
  assert.equal(caps.slug, lower.slug);
  assert.equal(caps.normalized, 'My-Channel');
  for (const value of ['LINKS', 'manage', 'list', 'channels', 'profile', 'feed', 'about', 'block', 'donate']) {
    assert.equal(validateNewPublicChannelAddress(value).ok, true, value);
  }
  for (const value of ['stories', 'Сияние', '1234', 'my channel', 'ab']) {
    assert.equal(validateNewPublicChannelAddress(value).ok, false, value);
  }
  const ownerLogin = 'aidar@shine';
  assert.equal(makeShineChannelShortRoute({ownerLogin, channelName: caps.normalized}), 'SHiNE/aidar@shine/My-Channel');
  assert.equal(makeShineMessageRoute({ownerLogin, channelName: caps.normalized, messageOrdinal: 12}), 'SHiNE/aidar@shine/My-Channel/12');
  assert.equal(makeShineMessageRoute({ownerLogin, channelName: 'stories', messageOrdinal: 12}), 'SHiNE/aidar@shine/12');
});

test('форма не заполняет адрес из заголовка; справка и подписываемое имя используют исходное написание', () => {
  const form = source('../js/pages/add-channel-view.js');
  assert.doesNotMatch(form, /suggestChannelLogin|TRANSLIT|auto_filled_from_the_title|nameEl\.value\s*=/);
  assert.match(form, /titleEl\.addEventListener\('input', updateValidation\)/);
  assert.match(form, /name: nameCheck\.normalized/);
  assert.match(form, /channelName: check\.name/);
  assert.match(form, /channelProfileTitle: check\.title/);
  assert.match(form, /className: 'sheet--fullscreen'/);
  assert.match(form, /openHistoryLayer\(\(\) => sheet\.close\(\)\)/);
  assert.match(form, /helpSheet\?\.close\(\)/);
});

test('новая публикация не создаёт оглавление, старые оглавления остаются распознаваемыми', () => {
  const view = source('../js/pages/channel-view.js');
  const creation = view.slice(view.indexOf('function openAddMessageModal('), view.indexOf('function openMessageHistoryModal('));
  assert.doesNotMatch(creation, /typeSelect|extraControl|MSG_SUBTYPE_TEXT_ENTRYPOINT/);
  assert.match(creation, /msgSubType: 10/);
  assert.match(view, /const MSG_SUBTYPE_TEXT_ENTRYPOINT = 100/);
});
