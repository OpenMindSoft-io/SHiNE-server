import { t } from '../i18n/index.js';
import { renderUserAvatar } from './avatar-image.js';

let activeClose = null;

/**
 * Тот же экземпляр Avatar переносится во всплывающее окно, а затем обратно.
 * Так сохраняются уже загруженная фотография и blob URL, который может быть
 * отозван загрузчиком после onload; клонировать img/src здесь нельзя.
 */
export function attachProfileAvatarPreview(slot, card) {
  if (!slot || !card) return { cleanup() {} };
  const trigger = document.createElement('button');
  trigger.type = 'button';
  trigger.className = 'user-profile-avatar-trigger';
  trigger.setAttribute('aria-label', t('screens.profile_avatar_preview.open'));

  const avatar = renderUserAvatar({
    login: card.login,
    firstName: card.firstName,
    lastName: card.lastName,
    avatar: card.avatar,
    size: 'xl',
    className: 'user-profile-hero-avatar',
    official: card.accountRole === 'primary',
  });
  trigger.append(avatar);
  slot.append(trigger);

  let closePreview = null;
  trigger.addEventListener('click', () => {
    if (closePreview) return;
    activeClose?.({ restoreFocus: false });
    const overlay = document.createElement('div');
    overlay.className = 'profile-avatar-preview';
    overlay.setAttribute('role', 'dialog');
    overlay.setAttribute('aria-modal', 'true');
    overlay.setAttribute('aria-label', t('screens.profile_avatar_preview.dialog'));

    const largeButton = document.createElement('button');
    largeButton.type = 'button';
    largeButton.className = 'profile-avatar-preview__image';
    largeButton.setAttribute('aria-label', t('screens.profile_avatar_preview.close'));
    largeButton.append(avatar);
    overlay.append(largeButton);

    const onKey = (event) => {
      if (event.key === 'Escape') close();
    };
    const onPopState = () => close({ restoreFocus: false });
    const close = ({ restoreFocus = true } = {}) => {
      if (closePreview !== close) return;
      closePreview = null;
      if (activeClose === close) activeClose = null;
      document.removeEventListener('keydown', onKey);
      window.removeEventListener('popstate', onPopState);
      // При обновлении карточки или уходе со страницы прежний trigger уже может быть удалён.
      if (trigger.isConnected) trigger.append(avatar);
      overlay.remove();
      if (restoreFocus && trigger.isConnected) trigger.focus({ preventScroll: true });
    };
    closePreview = close;
    activeClose = close;
    overlay.addEventListener('click', (event) => {
      if (event.target === overlay || event.target.closest('.profile-avatar-preview__image')) close();
    });
    document.addEventListener('keydown', onKey);
    window.addEventListener('popstate', onPopState);
    (document.getElementById('modal-root') || document.body).append(overlay);
    largeButton.focus({ preventScroll: true });
  });

  return {
    cleanup() { closePreview?.({ restoreFocus: false }); },
  };
}
