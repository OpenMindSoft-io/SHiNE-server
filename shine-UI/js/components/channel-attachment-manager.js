import { openArweaveAttachmentManager, addArweaveAttachmentToHistory } from './arweave-attachment-manager.js';
import { buildArweaveDataUrl, sha256HexFromArrayBuffer } from '../services/arweave-file-service.js';
import { preparePublicFile, PIECES_THRESHOLD, verifyPublicAttachment } from '../services/file-preparation-service.js';
import { normalizeAttachment } from '../services/attachment-format.js';
import { state } from '../state.js';

// Keep the channel and avatar entry points on the same Arweave picker. Older
// history rows and TX ID imports may only carry SHA-256, while current public
// references also require a Pieces Root.
export async function openChannelAttachmentManager({
  login,
  storagePwd = '',
  gateway = '',
  selectedTxIds = [],
  signal = null,
  mode = 'attachment',
  deferUpload = false,
} = {}) {
  const purpose = mode === 'avatar' ? 'avatar' : 'attachment';
  const item = await openArweaveAttachmentManager({
    login,
    storagePwd: storagePwd || state.session.storagePwdInMemory,
    gateway,
    selectedTxIds,
    signal,
    mode: purpose,
    deferUpload: deferUpload && purpose === 'attachment',
  });
  if (!item || signal?.aborted) return null;
  if (item.localFile) return item;
  const needsRoot = purpose === 'avatar' || item.size > PIECES_THRESHOLD;
  if (item.sha256 && (!needsRoot || item.pr)) {
    return { ...normalizeAttachment(item), pr: needsRoot ? item.pr : '', purpose };
  }

  const response = await fetch(buildArweaveDataUrl({ gateway, txId: item.ar }), { cache: 'no-store', signal });
  if (!response.ok) throw new Error(`Не удалось скачать файл Arweave (${response.status})`);
  const blob = await response.blob();
  if (!await verifyPublicAttachment(blob, item)) throw new Error('File verification failed');
  const sha256 = item.sha256 || await sha256HexFromArrayBuffer(await blob.arrayBuffer());
  const file = new File([blob], item.name, { type: blob.type || 'application/octet-stream' });
  const prepared = await preparePublicFile(file, { includeRoot: needsRoot && !item.pr });
  const complete = { ...item, sha256, pr: needsRoot ? item.pr || prepared.pr : '', mm: item.mm || prepared.mm, purpose };
  await addArweaveAttachmentToHistory(login, complete);
  return { ...normalizeAttachment(complete), purpose };
}

// Replace each draft slot immediately after acceptance. A cancelled later
// dialog leaves earlier IDs intact for the next submit, without another POST.
export async function uploadDraftFiles(items, options, onAccepted, open = openArweaveAttachmentManager) {
  for (let i = 0; i < items.length; i++) {
    const item = items[i];
    if (options.signal?.aborted) return false;
    if (item.ar) continue;
    if (!item.localFile) throw new Error('Missing local file');
    const uploaded = await open({
      ...options, initialFile: item.localFile, initialSha256: item.sha256, initialPrepared: item.prepared,
      initialName: item.name, fixedFile: true, allowHistorySelection: false, allowExistingTxInput: false,
    });
    if (!uploaded?.ar || options.signal?.aborted) return false;
    const saved = normalizeAttachment(uploaded);
    if (saved.sha256 !== item.sha256 || saved.size !== item.size || saved.pr !== item.prepared.pr) {
      throw new Error('Uploaded file differs from selection');
    }
    items[i] = saved;
    onAccepted();
  }
  return !options.signal?.aborted;
}
