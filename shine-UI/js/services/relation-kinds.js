// Состояние заявления и действующая связь — разные вещи.
export const FAMILY_KINDS = ['parent', 'child', 'sibling'];
export const SOCIAL_KINDS = ['close_friend', 'friend', 'contact'];
const suffix = { close_friend: 'CloseFriend', friend: 'Friend', contact: 'Contact', parent: 'Parent', child: 'Child', sibling: 'Sibling' };
export const reverseFamily = (kind) => ({ parent: 'child', child: 'parent', sibling: 'sibling' })[kind] || null;
export const hasKind = (flags, kind, direction = 'out') => Boolean(flags?.[direction + suffix[kind]]);
export function familyKind(flags, direction = 'out') {
  return FAMILY_KINDS.find((kind) => hasKind(flags, kind, direction)) || null;
}
export function socialKind(flags, direction = 'out') {
  return SOCIAL_KINDS.find((kind) => hasKind(flags, kind, direction)) || 'none';
}
export function declaredKind(flags, direction = 'out') {
  return familyKind(flags, direction) || socialKind(flags, direction);
}
export function confirmedFamily(flags) {
  const outgoing = FAMILY_KINDS.filter((kind) => hasKind(flags, kind));
  const incoming = FAMILY_KINDS.filter((kind) => hasKind(flags, kind, 'in'));
  return outgoing.length === 1 && incoming.length === 1 && reverseFamily(outgoing[0]) === incoming[0] ? outgoing[0] : null;
}
export function flagsFromGraph(graph, login) {
  const key = String(login || '').trim().toLowerCase();
  const flags = {};
  for (const direction of ['out', 'in']) for (const kind of [...SOCIAL_KINDS, ...FAMILY_KINDS]) {
    const field = direction + suffix[kind];
    const plural = field + (kind === 'child' ? 'ren' : 's');
    flags[field] = Boolean(key && (graph?.[plural] || []).some((value) => String(value).trim().toLowerCase() === key));
  }
  return flags;
}
// Один выбор пользователя. Отзыв всех старых семейных и социальных заявлений
// выполняется до новой записи. Подтверждения и подписки не затрагиваются.
export function relationChanges(flags, next) {
  if (next !== 'none' && ![...SOCIAL_KINDS, ...FAMILY_KINDS].includes(next)) throw new Error('Unsupported relation');
  const changes = [];
  for (const kind of [...FAMILY_KINDS, ...SOCIAL_KINDS]) {
    // Для обычной дружбы сохраняем прежнюю иерархию: более слабые
    // записи не удаляются при повышении. Родство несовместимо со всеми ними.
    const keepLowerSocial = SOCIAL_KINDS.includes(next) && SOCIAL_KINDS.indexOf(kind) > SOCIAL_KINDS.indexOf(next);
    if (kind !== next && !keepLowerSocial && hasKind(flags, kind)) changes.push({ kind, enabled: false });
  }
  if (next !== 'none' && !hasKind(flags, next)) changes.push({ kind: next, enabled: true });
  return changes;
}
export async function applyRelationChoice(service, { login, toLogin, next, storagePwd, flags }) {
  const current = flags || flagsFromGraph(await service.getUserConnectionsGraph(login), toLogin);
  for (const { kind, enabled } of relationChanges(current, next)) {
    await service.setUserRelation({ login, toLogin, kind, enabled, storagePwd });
  }
}
