import { t, th } from '../i18n/index.js';
// UNUSED FOR NOW: альтернативные способы подключения (QR/камера) скрыты из UI.
// Файл сохранён как заготовка; активный путь идёт напрямую в device-pairing-view.
import { createTopBar } from '../components/topbar.js';
import { state } from '../state.js';
import { loadEncryptedUserSecrets } from '../services/key-vault.js';

export const pageMeta = { id: 'connect-device-view', get title() { return t('screens.connect_device_view.text_001'); } };

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  chrome?.setTopbar(createTopBar({
    title: t('screens.connect_device_view.text_002'),
    back: { label: '←', onClick: () => navigate('device-view') },
  }));

  const card = document.createElement('div');
  card.className = 'card stack';
  card.innerHTML = `
    <div class="stack" style="gap:6px;">
      <p class="field-label">${th('screens.connect_device_view.text_007')}</p>
      <p class="meta-muted">${th('screens.connect_device_view.text_008')}</p>
      <p class="meta-muted">${th('screens.connect_device_view.text_009')}</p>
    </div>
    <p class="meta-muted" id="connect-keys-status">${th('screens.connect_device_view.text_010')}</p>
    <div class="row">
      <button class="icon-btn small-btn" type="button" id="tech-help">${th('screens.connect_device_view.text_011')}</button>
    </div>
    <div class="stack">
      <button class="primary-btn" type="button" id="open-qr">${th('screens.connect_device_view.text_012')}</button>
      <button class="ghost-btn" type="button" id="open-pairing">${th('screens.connect_device_view.text_013')}</button>
      <button class="text-btn" type="button" id="open-camera">${th('screens.connect_device_view.text_014')}</button>
    </div>
  `;

  const statusEl = card.querySelector('#connect-keys-status');
  const openQrBtn = card.querySelector('#open-qr');
  const openPairBtn = card.querySelector('#open-pairing');

  const helpModal = document.createElement('div');
  helpModal.className = 'modal-shell';
  helpModal.hidden = true;
  helpModal.innerHTML = `
    <div class="modal-backdrop" data-close="true"></div>
    <div class="modal-dialog card" role="dialog" aria-modal="true" tabindex="-1">
      <div class="row" style="align-items:flex-start;">
        <h3 style="font-size:18px;">${th('screens.connect_device_view.text_015')}</h3>
        <button class="icon-btn" type="button" data-close="true" aria-label="${th('screens.connect_device_view.text_016')}">✕</button>
      </div>
      <div class="stack" style="gap:6px;">
        <p class="meta-muted">${th('screens.connect_device_view.text_017')}</p>
        <p class="meta-muted">${th('screens.connect_device_view.text_018')}</p>
        <p class="meta-muted">${th('screens.connect_device_view.text_019')}</p>
        <p class="meta-muted">${th('screens.connect_device_view.text_020')}</p>
        <p class="meta-muted">${th('screens.connect_device_view.text_021')}</p>
      </div>
      <button class="primary-btn" type="button" data-close="true">OK</button>
    </div>
  `;

  const openHelp = () => {
    helpModal.hidden = false;
    helpModal.querySelector('.modal-dialog')?.focus();
  };
  const closeHelp = () => { helpModal.hidden = true; };

  card.querySelector('#tech-help').addEventListener('click', openHelp);
  card.querySelector('#open-qr').addEventListener('click', () => navigate('device-qr-view'));
  card.querySelector('#open-pairing').addEventListener('click', () => navigate('device-pairing-view'));
  card.querySelector('#open-camera').addEventListener('click', () => navigate('device-camera-view'));

  (async () => {
    try {
      if (!state.session.login || !state.session.storagePwdInMemory) {
        throw new Error(t('screens.connect_device_view.text_006'));
      }
      const savedKeys = await loadEncryptedUserSecrets(state.session.login, state.session.storagePwdInMemory);
      const hasBlockchain = Boolean(savedKeys.blockchainKey);
      const hasClient = Boolean(savedKeys.clientKey);
      const ready = hasBlockchain && hasClient;
      openQrBtn.disabled = !ready;
      openPairBtn.disabled = !ready;
      statusEl.textContent = ready
        ? t('screens.connect_device_view.text_004')
        : t('screens.connect_device_view.text_005');
    } catch {
      openQrBtn.disabled = true;
      openPairBtn.disabled = true;
      statusEl.textContent = t('screens.connect_device_view.text_003');
    }
  })();

  helpModal.addEventListener('click', (event) => {
    const target = event.target;
    if (target instanceof HTMLElement && target.dataset.close === 'true') closeHelp();
  });
  helpModal.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') closeHelp();
  });

  screen.append(card);
  const modalRoot = document.getElementById('modal-root');
  modalRoot?.append(helpModal);
  screen.cleanup = () => { helpModal.remove(); };
  return screen;
}
