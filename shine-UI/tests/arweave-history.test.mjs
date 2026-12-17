import { findUploadedFile } from '../js/services/arweave-history.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import {
  addArweaveAttachmentToHistory as add, readArweaveAttachmentHistory as read,
  markArweaveAttachmentPlaced as placed, clearArweaveAttachmentHistory as clear,
} from '../js/services/arweave-history.js';

test('Local upload history commits, migrates once and isolates logins', async t => {
  const item = { ar: 'A'.repeat(43), sha256: 'a'.repeat(64), size: 12, name: 'avatar.jpg', purpose: 'avatar' };
  let legacy = JSON.stringify({ alice: [null, item, item], bob: [item] });
  const records = new Map();
  let fail = true;
  const originals = ['sessionStorage', 'indexedDB'].map(key => [key, Object.getOwnPropertyDescriptor(globalThis, key)]);
  t.after(() => {
    for (const [key, descriptor] of originals) {
      if (descriptor) Object.defineProperty(globalThis, key, descriptor);
      else delete globalThis[key];
    }
  });
  Object.defineProperty(globalThis, 'sessionStorage', { configurable: true, value: {
    getItem: () => legacy, setItem: (_, value) => { legacy = value; }, removeItem: () => { legacy = null; },
  } });
  // Minimal IDB double. A successful put may still be followed by a failed commit.
  globalThis.indexedDB = { open() {
    const req = { result: { close() {}, transaction() {
      let pending, aborted = false;
      const tx = { abort() { aborted = true; }, objectStore: () => ({
        put(value, key) { pending = [key, structuredClone(value)]; },
        get(key) {
          const result = { result: structuredClone(records.get(key)) };
          queueMicrotask(() => {
            result.onsuccess();
            if (aborted || fail) return tx.onabort();
            if (pending) records.set(...pending);
            tx.oncomplete();
          });
          return result;
        },
      }) };
      return tx;
    } } };
    queueMicrotask(() => req.onsuccess());
    return req;
  } };
  await assert.rejects(read('Alice'));
  assert.ok(JSON.parse(legacy).alice);
  fail = false;
  assert.equal((await read('Alice')).length, 1);
  assert.deepEqual(Object.keys(JSON.parse(legacy)), ['bob']);
  await add('alice', { ...item, file: 'do not persist' }, { pendingPlacement: true });
  assert.equal((await read('ALICE'))[0].pendingPlacement, true);
  await placed('alice', item);
  const [saved] = await read('alice');
  assert.equal(saved.purpose, 'avatar');
  assert.ok(saved.placedInShineAtMs);
  assert.equal(saved.pendingPlacement, false);
  assert.equal(saved.file, undefined);
  assert.equal((await findUploadedFile('alice', item.sha256, 12, 'avatar')).ar, item.ar);
  assert.equal(await findUploadedFile('alice', item.sha256, 12, 'attachment'), null);
  fail = true;
  await assert.rejects(add('alice', { ...item, ar: 'X'.repeat(43) }));
  fail = false;
  assert.equal((await read('alice')).length, 1);
  await clear('alice');
  legacy = JSON.stringify({ ...JSON.parse(legacy), alice: [item] });
  assert.deepEqual(await read('alice'), []);
  assert.equal((await read('bob')).length, 1);
  records.set('alice', Array.from({ length: 2000 }, (_, i) => ({ ...item, ar: String(i).padStart(43, '0') })));
  await add('alice', item);
  assert.equal((await read('alice')).length, 2000);
});
