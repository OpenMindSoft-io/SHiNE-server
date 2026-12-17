// Ищем по имени и локальной части логина. Namespace участвует только при явном @.
export function normalizeSearchText(value) {
  return String(value || '').toLowerCase().replaceAll('ё', 'е').trim();
}

export function matchesPersonQuery(person, query) {
  const login = normalizeSearchText(person.login ?? person.peerLogin);
  const [local, namespace = ''] = login.split('@');
  const name = normalizeSearchText([person.firstName, person.lastName, person.displayName, person.name]
    .filter((value) => value && normalizeSearchText(value) !== login).join(' '));
  const terms = normalizeSearchText(query).replace(/^@+/, '').split(/\s+/).filter(Boolean);
  return terms.every((term) => {
    if (term.includes('@')) {
      const [part, ns, extra] = term.split('@');
      return extra === undefined && Boolean(part) && local.includes(part) && (!ns || namespace.startsWith(ns));
    }
    return local.includes(term) || name.includes(term);
  });
}

// Совместимость с прочими локальными списками, где имя и логин переданы строкой.
export function matchesPeopleQuery(text, query) {
  const words = normalizeSearchText(text).split(/\s+/);
  const logins = words.filter((word) => word.includes('@'));
  if (!logins.length) return matchesPersonQuery({ displayName: text }, query);
  const name = words.filter((word) => !word.includes('@')).join(' ');
  return logins.some((login) => matchesPersonQuery({ login, displayName: name }, query));
}

// Одноразовая передача строки между страницами; имя не попадает в URL/историю браузера.
let pendingDirectoryQuery = '';
export function openGlobalPeopleSearch(navigate, query) {
  pendingDirectoryQuery = String(query || '');
  navigate('contacts/global');
}
export function takeDirectoryQuery() {
  const query = pendingDirectoryQuery;
  pendingDirectoryQuery = '';
  return query;
}
