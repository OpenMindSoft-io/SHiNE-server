import { formatDateTime } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import { showToast } from '../services/channels-ux.js';
import {
  authService,
  isSessionInvalidError,
  refreshSessions,
  setAuthError,
  state,
  terminateCurrentSession,
} from '../state.js';

export const pageMeta = { id: 'device-session-view', get title() { return t('screens.device_session_view.text_001'); } };

function formatSessionType(sessionType) {
  if (Number(sessionType) === 100) return 'Homeserver';
  if (Number(sessionType) === 50) return 'Wallet';
  if (Number(sessionType) === 1) return 'Client';
  return `Type ${Number(sessionType) || 0}`;
}

function formatSessionTime(ms) {
  return formatDateTime(new Date(ms), {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function formatOnlineStatus(onlineOnThisServer) {
  return onlineOnThisServer ? 'Online now on this server' : 'Offline on this server';
}

export function render({navigate, route, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  const sessionId = route?.params?.sessionId || '';
  const session = (state.sessions || []).find((item) => item.sessionId === sessionId) || state.sessions[0];

  chrome?.setTopbar(createTopBar({
      title: t('screens.device_session_view.text_002'),
      back: { label: '←', onClick: () => navigate('device-view') },
    }));

  if (!session) {
    const empty = document.createElement('div');
    empty.className = 'card';
    empty.textContent = t('screens.device_session_view.text_003');
    screen.append(empty);
    return screen;
  }

  const details = document.createElement('div');
  details.className = 'card stack';
  const onlineStatusClass = session.onlineOnThisServer ? 'session-status session-status--online' : 'session-status';
  details.innerHTML = `
    <div><p class="meta-muted">sessionId</p><p>${session.sessionId}</p></div>
    <div><p class="meta-muted">sessionType</p><p>${formatSessionType(session.sessionType)}</p></div>
    <div><p class="meta-muted">clientPlatform</p><p>${session.clientPlatform || '-'}</p></div>
    <div><p class="meta-muted">onlineOnThisServer</p><p class="${onlineStatusClass}">${formatOnlineStatus(!!session.onlineOnThisServer)}</p></div>
    <div><p class="meta-muted">clientInfoFromClient</p><p>${session.clientInfoFromClient || '-'}</p></div>
    <div><p class="meta-muted">clientInfoFromRequest</p><p>${session.clientInfoFromRequest || '-'}</p></div>
    <div><p class="meta-muted">geo</p><p>${session.geo || 'unknown'}</p></div>
    <div><p class="meta-muted">${th('screens.device_session_view.text_016')}</p><p>${formatSessionTime(session.lastAuthenticatedAtMs || Date.now())}</p></div>
  `;

  const actionBtn = document.createElement('button');
  actionBtn.className = 'shine-btn shine-btn--settings';
  actionBtn.type = 'button';
  actionBtn.textContent = t('screens.device_session_view.text_004');

  actionBtn.addEventListener('click', async () => {
    const isCurrentSession = session.sessionId === state.session.sessionId;
    const confirmed = await confirmDialog(isCurrentSession
      ? { title: t('screens.device_session_view.text_005'), text: t('screens.device_session_view.text_011'), confirmLabel: t('screens.device_session_view.text_006'), danger: true }
      : { title: t('screens.device_session_view.text_007'), text: t('screens.device_session_view.text_012'), confirmLabel: t('screens.device_session_view.text_008'), danger: true });
    if (!confirmed) return;

    try {
      if (isCurrentSession) {
        await terminateCurrentSession({
          infoMessage: t('screens.device_session_view.text_013'),
          closeServerSession: true,
        });
        return;
      }

      await authService.closeSession(session.sessionId);
    } catch (error) {
      if (!isSessionInvalidError(error)) {
        setAuthError(error.message);
        showToast(toUserMessage(error, t('screens.device_session_view.text_009')), { kind: 'error' });
        return;
      }
      if (isCurrentSession) {
        await terminateCurrentSession({
          infoMessage: t('screens.device_session_view.text_014'),
        });
        return;
      }
    }

    try {
      await refreshSessions();
      navigate('device-view');
    } catch (error) {
      if (isSessionInvalidError(error)) {
        await terminateCurrentSession({
          infoMessage: t('screens.device_session_view.text_015'),
        });
        return;
      }
      setAuthError(error.message);
      showToast(toUserMessage(error, t('screens.device_session_view.text_010')), { kind: 'error' });
    }
  });

  screen.append(details, actionBtn);
  return screen;
}
