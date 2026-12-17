import { t, th } from '../i18n/index.js';
import { navigate } from '../router.js';

function escapeHtml(text) {
  return String(text || '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

export function openAuthRequiredModal({
  title = t('remaining.auth_required.sign_in_required'),
  text = t('remaining.auth_required.this_section_is_available_after_you_sign_in'),
} = {}) {
  const root = document.getElementById('modal-root');
  if (!(root instanceof HTMLElement)) {
    window.alert(`${title}\n\n${text}`);
    return;
  }
  root.innerHTML = `
    <div class="modal" id="auth-required-modal">
      <div class="modal-card stack">
        <h3 class="modal-title">${escapeHtml(title)}</h3>
        <p class="meta-muted" style="white-space: pre-wrap; line-height: 1.45;">${escapeHtml(text)}</p>
        <div class="form-actions-grid">
          <button class="secondary-btn" type="button" id="auth-required-login">${th('remaining.auth_required.sign_in')}</button>
          <button class="primary-btn" type="button" id="auth-required-register">${th('remaining.auth_required.register')}</button>
        </div>
      </div>
    </div>
  `;

  const close = () => { root.innerHTML = ''; };
  root.querySelector('#auth-required-login')?.addEventListener('click', () => {
    close();
    navigate('login-view');
  });
  root.querySelector('#auth-required-register')?.addEventListener('click', () => {
    close();
    navigate('register-view');
  });
  root.querySelector('#auth-required-modal')?.addEventListener('click', (event) => {
    if (event.target?.id === 'auth-required-modal') close();
  });
}

