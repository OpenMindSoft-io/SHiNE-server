import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';
import { resolvePublicFileUrl } from '../js/services/public-file-service.js';
import { buildAvatarReference, parseAvatarReference } from '../js/services/avatar-reference.js';
import { encodePublicPiecesRoot } from '../js/services/public-pieces-root.js';
import { preparePublicFile } from '../js/services/file-preparation-service.js';

const ui = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const source = (path) => readFileSync(resolve(ui, path), 'utf8');
const pr = encodePublicPiecesRoot(new Uint8Array(32).fill(255));

test('avatar v2: PR Base58 exactly as public attachment; Arweave TX ID unchanged', () => {
  assert.throws(()=>buildAvatarReference({pr,size:1000}));
  assert.equal(parseAvatarReference(`<S:ava;v=2;sz=1000;pr=${pr}>`).ok,false);
  const ar = 'A'.repeat(43);
  const withAr = buildAvatarReference({ pr, size: 1000, ar });
  assert.equal(parseAvatarReference(withAr).ar, ar);
  assert.equal(parseAvatarReference(withAr).source, 'arweave');
  for (const legacy of [`<S:ava;v=1;sz=1000;sha256=${'a'.repeat(64)}>`, 'AR:' + ar]) {
    assert.equal(parseAvatarReference(legacy).ok, false);
  }
  assert.throws(() => buildAvatarReference({ pr: pr.toLowerCase(), size: 1000 }));

});

test('Avatar PR computed on the same exact bytes as public attachments', async () => {
  const file = new File([Uint8Array.of(1, 2, 3, 4, 5)], 'avatar.webp', { type: 'image/webp' });
  const prepared = await preparePublicFile(file);
  assert.equal(prepared.pr, (await preparePublicFile(file)).pr);
  assert.equal(await resolvePublicFileUrl({pr:prepared.pr}), '');
});

test('avatar upload uses Turbo and never calls R2 prepare',()=>{
  const service=source('js/services/public-file-service.js');
  assert.match(service,/uploadFileWithTurbo/);
  assert.doesNotMatch(service,/files.shineup.me|api.files.prepare/);
});
