import test from 'node:test';
import assert from 'node:assert/strict';
import { fileEndpointPair, fileCandidates, requestFile, readFileBytes, bindFileMedia,
  setFileTransportMode, clearFileTransportState } from '../js/services/file-transport.js';

const id = (char = 'A') => char.repeat(43);
const primary = (char = 'A') => `https://files.node.example.net/${id(char)}`;
const relay = (char = 'A') => `https://files-2.node.example.net/${id(char)}`;
const dm = `https://dm-files.node.example.net/${id()}`;
const ok = () => new Response(Uint8Array.of(1, 2, 3));
const http = (status) => new Response(null, { status });
const tick = () => new Promise(resolve => setImmediate(resolve));
async function withFetch(fn, body) {
  const original = globalThis.fetch;
  setFileTransportMode('auto');
  globalThis.fetch = fn;
  try { await body(); } finally { globalThis.fetch = original; setFileTransportMode('auto'); }
}

test('резерв определяется по access-серверу владельца, публичный/DM независимы, путь неизменен', () => {
  assert.deepEqual(fileEndpointPair(primary()), { key: 'files.node.example.net', primary: primary(), fallback: relay() });
  assert.equal(fileEndpointPair(relay()).primary, primary());
  assert.equal(fileEndpointPair(dm).fallback, `https://dm-files-2.node.example.net/${id()}`);
  for (const url of ['blob:test', 'https://arweave.net/' + id(), 'https://node.example.net/files/' + id(),
    'https://files.node.example.net/' + id() + '?X-Amz-Signature=foo', 'https://files.node.example.net/path/' + id(),
    'http://files.node.example.net/' + id(), 'https://user@files.node.example.net/' + id()]) {
    assert.equal(fileEndpointPair(url), null);
    assert.deepEqual(fileCandidates(url), [url]);
  }
});

test('успешный primary не делает дополнительных запросов; 404/410/429 не переключают домен', async () => {
  const calls = [];
  let status = 200;
  await withFetch(async (url) => { calls.push(url); return status === 200 ? ok() : http(status); }, async () => {
    assert.equal((await requestFile(primary(), { consume: readFileBytes })).url, primary());
    for (status of [404, 410, 429]) await assert.rejects(requestFile(primary()), error => error.status === status);
    assert.deepEqual(calls, Array(4).fill(primary()));
    assert.equal(fileCandidates(primary())[0], primary());
  });
});

test('три разных сбоя primary с успешным relay меняют только его приоритет, не затрагивая другие серверы/DM', async () => {
  let now = 100000;
  const originalNow = Date.now;
  Date.now = () => now;
  try {
    await withFetch(async (url) => { if (url.includes('files-2.')) return ok(); throw new TypeError('network'); }, async () => {
      for (const char of ['A', 'A', 'B']) {
        assert.equal((await requestFile(primary(char), { consume: readFileBytes })).url, relay(char));
      }
      assert.equal(fileCandidates(primary('C'))[0], primary('C'));
      await requestFile(primary('C'), { consume: readFileBytes });
      assert.equal(fileCandidates(primary('D'))[0], relay('D'));
      assert.equal(fileCandidates(dm)[0], dm);
      assert.equal(fileCandidates(primary().replace('node.example.net', 'other.example.net'))[0], primary().replace('node.example.net', 'other.example.net'));
      now += 60001;
      assert.equal(fileCandidates(primary('D'))[0], primary('D'));
      assert.equal(fileCandidates(primary('E'))[0], relay('E'));
      clearFileTransportState();
      assert.equal(fileCandidates(primary())[0], primary());
    });
  } finally { Date.now = originalNow; }
});

test('ошибка только одного объекта и оба недоступных маршрута не меняют приоритет', async () => {
  await withFetch(async () => { throw new TypeError('offline'); }, async () => {
    for (const char of ['A', 'B', 'C', 'D']) await assert.rejects(requestFile(primary(char)));
    assert.equal(fileCandidates(primary())[0], primary());
  });
});

test('hedge запускает relay при задержке, сохраняет Range и отменяет проигравший запрос', async () => {
  const calls = []; let aborted = false;
  await withFetch((url, init) => {
    calls.push(url); assert.equal(init.headers.Range, 'bytes=0-2'); assert.equal(init.credentials, 'omit');
    if (url === relay()) return Promise.resolve(new Response(Uint8Array.of(1, 2, 3), { status: 206 }));
    return new Promise((resolve, reject) => init.signal.addEventListener('abort', () => { aborted = true; reject(init.signal.reason); }, { once: true }));
  }, async () => {
    const result = await requestFile(primary(), { hedgeMs: 5, headers: { Range: 'bytes=0-2' }, consume: readFileBytes });
    assert.equal(result.url, relay()); assert.deepEqual([...result.value], [1, 2, 3]);
    assert.deepEqual(calls, [primary(), relay()]); assert.equal(aborted, true);
  });
});

test('обрыв тела текущего объекта вызывает одну повторную загрузку, SHA проверяется вызывающим кодом', async () => {
  const calls = [];
  await withFetch(async url => {
    calls.push(url);
    if (url === primary()) return new Response(new ReadableStream({ start(controller) { controller.error(new Error('broken body')); } }));
    return ok();
  }, async () => {
    const result = await requestFile(primary(), { consume: readFileBytes });
    assert.equal(result.url, relay()); assert.deepEqual([...result.value], [1, 2, 3]);
    assert.deepEqual(calls, [primary(), relay()]);
  });
});

test('предпочтительный relay, если сам недоступен/404, не исключает primary', async () => {
  let restored = false;
  await withFetch(async url => {
    if (restored) return url.includes('files-2.') ? http(404) : ok();
    if (url.includes('files-2.')) return ok();
    throw new TypeError('network');
  }, async () => {
    for (const char of ['A', 'B', 'C']) await requestFile(primary(char), { consume: readFileBytes });
    restored = true;
    assert.equal(fileCandidates(primary('D'))[0], relay('D'));
    assert.equal((await requestFile(primary('D'), { consume: readFileBytes })).url, primary('D'));
    assert.equal(fileCandidates(primary('E'))[0], primary('E'));
  });
});

test('ручные режимы строго ограничивают маршрут, отмена не запускает retry', async () => {
  const calls = [];
  await withFetch(async url => { calls.push(url); throw new TypeError('offline'); }, async () => {
    setFileTransportMode('primary'); await assert.rejects(requestFile(relay()));
    setFileTransportMode('fallback'); await assert.rejects(requestFile(primary()));
    assert.deepEqual(calls, [primary(), relay()]);
    setFileTransportMode('auto');
    const abort = new AbortController(); abort.abort();
    await assert.rejects(requestFile(primary(), { signal: abort.signal }));
    assert.equal(calls.length, 2);
  });
});

class Media extends EventTarget {
  constructor(tagName = 'IMG') { super(); this.tagName = tagName; this.currentTime = 0; this.paused = true; this.readyState = 1; }
  fire(name) { this.dispatchEvent(new Event(name)); }
  play() { this.paused = false; this.played = true; return Promise.resolve(); }
  removeAttribute(name) { delete this[name]; }
}

test('нативное изображение: HEAD 404 не запускает резерв, непрозрачный сбой запускает', async () => {
  let missing = true; const calls = [];
  await withFetch(async (url, init) => { calls.push(url); assert.equal(init.method, 'HEAD'); if (missing) return http(404); throw new TypeError('CORS'); }, async () => {
    let failed = 0;
    const img = new Media();
    const stop = bindFileMedia(img, primary(), { onError: () => { failed++; } });
    img.fire('error'); await tick();
    assert.equal(failed, 1); assert.equal(img.src, primary()); stop();
    missing = false;
    const img2 = new Media(); let loaded;
    const stop2 = bindFileMedia(img2, primary(), { onLoad: url => { loaded = url; } });
    img2.fire('error'); await tick();
    assert.equal(img2.src, relay()); img2.fire('load');
    assert.equal(loaded, relay()); stop2();
    assert.deepEqual(calls, [primary(), primary()]);
  });
});

test('видео: сетевой сбой меняет origin и восстанавливает позицию после metadata', async () => {
  await withFetch(async () => http(503), async () => {
    const video = new Media('VIDEO'); video.autoplay = true;
    const stop = bindFileMedia(video, primary());
    video.fire('loadedmetadata'); video.currentTime = 17; video.paused = false; video.error = { code: 2 };
    video.fire('error'); await tick(); assert.equal(video.src, relay());
    video.currentTime = 0; video.fire('loadedmetadata');
    assert.equal(video.currentTime, 17); assert.equal(video.played, true); stop();
  });
});

test('DM v3: реальный AES-GCM манифест и две части, вторая повторяется через relay без повторения первой', async () => {
  const { decryptDmFileToBlob, DM_FILE_RETENTION_MS } = await import('../js/services/dm-file-service.js');
  const { encryptBytesAesGcm, bytesToBase58, bytesToBase64Url, sha256Bytes, utf8Bytes } = await import('../js/services/crypto-utils.js');
  const key = new Uint8Array(32).fill(7), prefix = new Uint8Array([1, 2, 3, 4]);
  const chunkSize = 8 * 1024 * 1024; // исторический v3, манифест задаёт размер
  const data = [new Uint8Array(chunkSize).fill(5), new Uint8Array([6, 7, 8])];
  const objects = new Map();
  async function seal(plain, domain, index, ivToken) {
    const iv = new Uint8Array(12); iv.set(prefix); new DataView(iv.buffer).setBigUint64(4, ivToken, false);
    const cipher = await encryptBytesAesGcm(plain, key, iv, utf8Bytes(`SHINE-DM-FILE-V2:${bytesToBase64Url(prefix)}:${domain}:${index}`));
    const objectId = bytesToBase58(await sha256Bytes(cipher)); objects.set(objectId, cipher); return objectId;
  }
  const chunks = [];
  for (let i = 0; i < data.length; i++) chunks.push({ i, id: await seal(data[i], 'chunk', i, BigInt(i)), ps: data[i].length, es: data[i].length + 16 });
  const size = chunkSize + data[1].length;
  const root = await seal(utf8Bytes(JSON.stringify({ v: 3, scheme: 'SHINE-DM-R2-AES-256-GCM', chunkSize,
    fileSize: size, chunkCount: 2, chunks })), 'root', 0, 0xffffffffffffffffn);
  const base = 'https://dm-files.foreign.example.net'; const fallback = 'https://dm-files-2.foreign.example.net';
  const attachment = { version: 3, url: `${base}/${root}`, id: root, keyB64Url: bytesToBase64Url(key),
    ivPrefixB64Url: bytesToBase64Url(prefix), size, chunkSize, chunkCount: 2, uploadedAtMs: Date.now() };
  const oldWindow = globalThis.window;
  globalThis.window = { location: { href: 'https://reader.example.net/' } };
  const calls = [];
  let corrupt = false;
  try {
    await withFetch(async url => {
      calls.push(url);
      if (url === `${base}/${chunks[1].id}`) throw new TypeError('blocked');
      const object = objects.get(new URL(url).pathname.slice(1));
      if (corrupt && url === `${fallback}/${chunks[1].id}`) return new Response(new Uint8Array(object.length));
      return object ? new Response(object) : http(404);
    }, async () => {
      const progress = [];
      const blob = await decryptDmFileToBlob(attachment, { onProgress: p => progress.push(p.processedBytes) });
      const plain = new Uint8Array(await blob.arrayBuffer());
      assert.equal(plain.length, size); assert.equal(plain[0], 5); assert.deepEqual([...plain.slice(chunkSize)], [6, 7, 8]);
      assert.deepEqual(progress, [chunkSize, size]);
      assert.deepEqual(calls, [`${base}/${root}`, `${base}/${chunks[0].id}`, `${base}/${chunks[1].id}`, `${fallback}/${chunks[1].id}`]);
      calls.length = 0;
      await assert.rejects(decryptDmFileToBlob({ ...attachment, uploadedAtMs: Date.now() - DM_FILE_RETENTION_MS - 1 }), /DM_FILE_EXPIRED/);
      assert.deepEqual(calls, []);
      corrupt = true;
      await assert.rejects(decryptDmFileToBlob(attachment), /SHA-256/);
    });
  } finally { if (oldWindow === undefined) delete globalThis.window; else globalThis.window = oldWindow; }
});
