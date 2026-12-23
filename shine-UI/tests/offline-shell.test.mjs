import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';

const root = new URL('../', import.meta.url);
const read = path => readFileSync(new URL(path, root), 'utf8');
const manifest = JSON.parse(read('offline-assets.json'));

test('HTML, Service Worker и локальный комплект используют одну версию', () => {
  const html = read('index.html');
  assert.ok(html.includes(`window.__SHINE_BUILD_HASH__ = '${manifest.version}'`));
  assert.ok(read('firebase-messaging-sw.js').includes(`const SHINE_SHELL_BUILD = '${manifest.version}'`));
  assert.equal(JSON.parse(read('manifest.webmanifest')).start_url, '/');
  assert.doesNotMatch(html, /registration\.unregister\(/);
});

test('в локальном комплекте есть все ресурсы UI и относительные импорты', () => {
  const files = ['/manifest.webmanifest'];
  for (const dir of ['app', 'js', 'styles', 'img', 'assets']) {
    for (const file of readdirSync(new URL(dir + '/', root), { recursive: true })) {
      if (/\.(?:m?js|css|json|woff2?|ttf|svg|png|webp|ico|webmanifest)$/.test(file)) {
        files.push('/' + dir + '/' + file.replaceAll('\\', '/'));
      }
    }
  }
  assert.deepEqual(manifest.assets, files.map(path => path + '?v=' + manifest.version).sort());
  const paths = new Set(files);
  for (const path of [...files, '/firebase-messaging-sw.js']) {
    if (!/\.m?js$/.test(path)) continue;
    const source = read(path.slice(1));
    for (const [, ref] of source.matchAll(/(?:\bfrom\s*|\bimport\s*\(?\s*)['"](\.{1,2}\/[^'"]+\.m?js(?:\?[^'"]*)?)['"]/g)) {
      const target = new URL(ref, 'https://localhost' + path);
      assert.ok(paths.has(decodeURIComponent(target.pathname)), path + ' → ' + ref);
    }
  }
});
