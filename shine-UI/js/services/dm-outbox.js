// Временная ошибка оставляет сообщение в очереди. Отказ сервера требует решения пользователя.
function temporary(error) {
  const status = Number(error?.status || 0);
  if (status) return [408, 425, 429].includes(status) || status >= 500;
  return !error?.permanent && error?.name !== 'OperationError' && error?.name !== 'NotFoundError';
}

export function createDmOutbox({ store, isCurrent, canSend, prepare, upload, send, changed, confirmed }) {
  const items = new Map();
  const writing = new Map(), running = new Map(), activeIds = new Set();
  const uploads = new Map();
  const held = new Set();
  let loading, lastTime = 0, uploadSlot = Promise.resolve();

  function notify(item, status, result) {
    if (isCurrent()) changed(item, status, result);
  }

  function restore() {
    loading ??= store.list().then(rows => {
      for (const item of rows) {
        lastTime = Math.max(lastTime, item.createdAt);
        items.set(item.id, item);
        notify(item, item.failed ? 'failed' : 'waiting');
      }
    }).catch(error => { loading = null; throw error; });
    return loading;
  }

  function enqueue(data, files = []) {
    const task = (writing.get(data.chatId) || Promise.resolve()).then(async () => {
      await restore();
      if (!isCurrent()) throw new Error('DM profile changed');
      lastTime = Math.max(Date.now(), lastTime + 1);
      const item = await store.add({ ...data, id: crypto.randomUUID(), createdAt: lastTime }, files);
      items.set(item.id, item);
      notify(item, 'waiting');
      return item;
    });
    const settled = task.catch(() => {});
    writing.set(data.chatId, settled);
    settled.then(() => {
      if (writing.get(data.chatId) === settled) writing.delete(data.chatId);
    });
    return task;
  }

  function forget(item) {
    held.delete(item.id);
    items.delete(item.id);
    notify(item, 'removed');
  }

  async function save(item, changes) {
    const saved = await store.update({ ...item, ...changes });
    if (!saved) forget(item);
    else items.set(item.id, saved);
    return saved;
  }

  async function attempt(initial) {
    let item = initial;
    if (!await store.matches(item)) { forget(item); return; }
    if (!isCurrent() || !canSend()) return;
    if (item.pair && confirmed?.(item)) {
      await store.remove(item);
      forget(item);
      return;
    }
    let transfer;
    if ((item.files?.length || 0) > (item.uploaded?.length || 0)) {
      transfer = { controller: new AbortController() };
      transfer.done = new Promise(resolve => { transfer.finish = resolve; });
      uploads.set(item.id, transfer);
    } else notify(item, 'sending');
    const signal = transfer?.controller.signal;
    const total = item.files?.reduce((sum, file) => sum + (file.size || 0), 0);
    let lastPercent = -1;
    // Не повторяем успешно завершённые загрузки, даже если сеть пропала на следующем файле.
    let networkStep = false;
    try {
      while ((item.uploaded?.length || 0) < (item.files?.length || 0)) {
        const uploaded = item.uploaded || [];
        const previous = item.files.slice(0, uploaded.length).reduce((sum, file) => sum + (file.size || 0), 0);
        const onProgress = ({ processedBytes }) => {
          const percent = total ? Math.min(99, Math.floor(100 * (previous + processedBytes) / total)) : 0;
          if (!signal.aborted && percent > lastPercent) {
            lastPercent = percent;
            notify(item, 'uploading', percent);
          }
        };
        onProgress({ processedBytes: 0 });
        networkStep = true;
        const attachment = await upload(item, await store.file(item, uploaded.length), {
          signal, onProgress,
          async saveCheckpoint(checkpoint) {
            signal.throwIfAborted();
            networkStep = false;
            const saved = await save(item, { checkpoint });
            if (!saved || !isCurrent()) throw new Error('DM upload superseded');
            item = saved;
            networkStep = true;
            signal.throwIfAborted();
          },
        });
        signal.throwIfAborted();
        networkStep = false;
        item = await save(item, { uploaded: [...uploaded, attachment], checkpoint: null });
        signal.throwIfAborted();
        if (!item || !isCurrent()) return;
        if (!canSend()) { notify(item, 'waiting'); return; }
      }
      if (transfer) {
        uploads.delete(initial.id);
        transfer.finish();
        notify(item, 'sending');
      }
      if (!item.pair) {
        networkStep = true;
        const pair = await prepare(item);
        networkStep = false;
        // Сначала фиксируем оба подписанных пакета, потом разрешаем первый SendMessagePair.
        item = await save(item, { pair });
        if (!item || !isCurrent()) return;
      }
      if (!isCurrent() || !canSend()) { notify(item, 'waiting'); return; }
      if (!initial.pair) notify(item, 'sending');
      networkStep = true;
      const result = await send(item.pair);
      networkStep = false;
      await store.remove(item);
      items.delete(item.id);
      notify(item, 'accepted', result);
    } catch (error) {
      if (signal?.aborted) return;
      if (!networkStep) {
        if (item) notify(item, 'waiting');
        throw error;
      }
      const attempts = (item.attempts || 0) + 1;
      if (temporary(error) && attempts < 7) {
        item = await save(item, { attempts });
        if (item) notify(item, 'waiting');
        return;
      }
      const failure = ['DM_RECIPIENT_KEY', 'DM_SENDER_KEY'].includes(error?.code) ? error.code : '';
      item = await save(item, { failed: true, failure });
      if (item) notify(item, 'failed', error);
    } finally {
      if (uploads.delete(initial.id)) transfer.finish();
    }
  }

  async function drain(chatId) {
    for (const item of items.values()) {
      if (!isCurrent() || !canSend()) break;
      if (item.chatId !== chatId) continue;
      if (item.failed && !confirmed?.(item)) break;
      if (held.has(item.id)) break;
      const run = async () => {
        if (held.has(item.id) || items.get(item.id) !== item || !isCurrent() || !canSend()) return;
        activeIds.add(item.id);
        try { await attempt(item); }
        finally { activeIds.delete(item.id); }
      };
      // Один буфер большого файла за раз. Текстовые диалоги не занимают этот слот.
      if ((item.files?.length || 0) > (item.uploaded?.length || 0)) {
        const job = uploadSlot.then(run);
        uploadSlot = job.catch(() => {});
        await job;
      } else {
        await run();
      }
      if (items.has(item.id)) break;
    }
  }

  async function flush(onlyChat) {
    await restore();
    const pending = () => [...items.values()].filter(item =>
      (!item.failed || confirmed?.(item)) && (!onlyChat || item.chatId === onlyChat));
    const chats = new Set(pending().map(item => item.chatId));
    await Promise.all([...chats].map(chatId => {
      if (!running.has(chatId)) {
        const locks = globalThis.navigator?.locks;
        const key = 'shine-dm-send:' + JSON.stringify([store.owner, chatId]);
        const job = locks ? locks.request(key, () => drain(chatId)) : drain(chatId);
        running.set(chatId, job.finally(() => running.delete(chatId)));
      }
      return running.get(chatId);
    }));
    return pending().length > 0;
  }

  async function cancel(id) {
    if (!isCurrent()) return false;
    const transfer = uploads.get(id);
    if (transfer) {
      transfer.controller.abort();
      await transfer.done;
    } else if (activeIds.has(id)) return false;
    const item = items.get(id);
    if (!item || item.pair || !isCurrent()) return false;
    if (!await store.remove(item)) return false;
    forget(item);
    return true;
  }

  function hold(id) {
    const item = items.get(id);
    // Подписанная пара уже могла дойти до сервера, даже если его ответ потерялся.
    if (!isCurrent() || !item || item.pair || item.voice || activeIds.has(id) || held.has(id)) return false;
    held.add(id);
    return true;
  }

  async function edit(id, finalText) {
    const item = items.get(id);
    if (!held.has(id) || !isCurrent() || !item || item.pair || !finalText.trim()) return false;
    const saved = await save(item, { finalText, failed: false, attempts: 0, failure: '' });
    if (!saved) return false;
    notify(saved, 'waiting');
    return true;
  }

  async function retry(id) {
    const item = items.get(id);
    if (!item?.failed || !isCurrent() || held.has(id)) return;
    const saved = await save(item, { failed: false, attempts: 0, failure: '' });
    if (saved) notify(saved, 'waiting');
  }

  function pendingChats() {
    return new Set([...items.values()].filter(item => !item.failed || confirmed?.(item)).map(item => item.chatId));
  }

  return { restore, enqueue, flush, retry, cancel, pendingChats, hold, edit, release: id => held.delete(id) };
}
