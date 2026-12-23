import { t } from '../i18n/index.js';
import { renderUserAvatar } from './avatar-image.js';
import { iconHtml } from './ui-icon.js';
import { isFullShineLogin } from '../services/shine-routes.js';
import { cachedConnectionsGraph, getConnectionsGraphCached, CONNECTIONS_GRAPH_CHANGED } from '../services/connections-graph-cache.js';
import { loadProfileSnapshot, profileDisplayName } from '../services/user-profile-params.js';

const label = key => t(`dm_contact.${key}`);
const groups = [
  ['family', 'outSpouses', 'outParents', 'outChildren', 'outSiblings'],
  ['close', 'outCloseFriends'], ['friend', 'outFriends'], ['contact', 'outContacts'],
  ['', 'outFollows', 'outKnownPersons', 'outOfficialAccounts', 'outShineConfirmed', 'outShineSeen'],
];

export function contactIndex(graph, self) {
  const people = new Map();
  for (const row of graph.allUsers || []) {
    if (!isFullShineLogin(row.login)) continue;
    people.set(row.login.toLowerCase(), {
      login: row.login, name: [row.firstName, row.lastName].filter(Boolean).join(' '),
      avatar: row.avatar || (row.avatarTxId ? { ar: row.avatarTxId } : null),
    });
  }
  groups.forEach(([kind, ...fields], rank) => {
    for (const field of fields) for (const login of graph[field] || []) {
      if (!isFullShineLogin(login)) continue;
      const key = login.toLowerCase();
      const person = people.get(key) || { login };
      if (person.rank != null || key === self.toLowerCase()) continue;
      people.set(key, { ...person, kind, rank });
    }
  });
  return people;
}

function element(tag, className, text) {
  const node = document.createElement(tag);
  node.className = className;
  if (text) node.textContent = text;
  if (tag === 'button') node.type = 'button';
  return node;
}

function fillCard(node, { login, name, avatar, kind }) {
  const copy = element('span', 'dm-forward-chat-copy');
  if (name) copy.append(element('strong', '', name));
  copy.append(element('span', '', login));
  if (kind) copy.append(element('small', 'dm-contact-kind dm-contact-' + kind, label(kind)));
  node.replaceChildren(renderUserAvatar({ login, avatar, firstName: name, size: 'md' }), copy);
}

// Общая загрузка для всей страницы чата. Чужие логины из сообщений не отправляем серверу.
export function createDmContacts(service, self, log) {
  let index = new Map();
  let pending;
  let loadedGraph;
  let generation = 0;
  const profiles = new Map();
  function load(force = false) {
    const cached = cachedConnectionsGraph(service, self);
    if (!force && pending && (!loadedGraph || cached === loadedGraph || !service.ws?.isSessionReady())) return pending;
    const online = service.ws?.isSessionReady();
    loadedGraph = null;
    const seq = ++generation;
    const request = getConnectionsGraphCached(service, self, { force: force || (online && !cached) });
    pending = request.catch(error => {
      if (!online || cached) throw error;
      return getConnectionsGraphCached(service, self);
    }).then(graph => {
      if (seq === generation) {
        loadedGraph = graph;
        index = contactIndex(graph, self);
      }
      return index;
    }).catch(error => {
      if (seq === generation) pending = null;
      throw error;
    });
    return pending;
  }
  function update(node, login) {
    const key = login.toLowerCase();
    const person = index.get(key);
    fillCard(node, person || { login });
    if (person?.name && person.avatar) return;
    if (!profiles.has(key)) profiles.set(key, loadProfileSnapshot(login, { cachedOnly: true }).catch(() => null));
    profiles.get(key).then(snapshot => {
      if (snapshot && node.isConnected && index.get(key) === person) {
        fillCard(node, { login, name: person?.name || profileDisplayName(snapshot), avatar: person?.avatar || snapshot.avatar, kind: person?.kind });
      }
    });
  }
  function refresh() {
    if (!pending) return;
    load(true).then(() => {
      for (const node of log.querySelectorAll('[data-dm-contact]')) update(node, node.dataset.dmContact);
    }).catch(() => {});
  }
  window.addEventListener(CONNECTIONS_GRAPH_CHANGED, refresh);
  return {
    cleanup: () => window.removeEventListener(CONNECTIONS_GRAPH_CHANGED, refresh),
    linked: login => index.get(login.toLowerCase())?.rank != null,
    card(login) {
      const button = element('button', 'ui-button dm-contact-card');
      const head = element('span', 'dm-contact-head');
      head.innerHTML = iconHtml('profile');
      head.append(label('card'));
      const body = element('span', 'dm-contact-body');
      body.dataset.dmContact = login;
      button.append(head, body);
      fillCard(body, index.get(login.toLowerCase()) || { login });
      load().catch(() => {}).then(() => { if (body.isConnected) update(body, login); });
      return button;
    },
    async pick(sheet, send) {
      const search = element('input', 'dm-contact-field');
      search.type = 'search';
      search.placeholder = label('search');
      search.setAttribute('aria-label', search.placeholder);
      const list = element('div', 'dm-forward-list', label('loading'));
      sheet.body.replaceChildren(search, list);
      try { await load(); } catch { list.textContent = label('error'); return; }
      if (!sheet.root.isConnected) return;
      const rows = [...index.values()].filter(p => p.rank != null)
        .sort((a,b) => a.rank - b.rank || (a.name || a.login).localeCompare(b.name || b.login));
      const preview = person => {
        const card = element('div', 'dm-contact-body');
        fillCard(card, person);
        const caption = element('textarea', 'dm-contact-field');
        caption.placeholder = t('dialogs.modals.dm_attachments.caption');
        caption.setAttribute('aria-label', caption.placeholder);
        const back = element('button', 'secondary-btn', label('back'));
        const submit = element('button', 'primary-btn', label('send'));
        back.onclick = () => sheet.body.replaceChildren(search, list);
        submit.onclick = async () => {
          back.disabled = submit.disabled = true;
          try {
            if (await send(person.login, caption.value)) sheet.close();
          } finally { back.disabled = submit.disabled = false; }
        };
        const actions = element('div', 'form-actions-grid');
        actions.append(back, submit);
        sheet.body.replaceChildren(card, caption, actions);
      };
      const filter = () => {
        const query = search.value.trim().toLowerCase();
        list.replaceChildren();
        for (const person of rows) {
          if (!`${person.login} ${person.name || ''}`.toLowerCase().includes(query)) continue;
          const row = element('button', 'ui-button dm-forward-chat-row');
          fillCard(row, person);
          row.onclick = () => preview(person);
          list.append(row);
        }
        if (!list.childElementCount) list.textContent = label('empty');
      };
      search.oninput = filter;
      filter();
    },
  };
}
