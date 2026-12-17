import { formatTime } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { clearAppLogEntries, getAppLogEntries } from '../state.js';

export const pageMeta = { id: 'app-log-view', get title() { return t('screens.app_log_view.text_001'); } };

function formatLogTime(ts) {
  try {
    return formatTime(new Date(ts));
  } catch {
    return String(ts || '');
  }
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  chrome?.setTopbar(createTopBar({
      title: t('screens.app_log_view.text_002'),
      back: { label: '←', onClick: () => navigate('developer-settings-view') },
      actions: [{ icon: 'refresh', title: t('screens.app_log_view.text_003'), ariaLabel: t('screens.app_log_view.text_004'), onClick: () => renderEntries() }],
    }));

  const controls = document.createElement('div');
  controls.className = 'action-pair';
  controls.innerHTML = `
    <button class="secondary-btn" type="button" data-action="copy-all">${th('screens.app_log_view.text_012')}</button>
    <button class="destructive-btn" type="button" data-action="clear">${th('screens.app_log_view.text_013')}</button>
  `;

  const status = document.createElement('div');
  status.className = 'status-line';
  status.textContent = t('screens.app_log_view.text_005');

  const list = document.createElement('div');
  list.className = 'stack';

  function entriesToClipboardText(entries) {
    return entries
      .slice()
      .reverse()
      .map((entry) => {
        const level = String(entry.level || 'info').toUpperCase();
        const source = String(entry.source || 'ui');
        const header = `[${formatLogTime(entry.ts)}] ${level} ${source}`;
        const message = String(entry.message || '');
        const details = String(entry.details || '').trim();
        return details ? `${header}\n${message}\n${details}` : `${header}\n${message}`;
      })
      .join('\n\n');
  }

  async function copyTextToClipboard(text) {
    if (navigator?.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
      return true;
    }
    const ta = document.createElement('textarea');
    ta.value = text;
    ta.setAttribute('readonly', '');
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    ta.style.pointerEvents = 'none';
    document.body.append(ta);
    ta.select();
    const ok = document.execCommand('copy');
    ta.remove();
    return !!ok;
  }

  function renderEntries() {
    const entries = getAppLogEntries();
    list.innerHTML = '';

    if (!entries.length) {
      const empty = document.createElement('div');
      empty.className = 'empty-note';
      empty.textContent = t('screens.app_log_view.text_006');
      list.append(empty);
      status.className = 'status-line is-available';
      status.textContent = t('screens.app_log_view.text_007');
      return;
    }

    entries.slice().reverse().forEach((entry) => {
      const row = document.createElement('div');
      row.className = 'card stack';
      const level = String(entry.level || 'info').toUpperCase();
      const source = String(entry.source || 'ui');
      const details = String(entry.details || '').trim();

      const head = document.createElement('div');
      head.className = 'meta-muted';
      head.textContent = `[${formatLogTime(entry.ts)}] ${level} ${source}`;

      const message = document.createElement('div');
      message.textContent = entry.message || '';

      row.append(head, message);

      if (details) {
        const detailsNode = document.createElement('pre');
        detailsNode.className = 'meta-muted';
        detailsNode.style.whiteSpace = 'pre-wrap';
        detailsNode.style.margin = '0';
        detailsNode.textContent = details;
        row.append(detailsNode);
      }

      list.append(row);
    });

    status.className = 'status-line is-available';
    status.textContent = t('screens.app_log_view.text_010', { value1: entries.length });
  }

  controls.querySelector('[data-action="copy-all"]').addEventListener('click', async () => {
    const entries = getAppLogEntries();
    if (!entries.length) {
      status.className = 'status-line';
      status.textContent = t('screens.app_log_view.text_008');
      return;
    }
    try {
      const text = entriesToClipboardText(entries);
      await copyTextToClipboard(text);
      status.className = 'status-line is-available';
      status.textContent = t('screens.app_log_view.text_011', { value1: entries.length });
    } catch (e) {
      status.className = 'status-line';
      status.textContent = t('screens.app_log_view.text_009');
    }
  });
  controls.querySelector('[data-action="clear"]').addEventListener('click', () => {
    clearAppLogEntries();
    renderEntries();
  });

  screen.append(controls, status, list);
  renderEntries();
  return screen;
}
