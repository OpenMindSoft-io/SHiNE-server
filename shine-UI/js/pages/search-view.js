import { accountTypeLabelKey } from '../services/account-voting.js';
import { t } from '../i18n/index.js';
import { authService } from '../state.js';
import { createTopBar } from '../components/topbar.js';
import { renderAvatar } from '../components/avatar-image.js';
import { createPersonRow } from '../components/person-row.js';
import { createLoadingState, createStateMessage } from '../components/feedback.js';
import { iconHtml } from '../components/ui-icon.js';
import { formatChannelAddress, makeProfileRoute, makeShineChannelShortRoute } from '../services/shine-routes.js';

export const pageMeta = {
  id: 'search-view',
  get title() { return t('screens.search_view.text_001'); },
  shellMode: { contentWidth: 'wide', topFade: false },
};

const SEARCH_DELAY_MS = 280;

function channelRow(item, navigate) {
  const row = document.createElement('button');
  row.type = 'button';
  row.className = 'shine-search-result';
  const displayName = String(item.displayName || item.slug || t('screens.search_view.text_019')).trim();
  const ownerLogin = String(item.ownerLogin || '').trim();
  const slug = String(item.slug || '').trim();
  row.append(renderAvatar({
    initials: Array.from(displayName)[0] || '#',
    avatar: item.avatarAr || item.avatarPr
      ? { ar: item.avatarAr || '', pr: item.avatarPr || '' }
      : null,
    authorLogin: ownerLogin,
    size: 'lg',
    className: 'avatar-plain',
    title: displayName,
    alt: t('screens.search_view.text_002'),
  }));
  const text = document.createElement('span');
  text.className = 'shine-search-result__text';
  const title = document.createElement('strong');
  title.className = 'shine-search-result__title';
  title.textContent = displayName;
  const address = document.createElement('span');
  address.className = 'shine-search-result__address';
  address.textContent = item.isRootPublications ? formatChannelAddress({ ownerLogin, channelName: slug }) : t('screens.search_view.text_020', { value1: formatChannelAddress({ ownerLogin, channelName: slug }), value2: Number(item.subscribersCount || 0) });
  text.append(title, address);
  const description = String(item.description || '').trim();
  if (description) {
    const desc = document.createElement('span');
    desc.className = 'shine-search-result__description';
    desc.textContent = description;
    text.append(desc);
  }
  row.append(text);
  row.addEventListener('click', () => {
    const route = makeShineChannelShortRoute({
      ownerLogin,
      ownerBlockchainName: String(item.ownerBlockchainName || '').trim(),
      channelName: slug,
    });
    if (route) navigate(route);
  });
  return row;
}

// Человек в результатах – той же строкой, что в Связях и чатах; «Написать» – сразу отсюда.
function personRow(person, navigate) {
  const login = String(person?.login || '').trim();
  const displayName = String(person?.displayName || '').trim();
  return createPersonRow({
    login,
    name: displayName || login,
    avatar: (person.avatarAr || person.avatarPr) ? { ar: person.avatarAr, pr: person.avatarPr } : null,
    sub: [displayName && displayName !== login ? login : '', person.accountRole ? t(`screens.registration_identity.${accountTypeLabelKey(person.accountRole)}`) : ''].filter(Boolean).join(' · '),
    onClick: () => navigate(makeProfileRoute(login)),
    actions: [{ icon: 'message', label: t('screens.search_view.text_003'), onClick: () => navigate(`chat/${encodeURIComponent(login)}`) }],
  });
}

export function render({ navigate, chrome }) {
  const screen = document.createElement('section');
  screen.className = 'stack shine-search-screen';
  chrome?.setTopbar(createTopBar({
    title: t('screens.search_view.text_004'),
    back: { label: '←', onClick: () => navigate('channels-list') },
  }));

  const search = document.createElement('input');
  search.type = 'search';
  search.className = 'search-field__input shine-search-input';
  search.placeholder = t('screens.search_view.text_005');
  search.maxLength = 120;
  search.autocomplete = 'off';
  search.enterKeyHint = 'search';
  search.setAttribute('aria-label', t('screens.search_view.text_021'));
  const initialQuery = new URLSearchParams(window.location.search).get('q') || '';
  search.value = initialQuery;

  const tabs = document.createElement('div');
  tabs.className = 'tabs tabs--three shine-search-tabs';
  tabs.setAttribute('role', 'radiogroup');
  const buttons = [['all', t('screens.search_view.text_013')], ['channels', t('screens.search_view.text_014')], ['people', t('screens.search_view.text_015')]].map(([id, label]) => {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'tab-btn shine-search-tab';
    btn.textContent = label;
    btn.dataset.tab = id;
    btn.setAttribute('role', 'radio');
    btn.setAttribute('aria-checked', String(id === 'all'));
    tabs.append(btn);
    return btn;
  });

  // Подсказка и итог – одной строкой; загрузка и «ничего не найдено» – общим видом в списке.
  const status = document.createElement('p');
  status.className = 'shine-search-status';
  status.setAttribute('role', 'status');
  status.textContent = t('screens.search_view.text_006');
  const field = document.createElement('label');
  field.className = 'search-field shine-search-field';
  field.innerHTML = `<span class="search-field__icon" aria-hidden="true">${iconHtml('search')}</span>`;
  const list = document.createElement('div');
  list.className = 'shine-search-results';

  let selectedTab = 'all';
  let channels = [];
  let people = [];
  let error = '';
  let timer = null;
  let seq = 0;
  let disposed = false;

  const appendSection = (title, items, factory) => {
    if (!items.length) return;
    const header = document.createElement('h3');
    header.className = 'shine-search-section-heading';
    header.textContent = `${title} · ${items.length}`;
    list.append(header);
    items.forEach((item) => list.append(factory(item, navigate)));
  };

  const renderResults = () => {
    buttons.forEach((button) => {
      button.setAttribute('aria-checked', String(button.dataset.tab === selectedTab));
    });
    list.replaceChildren();
    const query = search.value.trim();
    if (!query) {
      status.textContent = t('screens.search_view.text_007');
      return;
    }
    if (selectedTab !== 'people') appendSection(t('screens.search_view.text_011'), channels, channelRow);
    if (selectedTab !== 'channels') appendSection(t('screens.search_view.text_012'), people, personRow);
    const shown = (selectedTab === 'people' ? people.length
      : selectedTab === 'channels' ? channels.length : channels.length + people.length);
    status.textContent = '';
    if (error && !shown) {
      list.append(createStateMessage({ kind: 'error', icon: 'alert', title: t('screens.search_view.text_008'), text: error }));
    } else if (!shown) {
      list.append(createStateMessage({ icon: 'search', title: t('screens.search_view.text_009'), text: t('screens.search_view.text_016') }));
    }
  };

  const runSearch = async () => {
    const query = search.value.trim();
    const currentSeq = ++seq;
    if (!query) {
      channels = []; people = []; error = '';
      renderResults();
      return;
    }
    status.textContent = '';
    if (!list.childElementCount) list.replaceChildren(createLoadingState({ label: t('screens.search_view.text_010') }));
    const userQuery = query.replace(/^@/, '').trim();
    const requests = [authService.searchChannels(query, { limit: 10 })];
    if (userQuery && !userQuery.includes('/')) requests.push(authService.searchPeople(userQuery, { limit: 10 }));
    const results = await Promise.allSettled(requests);
    if (disposed || currentSeq !== seq) return;
    channels = results[0].status === 'fulfilled' ? results[0].value : [];
    people = results[1]?.status === 'fulfilled' ? results[1].value : [];
    channels = [...people.filter(person => person?.login).map(person => ({
      isRootPublications: true, ownerLogin: person.login, slug: 'stories',
      displayName: person.displayName || person.login, avatarAr: person.avatarAr, avatarPr: person.avatarPr,
    })), ...channels];
    error = results.every((result) => result.status === 'rejected')
      ? t('screens.search_view.text_017')
      : '';
    renderResults();
  };

  const rememberQueryInAddress = () => {
    const url = new URL(window.location.href);
    if (search.value.trim()) url.searchParams.set('q', search.value.trim());
    else url.searchParams.delete('q');
    window.history.replaceState(window.history.state, '', `${url.pathname}${url.search}${url.hash}`);
  };
  const scheduleSearch = () => {
    if (timer) clearTimeout(timer);
    ++seq; // Устаревший ответ не должен подменить новый ввод.
    channels = []; people = []; error = '';
    // Прежние результаты остаются до прихода новых – без мелькания на каждую букву.
    if (!search.value.trim()) list.replaceChildren();
    status.textContent = search.value.trim() ? '' : t('screens.search_view.text_018');
    rememberQueryInAddress();
    timer = setTimeout(() => { timer = null; void runSearch(); }, SEARCH_DELAY_MS);
  };
  search.addEventListener('input', scheduleSearch);
  search.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      if (timer) clearTimeout(timer);
      timer = null;
      void runSearch();
    }
  });
  buttons.forEach((btn) => btn.addEventListener('click', () => {
    selectedTab = btn.dataset.tab;
    renderResults();
  }));
  field.append(search);
  screen.append(field, tabs, status, list);
  screen.cleanup = () => {
    disposed = true;
    ++seq;
    if (timer) clearTimeout(timer);
  };
  if (initialQuery.trim()) void runSearch();
  return screen;
}
