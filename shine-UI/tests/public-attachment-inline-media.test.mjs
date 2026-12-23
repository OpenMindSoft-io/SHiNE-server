import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { validatePublicPiecesRoot } from '../js/services/public-pieces-root.js';

const source = await readFile(new URL('../js/services/attachment-format.js', import.meta.url), 'utf8');

class TestElement {
  constructor(tagName) {
    this.tagName = tagName.toUpperCase();
    this.className = '';
    this.children = [];
    this.dataset = {};
    this.listeners = {};
    this.isConnected = true;
    this.classList = {
      add: (...values) => { this.className = [...new Set([...this.className.split(' '), ...values])].filter(Boolean).join(' '); },
      remove: (...values) => { this.className = this.className.split(' ').filter((x) => !values.includes(x)).join(' '); },
      toggle: (value, force) => {
        const has = this.className.split(' ').includes(value);
        const enabled = force ?? !has;
        if (enabled) this.classList.add(value);
        else this.classList.remove(value);
        return enabled;
      },
    };
  }
  append(...nodes) {
    for (const node of nodes) {
      this.children.push(node);
      if (node && typeof node === 'object') node.parentElement = this;
    }
  }
  replaceChildren(...nodes) { this.children = []; this.append(...nodes); }
  addEventListener(name, callback) { (this.listeners[name] ||= []).push(callback); }
  setAttribute(name, value) { (this.attributes ||= {})[name] = String(value); }
  fire(name, event = {}) {
    for (const listener of this.listeners[name] || []) listener({ stopPropagation() {}, preventDefault() {}, ...event });
  }
  querySelectorAll(tag) {
    const result = [];
    for (const child of this.children) {
      if (child.tagName?.toLowerCase() === tag) result.push(child);
      result.push(...(child.querySelectorAll?.(tag) || []));
    }
    return result;
  }
}

function loadRenderer() {
  const viewerCalls = [];
  const warningCalls = [];
  const navigations = [], downloads = [];
  let approveWarning = true;
  const normalized = source
    .replace(/^import .*;\s*$/gm, '')
    .replace(/^export /gm, '');
  const factory = new Function('t', 'th', 'formatNumber', 'openMediaViewer', 'buildArweaveDataUrl',
    'validateArweaveTxId', 'validateSha256Hex', 'resolvePublicFileUrl', 'validatePublicPiecesRoot', 'confirmDialog', 'document', 'window', 'fetch', 'bindFileMedia', 'requestFile', 'fileEndpointPair', 'readFileBlob', 'verifyPublicAttachment', 'cachedPublicBlob', 'loadPublicBlob',
    `${normalized}\nreturn { getAttachmentKind, isPotentiallyActiveAttachment, createAttachmentCarouselElement, parseMessageAttachments };`);
  const api = factory(
    (key) => key,
    () => '<span>FILE</span></div>',
    (number) => String(number),
    (...args) => viewerCalls.push(args),
    ({ txId }) => `https://arweave.net/${txId}`,
    (id) => /^[A-Za-z0-9_-]{43}$/.test(id),
    (id) => /^[a-f0-9]{64}$/.test(id),
    async ({ pr, sha256 }) => pr ? `https://arweave.net/${pr}` : `https://old.example/files/${sha256}`,
    validatePublicPiecesRoot,
    async (options) => { warningCalls.push(options); return approveWarning; },
    { createElement: (tag) => tag === 'a' ? {
      click() { downloads.push(this.download); }, remove() {},
    } : new TestElement(tag), body: { append() {} } },
    { setTimeout: fn => fn(), location: { origin: 'https://shineup.me', assign: (url) => navigations.push(url) }, open() {} },
    async () => ({ ok: true }),
    (element, url, options = {}) => { element.addEventListener('error', () => options.onError?.(url)); options.onSource?.(url); element.src = url; return () => {}; },
    async (url) => ({ url, value: new Blob() }),
    () => null,
    async () => new Blob(), async () => true,
    async () => null, async (item, url, category) => { if (category === 'images') throw new Error('CORS'); return new Blob(); },
  );
  return { ...api, viewerCalls, warningCalls, navigations, downloads, setApproveWarning: (value) => { approveWarning = value; } };
}

const settle = () => new Promise((resolve) => setImmediate(resolve));

test('MIME имеет приоритет над расширением, старые файлы определяются по расширению', () => {
  const { getAttachmentKind } = loadRenderer();
  assert.equal(getAttachmentKind({ name: 'без расширения', mm: 'image/jpeg' }), 'image');
  assert.equal(getAttachmentKind({ name: 'clip.bin', mm: 'video/mp4' }), 'video');
  assert.equal(getAttachmentKind({ name: 'photo.jpg', mm: 'application/pdf' }), 'file');
  assert.equal(getAttachmentKind({ name: 'legacy.webp' }), 'image');
  assert.equal(getAttachmentKind({ name: 'legacy.mp4', mm: 'application/octet-stream' }), 'video');
  assert.equal(getAttachmentKind({ name: 'archive.zip' }), 'file');
});

test('публичный Arweave: img/video отображаются в сообщении, PDF остаётся карточкой; просмотрщик открывается', async () => {
  const { createAttachmentCarouselElement, viewerCalls } = loadRenderer();
  const pr = 'A'.repeat(43);
  const wrap = createAttachmentCarouselElement([
    { name: 'photo.jpg', size: 234, pr, ar:pr, mm: 'image/jpeg' },
    { name: 'clip.bin', size: 456, pr, ar:pr, mm: 'video/mp4' },
    { name: 'manual.pdf', size: 567, pr, ar:pr, mm: 'application/pdf' },
  ]);
  assert.match(wrap.className, /message-attachment-list/);
  await settle();
  const [imageSlot, videoSlot, fileSlot] = wrap.children;
  assert.equal(imageSlot.children[0].querySelectorAll('img').length, 1);
  assert.equal(imageSlot.children[0].children[0].src, `https://arweave.net/${pr}`);
  assert.equal(videoSlot.children[0].querySelectorAll('video').length, 1);
  assert.equal(videoSlot.children[0].children[0].preload, 'metadata');
  assert.match(fileSlot.children[0].className, /message-attachment-file-card/);
  imageSlot.children[0].fire('click');
  assert.equal(viewerCalls.length, 1);
  assert.equal(viewerCalls[0][0].length, 2);
  assert.equal(viewerCalls[0][1], 0);
  videoSlot.children[0].fire('click');
  assert.equal(viewerCalls[1][1], 1);
});

test('публичный Arweave и старые sha256-вложения тоже показывают изображения', async () => {
  const { createAttachmentCarouselElement } = loadRenderer();
  const wrap = createAttachmentCarouselElement([
    { name: 'arweave.png', size: 90, pr: 'A'.repeat(43), ar: 'B'.repeat(43), mm: 'image/png' },
    { name: 'old.jpeg', size: 91, ar:'A'.repeat(43), sha256: 'a'.repeat(64) },
  ]);
  await settle();
  assert.equal(wrap.children[0].children[0].children[0].src, `https://arweave.net/${'B'.repeat(43)}`);
  assert.equal(wrap.children[1].children[0].children[0].src, `https://arweave.net/${'A'.repeat(43)}`);
});

test('DM сохраняют отдельную карусель с переданным resolveUrl', async () => {
  const { createAttachmentCarouselElement } = loadRenderer();
  const wrap = createAttachmentCarouselElement([
    { name: 'secret.jpg', size: 123 },
  ], { resolveUrl: async () => ({ url: 'blob:test-secret', objectUrl: false }) });
  assert.match(wrap.className, /message-attachment-carousel/);
  await settle();
  assert.equal(wrap.querySelectorAll('img').length, 1);
  assert.equal(wrap.querySelectorAll('img')[0].src, 'blob:test-secret');
});


test('S:att pr/mm разбирается без изменения формата сообщения', () => {
  const { parseMessageAttachments, getAttachmentKind } = loadRenderer();
  const pr = 'A'.repeat(43);
  const parsed = parseMessageAttachments(`<S:att;v=1;nm=photo.jpg;sz=123456;pr=${pr};mm=image/jpeg;ar=${pr}>\nКомментарий`);
  assert.equal(parsed.attachments.length, 1);
  assert.equal(parsed.attachments[0].pr, pr);
  assert.equal(parsed.attachments[0].mm, 'image/jpeg');
  assert.equal(getAttachmentKind(parsed.attachments[0]), 'image');
  assert.equal(parsed.text, 'Комментарий');
});

test('если браузер не может декодировать медиа, остаётся карточка для скачивания', async () => {
  const { createAttachmentCarouselElement } = loadRenderer();
  const wrap = createAttachmentCarouselElement([{ name: 'bad.png', size: 100, pr: 'A'.repeat(43), ar:'A'.repeat(43), mm: 'image/png' }]);
  await settle();
  wrap.querySelectorAll('img')[0].fire('error');
  assert.match(wrap.children[0].children[0].className, /message-attachment-file-card/);
});

test('просмотрщик импортирует t для aria-label диалога', async () => {
  const viewer = await readFile(new URL('../js/components/media-viewer.js', import.meta.url), 'utf8');
  assert.match(viewer, /import \{ t, th \} from '\.\.\/i18n\/index\.js';/);
});


test('публичное видео не получает src до входа в область просмотра', async () => {
  const previous = globalThis.IntersectionObserver;
  const observers = [];
  class FakeIntersectionObserver {
    constructor(callback, options) { this.callback = callback; this.options = options; this.targets = new Set(); observers.push(this); }
    observe(node) { this.targets.add(node); }
    unobserve(node) { this.targets.delete(node); }
    disconnect() { this.targets.clear(); }
    reveal(node) { this.callback([{ target: node, isIntersecting: true }]); }
  }
  globalThis.IntersectionObserver = FakeIntersectionObserver;
  try {
    const { createAttachmentCarouselElement } = loadRenderer();
    const root = createAttachmentCarouselElement([{ name: 'clip.mp4', size: 1000, pr: 'A'.repeat(43), ar:'A'.repeat(43), mm: 'video/mp4' }]);
    await settle();
    const video = root.querySelectorAll('video')[0];
    assert.equal(video.preload, 'none');
    assert.equal(video.src, undefined);
    assert.equal(observers.length, 1);
    observers[0].reveal(video);
    assert.equal(video.src, `https://arweave.net/${'A'.repeat(43)}`);
    assert.equal(video.preload, 'metadata');
    assert.equal(observers[0].targets.size, 0);
  } finally {
    if (previous === undefined) delete globalThis.IntersectionObserver;
    else globalThis.IntersectionObserver = previous;
  }
});

test('HTML/SVG скачиваются только после подтверждения, отказ не навигирует', async () => {
  const api = loadRenderer();
  const root = api.createAttachmentCarouselElement([
    { name: 'vector.svg', size: 500, pr: 'A'.repeat(43), ar:'A'.repeat(43), mm: 'image/svg+xml' },
    { name: 'run.html', size: 400, pr: 'A'.repeat(43), ar:'A'.repeat(43), mm: 'text/html' },
  ]);
  await settle();
  assert.equal(root.querySelectorAll('img').length, 0);
  assert.equal(root.querySelectorAll('video').length, 0);
  assert.match(root.children[0].children[0].className, /file-card/);
  api.setApproveWarning(false);
  root.children[0].children[0].fire('click');
  await settle();
  assert.equal(api.warningCalls.length, 1);
  assert.equal(api.navigations.length, 0);
  api.setApproveWarning(true);
  root.children[1].children[0].fire('click');
  await settle();
  assert.equal(api.warningCalls.length, 2);
  assert.deepEqual(api.navigations, []);
  assert.deepEqual(api.downloads, ['run.html']);
});
