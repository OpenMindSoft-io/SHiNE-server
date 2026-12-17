import { FAMILY_KINDS, declaredKind, confirmedFamily, applyRelationChoice } from '../services/relation-kinds.js';
import { confirmationRights, personalRelationRights } from '../services/account-voting.js';
import { t } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { confirmPublicHistoryAction } from '../services/public-history-consent.js';
import { createErrorState, createLoadingState } from '../components/feedback.js';
import { authService, state } from '../state.js';
import { loadRelationsForPair, loadUserProfileCard } from '../services/user-connections.js';
import { navigateBack } from '../router.js';
import { escapeProfileHtml } from '../components/profile-card.js';
import { showToast } from '../services/channels-ux.js';
import { toUserMessage } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'user-relation-manage-view', get title() { return t('screens.user_relation_manage_view.text_001'); } };

const SOCIAL_LABELS = {
  get none() { return t('screens.user_relation_manage_view.text_037'); },
  get contact() { return t('screens.user_relation_manage_view.text_038'); },
  get friend() { return t('screens.user_relation_manage_view.text_039'); },
  get close_friend() { return t('screens.user_relation_manage_view.text_040'); },
};

const MUTUAL_LABELS = {
  get contact() { return t('screens.user_relation_manage_view.text_041'); },
  get friend() { return t('screens.user_relation_manage_view.text_042'); },
  get close_friend() { return t('screens.user_relation_manage_view.text_043'); },
};

const tr = (key, vars) => t(`screens.user_relation_manage_view.${key}`, vars);
const esc = escapeProfileHtml;
function label(kind) {
  switch (kind) {
    case 'parent': return tr('family_parent');
    case 'child': return tr('family_child');
    case 'sibling': return tr('family');
    default: return SOCIAL_LABELS[kind];
  }
}
function relationSummaryHtml(flags = {}) {
  const outgoing = declaredKind(flags, 'out');
  const incoming = declaredKind(flags, 'in');
  if (confirmedFamily(flags)) return `<div class="relation-manage-mutual"><strong>${esc(tr('family_mutual'))}</strong></div>`;
  if (outgoing === incoming && !FAMILY_KINDS.includes(outgoing)) {
    return `<div class="relation-manage-mutual"><strong>${esc(outgoing === 'none' ? label(outgoing) : MUTUAL_LABELS[outgoing])}</strong></div>`;
  }
  const row = (direction, kind) => {
    const family = FAMILY_KINDS.includes(kind);
    const value = kind === 'none' ? tr(direction === 'text_045' ? 'out_none' : 'in_none') : tr(`as_${kind}`);
    return `<div class="relation-manage-current-row"><span>${esc(kind === 'none' ? value : tr(direction))}</span>${kind === 'none' ? '' : `<strong>${esc(value)}${family ? `<small class="relation-manage-pending">${esc(tr('family_pending'))}</small>` : ''}</strong>`}</div>`;
  };
  return `<div class="relation-manage-current">${row('text_045', outgoing)}${row('text_046', incoming)}</div>`;
}
function choice(kind, text, current) {
  return `<button type="button" class="secondary-btn relation-manage-choice${current === kind ? ' is-active' : ''}" data-social-kind="${kind}">${esc(text)}</button>`;
}
function editorHtml(flags, mode, rights) {
  const current = declaredKind(flags);
  if (mode === 'family' && rights.family) return `
    <strong>${esc(tr('family_choose'))}</strong>
    <div class="relation-manage-choices">${choice('parent', tr('choose_parent'), current)}${choice('child', tr('choose_child'), current)}${choice('sibling', tr('choose_sibling'), current)}</div>
    <p class="relation-manage-note">${esc(tr('family_explanation'))}</p>
    <button type="button" class="secondary-btn" data-edit="social">${esc(tr('back'))}</button>`;
  return `<strong>${esc(tr('choose'))}</strong><div class="relation-manage-choices">${(rights.friend ? ['none', 'contact', 'friend', 'close_friend'] : ['none', 'contact']).map(kind => choice(kind, label(kind), current)).join('')}</div>
    ${rights.family ? `<button type="button" class="secondary-btn relation-manage-family-choice" data-edit="family">${esc(tr('family'))}</button>
    <p class="relation-manage-note">${esc(tr('family_separate'))}</p>` : ''}
    <button type="button" class="secondary-btn" data-edit="summary">${esc(tr('cancel'))}</button>`;
}
function attestationHtml(flags, kind) {
  const official = kind === 'official_account';
  const outgoing = official ? flags.outOfficialAccount : flags.outShineConfirmed;
  const incoming = official ? flags.inOfficialAccount : flags.inShineConfirmed;
  return `<section class="card stack relation-manage-card relation-manage-card--${official ? 'official' : 'shine'}">
      <div class="relation-manage-card-head"><strong>${esc(tr(official ? 'official_title' : 'shine_title'))}</strong></div>
      <div class="relation-manage-confirmations">
        <div class="relation-manage-confirmation">${esc(tr(official ? (outgoing ? 'official_out_yes' : 'official_out_no') : (outgoing ? 'shine_out_yes' : 'shine_out_no')))}</div>
        <div class="relation-manage-confirmation">${esc(tr(official ? (incoming ? 'official_in_yes' : 'official_in_no') : (incoming ? 'shine_in_yes' : 'shine_in_no')))}</div>
      </div>
      <button type="button" class="secondary-btn relation-manage-confirm-btn" data-confirm="${kind}">${esc(tr(outgoing ? 'remove_confirmation' : 'add_confirmation'))}</button>
    </section>`;
}

export function render({ route, chrome }) {
  const targetLogin = String(route?.params?.login || '').trim();
  const selfLogin = String(state.session.login || '').trim();
  const screen = document.createElement('section');
  screen.className = 'stack relation-manage-screen';

  const body = document.createElement('div');
  body.className = 'stack relation-manage-body';
  const status = document.createElement('div');
  status.className = 'status-line relation-manage-status';

  chrome?.setTopbar(createTopBar({
    title: t('screens.user_relation_manage_view.text_002'),
    back: { label: '←', onClick: () => navigateBack() },
  }));
  screen.append(status, body);

  let flags = {};
  let selfCard = null;
  let targetCard = null;
  let busy = false;
  let mode = 'summary';
  let disposed = false;
  const modalLifetime = new AbortController();
  screen.cleanup = () => { disposed = true; modalLifetime.abort(); };
  const identity = () => {
    const name = [targetCard?.firstName, targetCard?.lastName].filter(Boolean).join(' ');
    const login = `@${targetCard?.login || targetLogin}`;
    return name ? `${name} (${login})` : login;
  };

  async function setKind(kind, enabled) {
    await authService.setUserRelation({
      login: selfLogin,
      toLogin: targetLogin,
      kind,
      enabled,
      storagePwd: state.session.storagePwdInMemory,
    });
  }

  async function changeSocial(next) {
    await applyRelationChoice(authService, { login: selfLogin, toLogin: targetLogin, next, storagePwd: state.session.storagePwdInMemory });
  }

  function renderBody() {
    const { primary: canPrimary, shine: canShine } = confirmationRights(selfCard, targetCard);
    body.innerHTML = `
      <section class="card stack relation-manage-card relation-manage-identity">
        <strong>${esc([targetCard?.firstName, targetCard?.lastName].filter(Boolean).join(' ') || targetLogin)}</strong>
        <span>@${esc(targetCard?.login || targetLogin)}</span>
      </section>
      <section class="card stack relation-manage-card relation-manage-card--social">
        <div class="relation-manage-card-head"><strong>${esc(tr('text_049'))}</strong></div>
        ${relationSummaryHtml(flags)}
        ${mode === 'summary' ? `<button type="button" class="secondary-btn" data-edit="social">${esc(tr(declaredKind(flags) === 'none' ? 'specify' : 'edit'))}</button>` : editorHtml(flags, mode, personalRelationRights(selfCard, targetCard))}
      </section>
      ${canPrimary ? attestationHtml(flags, 'official_account') : ''}
      ${canShine ? attestationHtml(flags, 'shine_confirmed') : ''}
    `;
  }

  async function refresh({ loading = true } = {}) {
    // Спиннер – только если ответ задержался, иначе он мелькает и сдвигает экран.
    const loadingTimer = loading ? window.setTimeout(() => {
      if (screen.isConnected && !body.childElementCount) status.replaceChildren(createLoadingState({ label: t('screens.user_relation_manage_view.text_003'), delayMs: 0 }));
    }, 500) : 0;
    try { [selfCard, targetCard, flags] = await Promise.all([
      loadUserProfileCard(selfLogin),
      loadUserProfileCard(targetLogin),
      loadRelationsForPair({ currentLogin: selfLogin, targetLogin }),
    ]); } finally { window.clearTimeout(loadingTimer); }
    if (disposed) return;
    renderBody();
    status.className = 'status-line relation-manage-status';
    status.textContent = '';
  }

  const SOCIAL_DONE = {
    none: t('screens.user_relation_manage_view.text_021'),
    contact: t('screens.user_relation_manage_view.text_022'),
    friend: t('screens.user_relation_manage_view.text_023'),
    close_friend: t('screens.user_relation_manage_view.text_024'),
  };

  // Выбор сохраняется прямо на нажатой кнопке (без строки статуса, которая сдвигала экран),
  // после сохранения – короткое сообщение и обновление текущего окна.
  body.addEventListener('click', async (event) => {
    const button = event.target.closest('button');
    if (!button || busy) return;

    if (button.dataset.edit) { mode = button.dataset.edit; renderBody(); return; }
    const social = button.dataset.socialKind;
    const confirm = button.dataset.confirm;
    if (!social && !confirm) return;
    const rights = confirmationRights(selfCard, targetCard);
    if (confirm === 'official_account' && !rights.primary) return;
    if (confirm === 'shine_confirmed' && !rights.shine) return;
    const relationRights = personalRelationRights(selfCard, targetCard);
    if (FAMILY_KINDS.includes(social) && !relationRights.family) return;
    if (['friend', 'close_friend'].includes(social) && !relationRights.friend) return;

    const isAttestation = confirm === 'official_account' || confirm === 'shine_confirmed';
    const withdrawing = (confirm === 'official_account' && flags.outOfficialAccount)
      || (confirm === 'shine_confirmed' && flags.outShineConfirmed);
    busy = true;
    const accepted = await (isAttestation || FAMILY_KINDS.includes(social) ? confirmDialog : confirmPublicHistoryAction)({
      signal: modalLifetime.signal,
      title: isAttestation ? t('screens.user_relation_manage_view.text_025') : t('screens.user_relation_manage_view.text_026'),
      text: isAttestation
        ? tr(confirm === 'official_account' ? (withdrawing ? 'official_remove_question' : 'official_question') : (withdrawing ? 'shine_remove_question' : 'shine_question'), { name: identity() })
        : FAMILY_KINDS.includes(social) ? tr('family_public_question', { name: identity() }) : t('screens.user_relation_manage_view.text_028'),
      confirmLabel: isAttestation ? (withdrawing ? t('screens.user_relation_manage_view.text_029') : t('screens.user_relation_manage_view.text_030')) : t('screens.user_relation_manage_view.text_031'),
    });
    if (!accepted || disposed || !screen.isConnected) { busy = false; return; }
    body.classList.add('is-busy');
    body.querySelectorAll('button').forEach((item) => { item.disabled = true; });
    const label = button.textContent;
    button.classList.add('is-pending');
    button.textContent = t('screens.user_relation_manage_view.text_004');

    try {
      let done = '';
      if (social) {
        await changeSocial(social);
        done = SOCIAL_DONE[social] || t('screens.user_relation_manage_view.text_036');
      } else if (confirm === 'official_account') {
        await setKind('official_account', !flags.outOfficialAccount);
        done = flags.outOfficialAccount ? t('screens.user_relation_manage_view.text_032') : t('screens.user_relation_manage_view.text_033');
      } else if (confirm === 'shine_confirmed') {
        await setKind('shine_confirmed', !flags.outShineConfirmed);
        done = flags.outShineConfirmed ? t('screens.user_relation_manage_view.text_034') : t('screens.user_relation_manage_view.text_035');
      }
      if (!screen.isConnected) return;
      showToast(done);
      mode = 'summary';
      await refresh({ loading: false });
    } catch (error) {
      if (!screen.isConnected) return;
      showToast(toUserMessage(error, t('screens.user_relation_manage_view.text_007')), { kind: 'error', timeoutMs: 4000 });
      try { await refresh({ loading: false }); } catch { /* сохраняем старый экран */ }
      button.textContent = label;
      button.classList.remove('is-pending');
      body.querySelectorAll('button').forEach((item) => { item.disabled = false; });
    } finally {
      busy = false;
      body.classList.remove('is-busy');
    }
  });

  if (!selfLogin || !targetLogin) {
    status.className = 'status-line relation-manage-status is-unavailable';
    status.textContent = t('screens.user_relation_manage_view.text_005');
    return screen;
  }

  const showLoadError = (error) => {
    if (disposed) return;
    status.className = 'relation-manage-status';
    status.replaceChildren(createErrorState({
      title: t('screens.user_relation_manage_view.text_006'),
      text: toUserMessage(error, t('screens.user_relation_manage_view.text_008')),
      onRetry: () => {
        status.replaceChildren();
        refresh().catch(showLoadError);
      },
    }));
  };
  refresh().catch(showLoadError);

  return screen;
}
