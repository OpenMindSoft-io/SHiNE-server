import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { confirmDialog } from '../components/confirm-dialog.js';
import { openSheet } from '../components/sheet.js';
import { openHistoryLayer } from '../router.js';
import { authService, state } from '../state.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import {
  channelNameErrorText,
  validateNewPublicChannelAddress,
} from '../services/channel-name-rules.js';
import {
  getArweaveAttachmentAvailability,
  markArweaveAttachmentPlaced,
} from '../components/arweave-attachment-manager.js';
import { openChannelAttachmentManager } from '../components/channel-attachment-manager.js';
import { renderAvatar } from '../components/avatar-image.js';
import { makeShineChannelShortRoute, makeShineMessageRoute } from '../services/shine-routes.js';

export const pageMeta = { id: 'add-channel-view', get title() { return t('screens.add_channel_view.text_001'); } };

const CREATE_CHANNEL_FLASH_KEY = 'shine-channels-create-success';
const CHANNEL_TYPE_PUBLIC = 1;
function persistCreateSuccessFlash(message) {
  try {
    sessionStorage.setItem(CREATE_CHANNEL_FLASH_KEY, String(message || '').trim());
  } catch {
    // ignore storage errors
  }
}

function normalizeMetaText(value, max, label) {
  const normalized = String(value || '').trim();
  const length = Array.from(normalized).length;
  if (length > max) {
    return { ok: false, normalized, length, error: t('screens.add_channel_view.text_019', { value1: label, value2: max }) };
  }
  return { ok: true, normalized, length, error: '' };
}

function renderAvatarPreview(slot, avatar, title) {
  if (!slot) return;
  const label = String(title || t('screens.add_channel_view.text_014')).trim() || t('screens.add_channel_view.text_015');
  const initials = Array.from(label)[0]?.toUpperCase() || t('screens.add_channel_view.text_016');
  // При вводе названия обновляем только текст fallback. Иначе асинхронно
  // загруженная картинка каждый раз удаляется, и на мгновение виден кружок.
  const avatarKey = `${String(avatar?.ar || '').trim()}|${String(avatar?.pr || '').trim()}`;
  const current = slot.firstElementChild;
  if (current?.dataset.avatarPreviewKey === avatarKey) {
    current.title = label;
    const fallback = current.querySelector('.avatar-fallback');
    if (fallback) fallback.textContent = initials;
    return;
  }
  const wrap = renderAvatar({
    initials,
    avatar,
    authorLogin: state.session.login,
    size: 'xl',
    className: 'channel-profile-avatar avatar-plain',
    title: label,
    alt: t('screens.add_channel_view.text_002'),
  });
  wrap.dataset.avatarPreviewKey = avatarKey;
  wrap.style.setProperty('--channel-avatar-size', '96px');
  slot.replaceChildren(wrap);
}

function buildAbsoluteChannelUrl(channelName) {
  const route = makeShineChannelShortRoute({ ownerLogin: state.session.login, channelName });
  return route ? new URL(`/${route}`, window.location.origin).toString() : '';
}

function openChannelNameHelp(channelName, onClose) {
  const ownerLogin = String(state.session.login || '').trim() || 'aidar@shine';
  const channel = validateNewPublicChannelAddress(channelName);
  const channelNameExample = channel.ok ? channel.normalized : 'My-Channel';
  const route = makeShineChannelShortRoute({ ownerLogin, channelName: channelNameExample });
  const postRoute = makeShineMessageRoute({ ownerLogin, channelName: channelNameExample, messageOrdinal: 12 });
  const personalRoute = makeShineChannelShortRoute({ ownerLogin, channelName: 'stories' });
  const personalPostRoute = makeShineMessageRoute({ ownerLogin, channelName: 'stories', messageOrdinal: 12 });
  const content = document.createElement('div');
  content.className = 'stack channel-name-help';
  const tr = (key, vars) => t(`dialogs.modals.add_channel_help.${key}`, vars);
  const paragraph = (key, vars) => {
    const node = document.createElement('p');
    node.textContent = tr(key, vars);
    content.append(node);
  };
  const heading = (key) => {
    const node = document.createElement('h3');
    node.textContent = tr(key);
    content.append(node);
  };
  const example = (key, value) => {
    const block = document.createElement('div');
    block.className = 'channel-name-help__example';
    const label = document.createElement('strong');
    label.textContent = tr(key);
    const code = document.createElement('code');
    code.textContent = value;
    block.append(label, code);
    content.append(block);
  };
  paragraph('identity');
  paragraph('rules');
  heading('links_title');
  example('unique_address', route);
  example('current_server', new URL(`/${route}`, window.location.origin).toString());
  example('another_server', `https://example.org/${route}`);
  example('publication_link', new URL(`/${postRoute}`, window.location.origin).toString());
  paragraph('portable');
  heading('personal_title');
  paragraph('personal', { login: ownerLogin });
  example('current_personal_link', new URL(`/${personalRoute}`, window.location.origin).toString());
  example('personal_post_link', new URL(`/${personalPostRoute}`, window.location.origin).toString());
  heading('editable_title');
  paragraph('editable');
  let historyLayer;
  const sheet = openSheet({
    title: tr('title'),
    content,
    className: 'sheet--fullscreen',
    onClose: () => { historyLayer?.close(); onClose?.(); },
  });
  historyLayer = openHistoryLayer(() => sheet.close());
  return sheet;
}

function shortAvatarBlockchainAddress(value) {
  const raw = String(value || '').trim();
  if (raw.length <= 24) return raw;
  return raw.slice(-24);
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack channels-screen channels-screen--add';

  chrome?.setTopbar(createTopBar({
      title: t('screens.add_channel_view.text_003'),
      back: { label: '<', onClick: () => navigate('channels-list') },
    }));

  const form = document.createElement('form');
  form.className = 'card stack';
  form.innerHTML = `
    <div class="channel-create-avatar-head">
      <div id="channel-avatar-preview"></div>
      <div class="channel-create-avatar-side">
        <div class="channel-create-avatar-status-row">
          <div class="channel-create-avatar-status" id="channel-avatar-status"></div>
          <button type="button" class="ui-button channel-avatar-remove-btn" id="channel-avatar-remove" title="${th('screens.add_channel_view.text_021')}" aria-label="${th('screens.add_channel_view.text_022')}">✕</button>
        </div>
        <button type="button" class="secondary-btn" id="channel-avatar-btn">${th('screens.add_channel_view.text_023')}</button>
      </div>
    </div>

    <div class="form-field">
      <label for="channel-title">${th('screens.add_channel_view.text_024')}</label>
      <input id="channel-title" class="input" maxlength="50" placeholder="${th('screens.add_channel_view.text_025')}" autocomplete="off" />
      <div class="form-field__meta">
        <div id="channel-title-error" class="inline-error"></div>
        <div class="form-field__counter" id="channel-title-counter">0 / 50</div>
      </div>
    </div>

    <div class="form-field">
      <div class="channel-create-name-label">
        <label for="channel-name">${th('screens.add_channel_view.text_026')}</label>
        <button type="button" class="icon-btn channel-create-help-btn" id="channel-name-help" aria-haspopup="dialog" aria-label="${th('screens.add_channel_view.name_help')}" title="${th('screens.add_channel_view.name_help')}">?</button>
      </div>
      <input id="channel-name" class="input" maxlength="32" placeholder="my-channel" required autocomplete="off" autocapitalize="off" spellcheck="false" aria-describedby="channel-name-hint channel-name-error" />
      <div class="form-field__hint channel-create-login-hint" id="channel-name-hint">${th('remaining.add_channel.channel_login_hint')}</div>
      <div class="form-field__hint channel-link-preview" id="channel-link-preview" hidden></div>
      <div id="channel-name-error" class="inline-error" aria-live="polite"></div>
    </div>

    <div class="form-field">
      <label for="channel-description">${th('screens.add_channel_view.text_027')} <span class="form-field__optional">${th('screens.add_channel_view.text_028')}</span></label>
      <textarea id="channel-description" class="input" rows="3" maxlength="250" placeholder="${th('screens.add_channel_view.text_029')}"></textarea>
      <div class="form-field__meta">
        <div id="channel-description-error" class="inline-error"></div>
        <div class="form-field__counter" id="channel-description-counter">0 / 250</div>
      </div>
    </div>

    <div id="channel-create-error" class="meta-muted inline-error"></div>
    <div class="form-actions-grid">
      <button type="button" class="secondary-btn" id="cancel-create-channel">${th('screens.add_channel_view.text_030')}</button>
      <button type="submit" class="primary-btn" id="submit-create-channel">${th('screens.add_channel_view.text_031')}</button>
    </div>
  `;

  const nameEl = form.querySelector('#channel-name');
  const helpBtn = form.querySelector('#channel-name-help');
  const titleEl = form.querySelector('#channel-title');
  const descriptionEl = form.querySelector('#channel-description');
  const avatarPreviewEl = form.querySelector('#channel-avatar-preview');
  const avatarStatusEl = form.querySelector('#channel-avatar-status');
  const avatarBtn = form.querySelector('#channel-avatar-btn');
  const avatarRemoveBtn = form.querySelector('#channel-avatar-remove');
  const linkPreviewEl = form.querySelector('#channel-link-preview');
  const nameErrorEl = form.querySelector('#channel-name-error');
  const titleErrorEl = form.querySelector('#channel-title-error');
  const titleCounterEl = form.querySelector('#channel-title-counter');
  const descriptionErrorEl = form.querySelector('#channel-description-error');
  const descriptionCounterEl = form.querySelector('#channel-description-counter');
  const errorEl = form.querySelector('#channel-create-error');
  const submitEl = form.querySelector('#submit-create-channel');
  const cancelEl = form.querySelector('#cancel-create-channel');

  let submitInFlight = false;
  let selectedAvatar = null;
  let disposed = false;
  let helpSheet = null;
  let avatarAvailabilityLabel = '';
  let avatarAvailabilityTxId = '';

  const renderAvatarStatus = (nameValue, titleValue) => {
    renderAvatarPreview(avatarPreviewEl, selectedAvatar, titleValue || nameValue);
    avatarRemoveBtn.hidden = !selectedAvatar?.pr;
    if (!selectedAvatar?.pr) {
      avatarStatusEl.innerHTML = t('screens.add_channel_view.text_017');
      return;
    }
    const txId = String(selectedAvatar.ar || '').trim();
    if (!txId) {
      avatarStatusEl.innerHTML = t('screens.add_channel_view.text_018');
      return;
    }
    const shortTxId = shortAvatarBlockchainAddress(txId);
    const isPending = avatarAvailabilityLabel === 'pending' || avatarAvailabilityTxId !== txId;
    avatarStatusEl.innerHTML = `
      <p class="channel-avatar-status-text">${th('screens.add_channel_view.text_032')}</p>
      <p class="channel-avatar-status-line">${th('screens.add_channel_view.text_033')} <span class="channel-avatar-txid">${shortTxId}</span><span class="channel-avatar-status-pending">${isPending ? t('screens.add_channel_view.text_010') : ''}</span></p>
    `;
  };

  const renderChannelLinkPreview = (nameCheck) => {
    const directUrl = nameCheck.ok ? buildAbsoluteChannelUrl(nameCheck.normalized) : '';
    linkPreviewEl.hidden = !directUrl;
    linkPreviewEl.textContent = directUrl
      ? t('remaining.html_add_channel_view.direct_link') + directUrl
      : '';
  };

  const refreshAvatarAvailability = async () => {
    const txId = String(selectedAvatar?.ar || '').trim();
    avatarAvailabilityTxId = txId;
    avatarAvailabilityLabel = txId ? 'pending' : '';
    renderAvatarStatus(nameEl.value, titleEl.value);
    if (!txId) return;
    try {
      const availability = await getArweaveAttachmentAvailability({
        gateway: state.entrySettings.arweaveServer,
        attachment: selectedAvatar,
      });
      if (disposed || avatarAvailabilityTxId !== txId) return;
      avatarAvailabilityLabel = String(availability?.status || '').trim().toLowerCase();
    } catch {
      if (disposed || avatarAvailabilityTxId !== txId) return;
      avatarAvailabilityLabel = 'pending';
    }
    renderAvatarStatus(nameEl.value, titleEl.value);
  };

  const setBusy = (busy) => {
    submitInFlight = !!busy;
    submitEl.disabled = submitInFlight;
    cancelEl.disabled = submitInFlight;
    nameEl.disabled = submitInFlight;
    titleEl.disabled = submitInFlight;
    descriptionEl.disabled = submitInFlight;
    avatarBtn.disabled = submitInFlight;
    helpBtn.disabled = submitInFlight;
    submitEl.textContent = submitInFlight ? t('screens.add_channel_view.text_011') : t('screens.add_channel_view.text_012');
  };

  const updateValidation = () => {
    const nameCheck = validateNewPublicChannelAddress(nameEl.value);
    const titleCheck = normalizeMetaText(titleEl.value, 50, t('screens.add_channel_view.text_034'));
    const descriptionCheck = normalizeMetaText(descriptionEl.value, 250, t('screens.add_channel_view.text_035'));

    nameErrorEl.textContent = nameCheck.ok || nameCheck.code === 'blank' ? ''
      : channelNameErrorText(nameCheck.code);
    nameEl.setAttribute('aria-invalid', String(!nameCheck.ok && nameCheck.code !== 'blank'));
    titleErrorEl.textContent = titleCheck.error;
    descriptionErrorEl.textContent = descriptionCheck.error;

    titleCounterEl.textContent = `${Number(titleCheck.length || 0)} / 50`;
    descriptionCounterEl.textContent = `${Number(descriptionCheck.length || 0)} / 250`;

    const ok = nameCheck.ok && titleCheck.ok && descriptionCheck.ok;
    submitEl.disabled = submitInFlight || !ok;
    renderAvatarStatus(nameCheck.normalized, titleCheck.normalized);
    renderChannelLinkPreview(nameCheck);

    return {
      ok,
      name: nameCheck.normalized,
      title: titleCheck.normalized,
      description: descriptionCheck.normalized,
    };
  };

  nameEl.addEventListener('input', updateValidation);
  titleEl.addEventListener('input', updateValidation);
  helpBtn.addEventListener('click', () => {
    if (disposed || submitInFlight || helpSheet) return;
    helpSheet = openChannelNameHelp(nameEl.value, () => { helpSheet = null; });
  });
  descriptionEl.addEventListener('input', updateValidation);
  avatarBtn.addEventListener('click', async () => {
    try {
      const nextAvatar = await openChannelAttachmentManager({
        login: state.session.login,
        storagePwd: state.session.storagePwdInMemory,
        gateway: state.entrySettings.arweaveServer,
        mode: 'avatar',
      });
      if (disposed) return;
      if (nextAvatar?.pr) {
        selectedAvatar = nextAvatar;
        void refreshAvatarAvailability();
      }
      updateValidation();
    } catch (error) {
      if (!disposed) errorEl.textContent = toUserMessage(error, t('screens.add_channel_view.text_008'));
    }
  });

  avatarRemoveBtn.addEventListener('click', async () => {
    if (!selectedAvatar?.pr) return;
    const confirmed = await confirmDialog({ title: t('screens.add_channel_view.text_005'), text: t('screens.add_channel_view.text_013'), confirmLabel: t('screens.add_channel_view.text_006') });
    if (!confirmed || disposed) return;
    selectedAvatar = null;
    avatarAvailabilityLabel = '';
    avatarAvailabilityTxId = '';
    updateValidation();
  });

  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    if (submitInFlight) return;

    const login = state.session.login;
    const storagePwd = state.session.storagePwdInMemory;
    if (!login || !storagePwd) {
      errorEl.textContent = t('screens.add_channel_view.text_007');
      return;
    }

    const check = updateValidation();
    if (!check.ok) return;

    setBusy(true);
    errorEl.textContent = '';

    try {
      await authService.addBlockCreateChannel({
        login,
        storagePwd,
        channelName: check.name,
        channelDescription: check.description,
        channelProfileTitle: check.title,
        channelAvatar: selectedAvatar,
        channelType: CHANNEL_TYPE_PUBLIC,
        channelTypeVersion: 1,
      });
      if (selectedAvatar?.ar) markArweaveAttachmentPlaced(login, selectedAvatar);

      if (disposed) return;
      persistCreateSuccessFlash(t('screens.add_channel_view.text_020', { value1: check.name }));
      navigate('channels-list');
    } catch (error) {
      if (disposed) return;
      errorEl.textContent = toUserMessage(error, t('screens.add_channel_view.text_009'));
      setBusy(false);
      updateValidation();
    }
  });

  cancelEl.addEventListener('click', () => navigate('channels-list'));

  screen.append(form);
  titleEl.focus();
  updateValidation();
  screen.cleanup = () => {
    if (disposed) return;
    disposed = true;
    helpSheet?.close();
  };
  return screen;
}
