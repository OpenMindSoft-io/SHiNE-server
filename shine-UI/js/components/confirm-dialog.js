import { t } from '../i18n/index.js';
// Возвращает Promise<boolean>: true — подтвердили, false — отмена, Escape или тап мимо.
export function confirmDialog({
  title = t('remaining.confirmation.confirm_action'),
  text = '',
  confirmLabel = t('remaining.confirmation.yes'),
  cancelLabel = t('remaining.confirmation.cancel'),
  danger = false,
  aboveEditor = false,
  rememberChoice = null,
  infoOnly = false,
  signal = null,
} = {}) {
  return new Promise((resolve) => {
    if (signal?.aborted) { resolve(false); return; }
    const opener = document.activeElement;
    const modal = document.createElement('div');
    modal.translate = false;
    modal.className = `modal confirm-dialog${aboveEditor ? ' confirm-dialog--above-editor' : ''}`;
    modal.innerHTML = `
      <div class="modal-card confirm-dialog__card" role="alertdialog" aria-modal="true" aria-labelledby="confirm-dialog-title">
        <h2 class="modal-title" id="confirm-dialog-title"></h2>
        <p class="confirm-dialog__text"></p>
        <div class="form-actions-grid">
          <button type="button" class="secondary-btn" data-answer="no"></button>
          <button type="button" class="${danger ? 'destructive-btn confirm-dialog__danger' : 'primary-btn'}" data-answer="yes"></button>
        </div>
      </div>
    `;
    modal.querySelector('.modal-title').textContent = title;
    const textEl = modal.querySelector('.confirm-dialog__text');
    textEl.textContent = text;
    textEl.hidden = !text;
    let rememberCheckbox = null;
    if (rememberChoice?.label) {
      const label = document.createElement('label');
      label.className = 'confirm-dialog__remember';
      rememberCheckbox = document.createElement('input');
      rememberCheckbox.type = 'checkbox';
      const explanation = document.createElement('span');
      explanation.textContent = rememberChoice.label;
      label.append(rememberCheckbox, explanation);
      modal.querySelector('.form-actions-grid').before(label);
    }
    modal.querySelector('[data-answer="no"]').textContent = cancelLabel;
    modal.querySelector('[data-answer="yes"]').textContent = confirmLabel;
    if (infoOnly) {
      modal.querySelector('[data-answer="no"]').remove();
      modal.querySelector('.form-actions-grid').classList.add('form-actions-grid--single');
    }

    let finished = false;
    const onAbort = () => finish(false);
    const finish = (answer) => {
      if (finished) return;
      finished = true;
      signal?.removeEventListener('abort', onAbort);
      document.removeEventListener('keydown', onKeydown, true);
      modal.remove();
      opener?.focus?.();
      if (answer && rememberCheckbox?.checked) rememberChoice?.onConfirm?.();
      resolve(answer);
    };
    const onKeydown = (event) => {
      if (event.key === 'Escape') { event.stopPropagation(); finish(false); }
    };
    modal.addEventListener('click', (event) => {
      if (event.target === modal) { finish(false); return; }
      const answer = event.target.closest('[data-answer]')?.dataset.answer;
      if (answer) finish(answer === 'yes');
    });
    document.addEventListener('keydown', onKeydown, true);
    document.body.append(modal);
    signal?.addEventListener('abort', onAbort, { once: true });
    modal.querySelector(infoOnly ? '[data-answer="yes"]' : '[data-answer="no"]').focus();
  });
}
