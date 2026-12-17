import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { matchesPersonQuery, openGlobalPeopleSearch, takeDirectoryQuery } from '../js/services/people-search.js';
import { exportStoredEd25519 } from '../js/services/key-export.js';
import { generateEd25519Pair, exportPkcs8B64, exportEd25519PublicKeyB64, base58ToBytes, base64ToBytes } from '../js/services/crypto-utils.js';

const person = { login: 'Alex_Ivanov@shine', firstName: 'Алёксандр', lastName: 'Иванов' };
test('поиск по произвольной части логина и по нескольким словам имени', () => {
  for (const q of ['x_iva', 'IVANOV', 'алекс', 'ванов', 'иван алекс', 'алекс x_iva', '@Alex', 'alex@shine', 'alex@sh', 'ivanov@shine']) assert.equal(matchesPersonQuery(person, q), true, q);
  for (const q of ['shine', 'hine', '@shine', 'alex@free', 'alex@shine@free', 'missing', 'alex missing']) assert.equal(matchesPersonQuery(person, q), false, q);
  assert.equal(matchesPersonQuery({ login: 'alex@shine', displayName: 'alex@shine' }, 'shine'), false);
  assert.equal(matchesPersonQuery({ login: 'shinefan@free' }, 'shine'), true);
  assert.equal(matchesPersonQuery({ login: 'alex@shine', displayName: 'Shine Fan' }, 'shine'), true);
});
test('запрос переносится без изменения регистра и без попадания в URL', () => {
  let route;
  openGlobalPeopleSearch(value => { route = value; }, 'Алёксандр Ив');
  assert.equal(route, 'contacts/global');
  assert.equal(takeDirectoryQuery(), 'Алёксандр Ив');
  assert.equal(takeDirectoryQuery(), '');
});
test('единый каталог открывается из всех реализаций графа, включая V4 через V3', () => {
  for (const file of ['network-view.js', 'network-explorer/network-view.js', 'network-legacy/network-view.js']) {
    const source = readFileSync(new URL('../js/pages/' + file, import.meta.url), 'utf8');
    assert.match(source, /navigate\??\.?\('contacts\/network'\)/, file);
    assert.doesNotMatch(source, /authService\.search(?:Users|People)\(/, file);
  }
  const v4 = readFileSync(new URL('../js/pages/network-canvas-v4/network-view.js', import.meta.url), 'utf8');
  assert.match(v4, /renderExplorer\(context, \{ canvas: true \}\)/);
});
test('маршруты общего каталога и справки различают контекст', () => {
  const src = readFileSync(new URL('../js/router.js', import.meta.url), 'utf8').replace(/^import .*$/gm, '').replace(/^export /gm, '');
  const parse = vm.runInNewContext(src + '\nparseRouteFromPath', { window: { location: { pathname: '/' } }, parsePublicShineRoute: () => null, parseShineRouteParts: () => null });
  assert.equal(parse('/contacts/network').params.mode, 'network');
  assert.equal(parse('/contacts/global').params.mode, 'global');
  assert.equal(parse('/settings/keys/help').params.help, true);
  assert.equal(parse('/settings/keys').params.help, false);
});
test('Solana export: 64 bytes are exactly seed32 || public32', async () => {
  const pair = await generateEd25519Pair();
  const material = await exportStoredEd25519(await exportPkcs8B64(pair.privateKey));
  const pub = base64ToBytes(await exportEd25519PublicKeyB64(pair.publicKey));
  const seed = base58ToBytes(material.shortKey);
  const full = base58ToBytes(material.fullKey);
  assert.equal(seed.length, 32);
  assert.equal(full.length, 64);
  assert.deepEqual(full.slice(0, 32), seed);
  assert.deepEqual(full.slice(32), pub);
  assert.deepEqual(base58ToBytes(material.publicKey), pub);
});
