import test from 'node:test';
import assert from 'node:assert/strict';
import { evictionList, setCacheLimit, dmCacheKey, setFileCacheOwner } from '../js/services/file-cache.js';
import { sealDraftFile, openDraftFile } from '../js/services/dm-draft-files.js';

test('LRU удаляет наименее востребованные файлы до заданного лимита', () => {
  const newest = { used: 3, size: 12 };
  const oldest = { used: 1, size: 4 };
  const middle = { used: 2, size: 8 };
  const rows = [middle, newest, oldest];
  assert.deepEqual(evictionList(rows, 24), []);
  assert.deepEqual(evictionList(rows, 20), [oldest]);
  assert.deepEqual(evictionList(rows, 15), [oldest, middle]);
  for (const limit of [0, 0.6, 21, NaN]) assert.throws(() => setCacheLimit(limit), RangeError);
});

test('приватное вложение привязано к профилю', () => {
  setFileCacheOwner('Alice');
  const first = dmCacheKey('file');
  setFileCacheOwner('bob');
  assert.notEqual(first, dmCacheKey('file'));
  setFileCacheOwner('');
  assert.equal(dmCacheKey('file'), '');
});

test('вложение очереди восстанавливается по частям только для своего сообщения', async () => {
  const file = new File([new Uint8Array(4 * 1024 ** 2), 'end'], 'test.dat');
  const blob = await sealDraftFile(file, 'fixture', 'id:0');
  const opened = await openDraftFile(blob, file, 'fixture', 'id:0');
  assert.equal(opened.size, file.size);
  assert.equal(await opened.slice(-3).text(), 'end');
  await assert.rejects(openDraftFile(blob.slice(0, -1), file, 'fixture', 'id:0'));
  await assert.rejects(openDraftFile(blob, file, 'fixture', 'id:1'));
  await assert.rejects(openDraftFile(blob, file, 'other', 'id:0'));
});
