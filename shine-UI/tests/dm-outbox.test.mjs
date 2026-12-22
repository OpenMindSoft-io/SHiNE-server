import test from 'node:test';
import assert from 'node:assert/strict';
import { createDmOutbox } from '../js/services/dm-outbox.js';

function setup() {
  const rows = new Map(), sent = [], events = [];
  let online = false, current = true, serial = 0;
  const store = {
    owner: 'alice',
    async list() { return structuredClone([...rows.values()]); },
    async add(row) {
      rows.set(row.id, structuredClone({ ...row, version: 1 }));
      return structuredClone(rows.get(row.id));
    },
    async update(row) {
      if (rows.get(row.id)?.version !== row.version) return null;
      rows.set(row.id, structuredClone({ ...row, version: row.version + 1 }));
      return structuredClone(rows.get(row.id));
    },
    async matches(row) { return rows.get(row.id)?.version === row.version; },
    async remove(row) { return await this.matches(row) && rows.delete(row.id); },
  };
  const options = {
    store, canSend: () => online, isCurrent: () => current,
    prepare: async item => ({ localBaseKey: String(++serial), body: item.finalText }),
    send: async pair => { sent.push(pair); return { deliveryState: 'accepted' }; },
    changed: (item, status) => events.push([item.finalText, status]),
  };
  return { rows, sent, events, store, options, open: () => createDmOutbox(options),
    connect: () => { online = true; }, logout: () => { current = false; } };
}

const message = (finalText, chatId = 'bob') => ({ chatId, finalText });

test('офлайн, перезапуск, восстановление связи и два одновременных запуска — сообщения уходят по порядку', async () => {
  const x = setup(), first = x.open();
  await Promise.all(['1', '2', '3'].map(text => first.enqueue(message(text))));
  await first.flush();
  assert.equal(x.rows.size, 3);
  assert.equal(x.sent.length, 0);
  const next = x.open();
  await next.restore();
  x.connect();
  await Promise.all([next.flush(), next.flush()]);
  assert.deepEqual(x.sent.map(p => p.body), ['1', '2', '3']);
  assert.equal(x.rows.size, 0);
});

test('потерянный ответ — на диске уже лежит исходная пара, после перезапуска отправляются те же байты', async () => {
  const x = setup();
  const original = x.options.send;
  x.options.send = async pair => { x.sent.push(pair); throw Error('timeout'); };
  const q = x.open();
  await q.enqueue(message('А'));
  await q.enqueue(message('Б'));
  x.connect();
  await q.flush();
  assert.equal(x.sent.length, 1);
  assert.deepEqual([...x.rows.values()][0].pair, x.sent[0]);
  x.options.send = original;
  const next = x.open();
  await next.restore();
  await next.flush();
  assert.deepEqual(x.sent.map(p => p.localBaseKey), ['1','1','2']);
});

test('отмена в офлайне сохраняется при перезапуске', async () => {
  const x = setup(), q = x.open();
  const row = await q.enqueue(message('отменить'));
  await q.cancel(row.id);
  x.connect();
  const next = x.open();
  await next.restore();
  await next.flush();
  assert.equal(x.sent.length, 0);
  assert.equal(x.rows.size, 0);
});

test('ошибка 403 требует ручного повтора, другой диалог не заблокирован', async () => {
  const x = setup();
  let denied = true;
  x.options.send = async pair => {
    x.sent.push(pair.body);
    if (denied && pair.body === 'А') throw Object.assign(Error('forbidden'), { status: 403 });
  };
  const q = x.open();
  const row = await q.enqueue(message('А'));
  await q.enqueue(message('Б', 'carol'));
  x.connect();
  await q.flush();
  const next = x.open();
  await next.restore();
  await next.flush();
  assert.deepEqual(x.sent, ['А', 'Б']);
  denied = false;
  await next.retry(row.id);
  await next.flush();
  assert.deepEqual(x.sent, ['А', 'Б', 'А']);
});

test('файлы и голосовые — повтор после сбоя продолжает с первого незагруженного файла', async () => {
  const x = setup(), uploads = [];
  x.store.file = (item, i) => item.files[i];
  x.options.upload = async (item, file) => {
    uploads.push(file.name);
    if (uploads.length === 2) throw Error('timeout');
    return { name: file.name };
  };
  const q = x.open();
  await q.enqueue({ ...message('подпись'), files: [{ name: 'voice.webm' }, { name: 'photo.jpg' }] });
  x.connect();
  await q.flush();
  assert.equal(x.sent.length, 0);
  const next = x.open();
  await next.restore();
  await next.flush();
  assert.deepEqual(uploads, ['voice.webm', 'photo.jpg', 'photo.jpg']);
  assert.equal(x.sent.length, 1);
});

test('смена профиля в ходе шифрования останавливает отправку', async () => {
  const x = setup();
  x.options.prepare = async () => { x.logout(); return { localBaseKey: 'key' }; };
  const q = x.open();
  await q.enqueue(message('текст'));
  x.connect();
  await q.flush();
  assert.equal(x.sent.length, 0);
  assert.equal(x.rows.size, 1);
});

test('при ошибке сохранения подписанной пары сетевой запрос исключён', async () => {
  const x = setup(), q = x.open();
  await q.enqueue(message('текст'));
  x.store.update = async () => { throw Error('storage full'); };
  x.connect();
  await assert.rejects(q.flush(), /storage full/);
  assert.equal(x.sent.length, 0);
  assert.equal(x.rows.size, 1);
});

test('после пропажи сети во время загрузки второй файл ждёт возвращения связи', async () => {
  const x = setup();
  let online = true, uploads = 0;
  x.options.canSend = () => online;
  x.store.file = (item, i) => item.files[i];
  x.options.upload = async () => { uploads++; online = false; return { id: 'one' }; };
  const q = x.open();
  await q.enqueue({ ...message('подпись'), files: [{}, {}] });
  await q.flush();
  assert.equal(uploads, 1);
  assert.equal(x.sent.length, 0);
  assert.equal(x.events.at(-1)[1], 'waiting');
});

test('после таймаута подтверждение из истории прекращает повторы', async () => {
  const x = setup();
  let confirmed = false;
  x.options.confirmed = () => confirmed;
  x.options.send = async pair => { x.sent.push(pair); throw Error('timeout'); };
  const q = x.open();
  await q.enqueue(message('А'));
  x.connect();
  await q.flush();
  confirmed = true;
  await q.flush();
  assert.equal(x.sent.length, 1);
  assert.equal(x.rows.size, 0);
});

test('два экземпляра после восстановления не заменяют подписанную пару друг друга', async () => {
  const x = setup();
  const a = x.open(), b = x.open();
  await a.enqueue(message('А'));
  await b.restore();
  x.connect();
  await Promise.all([a.flush(), b.flush()]);
  assert.equal(x.sent.length, 1);
});

test('видео не задерживает новый текст другому человеку, порядок в одном чате сохранён', async () => {
  const x = setup();
  const started = Promise.withResolvers(), release = Promise.withResolvers();
  x.store.file = () => ({});
  x.options.upload = async () => { started.resolve(); return release.promise; };
  const q = x.open();
  await q.enqueue({ ...message('видео'), files: [{}] });
  x.connect();
  const slow = q.flush();
  await started.promise;
  await q.enqueue(message('следом'));
  await q.enqueue(message('срочно', 'carol'));
  const fast = q.flush();
  await new Promise(resolve => setImmediate(resolve));
  const before = x.sent.map(pair => pair.body);
  release.resolve({});
  await Promise.all([slow, fast]);
  assert.deepEqual(before, ['срочно']);
  assert.deepEqual(x.sent.map(pair => pair.body), ['срочно', 'видео', 'следом']);
});

test('сохранение большого файла не блокирует запись другого диалога в IndexedDB', async () => {
  const x = setup(), release = Promise.withResolvers();
  const add = x.store.add.bind(x.store);
  x.store.add = async item => {
    if (item.chatId === 'bob') await release.promise;
    return add(item);
  };
  const q = x.open();
  const slow = q.enqueue(message('видео'));
  const fast = q.enqueue(message('текст', 'carol'));
  await new Promise(resolve => setImmediate(resolve));
  const saved = x.rows.size;
  release.resolve();
  await Promise.all([slow, fast]);
  assert.equal(saved, 1);
});

test('при перезапуске продолжается незаконченный файл, новый получает отдельный ключ', async () => {
  const x = setup(), seen = [];
  x.store.file = (item, i) => item.files[i];
  x.options.upload = async (item, file, { saveCheckpoint }) => {
    seen.push([file.name, item.checkpoint?.offset]);
    if (seen.length === 1) {
      await saveCheckpoint({ offset: 64 });
      throw Error('timeout');
    }
    return { name: file.name };
  };
  const q = x.open();
  await q.enqueue({ ...message('медиа'), files: [{ name: 'movie' }, { name: 'image' }] });
  x.connect();
  await q.flush();
  assert.equal(x.sent.length, 0);
  await x.open().flush();
  assert.deepEqual(seen, [['movie', undefined], ['movie', 64], ['image', undefined]]);
  assert.equal(x.sent.length, 1);
});

test('отсутствие открытого ключа останавливает автоповтор, сетевой сбой остаётся временным', async () => {
  const { AuthService } = await import('../js/services/auth-service.js');
  const auth = new AuthService('wss://local.invalid/ws');
  const x = setup();
  auth.getUser = async login => {
    if (login === 'carol') throw Error('timeout');
    return { exists: true, clientKey: login === 'bob' ? '' : '??' };
  };
  x.options.prepare = item => auth.prepareDirectMessage({ login: 'alice', toLogin: item.chatId, text: item.finalText });
  const q = x.open();
  const a = await q.enqueue(message('А'));
  const b = await q.enqueue(message('Б', 'carol'));
  const c = await q.enqueue(message('В', 'dave'));
  x.connect();
  await q.flush();
  await x.open().flush();
  assert.equal(x.rows.get(a.id).failure, 'DM_RECIPIENT_KEY');
  assert.equal(x.rows.get(c.id).failure, 'DM_RECIPIENT_KEY');
  assert.equal(x.rows.get(b.id).failed, undefined);
  assert.equal(x.sent.length, 0);
});

test('общий процент двух файлов, отмена активной передачи и перезапуск без отправки', { timeout: 3000 }, async () => {
  const x = setup(), progress = [];
  const started = Promise.withResolvers();
  x.store.file = (_, index) => index;
  x.options.changed = (_, status, value) => { if (status === 'uploading') progress.push(value); };
  x.options.upload = async (_, index, { onProgress, signal, saveCheckpoint }) => {
    onProgress({ processedBytes: 5 });
    if (!index) return { id: 'one' };
    await saveCheckpoint({ sourceId: 'two' });
    started.resolve();
    await new Promise((_, reject) => signal.addEventListener('abort', () => reject(signal.reason)));
  };
  const q = x.open();
  const item = await q.enqueue({ ...message('видео'), files: [{ size: 10 }, { size: 30 }] });
  x.connect();
  const sending = q.flush();
  await started.promise;
  assert.equal(await q.cancel(item.id), true);
  await sending;
  await x.open().flush();
  assert.ok(progress.includes(12) && progress.includes(37));
  assert.equal(x.sent.length, 0);
  assert.equal(x.rows.size, 0);
});

test('пока текст редактируют, подключение не отправляет старую версию и не нарушает порядок', async () => {
  const x = setup(), q = x.open();
  const a = await q.enqueue(message('первый'));
  await q.enqueue(message('второй'));
  await q.enqueue(message('третий', 'carol'));
  assert.ok(q.hold(a.id));
  x.connect();
  await q.flush();
  assert.deepEqual(x.sent.map(p => p.body), ['третий']);
  assert.ok(await q.edit(a.id, 'исправленный'));
  q.release(a.id);
  await x.open().flush();
  assert.deepEqual(x.sent.map(p => p.body), ['третий', 'исправленный', 'второй']);
});

test('нельзя изменить уже подписанную пару после потери подтверждения', async () => {
  const x = setup();
  x.options.send = async () => { throw Error('timeout'); };
  const q = x.open();
  const a = await q.enqueue(message('первая версия'));
  x.connect();
  await q.flush();
  assert.equal(q.hold(a.id), false);
  assert.equal(await q.edit(a.id, 'вторая версия'), false);
  assert.equal(x.rows.get(a.id).pair.body, 'первая версия');
});

test('семь временных сбоев останавливают только свой диалог, повтор сохраняет порядок', async () => {
  const x = setup();
  const send = x.options.send;
  let attempts = 0;
  x.options.send = async pair => {
    if (pair.body === 'А' && ++attempts <= 7) throw Error('timeout');
    return send(pair);
  };
  const q = x.open();
  const first = await q.enqueue(message('А'));
  await q.enqueue(message('Б'));
  x.connect();
  for (let i = 0; i < 8; i++) await q.flush();
  assert.equal(attempts, 7);
  assert.equal(await q.cancel(first.id), false);
  assert.equal(x.sent.length, 0);
  await q.retry(first.id);
  await q.flush();
  assert.deepEqual(x.sent.map(pair => pair.body), ['А', 'Б']);
});
