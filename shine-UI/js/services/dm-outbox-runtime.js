import { state, authService, addSignedMessageToChat, getChatMessages, updateDmOutboxRow } from '../state.js';
import { createDmOutbox } from './dm-outbox.js';
import { createDmOutboxStore } from './dm-outbox-store.js';
import { encryptAndUploadDmFile } from './dm-file-service.js';
import { buildDmFileTechBlock } from './dm-tech-blocks.js';
import { dmTextOverflow } from './auth-service.js';
import { invalidateDmListSnapshot } from './dm-list-snapshot.js';
import { showToast } from './channels-ux.js';
import { t } from '../i18n/index.js';

let active;

function reportStorageError() {
  showToast(t('screens.chat_view.outbox_storage'), { kind: 'error', timeoutMs: 5000 });
}

function confirmed(item) {
  return item.pair && getChatMessages(item.chatId).some(row =>
    row.from === 'out' && row.baseKey === item.pair.localBaseKey
      && Number(row.revisionTimeMs || 0) >= (item.revision?.revisionTimeMs || 0));
}

function changed(item, status, result) {
  const { chatId, pair } = item;
  if (status === 'accepted') {
    const parsed = authService.parseSignedMessageBlob(pair.outgoingBlobB64);
    updateDmOutboxRow(item, 'removed');
    addSignedMessageToChat({
      chatId, from: 'out', messageType: 2, text: pair.finalText,
      messageKey: result.outgoingKey || parsed.messageKey, baseKey: pair.localBaseKey,
      rawBlobB64: pair.outgoingBlobB64, revisionTimeMs: parsed.revisionTimeMs,
      deliveryState: result.deliveryState || 'accepted',
    });
    invalidateDmListSnapshot(state.session.login);
    window.dispatchEvent(new CustomEvent('shine-unread-state-updated', { detail: { chatId } }));
  } else {
    const progressOnly = status === 'uploading' && getChatMessages(chatId)
      .some(row => row.outboxId === item.id && row.deliveryState === 'uploading');
    updateDmOutboxRow(item, confirmed(item) ? 'removed' : status, result);
    if (progressOnly) {
      window.dispatchEvent(new CustomEvent('shine-dm-upload-progress', {
        detail: { chatId, id: item.id, percent: result },
      }));
      return;
    }
  }
  window.dispatchEvent(new CustomEvent('shine-dm-delivery-updated', { detail: { chatId } }));
}

function createRuntime() {
  const { login, storagePwdInMemory: password, sessionId } = state.session;
  const server = authService.serverUrl;
  const store = createDmOutboxStore({ password });
  const isCurrent = () => active === runtime && state.session.isAuthorized
    && state.session.login === login && state.session.sessionId === sessionId
    && state.session.storagePwdInMemory === password
    && authService.serverUrl === server && (!authService.currentLogin || authService.currentLogin === login);
  const canSend = () => state.session.isServerAuthorized && authService.ws.isSessionReady();
  const queue = createDmOutbox({
    store, isCurrent, canSend, changed, confirmed,
    async upload(item, file, { saveCheckpoint, signal, onProgress }) {
      const attachment = await encryptAndUploadDmFile({
        file, login, sessionId, wsUrl: server, kind: item.voice ? 'voice' : 'file',
        durationMs: item.voice?.durationMs,
        sourceId: item.id + '/' + (item.uploaded?.length || 0),
        checkpoint: item.checkpoint, saveCheckpoint, signal, onProgress,
      });
      return item.voice ? { ...attachment, waveform: item.voice.waveform } : attachment;
    },
    async prepare(item) {
      const blocks = (item.uploaded || []).map(buildDmFileTechBlock).join('');
      const finalText = (item.replyBlock || '') + blocks + item.finalText;
      const count = dmTextOverflow(finalText);
      if (count) throw Object.assign(new Error(t('screens.chat_view.too_long', { count })), { permanent: true });
      const pair = await authService.prepareDirectMessage({
        login, toLogin: item.chatId, storagePwd: password, text: finalText,
        timeMs: item.createdAt, ...item.revision,
      });
      return { ...pair, finalText };
    },
    async send(pair) {
      const result = await authService.sendPreparedDirectMessage(pair);
      if (!result?.outgoingKey) throw new Error('DM_ACK_MISSING');
      return result;
    },
  });

  const timers = new Map(), delays = new Map();
  function schedule(chatId, ms) {
    clearTimeout(timers.get(chatId));
    timers.set(chatId, setTimeout(() => wake(chatId), ms));
  }
  async function wake(chatId) {
    if (!isCurrent()) return;
    clearTimeout(timers.get(chatId));
    timers.delete(chatId);
    try {
      if (!chatId) {
        await queue.restore();
        for (const id of queue.pendingChats()) void wake(id);
        return;
      }
      if (!canSend()) return;
      const pending = await queue.flush(chatId);
      if (!isCurrent()) return;
      if (!pending || !canSend()) { delays.delete(chatId); return; }
      const delay = delays.get(chatId) || 2000;
      schedule(chatId, delay);
      delays.set(chatId, Math.min(delay * 2, 60000));
    } catch {
      if (isCurrent()) {
        reportStorageError();
        schedule(chatId, 60000);
      }
    }
  }

  const runtime = { queue, wake, isCurrent, stop: () => timers.forEach(timer => clearTimeout(timer)) };
  return runtime;
}

export function stopDmOutbox() {
  active?.stop();
  active = null;
  window.removeEventListener('online', resumeDmOutbox);
  window.removeEventListener('pageshow', resumeDmOutbox);
}

export function resumeDmOutbox() {
  void active?.wake();
}

export function startDmOutbox() {
  if (!state.session.isAuthorized || state.session.isLocalDemo || !state.session.storagePwdInMemory) return;
  if (!active?.isCurrent()) {
    stopDmOutbox();
    active = createRuntime();
    window.addEventListener('online', resumeDmOutbox);
    window.addEventListener('pageshow', resumeDmOutbox);
  }
  return active.wake();
}

export async function enqueueDm(data, files = []) {
  if (!active?.isCurrent()) startDmOutbox();
  if (!active?.isCurrent()) throw new Error(t('remaining.share.error_session'));
  const runtime = active;
  const item = await runtime.queue.enqueue(data, files);
  void runtime.wake(item.chatId);
  return item;
}

export function beginQueuedDmEdit(id) {
  const runtime = active;
  if (!runtime?.isCurrent() || !runtime.queue.hold(id)) return null;
  return {
    save: text => runtime.queue.edit(id, text),
    release() {
      if (runtime.queue.release(id) && runtime.isCurrent()) void runtime.wake();
    },
  };
}

export async function changeQueuedDm(id, retry) {
  if (!active?.isCurrent()) return;
  try {
    if (retry) await active.queue.retry(id);
    else if (!await active.queue.cancel(id)) return false;
    resumeDmOutbox();
    return true;
  } catch { reportStorageError(); }
}
