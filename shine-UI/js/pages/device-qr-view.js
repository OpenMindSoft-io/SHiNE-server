import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { state } from '../state.js';
import { loadEncryptedUserSecrets } from '../services/key-vault.js';
import {
  describeTransferKeys,
  makeKeyTransferText,
  renderQrSvg,
} from '../services/qr-key-transfer-service.js';
import { actionErrorText } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'device-qr-view', get title() { return t('screens.device_qr_view.text_001'); } };

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  chrome?.setTopbar(createTopBar({
    title: t('screens.device_qr_view.text_002'),
    back: { label: '←', onClick: () => navigate('connect-device-view') },
  }));

  const card = document.createElement('div');
  card.className = 'card stack qr-card';
  card.innerHTML = `
    <div class="qr-image" id="device-transfer-qr" aria-label="${th('screens.device_qr_view.text_010')}"></div>
    <p class="meta-muted" id="device-transfer-login">${th('screens.device_qr_view.text_011')}</p>
    <p class="meta-muted" id="device-transfer-keys">${th('screens.device_qr_view.text_012')}</p>
    <p class="meta-muted">${th('screens.device_qr_view.text_013')}</p>
    <p class="status-line is-unavailable" id="device-transfer-status" style="display:none;"></p>
    <button class="primary-btn" type="button" id="qr-ok">OK</button>
  `;

  const qrEl = card.querySelector('#device-transfer-qr');
  const loginEl = card.querySelector('#device-transfer-login');
  const keysEl = card.querySelector('#device-transfer-keys');
  const statusEl = card.querySelector('#device-transfer-status');

  (async () => {
    try {
      if (!state.session.login || !state.session.storagePwdInMemory) {
        throw new Error(t('screens.device_qr_view.text_006'));
      }
      const savedKeys = await loadEncryptedUserSecrets(state.session.login, state.session.storagePwdInMemory);
      const keys = {
        clientKey: String(savedKeys.clientKey || '').trim(),
        blockchainKey: String(savedKeys.blockchainKey || '').trim(),
      };
      if (!keys.clientKey || !keys.blockchainKey) {
        throw new Error(t('screens.device_qr_view.text_007'));
      }

      const qrText = makeKeyTransferText({ login: state.session.login, keys });
      qrEl.innerHTML = renderQrSvg(qrText);
      loginEl.textContent = t('screens.device_qr_view.text_008', { value1: state.session.login });
      keysEl.textContent = t('screens.device_qr_view.text_009', { value1: describeTransferKeys(keys).join(', ') });
    } catch (error) {
      qrEl.textContent = '';
      loginEl.textContent = t('screens.device_qr_view.text_003');
      keysEl.textContent = t('screens.device_qr_view.text_004');
      statusEl.textContent = actionErrorText(t('screens.device_qr_view.text_005'), error);
      statusEl.style.display = '';
    }
  })();

  card.querySelector('#qr-ok').addEventListener('click', () => navigate('connect-device-view'));
  screen.append(card);
  return screen;
}
