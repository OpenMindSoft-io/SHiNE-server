import { t } from '../i18n/index.js';
export function renderPageLabel(titleRu, pageId, collapsed, onToggle) {
  const label = document.createElement('div');
  label.className = `page-label${collapsed ? ' is-collapsed' : ''}`;

  const toggle = document.createElement('button');
  toggle.type = 'button';
  toggle.className = 'page-label-toggle';
  toggle.title = collapsed ? t('screens.page_label.text_002') : t('screens.page_label.text_003');
  toggle.setAttribute(
    'aria-label',
    collapsed ? t('screens.page_label.text_004') : t('screens.page_label.text_005'),
  );
  toggle.addEventListener('click', onToggle);

  if (!collapsed) {
    label.append(toggle);

    const content = document.createElement('div');
    content.className = 'page-label-content';

    const hint = document.createElement('div');
    hint.className = 'page-label-hint';
    hint.textContent = t('screens.page_label.text_001');

    const caption = document.createElement('div');
    caption.className = 'page-label-caption';
    caption.textContent = `${titleRu} (${pageId})`;

    content.append(hint, caption);
    label.append(content);
  } else {
    label.append(toggle);
  }

  return label;
}
