import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import { showToast } from '../services/channels-ux.js';
import { saveEntrySettings, state } from '../state.js';
import { createSolanaRpcMode } from '../components/solana-rpc-mode.js';
import { verifyCustomSolanaCluster } from '../services/solana-endpoint-settings.js';
import { checkServerAvailabilityByKey } from '../services/server-health-service.js';

export const pageMeta = { id: 'server-settings-view', get title() { return t('screens.server_settings_view.text_001'); } };

const SERVER_FIELDS = [
  { key: 'solanaServer', get label() { return t('screens.server_settings_view.text_002'); } },
  { key: 'arweaveServer', get label() { return t('screens.server_settings_view.text_004'); } },
];

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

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
  const checks = [];
  let disposed = false;

  const introCard = document.createElement('div');
  introCard.className = 'settings-intro';
  introCard.innerHTML = `
    <p class="meta-muted">${th('screens.server_settings_view.text_019')}</p>
  `;

  const body = document.createElement('div');
  body.className = 'card stack';
  const testModeLabel = document.createElement('label');
  testModeLabel.className = 'row field-label';
  const testModeCheckbox = document.createElement('input');
  testModeCheckbox.type = 'checkbox';
  testModeCheckbox.disabled = true;
  testModeCheckbox.checked = state.serverEnvironment?.testMode === true;
  testModeCheckbox.indeterminate = state.serverEnvironment == null;
  testModeLabel.append(testModeCheckbox, document.createTextNode(t('screens.server_settings_view.test_mode')));
  body.append(testModeLabel);

  SERVER_FIELDS.forEach((field) => {
    const block = document.createElement('div');
    block.className = 'stack';

    const title = document.createElement('label');
    title.className = 'field-label';
    title.htmlFor = `blockchain-${field.key}`;
    title.textContent = field.label;

    const input = document.createElement('input');
    input.className = 'input';
    input.id = `blockchain-${field.key}`;
    input.autocapitalize = 'off';
    input.spellcheck = false;
    input.type = 'text';
    input.value = draft[field.key];

    const controls = document.createElement('div');
    controls.className = 'row wrap-row';

    const checkButton = document.createElement('button');
    checkButton.className = 'ghost-btn server-check-btn';
    checkButton.type = 'button';
    checkButton.textContent = t('screens.server_settings_view.text_005');

    const status = document.createElement('span');
    status.className = 'status-line';

    const applyStatus = (value) => {
      if (disposed) return;
      draft.statuses[field.key] = value;
      checkButton.classList.remove('is-available', 'is-unavailable');
      status.classList.remove('is-available', 'is-unavailable');

      if (value === 'available') {
        status.textContent = t('screens.server_settings_view.text_015');
        checkButton.classList.add('is-available');
        status.classList.add('is-available');
      } else if (value === 'unavailable') {
        status.textContent = t('screens.server_settings_view.text_006');
        checkButton.classList.add('is-unavailable');
        status.classList.add('is-unavailable');
      } else {
        status.textContent = t('screens.server_settings_view.text_016');
      }
    };

    let checkSeq = 0;
    const runCheck = async () => {
      if (disposed) return;
      if (field.key !== 'solanaServer' || draft.solanaRpcMode === 'custom') draft[field.key] = input.value.trim();
      const seq = ++checkSeq;
      window.clearTimeout(timers.get(field.key));
      checkButton.disabled = true;
      checkButton.textContent = t('screens.server_settings_view.text_007');
      try {
        let next = await checkServerAvailabilityByKey(field.key, draft[field.key]);
        if (next === 'available' && field.key === 'solanaServer' && draft.solanaRpcMode === 'custom' && state.serverEnvironment?.solanaCluster) {
          if (!await verifyCustomSolanaCluster(draft.solanaServer, state.serverEnvironment.solanaCluster)) next = 'unavailable';
        }
        if (seq === checkSeq) applyStatus(next);
      } catch {
        if (seq === checkSeq) applyStatus('unavailable');
      } finally {
        if (!disposed && seq === checkSeq) {
          checkButton.disabled = false;
          checkButton.textContent = t('screens.server_settings_view.text_008');
        }
      }
    };

    checks.push(runCheck);

    applyStatus(draft.statuses[field.key]);

    checkButton.addEventListener('click', runCheck);
    input.addEventListener('input', () => {
      draft[field.key] = input.value;
      if (field.key === 'solanaServer') draft.customSolanaServer = input.value;
      checkSeq += 1;
      checkButton.disabled = false;
      checkButton.textContent = t('screens.server_settings_view.text_008');
      applyStatus('idle');
      window.clearTimeout(timers.get(field.key));
      timers.set(field.key, window.setTimeout(() => {
        void runCheck();
      }, 3000));
    });
    input.addEventListener('blur', () => {
      void runCheck();
    });
    input.addEventListener('keydown', (event) => {
      if (event.key === 'Enter') {
        event.preventDefault();
        void runCheck();
      }
    });

    controls.append(checkButton, status);
    block.append(title);
    if (field.key === 'solanaServer') {
      block.append(createSolanaRpcMode({ draft, input, onChange: () => { checkSeq += 1; void runCheck(); } }));
    }
    block.append(input, controls);
    body.append(block);
  });

  checks.forEach((check) => { void check(); });

  const actions = document.createElement('div');
  actions.className = 'action-pair';

  const cancelButton = document.createElement('button');
  cancelButton.className = 'ghost-btn';
  cancelButton.type = 'button';
  cancelButton.textContent = t('screens.server_settings_view.text_011');
  cancelButton.addEventListener('click', () => navigate('settings-servers-view'));

  const saveButton = document.createElement('button');
  saveButton.className = 'primary-btn';
  saveButton.type = 'button';
  saveButton.textContent = t('screens.server_settings_view.text_012');
  saveButton.addEventListener('click', async () => {
    saveButton.disabled = true;
    try {
      await saveEntrySettings(draft);
      if (!disposed) navigate('settings-servers-view');
    } catch (error) {
      if (!disposed) showToast(toUserMessage(error, t('screens.server_settings_view.text_014')), { kind: 'error' });
    } finally {
      if (!disposed) saveButton.disabled = false;
    }
  });

  actions.append(cancelButton, saveButton);

  const help = document.createElement('button');
  help.className = 'ui-button help-fab';
  help.type = 'button';
  help.textContent = '?';
  help.addEventListener('click', () => {
    window.alert(
      t('screens.server_settings_view.text_020'),
    );
  });

  chrome?.setTopbar(createTopBar({
      title: t('screens.server_settings_view.text_013'),
      back: { label: '←', onClick: () => navigate('settings-servers-view') },
    }));
  screen.append(
    introCard,
    body,
    actions,
    help,
  );

  screen.cleanup = () => {
    disposed = true;
    timers.forEach((timerId) => window.clearTimeout(timerId));
  };

  return screen;
}
