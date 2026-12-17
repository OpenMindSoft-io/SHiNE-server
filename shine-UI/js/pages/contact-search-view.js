import { accountTypeLabelKey } from '../services/account-voting.js';
import { isShareChoosing, chooseShareRecipient } from '../services/share-flow.js';
import { t } from '../i18n/index.js';
// Общий каталог пользователей: локальный поиск и явный переход к поиску по сети.
import { iconHtml } from '../components/ui-icon.js';
import { createTopBar } from '../components/topbar.js';
import { createListSection, createPersonRow } from '../components/person-row.js';
import { createLoadingState, createStateMessage } from '../components/feedback.js';
import { authService, normalizeDmChatId } from '../state.js';
import { makeProfileRoute, makeProfileLinksRoute } from '../services/shine-routes.js';
import { toUserMessage } from '../services/ui-error-texts.js';
import { matchesPersonQuery, normalizeSearchText, takeDirectoryQuery } from '../services/people-search.js';

export const pageMeta = { id: 'contact-search-view', get title() { return t('screens.contact_search_view.text_001'); } };

const RELATION_TEXT = { get close_friend() { return t('screens.contact_search_view.text_016'); }, get friend() { return t('screens.contact_search_view.text_017'); }, get contact() { return t('screens.contact_search_view.text_018'); } };
const RELATION_ORDER = { close_friend: 0, friend: 1, contact: 2 };

const searchText = normalizeSearchText;

function displayName(person) {
  const full = [person.firstName, person.lastName].map((part) => String(part || '').trim()).filter(Boolean).join(' ');
  return full || String(person.displayName || '').trim() || person.login;
}

export function render({ navigate, chrome, route }) {
  const screen = document.createElement('section');
  screen.className = 'stack dm-screen dm-search-screen';
  const sharing = isShareChoosing();
  const network = route?.params?.mode === 'network';
  let global = network || route?.params?.mode === 'global';
  let disposed = false;
  let searchTimer = 0;
  let searchSeq = 0;
  let mine = []; // свои связи из списка чатов
  let remote = { query: '', items: [], loading: false, error: null };

  const field = document.createElement('label');
  field.className = 'search-field contact-search-field';
  field.innerHTML = `<span class="search-field__icon" aria-hidden="true">${iconHtml('search')}</span>`;
  const input = document.createElement('input');
  input.className = 'search-field__input contact-search-input';
  input.type = 'search';
  input.placeholder = t('screens.contact_search_view.text_002');
  input.setAttribute('aria-label', t('screens.contact_search_view.text_019'));
  input.enterKeyHint = 'search';
  input.autocomplete = 'off';
  input.maxLength = 80;
  const handedQuery = takeDirectoryQuery();
  input.value = (route?.params?.mode === 'global' ? handedQuery : '').slice(0, 80);
  const scope = document.createElement('p');
  scope.className = 'meta-muted';
  field.append(input);

  const results = document.createElement('div');
  results.className = 'contact-search-results';

  const openChat = (login) => {
    const chatId = normalizeDmChatId(login);
    const path = `chat/${encodeURIComponent(chatId).replace(/%40/gi, '@')}`;
    if (sharing) chooseShareRecipient(chatId, `/${path}`);
    navigate(path);
  };

  function personRow(person, sub) {
    return createPersonRow({
      login: person.login,
      name: displayName(person),
      firstName: person.firstName,
      lastName: person.lastName,
      avatar: person.avatar || ((person.avatarAr || person.avatarPr) ? { ar: person.avatarAr, pr: person.avatarPr } : null),
      ring: person.relationFlag === 'close_friend' ? 'close' : '',
      sub: [sub, person.accountRole ? t(`screens.registration_identity.${accountTypeLabelKey(person.accountRole)}`) : ''].filter(Boolean).join(' · '),
      onClick: () => network ? navigate(makeProfileLinksRoute(person.login)) : openChat(person.login),
      actions: [{ icon: 'profile', label: t('screens.contact_search_view.text_003'), onClick: () => navigate(makeProfileRoute(person.login)) }],
    });
  }

  function renderResults() {
    if (disposed) return;
    const query = searchText(input.value).replace(/^@/, '');
    scope.textContent = t(global ? 'people_directory.global' : 'people_directory.local');
    results.replaceChildren();
    const frag = document.createDocumentFragment();
    const ownMatches = mine.filter((person) => !query
      || matchesPersonQuery(person, query));
    const ownShown = ownMatches.slice(0, sharing ? ownMatches.length : (query ? 50 : 40));
    if (ownShown.length) {
      frag.append(createListSection(query ? t('screens.contact_search_view.text_015', { value1: ownShown.length }) : t('screens.contact_search_view.text_010')));
      ownShown.forEach((person) => {
        const sub = [displayName(person) !== person.login ? `${person.login}` : '', RELATION_TEXT[person.relationFlag] || ''].filter(Boolean).join(' · ');
        frag.append(personRow(person, sub));
      });
    }
    if (global && query.length >= 2) {
      const own = new Set(ownShown.map((person) => person.login.toLowerCase()));
      const others = remote.items.filter((user) => user.login && !own.has(String(user.login).toLowerCase()) && matchesPersonQuery(user, query));
      if (remote.loading || remote.error || others.length) frag.append(createListSection(t('screens.contact_search_view.text_008')));
      if (remote.loading) frag.append(createLoadingState({ label: t('screens.contact_search_view.text_004'), delayMs: 150 }));
      else if (remote.error) {
        const note = document.createElement('p');
        note.className = 'empty-note';
        note.textContent = toUserMessage(remote.error, t('screens.contact_search_view.text_009'));
        frag.append(note);
      } else {
        others.forEach((user) => {
          const person = { login: String(user.login || ''), displayName: user.displayName, accountRole: user.accountRole, avatarAr: user.avatarAr, avatarPr: user.avatarPr };
          frag.append(personRow(person, displayName(person) !== person.login ? `${person.login}` : ''));
        });
      }
      if (!ownShown.length && !remote.loading && !remote.error && !others.length) {
        frag.append(createStateMessage({ icon: 'search', title: t('screens.contact_search_view.text_005'), text: t('screens.contact_search_view.text_011') }));
      }
    } else if (!ownShown.length) {
      frag.append(createStateMessage({
        icon: 'message',
        title: query ? t('screens.contact_search_view.text_012') : t('screens.contact_search_view.text_013'),
        text: t('screens.contact_search_view.text_014'),
      }));
    }
    if (!global) {
      const wide = document.createElement('button');
      wide.type = 'button';
      wide.className = 'secondary-btn dm-search-wide';
      wide.textContent = t('screens.messages_list.text_008');
      wide.addEventListener('click', () => {
        global = true;
        window.clearTimeout(searchTimer);
        void runRemote();
      });
      frag.prepend(wide);
    }
    results.append(frag);
  }

  async function runRemote() {
    const query = searchText(input.value).replace(/^@/, '');
    const seq = ++searchSeq;
    if (!global || query.length < 2) {
      remote = { query: '', items: [], loading: false, error: null };
      renderResults();
      return;
    }
    remote = { query, items: [], loading: true, error: null };
    renderResults();
    try {
      const users = await authService.searchPeople(query, { limit: 20 });
      if (disposed || seq !== searchSeq) return;
      remote = { query, items: Array.isArray(users) ? users : [], loading: false, error: null };
    } catch (error) {
      if (disposed || seq !== searchSeq) return;
      remote = { query, items: [], loading: false, error };
    }
    renderResults();
  }

  input.addEventListener('input', () => {
    searchSeq += 1;
    remote = { query: '', items: [], loading: global && searchText(input.value).length >= 2, error: null };
    renderResults();
    if (searchTimer) window.clearTimeout(searchTimer);
    searchTimer = window.setTimeout(() => { searchTimer = 0; void runRemote(); }, 300);
  });
  input.addEventListener('keydown', (event) => {
    if (event.key !== 'Enter' || event.isComposing) return;
    event.preventDefault();
    results.querySelector('.person-row__main')?.click();
  });

  // Свои связи – из того же ответа, что и список чатов.
  async function loadMine() {
    try {
      const payload = await authService.listContacts();
      if (disposed) return;
      const byLogin = new Map();
      for (const dialog of Array.isArray(payload?.dialogs) ? payload.dialogs : []) {
        const login = String(dialog?.peerLogin || '').trim();
        const relationFlag = String(dialog?.relationFlag || '').trim().toLowerCase();
        if (!login || (!RELATION_TEXT[relationFlag] && !dialog?.hasDialog) || byLogin.has(login.toLowerCase())) continue;
        byLogin.set(login.toLowerCase(), {
          login,
          relationFlag,
          accountRole: dialog.accountRole,
          firstName: String(dialog?.firstName || '').trim(),
          lastName: String(dialog?.lastName || '').trim(),
          avatar: dialog?.avatar && typeof dialog.avatar === 'object' ? dialog.avatar : null,
        });
      }
      mine = [...byLogin.values()].sort((a, b) => ((RELATION_ORDER[a.relationFlag] ?? 3) - (RELATION_ORDER[b.relationFlag] ?? 3))
        || displayName(a).localeCompare(displayName(b), 'ru'));
    } catch {
      mine = [];
    }
    renderResults();
  }

  chrome?.setTopbar(createTopBar({
    title: sharing ? t('remaining.share.choose') : t('people_directory.title'),
    back: { onClick: () => navigate(network ? 'network/keep-history' : 'messages-list') },
  }));
  screen.append(field, scope, results);
  results.append(createLoadingState({ label: t('screens.contact_search_view.text_007') }));
  void loadMine();
  if (global) void runRemote();
  window.requestAnimationFrame(() => { if (!disposed) input.focus(); });

  screen.cleanup = () => {
    disposed = true;
    searchSeq += 1;
    if (searchTimer) window.clearTimeout(searchTimer);
  };

  return screen;
}
