import { formatDate } from '../i18n/format.js';
import { t } from '../i18n/index.js';
// «Медиа и файлы» личной переписки: сетка фото и видео и список документов по месяцам.
// История догружается с сервера целиком; превью расшифровываются, только когда плитка видна.
import { createTopBar } from '../components/topbar.js';
import { iconHtml } from '../components/ui-icon.js';
import { openMediaViewer } from '../components/media-viewer.js';
import { createDmFileAttachmentCard, isDmInlineMedia, resolveDmMediaUrl } from '../components/dm-attachments.js';
import { getAttachmentKind } from '../services/attachment-format.js';
import { parseDmTechBlocks } from '../services/dm-tech-blocks.js';
import { loadFullDmHistory, resolveMessageTimeMs } from '../services/dm-history.js';
import { formatClockTime, formatDayLabel } from '../services/channels-ux.js';
import { getChatMessages, getRememberedDmPeer, normalizeDmChatId, state } from '../state.js';
import { navigateUp } from '../router.js';

export const pageMeta = { id: 'chat-media-view', get title() { return t('screens.chat_media_view.text_001'); } };

const monthTitle = (date) => formatDate(date, { month: 'long', year: 'numeric' });

// Все вложения переписки, от новых к старым.
function collectAttachments(chatId, currentLogin) {
  const media = [];
  const files = [];
  for (const msg of getChatMessages(chatId)) {
    if (msg?.deleted) continue;
    const parsed = parseDmTechBlocks(String(msg?.text || ''));
    const list = Array.isArray(parsed.fileAttachments) ? parsed.fileAttachments : (parsed.fileAttachment ? [parsed.fileAttachment] : []);
    for (const item of list) {
      if (item?.kind === 'voice') continue;
      const timeMs = resolveMessageTimeMs(msg);
      const attachment = { ...item,
        senderLogin: msg?.from === 'out' ? currentLogin : chatId,
        messageTimestampMs: timeMs,
      };
      const entry = { attachment, timeMs, from: msg?.from };
      (isDmInlineMedia(attachment) ? media : files).push(entry);
    }
  }
  const newestFirst = (a, b) => b.timeMs - a.timeMs;
  return { media: media.sort(newestFirst), files: files.sort(newestFirst) };
}

function groupByMonth(entries) {
  const groups = [];
  for (const entry of entries) {
    const date = entry.timeMs ? new Date(entry.timeMs) : null;
    const key = date ? `${date.getFullYear()}-${date.getMonth()}` : 'unknown';
    const raw = date ? monthTitle(date) : t('screens.chat_media_view.text_003');
    const label = raw.charAt(0).toUpperCase() + raw.slice(1);
    const last = groups[groups.length - 1];
    if (last?.key === key) last.items.push(entry);
    else groups.push({ key, label, items: [entry] });
  }
  return groups;
}

export function render({ navigate, route, chrome }) {
  const chatId = normalizeDmChatId(route?.params?.chatId);
  const peer = getRememberedDmPeer(chatId);
  const peerName = [peer?.firstName, peer?.lastName].map((x) => String(x || '').trim()).filter(Boolean).join(' ') || chatId;
  const chatPath = `chat/${encodeURIComponent(chatId)}`;

  const screen = document.createElement('section');
  screen.className = 'stack chat-media-screen';
  screen.translate = false; // имена файлов и ссылки из личной переписки (см. chat-view.js)
  let disposed = false;
  let activeTab = 'media';
  let loading = true;
  let loadFailed = false;
  const objectUrls = new Set();
  const tileUrls = new Map(); // id файла → url для просмотрщика
  const fileKey = (attachment) => String(attachment?.id || attachment?.url || '');

  chrome?.setTopbar(createTopBar({
    title: t('screens.chat_media_view.text_002'),
    back: {
      onClick: () => navigateUp((r) => r.pageId === 'chat-view' && normalizeDmChatId(r.params?.chatId) === chatId, chatPath),
    },
  }));

  const subtitle = document.createElement('p');
  subtitle.className = 'meta-muted chat-media-peer';
  subtitle.textContent = t('screens.chat_media_view.text_013', { value1: peerName });

  const tabs = document.createElement('div');
  tabs.className = 'tabs tabs--auto tabs--dense chat-media-tabs';
  tabs.setAttribute('role', 'radiogroup');
  tabs.setAttribute('aria-label', t('screens.chat_media_view.text_014'));
  const tabButtons = new Map();
  for (const [value, label] of [['media', t('screens.chat_media_view.text_004')], ['files', t('screens.chat_media_view.text_005')]]) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'tab-btn';
    button.dataset.tab = value;
    button.setAttribute('role', 'radio');
    button.addEventListener('click', () => {
      if (activeTab === value) return;
      activeTab = value;
      renderBody();
    });
    tabButtons.set(value, { button, label });
    tabs.append(button);
  }

  const status = document.createElement('div');
  status.className = 'chat-media-status';
  const body = document.createElement('div');
  body.className = 'stack chat-media-body';
  screen.append(subtitle, tabs, status, body);

  const thumbObserver = typeof IntersectionObserver === 'function'
    ? new IntersectionObserver((entries) => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        thumbObserver.unobserve(entry.target);
        entry.target.__loadThumb?.();
      }
    }, { rootMargin: '300px 0px' })
    : null;

  const createTile = (entry, openAt) => {
    const { attachment } = entry;
    const kind = getAttachmentKind(attachment);
    const tile = document.createElement('button');
    tile.type = 'button';
    tile.className = `chat-media-tile is-loading${kind === 'video' ? ' chat-media-tile--video' : ''}`;
    tile.setAttribute('aria-label', `${kind === 'video' ? t('screens.chat_media_view.text_006') : t('screens.chat_media_view.text_007')} ${attachment.name || ''}, ${formatDayLabel(entry.timeMs)}`);
    tile.__loadThumb = () => {
      resolveDmMediaUrl(attachment).then(({ url }) => {
        objectUrls.add(url);
        if (disposed) return;
        tileUrls.set(fileKey(attachment), url);
        const media = document.createElement(kind === 'video' ? 'video' : 'img');
        media.className = 'chat-media-tile__media';
        if (kind === 'video') {
          media.muted = true;
          media.preload = 'metadata';
          media.playsInline = true;
          // Кадр чуть позже начала: первый часто чёрный.
          media.src = `${url}#t=0.1`;
        } else {
          media.alt = '';
          media.decoding = 'async';
          media.src = url;
        }
        tile.prepend(media);
        tile.classList.remove('is-loading');
      }).catch(() => {
        if (!disposed) tile.classList.replace('is-loading', 'is-failed');
      });
    };
    if (kind === 'video') {
      const badge = document.createElement('span');
      badge.className = 'chat-media-tile__badge';
      badge.innerHTML = iconHtml('video');
      tile.append(badge);
    }
    tile.addEventListener('click', () => openAt(attachment));
    if (thumbObserver) thumbObserver.observe(tile);
    else tile.__loadThumb();
    return tile;
  };

  const openViewerAt = async (allMedia, attachment) => {
    if (!tileUrls.has(fileKey(attachment))) {
      try {
        const { url } = await resolveDmMediaUrl(attachment);
        objectUrls.add(url);
        tileUrls.set(fileKey(attachment), url);
      } catch {
        return;
      }
    }
    if (disposed) return;
    // В просмотрщик – уже расшифрованные: остальные догрузятся, когда до них долистают в сетке.
    const entries = allMedia
      .filter((entry) => tileUrls.has(fileKey(entry.attachment)))
      .map((entry) => ({ kind: getAttachmentKind(entry.attachment), url: tileUrls.get(fileKey(entry.attachment)), name: entry.attachment.name, attachment: entry.attachment }));
    openMediaViewer(entries, Math.max(0, entries.findIndex((entry) => fileKey(entry.attachment) === fileKey(attachment))));
  };

  const renderEmpty = (text) => {
    const empty = document.createElement('p');
    empty.className = 'empty-note';
    empty.textContent = text;
    body.append(empty);
  };

  function renderBody() {
    if (disposed) return;
    const { media, files } = collectAttachments(chatId, state.session?.login);
    for (const [value, { button, label }] of tabButtons) {
      const count = value === 'media' ? media.length : files.length;
      button.textContent = count ? `${label} · ${count}` : label;
      button.setAttribute('aria-checked', String(value === activeTab));
    }
    status.hidden = !loading && !loadFailed;
    status.classList.toggle('is-error', loadFailed);
    status.innerHTML = loadFailed
      ? t('screens.chat_media_view.text_008')
      : t('screens.chat_media_view.text_009');
    thumbObserver?.disconnect();
    body.replaceChildren();

    const entries = activeTab === 'media' ? media : files;
    if (!entries.length) {
      if (!loading) renderEmpty(activeTab === 'media' ? t('screens.chat_media_view.text_010') : t('screens.chat_media_view.text_011'));
      return;
    }
    for (const group of groupByMonth(entries)) {
      const heading = document.createElement('h2');
      heading.className = 'chat-media-month';
      heading.textContent = group.label;
      body.append(heading);
      if (activeTab === 'media') {
        const grid = document.createElement('div');
        grid.className = 'chat-media-grid';
        group.items.forEach((entry) => grid.append(createTile(entry, (attachment) => void openViewerAt(media, attachment))));
        body.append(grid);
      } else {
        const list = document.createElement('div');
        list.className = 'stack chat-media-files';
        for (const entry of group.items) {
          const row = document.createElement('div');
          row.className = 'chat-media-file';
          const meta = document.createElement('span');
          meta.className = 'meta-muted chat-media-file__meta';
          meta.textContent = `${entry.from === 'out' ? t('screens.chat_media_view.text_012') : peerName} · ${formatDayLabel(entry.timeMs)}, ${formatClockTime(entry.timeMs)}`;
          row.append(createDmFileAttachmentCard(entry.attachment), meta);
          list.append(row);
        }
        body.append(list);
      }
    }
  }

  renderBody();
  loadFullDmHistory(chatId)
    .catch(() => { loadFailed = true; })
    .finally(() => {
      loading = false;
      renderBody();
    });

  screen.cleanup = () => {
    if (disposed) return;
    disposed = true;
    thumbObserver?.disconnect();
    // Просмотрщик мог остаться открытым поверх: его картинки живут, пока он не закрыт.
    window.setTimeout(() => objectUrls.forEach((url) => URL.revokeObjectURL(url)), 60000);
  };

  return screen;
}
