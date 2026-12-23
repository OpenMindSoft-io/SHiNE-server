// Обе точки запуска используют одну оболочку и одну версию модулей.
let startup;
export function start() {
  return startup ??= document.getElementById('public-page')
    ? openPublicPage()
    : loadApp().then(app => app.init());
}

function asset(path) {
  return new URL(path, location.origin).href + '?v=' + encodeURIComponent(window.__SHINE_BUILD_HASH__);
}

function loadApp() {
  return import(asset('/js/' + 'app.js'));
}

async function openPublicPage() {
  const page = document.getElementById('public-page');
  const response = await fetch('/index.html', { cache: 'no-cache' });
  if (!response.ok) return;
  // Разбираем только статический шаблон с нашего origin. Скрипты из него не исполняются.
  const template = new DOMParser().parseFromString(await response.text(), 'text/html');
  const shell = template.querySelector('.app-shell');
  const modal = template.getElementById('modal-root');
  if (!shell || !modal) return;
  for (const key of ['BUILD_HASH', 'CLIENT_VERSION', 'WEBPUSH_VAPID_PUBLIC_KEY']) {
    const name = '__SHINE_' + key + '__';
    const match = template.documentElement.textContent.match(new RegExp(name + " = '([^']+)'"));
    if (!match) return;
    window[name] = match[1];
  }
  const styles = JSON.parse(template.getElementById('shine-styles').textContent);
  // В исходниках статические импорты идут без ?v. Состояние должно быть общим с app.js.
  const statePath = '/js/' + 'state.js';
  const api = await import(window.__SHINE_BUILD_HASH__ === 'source' ? statePath : asset(statePath));
  const { state, authService } = api;
  const { login, sessionId, isLocalDemo } = state.session;
  if (!login || !sessionId || isLocalDemo || api.hasUrlEntrySettingsOverride()) return;
  const links = [];
  let mounted = false;
  try {
    await authService.reconnect(state.entrySettings.shineServer);
    await authService.getServerEnvironment();
    const session = await authService.resumeSession(login, sessionId);
    shell.hidden = modal.hidden = true;
    document.body.append(shell, modal);
    const [app] = await Promise.all([loadApp(), ...styles.map(file => new Promise((resolve, reject) => {
      const link = document.createElement('link');
      links.push(link);
      link.rel = 'stylesheet';
      link.media = 'not all';
      link.href = asset(file);
      link.onload = resolve;
      link.onerror = reject;
      document.head.append(link);
    }))]);
    if (state.session.sessionId !== sessionId || !page.isConnected || !authService.ws.isSessionReady()) return;
    await app.init(session);
    const screen = shell.querySelector('#app-screen > *');
    if (!screen) return;
    await screen.initialLoad;
    if (!state.session.isServerAuthorized || !page.isConnected) return;
    document.querySelector('meta[name=viewport]').content = template.querySelector('meta[name=viewport]').content;
    document.head.append(template.querySelector('link[rel=manifest]'));
    document.getElementById('public-style')?.remove();
    for (const link of links) link.media = 'all';
    shell.hidden = modal.hidden = false;
    page.remove();
    mounted = true;
  } catch (error) {
    if (api.isSessionInvalidError(error)) await api.terminateCurrentSession({ notifySessionReset: false });
  } finally {
    if (!mounted) {
      authService.close();
      shell.remove();
      modal.remove();
      for (const link of links) link.remove();
    }
  }
}
