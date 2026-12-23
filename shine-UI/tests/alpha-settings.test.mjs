import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { appendAboutText } from '../js/services/about-app-text.js';
import { confirmDialog } from '../js/components/confirm-dialog.js';

const source = path => readFileSync(new URL('../js/' + path, import.meta.url), 'utf8');

test('описание сохраняет исходный текст, а ссылка DAO безопасна и кликабельна', () => {
  const previous = globalThis.document;
  try {
    globalThis.document = {
      createTextNode: textContent => ({ textContent }),
      createElement: tag => ({ tag }),
    };
    const nodes = [];
    const input = '<script>alert(1)</script>\nhttps://v2.realms.today/dao/abc/\nhttps://user:pass@example.org/\njavascript:alert(1)';
    appendAboutText({ append: node => nodes.push(node) }, input);
    assert.equal(nodes.map(n => n.textContent).join(''), input);
    const links = nodes.filter(n => n.tag === 'a');
    assert.equal(links.length, 1);
    assert.equal(links[0].href, 'https://v2.realms.today/dao/abc/');
    assert.equal(links[0].rel, 'noopener noreferrer');
    assert.equal(links[0].target, '_blank');
  } finally { globalThis.document = previous; }
});

test('маршрут About сохраняет вкладку профиля и корректно разбирается', () => {
  const code = source('router.js').replace(/^import .*$/gm, '').replace(/^export /gm, '');
  const router = vm.runInNewContext(code + '\n({toPrettyPath,parseRouteFromPath,resolveToolbarActive})', {
    window: { location: { pathname: '/settings' } }, parsePublicShineRoute: () => null, parseShineRouteParts: () => null,
  });
  assert.equal(router.toPrettyPath('about-app-view'), 'settings/about');
  assert.equal(router.parseRouteFromPath('/settings/about').pageId, 'about-app-view');
  assert.equal(router.resolveToolbarActive('about-app-view'), 'profile-view');
});

test('пять быстрых нажатий на логотип, медленные нажатия сбрасывают счётчик', () => {
  const code = source('pages/settings-view.js');
  const handler = code.slice(code.indexOf('  let logoTapCount'), code.indexOf('  const card ='));
  let click, now = 10000;
  const routes = [];
  vm.runInNewContext(handler, {
    logo: { addEventListener: (_, cb) => { click = cb; } },
    Date: { now: () => now }, navigate: route => routes.push(route),
  });
  for (let i = 0; i < 4; i++) { click(); now += 100; }
  assert.deepEqual(routes, []);
  now += 1000;
  for (let i = 0; i < 4; i++) { click(); now += 100; }
  assert.deepEqual(routes, []);
  click();
  assert.deepEqual(routes, ['developer-settings-view']);
});

test('отмена диалога при уходе со страницы и повторное завершение безопасны', async () => {
  const old = globalThis.document;
  const events = new Map();
  let removed = 0;
  const buttons = new Map();
  const modal = {
    querySelector: key => {
      if (!buttons.has(key)) buttons.set(key, { focus() {} });
      return buttons.get(key);
    },
    addEventListener: (key, cb) => events.set(key, cb),
    remove: () => { removed++; },
  };
  try {
    globalThis.document = {
      activeElement: { focus() {} }, createElement: () => modal,
      addEventListener: (key, cb) => events.set(key, cb),
      removeEventListener: key => events.delete(key), body: { append() {} },
    };
    const controller = new AbortController();
    const pending = confirmDialog({ title: 'Call', confirmLabel: 'Continue', cancelLabel: 'Cancel', signal: controller.signal });
    controller.abort();
    assert.equal(await pending, false);
    assert.equal(removed, 1);
    events.get('click')({ target: modal });
    assert.equal(removed, 1);
    assert.equal(events.has('keydown'), false);
    assert.equal(await confirmDialog({ signal: controller.signal }), false);
  } finally { globalThis.document = old; }
});

function aboutHarness(request) {
  const code = source('pages/about-app-view.js').replace(/^import .*$/gm, '').replace(/^export /gm, '');
  const node = () => ({ children: [], append(...items) { this.children.push(...items); }, replaceChildren(...items) { this.children = items; } });
  let language = 'ru';
  const result = vm.runInNewContext(code + '\n({render,pageMeta})', {
    document: { createElement: node },
    t: key => key === 'screens.about_app_view.software_description' ? `Software ${language}` : ['network_membership', 'owner_label'].some(name => key.endsWith('.' + name)) ? `${key} ${language}` : key,
    createTopBar: () => ({}), createErrorState: opts => ({ error: true, ...opts }), createLoadingState: () => ({ loading: true }),
    appendAboutText: (el, text) => el.append({ textContent: text }),
    authService: { ws: { request } },
  });
  return { ...result, setLanguage: value => { language = value; } };
}
const tick = () => new Promise(resolve => setImmediate(resolve));

test('About: версия локализована, описание узла одинаковое, полоса прокрутки включена', async () => {
  const requests = [];
  const { render, pageMeta, setLanguage } = aboutHarness(async (op, payload) => {
    requests.push([op, Object.keys(payload)]);
    return { payload: { aboutText: 'OpenMindSoft LLC (Georgia)\nhttps://example.org/' } };
  });
  assert.equal(pageMeta.shellMode.scrollbar, 'auto');
  assert.equal(pageMeta.shellMode.scrollContainer, 'screen');
  const ru = render({});
  setLanguage('en');
  const en = render({});
  await tick();
  assert.equal(ru.children[0].children[0].textContent, 'Software ru');
  assert.equal(en.children[0].children[0].textContent, 'Software en');
  for (const [screen, lang] of [[ru, 'ru'], [en, 'en']]) {
    const [, network, label, owner] = screen.children[1].children;
    assert.equal(network.textContent, `screens.about_app_view.network_membership ${lang}`);
    assert.equal(label.textContent, `screens.about_app_view.owner_label ${lang}`);
    assert.match(owner.className, /about-app-owner/);
    assert.equal(owner.children[0].textContent, 'OpenMindSoft LLC (Georgia)\nhttps://example.org/');
  }
  assert.deepEqual(requests, [['GetServerInfo', []], ['GetServerInfo', []]]);
});

test('About: ошибка, пустое описание и повторный запрос не скрывают сведения о ПО', async () => {
  let count = 0;
  const { render } = aboutHarness(async () => {
    count++;
    if (count === 1) throw Error('Offline');
    return { payload: { aboutText: count === 2 ? '' : 'Owner' } };
  });
  const screen = render({});
  const software = screen.children[0];
  const description = screen.children[1].children[3];
  await tick();
  assert.equal(description.children[0].error, true);
  await description.children[0].onRetry();
  assert.equal(description.children[0].title, 'screens.about_app_view.unavailable');
  await description.children[0].onRetry();
  assert.equal(description.children[0].textContent, 'Owner');
  assert.equal(screen.children[0], software);
});

test('About: описание содержит версию, DAO и ссылки на код и протокол без указания владельца узла', () => {
  for (const lang of ['ru', 'en']) {
    const dictionary = JSON.parse(source(`i18n/locales/${lang}.json`));
    const text = dictionary.screens.about_app_view.software_description;
    assert.match(text, /0\.9 Alpha/);
    assert.match(text, /https:\/\/v2.realms.today\/dao\/FcMg5G3RpAYvW3vvztrcMuFXifWYR3HYiTuPfVgwuN4K\//);
    const sourceUrl = 'https://github.com/OpenMindSoft-io/SHiNE-server';
    assert.ok(text.includes(sourceUrl), lang);
    assert.ok(text.includes('https://github.com/SHiNE-DAO/SHiNE-protocol'), lang);
    // Название организации допустимо только в адресе репозитория.
    assert.doesNotMatch(text.replaceAll(sourceUrl, ''), /OpenMindSoft/i, lang);
    assert.ok(dictionary.screens.about_app_view.network_membership);
    assert.match(dictionary.screens.about_app_view.owner_label, /:$/);
  }
});
