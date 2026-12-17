import test from 'node:test';
import assert from 'node:assert/strict';
import { parseStarCents, formatStars, splitStarCents, starCentsToLamports } from '../js/services/shine-support-amount.js';
test('one fractional digit, minimum 0.1 Stars', () => {
  assert.equal(parseStarCents('0,1'), 10n);
  assert.equal(parseStarCents('0.7'), 70n);
  assert.equal(formatStars(70n), '0.7 ⭐');
  assert.equal(formatStars(100n), '1.0 ⭐');
  assert.equal(formatStars(0n), '⭐');
  assert.equal(formatStars(9n), '0.1 ⭐');
  assert.equal(formatStars(15n), '0.2 ⭐');
  assert.throws(() => parseStarCents('0.09'));
  assert.throws(() => parseStarCents('0.001'));
  assert.throws(() => parseStarCents('0.11'));
});
test('DAO star share rounds UP to cents', () => {
  assert.deepEqual(splitStarCents(10n), {author: 9n, dao: 1n});
  assert.deepEqual(splitStarCents(20n), {author: 18n, dao: 2n});
  assert.deepEqual(splitStarCents(70n), {author: 63n, dao: 7n});
});
test('quote works in integer lamports without floats', () => {
  assert.equal(starCentsToLamports(70n, 150n * 100_000_000n, 100_000_000n), 4_666_667n);
  assert.equal(starCentsToLamports(10n, 150n * 100_000_000n, 100_000_000n), 666_667n);
});
