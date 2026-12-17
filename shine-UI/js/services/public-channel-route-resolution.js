import { matchesPublicChannelName } from './shine-routes.js';

// Публичное имя не должно зависеть от текущих подписок или размера первой страницы.
// API уже возвращает только публичные каналы и виртуальный корень №0.
export async function findPublicChannelByName({ authService, ownerLogin, channelName, includeDeleted = true, isCurrent = () => true }) {
  const login = String(ownerLogin || '').trim();
  if (!login || !channelName) return null;
  const pageSize = 500;
  const seen = new Set();
  for (let offset = 0; isCurrent(); offset += pageSize) {
    const payload = await authService.listUserProfileChannels(login, 'owned', pageSize, offset, includeDeleted);
    if (!isCurrent()) return null;
    const rows = Array.isArray(payload?.channels) ? payload.channels : [];
    const result = rows.find(row =>
      String(row?.ownerLogin || '').trim().toLowerCase() === login.toLowerCase()
      && matchesPublicChannelName(row, channelName));
    if (result) return result;
    const count = seen.size;
    for (const row of rows) seen.add(`${row.ownerBlockchainName}/${row.rootBlockNumber}/${row.rootBlockHashHex}`);
    if (rows.length < pageSize || seen.size === count) return null;
  }
  return null;
}
