// Волна голосового сообщения: 64 уровня громкости 0..31.
// В тех-блоке `<S:file;...;kind=voice;wf=...>` уровни упакованы по 5 бит в base64url,
// поэтому получатель рисует волну сразу, не скачивая и не расшифровывая файл.
// Поле приходит от собеседника внутри расшифрованного текста — это недоверенный ввод:
// decodeWaveform() принимает только короткую base64url-строку и иначе возвращает null.

export const WAVEFORM_POINTS = 64;
export const WAVEFORM_MAX_LEVEL = 31;

const BITS = 5;
const ENCODED_BYTES = Math.ceil((WAVEFORM_POINTS * BITS) / 8);
const WF_PATTERN = /^[A-Za-z0-9_-]{1,64}$/;
// Ниже этого RMS запись считается тишиной: шум микрофона не растягиваем до полной высоты.
const SILENCE_LEVEL = 0.002;
// Сжатие динамики: тихие слоги остаются видимыми рядом с громкими.
const CURVE = 0.75;
const FALLBACK_CACHE_LIMIT = 200;

function cleanLevel(value) {
  const n = Number(value);
  return Number.isFinite(n) && n > 0 ? n : 0;
}

/** Максимум по отрезку [from, to) — пики громкости при сжатии не теряются. */
function peakInRange(values, from, to, read) {
  let peak = 0;
  for (let i = from; i < to; i += 1) peak = Math.max(peak, read(values[i]));
  return peak;
}

function spread(length, count, index) {
  const from = Math.floor((index * length) / count);
  const to = Math.max(from + 1, Math.floor(((index + 1) * length) / count));
  return [Math.min(from, length - 1), Math.min(to, length)];
}

/** Уровни громкости (RMS 0..1, любой длины) → `points` значений 0..31. */
export function compressLevels(levels, points = WAVEFORM_POINTS) {
  const clean = Array.from(levels ?? [], cleanLevel);
  const out = new Uint8Array(points);
  if (!clean.length) return out;

  const buckets = Array.from({ length: points }, (_, i) => {
    const [from, to] = spread(clean.length, points, i);
    return peakInRange(clean, from, to, (v) => v);
  });
  const peak = Math.max(...buckets);
  if (peak < SILENCE_LEVEL) return out;
  buckets.forEach((value, i) => {
    out[i] = Math.round(WAVEFORM_MAX_LEVEL * (value / peak) ** CURVE);
  });
  return out;
}

function toBase64Url(bytes) {
  let binary = '';
  bytes.forEach((byte) => { binary += String.fromCharCode(byte); });
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function fromBase64Url(text) {
  const base64 = text.replace(/-/g, '+').replace(/_/g, '/');
  const binary = atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '='));
  return Uint8Array.from(binary, (char) => char.charCodeAt(0));
}

/** Ровно 64 значения (лишнее отбрасывается, недостающее = 0) → 54 символа base64url. */
export function encodeWaveform(values) {
  const bytes = new Uint8Array(ENCODED_BYTES);
  for (let i = 0; i < WAVEFORM_POINTS; i += 1) {
    const raw = Number(values?.[i]);
    const value = Number.isFinite(raw) ? Math.min(WAVEFORM_MAX_LEVEL, Math.max(0, Math.round(raw))) : 0;
    for (let bit = BITS - 1; bit >= 0; bit -= 1) {
      const position = i * BITS + (BITS - 1 - bit);
      if ((value >> bit) & 1) bytes[position >> 3] |= 0x80 >> (position & 7);
    }
  }
  return toBase64Url(bytes);
}

/** Строка из поля `wf` → значения 0..31 или null, если это не наша упаковка. */
export function decodeWaveform(text) {
  if (typeof text !== 'string' || !WF_PATTERN.test(text)) return null;
  let bytes;
  try {
    bytes = fromBase64Url(text);
  } catch {
    return null;
  }
  const count = Math.floor((bytes.length * 8) / BITS);
  if (!count) return null;
  const out = new Uint8Array(count);
  for (let i = 0; i < count; i += 1) {
    let value = 0;
    for (let bit = 0; bit < BITS; bit += 1) {
      const position = i * BITS + bit;
      value = (value << 1) | ((bytes[position >> 3] >> (7 - (position & 7))) & 1);
    }
    out[i] = value;
  }
  return out;
}

/** Значения 0..31 → `count` высот столбиков 0..1 (сжатие по максимуму, растяжение по ближайшему). */
export function resampleWaveform(values, count) {
  const length = values?.length || 0;
  if (!length) return new Array(count).fill(0);
  const read = (v) => Math.min(1, cleanLevel(v) / WAVEFORM_MAX_LEVEL);
  return Array.from({ length: count }, (_, i) => {
    const [from, to] = spread(length, count, i);
    return peakInRange(values, from, to, read);
  });
}

/** Среднеквадратичная громкость отрезка сигнала (-1..1). */
export function rmsLevel(samples) {
  const length = samples?.length || 0;
  if (!length) return 0;
  let sum = 0;
  for (let i = 0; i < length; i += 1) sum += samples[i] * samples[i];
  return Math.sqrt(sum / length);
}

/** Волна по готовому звуку — для старых голосовых, отправленных без `wf`. */
export function waveformFromChannelData(data, points = WAVEFORM_POINTS) {
  const length = data?.length || 0;
  if (!length) return new Uint8Array(points);
  const blocks = Math.min(length, points * 4);
  const levels = Array.from({ length: blocks }, (_, i) => {
    const [from, to] = spread(length, blocks, i);
    return rmsLevel(data.subarray(from, to));
  });
  return compressLevels(levels, points);
}

export async function computeWaveformFromBlob(blob) {
  const Offline = globalThis.OfflineAudioContext || globalThis.webkitOfflineAudioContext;
  if (!Offline || !blob) return null;
  const context = new Offline(1, 1, 44_100);
  const buffer = await context.decodeAudioData(await blob.arrayBuffer());
  return waveformFromChannelData(buffer.getChannelData(0));
}

// Волны старых голосовых живут до перезагрузки страницы: при перерисовке ленты
// столбики не возвращаются к заглушке и файл не декодируется повторно.
const computedWaveforms = new Map();

export function computedWaveformFor(id) {
  return computedWaveforms.get(String(id || '')) || null;
}

export function rememberComputedWaveform(id, values) {
  const key = String(id || '');
  if (!key || !values) return;
  computedWaveforms.delete(key);
  computedWaveforms.set(key, values);
  if (computedWaveforms.size > FALLBACK_CACHE_LIMIT) {
    computedWaveforms.delete(computedWaveforms.keys().next().value);
  }
}

/** Столбики в контейнере: `--level` 0..1 задаёт высоту, геометрия — в dm-voice.css. */
export function fillWaveformBars(container, levels) {
  if (!container) return;
  while (container.children.length < levels.length) {
    const bar = document.createElement('span');
    bar.className = 'dm-voice-wave__bar';
    container.append(bar);
  }
  while (container.children.length > levels.length) container.lastElementChild.remove();
  levels.forEach((level, i) => {
    container.children[i].style.setProperty('--level', level.toFixed(3));
  });
}
