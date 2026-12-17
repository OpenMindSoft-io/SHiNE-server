import { state } from '../state.js';
import { getDevicePref, setDevicePref } from './device-prefs.js';

const PREFIX = 'showCallWarning:';

function key() {
  const login = String(state.session?.login || '').trim().toLowerCase();
  return login ? `${PREFIX}${login}` : null;
}

export function getShowCallWarning() {
  const preference = key();
  return preference ? getDevicePref(preference, true) !== false : true;
}

export function setShowCallWarning(show) {
  const preference = key();
  if (preference) setDevicePref(preference, Boolean(show));
}
