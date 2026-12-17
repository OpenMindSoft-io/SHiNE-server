import { t } from '../i18n/index.js';

/** Общий экран ожидания локальной генерации ключей. Без ложного процента выполнения. */
export function createSecretGenerationOverlay() {
  const overlay = document.createElement('div');
  overlay.className = 'secret-generation-overlay';
  overlay.hidden = true;
  overlay.setAttribute('role', 'status');
  overlay.setAttribute('aria-live', 'polite');

  const card = document.createElement('div');
  card.className = 'secret-generation-card stack';

  const spinner = document.createElement('div');
  spinner.className = 'secret-generation-spinner';
  spinner.setAttribute('aria-hidden', 'true');

  const title = document.createElement('div');
  title.className = 'secret-generation-title';
  title.textContent = t('components.secret_generation_overlay.title');

  const description = document.createElement('p');
  description.className = 'secret-generation-description';
  description.textContent = t('components.secret_generation_overlay.description');

  card.append(spinner, title, description);
  overlay.append(card);
  return {
    overlay,
    show() { overlay.hidden = false; },
    hide() { overlay.hidden = true; },
  };
}
