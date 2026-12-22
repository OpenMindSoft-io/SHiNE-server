import test from 'node:test';
import assert from 'node:assert/strict';
import { buildDmFileTechBlock, parseDmTechBlocks } from '../js/services/dm-tech-blocks.js';
import { encodeWaveform } from '../js/components/dm-voice-waveform.js';

const wf = encodeWaveform(Array.from({ length: 64 }, (_, i) => i % 32));
const voice = {
  version: 3,
  id: 'Root58Id',
  keyB64Url: 'KEYb64',
  ivPrefixB64Url: 'IVPx',
  name: 'voice.webm',
  mime: 'audio/webm',
  size: 100,
  encryptedSize: 120,
  chunkSize: 64,
  chunkCount: 1,
  kind: 'voice',
  durationMs: 4200,
  uploadedAtMs: 1_700_000_000_000,
};

const attachmentOf = (text) => parseDmTechBlocks(text).fileAttachments[0];

test('голосовое с волной: поле wf уходит в блок и возвращается при разборе', () => {
  const block = buildDmFileTechBlock({ ...voice, waveform: wf });
  assert.ok(block.includes(`;wf=${wf}`));
  const parsed = attachmentOf(`${block}🎤`);
  assert.equal(parsed.kind, 'voice');
  assert.equal(parsed.durationMs, 4200);
  assert.equal(parsed.waveform, wf);
});

test('пересылка сохраняет волну: блок после разбора собирается тем же', () => {
  const block = buildDmFileTechBlock({ ...voice, waveform: wf });
  assert.equal(buildDmFileTechBlock(attachmentOf(block)), block);
});

test('без волны, с мусором и у обычного файла поле wf не пишется', () => {
  assert.ok(!buildDmFileTechBlock(voice).includes(';wf='));
  assert.ok(!buildDmFileTechBlock({ ...voice, waveform: 'bad$wf' }).includes(';wf='));
  assert.ok(!buildDmFileTechBlock({ ...voice, kind: 'file', waveform: wf }).includes(';wf='));
  assert.equal(attachmentOf(buildDmFileTechBlock(voice)).waveform, '');
});

test('чужой мусор в wf не попадает в вложение, остальное читается', () => {
  const block = buildDmFileTechBlock(voice).replace('>', ';wf=%3Cscript%3E>');
  const parsed = attachmentOf(block);
  assert.equal(parsed.kind, 'voice');
  assert.equal(parsed.waveform, '');
});

test('старый блок голосового v2 без wf читается как раньше', () => {
  const old = '<S:file;v=2;id=ROOT;url=https%3A%2F%2Fx;key=K;ivp=P;name=v.webm;mime=audio%2Fwebm;size=1;encsize=2;chunk=3;chunks=1;th=T;pr=R;kind=voice;dur=1500>';
  const parsed = attachmentOf(old);
  assert.equal(parsed.kind, 'voice');
  assert.equal(parsed.durationMs, 1500);
  assert.equal(parsed.waveform, '');
});

test('вложения 0.9 и старые V3 сохраняют версию и параметры без URL', () => {
  for (const version of [0.9, 3]) {
    for (const kind of ['file', 'voice']) {
      const block = buildDmFileTechBlock({ ...voice, version, kind });
      assert.ok(block.startsWith(`<S:file;v=${version};`));
      assert.ok(!block.includes(';url='));
      const result = attachmentOf(block);
      assert.equal(result.version, version);
      assert.equal(result.kind, kind);
      assert.equal(result.uploadedAtMs, voice.uploadedAtMs);
      assert.equal(result.ivPrefixB64Url, voice.ivPrefixB64Url);
    }
  }
});
