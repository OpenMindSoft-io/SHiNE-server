import test from 'node:test';
import assert from 'node:assert/strict';
import { bytesToBase58, bytesToBase64Url, sha256Bytes, utf8Bytes } from '../js/services/crypto-utils.js';
import { decryptDmFileToBlob, isDmFileExpired, DM_FILE_RETENTION_MS } from '../js/services/dm-file-service.js';

for (const [version, scheme, label] of [
  [0.9, 'SHINE-DM-AES-256-GCM', 'SHINE-DM-FILE'],
  [3, 'SHINE-DM-R2-AES-256-GCM', 'SHINE-DM-FILE-V2'],
]) {
  test(`DM ${version} читает зашифрованные манифест и часть с соответствующим AAD`, async t => {
    globalThis.window = { location: { href: "https://example.org/" } };
    t.after(() => { delete globalThis.window; });
    const key = crypto.getRandomValues(new Uint8Array(32));
    const aes = await crypto.subtle.importKey('raw', key, 'AES-GCM', false, ['encrypt']);
    const prefix = new Uint8Array([1, 2, 3, 4]);
    const objects = new Map();
    const store = async (domain, data) => {
      const iv = new Uint8Array(12);
      iv.set(prefix);
      if (domain === 'root') iv.fill(255, 4);
      const additionalData = utf8Bytes(`${label}:AQIDBA:${domain}:0`);
      const bytes = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv, additionalData }, aes, data));
      const id = bytesToBase58(await sha256Bytes(bytes));
      objects.set(id, bytes);
      return id;
    };
    const part = await store('chunk', utf8Bytes('hello'));
    const chunkSize = version === 3 ? 8388608 : 67108864;
    const id = await store('root', utf8Bytes(JSON.stringify({
      v: version, scheme, chunkSize, fileSize: 5, chunkCount: 1,
      chunks: [{ i: 0, id: part, ps: 5, es: 21 }],
    })));
    t.mock.method(globalThis, 'fetch', async url => new Response(objects.get(String(url).split('/').pop())));
    const file = { id, version, url: 'https://dm-files.example.org/' + id,
      size: 5, chunkSize, chunkCount: 1, keyB64Url: bytesToBase64Url(key), ivPrefixB64Url: 'AQIDBA' };
    assert.equal(await (await decryptDmFileToBlob(file)).text(), 'hello');
    assert.ok(isDmFileExpired(file, Date.now() - DM_FILE_RETENTION_MS));
    await assert.rejects(decryptDmFileToBlob({ ...file, version: version === 3 ? 0.9 : 3 }));
  });
}
