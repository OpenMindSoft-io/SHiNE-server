import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import { showToast } from '../services/channels-ux.js';
import {
  authorizeLocalDemoSession,
  isLocalDemoAvailable,
  saveEntrySettings,
  state,
} from '../state.js';
import { createSolanaRpcMode } from '../components/solana-rpc-mode.js';
import { verifyCustomSolanaCluster } from '../services/solana-endpoint-settings.js';
import { checkServerAvailabilityByKey } from '../services/server-health-service.js';

export const pageMeta = { id: 'entry-settings-view', get title() { return t('screens.entry_settings_view.text_001'); }, showAppChrome: false };

const SERVER_FIELDS = [
  { key: 'solanaServer', get label() { return t('screens.entry_settings_view.text_002'); } },
  { key: 'arweaveServer', get label() { return t('screens.entry_settings_view.text_003'); } },
];

export function render({ navigate }) {
  const screen = document.createElement('section');
  screen.className = 'stack entry-settings';

  const draft = {
    language: state.entrySettings.language,
    solanaServer: state.entrySettings.solanaServer,
    solanaRpcMode: state.entrySettings.solanaRpcMode,
    customSolanaServer: state.entrySettings.customSolanaServer,
    shineServerHttp: state.entrySettings.shineServerHttp,
    arweaveServer: state.entrySettings.arweaveServer,
    statuses: { ...state.entrySettings.statuses },
  };

  const timers = new Map();

  let disposed = false;
  const checks = [];

  const body = document.createElement('div');
  body.className = 'entry-servers';

  SERVER_FIELDS.forEach((field) => {
    const block = document.createElement('div');
    block.className = 'entry-server';

    const head = document.createElement('div');
    head.className = 'entry-server__head';

    const title = document.createElement('label');
    title.className = 'field-label';
    title.htmlFor = `entry-${field.key}`;
    title.textContent = field.label;

    // Статус — он же кнопка повторной проверки.
    const checkButton = document.createElement('button');
    checkButton.className = 'text-btn entry-status';
    checkButton.type = 'button';

    const input = document.createElement('input');
    input.className = 'input';
    input.id = `entry-${field.key}`;
    input.type = 'text';
    input.autocapitalize = 'off';
    input.spellcheck = false;
    input.value = draft[field.key];

    const applyStatus = (value) => {
      if (disposed) return;
      if (value !== 'checking') draft.statuses[field.key] = value;
      checkButton.classList.remove('is-available', 'is-unavailable', 'is-checking');
      checkButton.disabled = false;

      if (value === 'available') {
        checkButton.textContent = t('screens.entry_settings_view.text_004');
        checkButton.classList.add('is-available');
      } else if (value === 'unavailable') {
        checkButton.textContent = t('screens.entry_settings_view.text_005');
        checkButton.classList.add('is-unavailable');
      } else if (value === 'checking') {
        checkButton.textContent = t('screens.entry_settings_view.text_006');
        checkButton.classList.add('is-checking');
        checkButton.disabled = true;
      } else {
        checkButton.textContent = t('screens.entry_settings_view.text_007');
      }
      checkButton.setAttribute('aria-label', t('screens.entry_settings_view.text_013', { value1: field.label, value2: checkButton.textContent }));
    };

    let checkSeq = 0;
    const runCheck = async () => {
      if (disposed) return;
      if (field.key !== 'solanaServer' || draft.solanaRpcMode === 'custom') draft[field.key] = input.value.trim();
      window.clearTimeout(timers.get(field.key));
      // Результат устаревшей проверки (адрес успели поменять) не должен перезаписать новый.
      const seq = ++checkSeq;
      applyStatus('checking');
      try {
        let next = await checkServerAvailabilityByKey(field.key, draft[field.key]);
        if (next === 'available' && field.key === 'solanaServer' && draft.solanaRpcMode === 'custom' && state.serverEnvironment?.solanaCluster) {
          if (!await verifyCustomSolanaCluster(draft.solanaServer, state.serverEnvironment.solanaCluster)) next = 'unavailable';
        }
        if (seq !== checkSeq) return;
        applyStatus(next);
      } catch {
        if (seq === checkSeq) applyStatus('unavailable');
      }
    };

    applyStatus(draft.statuses[field.key]);
    checks.push(runCheck);

    checkButton.addEventListener('click', runCheck);
    input.addEventListener('input', () => {
      draft[field.key] = input.value;
      if (field.key === 'solanaServer') draft.customSolanaServer = input.value;
      checkSeq += 1;
      applyStatus('idle');
      window.clearTimeout(timers.get(field.key));
      timers.set(field.key, window.setTimeout(() => {
        void runCheck();
      }, 3000));
    });
    input.addEventListener('change', () => {
      void runCheck();
    });
    input.addEventListener('keydown', (event) => {
      if (event.key === 'Enter') {
        event.preventDefault();
        void runCheck();
      }
    });

    head.append(title, checkButton);
    block.append(head);
    if (field.key === 'solanaServer') {
      block.append(createSolanaRpcMode({ draft, input, onChange: () => { checkSeq += 1; void runCheck(); } }));
    }
    block.append(input);
    body.append(block);
  });

  const actions = document.createElement('div');
  actions.className = 'entry-settings__actions';

  if (isLocalDemoAvailable()) {
    const localDemoButton = document.createElement('button');
    localDemoButton.className = 'secondary-btn';
    localDemoButton.type = 'button';
    localDemoButton.textContent = t('screens.entry_settings_view.text_008');
    localDemoButton.addEventListener('click', () => {
      if (!authorizeLocalDemoSession()) return;
      navigate('messages-list');
    });
    actions.append(localDemoButton);
  }

  const serverUiButton = document.createElement('button');
  serverUiButton.className = 'secondary-btn';
  serverUiButton.type = 'button';
  serverUiButton.textContent = t('screens.entry_settings_view.text_009');
  serverUiButton.addEventListener('click', () => {
    const url = new URL('server-ui.html', document.baseURI);
    window.open(url.toString(), '_blank', 'noopener');
  });

  const saveButton = document.createElement('button');
  saveButton.className = 'primary-btn';
  saveButton.type = 'button';
  saveButton.textContent = t('screens.entry_settings_view.text_010');
  saveButton.addEventListener('click', async () => {
    saveButton.disabled = true;
    try {
      await saveEntrySettings(draft);
      if (!disposed) navigate('start-view');
    } catch (error) {
      if (!disposed) showToast(toUserMessage(error, t('screens.entry_settings_view.text_012')), { kind: 'error' });
    } finally {
      if (!disposed) saveButton.disabled = false;
    }
  });

  actions.prepend(saveButton);
  actions.append(serverUiButton);

  screen.append(
    createTopBar({
      title: t('screens.entry_settings_view.text_011'),
      back: { label: '←', onClick: () => navigate('start-view') },
    }),
    body,
    actions,
  );

  screen.cleanup = () => {
    disposed = true;
    timers.forEach((timerId) => window.clearTimeout(timerId));
  };

  // Серверы проверяются сразу — зелёный «Доступен» видно без лишних нажатий.
  checks.forEach((check) => { void check(); });

  return screen;
}
