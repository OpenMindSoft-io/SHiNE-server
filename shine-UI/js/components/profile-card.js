import { accountTypeLabelKey } from '../services/account-voting.js';
import { t, th } from '../i18n/index.js';
// data-profile-list / data-self-profile-action / data-profile-action обрабатывают profile-view.js и user-profile-view.js.
import { iconHtml } from './ui-icon.js';

export function escapeProfileHtml(text) {
  return String(text || '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

const esc = escapeProfileHtml;

// Карточка статуса у аватара: кто подтвердил этот аккаунт и кого подтвердил он сам.
function statusSideHtml({ kind, title, active, received, given, verb, showGiven = true }) {
  const isOfficial = kind === 'primary';
  const receivedKind = isOfficial ? 'primary_received' : 'shine_received';
  const givenKind = isOfficial ? 'primary_given' : 'shine_given';
  return `
    <section class="pf-sc pf-sc--${esc(kind)}${active ? ' is-active' : ' is-empty'}" aria-label="${esc(title)}">
      <div class="pf-sc__title">${esc(title)}</div>
      <button type="button" class="pf-sc__row" data-profile-list="${receivedKind}" aria-label="${esc(title)}${th('remaining.html_profile_card.confirmed_by')}${Number(received || 0)}">
        <strong>${Number(received || 0)}</strong><span>${th('screens.profile_card.text_017')}</span>
      </button>
      ${showGiven ? `<button type="button" class="pf-sc__row" data-profile-list="${givenKind}" aria-label="${esc(title)}: ${esc(verb)} ${Number(given || 0)}">
        <strong>${Number(given || 0)}</strong><span>${esc(verb)}</span>
      </button>` : ''}
    </section>`;
}

function statHtml({ kind, label, valueHtml, ariaLabel }) {
  return `
    <button type="button" class="pf-stat" data-profile-list="${esc(kind)}" aria-label="${esc(ariaLabel)}">
      <span class="pf-stat-value">${valueHtml}</span>
      <span class="pf-stat-label">${esc(label)}</span>
    </button>`;
}

function contactRows(card) {
  return [
    [t('screens.profile_card.text_006'), card?.web],
    [t('screens.profile_card.text_007'), card?.phone],
    [t('screens.profile_card.text_008'), card?.address],
  ]
    .filter(([, value]) => String(value || '').trim())
    .map(([label, value]) => `
      <div class="pf-row">
        <span class="pf-row-label">${esc(label)}</span>
        <span class="pf-row-value">${esc(value)}</span>
      </div>`)
    .join('');
}

/**
 * @param {object} opts
 * @param {object} opts.card        карточка профиля (loadUserProfileCard)
 * @param {string} opts.login       логин на случай, если в карточке его нет
 * @param {string} opts.tilesHtml   плитки действий (свои/чужие)
 * @param {string} [opts.tilesWrapClass] доп. класс обёртки плиток (для меню «Добавить»)
 * @param {string} [opts.beforeTilesHtml] разметка внутри обёртки перед плитками
 */
export function profileCardHtml({ card, login = '', tilesHtml = '', tilesWrapClass = '', beforeTilesHtml = '', isSelf = true }) {
  const stats = card?.stats || {};
  const official = card?.accountRole === 'primary';
  const shining = card?.shineStatus === 'shining';
  const cardLogin = String(card?.login || login || '').trim().replace(/^@+/, '');
  const fullName = [card?.firstName, card?.lastName].map((v) => String(v || '').trim()).filter(Boolean).join(' ');
  const displayName = fullName || cardLogin || t('screens.profile_card.text_012');
  const about = String(card?.about || '').trim();
  const spiritualPath = String(card?.spiritualPath || '').trim();
  const contacts = contactRows(card);
  const aboutRow = (about || isSelf) ? `
      <div class="pf-row pf-row--block">
        <span class="pf-row-label">${th('screens.profile_card.text_018')}</span>
        <p class="pf-row-text${about ? '' : ' is-empty'}">${esc(about || t('screens.profile_card.text_013'))}</p>
      </div>` : '';
  const pathRow = spiritualPath ? `
      <div class="pf-row pf-row--block">
        <span class="pf-row-label">${th('screens.profile_card.text_019')}</span>
        <p class="pf-row-text">${esc(spiritualPath)}</p>
      </div>` : '';
  const detailButtons = (contacts || pathRow) ? `<div class="pf-detail-actions">${contacts ? `<button type="button" class="ui-button" data-profile-detail="contacts">${th('screens.profile_card.text_008')}</button>` : ''}${pathRow ? `<button type="button" class="ui-button" data-profile-detail="path">${th('screens.profile_card.text_019')}</button>` : ''}</div>` : '';
  const listInner = aboutRow + detailButtons + (contacts ? `<div class="pf-detail-panel" data-profile-panel="contacts" hidden>${contacts}</div>` : '') + (pathRow ? `<div class="pf-detail-panel" data-profile-panel="path" hidden>${pathRow}</div>` : '');
  const listHtml = listInner.trim() ? `<div class="pf-list">${listInner}</div>` : '';
  const friends = Number(stats.friendsCount || 0);
  const closeFriends = Number(stats.closeFriendsCount || 0);

  const shineReceived = Number(stats.shineReceivedCount || 0);
  const shineGiven = Number(stats.shineGivenCount || 0);
  const primaryReceived = Number(stats.primaryReceivedCount || 0);
  const primaryGiven = Number(stats.primaryGivenCount || 0);
  const verb = t('screens.registration_identity.given');
  const officialSide = (official || card?.accountRole === 'organization')
    ? statusSideHtml({ kind: 'primary', title: t('screens.profile_card.text_001'), active: true, received: primaryReceived, given: primaryGiven, verb, showGiven: official }) : '';
  const shineSide = shining
    ? statusSideHtml({ kind: 'shine', title: t('screens.profile_card.text_002'), active: true, received: shineReceived, given: shineGiven, verb, showGiven: official }) : '';

  return `
    <div class="pf-hero" aria-label="${th('remaining.html_profile_card.profile')}${esc(cardLogin)}">
      <div class="pf-identity">
        <div class="pf-side pf-side--left">${officialSide}</div>
        <div class="pf-avatar user-profile-avatar-slot${shining ? ' is-shining' : ''}"></div>
        <div class="pf-side pf-side--right">${shineSide}</div>
      </div>
      <h2 class="pf-name">${esc(displayName)}</h2>
      <div class="pf-login">${esc(cardLogin)}</div>
      <div class="pf-login">${th(`screens.registration_identity.${accountTypeLabelKey(card?.accountRole)}`)}</div>
    </div>

    <div class="pf-stats">
      <button type="button" class="pf-stat pf-stat--relations" data-profile-list="friends" aria-label="${esc(t('screens.profile_card.text_014', { value1: friends, value2: closeFriends }))}">
        <span class="pf-stat-relation"><strong class="pf-stat-value">${closeFriends}</strong><span class="pf-stat-label">${esc(t('remaining.share.close_friends'))}</span></span>
        <span class="pf-stat-relation"><strong class="pf-stat-value">${friends}</strong><span class="pf-stat-label">${esc(t('screens.profile_card.text_003'))}</span></span>
      </button>
      ${statHtml({ kind: 'channels_owned', label: t('screens.profile_card.text_004'), valueHtml: String(Math.max(0, Number(stats.ownedPublicChannelsCount || 0) - 1)), ariaLabel: t('screens.profile_card.text_015', { value1: Math.max(0, Number(stats.ownedPublicChannelsCount || 0) - 1) }) })}
      ${statHtml({ kind: 'channels_following', label: t('screens.profile_card.text_005'), valueHtml: String(Number(stats.followingChannelsCount || 0)), ariaLabel: t('screens.profile_card.text_016', { value1: Number(stats.followingChannelsCount || 0) }) })}
    </div>

    ${tilesHtml ? `
      <div class="pf-tiles-wrap user-profile-actions-wrap ${esc(tilesWrapClass)}">
        ${beforeTilesHtml}
        <div class="pf-tiles user-profile-actions">${tilesHtml}</div>
      </div>` : ''}

    ${listHtml}`;
}

export function attachProfileDetails(root) {
  root.querySelectorAll('[data-profile-detail]').forEach((button) => {
    button.addEventListener('click', async () => {
      const panel = root.querySelector(`[data-profile-panel="${button.dataset.profileDetail}"]`);
      if (!panel) return;
      const { openSheet } = await import('./sheet.js');
      const content = panel.cloneNode(true);
      content.hidden = false;
      openSheet({ title: button.textContent.trim(), content });
    });
  });
}

export function profileTileHtml({ icon, label, attrs = '', iconMarkup = '' }) {
  return `<button type="button" class="pf-tile user-profile-action-btn" ${attrs}>${iconMarkup || iconHtml(icon)}<span>${esc(label)}</span></button>`;
}
