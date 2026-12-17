import { t } from '../i18n/index.js';

// Use the browser's modal focus management with SHiNE surfaces and controls.
function openPanel({ title, signal, content }) {
  const panel = document.createElement('dialog');
  panel.className = 'modal-card app-panel';
  panel.setAttribute('aria-label', title);
  const close = document.createElement('button');
  close.type = 'button';
  close.className = 'app-panel__close';
  close.textContent = '×';
  close.setAttribute('aria-label', t('app_panel.close'));
  const heading = document.createElement('h2');
  heading.className = 'modal-title';
  heading.textContent = title;
  const header = document.createElement('header');
  header.append(heading, close);
  panel.append(header, content);
  const dismiss = () => panel.close();
  close.addEventListener('click', dismiss);
  panel.addEventListener('click', event => {
    if (event.target !== panel) return;
    const rect = panel.getBoundingClientRect();
    if (event.clientX < rect.left || event.clientX > rect.right ||
        event.clientY < rect.top || event.clientY > rect.bottom) dismiss();
  });
  signal?.addEventListener('abort', dismiss, { once: true });
  panel.addEventListener('close', () => {
    signal?.removeEventListener('abort', dismiss);
    panel.remove();
  }, { once: true });
  document.body.append(panel);
  panel.showModal();
  return panel;
}

export function createHelpButton({ title, text, signal }) {
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'help-button';
  button.textContent = '?';
  button.title = title;
  button.setAttribute('aria-label', title);
  button.setAttribute('aria-haspopup', 'dialog');
  button.addEventListener('click', () => {
    if (signal?.aborted) return;
    const body = document.createElement('div');
    body.className = 'app-panel__body';
    body.tabIndex = 0;
    body.textContent = text;
    openPanel({ title, signal, content: body });
  });
  return button;
}

export function promptDialog({ title, value = '', type = 'text', signal }) {
  if (signal?.aborted) return Promise.resolve(null);
  const form = document.createElement('form');
  form.className = 'app-panel__body stack';
  form.method = 'dialog';
  const field = document.createElement('input');
  field.className = 'input';
  field.type = type;
  field.autocomplete = 'off';
  field.autofocus = true;
  field.value = value;
  field.setAttribute('aria-label', title);
  const submit = document.createElement('button');
  submit.className = 'primary-btn';
  submit.value = 'ok';
  submit.textContent = t('app_panel.next');
  form.append(field, submit);
  const panel = openPanel({ title, signal, content: form });
  panel.classList.add('app-panel--input');
  return new Promise(resolve => panel.addEventListener('close', () => {
    resolve(!signal?.aborted && panel.returnValue === 'ok' ? field.value : null);
    field.value = '';
  }, { once: true }));
}
