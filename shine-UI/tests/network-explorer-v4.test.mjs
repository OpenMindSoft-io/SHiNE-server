import test from 'node:test';
import assert from 'node:assert/strict';
import { createExplorerGraph } from '../js/pages/network-explorer/graph-model.js';
import { PALETTES, edgeGradient, edgeCoreGradient, geometryFor } from '../js/pages/network-canvas-v4/graph-style.js';
import { readFileSync } from 'node:fs';

const capture = () => {
  const stops = [];
  return { stops, ctx: { createLinearGradient(x1, y1, x2, y2) {
    assert.deepEqual([x1, y1, x2, y2], [10, 20, 100, 200]);
    return { addColorStop(offset, value) { stops.push([offset, value]); } };
  } } };
};
const geo = { x1: 10, y1: 20, x2: 100, y2: 200 };

test('V4: двусторонняя связь сохраняет разные цвета у начала и конца', () => {
  const { ctx, stops } = capture();
  edgeGradient(ctx, geo, { relationType: 'friend', reverseRelationType: 'close_friend', mutual: true }, PALETTES.dark);
  assert.deepEqual(stops, [[0, 'rgba(120,179,255,0.98)'], [1, 'rgba(255,209,102,0.98)']]);
});

test('V4: односторонняя связь затухает в направлении адресата', () => {
  const { ctx, stops } = capture();
  edgeGradient(ctx, geo, { relationType: 'friend', mutual: false }, PALETTES.dark);
  assert.deepEqual(stops, [[0, 'rgba(120,179,255,0.98)'], [1, 'rgba(120,179,255,0.035)']]);
});

test('V4: края рёбер касаются сферы, маленькая сфера имеет половину радиуса', () => {
  const origin = { x: 0, y: 0 };
  const parent = { id: 'a', x: 0, y: 0, visualSmall: false };
  const child = { id: 'b', x: 100, y: 0, visualSmall: true };
  const g = geometryFor(parent, child, 1, origin, origin);
  assert.equal(g.x1, 21.75);
  assert.equal(g.x2, 100 - 10.875);
  const doubled = geometryFor(parent, child, 2, origin, origin);
  assert.equal(doubled.x1, 43.5);
  assert.equal(doubled.x2, 200 - 21.75);
});

test('V4: данные V3 с обратным отношением поступают в визуальную модель без потерь', () => {
  const graph = createExplorerGraph();
  graph.add({ login: 'alice', outFriends: ['bob'], allUsers: [{ login: 'bob', shine: true }] });
  graph.add({ login: 'bob', outCloseFriends: ['alice'], allUsers: [{ login: 'alice', shine: true }] });
  const model = graph.snapshot('alice', { depth: 1 });
  const link = model.nodes.find((n) => n.id === 'bob').edgeParents[0];
  assert.equal(link.relationType, 'friend');
  assert.equal(link.reverseRelationType, 'close_friend');
  assert.ok(model.nodes.every((n) => n.shining));
});

test('V4: статичная Canvas-архитектура не запускает постоянную анимацию', () => {
  const js = readFileSync(new URL('../js/pages/network-canvas-v4/graph-renderer.js', import.meta.url), 'utf8');
  assert.match(js, /requestAnimationFrame\(\(\) =>/);
  assert.doesNotMatch(js, /setInterval\(/);
  assert.match(js, /MAX_SPRITES_PER_FRAME/);
  assert.match(js, /for \(const node of nodes\)/);
  assert.match(js, /const shining = Boolean\(node\.shining && parent\.shining\)/);
});

test('V4: стеклянная кромка восстановлена, фото сверху, цветных колец нет', () => {
  const js = readFileSync(new URL('../js/pages/network-canvas-v4/graph-renderer.js', import.meta.url), 'utf8');
  assert.match(js, /glass_overlay_faithful\.png/);
  assert.match(js, /const GLASS_SCALE = 1\.19/);
  assert.match(js, /if \(glassReady && glass\?\.naturalWidth\)/);
  assert.match(js, /g\.drawImage\(glass, 0, 0, side, side\);/);
  assert.match(js, /g\.drawImage\(img,/);
  assert.ok(js.indexOf('g.drawImage(glass, 0, 0, side, side);') < js.indexOf('g.drawImage(img,'),
    'непрозрачная фотография должна рисоваться после стекла');
  assert.doesNotMatch(js, /const ring = node\.shining/);
  assert.match(js, /if \(!node\.shining\) continue;/);
});

test('V4: неон V3 — размытый flare и tube плюс чёткое светлое ядро', () => {
  const js = readFileSync(new URL('../js/pages/network-canvas-v4/graph-renderer.js', import.meta.url), 'utf8');
  assert.match(js, /drawStroke\(flareCtx, path, 16 \* zoom/);
  assert.match(js, /drawStroke\(tubeCtx, path, 6 \* zoom/);
  assert.match(js, /blur\(\$\{\(6 \* zoom\)/);
  assert.match(js, /blur\(\$\{\(2 \* zoom\)/);
  assert.match(js, /globalCompositeOperation = 'screen'/);
  assert.match(js, /edgeCoreGradient\(ectx, geo, ref, palette\)/);
  assert.doesNotMatch(js, /shadowBlur/);
});

test('V4: светлая сердцевина сохраняет разные цвета и затухание', () => {
  const { ctx, stops } = capture();
  edgeCoreGradient(ctx, geo, { relationType: 'friend', reverseRelationType: 'close_friend', mutual: false }, PALETTES.dark);
  assert.equal(stops.length, 2);
  assert.ok(stops[0][1].startsWith('rgba(206,228,255,'), 'светлое голубое начало');
  assert.ok(stops[1][1].startsWith('rgba(255,238,200,'), 'светло-золотое окончание');
  assert.ok(stops[1][1].endsWith(',0.035)'), 'затухание односторонней связи');
});

test('V4: подписи используют плашки V2, а не контур вокруг букв', () => {
  const js = readFileSync(new URL('../js/pages/network-canvas-v4/graph-renderer.js', import.meta.url), 'utf8');
  assert.match(js, /ctx\.roundRect\(x0, y0, w, h, h \/ 2\)/);
  assert.match(js, /words\[1\]\[0\]/);
  assert.match(js, /if \(collides\(bounds\)\)/);
  assert.doesNotMatch(js, /ctx\.strokeText\(/);
});

test('V3/V4: вход через нижнюю кнопку очищает исследование, но сохраняет личную раскладку; переключатель версий не очищает', () => {
  const toolbar = readFileSync(new URL('../js/components/toolbar.js', import.meta.url), 'utf8');
  const switcher = readFileSync(new URL('../js/pages/network-version-switcher.js', import.meta.url), 'utf8');
  const view = readFileSync(new URL('../js/pages/network-explorer/network-view.js', import.meta.url), 'utf8');
  assert.match(toolbar, /dispatchEvent\(new Event\('shine:network-tab-enter'\)\)/);
  assert.match(switcher, /addEventListener\('shine:network-tab-enter', explorerNetworkView\.resetExplorerOnTabEntry\)/);
  assert.match(view, /export function resetExplorerOnTabEntry\(\)/);
  assert.match(view, /retained = null;/);
  assert.match(view, /PERSONAL_LAYOUT_PREFIX = 'shine-network-explorer-layout-v1:'/);
  assert.match(view, /positions: readPersonalLayout\(state\.session\.login\)/);
  assert.match(view, /function persistPersonalLayout\(\)/);
  assert.match(view, /writePersonalLayout\(state\.session\.login, session\.positions\)/);
  assert.match(view, /resetBarrier = resetBarrier\.catch\(\(\) => \{\}\)\.then\(\(\) => clearExplorerGraphCache\(\)\)/);
  assert.match(view, /void resetBarrier\.then\(async \(\) =>/);
  assert.doesNotMatch(switcher, /select\.addEventListener\('change',[\s\S]*resetExplorerOnTabEntry/);
});

test('V4: основные аватары компактнее на 25%, а размещение новых крупных узлов разрежено на 30%', () => {
  const style = readFileSync(new URL('../js/pages/network-canvas-v4/graph-style.js', import.meta.url), 'utf8');
  const view = readFileSync(new URL('../js/pages/network-explorer/network-view.js', import.meta.url), 'utf8');
  assert.match(style, /export const ORB_DIAMETER = 43\.5;/);
  assert.match(view, /const spacing = 109\.2;/);
  assert.match(view, /const minNodeGap = 85\.8;/);
});

test('V4 Canvas открывается по умолчанию, но ранее выбранная версия сохраняется', () => {
  const switcher = readFileSync(new URL('../js/pages/network-version-switcher.js', import.meta.url), 'utf8');
  assert.match(switcher, /const DEFAULT_MODE = 'explorer-canvas';/);
  assert.match(switcher, /if \(!isDeveloperToolsEnabled\(\)\) return DEFAULT_MODE;/);
  assert.match(switcher, /if \(isDeveloperToolsEnabled\(\)\) attachSwitcher\(\);/);
  assert.match(switcher, /MODES\.has\(saved\) \? saved : DEFAULT_MODE/);
});

test('Настройка тестовых функций находится у разработчика и по умолчанию выключена', () => {
  const developer = readFileSync(new URL('../js/pages/developer-settings-view.js', import.meta.url), 'utf8');
  const advanced = readFileSync(new URL('../js/pages/advanced-settings-view.js', import.meta.url), 'utf8');
  assert.match(developer, /isDeveloperToolsEnabled\(\)/);
  assert.match(developer, /setDeveloperToolsEnabled\(input\.checked\)/);
  assert.match(developer, /developer-show-test-functions/);
  assert.match(developer, /text_024/);
  assert.doesNotMatch(advanced, /advanced-developer-tools/);
});

test('V3/V4: defaults, dynamic menu, active-only chips and self-centering contract', () => {
  const view = readFileSync(new URL('../js/pages/network-explorer/network-view.js', import.meta.url), 'utf8');
  const dropdown = readFileSync(new URL('../js/components/dropdown-menu.js', import.meta.url), 'utf8');
  const renderer = readFileSync(new URL('../js/pages/network-canvas-v4/graph-renderer.js', import.meta.url), 'utf8');
  assert.match(view, /depth: 3, x2: true, close: false, shining: false/);
  assert.doesNotMatch(view, /x2Chip|depthChip|session\.compact|session\.x2\s*=/);
  assert.match(view, /session\.depth = session\.depth === 3 \? 0 : 3/);
  assert.match(view, /toolbar\.replaceChildren\(\)/);
  assert.match(view, /if \(!session\[key\]\) continue/);
  assert.match(view, /toolbar\.hidden = !session\.close && !session\.shining/);
  assert.match(view, /items: \(\) => \[/);
  assert.match(view, /checked: session\.close, action: \(\) => toggleFilter\('close'\)/);
  assert.match(view, /checked: session\.shining, action: \(\) => toggleFilter\('shining'\)/);
  assert.match(view, /checked: session\.depth === 3, action: toggleHistory/);
  assert.match(view, /function showMe\(\)[\s\S]*?void load\(login, true\);\s*engine\?\.centerCamera\?\.\(\)/);
  assert.match(dropdown, /'menuitemcheckbox'/);
  assert.match(dropdown, /setAttribute\('aria-checked', String\(item\.checked\)\)/);
  assert.match(renderer, /centerCamera: \(\) => \{[\s\S]*?camX = -\(node\?\.x \|\| 0\) \* zoom/);
});
