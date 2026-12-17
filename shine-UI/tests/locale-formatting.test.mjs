import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';

const baseUrl = new URL('../js/i18n/', import.meta.url);
const i18n = await import('../js/i18n/index.js');
const fmt = await import('../js/i18n/format.js');

function withMockBrowser(browserLanguages = ['ru-RU']) {
  const originals = {
    navigator: globalThis.navigator,
    fetch: globalThis.fetch,
    localStorage: globalThis.localStorage,
    document: globalThis.document,
    window: globalThis.window,
  };
  Object.defineProperty(globalThis, 'navigator', {
    configurable: true,
    value: { languages: browserLanguages, language: browserLanguages[0] },
  });
  const saved = new Map();
  globalThis.document = { documentElement: { lang: '' } };
  globalThis.window = { __SHINE_BUILD_HASH__: 'test' };
  globalThis.localStorage = { getItem: (k) => saved.get(k) ?? null, setItem: (k,v) => saved.set(k,String(v)) };
  globalThis.fetch = async (url) => {
    const u = new URL(url);
    const text = await readFile(fileURLToPath(new URL(u.pathname, baseUrl)), 'utf8');
    return { ok: true, json: async () => JSON.parse(text) };
  };
  return {
    saved,
    setBrowserLanguages(list) {
      Object.defineProperty(globalThis, 'navigator', {
        configurable: true,
        value: { languages: list, language: list[0] },
      });
    },
    restore() {
      Object.defineProperty(globalThis, 'navigator', { configurable: true, value: originals.navigator });
      for (const key of ['fetch', 'localStorage', 'document', 'window']) {
        if (originals[key] === undefined) delete globalThis[key];
        else globalThis[key] = originals[key];
      }
    },
  };
}

test('даты/время/числа реагируют на единый язык, английский по умолчанию en-US', async () => {
  const env = withMockBrowser(['ru-RU']);
  try {
    await i18n.initI18n();
    await i18n.setLanguage('ru');
    const date = new Date(2026, 10, 10, 14, 5);
    assert.equal(fmt.getIntlLocale(), 'ru-RU');
    assert.match(fmt.formatDate(date), /^10 ноября 2026/u);
    assert.equal(fmt.formatTime(date), '14:05');
    assert.equal(fmt.formatNumber(1234.5).replace(/\s/gu, ' '), '1 234,5');

    await i18n.setLanguage('en');
    assert.equal(fmt.getIntlLocale(), 'en-US');
    assert.match(fmt.formatDate(date), /^10 November 2026$/u);
    assert.equal(fmt.formatTime(date), '14:05');
    assert.match(fmt.formatDateTime(date), /^10\/11\/2026, 14:05$/u);
    assert.equal(fmt.formatNumber(1234.5), '1,234.5');
    assert.equal(fmt.formatRelative(-1, 'day'), 'yesterday');
    assert.equal(fmt.formatRelative(0, 'second'), 'now');

    env.setBrowserLanguages(['en-GB', 'en-US']);
    assert.equal(fmt.getIntlLocale(), 'en-GB');
    env.setBrowserLanguages(['en']);
    assert.equal(fmt.getIntlLocale(), 'en-US');
  } finally { env.restore(); }
});
