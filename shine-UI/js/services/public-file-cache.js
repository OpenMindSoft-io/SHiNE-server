import { readCachedFile, saveCachedFile } from './file-cache.js';
import { requestFile, readFileBlob } from './file-transport.js';
import { verifyPublicAttachment } from './file-preparation-service.js';

const pending = new Map();
function key(item) {
  return item?.sha256 || item?.pr ? `public:${item.sha256 || item.pr}:${item.size}` : '';
}

export async function cachedPublicBlob(item) {
  const saved = await readCachedFile(key(item));
  if (saved && await verifyPublicAttachment(saved.blob, item)) return saved.blob;
  return null;
}

export async function loadPublicBlob(item, url, category = 'documents') {
  const id = key(item);
  if (!id || url.startsWith('blob:')) return (await requestFile(url, { consume: readFileBlob })).value;
  const cached = await cachedPublicBlob(item);
  if (cached) return cached;
  const taskKey = id + ':' + (item.pr || '');
  if (!pending.has(taskKey)) {
    const task = requestFile(url, { consume: readFileBlob }).then(async ({ value }) => {
      if (!await verifyPublicAttachment(value, item)) throw new Error('Digest mismatch');
      await saveCachedFile(id, value, category);
      return value;
    }).finally(() => pending.delete(taskKey));
    pending.set(taskKey, task);
  }
  return pending.get(taskKey);
}
