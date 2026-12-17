import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseSolLamports, formatLamportsSol, hexHash32 } from '../js/services/shine-support-amount.js';

const source = (path) => readFileSync(new URL(path, import.meta.url), 'utf8');
test('десятичная сумма SOL обрабатывается точно без Number', () => {
  assert.equal(parseSolLamports('0.000000010'), 10n);
  assert.equal(parseSolLamports('1,25'), 1250000000n);
  assert.equal(formatLamportsSol(1250000001n), '1.250000001');
  assert.equal(parseSolLamports('0.000000001'), 1n);
  for (const value of ['0', '-1', '1.1234567890', '1e3', 'NaN', '']) {
    assert.throws(() => parseSolLamports(value), undefined, value);
  }
});
test('идентификаторы канала требуют ровно 32 байта hex', () => {
  assert.equal(hexHash32('ab'.repeat(32)).length, 32);
  assert.equal(hexHash32('ab'.repeat(32))[0], 171);
  assert.throws(() => hexHash32('0'));
  assert.throws(() => hexHash32('x'.repeat(64)));
});
test('страница канала использует контракт 90/10 и прямой перевод с подтверждением', () => {
  const page = source('../js/pages/channel-donate-view.js');
  assert.match(page, /supportShineUserOnSolana\(/);
  assert.match(page, /transferSolLamports\(/);
  assert.match(page, /window\.confirm\(t\('screens\.support_flow\.direct_warning'\)\)/);
  assert.match(page, /target: \{ type: 1, channelBlockNumber:/);
  assert.match(page, /readShineUserPda\(/);
  assert.match(source('../js/services/solana-wallet-service.js'), /export async function transferSolLamports/);
});
