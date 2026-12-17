import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { buildAttachmentBlock, parseMessageAttachments } from '../js/services/attachment-format.js';
import { preparePublicFile, PIECES_THRESHOLD, verifyPublicAttachment } from '../js/services/file-preparation-service.js';
import { sendSignedFile } from '../js/services/turbo-upload-service.js';
import { verifyAns104DataItem } from '../js/services/ans104-data-item.js';
import { uploadDraftFiles } from '../js/components/channel-attachment-manager.js';

const file = new File(['abc'], 'file;1.bin');
const sha256 = createHash('sha256').update('abc').digest('hex');
const ar = 'A'.repeat(43);
const pr = (await preparePublicFile(file)).pr;
const ref = { v: 3, name: file.name, size: 3, ar, sha256, pr };

test('v3 accepts SHA, PR or both and verifies all declared digests', async () => {
  for (const item of [ref, { ...ref, pr: '' }, { ...ref, sha256: '' }]) {
    const marker = buildAttachmentBlock(item);
    assert.match(marker, /^<S:att;v=3;nm=file%3B1.bin;sz=3;/);
    if (item.sha256) assert.ok(marker.includes('sha256=' + Buffer.from(sha256,'hex').toString('base64url')));
    const [parsed] = parseMessageAttachments(marker).attachments;
    assert.equal(parsed.pr, item.pr);
    assert.equal(parsed.sha256, item.sha256);
    assert.equal(await verifyPublicAttachment(file, parsed), true);
    assert.equal(await verifyPublicAttachment(new Blob(['abd']), parsed), false);
    assert.equal(await verifyPublicAttachment(new Blob(['abcd']), parsed), false);
  }
  assert.equal(await verifyPublicAttachment(file, { ...ref, sha256: '0'.repeat(64) }), false);
  assert.equal(await verifyPublicAttachment(file, { ...ref, pr: '1'.repeat(32) }), false);
});
test('v3 rejects missing, duplicate and noncanonical hashes', () => {
  for (const fields of ['', ';sha256=', ';pr=bad', ';pr=' + 'A'.repeat(42)+'B',
    ';sha256='+ar+';sha256='+ar, ';pr='+ar+';sha256=bad', ';foo=x;sha256='+ar]) {
    assert.equal(parseMessageAttachments('<S:att;v=3;nm=test;sz=3;ar='+ar+fields+'>').attachments.length, 0);
  }
});
test('10 MiB is the last SHA-only size for new text attachments', async () => {
  assert.equal(PIECES_THRESHOLD, 10485760);
  for (const size of [10485760, 10485761]) {
    const prepared = await preparePublicFile(new Blob([new Uint8Array(size)]), { includeRoot: size > PIECES_THRESHOLD });
    assert.equal(!!prepared.pr, size === 10485761);
  }
});
test('upload draft: cancellation retains accepted items, next submit skips them', async () => {
  const local = { localFile: file, name: file.name, size: 3, sha256, prepared: { pr } };
  const items = [local, local];
  let calls = 0, accepted = 0;
  const open = async () => ++calls === 2 ? null : ref;
  const run = () => uploadDraftFiles(items, {}, () => accepted++, open);
  assert.equal(await run(), false);
  assert.equal(accepted, 1);
  assert.equal(items[0].ar, ar);
  assert.equal(items[1].localFile, file);
  assert.equal(await run(), true);
  assert.equal(calls, 3);
  assert.equal(accepted, 2);
  await assert.rejects(uploadDraftFiles([local], {}, () => assert.fail(), async () => ({ ...ref, size: 1 })));
});
test('Turbo signs the actual file locally and rejects a different returned ID', async () => {
  const pair = await crypto.subtle.generateKey('Ed25519', true, ['sign','verify']);
  const jwk = await crypto.subtle.exportKey('jwk', pair.privateKey);
  const keypair = { secretKey: new Uint8Array(Buffer.from(jwk.d,'base64url')),
    publicKey: { toBytes: () => new Uint8Array(Buffer.from(jwk.x,'base64url')) } };
  const turbo = { async uploadSignedDataItem(opts) {
    const bytes = new Uint8Array(await new Response(opts.dataItemStreamFactory()).arrayBuffer());
    assert.equal(bytes.length, opts.dataItemSizeFactory());
    const parsed = await verifyAns104DataItem(bytes);
    assert.ok(parsed.signatureValid);
    assert.equal(new TextDecoder().decode(parsed.data), 'abc');
    return { id: Buffer.from(parsed.dataItemIdBytes).toString('base64url') };
  } };
  const send = () => sendSignedFile({ turbo, keypair }, file, [{ name:'App-Name', value:'SHiNE' }]);
  assert.equal((await send()).id.length, 43);
  turbo.uploadSignedDataItem = async () => ({ id: ar });
  await assert.rejects(send(), /another DataItem ID/);
});
