import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { voiceReleaseAction } from '../js/components/dm-voice-recorder.js';

const file = (path) => readFileSync(new URL(path, import.meta.url), 'utf8').replace(/\r\n/g, '\n');
const recorder = file('../js/components/dm-voice-recorder.js');
const css = file('../styles/features/dm-voice.css');

function body(name) {
  const start = recorder.indexOf(`function ${name}(`);
  assert.notEqual(start, -1, name);
  return recorder.slice(start, recorder.indexOf('\n  }\n', start));
}

test('отпустили микрофон: на месте — отправка, на полпути к отмене — запись идёт дальше, короткий тап — подсказка', () => {
  assert.equal(voiceReleaseAction({ heldMs: 1500, dragPx: 0 }), 'send');
  assert.equal(voiceReleaseAction({ heldMs: 1500, dragPx: 12 }), 'send', 'дрожание пальца не мешает отправить');
  assert.equal(voiceReleaseAction({ heldMs: 1500, dragPx: -40 }), 'send', 'вправо отмены нет');
  assert.equal(voiceReleaseAction({ heldMs: 1500, dragPx: 60 }), 'lock', 'передумал отменять: запись не теряем и не отправляем сами');
  assert.equal(voiceReleaseAction({ heldMs: 150, dragPx: 60 }), 'tip');
});

test('прослушивание: звук останавливается при отправке, удалении и продолжении, память освобождается', () => {
  for (const name of ['finish', 'discardRecording', 'resumeRecording']) assert.match(body(name), /stopPreview\(\);/, name);
  assert.match(body('stopPreview'), /audio\.pause\(\);\n\s*URL\.revokeObjectURL\(audio\.src\);/);
  // Запись на паузе, а не закончена: её можно продолжить, а буфер браузера просим отдать до прослушивания.
  assert.match(body('pauseRecording'), /recorder\.pause\(\);[\s\S]*requestData\(\)/);
  assert.doesNotMatch(body('loadPreview'), /recorder\.stop\(/);
});

test('прослушивание ждёт последний кусок записи, а сбой возвращает кнопку к «Play»', () => {
  const pause = body('pauseRecording');
  assert.ok(pause.indexOf("addEventListener('dataavailable', resolve") < pause.indexOf('requestData()'), 'ждать начинаем до запроса');
  const toggle = body('togglePreview');
  assert.ok(toggle.indexOf('await current?.flushed') < toggle.indexOf('loadPreview()'));
  assert.match(toggle, /if \(rec !== current \|\| state !== 'paused'\) return;/, 'пока ждали, запись могли отправить или удалить');
  assert.match(body('failPreview'), /stopPreview\(\);\s*paintPreview\(\);\s*onError\(/);
});

test('микрофон едет за пальцем без задержки, а на место возвращается пружиной', () => {
  assert.match(body('dragButton'), /button\.style\.translate = `\$\{-dragPx\}px 0`/);
  const dragged = css.slice(css.indexOf('.dm-send-btn.is-dragged {'));
  assert.doesNotMatch(dragged.slice(0, dragged.indexOf('}')), /translate/, 'у перетаскиваемой кнопки нет перехода для translate');
  assert.match(css, /transition: transform 200ms [^;]*, translate \d+ms cubic-bezier\([\d.]+, 1\.\d+/);
});
