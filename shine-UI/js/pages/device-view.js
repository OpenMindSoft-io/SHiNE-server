import { formatDate, formatTime } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import { showToast } from '../services/channels-ux.js';
import { createTopBar } from '../components/topbar.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { actionErrorText } from '../services/ui-error-texts.js';
import {
  authService,
  isSessionInvalidError,
  refreshSessions,
  setAuthInfo,
  state,
  terminateCurrentSession,
} from '../state.js';

export const pageMeta = { id: 'device-view', get title() { return t('screens.device_view.text_001'); } };

function formatSessionType(sessionType) {
  if (Number(sessionType) === 100) return t('screens.device_view.text_016');
  if (Number(sessionType) === 50) return t('screens.device_view.text_017');
  if (Number(sessionType) === 1) return t('screens.device_view.text_018');
  return t('screens.device_view.text_027', { value1: Number(sessionType) || 0 });
}

// «Mozilla/5.0 (X11; Linux x86_64) … Chrome/139 …» → «Chrome · Linux».
function describeClient(userAgent) {
  const ua = String(userAgent || '');
  if (!ua) return t('screens.device_view.text_019');
  const browser = /Edg\//.test(ua) ? 'Edge'
    : /OPR\/|Opera/.test(ua) ? 'Opera'
      : /Firefox\//.test(ua) ? 'Firefox'
        : /YaBrowser\//.test(ua) ? t('screens.device_view.text_020')
          : /Chrome\//.test(ua) ? 'Chrome'
            : /Safari\//.test(ua) ? 'Safari'
              : '';
  const os = /iPhone/.test(ua) ? 'iPhone'
    : /iPad/.test(ua) ? 'iPad'
      : /Android/.test(ua) ? 'Android'
        : /Windows/.test(ua) ? 'Windows'
          : /Mac OS X|Macintosh/.test(ua) ? 'macOS'
            : /Linux|X11/.test(ua) ? 'Linux'
              : '';
  const parts = [browser, os].filter(Boolean);
  return parts.length ? parts.join(' · ') : ua.slice(0, 40);
}

// «сегодня, 02:20» / «вчера, 23:10» / «24 сентября, 18:05».
function formatSessionTime(ms) {
  const date = new Date(ms);
  const time = formatTime(date, { hour: '2-digit', minute: '2-digit' });
  const startOf = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const days = Math.round((startOf(new Date()) - startOf(date)) / 86400000);
  if (days === 0) return t('screens.device_view.text_028', { value1: time });
  if (days === 1) return t('screens.device_view.text_029', { value1: time });
  const sameYear = date.getFullYear() === new Date().getFullYear();
  const day = formatDate(date, { day: 'numeric', month: 'long', ...(sameYear ? {} : { year: 'numeric' }) });
  return `${day}, ${time}`;
}

function formatOnlineStatus(onlineOnThisServer) {
  return onlineOnThisServer ? t('screens.device_view.text_021') : t('screens.device_view.text_022');
}

function sortSessionsByOnline(sessions = []) {
  return [...sessions].sort((a, b) => {
    const aOnline = a?.onlineOnThisServer ? 1 : 0;
    const bOnline = b?.onlineOnThisServer ? 1 : 0;
    if (aOnline !== bOnline) return bOnline - aOnline;
    return Number(b?.lastAuthenticatedAtMs || 0) - Number(a?.lastAuthenticatedAtMs || 0);
  });
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  chrome?.setTopbar(createTopBar({
      title: t('screens.device_view.text_002'),
      back: { label: '←', onClick: () => navigate('settings-view') },
      actions: [{ icon: 'refresh', title: t('screens.device_view.text_003'), ariaLabel: t('screens.device_view.text_004'), id: 'reload-sessions', onClick: () => reloadSessions() }],
    }));

  const actions = document.createElement('div');
  actions.className = 'nav-list';
  actions.innerHTML = `
    <button class="nav-row" type="button" id="pair-by-code-btn"><span class="nav-row__label">${th('screens.device_view.text_031')}</span><span class="nav-row__hint">${th('screens.device_view.text_032')}</span></button>
  `;

  actions.querySelector('#pair-by-code-btn').addEventListener('click', () => navigate('device-pairing-view'));

  const sessionsBlock = document.createElement('div');
  sessionsBlock.className = 'stack device-sessions';

  const buildList = () => {
    sessionsBlock.innerHTML = '';
    const sessions = sortSessionsByOnline(state.sessions || []);
    const current = sessions.find((s) => s.sessionId === state.session.sessionId) || sessions[0];
    const others = sortSessionsByOnline(sessions.filter((s) => s.sessionId !== current?.sessionId));

    const createSessionItem = (session, isCurrent) => {
      const item = document.createElement('button');
      item.className = 'ui-button session-item';
      item.type = 'button';
      const isWebClient = Number(session.sessionType) === 1 && /web/i.test(String(session.clientPlatform || ''));
      const sessionTypeText = isWebClient ? t('screens.device_view.text_023') : formatSessionType(session.sessionType);
      const sessionPlatformText = !isWebClient && session.clientPlatform ? ` · ${session.clientPlatform}` : '';
      const onlineStatusText = formatOnlineStatus(!!session.onlineOnThisServer);
      const onlineStatusClass = session.onlineOnThisServer ? 'session-status session-status--online' : 'session-status';
      item.innerHTML = `
        <span class="session-item__main">
          <strong class="session-item__title"></strong>
          <span class="meta-muted">${sessionTypeText}${sessionPlatformText} · <span class="${onlineStatusClass}">${onlineStatusText}</span></span>
          ${session.geo && session.geo !== 'unknown' ? '<span class="meta-muted session-item__geo"></span>' : ''}
        </span>
        <span class="session-item__side">
          <span class="meta-muted">${formatSessionTime(session.lastAuthenticatedAtMs || Date.now())}</span>
        </span>
      `;
      item.querySelector('.session-item__title').textContent = describeClient(session.clientInfoFromClient);
      item.title = String(session.clientInfoFromClient || '');
      const geoEl = item.querySelector('.session-item__geo');
      if (geoEl) geoEl.textContent = session.geo;
      item.addEventListener('click', () => navigate(`device-session-view/${session.sessionId}`));
      return item;
    };

    if (!current) {
      const empty = document.createElement('p');
      empty.className = 'meta-muted';
      empty.textContent = t('screens.device_view.text_005');
      sessionsBlock.append(empty);
      return;
    }

    const groupTitle = (text) => {
      const title = document.createElement('p');
      title.className = 'nav-list__title';
      title.textContent = text;
      return title;
    };
    const currentList = document.createElement('div');
    currentList.className = 'nav-list';
    currentList.append(createSessionItem(current, true));
    sessionsBlock.append(groupTitle(t('screens.device_view.text_010')), currentList, groupTitle(t('screens.device_view.text_011')));

    if (others.length === 0) {
      const empty = document.createElement('p');
      empty.className = 'empty-note';
      empty.textContent = t('screens.device_view.text_006');
      sessionsBlock.append(empty);
    } else {
      const closeAll = document.createElement('button');
      closeAll.className = 'shine-btn shine-btn--settings';
      closeAll.type = 'button';
      closeAll.textContent = t('screens.device_view.text_007');
      closeAll.addEventListener('click', async () => {
        const confirmed = await confirmDialog({
          title: t('screens.device_view.text_008'),
          text: t('screens.device_view.text_024'),
          confirmLabel: t('screens.device_view.text_009'),
          danger: true,
        });
        if (!confirmed) return;
        closeAll.disabled = true;
        try {
          const result = await authService.closeOtherSessions();
          await refreshSessions();
          buildList();
          showToast(t('screens.device_view.text_030', { value1: Number(result?.closedCount || 0) }));
        } catch (error) {
          closeAll.disabled = false;
          if (isSessionInvalidError(error)) {
            await terminateCurrentSession({ infoMessage: t('screens.device_view.text_025') });
            return;
          }
          showToast(actionErrorText(t('screens.device_view.text_012'), error), { kind: 'error' });
        }
      });
      const othersList = document.createElement('div');
      othersList.className = 'nav-list';
      others.forEach((session) => othersList.append(createSessionItem(session, false)));
      sessionsBlock.append(closeAll, othersList);
    }
  };

  async function reloadSessions() {
    try {
      await refreshSessions();
      buildList();
      setAuthInfo(t('screens.device_view.text_013'));
      showToast(t('screens.device_view.text_014'));
    } catch (error) {
      if (isSessionInvalidError(error)) {
        await terminateCurrentSession({
          infoMessage: t('screens.device_view.text_026'),
        });
        return;
      }
      showToast(actionErrorText(t('screens.device_view.text_015'), error), { kind: 'error' });
    }
  }

  buildList();
  screen.append(actions, sessionsBlock);
  return screen;
}
