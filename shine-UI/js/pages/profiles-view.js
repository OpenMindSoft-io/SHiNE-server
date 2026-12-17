import { t } from '../i18n/index.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { createTopBar } from '../components/topbar.js';
import {
  MULTI_PROFILE_ENABLED,
  closeAllSavedProfiles,
  closeSavedProfile,
  getSavedProfiles,
  prepareAddProfileLogin,
  switchToSavedProfile,
} from '../state.js';
import { actionErrorText } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'profiles-view', get title() { return t('screens.profiles_view.text_001'); } };

function reloadTo(path) {
  const clean = String(path || '/profile').trim() || '/profile';
  window.location.assign(clean.startsWith('/') ? clean : `/${clean}`);
}

export function render({navigate, chrome}) {
  if (!MULTI_PROFILE_ENABLED) {
    queueMicrotask(() => navigate('profile-view'));
    return document.createElement('section');
  }
  const screen = document.createElement('section');
  screen.className = 'stack profiles-screen';

  chrome?.setTopbar(createTopBar({
    title: t('screens.profiles_view.text_002'),
    back: { label: '←', onClick: () => navigate('profile-view') },
  }));

  const intro = document.createElement('div');
  intro.className = 'meta-muted profiles-summary';

  const list = document.createElement('div');
  list.className = 'stack profiles-list';

  const status = document.createElement('div');
  status.className = 'status-line';
  status.hidden = true;

  const actions = document.createElement('div');
  actions.className = 'stack profiles-actions';

  const addButton = document.createElement('button');
  addButton.type = 'button';
  addButton.className = 'secondary-btn';
  addButton.textContent = t('screens.profiles_view.text_003');
  addButton.addEventListener('click', async () => {
    addButton.disabled = true;
    status.hidden = false;
    status.className = 'status-line';
    status.textContent = t('screens.profiles_view.text_004');
    try {
      await prepareAddProfileLogin();
      navigate('login-view');
    } catch (error) {
      status.className = 'status-line is-unavailable';
      status.textContent = actionErrorText(t('screens.profiles_view.text_013'), error);
      addButton.disabled = false;
    }
  });

  const closeAllButton = document.createElement('button');
  closeAllButton.type = 'button';
  closeAllButton.className = 'destructive-btn profiles-close-all';
  closeAllButton.textContent = t('screens.profiles_view.text_005');
  closeAllButton.addEventListener('click', async () => {
    const profiles = getSavedProfiles();
    if (!profiles.length) return;
    const confirmed = await confirmDialog({ title: t('screens.profiles_view.text_006'), text: t('screens.profiles_view.text_017'), confirmLabel: t('screens.profiles_view.text_007'), danger: true });
    if (!confirmed) return;
    closeAllButton.disabled = true;
    status.hidden = false;
    status.textContent = t('screens.profiles_view.text_008');
    try {
      await closeAllSavedProfiles();
      reloadTo('/start');
    } catch (error) {
      status.className = 'status-line is-unavailable';
      status.textContent = actionErrorText(t('screens.profiles_view.text_014'), error);
      closeAllButton.disabled = false;
    }
  });

  actions.append(addButton, closeAllButton);
  screen.append(intro, list, status, actions);

  const renderList = () => {
    const profiles = getSavedProfiles();
    intro.textContent = profiles.length ? '' : t('screens.profiles_view.text_018');
    intro.hidden = profiles.length > 0;
    closeAllButton.disabled = profiles.length === 0;
    list.innerHTML = '';

    profiles.forEach((profile) => {
      const row = document.createElement('div');
      row.className = `card profiles-row${profile.isActive ? ' is-active' : ''}`;

      const select = document.createElement('button');
      select.type = 'button';
      select.className = 'profiles-select';
      select.innerHTML = `<span class="profiles-login">${profile.login}</span>${profile.isActive ? t('screens.profiles_view.text_019') : ''}`;
      select.disabled = profile.isActive;
      select.addEventListener('click', async () => {
        if (profile.isActive) return;
        const confirmed = await confirmDialog({ title: t('screens.profiles_view.text_009'), text: t('screens.profiles_view.text_023', { value1: profile.login }), confirmLabel: t('screens.profiles_view.text_010') });
        if (!confirmed) return;
        status.hidden = false;
        status.className = 'status-line';
        status.textContent = t('screens.profiles_view.text_024', { value1: profile.login });
        try {
          await switchToSavedProfile(profile.login);
          reloadTo('/profile');
        } catch (error) {
          status.className = 'status-line is-unavailable';
          status.textContent = actionErrorText(t('screens.profiles_view.text_015'), error);
        }
      });

      const close = document.createElement('button');
      close.type = 'button';
      close.className = 'profiles-close';
      close.setAttribute('aria-label', t('screens.profiles_view.text_025', { value1: profile.login }));
      close.title = t('screens.profiles_view.text_011');
      close.textContent = '×';
      close.addEventListener('click', async () => {
        const others = profiles.filter((item) => item.login.toLowerCase() !== profile.login.toLowerCase());
        const message = profile.isActive
          ? (others.length
            ? t('screens.profiles_view.text_020')
            : t('screens.profiles_view.text_021'))
          : t('screens.profiles_view.text_022');
        if (!await confirmDialog({ title: t('screens.profiles_view.text_026', { value1: profile.login }), text: message, confirmLabel: t('screens.profiles_view.text_012'), danger: true })) return;

        status.hidden = false;
        status.className = 'status-line';
        status.textContent = t('screens.profiles_view.text_027', { value1: profile.login });
        try {
          const result = await closeSavedProfile(profile.login);
          if (profile.isActive) {
            reloadTo(result.nextProfile ? '/profile' : '/start');
            return;
          }
          status.hidden = true;
          renderList();
        } catch (error) {
          status.className = 'status-line is-unavailable';
          status.textContent = actionErrorText(t('screens.profiles_view.text_016'), error);
        }
      });

      row.append(select, close);
      list.append(row);
    });
  };

  renderList();
  return screen;
}
