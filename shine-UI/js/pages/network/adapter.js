// Ответ сервера (после buildGraphModel в network-view.js) → люди и нити для карты связей.
// Сервер не трогаем – только чтение.

function normLogin(value) {
  return String(value || '').trim();
}

function normKey(value) {
  return normLogin(value).toLowerCase();
}

const FAMILY_ROLES = ['parent', 'child', 'spouse', 'sibling'];

export function relationTypeFromRelation(relation) {
  // Тип отношения выбирает владелец рассматриваемого графа.
  const ownType = String(relation?.relationType || '').trim().toLowerCase();
  if (ownType === 'close_friend' || ownType === 'friend') return ownType;
  if (relation?.role === 'friend') return 'friend';
  return 'contact';
}

function personFromMark(login, mark) {
  return {
    id: normKey(login),
    login,
    name: mark?.displayName || login,
    firstName: mark?.firstName || '',
    lastName: mark?.lastName || '',
    avatar: mark?.avatar || null,
    shining: Boolean(mark?.shine),
    official: Boolean(mark?.official),
  };
}

/**
 * @param {{centerLogin:string, centerMark:object|null, relations:Array}} graphModel
 * @returns {{ center: object, peers: Array<{ person: object, relationType: string, mutual: boolean, direction: string }> }}
 */
export function peopleFromGraphModel(graphModel) {
  const centerLogin = normLogin(graphModel?.centerLogin);
  const center = personFromMark(centerLogin, graphModel?.centerMark || null);
  const seen = new Set([center.id]);
  const peers = [];
  for (const relation of Array.isArray(graphModel?.relations) ? graphModel.relations : []) {
    const login = normLogin(relation?.login);
    const key = normKey(login);
    if (!login || seen.has(key) || !relation?.forward) continue;
    seen.add(key);
    const forward = Boolean(relation?.forward);
    const backward = Boolean(relation?.backward);
    peers.push({
      person: personFromMark(login, relation?.mark || null),
      relationType: relationTypeFromRelation(relation),
      // Пунктир на карте – связь только с одной стороны.
      mutual: forward && backward,
      // Со стороны центра: взаимно, только центр (out) или только этот человек (in – «ждёт ответа»).
      direction: forward && backward ? 'mutual' : (forward ? 'out' : 'in'),
    });
  }
  return { center, peers };
}
