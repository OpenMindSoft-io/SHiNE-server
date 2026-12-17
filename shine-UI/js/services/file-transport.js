// Download transport only. Canonical URLs and upload signatures never change.
export const FILE_HEDGE_MS = 3000;
const HEADER_TIMEOUT_MS = 15000;
const BODY_IDLE_MS = 20000;
const MEDIA_IDLE_MS = 12000;
const RETEST_MS = 60000;
const FAILURE_LIMIT = 3;
const pairs = new Map();
const MODE_KEY = 'shine.fileTransportMode';
let mode = 'auto';
try { mode = localStorage.getItem(MODE_KEY) || 'auto'; } catch { /* private mode / tests */ }
if (!['auto', 'primary', 'fallback'].includes(mode)) mode = 'auto';
export const getFileTransportMode = () => mode;
export function setFileTransportMode(value) {
  if (!['auto', 'primary', 'fallback'].includes(value)) throw new Error('Invalid file transport mode');
  mode = value;
  try { localStorage.setItem(MODE_KEY, value); } catch { /* optional persistence */ }
  pairs.clear();
}
export function clearFileTransportState() { pairs.clear(); }
// Only the app-wide transport owns these listeners. No polling in background.
if (typeof window !== 'undefined' && window.addEventListener) {
  window.addEventListener('online', clearFileTransportState);
  window.addEventListener('offline', clearFileTransportState);
  globalThis.navigator?.connection?.addEventListener?.('change', clearFileTransportState);
}

// Only canonical SHiNE R2 object URLs, not arbitrary URLs, legacy /files, Arweave,
// blob URLs or signed PUT links. Only the canonical hostname/path shape is recognized.
export function fileEndpointPair(input) {
  let url;
  try { url = new URL(input); } catch { return null; }
  const match = /^(dm-files|files)(-2)?\.([a-z0-9-]+(?:\.[a-z0-9-]+)+)$/i.exec(url.hostname);
  if (!match || url.protocol !== 'https:' || url.port || url.username || url.password
      || url.search || url.hash || !/^\/[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(url.pathname)) return null;
  const base = `${match[1]}.${match[3]}`;
  const primary = `https://${base}${url.pathname}`;
  const fallback = `https://${match[1]}-2.${match[3]}${url.pathname}`;
  return { key: base, primary, fallback };
}
function pairState(pair) {
  if (!pairs.has(pair.key)) pairs.set(pair.key, { failures: new Map(), preferUntil: 0 });
  return pairs.get(pair.key);
}
export function fileCandidates(input) {
  const pair = fileEndpointPair(input);
  if (!pair) return [input];
  if (mode === 'primary') return [pair.primary];
  if (mode === 'fallback') return [pair.fallback];
  const state = pairState(pair);
  const now = Date.now();
  if (state.preferUntil > now) return [pair.fallback, pair.primary];
  // After cooldown one real request tries primary; avoid a burst of probes.
  if (state.preferUntil) state.preferUntil = now + RETEST_MS;
  return [pair.primary, pair.fallback];
}
function recordSuccess(url, failedPrimary = false) {
  const pair = fileEndpointPair(url);
  if (!pair || mode !== 'auto') return;
  const state = pairState(pair);
  if (url === pair.primary) {
    state.failures.delete(pair.primary);
    if (state.preferUntil) { state.failures.clear(); state.preferUntil = 0; }
  } else if (failedPrimary) {
    const now = Date.now();
    for (const [object, time] of state.failures) if (now - time > RETEST_MS) state.failures.delete(object);
    state.failures.set(pair.primary, now);
    if (state.failures.size >= FAILURE_LIMIT && state.preferUntil <= now) state.preferUntil = now + RETEST_MS;
  }
}
export function isRetryableFileStatus(status) {
  return status === 401 || status === 403 || status === 408 || status >= 500;
}
export class FileHttpError extends Error {
  constructor(status) { super(`File HTTP ${status}`); this.status = status; }
}
function retryable(error) { return !error.status || isRetryableFileStatus(error.status); }

// Read response headers with a bounded hedge. Cancel losing request immediately
// after a usable response; never download two complete copies of a large file.
async function chooseResponse(candidates, init, hedgeMs) {
  const controllers = new Map();
  const errors = new Map();
  let timer;
  let finished = false;
  return new Promise((resolve, reject) => {
    const cleanup = (winner) => {
      finished = true; clearTimeout(timer);
      init.signal?.removeEventListener('abort', abort);
      for (const [url, controller] of controllers) if (url !== winner) controller.abort();
    };
    const abort = () => { cleanup(); reject(init.signal?.reason || new DOMException('Aborted', 'AbortError')); };
    const start = (url) => {
      if (finished || !url || controllers.has(url)) return;
      const controller = new AbortController(); controllers.set(url, controller);
      const timeout = setTimeout(() => controller.abort(new Error('File response timeout')), HEADER_TIMEOUT_MS);
      controller.signal.addEventListener('abort', () => clearTimeout(timeout), { once: true });
      Promise.resolve().then(() => fetch(url, {
        ...init, signal: controller.signal, credentials: 'omit', referrerPolicy: 'no-referrer',
      })).then((response) => {
        if (!response.ok) {
          void response.body?.cancel().catch(() => {});
          throw new FileHttpError(response.status);
        }
        if (finished) { void response.body?.cancel().catch(() => {}); return; }
        if (response.status !== 200 && !(response.status === 206 && new Headers(init.headers).has('Range'))) {
          void response.body?.cancel().catch(() => {});
          throw new Error(`Unexpected file response HTTP ${response.status}`);
        }
        const primary = fileEndpointPair(url)?.primary;
        const failedPrimary = url !== primary && Boolean(primary && candidates[0] === primary && controllers.has(primary) &&
          (!errors.has(primary) || retryable(errors.get(primary))));
        cleanup(url);
        resolve({ url, response, controller, failedPrimary });
      }).catch((error) => {
        if (finished) return;
        errors.set(url, error);
        const pair = fileEndpointPair(url);
        const missingRelay = candidates.length > 1 && url === pair?.fallback && [404, 410].includes(error.status);
        if (!retryable(error) && !missingRelay && url === candidates[0]) { cleanup(); reject(error); return; }
        if (candidates.length > 1) start(candidates[1]);
        if (errors.size === candidates.length) { cleanup(); reject(errors.get(candidates[0]) || error); }
      }).finally(() => clearTimeout(timeout));
    };
    if (init.signal?.aborted) { abort(); return; }
    init.signal?.addEventListener('abort', abort, { once: true });
    start(candidates[0]);
    if (candidates.length > 1) timer = setTimeout(() => start(candidates[1]), hedgeMs);
  });
}

// Consume a response with a per-read idle timeout, not a total download timeout.
// This also catches the case where a CDN sends headers/initial bytes and stalls.
async function readFileChunks(response, controller, idleMs = BODY_IDLE_MS) {
  if (!response.body?.getReader) { const bytes = new Uint8Array(await response.arrayBuffer()); return { chunks: [bytes], size: bytes.byteLength }; }
  const reader = response.body.getReader();
  const chunks = []; let size = 0;
  try {
    while (true) {
      let timer;
      let result;
      try {
        result = await Promise.race([reader.read(), new Promise((_, reject) => {
          timer = setTimeout(() => { controller.abort(); reject(new Error('File body idle timeout')); }, idleMs);
        })]);
      } finally { clearTimeout(timer); }
      if (result.done) break;
      chunks.push(result.value); size += result.value.byteLength;
    }
    return { chunks, size };
  } catch (error) {
    void reader.cancel().catch(() => {});
    throw error;
  } finally { reader.releaseLock(); }
}
export async function readFileBytes(response, controller) {
  const { chunks, size } = await readFileChunks(response, controller);
  if (chunks.length === 1) return chunks[0];
  const bytes = new Uint8Array(size); let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  return bytes;
}
export async function readFileBlob(response, controller) {
  const { chunks } = await readFileChunks(response, controller);
  // Download-only blob: never make an untrusted upstream HTML/SVG executable on the PWA origin.
  return new Blob(chunks, { type: 'application/octet-stream' });
}

// consume runs only on the winner. If its body fails, try the other origin once.
// Cryptographic validation belongs to the caller, outside this transport.
export async function requestFile(input, { consume = null, hedgeMs = FILE_HEDGE_MS, ...init } = {}) {
  const candidates = fileCandidates(input);
  if (!fileEndpointPair(input)) {
    const response = await fetch(input, init);
    if (!response.ok) throw new FileHttpError(response.status);
    return { url: input, value: consume ? await consume(response, new AbortController()) : response };
  }
  if (!['GET', 'HEAD'].includes(String(init.method || 'GET').toUpperCase())) throw new Error('Download transport is read-only');
  let winner = await chooseResponse(candidates, init, hedgeMs);
  let bodyFailedPrimary = false;
  for (;;) {
    const abort = () => winner.controller.abort(init.signal?.reason);
    init.signal?.addEventListener('abort', abort, { once: true });
    try {
      if (init.signal?.aborted) { abort(); throw init.signal.reason; }
      const value = consume ? await consume(winner.response, winner.controller) : winner.response;
      recordSuccess(winner.url, winner.failedPrimary || bodyFailedPrimary);
      return { url: winner.url, value };
    } catch (error) {
      winner.controller.abort();
      const other = candidates.find((candidate) => candidate !== winner.url);
      if (!other || bodyFailedPrimary || candidates.length === 1 || init.signal?.aborted || !retryable(error)) throw error;
      bodyFailedPrimary = winner.url === fileEndpointPair(input).primary;
      // Restrict body retry even when the first winner was fallback.
      candidates.splice(0, candidates.length, other);
    } finally { init.signal?.removeEventListener('abort', abort); }
    winner = await chooseResponse(candidates, init, hedgeMs);
  }
}

// Native img/video: preserve browser caching, lazy loading, Range and streaming.
// Native error events have no HTTP status; probe only on error, not every image.
const lazyMedia = new Map();
let visibilityObserver;
let removalObserver;
function removeLazy(element) {
  lazyMedia.delete(element); visibilityObserver?.unobserve(element);
  if (!lazyMedia.size) {
    visibilityObserver?.disconnect(); removalObserver?.disconnect();
    visibilityObserver = null; removalObserver = null;
  }
}
function onVisible(element, callback) {
  if (typeof IntersectionObserver !== 'function') { callback(); return () => {}; }
  visibilityObserver ||= new IntersectionObserver((entries) => {
    for (const entry of entries) if (entry.isIntersecting) {
      const fn = lazyMedia.get(entry.target); removeLazy(entry.target); fn?.();
    }
  });
  lazyMedia.set(element, callback); visibilityObserver.observe(element);
  if (!removalObserver && typeof MutationObserver === 'function' && globalThis.document?.documentElement) {
    removalObserver = new MutationObserver(() => {
      for (const node of lazyMedia.keys()) if (!node.isConnected) removeLazy(node);
    });
    removalObserver.observe(document.documentElement, { childList: true, subtree: true });
  }
  return () => removeLazy(element);
}
export function bindFileMedia(element, input, { onLoad = null, onError = null, onSource = null, isActive = () => true } = {}) {
  const candidates = fileCandidates(input);
  const pair = fileEndpointPair(input);
  const video = element.tagName === 'VIDEO';
  let index = 0; let timer; let stopVisible = () => {}; let changing = false; let failedPrimary = false;
  let disposed = false; let loaded = false; let resume = null; let successGeneration = 0;
  let playIntent = video && (element.autoplay || !element.paused);
  const active = () => !disposed && isActive();
  const clear = () => { clearTimeout(timer); stopVisible(); };
  const arm = () => {
    clearTimeout(timer);
    if (pair && candidates.length > 1 && active()) timer = setTimeout(() => void fail(true), MEDIA_IDLE_MS);
  };
  const good = () => {
    if (!active()) return;
    clear(); loaded = true; successGeneration += 1;
    if (pair) recordSuccess(candidates[index], failedPrimary);
    if (video && resume) {
      const previous = resume; resume = null;
      try { element.currentTime = previous.time; } catch { /* metadata not seekable */ }
      if (previous.playing) element.play()?.catch(() => {});
    }
    onLoad?.(candidates[index]);
  };
  const fail = async (timedOut = false) => {
    if (!active() || changing) return;
    clear(); changing = true;
    const previous = candidates[index];
    const generation = successGeneration;
    if (!pair || index + 1 >= candidates.length || (video && element.error?.code === 3)) {
      stop(); if (timedOut) element.removeAttribute('src'); onError?.(previous); return;
    }
    let networkFailure = timedOut || (video && element.error?.code === 2);
    if (!timedOut) {
      // HEAD distinguishes an expired/missing object from transport failure. It
      // cannot guarantee that GET or Range works, so try the alternate otherwise.
      const controller = new AbortController();
      const timeout = setTimeout(() => controller.abort(), FILE_HEDGE_MS);
      try {
        const response = await fetch(previous, { method: 'HEAD', signal: controller.signal,
          credentials: 'omit', referrerPolicy: 'no-referrer', cache: 'no-store' });
        if (response.status === 429 || ([404, 410].includes(response.status) && previous === pair.primary)) {
          if (active() && generation === successGeneration) { stop(); onError?.(previous); } else changing = false; return;
        }
        networkFailure ||= isRetryableFileStatus(response.status);
      } catch { networkFailure = true; }
      finally { clearTimeout(timeout); }
    }
    if (!active() || generation !== successGeneration) { changing = false; return; }
    failedPrimary = networkFailure && previous === pair.primary;
    if (video) resume = { time: Number(element.currentTime || 0), playing: !element.paused || playIntent };
    index += 1; changing = false; loaded = false;
    start();
  };
  const onErrorEvent = () => void fail(false);
  const progress = () => { if (!loaded || (video && !element.paused && element.readyState < 3)) arm(); else clearTimeout(timer); };
  const waiting = () => { if (!element.paused) arm(); };
  const play = () => { playIntent = true; };
  const pause = () => { if (loaded) { clearTimeout(timer); if (!element.error && !changing) playIntent = false; } };
  const start = () => {
    if (!active()) return;
    onSource?.(candidates[index]);
    element.src = candidates[index];
    if (pair && element.loading === 'lazy' && !video) stopVisible = onVisible(element, arm);
    else arm();
  };
  element.addEventListener(video ? 'loadedmetadata' : 'load', good);
  element.addEventListener('error', onErrorEvent);
  if (video) {
    for (const event of ['progress', 'playing', 'canplay']) element.addEventListener(event, progress);
    for (const event of ['waiting', 'stalled']) element.addEventListener(event, waiting);
    element.addEventListener('play', play);
    element.addEventListener('pause', pause);
  }
  const stop = () => {
    disposed = true; clear();
    element.removeEventListener(video ? 'loadedmetadata' : 'load', good);
    element.removeEventListener('error', onErrorEvent);
    if (video) {
      for (const event of ['progress', 'playing', 'canplay']) element.removeEventListener(event, progress);
      for (const event of ['waiting', 'stalled']) element.removeEventListener(event, waiting);
      element.removeEventListener('play', play);
      element.removeEventListener('pause', pause);
    }
  };
  start();
  return stop;
}
