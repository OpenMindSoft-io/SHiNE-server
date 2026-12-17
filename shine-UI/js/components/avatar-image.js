import { bindFileMedia } from '../services/file-transport.js';
import { t } from '../i18n/index.js';
import { state } from '../state.js';
import { buildArweaveDataUrl, validateArweaveTxId } from '../services/arweave-file-service.js';
import { getCachedAvatarObjectUrl } from '../services/arweave-avatar-cache-service.js';
import { resolvePublicFileUrl } from '../services/public-file-service.js';
import { updatedUserFileUrlAfterError } from '../services/user-file-server-service.js';
import { validatePublicPiecesRoot } from '../services/public-pieces-root.js';

function normalizeLogin(value) {
  return String(value || '').trim();
}

function pickSizeClass(size) {
  const raw = String(size || '').trim().toLowerCase();
  if (raw === 'node') return 'node-dot';
  if (raw === 'xs' || raw === 'xsmall' || raw === 'tiny') return 'avatar-xs';
  if (raw === 'sm' || raw === 'small') return 'avatar-sm';
  if (raw === 'md' || raw === 'medium' || raw === '') return 'avatar-md';
  if (raw === 'lg' || raw === 'big') return 'avatar-lg';
  if (raw === 'xl' || raw === 'xlarge' || raw === 'large' || raw === 'very-large') return 'avatar-xl';
  return raw || '';
}

export function buildAvatarInitials({ login, firstName = '', lastName = '' } = {}) {
  const first = String(firstName || '').trim();
  const last = String(lastName || '').trim();
  if (first || last) {
    const initials = `${(first[0] || '').toUpperCase()}${(last[0] || '').toUpperCase()}`.trim();
    if (initials) return initials;
  }
  const cleanLogin = normalizeLogin(login);
  return (cleanLogin[0] || '?').toUpperCase();
}

export function renderAvatar({
  initials = '?',
  avatar = null,
  size = 'xl',
  className = '',
  title = '',
  alt = t('remaining.avatar.avatar'),
  glow = false,
  official = false,
  authorLogin = '',
} = {}) {
  const wrap = document.createElement('div');
  const classes = new Set(['avatar', 'avatar-image', 'avatar-framed']);
  const sizeClass = pickSizeClass(size);
  if (sizeClass) classes.add(sizeClass);
  const extraClass = String(className || '').trim();
  if (extraClass) extraClass.split(/\s+/g).filter(Boolean).forEach((value) => classes.add(value));
  if (glow) classes.add('avatar-glow');
  wrap.className = Array.from(classes).join(' ');
  if (title) wrap.title = String(title);

  const fallback = document.createElement('span');
  fallback.className = 'avatar-fallback';
  fallback.textContent = String(initials || '?').trim().slice(0, 2).toUpperCase() || '?';
  wrap.append(fallback);

  if (official) {
    const badge = document.createElement('img');
    badge.className = 'avatar-official-badge';
    badge.src = '/assets/shine-official-badge.svg?v=2';
    badge.alt = '';
    badge.setAttribute('aria-hidden', 'true');
    wrap.append(badge);
  }

  const txId = String(avatar?.ar || '').trim();
  const pr = String(avatar?.pr || '').trim();
  const expectedPr = validatePublicPiecesRoot(pr) ? pr : '';
  const hasArweave = validateArweaveTxId(txId);
  const hasServerAvatar = !txId && expectedPr;
  if (!hasArweave && !hasServerAvatar) return wrap;

  const img = document.createElement('img');
  img.className = 'avatar-photo';
  img.alt = String(alt || t('screens.avatar_image.text_002'));
  img.loading = 'lazy';
  img.decoding = 'async';
  img.referrerPolicy = 'no-referrer';
  wrap.append(img);

  const setLoadedState = (loaded) => {
    wrap.classList.toggle('has-image', Boolean(loaded));
  };
  setLoadedState(false);

  if (hasServerAvatar) {
    // All public avatars use exactly the same PR/Base58 R2 object key as attachments.
    let attemptedRefresh = false;
    const onError = async (previousUrl) => {
      if (!attemptedRefresh && authorLogin) {
        attemptedRefresh = true;
        try {
          const updated = await updatedUserFileUrlAfterError({
            login: authorLogin, id: expectedPr, previousUrl,
          });
          if (updated && img.parentElement === wrap) { load(updated); return; }
        } catch { /* старый адрес останется недоступным */ }
      }
      img.removeAttribute('src'); setLoadedState(false);
    };
    let stop = () => {};
    const load = (url) => {
      stop();
      stop = bindFileMedia(img, url, { onLoad: () => setLoadedState(true), onError, isActive: () => img.parentElement === wrap });
    };
    void resolvePublicFileUrl({ pr: expectedPr, authorLogin }).then((url) => {
      if (img.parentElement === wrap) load(url);
    }).catch(() => { img.removeAttribute('src'); setLoadedState(false); });
    return wrap;
  }

  const gateway = state?.entrySettings?.arweaveServer;
  void getCachedAvatarObjectUrl({ gateway, txId, expectedPr })
    .then((objectUrl) => {
      const directUrl = buildArweaveDataUrl({ gateway, txId });
      let triedDirectUrl = false;
      let objectUrlReleased = false;
      const releaseObjectUrl = () => {
        if (objectUrlReleased) return;
        objectUrlReleased = true;
        if (objectUrl.startsWith('blob:')) {
          URL.revokeObjectURL(objectUrl);
        }
      };
      img.onload = () => {
        setLoadedState(true);
        releaseObjectUrl();
      };
      img.onerror = () => {
        if (!triedDirectUrl) {
          if (expectedPr) {
            releaseObjectUrl();
            img.removeAttribute('src');
            setLoadedState(false);
            return;
          }
          triedDirectUrl = true;
          releaseObjectUrl();
          img.src = directUrl;
          return;
        }
        releaseObjectUrl();
        img.removeAttribute('src');
        setLoadedState(false);
      };
      img.src = objectUrl;
    })
    .catch(() => {
      if (expectedPr) {
        img.removeAttribute('src');
        setLoadedState(false);
        return;
      }
      let directUrl = '';
      try {
        directUrl = buildArweaveDataUrl({ gateway, txId });
      } catch {
        directUrl = '';
      }
      if (!directUrl) {
        img.removeAttribute('src');
        setLoadedState(false);
        return;
      }
      img.onload = () => {
        setLoadedState(true);
      };
      img.onerror = () => {
        img.removeAttribute('src');
        setLoadedState(false);
      };
      img.src = directUrl;
    });

  return wrap;
}

export function renderUserAvatar({
  login,
  firstName = '',
  lastName = '',
  avatar = null,
  size = 'xl',
  className = '',
  title = '',
  glow = false,
  official = false,
  authorLogin = '',
} = {}) {
  return renderAvatar({
    initials: buildAvatarInitials({ login, firstName, lastName }),
    avatar,
    size,
    className,
    title,
    alt: t('screens.avatar_image.text_001'),
    glow,
    official,
    authorLogin: login,
  });
}
