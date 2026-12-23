import { loadProfileSnapshot } from '../services/user-profile-params.js';
import { renderUserAvatar } from './avatar-image.js';

const cards = new Map();
let host;

function dismiss(id) {
  const card = cards.get(id);
  if (!card) return;
  clearTimeout(card.timer);
  card.button.remove();
  cards.delete(id);
  if (!cards.size) host.remove();
}

export function pruneDmBanners(sessionId, activeChat) {
  for (const [id, card] of cards) {
    if (!sessionId || card.sessionId !== sessionId || id === activeChat) dismiss(id);
  }
}

export function showDmBanner({ id, sessionId, login, count, body, open }) {
  dismiss(id);
  if (cards.size >= 3) dismiss(cards.keys().next().value);
  if (!host) {
    host = document.createElement('div');
    host.className = 'dm-banners';
    host.setAttribute('aria-live', 'polite');
  }
  if (!host.isConnected) document.body.append(host);
  const button = document.createElement('button');
  button.type = 'button';
  button.className = 'dm-banner';
  const lines = document.createElement('span');
  const title = document.createElement('strong');
  title.textContent = login;
  lines.append(title);
  for (const line of body.split('\n').slice(-3)) {
    const row = document.createElement('span');
    row.dir = 'auto';
    row.textContent = line;
    lines.append(row);
  }
  const badge = document.createElement('b');
  badge.textContent = String(count);
  const avatar = renderUserAvatar({ login, size: 'lg' });
  button.append(avatar, lines, badge);
  void loadProfileSnapshot(login, { cachedOnly: true }).then(profile => {
    if (!button.isConnected || !profile) return;
    const field = key => profile.fields.find(item => item.key === key)?.value;
    const firstName = field('first_name');
    const lastName = field('last_name');
    title.textContent = [firstName, lastName].filter(Boolean).join(' ') || login;
    avatar.replaceWith(renderUserAvatar({ login, firstName, lastName, avatar: profile.avatar, size: 'lg' }));
  }).catch(() => {});
  let start;
  button.onpointerdown = e => {
    start = e.clientX;
    button.setPointerCapture(e.pointerId);
  };
  button.onpointerup = e => {
    if (Math.abs(e.clientX - start) > 48) dismiss(id);
  };
  button.onclick = () => {
    if (!button.isConnected) return;
    dismiss(id);
    open();
  };
  host.prepend(button);
  cards.set(id, { sessionId, button, timer: setTimeout(() => dismiss(id), 5000) });
}
