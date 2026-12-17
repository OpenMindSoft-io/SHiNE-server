import test from 'node:test';
import assert from 'node:assert/strict';
import { resolveShineTextLink, tokenizeShineMessageLinks } from '../js/services/shine-message-links.js';
import { makeSolanaExplorerTxUrl, setSolanaCluster } from '../js/services/solana-rpc-gateway.js';

function links(text, viewMode = 'thread') {
  return tokenizeShineMessageLinks(text, { viewMode }).filter((item) => item.type !== 'text');
}

test('обычная ссылка на публикацию сохраняет режим просмотра', () => {
  const source = 'SHiNE/aidar/news/34';
  assert.equal(resolveShineTextLink(source).route, 'SHiNE/aidar/news/34');
  assert.equal(resolveShineTextLink(source, { viewMode: 'feed' }).route, 'SHiNE/aidar/news/s/34');
  assert.equal(resolveShineTextLink('/' + source, { viewMode: 'feed' }).href, '/SHiNE/aidar/news/s/34');
});

test('явная /s/34 всегда открывает ленту', () => {
  for (const viewMode of ['thread', 'feed']) {
    assert.equal(resolveShineTextLink('SHiNE/aidar/news/s/34', { viewMode }).route, 'SHiNE/aidar/news/s/34');
  }
});

test('канал и профиль не меняются в ленте', () => {
  assert.equal(resolveShineTextLink('SHiNE/aidar/news', { viewMode: 'feed' }).route, 'SHiNE/aidar/news');
  assert.equal(resolveShineTextLink('SHiNE/aidar', { viewMode: 'feed' }).route, 'SHiNE/aidar');
  assert.equal(resolveShineTextLink('SHiNE/aidar@home/news/34', { viewMode: 'feed' }).route, 'SHiNE/feed/aidar@home/news/34');
});

test('несколько ссылок в тексте с пунктуацией сохраняют текст', () => {
  const message = 'Смотри (SHiNE/aidar/news/34), потом SHiNE/aidar/news/s/6!';
  const tokens = tokenizeShineMessageLinks(message, { viewMode: 'feed' });
  assert.equal(tokens.map((t) => t.value).join(''), message);
  assert.deepEqual(tokens.filter((t) => t.type === 'internal').map((t) => t.route), [
    'SHiNE/aidar/news/s/34', 'SHiNE/aidar/news/s/6',
  ]);
});

test('внешние ссылки открываются отдельно и не преобразуются во внутренние', () => {
  const items = links('https://example.org/SHiNE/aidar/news/34 и www.example.com/path?q=1');
  assert.equal(items.length, 2);
  assert.equal(items[0].type, 'external');
  assert.equal(items[0].href, 'https://example.org/SHiNE/aidar/news/34');
  assert.equal(items[1].href, 'https://www.example.com/path?q=1');
  assert.equal(links('http://localhost:8080/test')[0].href, 'http://localhost:8080/test');
});

test('ссылка транзакции учитывает кластер Solana', () => {
  setSolanaCluster('devnet');
  assert.equal(
    makeSolanaExplorerTxUrl('sig-devnet', 'https://t2.shineup.me/solana-rpc'),
    'https://explorer.solana.com/tx/sig-devnet?cluster=devnet',
  );
  setSolanaCluster('mainnet-beta');
  assert.equal(
    makeSolanaExplorerTxUrl('sig-mainnet', 'https://shineup.me/solana-rpc'),
    'https://explorer.solana.com/tx/sig-mainnet',
  );
});

test('опасные протоколы, пустые и встроенные подстроки не становятся ссылками', () => {
  assert.equal(links('javascript:alert(1) file:///etc/passwd fooSHiNE/aidar/news/34').length, 0);
  assert.equal(links('https:// www. SHiNE/').length, 0);
  assert.equal(resolveShineTextLink('SHiNE/aidar/news/34?redirect=evil'), null);
});

test('скобки в URL сохраняются, лишняя закрывающая скобка остаётся текстом', () => {
  const message = 'Документ https://example.org/(archive).';
  const tokens = tokenizeShineMessageLinks(message);
  assert.equal(tokens.map((t) => t.value).join(''), message);
  assert.equal(links(message)[0].href, 'https://example.org/(archive)');
});

test('DOM не интерпретирует текст как HTML, а навигация вызывается при обычном клике', async () => {
  const { appendShineMessageLinks } = await import('../js/services/shine-message-links.js');
  class FakeNode {
    constructor(tag = '') { this.tag = tag; this.children = []; this.handlers = {}; }
    append(...children) { this.children.push(...children); }
    addEventListener(type, handler) { this.handlers[type] = handler; }
    set textContent(value) { this.text = value; }
  }
  const before = globalThis.document;
  globalThis.document = {
    createTextNode: (value) => ({ value }),
    createElement: (tag) => new FakeNode(tag),
  };
  try {
    const root = new FakeNode();
    const routes = [];
    appendShineMessageLinks(root, '<script> SHiNE/aidar/news/34', {
      viewMode: 'feed', navigate: (route) => routes.push(route),
    });
    assert.equal(root.children[0].value, '<script> ');
    const anchor = root.children[1];
    assert.equal(anchor.tag, 'a');
    assert.equal(anchor.href, '/SHiNE/aidar/news/s/34');
    let prevented = false;
    anchor.handlers.click({ button: 0, preventDefault() { prevented = true; }, stopPropagation() {} });
    assert.equal(prevented, true);
    assert.deepEqual(routes, ['SHiNE/aidar/news/s/34']);
  } finally {
    globalThis.document = before;
  }
});

test('сформированные текстовые ссылки открывают существующие страницы роутера', async () => {
  const previousWindow = globalThis.window;
  globalThis.window = { location: { pathname: '/' } };
  try {
    const { parseRouteFromPath } = await import('../js/router.js');
    const fromFeed = resolveShineTextLink('SHiNE/aidar/news/34', { viewMode: 'feed' });
    const inFeed = parseRouteFromPath(fromFeed.href);
    assert.equal(inFeed.pageId, 'channel-view');
    assert.equal(inFeed.params.scrollToMessageOrdinal, '34');
    const fromThread = resolveShineTextLink('SHiNE/aidar/news/34');
    const inThread = parseRouteFromPath(fromThread.href);
    assert.equal(inThread.pageId, 'channel-thread-view');
    assert.equal(inThread.params.messageOrdinal, '34');
    assert.equal(parseRouteFromPath('/SHiNE/aidar/news/s/34').pageId, 'channel-view');
    assert.equal(parseRouteFromPath('/SHiNE/aidar/news').pageId, 'channel-view');
    assert.equal(parseRouteFromPath('/SHiNE/aidar').pageId, 'user');
  } finally {
    globalThis.window = previousWindow;
  }
});
