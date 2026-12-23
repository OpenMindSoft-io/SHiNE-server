import { cacheStats, setCacheLimit, clearFileCache } from '../services/file-cache.js';
import { outboxStats } from '../services/dm-outbox-store.js';
import { confirmDialog } from './confirm-dialog.js';
import { th, t } from '../i18n/index.js';
import { formatBytes as size } from '../services/attachment-format.js';
import { formatNumber } from '../i18n/format.js';


export function createFileCacheSettings() {
  const panel = document.createElement('section');
  panel.className = 'card stack';
  panel.innerHTML = `
    <strong>${th('storage.title')}</strong>
    <div data-used></div>
    <progress style="width:100%" aria-label="${th('storage.title')}"></progress>
    <div data-details class="meta-muted"></div>
    <label class="stack"><span>${th('storage.limit')} · <output></output></span>
      <input type="range" min="0.5" max="20" step="0.5" value="5" disabled>
    </label>
    <div class="meta-muted">${th('storage.hint')}</div>
    <button class="secondary-btn" type="button" disabled>${th('storage.clear')}</button>
    <div data-queue></div>
    <div role="status"></div>`;
  const q = selector => panel.querySelector(selector);
  const slider = q('input');
  const clear = q('button');
  const label = () => { q('output').textContent = t('storage.gb', { value: formatNumber(+slider.value) }); };
  async function refresh(action) {
    slider.disabled = clear.disabled = true;
    q('[role=status]').textContent = '';
    try {
      if (action) await action();
      const [stats, queue] = await Promise.all([cacheStats(), outboxStats()]);
      if (!panel.isConnected) return;
      slider.value = stats.limit;
      label();
      q('[data-used]').textContent = t('storage.used', { size: size(stats.total) });
      q('progress').max = stats.limit * 1024 ** 3;
      q('progress').value = stats.total;
      q('[data-details]').textContent = Object.entries(stats.sizes)
        .map(([type, bytes]) => t(`storage.${type}`) + ' · ' + size(bytes)).join('  ·  ');
      if (stats.quota) q('[data-details]').append(document.createElement('br'), t('storage.quota', { size: size(stats.quota) }));
      q('[data-queue]').textContent = t('storage.queue', { count: formatNumber(queue.count), size: size(queue.size) });
    } catch {
      if (panel.isConnected) q('[role=status]').textContent = t('storage.error');
    } finally {
      if (panel.isConnected) slider.disabled = clear.disabled = false;
    }
  }
  slider.oninput = label;
  slider.onchange = () => {
    void navigator.storage?.persist?.().catch(() => {});
    void refresh(() => setCacheLimit(+slider.value));
  };
  clear.onclick = async () => {
    const ok = await confirmDialog({ title: t('storage.clear'), text: t('storage.confirm'),
      confirmLabel: t('storage.clear'), danger: true });
    if (ok && panel.isConnected) await refresh(() => clearFileCache());
  };
  void refresh();
  return panel;
}
