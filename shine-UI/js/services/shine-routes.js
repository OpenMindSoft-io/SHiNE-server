import { t } from '../i18n/index.js';

// @ допустим в сегменте пути URL: не маскируем namespace в публичных ссылках.
// Остальные специальные символы по-прежнему экранируются.
function encodeRoutePart(value = '') {
  return encodeURIComponent(String(value || '').trim()).replace(/%40/gi, '@');
}

function decodeRoutePart(value = '') {
  try {
    return decodeURIComponent(String(value || ''));
  } catch {
    return String(value || '');
  }
}

const SHINE_ROUTE_SEGMENT = 'SHiNE';

export function normalizeLogin(value = '') {
  return String(value || '').trim().replace(/^@+/, '');
}

// Видимый адрес канала: <login>@<namespace>/<channel>, без декоративной @ перед логином.
// Нормализуем только отображение, не меняем сохранённый идентификатор или URL.
export function formatChannelAddress({ ownerLogin = '', channelName = '', channelRootBlockNumber = null } = {}) {
  const owner = normalizeLogin(ownerLogin);
  const channel = String(channelName || '').trim();
  if (channelRootBlockNumber === 0 || (channelRootBlockNumber == null && channel.toLowerCase() === 'stories')) {
    return owner ? `${owner} (${t('remaining.channels.publications')})` : t('remaining.channels.publications');
  }
  return [owner, channel].filter(Boolean).join('/');
}

export function extractLoginFromBlockchainName(value = '') {
  const raw = String(value || '').trim();
  const match = raw.match(/^(.+)-\d+$/);
  if (!match) return normalizeLogin(raw);
  return normalizeLogin(String(match[1] || ''));
}

export function isFullShineLogin(value = '') {
  return /^[A-Za-z0-9_]+@[A-Za-z0-9_]+$/.test(String(value || '').trim());
}

export function isPublicChannelType(channel = {}) {
  const type = Number(channel?.channelTypeCode ?? (Number(channel?.channelRoot?.blockNumber) === 0 ? 0 : 1));
  return type === 0 || type === 1;
}

// stories — только HEADER-канал; личный/групповой канал не должен перехватывать публичный URL.
export function matchesPublicChannelName(channel, requestedName) {
  if (!channel || !isPublicChannelType(channel)) return false;
  const name = String(channel.channelName || channel.slug || '').trim().toLowerCase();
  const requested = String(requestedName || '').trim().toLowerCase();
  const root = Number(channel.channelRoot?.blockNumber ?? channel.channelRootBlockNumber ?? channel.rootBlockNumber);
  return !!name && name === requested && (requested === 'stories' ? root === 0 : root !== 0);
}

export function isPublicationOrdinal(value) {
  return /^[1-9][0-9]*$/.test(String(value ?? '')) && Number.isSafeInteger(Number(value));
}

function serviceRoute(section, login, ...parts) {
  const clean = normalizeLogin(login);
  return clean ? [SHINE_ROUTE_SEGMENT, section, encodeRoutePart(clean), ...parts.map(encodeRoutePart)].join('/') : '';
}

export function makeProfileRoute(login = '') {
  return serviceRoute('profile', login) || 'profile';
}

export function makeSharedProfileRoute(login = '') {
  return makeProfileRoute(login);
}

export function makeProfileLinksRoute(login = '') {
  return serviceRoute('links', login) || 'network/keep-history';
}

export function makeProfileManageRoute(login = '') {
  return serviceRoute('manage', login);
}

export function makeProfileListRoute(login = '', kind = '') {
  if (kind === 'channels_owned' || kind === 'channels_following') {
    return makeProfileChannelsRoute(login, kind === 'channels_owned' ? 'owned' : 'following');
  }
  return kind ? serviceRoute('list', login, kind) : '';
}

export function makeProfileChannelsRoute(login = '', scope = 'all') {
  const normalizedScope = String(scope || '').trim().toLowerCase();
  const parts = ['owned', 'following'].includes(normalizedScope) ? [normalizedScope] : [];
  return serviceRoute('channels', login, ...parts) || 'channels/feed';
}

export function makeShineChannelRoute({ ownerLogin = '', ownerBlockchainName = '', channelName = '', messageBlockNumber = '' }) {
  const ownerBch = String(ownerBlockchainName || '').trim();
  const chName = String(channelName || '').trim();
  const msgNo = String(messageBlockNumber || '').trim();
  if (!ownerBch || !chName) return '';
  if (msgNo) return `${SHINE_ROUTE_SEGMENT}/${encodeRoutePart(ownerBch)}/${encodeRoutePart(chName)}/${encodeRoutePart(msgNo)}`;
  return `${SHINE_ROUTE_SEGMENT}/${encodeRoutePart(ownerBch)}/${encodeRoutePart(chName)}`;
}

export function makeShineChannelRootRoute({ ownerBlockchainName = '', channelRootBlockNumber = '', channelRootBlockHash = '' }) {
  const ownerBch = String(ownerBlockchainName || '').trim();
  const rootNo = String(channelRootBlockNumber ?? '').trim();
  const rootHash = String(channelRootBlockHash || '').trim();
  if (!ownerBch || !rootNo || !rootHash) return '';
  return `channel/${encodeRoutePart(ownerBch)}/${encodeRoutePart(rootNo)}/${encodeRoutePart(rootHash)}`;
}

function channelServiceRoute(section, args = {}) {
  const login = normalizeLogin(args.ownerLogin) || extractLoginFromBlockchainName(args.ownerBlockchainName);
  const channelName = String(args.channelName || '').trim();
  if (login && channelName && isPublicChannelType(args)) {
    return serviceRoute(section, login, ...(channelName.toLowerCase() === 'stories' ? [] : [channelName]));
  }
  // Непубличные каналы и архивные ссылки с точным корнем не переводим в пространство публичных имён.
  const base = makeShineChannelRootRoute(args);
  return base ? `${base}/${section}` : '';
}

export function makeShineChannelAboutRoute(args = {}) {
  return channelServiceRoute('about', args);
}

export function makeShineChannelDonateRoute(args = {}) {
  return channelServiceRoute('donate', args);
}

export function makeShineChannelShortRoute({ ownerLogin = '', ownerBlockchainName = '', channelName = '' }) {
  const cleanOwnerLogin = normalizeLogin(ownerLogin) || extractLoginFromBlockchainName(ownerBlockchainName);
  const chName = String(channelName || '').trim();
  if (!cleanOwnerLogin || !chName) return '';
  const base = `${SHINE_ROUTE_SEGMENT}/${encodeRoutePart(cleanOwnerLogin)}`;
  // Полный логин однозначно задаёт канал №0. Для старого короткого логина сохраняем прежний alias stories.
  return chName.toLowerCase() === 'stories' && isFullShineLogin(cleanOwnerLogin) ? base : `${base}/${encodeRoutePart(chName)}`;
}

export function makeShineChannelStreamRoute({ ownerLogin = '', ownerBlockchainName = '', channelName = '', messageOrdinal = '' }) {
  const login = normalizeLogin(ownerLogin) || extractLoginFromBlockchainName(ownerBlockchainName);
  const channel = String(channelName || '').trim();
  const no = String(messageOrdinal ?? '').trim();
  if (!login || !channel || !isPublicationOrdinal(no)) return '';
  return serviceRoute('feed', login, ...(channel.toLowerCase() === 'stories' ? [] : [channel]), no);
}

export function makeShineMessageRoute({ ownerLogin = '', messageBlockchainName = '', messageBlockNumber = '', messageOrdinal = '', channelName = '', channelOwnerBlockchainName = '' }) {
  const msgBch = String(messageBlockchainName || '').trim();
  const msgNo = String(messageBlockNumber ?? '').trim();
  const ordinal = String(messageOrdinal ?? '').trim();
  if (channelName && isPublicationOrdinal(ordinal)) {
    const base = makeShineChannelShortRoute({ ownerLogin, ownerBlockchainName: channelOwnerBlockchainName || msgBch, channelName });
    if (base) return `${base}/${encodeRoutePart(ordinal)}`;
  }
  if (!msgBch || !/^[0-9]+$/.test(msgNo) || !Number.isSafeInteger(Number(msgNo))) return '';
  return serviceRoute('block', msgBch, msgNo);
}

// Единый разбор адресов публичного пространства. Старые неквалифицированные логины и
// ссылки с именем конкретной истории оставляем старому маршрутизатору.
export function parsePublicShineRoute(segments = []) {
  if (!Array.isArray(segments) || String(segments[0] || '').toLowerCase() !== 'shine') return null;
  const parts = segments.slice(1).map(decodeRoutePart);
  const [head = '', first = '', second = '', third = ''] = parts;
  const section = head.toLowerCase();
  const count = parts.length;
  const login = normalizeLogin(first);
  if (!head || parts.some(part => !part)) return null;
  const relationKinds = ['friends', 'close_friends', 'primary_received', 'primary_given', 'shine_received', 'shine_given', 'channels_owned', 'channels_following'];
  if (['profile', 'prof', 'links', 'manage'].includes(section) && count === 2 && login) {
    return { kind: section === 'prof' ? 'profile' : section, login };
  }
  if (section === 'list' && count === 3 && login && relationKinds.includes(second.toLowerCase())) {
    return { kind: 'list', login, listKind: second.toLowerCase() };
  }
  if (section === 'channels' && login && (count === 2 || count === 3 && ['owned', 'following', 'all'].includes(second.toLowerCase()))) {
    return { kind: 'channels', login, scope: second.toLowerCase() || 'all' };
  }
  if (['about', 'donate'].includes(section) && login && (count === 2 || count === 3)) {
    return { kind: section, login, channelName: second || 'stories' };
  }
  if (section === 'feed' && login && (count === 3 && isPublicationOrdinal(second) || count === 4 && isPublicationOrdinal(third))) {
    return { kind: 'feed', login, channelName: count === 3 ? 'stories' : second, ordinal: count === 3 ? second : third };
  }
  if (section === 'block' && count === 3 && login && /^[0-9]+$/.test(second) && Number.isSafeInteger(Number(second))) {
    return { kind: 'block', blockchainName: first, blockNumber: second };
  }
  // Некорректная служебная ссылка с полным логином не должна случайно открывать legacy-канал.
  if (['profile', 'prof', 'links', 'manage', 'list', 'channels', 'about', 'donate', 'feed', 'block'].includes(section)
      && (isFullShineLogin(login) || section === 'block' && first.includes('@'))) return { kind: 'invalid' };
  if (!isFullShineLogin(normalizeLogin(head))) return null;
  const owner = normalizeLogin(head);
  if (count === 1) return { kind: 'channel', login: owner, channelName: 'stories' };
  if (count === 2 && isPublicationOrdinal(first)) return { kind: 'publication', login: owner, channelName: 'stories', ordinal: first };
  if (count === 2 && !/^[0-9]+$/.test(first)) return { kind: 'channel', login: owner, channelName: first };
  if (count === 3 && isPublicationOrdinal(second)) return { kind: 'publication', login: owner, channelName: first, ordinal: second };
  if (count === 4 && second.toLowerCase() === 's' && isPublicationOrdinal(third)) {
    return { kind: 'feed', login: owner, channelName: first, ordinal: third };
  }
  // Эти старые длинные служебные адреса не могут совпасть с адресом публикации.
  if (count === 3 && first.toLowerCase() === 'list' && relationKinds.includes(second.toLowerCase())) {
    return { kind: 'list', login: owner, listKind: second.toLowerCase() };
  }
  if (count === 3 && first.toLowerCase() === 'channels' && ['owned', 'following'].includes(second.toLowerCase())) {
    return { kind: 'channels', login: owner, scope: second.toLowerCase() };
  }
  return { kind: 'invalid' };
}

export function parseShineRouteParts(segments = []) {
  const parts = Array.isArray(segments) ? segments.map((value) => String(value || '').trim()) : [];
  if (!parts.length) return null;

  if (String(parts[0] || '').toLowerCase() === SHINE_ROUTE_SEGMENT.toLowerCase()) {
    const entity = normalizeLogin(decodeRoutePart(parts[1] || ''));
    if (!entity) return null;
    return { entity, offset: 2, format: 'slash' };
  }

  const raw = String(parts[0] || '').trim();
  const legacyPrefix = `${SHINE_ROUTE_SEGMENT}.`;
  if (!raw.toLowerCase().startsWith(legacyPrefix.toLowerCase())) return null;
  return {
    entity: normalizeLogin(decodeRoutePart(raw.slice(legacyPrefix.length))),
    offset: 1,
    format: 'dot',
  };
}
