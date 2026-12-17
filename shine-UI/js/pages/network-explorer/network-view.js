import { t } from '../../i18n/index.js';
import { createTopBar } from '../../components/topbar.js';
import { iconHtml } from '../../components/ui-icon.js';
import { authService, state } from '../../state.js';
import { makeProfileRoute, makeProfileLinksRoute } from '../../services/shine-routes.js';
import { CONNECTIONS_GRAPH_CHANGED } from '../../services/connections-graph-cache.js';
import { createForceGraph } from '../network-legacy/force-graph.js';
import { createExplorerCanvasGraph } from '../network-canvas-v4/graph-renderer.js';
import { openNodeMenu } from '../network-legacy/node-menu.js';
import { createExplorerGraph, keyOf } from './graph-model.js';
import { getExplorerGraph, readExplorerCachedGraphs, clearExplorerGraphCache, explorerCacheScope, explorerGraphSavedAt } from './graph-cache.js';

export const pageMeta = {
  id: 'network-view',
  get title() { return t('screens.network_view.text_001'); },
  shellMode: {
    topFade: true, bottomFade: true, bottomFadeAnchor: 'toolbar',
    fadeProfile: 'edge', contentUnderTopbar: true, scrollContainer: 'locked',
  },
};

const normalizeLogin = (value) => String(value || '').trim();
const PERSONAL_LAYOUT_PREFIX = 'shine-network-explorer-layout-v1:';
const MAX_PERSONAL_LAYOUT_POINTS = 1200;
function hash01(value) {
  let h = 2166136261;
  for (const ch of String(value)) { h ^= ch.charCodeAt(0); h = Math.imul(h, 16777619); }
  return (h >>> 0) / 4294967296;
}

// Своя карта хранится локально и только для владельца аккаунта. Координаты всегда
// относительны к нему самому (его точка — 0,0), поэтому при возвращении к себе
// расстановка не зависит от того, чью сеть пользователь открывал перед этим.
function personalLayoutKey(login) {
  return `${PERSONAL_LAYOUT_PREFIX}${keyOf(login)}`;
}
function readPersonalLayout(login) {
  try {
    const saved = JSON.parse(localStorage.getItem(personalLayoutKey(login)) || '{}');
    if (!saved || typeof saved !== 'object' || !saved.points || typeof saved.points !== 'object') return new Map();
    const points = new Map();
    Object.entries(saved.points).slice(0, MAX_PERSONAL_LAYOUT_POINTS).forEach(([id, point]) => {
      if (Array.isArray(point) && Number.isFinite(point[0]) && Number.isFinite(point[1])) {
        points.set(keyOf(id), { x: point[0], y: point[1] });
      }
    });
    return points;
  } catch {
    return new Map();
  }
}
function writePersonalLayout(login, points) {
  try {
    const stored = {};
    [...points.entries()].slice(0, MAX_PERSONAL_LAYOUT_POINTS).forEach(([id, point]) => {
      if (Number.isFinite(point?.x) && Number.isFinite(point?.y)) stored[keyOf(id)] = [Math.round(point.x), Math.round(point.y)];
    });
    localStorage.setItem(personalLayoutKey(login), JSON.stringify({ points: stored, updatedAt: Date.now() }));
  } catch {
    // В приватном режиме или при переполнении сохранённая до конца сессии карта всё равно работает.
  }
}

// V3/V4 сохраняют исследование при переключении версий внутри вкладки.
// Новый вход через нижнюю кнопку очищает только исследованные данные; личная
// расстановка на стартовой карте остаётся у пользователя.
let retained = null;
let mountedExplorers = 0;
let resetBarrier = Promise.resolve();
export function resetExplorerOnTabEntry() {
  retained = null;
  // Новые загрузки обязаны дождаться очистки, иначе IndexedDB вернёт старую карту.
  resetBarrier = resetBarrier.catch(() => {}).then(() => clearExplorerGraphCache());
}

// При изменении связи вне карты также сбрасываем сохранённые снимки.
if (typeof window !== 'undefined') window.addEventListener(CONNECTIONS_GRAPH_CHANGED, () => {
  if (!mountedExplorers) resetExplorerOnTabEntry();
});

export function render(context = {}) {
  return renderExplorer(context);
}

// Общие для V3 и V4 поиск, кэш, BFS, фильтры и жизненный цикл страницы.
export function renderExplorer({ navigate, route, chrome } = {}, { canvas = false } = {}) {
  const screen = document.createElement('section');
  mountedExplorers += 1;
  screen.className = `network-screen network-explorer${canvas ? ' network-explorer--canvas' : ''}`;
  const stage = document.createElement('div');
  stage.className = 'network-stage';
  const board = document.createElement('div');
  board.className = 'network-board network-board--full fg-stage';
  const toolbar = document.createElement('div');
  toolbar.className = 'fg-filter-bar app-top-tabs';
  toolbar.addEventListener('pointerdown', (event) => event.stopPropagation());
  const status = document.createElement('div');
  status.className = 'network-explorer__status';
  status.setAttribute('role', 'status');
  status.setAttribute('aria-live', 'polite');
  stage.append(board, toolbar, status);
  screen.append(stage);

  const scope = explorerCacheScope(authService, state.session.login);
  if (!retained || retained.scope !== scope) retained = {
    scope, graph: createExplorerGraph(), positions: readPersonalLayout(state.session.login), center: '',
    depth: 3, x2: true, close: false, shining: false, hideFamily: false,
  };
  const session = retained;
  const initialLogin = normalizeLogin(route?.params?.login || session.center || state.session.login);
  let centerLogin = normalizeLogin(session.center || initialLogin);
  session.center = centerLogin;
  let engine = null;
  let disposed = false;
  let loadSeq = 0;
  let drawTimer = 0;
  let cacheWasCleared = false;

  function persistPersonalLayout() {
    if (keyOf(centerLogin) !== keyOf(state.session.login)) return;
    const self = keyOf(state.session.login);
    if (!self || !session.positions.has(self)) return;
    // На личной карте центр всегда фиксирован в начале координат. Сохраняем
    // только в этом состоянии, чтобы переход к чужому человеку не сдвинул карту.
    writePersonalLayout(state.session.login, session.positions);
  }

  function profileRoute(login) {
    if (keyOf(login) === keyOf(state.session.login)) return 'profile-view';
    return makeProfileRoute(login);
  }
  function updateStatus(text = '') {
    if (disposed) return;
    status.textContent = text;
    status.hidden = !text;
  }
  function getSnapshot() {
    return session.graph.snapshot(centerLogin, session);
  }
  function shiftToCenter(login) {
    const pivot = session.positions.get(keyOf(login));
    if (!pivot) return;
    for (const [key, p] of session.positions) {
      session.positions.set(key, { x: p.x - pivot.x, y: p.y - pivot.y });
    }
  }

  // Расставляем только новые узлы. Старые координаты не меняются при загрузке/фильтрах.
  function placeNodes(nodes) {
    const occupied = [...session.positions.values()];
    const byId = new Map(nodes.map((node) => [node.id, node]));
    const adjacency = new Map();
    for (const node of nodes) {
      for (const edge of node.edgeParents || []) {
        const parent = edge.id;
        if (!adjacency.has(node.id)) adjacency.set(node.id, []);
        if (!adjacency.has(parent)) adjacency.set(parent, []);
        adjacency.get(node.id).push(parent);
        adjacency.get(parent).push(node.id);
      }
    }
    const center = keyOf(centerLogin);
    if (!session.positions.has(center)) session.positions.set(center, { x: 0, y: 0 });
    const pending = nodes.filter((node) => !session.positions.has(node.id)).sort((a, b) => a.distance - b.distance);
    // Большие аватары стоят на 30% дальше друг от друга, чем в прежней карте.
    const spacing = 109.2;
    const minNodeGap = 85.8;
    for (const node of pending) {
      const connected = (adjacency.get(node.id) || []).filter((id) => session.positions.has(id));
      const nearest = connected.sort((a, b) => (byId.get(a)?.distance ?? 99) - (byId.get(b)?.distance ?? 99))[0];
      const base = session.positions.get(nearest) || { x: 0, y: 0 };
      let point = null;
      const phase = hash01(node.id) * Math.PI * 2;
      for (let ring = 1; ring <= 35 && !point; ring += 1) {
        const count = Math.max(8, Math.round(6 * ring));
        for (let i = 0; i < count; i += 1) {
          const angle = phase + Math.PI * 2 * i / count;
          const x = base.x + Math.cos(angle) * ring * spacing;
          const y = base.y + Math.sin(angle) * ring * spacing;
          if (occupied.every((p) => Math.hypot(x - p.x, y - p.y) >= minNodeGap)) { point = { x, y }; break; }
        }
      }
      point ||= { x: base.x + 300, y: base.y + 300 };
      session.positions.set(node.id, point);
      occupied.push(point);
    }
  }

  function draw() {
    if (disposed || !centerLogin) return;
    const model = getSnapshot();
    placeNodes(model.nodes);
    model.nodes = model.nodes.map((node) => ({
      ...node, layoutX: session.positions.get(node.id)?.x || 0,
      layoutY: session.positions.get(node.id)?.y || 0, fixedLayout: true,
    }));
    if (engine) engine.setModel(model);
    else engine = (canvas ? createExplorerCanvasGraph : createForceGraph)({
      stage: board, model, explorerMode: true,
      onNodeTap: (node) => { void load(node.login, true); },
      onCenterTap: (node) => nodeMenu(node, false),
      onNodeLongPress: (node, point) => nodeMenu(node, true, point),
      onNodeMoveEnd: (node, point) => savePositions([{ id: node.id, ...point }]),
      onGroupMoveEnd: savePositions,
    });
  }
  function scheduleDraw() {
    if (drawTimer || disposed) return;
    drawTimer = window.setTimeout(() => { drawTimer = 0; draw(); }, 120);
  }
  function savePositions(rows) {
    (rows || []).forEach((row) => {
      const x = Number(row?.x); const y = Number(row?.y);
      if (keyOf(row?.id) && Number.isFinite(x) && Number.isFinite(y)) session.positions.set(keyOf(row.id), { x, y });
    });
    persistPersonalLayout();
  }
  function nodeMenu(node, long = false, point = null) {
    const canvasPoint = canvas ? engine?.nodeScreenPoint?.(node) : null;
    const rect = node?.el?.getBoundingClientRect?.() || canvasPoint?.rect;
    openNodeMenu({
      login: normalizeLogin(node?.login), displayName: String(node?.name || '').trim(),
      relationType: node?.relationType,
      point: point || canvasPoint || (rect ? { x: rect.left + rect.width / 2, y: rect.top, rect } : undefined),
      actions: [
        { label: t(long ? 'screens.network_view.text_006' : 'screens.network_view.text_004'), onClick: () => navigate?.(profileRoute(node?.login)) },
        { label: t(long ? 'screens.network_view.text_007' : 'screens.network_view.text_005'), onClick: () => navigate?.(`chat/${encodeURIComponent(normalizeLogin(node?.login))}`) },
      ],
    });
  }
  function updateUrl(login, push = false) {
    const nextPath = `/${makeProfileLinksRoute(login)}`;
    if (window.location.pathname === nextPath) return;
    if (push) window.history.pushState({}, '', nextPath);
    else window.history.replaceState({}, '', nextPath);
  }
  async function fetchGraph(login, currentSeq, force = false) {
    const key = keyOf(login);
    if (!force && session.graph.isFresh(key)) return true;
    try {
      const graph = await getExplorerGraph(authService, login, { scope, force });
      if (disposed || currentSeq !== loadSeq) return false;
      session.graph.add(graph, login, explorerGraphSavedAt(scope, login) || Date.now());
      scheduleDraw();
      return true;
    } catch (error) {
      if (!disposed && currentSeq === loadSeq) console.warn('[Network V3] Failed to load', login, error);
      return false;
    }
  }
  async function load(nextLogin, push = false) {
    const next = normalizeLogin(nextLogin);
    if (!next || disposed) return;
    const seq = ++loadSeq;
    if (keyOf(next) !== keyOf(centerLogin)) {
      if (session.positions.has(keyOf(next))) shiftToCenter(next);
      else {
        // Поиск неизвестного ранее человека: сдвигаем старую карту от нового центра.
        for (const [id, p] of session.positions)
          session.positions.set(id, { x: p.x - 190, y: p.y });
      }
    }
    centerLogin = next;
    session.center = next;
    updateUrl(next, push);
    draw(); // мгновенно показать уже исследованную карту, ещё до завершения сетевых запросов
    updateStatus(t('screens.network_explorer.loading'));
    const ok = await fetchGraph(next, seq, true);
    if (disposed || seq !== loadSeq) return;
    if (!ok) { updateStatus(t('screens.network_explorer.error')); return; }
    draw();

    const friends = [...(session.graph.getFriends(next) || [])];
    let index = 0;
    let finished = 0;
    let failed = 0;
    const workers = Array.from({ length: Math.min(4, friends.length) }, async () => {
      while (index < friends.length && !disposed && seq === loadSeq) {
        const friend = friends[index++];
        if (!await fetchGraph(friend, seq)) failed += 1;
        finished += 1;
        if (!disposed && seq === loadSeq) updateStatus(t('screens.network_explorer.progress', { value1: finished, value2: friends.length }));
      }
    });
    await Promise.all(workers);
    if (disposed || seq !== loadSeq) return;
    draw();
    updateStatus(failed ? t('screens.network_explorer.partial', { value1: failed }) : '');
  }

  // Верхняя панель содержит только активные фильтры; меню читает то же состояние.
  function syncFilters() {
    toolbar.replaceChildren();
    for (const [key, label] of [
      ['close', 'screens.network_explorer.only_close'],
      ['shining', 'screens.network_explorer.only_shining'],
      ['hideFamily', 'screens.network_explorer.hide_family'],
    ]) {
      if (!session[key]) continue;
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'fg-filter-chip is-active';
      button.textContent = t(label);
      button.setAttribute('aria-pressed', 'true');
      button.addEventListener('click', () => toggleFilter(key));
      toolbar.append(button);
    }
    toolbar.hidden = !session.close && !session.shining && !session.hideFamily;
  }
  function toggleFilter(key) {
    session[key] = !session[key];
    syncFilters();
    draw();
  }
  function toggleHistory() {
    session.depth = session.depth === 3 ? 0 : 3;
    draw();
  }
  function showMe() {
    const login = normalizeLogin(state.session.login);
    if (!login || disposed) return;
    // load() сдвигает координаты при смене центра; для уже выбранного себя
    // тоже возвращаем узел в начало координат, если он был перемещён вручную.
    if (keyOf(login) === keyOf(centerLogin)) shiftToCenter(login);
    void load(login, true);
    engine?.centerCamera?.();
  }
  syncFilters();

  async function resetCache() {
    ++loadSeq;
    cacheWasCleared = true;
    updateStatus(t('screens.network_explorer.clearing'));
    await clearExplorerGraphCache();
    session.graph.clear();
    session.positions.clear();
    if (!disposed) void load(centerLogin);
  }


  function openSearchModal() {
    persistPersonalLayout();
    navigate?.('contacts/network');
  }

  const header = createTopBar({
    title: t('screens.network_view.text_008'), className: 'topbar--root',
    actions: [{
      icon: 'moreVertical', title: t('screens.network_explorer.menu'),
      ariaLabel: t('screens.network_explorer.menu'),
      menu: {
        items: () => [
          { iconHtml: iconHtml('search'), label: t('screens.network_explorer.search'), action: openSearchModal },
          { iconHtml: iconHtml('focus'), label: t('screens.network_explorer.show_me'), disabled: !normalizeLogin(state.session.login), action: showMe },
          { divider: true },
          { label: t('screens.network_explorer.only_close'), checked: session.close, action: () => toggleFilter('close') },
          { label: t('screens.network_explorer.only_shining'), checked: session.shining, action: () => toggleFilter('shining') },
          { label: t('screens.network_explorer.hide_family'), checked: Boolean(session.hideFamily), action: () => toggleFilter('hideFamily') },
          { label: t('screens.network_explorer.show_history'), checked: session.depth === 3, action: toggleHistory },
          { divider: true },
          { iconHtml: iconHtml('trash'), label: t('screens.network_explorer.clear_cache'), action: () => void resetCache() },
        ],
      },
    }],
  });
  chrome?.setTopbar(header);
  const onGraphChanged = () => { void resetCache(); };
  window.addEventListener(CONNECTIONS_GRAPH_CHANGED, onGraphChanged);
  const refreshTimer = window.setInterval(() => {
    if (!disposed && !document.hidden && centerLogin)
      void load(centerLogin);
  }, 5 * 60 * 1000);
  screen.cleanup = () => {
    if (disposed) return;
    disposed = true;
    mountedExplorers -= 1;
    persistPersonalLayout();
    ++loadSeq;
    if (drawTimer) window.clearTimeout(drawTimer);
    window.clearInterval(refreshTimer);
    window.removeEventListener(CONNECTIONS_GRAPH_CHANGED, onGraphChanged);
    engine?.destroy(); engine = null;
    // TopBar lifetime owned by AppShell, not this screen.
  };
  // Кэш графов восстанавливаем только после завершения возможного сброса вкладки.
  // Фотографии и кэш изображений сброс не затрагивает.
  void resetBarrier.then(async () => {
    if (disposed || session !== retained) return;
    const entries = await readExplorerCachedGraphs(scope);
    if (disposed || cacheWasCleared || session !== retained) return;
    entries.forEach((entry) => {
      const login = entry?.graph?.login || entry?.key?.slice(scope.length + 1);
      if (login && !session.graph.isFresh(login)) session.graph.add(entry.graph, login, entry.savedAt);
    });
    scheduleDraw();
    if (initialLogin) void load(initialLogin);
    else window.setTimeout(() => { if (!disposed) openSearchModal(); }, 0);
  }).catch((error) => {
    if (!disposed) { console.warn('[Network explorer] Cache reset/read failed', error); if (initialLogin) void load(initialLogin); }
  });
  return screen;
}
