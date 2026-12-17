// Только Primary имеет социальный голос; роль определяется подписанным HEADER.
export function accountRoleFromHeader(accountType) {
  if (!Number.isInteger(accountType)) return '';
  return ({0: 'non_voting', 1: 'primary', 2: 'organization', 3: 'bot', 4: 'ai'})[accountType] || '';
}
export function accountTypeLabelKey(role) {
  return ({primary: 'primary', non_voting: 'alternative', organization: 'organization', bot: 'bot', ai: 'ai'})[role] || 'unknown_type';
}
export function canDeclareShine(role) { return ['primary', 'non_voting', 'organization'].includes(role); }
export function personalRelationRights(actor, target) {
  const personal = role => ['primary', 'non_voting'].includes(role);
  return { friend: personal(actor?.accountRole) && personal(target?.accountRole), family: actor?.accountRole === 'primary' && target?.accountRole === 'primary' };
}
export function confirmationRights(actor, target) {
  const a = String(actor?.login || '').trim().toLowerCase();
  const b = String(target?.login || '').trim().toLowerCase();
  const canVote = Boolean(a && b && a !== b && actor?.accountRole === 'primary');
  return { primary: canVote && ['primary', 'organization'].includes(target?.accountRole), shine: canVote && actor?.shineStatus === 'shining' && canDeclareShine(target?.accountRole) && target?.shineStatus === 'shining' };
}
