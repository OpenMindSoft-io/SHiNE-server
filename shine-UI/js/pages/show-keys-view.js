import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { createLoadingState } from '../components/feedback.js';
import { state, authService } from '../state.js';
import { base64ToBytes, bytesToBase58 } from '../services/crypto-utils.js';
import { exportStoredEd25519 } from '../services/key-export.js';
import { loadEncryptedUserSecrets } from '../services/key-vault.js';
import { showToast } from '../services/channels-ux.js';

export const pageMeta = { id: 'show-keys-view', get title() { return t('screens.show_keys_view.text_001'); } };

export function render({ navigate, chrome, route }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  screen.translate = false;
  const life = new AbortController();
  let disposed = false;
  let keys = null;
  const tr = key => t(`key_help.${key}`);
  const kind = ['access', 'blockchain'].includes(route?.params?.kind) ? route.params.kind : null;
  const labels = { access: tr('access'), blockchain: tr('blockchain') };
  chrome?.setTopbar(createTopBar({ title: kind ? labels[kind] : tr('public_private'), back: { onClick: () => navigate(kind ? 'profile-view' : 'access-keys-view') } }));
  const text = (tag, cls, value) => { const el = document.createElement(tag); el.className = cls; el.textContent = value; return el; };
  const button = (label, action) => { const el = text('button', 'secondary-btn', label); el.type = 'button'; el.addEventListener('click', action); return el; };
  const copy = async value => { try { await navigator.clipboard.writeText(value); if (!disposed) showToast(tr('copied')); } catch { if (!disposed) showToast(tr('copy_failed'), { kind: 'error' }); } };
  const copyIcon = (value, label) => {
    const b = document.createElement('button'); b.type = 'button'; b.className = 'key-copy-button'; b.title = label; b.setAttribute('aria-label', label);
    b.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="8" y="8" width="12" height="12" rx="2"></rect><path d="M16 8V5a1 1 0 0 0-1-1H5a1 1 0 0 0-1 1v10a1 1 0 0 0 1 1h3"></path></svg>';
    b.addEventListener('click', () => void copy(value)); return b;
  };
  const status = text('div', 'meta-muted', ''); status.append(createLoadingState({ label: t('screens.show_keys_view.text_003') })); screen.append(status);
  function valueRow(label, value, copyLabel) {
    const section = document.createElement('div'); section.className = 'key-display-field';
    section.append(text('span', 'field-label', label));
    const row = document.createElement('div'); row.className = 'key-value-row'; row.append(text('div', 'key-value key-value--compact', value), copyIcon(value, copyLabel));
    section.append(row); return section;
  }
  if (!kind) {
    const list = document.createElement('div'); list.className = 'nav-list key-list';
    for (const id of ['blockchain', 'access']) {
      const card = document.createElement('article'); card.className = 'key-card stack key-card--separated';
      card.append(text('h3', 'field-label', labels[id]), text('p', 'meta-muted', tr(`${id}_hint`)));
      const pub = valueRow(tr('public'), '…', tr('copy_public')); pub.dataset.keyKind = id; card.append(pub);
      card.append(button(tr('show'), () => navigate(`devices/keys/${id}`))); list.append(card);
    }
    screen.append(list);
  } else {
    const card = document.createElement('article'); card.className = 'key-card stack';
    card.append(text('h3', 'field-label', labels[kind]));
    const values = document.createElement('div'); values.className = 'stack';
    card.append(values); screen.append(card);
    screen.cleanup = () => { if (disposed) return; disposed = true; life.abort(); keys = null; };
  }
  if (!kind) screen.cleanup = () => { disposed = true; life.abort(); keys = null; };
  void (async () => {
    try {
      if (!state.session.login || !state.session.storagePwdInMemory) throw new Error('No unlocked session');
      const login = state.session.login;
      const saved = await loadEncryptedUserSecrets(login, state.session.storagePwdInMemory);
      const requested = kind ? [kind] : ['blockchain', 'access'];
      const result = {};
      for (const id of requested) {
        const pkcs8 = id === 'blockchain' ? saved?.blockchainKey : saved?.clientKey;
        result[id] = pkcs8 ? await exportStoredEd25519(pkcs8) : null;
      }
      if (disposed) return;
      if (requested.some(id => !result[id]?.publicKey)) {
        const user = await authService.getUser(login);
        for (const id of requested) if (!result[id]?.publicKey) {
          const bytes = base64ToBytes(id === 'blockchain' ? user.blockchainKey : user.clientKey);
          if (bytes.length === 32) result[id] = { publicKey: bytesToBase58(bytes) };
        }
      }
      if (disposed) return;
      if (kind) {
        keys = result[kind];
        if (!keys?.publicKey || !keys?.shortKey) { status.textContent = tr('partial'); return; }
        status.textContent = '';
        values.append(valueRow(tr('public'), keys.publicKey, tr('copy_public')));
        if (kind === 'blockchain') values.append(valueRow(tr('full'), keys.fullKey, tr('copy_private')), text('p', 'meta-muted', tr('import')));
        else values.append(valueRow(tr('short'), keys.shortKey, tr('copy_private')));
      }
      else {
        screen.querySelectorAll('[data-key-kind]').forEach(node => {
          const id = node.dataset.keyKind; const value = node.querySelector('.key-value');
          const pub = result[id]?.publicKey || tr('unavailable'); value.textContent = pub;
          const copyButton = node.querySelector('button'); copyButton.disabled = !result[id]?.publicKey;
          copyButton.addEventListener('click', () => { if (result[id]?.publicKey) void copy(result[id].publicKey); });
        });
        status.textContent = Object.values(result).every(value => value?.publicKey) ? t('screens.show_keys_view.text_015') : tr('partial');
      }
    } catch { if (!disposed) status.textContent = t('screens.show_keys_view.text_006'); }
  })();
  return screen;
}
