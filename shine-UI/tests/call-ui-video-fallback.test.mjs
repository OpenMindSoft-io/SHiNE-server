import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';

const read = (relative) => fs.readFileSync(new URL(relative, import.meta.url), 'utf8');

test('входящий звонок использует зелёную и красную кнопки с иконками трубки', () => {
  const ui = read('../js/services/call-ui-service.js');
  const css = read('../styles/components/call-ui.css');
  assert.match(ui, /setButtonIcon\(acceptBtn, 'answer', t\('remaining\.call_ui\.answer'\)\)/);
  assert.match(ui, /setButtonIcon\(declineBtn, 'hangup', t\('remaining\.call_ui\.decline'\)\)/);
  assert.match(css, /\.call-call-action-btn--accept\s*\{\s*background: var\(--success\)/);
  assert.match(css, /\.call-call-action-btn--decline\s*\{\s*background: var\(--danger\)/);
});

test('выключение камеры не передаёт чёрную видеозаглушку собеседнику', () => {
  const service = read('../js/services/call-service.js');
  const disabledSlot = service.slice(service.indexOf('  } else {\n    if (hadSlotBefore)'), service.indexOf('    await disableCameraTrack(call);'));
  assert.match(disabledSlot, /videoTransceiver\.sender\.replaceTrack\(null\)/);
  assert.doesNotMatch(disabledSlot, /ensureBlackVideoTrack\(call\)/);
});
