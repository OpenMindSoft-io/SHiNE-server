// Запись голосового в личной переписке.
// Удержание микрофона — запись; отпустил — отправка; влево — микрофон едет за пальцем и в зоне отмены
// падает в корзину, а отпущенный на полпути возвращается, и запись идёт дальше сама; вверх — замок, в котором
// есть пауза с прослушиванием, удаление и отправка. Короткий тап только подсказывает.
// Модуль — единственный владелец микрофона, MediaRecorder, анализатора громкости и панели
// записи. Видом кнопки и загрузкой файла владеет страница чата: она передаёт сюда события
// указателя и получает готовый файл через onRecorded; отсюда кнопку только двигают.
import { th } from '../i18n/index.js';
import {
  WAVEFORM_POINTS, compressLevels, encodeWaveform, fillWaveformBars, resampleWaveform, rmsLevel,
} from './dm-voice-waveform.js';
import { iconHtml } from './ui-icon.js';

const TAP_MS = 400;
const LOCK_DISTANCE = 64;
const CANCEL_MIN = 90;
const CANCEL_MAX = 150;
const CANCEL_RATIO = 0.4;
// Отпустили микрофон, сдвинув его хотя бы на столько, — передумали отменять, а не отправляют.
const DRAG_BACK = 28;
// Столбик прослушивания вместе с зазором, px.
const PREVIEW_BAR_STEP = 5;
// Сколько ждать от браузера последний кусок записи перед прослушиванием, и шаг перемотки стрелками.
const FLUSH_MS = 500;
const SEEK_STEP_MS = 2000;
// Отсчёты громкости для поля wf: часто, чтобы волна в сообщении была точной.
const SAMPLE_MS = 50;
// Живая волна на экране идёт вдвое медленнее отсчётов: новый столбик раз в 110 мс,
// а между ними полоса едет плавно — без ряби от 20 скачков в секунду.
const LIVE_STEP_MS = 110;
const LIVE_BARS = 40;
const BAR_GROW_MS = 180;
const HALO_SMOOTHING = 0.2;
const TIP_MS = 2400;
const SNAP_MS = 380;
const RETURN_MS = 320;
const TRASH_MS = 1300;
const TOSS_MS = 460;
const DISSOLVE_DELAY_MS = 120;
const DISSOLVE_MS = 480;
const DUST_COUNT = 64;
// Доля пылинок, которые втягиваются в корзину; остальные разлетаются облаком.
const DUST_TO_TRASH = 0.3;
const MIME_CANDIDATES = ['audio/webm;codecs=opus', 'audio/ogg;codecs=opus', 'audio/mp4', 'audio/webm'];
// Голосу хватает 32 кбит/с (opus): по умолчанию браузер пишет ~128–170 кбит/с,
// и файлы выходят в 4–5 раз тяжелее без слышимой разницы для речи.
const VOICE_BITRATE = 32_000;
const IDLE_EVENT = 'shine-voice-recording-idle';
const AUDIO_CONSTRAINTS = {
  audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
  video: false,
};
const LIVE_STATES = new Set(['holding', 'locked', 'paused']);
const PANEL_STATES = new Set(['holding', 'locked', 'paused', 'cancelling']);
const PAUSE_LABELS = {
  pause: 'screens.chat_view.voice.pause',
  preview_play: 'screens.chat_view.voice.preview_play',
  preview_pause: 'screens.chat_view.voice.preview_pause',
};

const svg = (body, className = '') => `<svg${className ? ` class="${className}"` : ''} viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${body}</svg>`;
// Крышка корзины — отдельная группа: при удалении записи она откидывается и захлопывается.
const TRASH_SVG = svg('<g class="dm-voice-trash__lid"><path d="M4 7h16M9.5 7V4.8h5V7"/></g><path d="M6.5 7l.9 12.2a1.9 1.9 0 0 0 1.9 1.8h5.4a1.9 1.9 0 0 0 1.9-1.8L17.5 7M10 11v6M14 11v6"/>', 'dm-voice-trash');
// Дужка замка поднята, пока запись не закреплена.
const LOCK_SVG = svg('<path class="dm-voice-lock-icon__shackle" d="M8.5 11V8a3.5 3.5 0 0 1 7 0v3"/><rect x="5.5" y="11" width="13" height="9.5" rx="2.5"/>', 'dm-voice-lock-icon');
const CHEVRON_UP = svg('<path d="m7 14 5-5 5 5"/>', 'dm-voice-lock__arrow');
const CHEVRON_LEFT = svg('<path d="m14.5 6-6 6 6 6"/>');

const now = () => performance.now();

// Короткий mute бывает при переключении гарнитуры. Скрытая вкладка может заморозить таймер.
export function watchDmMicrophone(track, interrupt) {
  const graceMs = 400;
  let timer;
  const ended = () => interrupt(now());
  const muted = () => {
    const at = now();
    clearTimeout(timer);
    if (document.hidden) return interrupt(at);
    timer = setTimeout(() => {
      if (track.muted || now() - at > graceMs * 2) interrupt(at);
    }, graceMs);
  };
  track.addEventListener('ended', ended);
  track.addEventListener('mute', muted);
  return () => {
    clearTimeout(timer);
    track.removeEventListener('ended', ended);
    track.removeEventListener('mute', muted);
  };
}
const vibrate = (pattern) => {
  try { navigator.vibrate?.(pattern); } catch { /* вибрация есть не везде */ }
};
const prefersReducedMotion = () => Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches);
// RMS речи обычно 0.02–0.3: корень растягивает тихие звуки, чтобы живая волна не лежала плоско.
const displayLevel = (level) => Math.min(1, Math.sqrt(Math.max(0, level)) * 1.7);

function clock(ms) {
  const total = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`;
}

// Активные записи всех экземпляров. App не перерисовывает текущий экран, пока идёт запись
// или отправка голосового: иначе перемонтирование страницы оборвало бы её.
const activeRecorders = new Set();

export function isVoiceRecordingActive() {
  return activeRecorders.size > 0;
}

/** Колбэк вызывается, когда не осталось ни одной активной записи. Возвращает отписку. */
export function onVoiceRecordingIdle(callback) {
  window.addEventListener(IDLE_EVENT, callback);
  return () => window.removeEventListener(IDLE_EVENT, callback);
}

function markRecorderActive(owner, active) {
  const had = activeRecorders.has(owner);
  if (active) activeRecorders.add(owner);
  else activeRecorders.delete(owner);
  if (!had || active || activeRecorders.size) return;
  // Асинхронно: отложенная перерисовка не должна начаться посреди смены состояния записи.
  window.setTimeout(() => {
    if (!activeRecorders.size) window.dispatchEvent(new CustomEvent(IDLE_EVENT));
  }, 0);
}

/**
 * Что значит отпустить микрофон: короткий тап — подсказка; сдвинутый к отмене, но не дотянутый — запись
 * продолжается без рук; на своём месте — отправка.
 */
export function voiceReleaseAction({ heldMs, dragPx }) {
  if (heldMs < TAP_MS) return 'tip';
  return dragPx >= DRAG_BACK ? 'lock' : 'send';
}

function pickMimeType() {
  return MIME_CANDIDATES.find((mime) => globalThis.MediaRecorder?.isTypeSupported?.(mime)) || '';
}

function extensionFor(mime = '') {
  const value = String(mime).toLowerCase();
  if (value.includes('ogg')) return 'ogg';
  if (value.includes('mp4') || value.includes('m4a')) return 'm4a';
  return 'webm';
}

/**
 * @param {object} options
 * @param {HTMLFormElement} options.form   — панель ввода (здесь живут замок и подсказка)
 * @param {HTMLElement} options.bar        — капсула ввода (здесь живёт панель записи)
 * @param {HTMLElement} options.button     — кнопка микрофона: едет за пальцем и прячется, когда её «бросили» в корзину
 * @param {() => boolean} options.canStart — страница проверяет свои запреты и сама объясняет отказ
 * @param {(state: string) => void} options.onStateChange
 * @param {(result: {file: File, durationMs: number, waveform: string}) => Promise<void>} options.onRecorded
 * @param {(problem: {kind: 'unsupported'|'media'|'recorder'|'interrupted'|'preview'|'send', error?: unknown}) => void} options.onError
 */
export function createDmVoiceRecorder({ form, bar, button, canStart, onStateChange, onRecorded, onError }) {
  const panel = document.createElement('div');
  panel.className = 'dm-voice-panel';
  panel.hidden = true;
  // Точка записи и корзина делят одну ячейку: при удалении корзина появляется на месте точки
  // и ничего в панели не сдвигается.
  panel.innerHTML = `
    <span class="dm-voice-panel__lead">
      <span class="dm-voice-panel__dot" aria-hidden="true"></span>
      <button type="button" class="dm-voice-panel__btn dm-voice-panel__delete" aria-label="${th('screens.chat_view.voice.delete')}">${TRASH_SVG}</button>
    </span>
    <span class="dm-voice-panel__time">0:00</span>
    <span class="dm-voice-panel__wave" aria-hidden="true"><span class="dm-voice-panel__strip"></span></span>
    <span class="dm-voice-panel__preview" role="slider" tabindex="0" aria-valuemin="0" aria-valuemax="100" aria-label="${th('screens.chat_view.voice.preview_seek')}"><span class="dm-voice-wave"></span><span class="dm-voice-wave dm-voice-panel__played"></span></span>
    <span class="dm-voice-panel__slide" aria-hidden="true">${CHEVRON_LEFT}<span>${th('screens.chat_view.voice.slide_cancel')}</span></span>
    <button type="button" class="dm-voice-panel__btn dm-voice-panel__resume" aria-label="${th('screens.chat_view.voice.resume')}">${iconHtml('mic')}</button>
    <button type="button" class="dm-voice-panel__btn dm-voice-panel__pause"></button>
  `;
  const deleteBtn = panel.querySelector('.dm-voice-panel__delete');
  const dotEl = panel.querySelector('.dm-voice-panel__dot');
  const timeEl = panel.querySelector('.dm-voice-panel__time');
  const waveEl = panel.querySelector('.dm-voice-panel__wave');
  const stripEl = panel.querySelector('.dm-voice-panel__strip');
  const previewEl = panel.querySelector('.dm-voice-panel__preview');
  const resumeBtn = panel.querySelector('.dm-voice-panel__resume');
  const pauseBtn = panel.querySelector('.dm-voice-panel__pause');

  const lock = document.createElement('div');
  lock.className = 'dm-voice-lock';
  lock.hidden = true;
  lock.setAttribute('aria-hidden', 'true');
  lock.innerHTML = `${LOCK_SVG}${CHEVRON_UP}`;

  const tip = document.createElement('div');
  tip.className = 'dm-voice-tip';
  tip.setAttribute('role', 'status');

  bar.insertBefore(panel, bar.querySelector('.dm-field'));
  form.append(lock, tip);

  let state = 'idle';
  let rec = null;
  let session = 0;
  let destroyed = false;
  let audioCtx = null;
  let frame = 0;
  let pointerId = null;
  let startX = 0;
  let startY = 0;
  let pressedAt = 0;
  let released = false;
  let lastClock = '';
  let tipTimer = 0;
  let snapTimer = 0;
  let returnTimer = 0;
  let escBound = false;
  let effect = null;
  let barStep = 0;
  let preview = null;
  let previewFrame = 0;
  const owner = {};

  const canPause = () => typeof rec?.recorder?.pause === 'function' && typeof rec?.recorder?.resume === 'function';

  // Одна кнопка: пишем — «пауза», на паузе — «прослушать», во время прослушивания — снова «пауза».
  function syncPauseButton() {
    const playing = Boolean(preview && !preview.paused);
    const view = state !== 'paused' ? 'pause' : (playing ? 'preview_pause' : 'preview_play');
    pauseBtn.hidden = state !== 'paused' && !canPause();
    resumeBtn.hidden = rec?.recorder.state === 'inactive' || rec?.track.readyState === 'ended';
    if (pauseBtn.dataset.view === view) return;
    pauseBtn.dataset.view = view;
    pauseBtn.innerHTML = view === 'preview_play' ? iconHtml('play', true) : iconHtml('pause');
    pauseBtn.setAttribute('aria-label', th(PAUSE_LABELS[view]));
  }

  /** Кнопка едет за пальцем. Сдвиг — отдельным свойством translate: увеличение при удержании живёт в transform. */
  function dragButton(dragPx) {
    button.classList.toggle('is-dragged', dragPx > 0);
    if (dragPx > 0) {
      button.style.translate = `${-dragPx}px 0`;
      button.style.setProperty('--drag', Math.min(1, dragPx / cancelDistance()).toFixed(3));
    } else {
      button.style.removeProperty('translate');
      button.style.removeProperty('--drag');
    }
  }

  const onKeydown = (event) => {
    if (event.key !== 'Escape' || !LIVE_STATES.has(state)) return;
    event.preventDefault();
    void cancel();
  };

  function syncEscListener() {
    const wanted = LIVE_STATES.has(state) && !destroyed;
    if (wanted === escBound) return;
    escBound = wanted;
    if (wanted) document.addEventListener('keydown', onKeydown);
    else document.removeEventListener('keydown', onKeydown);
  }

  function setState(next) {
    const previous = state;
    state = next;
    markRecorderActive(owner, next !== 'idle' && !destroyed);
    panel.hidden = !PANEL_STATES.has(next);
    panel.dataset.state = next;
    if (next !== 'holding') {
      panel.style.removeProperty('--slide');
      dragButton(0);
    }
    window.clearTimeout(snapTimer);
    if (next === 'holding') {
      lock.hidden = false;
      lock.classList.remove('is-snapped');
      lock.style.removeProperty('--lift');
    } else if (previous === 'holding' && next === 'locked') {
      // Замок защёлкивается на глазах и только потом исчезает.
      lock.classList.add('is-snapped');
      snapTimer = window.setTimeout(() => { lock.hidden = true; }, SNAP_MS);
    } else {
      lock.hidden = true;
    }
    if (PANEL_STATES.has(previous) && !PANEL_STATES.has(next)) playReturn();
    syncPauseButton();
    syncEscListener();
    if (!destroyed) onStateChange(next);
  }

  // Панель записи ушла — поле ввода и кнопки проявляются, а не возникают рывком.
  function playReturn() {
    if (prefersReducedMotion()) return;
    window.clearTimeout(returnTimer);
    form.classList.remove('dm-voice-return');
    void form.offsetWidth;
    form.classList.add('dm-voice-return');
    returnTimer = window.setTimeout(() => form.classList.remove('dm-voice-return'), RETURN_MS);
  }

  function ensureAudioContext() {
    // iOS разрешает запуск звука только внутри жеста: контекст создаётся до запроса микрофона.
    const Context = globalThis.AudioContext || globalThis.webkitAudioContext;
    if (!Context) return;
    try {
      if (!audioCtx || audioCtx.state === 'closed') audioCtx = new Context();
      void audioCtx.resume?.()?.catch?.(() => {});
    } catch {
      audioCtx = null;
    }
  }

  function connectAnalyser(current) {
    if (!audioCtx) return;
    try {
      current.source = audioCtx.createMediaStreamSource(current.stream);
      current.analyser = audioCtx.createAnalyser();
      current.analyser.fftSize = 1024;
      current.samples = new Float32Array(current.analyser.fftSize);
      current.source.connect(current.analyser);
    } catch {
      // Без анализатора запись работает, просто без живой волны и без поля wf.
      current.analyser = null;
    }
  }

  function readLevel() {
    const analyser = rec?.analyser;
    if (!analyser?.getFloatTimeDomainData) return 0;
    analyser.getFloatTimeDomainData(rec.samples);
    return rmsLevel(rec.samples);
  }

  function elapsedMs() {
    if (!rec) return 0;
    return rec.activeMs + (rec.segmentStartedAt ? now() - rec.segmentStartedAt : 0);
  }

  function paintClock(ms) {
    const text = clock(ms);
    if (text === lastClock) return;
    lastClock = text;
    timeEl.textContent = text;
  }

  function makeBar(level) {
    const bar = document.createElement('span');
    bar.className = 'dm-voice-wave__bar';
    bar.style.setProperty('--level', level.toFixed(3));
    return bar;
  }

  /** Полоса из LIVE_BARS + 1 столбика: лишний — тот, что сейчас въезжает справа. */
  function resetStrip() {
    stripEl.replaceChildren(...Array.from({ length: LIVE_BARS + 1 }, () => makeBar(0)));
    stripEl.style.transform = '';
    barStep = 0;
  }

  /** Новый столбик встаёт в конец полосы, самый старый уходит; высоты остальных не трогаем. */
  function pushLiveBar(level) {
    const bar = makeBar(level);
    stripEl.append(bar);
    while (stripEl.children.length > LIVE_BARS + 1) stripEl.firstElementChild.remove();
    if (!prefersReducedMotion() && typeof bar.animate === 'function') {
      // Столбик вырастает, а не появляется скачком: волна «дышит» мягко.
      bar.animate(
        [{ transform: 'scaleY(0.12)' }, { transform: `scaleY(${Math.max(0.12, level).toFixed(3)})` }],
        { duration: BAR_GROW_MS, easing: 'ease-out' },
      );
    }
  }

  function tick() {
    frame = 0;
    if (destroyed || !rec || (state !== 'holding' && state !== 'locked')) return;
    const level = readLevel();
    const ms = elapsedMs();
    // Отсчёты по времени записи, а не по кадрам: в фоне кадров нет, а волна не должна сжиматься.
    while (rec.nextSampleAt <= ms) {
      rec.levels.push(level);
      rec.nextSampleAt += SAMPLE_MS;
    }
    rec.windowSum += level;
    rec.windowPeak = Math.max(rec.windowPeak, level);
    rec.windowCount += 1;
    while (rec.nextBarAt <= ms) {
      // Высота столбика — среднее с пиком за его 110 мс, а не один случайный замер.
      const mean = rec.windowCount ? rec.windowSum / rec.windowCount : level;
      pushLiveBar(displayLevel((mean + rec.windowPeak) / 2));
      rec.windowSum = 0;
      rec.windowPeak = 0;
      rec.windowCount = 0;
      rec.nextBarAt += LIVE_STEP_MS;
    }
    if (!barStep && stripEl.children.length > 1) {
      barStep = stripEl.children[1].offsetLeft - stripEl.children[0].offsetLeft;
    }
    // Между столбиками полоса едет плавно: новый въезжает справа ровно за LIVE_STEP_MS.
    const shift = Math.max(0, Math.min(1, (rec.nextBarAt - ms) / LIVE_STEP_MS)) * barStep;
    stripEl.style.transform = `translateX(${shift.toFixed(2)}px)`;
    paintClock(ms);
    rec.halo += (displayLevel(level) - rec.halo) * HALO_SMOOTHING;
    form.style.setProperty('--voice-level', rec.halo.toFixed(3));
    frame = window.requestAnimationFrame(tick);
  }

  function startLoop() {
    if (!frame) frame = window.requestAnimationFrame(tick);
  }

  function stopLoop() {
    window.cancelAnimationFrame(frame);
    frame = 0;
    form.style.removeProperty('--voice-level');
  }

  function releaseMedia(current) {
    current.unwatch?.();
    try { current.stream?.getTracks?.().forEach((track) => track.stop()); } catch { /* микрофон уже освобождён */ }
    try { current.source?.disconnect(); } catch { /* граф уже разобран */ }
    current.source = null;
    current.analyser = null;
    void audioCtx?.suspend?.()?.catch?.(() => {});
  }

  /** Бросить текущую запись: звук и уровни стираются, микрофон освобождается. */
  function discardRecording() {
    const current = rec;
    rec = null;
    stopPreview();
    stopLoop();
    if (!current) return;
    current.chunks.length = 0;
    current.levels.length = 0;
    try {
      if (current.recorder.state !== 'inactive') current.recorder.stop();
    } catch { /* уже остановлен */ }
    releaseMedia(current);
  }

  function interruptRecording(current, at) {
    if (rec !== current || (state !== 'holding' && state !== 'locked')) return;
    if (state === 'holding') setState('locked');
    pauseRecording(at);
    onError({ kind: 'interrupted' });
  }

  async function openMicrophone(id) {
    try {
      const stream = await navigator.mediaDevices.getUserMedia(AUDIO_CONSTRAINTS);
      if (destroyed || id !== session) {
        stream.getTracks().forEach((track) => track.stop());
        return false;
      }
      const mimeType = pickMimeType();
      const options = mimeType ? { mimeType, audioBitsPerSecond: VOICE_BITRATE } : { audioBitsPerSecond: VOICE_BITRATE };
      const recorder = new MediaRecorder(stream, options);
      const current = {
        stream, recorder, track: stream.getAudioTracks()[0], mimeType, chunks: [], levels: [],
        activeMs: 0, segmentStartedAt: 0, nextSampleAt: 0,
        nextBarAt: LIVE_STEP_MS, windowSum: 0, windowPeak: 0, windowCount: 0, halo: 0,
        source: null, analyser: null, samples: null,
      };
      recorder.addEventListener('dataavailable', (event) => {
        if (event.data?.size > 0) current.chunks.push(event.data);
        // Остаток записи, который браузер отдал после паузы, тоже должен быть слышен.
        if (rec === current && state === 'paused') loadPreview();
      });
      recorder.addEventListener('error', (event) => {
        if (rec === current) onError({ kind: 'recorder', error: event?.error });
      });
      rec = current;
      current.unwatch = watchDmMicrophone(current.track, at => interruptRecording(current, at));
      recorder.addEventListener('stop', () => {
        current.stopped = true;
        if (rec !== current) return;
        interruptRecording(current, now());
        syncPauseButton();
      }, { once: true });
      connectAnalyser(current);
      recorder.start(1000);
      current.segmentStartedAt = now();
      lastClock = '';
      paintClock(0);
      resetStrip();
      panel.dataset.view = 'live';
      return true;
    } catch (error) {
      if (destroyed || id !== session) return false;
      discardRecording();
      setState('idle');
      onError({ kind: 'media', error });
      return false;
    }
  }

  async function begin({ locked }) {
    if (destroyed || state !== 'idle') return;
    hideTip();
    if (!globalThis.MediaRecorder || !navigator.mediaDevices?.getUserMedia) {
      onError({ kind: 'unsupported' });
      return;
    }
    if (!canStart()) return;
    released = false;
    pressedAt = now();
    const id = ++session;
    ensureAudioContext();
    setState('starting');
    if (!(await openMicrophone(id))) return;
    if (rec.track.readyState === 'ended' || rec.recorder.state === 'inactive') {
      setState('locked');
      interruptRecording(rec, now());
      return;
    }
    if (!locked && released) {
      // Палец отпустили раньше, чем открылся микрофон (быстрый тап или окно разрешения).
      discardRecording();
      setState('idle');
      showTip();
      return;
    }
    setState(locked ? 'locked' : 'holding');
    vibrate(10);
    startLoop();
  }

  function recordedBlob({ recorder, chunks, mimeType }) {
    return new Blob(chunks, { type: recorder.mimeType || mimeType || chunks[0]?.type || 'audio/webm' });
  }

  function stopRecorder(current) {
    return new Promise((resolve) => {
      const { recorder } = current;
      const done = () => resolve(recordedBlob(current));
      if (current.stopped) {
        done();
        return;
      }
      recorder.addEventListener('stop', done, { once: true });
      // При потере микрофона inactive наступает раньше последнего dataavailable и stop.
      if (recorder.state === 'inactive') return;
      try {
        recorder.stop();
      } catch {
        done();
      }
    });
  }

  async function finish() {
    if (!rec || !LIVE_STATES.has(state)) return;
    const current = rec;
    const durationMs = Math.round(elapsedMs());
    const waveform = current.levels.length ? encodeWaveform(compressLevels(current.levels)) : '';
    stopPreview();
    stopLoop();
    setState('busy');
    const blob = await stopRecorder(current);
    releaseMedia(current);
    if (rec === current) rec = null;
    if (destroyed) return;
    if (!blob.size) {
      setState('idle');
      return;
    }
    const stamp = new Date().toISOString().replace(/[:.]/g, '-');
    const file = new File([blob], `voice-${stamp}.${extensionFor(blob.type)}`, { type: blob.type, lastModified: Date.now() });
    try {
      await onRecorded({ file, durationMs, waveform });
    } catch (error) {
      if (destroyed) return;
      // Если места для очереди нет, оставляем звук в памяти для прослушивания и повторного сохранения.
      rec = current;
      rec.activeMs = durationMs;
      rec.segmentStartedAt = 0;
      setState('paused');
      showPreview();
      onError({ kind: 'send', error });
      return;
    }
    if (!destroyed) setState('idle');
  }

  function lockRecording() {
    if (state !== 'holding') return;
    setState('locked');
    vibrate(15);
  }

  function pauseRecording(at = now()) {
    if (state !== 'locked' || !rec) return;
    if (rec.recorder.state === 'recording') {
      if (canPause()) rec.recorder.pause();
      else rec.recorder.stop();
    }
    rec.activeMs += Math.max(0, at - rec.segmentStartedAt);
    rec.segmentStartedAt = 0;
    stopLoop();
    setState('paused');
    showPreview();
    // Последние доли секунды ещё в буфере браузера: просим отдать их сейчас, не дожидаясь конца записи. Прослушивание
    // ждёт этот кусок, иначе быстрый тап по «Play» проиграл бы запись без конца, а короткую — не проиграл бы совсем.
    const { recorder } = rec;
    if (recorder.state === 'inactive') return;
    rec.flushed = new Promise((resolve) => {
      recorder.addEventListener('dataavailable', resolve, { once: true });
      window.setTimeout(resolve, FLUSH_MS);
    });
    try { rec.recorder.requestData(); } catch { /* отдаст вместе с остановкой */ }
  }

  function resumeRecording() {
    if (state !== 'paused' || rec?.recorder.state !== 'paused') return;
    if (rec.track.muted || rec.track.readyState === 'ended') {
      onError({ kind: 'interrupted' });
      return;
    }
    stopPreview();
    panel.dataset.view = 'live';
    rec.recorder.resume();
    rec.segmentStartedAt = now();
    const focused = document.activeElement === resumeBtn;
    setState('locked');
    // Кнопка «Продолжить» во время записи спрятана: фокус клавиатуры не должен пропасть вместе с ней.
    if (focused) pauseBtn.focus();
    startLoop();
  }

  /** На паузе вместо бегущей волны — вся записанная дорожка; она же показывает ход прослушивания. */
  function showPreview() {
    panel.dataset.view = 'preview';
    const count = Math.min(WAVEFORM_POINTS, Math.max(12, Math.floor(previewEl.clientWidth / PREVIEW_BAR_STEP)));
    const levels = resampleWaveform(compressLevels(rec.levels), count);
    [...previewEl.children].forEach((layer) => fillWaveformBars(layer, levels));
    paintPreview();
  }

  function paintPreview() {
    if (!rec) return;
    const total = elapsedMs();
    const played = Math.min(total, Number(preview?.currentTime || 0) * 1000);
    const progress = total > 0 ? played / total : 0;
    previewEl.style.setProperty('--progress', progress.toFixed(4));
    previewEl.setAttribute('aria-valuenow', String(Math.round(progress * 100)));
    previewEl.setAttribute('aria-valuetext', clock(played));
    paintClock(played || total);
    syncPauseButton();
  }

  function followPreview() {
    previewFrame = 0;
    paintPreview();
    if (preview && !preview.paused) previewFrame = window.requestAnimationFrame(followPreview);
  }

  /** Звук из уже записанных кусков. Сама запись остаётся на паузе: её можно продолжить, отправить или удалить. */
  function loadPreview() {
    if (preview?.currentTime || (preview && !preview.paused)) return;
    stopPreview();
    if (!rec?.chunks.length) return;
    const audio = new Audio(URL.createObjectURL(recordedBlob(rec)));
    preview = audio;
    audio.addEventListener('play', () => {
      window.cancelAnimationFrame(previewFrame);
      if (preview === audio) followPreview();
    });
    audio.addEventListener('pause', () => { if (preview === audio) paintPreview(); });
    audio.addEventListener('ended', () => {
      if (preview !== audio) return;
      audio.currentTime = 0;
      paintPreview();
    });
    // Сбой до нажатия «Play» не показываем: его покажет само нажатие.
    audio.addEventListener('error', () => { if (!audio.paused) failPreview(audio, audio.error); });
  }

  /** Звук не проигрался: кнопка возвращается к «Play», следующее нажатие пробует заново. */
  function failPreview(audio, error) {
    if (preview !== audio) return;
    stopPreview();
    paintPreview();
    onError({ kind: 'preview', error });
  }

  function stopPreview() {
    const audio = preview;
    preview = null;
    window.cancelAnimationFrame(previewFrame);
    previewFrame = 0;
    if (!audio) return;
    audio.pause();
    URL.revokeObjectURL(audio.src);
  }

  async function togglePreview() {
    if (preview && !preview.paused) {
      preview.pause();
      return;
    }
    const current = rec;
    await current?.flushed;
    if (rec !== current || state !== 'paused') return;
    if (!preview) loadPreview();
    const audio = preview;
    if (!audio) {
      onError({ kind: 'preview' });
      return;
    }
    try {
      await audio.play();
    } catch (error) {
      // Остановили раньше, чем звук начался, — это не сбой.
      if (error?.name !== 'AbortError') failPreview(audio, error);
    }
  }

  function seekPreview(ms) {
    if (state !== 'paused' || !preview) return;
    preview.currentTime = Math.min(elapsedMs(), Math.max(0, ms)) / 1000;
    paintPreview();
  }

  function stopEffect() {
    if (!effect) return;
    effect.animations.forEach((animation) => animation.cancel());
    effect.nodes.forEach((node) => node.remove());
    effect = null;
  }

  // Удаление записи: крышка корзины откидывается, полоса волны растворяется справа налево
  // в облако пыльцы — большая часть пылинок разлетается вверх и вбок и гаснет, часть
  // втягивается в корзину; крышка захлопывается, корзина вздрагивает и исчезает.
  // thrownFrom — где был микрофон, когда его дотянули до отмены: оттуда он по дуге летит в корзину.
  function playTrashEffect(thrownFrom) {
    if (prefersReducedMotion() || typeof panel.animate !== 'function') return Promise.resolve();
    const lid = deleteBtn.querySelector('.dm-voice-trash__lid');
    const panelRect = panel.getBoundingClientRect();
    const [visibleWave, barsHost] = panel.dataset.view === 'preview' ? [previewEl, previewEl.firstElementChild] : [waveEl, stripEl];
    const waveRect = visibleWave.getBoundingClientRect();
    const trashRect = deleteBtn.getBoundingClientRect();
    const targetX = trashRect.left + trashRect.width / 2 - panelRect.left;
    const targetY = trashRect.top + trashRect.height / 2 - panelRect.top;
    // Пыльца рождается только из видимых столбиков: у громких мест облако гуще.
    const bars = [...barsHost.children]
      .map((bar) => bar.getBoundingClientRect())
      .filter((rect) => rect.right > waveRect.left && rect.left < waveRect.right);
    const current = { animations: [], nodes: [] };
    effect = current;
    const run = (node, keyframes, options) => {
      if (!node) return;
      current.animations.push(node.animate(keyframes, { fill: 'forwards', ...options }));
    };

    run(deleteBtn, [
      { transform: 'scale(.6)', opacity: 0 },
      { transform: 'scale(1)', opacity: 1, offset: 0.14 },
      { transform: 'scale(1) rotate(0deg)', offset: 0.8 },
      { transform: 'scale(1) rotate(-10deg)', offset: 0.85 },
      { transform: 'scale(1) rotate(8deg)', offset: 0.9 },
      { transform: 'scale(1) rotate(0deg)', opacity: 1, offset: 0.94 },
      { transform: 'scale(.7) translateY(6px)', opacity: 0 },
    ], { duration: TRASH_MS, easing: 'ease-out' });
    run(lid, [
      { transform: 'rotate(0deg)' },
      { transform: 'rotate(-38deg)', offset: 0.16 },
      { transform: 'rotate(-38deg)', offset: 0.74 },
      { transform: 'rotate(0deg)', offset: 0.82 },
      { transform: 'rotate(0deg)' },
    ], { duration: TRASH_MS, easing: 'ease-in-out' });
    run(dotEl, [{ opacity: 1 }, { opacity: 0 }], { duration: 160 });
    run(timeEl, [{ opacity: 1 }, { opacity: 0 }], { duration: 240 });
    // Фронт растворения идёт справа налево с постоянной скоростью — пылинки рождаются ровно на нём.
    run(visibleWave, [{ clipPath: 'inset(0 0 0 0)' }, { clipPath: 'inset(0 100% 0 0)' }], {
      duration: DISSOLVE_MS, delay: DISSOLVE_DELAY_MS, easing: 'linear',
    });

    if (thrownFrom) {
      const mic = document.createElement('span');
      mic.className = 'dm-voice-toss';
      mic.innerHTML = iconHtml('mic');
      mic.style.left = `${thrownFrom.left - panelRect.left}px`;
      mic.style.top = `${thrownFrom.top - panelRect.top}px`;
      mic.style.width = `${thrownFrom.width}px`;
      mic.style.height = `${thrownFrom.height}px`;
      panel.append(mic);
      current.nodes.push(mic);
      const dx = targetX - (thrownFrom.left + thrownFrom.width / 2 - panelRect.left);
      const dy = targetY - (thrownFrom.top + thrownFrom.height / 2 - panelRect.top);
      run(mic, [
        { transform: 'translate(0, 0) scale(1) rotate(0deg)', opacity: 1, easing: 'cubic-bezier(.3, 0, .6, 1)' },
        { transform: `translate(${dx * 0.45}px, ${dy - 34}px) scale(.72) rotate(-40deg)`, opacity: 1, offset: 0.45, easing: 'cubic-bezier(.5, 0, .9, .6)' },
        { transform: `translate(${dx}px, ${dy - 6}px) scale(.3) rotate(-110deg)`, opacity: 1, offset: 0.88 },
        { transform: `translate(${dx}px, ${dy + 2}px) scale(.16) rotate(-120deg)`, opacity: 0 },
      ], { duration: TOSS_MS });
    }

    for (let i = 0; i < DUST_COUNT && bars.length; i += 1) {
      const rect = bars[Math.floor(Math.random() * bars.length)];
      const x = rect.left + rect.width * Math.random() - panelRect.left;
      const y = rect.top + rect.height * Math.random() - panelRect.top;
      const front = (x + panelRect.left - waveRect.left) / Math.max(1, waveRect.width);
      const delay = DISSOLVE_DELAY_MS + (1 - Math.min(1, Math.max(0, front))) * DISSOLVE_MS;
      const dust = document.createElement('span');
      dust.className = Math.random() < 0.35 ? 'dm-voice-dust is-light' : 'dm-voice-dust';
      dust.style.left = `${x}px`;
      dust.style.top = `${y}px`;
      const size = 1.4 + Math.random() * 1.8;
      dust.style.width = `${size}px`;
      dust.style.height = `${size}px`;
      panel.append(dust);
      current.nodes.push(dust);
      if (Math.random() < DUST_TO_TRASH) {
        run(dust, [
          { transform: 'translate(0, 0) scale(1)', opacity: 0 },
          { opacity: 1, offset: 0.12 },
          { transform: `translate(${targetX - x}px, ${targetY - y}px) scale(.3)`, opacity: 0.2 },
        ], { duration: 420 + Math.random() * 160, delay, easing: 'cubic-bezier(.55, .05, .7, .2)' });
      } else {
        // Облако: небольшой разброс, дрейф вверх и слегка в сторону корзины, плавное затухание.
        const dx = -16 + Math.random() * 24;
        const dy = -(6 + Math.random() * 18);
        run(dust, [
          { transform: 'translate(0, 0) scale(1)', opacity: 0 },
          { transform: `translate(${(dx * 0.3).toFixed(1)}px, ${(dy * 0.3).toFixed(1)}px) scale(1)`, opacity: 1, offset: 0.2 },
          { transform: `translate(${dx.toFixed(1)}px, ${dy.toFixed(1)}px) scale(.4)`, opacity: 0 },
        ], { duration: 450 + Math.random() * 150, delay, easing: 'cubic-bezier(.2, .6, .4, 1)' });
      }
    }

    return Promise.allSettled(current.animations.map((animation) => animation.finished)).then(() => {
      if (effect === current) stopEffect();
    });
  }

  async function cancel() {
    if (!LIVE_STATES.has(state)) return;
    const thrownFrom = state === 'holding' ? button.getBoundingClientRect() : null;
    session += 1;
    pointerId = null;
    discardRecording();
    // Сама кнопка исчезает там, где её бросили, и появляется на своём месте, когда эффект закончился.
    button.classList.toggle('is-thrown', Boolean(thrownFrom));
    setState('cancelling');
    vibrate([12, 40, 12]);
    await playTrashEffect(thrownFrom);
    button.classList.remove('is-thrown');
    if (!destroyed && state === 'cancelling') setState('idle');
  }

  function showTip() {
    window.clearTimeout(tipTimer);
    // Содержимое ставится заново на каждый показ, чтобы экранный диктор озвучил подсказку.
    tip.innerHTML = `${LOCK_SVG}<span class="dm-voice-tip__text"><strong>${th('screens.chat_view.voice.hold_tip')}</strong><span>${th('screens.chat_view.voice.lock_tip')}</span></span>`;
    tip.classList.add('is-visible');
    tipTimer = window.setTimeout(hideTip, TIP_MS);
  }

  function hideTip() {
    window.clearTimeout(tipTimer);
    tip.classList.remove('is-visible');
  }

  function cancelDistance() {
    return Math.min(CANCEL_MAX, Math.max(CANCEL_MIN, bar.clientWidth * CANCEL_RATIO));
  }

  deleteBtn.addEventListener('click', () => { void cancel(); });
  resumeBtn.addEventListener('click', resumeRecording);
  pauseBtn.addEventListener('click', () => {
    if (state === 'paused') void togglePreview();
    else pauseRecording();
  });
  previewEl.addEventListener('click', (event) => {
    const rect = previewEl.getBoundingClientRect();
    // Длительность берём свою: у незаконченного файла браузер её не знает.
    seekPreview(elapsedMs() * (event.clientX - rect.left) / Math.max(1, rect.width));
  });
  previewEl.addEventListener('keydown', (event) => {
    const step = { ArrowLeft: -SEEK_STEP_MS, ArrowRight: SEEK_STEP_MS }[event.key];
    if (!step) return;
    event.preventDefault();
    seekPreview(Number(preview?.currentTime || 0) * 1000 + step);
  });

  return {
    get state() { return state; },
    isRecording: () => PANEL_STATES.has(state),

    /** Нажатие на микрофон указателем (палец, мышь, перо). */
    press(event) {
      pointerId = event.pointerId ?? null;
      startX = Number(event.clientX || 0);
      startY = Number(event.clientY || 0);
      void begin({ locked: false });
    },

    move(event) {
      if (state !== 'holding' || event.pointerId !== pointerId) return;
      const dx = Math.max(0, startX - Number(event.clientX || 0));
      const dy = Math.max(0, startY - Number(event.clientY || 0));
      const cancelAt = cancelDistance();
      panel.style.setProperty('--slide', Math.min(1, dx / cancelAt).toFixed(3));
      lock.style.setProperty('--lift', Math.min(1, dy / LOCK_DISTANCE).toFixed(3));
      dragButton(Math.min(dx, cancelAt));
      if (dx >= cancelAt) void cancel();
      else if (dy >= LOCK_DISTANCE) lockRecording();
    },

    release(event) {
      if (pointerId == null || event.pointerId !== pointerId) return;
      pointerId = null;
      released = true;
      if (state !== 'holding') return;
      const action = voiceReleaseAction({
        heldMs: now() - pressedAt,
        dragPx: startX - Number(event.clientX || 0),
      });
      if (action === 'tip') {
        discardRecording();
        setState('idle');
        showTip();
      } else if (action === 'lock') {
        lockRecording();
      } else {
        void finish();
      }
    },

    /** Система забрала жест (звонок, системная панель): запись не теряем и не отправляем сами. */
    interrupt(event) {
      if (pointerId == null || event.pointerId !== pointerId) return;
      pointerId = null;
      released = true;
      if (state === 'holding') lockRecording();
    },

    /** С клавиатуры удерживать нечего: запись сразу начинается в режиме замка. */
    startLocked() {
      pointerId = null;
      void begin({ locked: true });
    },

    send() {
      void finish();
    },

    destroy() {
      if (destroyed) return;
      destroyed = true;
      session += 1;
      discardRecording();
      stopEffect();
      window.clearTimeout(tipTimer);
      window.clearTimeout(snapTimer);
      window.clearTimeout(returnTimer);
      syncEscListener();
      try { void audioCtx?.close?.(); } catch { /* уже закрыт */ }
      audioCtx = null;
      state = 'idle';
      markRecorderActive(owner, false);
    },
  };
}
