import test from 'node:test';
import assert from 'node:assert/strict';
import { encodePublicPiecesRoot, validatePublicPiecesRoot } from '../js/services/public-pieces-root.js';
import { preparePublicFile } from '../js/services/file-preparation-service.js';
import { buildAttachmentBlock, parseMessageAttachments, normalizeAttachment } from '../js/services/attachment-format.js';
import { computeTorrentV2PieceRoot } from '../js/services/torrent-v2-service.js';

test('Base58-кодирование публичного PR: 32 байта, в том числе ведущие нули', () => {
  const vectors = [
    [0, '1'.repeat(32)],
    [1, '4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi'],
    [255, 'JEKNVnkbo3jma5nREBBJCDoXFVeKkD56V3xKrvRmWxFG'],
  ];
  for (const [value, expected] of vectors) {
    assert.equal(encodePublicPiecesRoot(new Uint8Array(32).fill(value)), expected);
    assert.equal(validatePublicPiecesRoot(expected), true);
  }
  assert.throws(() => encodePublicPiecesRoot(new Uint8Array(31)));
});

test('не принимает старый Base64URL, некорректные символы, длину и ненормализованные значения', () => {
  for (const invalid of [
    '', 'A'.repeat(42) + '_', 'A'.repeat(42) + '-', 'A'.repeat(43) + '=',
    '0'.repeat(44), 'O'.repeat(44), 'I'.repeat(44), 'l'.repeat(44),
    'A'.repeat(31), 'A'.repeat(45), '1'.repeat(33), ` ${'1'.repeat(32)}`,
  ]) {
    assert.equal(validatePublicPiecesRoot(invalid), false, invalid);
  }
});

test('подготовка публичного файла создаёт BitTorrent v2 PR именно в Base58', async () => {
  const bytes = Uint8Array.from([10, 20, 30, 40, 50, 60, 70]);
  const file = new File([bytes], 'photo.png', { type: 'image/png' });
  const prepared = await preparePublicFile(file);
  const expectedMerkleRoot = await computeTorrentV2PieceRoot(bytes);
  assert.equal(prepared.pr, encodePublicPiecesRoot(expectedMerkleRoot));
  assert.equal(validatePublicPiecesRoot(prepared.pr), true);
  assert.equal(prepared.mm, 'image/png');
  assert.equal(prepared.size, bytes.length);
});

test('публичный S:att сохраняет PR в Base58 без перекодирования, включая Arweave', () => {
  for (const value of [0, 1, 255]) {
    const pr = encodePublicPiecesRoot(new Uint8Array(32).fill(value));
    const attachment = { name: 'photo.jpg', size: 100, pr, mm: 'image/jpeg', ar: 'A'.repeat(43) };
    const encoded = buildAttachmentBlock(attachment);
    assert.match(encoded, new RegExp(`;pr=${pr};mm=image/jpeg;ar=A{43}>`));
    const decoded = parseMessageAttachments(`${encoded}\nТекст`);
    assert.equal(decoded.attachments.length, 1);
    assert.equal(decoded.attachments[0].pr, pr);
    assert.equal(decoded.text, 'Текст');
    assert.equal(normalizeAttachment({ ...attachment, ar: 'A'.repeat(43) }).ar, 'A'.repeat(43));
  }
  const legacyEncoded = `<S:att;v=1;nm=photo.jpg;sz=100;pr=${'A'.repeat(42)}_>`;
  assert.equal(parseMessageAttachments(legacyEncoded).attachments.length, 0);
});
