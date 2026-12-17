import { t } from '../i18n/index.js';
import { isDeveloperToolsEnabled } from '../services/feature-settings.js';
import { formatNumber } from '../i18n/format.js';
import { createTopBar } from '../components/topbar.js';

export const pageMeta = { id: 'startup-diagnostics-view', get title() { return t('screens.startup_diagnostics.title'); } };
const KEY = 'shine-ui-startup-marks-v1';
const STAGES = ['bootstrap', 'css_start', 'css_revealed', 'dom_ready', 'main_js_requested', 'main_js_start', 'app_init_start', 'first_dom_render', 'connection_ready', 'splash_leave', 'splash_removed'];
const ms = value => `${formatNumber(Math.round(value))} ms`;

export function render({ navigate, chrome }) {
  const screen = document.createElement('section');
  screen.className = 'stack';
  chrome?.setTopbar(createTopBar({ title: t('screens.startup_diagnostics.title'), back: { label: '←', onClick: () => navigate('developer-settings-view') } }));
  const toggle = document.createElement('label');
  toggle.className = 'card settings-feature-toggle-row';
  const copy = document.createElement('span');
  copy.className = 'settings-feature-toggle-copy';
  const title = document.createElement('strong');
  title.className = 'settings-feature-toggle-title';
  title.textContent = t('screens.startup_diagnostics.enable');
  const hint = document.createElement('span');
  hint.className = 'settings-feature-toggle-hint';
  hint.textContent = t(isDeveloperToolsEnabled() ? 'screens.startup_diagnostics.auto_hint' : 'screens.startup_diagnostics.hint');
  copy.append(title, hint);
  const input = document.createElement('input');
  input.type = 'checkbox';
  input.className = 'switch';
  const developerToolsEnabled = isDeveloperToolsEnabled();
  try { input.checked = developerToolsEnabled || localStorage.getItem(KEY) === '1'; } catch { input.checked = developerToolsEnabled; }
  input.disabled = developerToolsEnabled;
  input.addEventListener('change', () => { try { localStorage.setItem(KEY, input.checked ? '1' : '0'); } catch {} });
  toggle.append(copy, input);
  screen.append(toggle);
  const reload = document.createElement('button');
  reload.type = 'button';
  reload.className = 'secondary-btn';
  reload.textContent = t('screens.startup_diagnostics.reload');
  reload.addEventListener('click', () => window.location.reload());
  screen.append(reload);
  const marks = window.__SHINE_STARTUP_MARKS__?.marks || [];
  if (!marks.length) {
    const empty = document.createElement('p');
    empty.className = 'meta-muted';
    empty.textContent = t('screens.startup_diagnostics.empty');
    screen.append(empty);
    return screen;
  }
  const byName = new Map(marks.map(item => [item.name, item.at]));
  const navigation = performance.getEntriesByType('navigation')[0];
  const fcp = performance.getEntriesByName('first-contentful-paint')[0];
  const end = Math.max(1, ...marks.map(item => item.at), fcp?.startTime || 0);
  const titleEl = document.createElement('h2');
  titleEl.textContent = t('screens.startup_diagnostics.timeline');
  screen.append(titleEl);
  const timeline = document.createElement('div');
  timeline.className = 'startup-timeline';
  const rows = [
    ['navigation', 0, navigation?.responseEnd],
    ['css', byName.get('css_start'), byName.get('css_revealed')],
    ['js', byName.get('main_js_requested'), byName.get('main_js_start')],
    ['app', byName.get('app_init_start'), byName.get('first_dom_render')],
    ['server', byName.get('network_start'), byName.get('network_socket_ready')],
    ['environment', byName.get('network_socket_ready'), byName.get('server_environment_ready')],
    ['resume', byName.get('session_connect_start'), byName.get('session_restored')],
    ['sessions', byName.get('session_restored'), byName.get('sessions_loaded')],
    ['contacts', byName.get('sessions_loaded'), byName.get('contacts_loaded')],
    ['health_ping', byName.get('health_start'), byName.get('health_ping_done')],
    ['health_update', byName.get('health_ping_done'), byName.get('health_update_done')],
    ['splash_wait', byName.get('first_dom_render'), byName.get('splash_leave')],
    ['splash_animation', byName.get('splash_leave'), byName.get('splash_removed')],
  ];
  rows.forEach(([key, start, finish]) => {
    if (!Number.isFinite(start) || !Number.isFinite(finish) || finish < start) return;
    const row = document.createElement('div');
    row.className = 'startup-timeline__row';
    const label = document.createElement('div');
    label.className = 'startup-timeline__label';
    label.textContent = t(`screens.startup_diagnostics.${key}`);
    const value = document.createElement('div');
    value.className = 'startup-timeline__value';
    value.textContent = `${ms(finish - start)} · ${ms(start)} → ${ms(finish)}`;
    const track = document.createElement('div');
    track.className = 'startup-timeline__track';
    const bar = document.createElement('div');
    bar.className = 'startup-timeline__bar';
    bar.style.left = `${start / end * 100}%`;
    bar.style.width = `${Math.max(0.5, (finish - start) / end * 100)}%`;
    track.append(bar);
    row.append(label, value, track);
    timeline.append(row);
  });
  screen.append(timeline);
  const milestones = document.createElement('div');
  milestones.className = 'nav-list';
  const addMilestone = (label, at) => {
    if (!Number.isFinite(at)) return;
    const row = document.createElement('div');
    row.className = 'nav-row nav-row--static';
    const name = document.createElement('span');
    name.className = 'nav-row__label';
    name.textContent = label;
    const value = document.createElement('span');
    value.className = 'nav-row__hint';
    value.textContent = ms(at);
    row.append(name, value);
    milestones.append(row);
  };
  addMilestone(t('screens.startup_diagnostics.fcp'), fcp?.startTime);
  STAGES.forEach(stage => addMilestone(t(`screens.startup_diagnostics.${stage}`), byName.get(stage)));
  screen.append(milestones);
  return screen;
}
