import { attachSupportStats } from '../components/support-stats.js';
import { t, th } from '../i18n/index.js';
import { profile } from '../mock-data.js';
import { state } from '../state.js';
import { attachProfileAvatarPreview } from '../components/profile-avatar-preview.js';
import { createTopBar } from '../components/topbar.js';
import { loadUserProfileCard } from '../services/user-connections.js';
import { profileCardHtml, profileTileHtml, attachProfileDetails } from '../components/profile-card.js';
import { openShareSheet } from '../components/share-sheet.js';
import { createErrorState, createLoadingState } from '../components/feedback.js';
import { makeSharedProfileRoute, makeProfileListRoute } from '../services/shine-routes.js';
import { toUserMessage } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'profile-view', get title() { return t('screens.profile_view.text_001'); } };

// Последняя загруженная карточка своего профиля: при повторном заходе показываем её сразу и тихо обновляем.
const cardCache = new Map();

export function render({ navigate, chrome }) {
  const login = String(state.session.login || profile.login || '').trim();
  const screen = document.createElement('section');
  screen.className = 'stack user-profile-screen';

  // Ссылка на свой профиль – самое частое «поделиться» в соцсети.
  const shareProfile = () => {
    const url = new URL(window.location.href);
    url.pathname = `/${makeSharedProfileRoute(card?.login || login)}`;
    url.search = '';
    url.hash = '';
    const name = [card?.firstName, card?.lastName].map((part) => String(part || '').trim()).filter(Boolean).join(' ');
    const displayLogin = String(card?.login || login).trim();
    openShareSheet({ title: t('screens.profile_view.text_002'), kicker: name ? `${name} · ${displayLogin}` : displayLogin, text: t('screens.profile_view.text_014'), url: url.toString() });
  };
  const topbar = createTopBar({
    title: t('screens.profile_view.text_003'),
    className: 'topbar--root user-profile-header',
    actions: [{ icon: 'share', title: t('screens.profile_view.text_004'), ariaLabel: t('screens.profile_view.text_005'), className: 'profile-share-btn', onClick: shareProfile }],
  });
  chrome?.setTopbar(topbar);

  const status = document.createElement('div');
  status.className = 'user-profile-status';
  let card = cardCache.get(login.toLowerCase()) || null;
  // Первый заход – спиннер, но только если профиль грузится заметно долго.
  if (!card) status.append(createLoadingState({ label: t('screens.profile_view.text_006') }));

  const body = document.createElement('div');
  body.className = 'user-profile-body';
  screen.append(status, body);

  let avatarPreview = null;
  let disposed = false;
  function renderProfile() {
    if (!card || disposed) return;
    avatarPreview?.cleanup();
    avatarPreview = null;
    body.innerHTML = profileCardHtml({
      card,
      login,
      tilesHtml: [
        profileTileHtml({ icon: 'edit', label: t('screens.profile_view.text_007'), attrs: 'data-self-profile-action="edit"' }),
        profileTileHtml({ icon: 'wallet', label: t('screens.profile_view.text_008'), attrs: 'data-self-profile-action="wallet"' }),
        profileTileHtml({ icon: 'settings', label: t('screens.profile_view.text_009'), attrs: 'data-self-profile-action="settings"' }),
      ].join(''),
    });

    attachProfileDetails(body);
    attachSupportStats(body, { login: card.login || login, isActive: () => !disposed });
    avatarPreview = attachProfileAvatarPreview(body.querySelector('.user-profile-avatar-slot'), card);

    status.replaceChildren();
  }

  body.addEventListener('click', (event) => {
    if (!card) return;

    const listButton = event.target.closest('[data-profile-list]');
    if (listButton) {
      const kind = listButton.dataset.profileList;
      if (kind) navigate(makeProfileListRoute(card.login, kind));
      return;
    }

    const actionButton = event.target.closest('[data-self-profile-action]');
    if (actionButton) {
      const action = actionButton.dataset.selfProfileAction;
      if (action === 'edit') navigate('profile-edit-view');
      if (action === 'wallet') navigate('wallet-view');
      if (action === 'settings') navigate('settings-view');
      return;
    }

  });

  async function refresh() {
    if (state.session.isLocalDemo) {
      status.textContent = t('screens.profile_view.text_010');
      return;
    }
    const fresh = await loadUserProfileCard(login);
    if (disposed || (!screen.isConnected && card)) return;
    // Та же карточка – не перерисовываем, иначе аватар и счётчики мигают.
    if (card && JSON.stringify(card) === JSON.stringify(fresh)) return;
    card = fresh;
    cardCache.set(login.toLowerCase(), card);
    renderProfile();
  }

  renderProfile();

  const showLoadError = (error) => {
    if (card) return;
    status.replaceChildren(createErrorState({
      title: t('screens.profile_view.text_011'),
      text: toUserMessage(error, t('screens.profile_view.text_013')),
      onRetry: () => {
        status.replaceChildren(createLoadingState({ label: t('screens.profile_view.text_012'), delayMs: 0 }));
        refresh().catch(showLoadError);
      },
    }));
  };
  refresh().catch(showLoadError);

  screen.cleanup = () => {
    disposed = true;
    avatarPreview?.cleanup();
    avatarPreview = null;
  };
  return screen;
}
