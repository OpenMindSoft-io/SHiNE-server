import { t, th } from '../i18n/index.js';
import { state } from '../state.js';
import { createTopBar } from '../components/topbar.js';

export const pageMeta = { id: 'solana-rpc-check-view', get title() { return t('screens.solana_rpc_check_view.text_001'); } };

function currentRpcEndpoints() {
  return [{ name: 'SHiNE SolanaRpcGateway', url: state.entrySettings.solanaServer }];
}

const RPC_PAYLOAD = {
  jsonrpc: '2.0',
  id: 1,
  method: 'getVersion',
  params: [],
};

function classifyResult(result) {
  if (!result) return { label: t('screens.solana_rpc_check_view.text_002'), tone: 'neutral' };
  if (result.ok) return { label: t('screens.solana_rpc_check_view.text_003'), tone: 'ok' };
  if (result.httpStatus === 402) return { label: t('screens.solana_rpc_check_view.text_004'), tone: 'bad' };
  if (result.httpStatus === 403) return { label: t('screens.solana_rpc_check_view.text_005'), tone: 'bad' };
  if (result.httpStatus === 429) return { label: t('screens.solana_rpc_check_view.text_006'), tone: 'warn' };
  if (result.httpStatus >= 500) return { label: t('screens.solana_rpc_check_view.text_007'), tone: 'bad' };
  if (result.errorCode === 35) return { label: t('screens.solana_rpc_check_view.text_008'), tone: 'bad' };
  if (result.networkError) return { label: t('screens.solana_rpc_check_view.text_009'), tone: 'bad' };
  return { label: t('screens.solana_rpc_check_view.text_010'), tone: 'warn' };
}

function shortenText(value, max = 140) {
  const text = String(value || '').trim();
  if (!text) return '–';
  return text.length > max ? `${text.slice(0, max)}...` : text;
}

async function testEndpoint(url, timeoutMs = 12000) {
  const startedAt = performance.now();
  const controller = new AbortController();
  const timeoutId = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      method: 'POST',
      mode: 'cors',
      cache: 'no-store',
      credentials: 'omit',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(RPC_PAYLOAD),
      signal: controller.signal,
    });
    const elapsedMs = Math.round(performance.now() - startedAt);
    let data = null;
    let raw = '';
    try {
      raw = await response.text();
      data = raw ? JSON.parse(raw) : null;
    } catch {
      data = null;
    }
    return {
      url,
      ok: response.ok && !!data?.result,
      httpStatus: response.status,
      elapsedMs,
      result: data?.result || null,
      errorCode: data?.error?.code ?? null,
      errorMessage: data?.error?.message || '',
      raw: shortenText(raw, 180),
      networkError: '',
    };
  } catch (error) {
    const elapsedMs = Math.round(performance.now() - startedAt);
    return {
      url,
      ok: false,
      httpStatus: 0,
      elapsedMs,
      result: null,
      errorCode: null,
      errorMessage: '',
      raw: '',
      networkError: error?.name === 'AbortError' ? 'Timeout' : (error?.message || 'Network error'),
    };
  } finally {
    window.clearTimeout(timeoutId);
  }
}

function makeResultCard(endpoint) {
  const card = document.createElement('article');
  card.className = 'card stack solana-rpc-card';

  const head = document.createElement('div');
  head.className = 'solana-rpc-card-head';

  const title = document.createElement('strong');
  title.textContent = endpoint.name;

  const badge = document.createElement('span');
  badge.className = 'badge alt solana-rpc-badge';
  badge.textContent = t('screens.solana_rpc_check_view.text_011');

  head.append(title, badge);

  const endpointLine = document.createElement('a');
  endpointLine.className = 'solana-rpc-url';
  endpointLine.href = endpoint.url;
  endpointLine.target = '_blank';
  endpointLine.rel = 'noopener noreferrer';
  endpointLine.textContent = endpoint.url;

  const meta = document.createElement('div');
  meta.className = 'solana-rpc-meta';

  const statusLine = document.createElement('div');
  statusLine.className = 'meta-muted';
  statusLine.textContent = t('screens.solana_rpc_check_view.text_012');

  const details = document.createElement('div');
  details.className = 'meta-muted solana-rpc-details';
  details.textContent = '–';

  meta.append(statusLine, details);
  card.append(head, endpointLine, meta);

  return { card, badge, statusLine, details };
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  const intro = document.createElement('div');
  intro.className = 'card stack';
  intro.innerHTML = `
    <strong>${th('screens.solana_rpc_check_view.text_027')}</strong>
    <p class="meta-muted">
      ${th('screens.solana_rpc_check_view.text_028')}
    </p>
  `;

  const controls = document.createElement('div');
  controls.className = 'auth-footer-actions';

  const runBtn = document.createElement('button');
  runBtn.className = 'primary-btn';
  runBtn.type = 'button';
  runBtn.textContent = t('screens.solana_rpc_check_view.text_013');

  const resetBtn = document.createElement('button');
  resetBtn.className = 'ghost-btn';
  resetBtn.type = 'button';
  resetBtn.textContent = t('screens.solana_rpc_check_view.text_014');

  controls.append(runBtn, resetBtn);
  intro.append(controls);

  const summary = document.createElement('p');
  summary.className = 'status-line';
  summary.textContent = t('screens.solana_rpc_check_view.text_015');

  const grid = document.createElement('div');
  grid.className = 'stack';

  const cards = currentRpcEndpoints().map((endpoint) => {
    const ui = makeResultCard(endpoint);
    grid.append(ui.card);
    return { endpoint, ui };
  });

  let runToken = 0;

  const resetState = () => {
    runToken += 1;
    summary.className = 'status-line';
    summary.textContent = t('screens.solana_rpc_check_view.text_016');
    cards.forEach(({ ui }) => {
      ui.badge.className = 'badge alt solana-rpc-badge';
      ui.badge.textContent = t('screens.solana_rpc_check_view.text_017');
      ui.statusLine.textContent = t('screens.solana_rpc_check_view.text_018');
      ui.details.textContent = '–';
    });
  };

  const runChecks = async () => {
    const token = ++runToken;
    runBtn.disabled = true;
    resetBtn.disabled = true;
    summary.className = 'status-line';
    summary.textContent = t('screens.solana_rpc_check_view.text_019');

    let okCount = 0;
    let warnCount = 0;
    let badCount = 0;

    const tasks = cards.map(async ({ endpoint, ui }) => {
      ui.badge.className = 'badge alt solana-rpc-badge';
      ui.badge.textContent = t('screens.solana_rpc_check_view.text_020');
      ui.statusLine.textContent = t('screens.solana_rpc_check_view.text_021');
      ui.details.textContent = t('screens.solana_rpc_check_view.text_022');

      const result = await testEndpoint(endpoint.url);
      if (token !== runToken) return;

      const verdict = classifyResult(result);
      if (verdict.tone === 'ok') okCount += 1;
      else if (verdict.tone === 'warn') warnCount += 1;
      else if (verdict.tone === 'bad') badCount += 1;

      ui.badge.className = `badge solana-rpc-badge is-${verdict.tone}`;
      ui.badge.textContent = verdict.label;
      ui.statusLine.textContent = t('screens.solana_rpc_check_view.text_025', { value1: result.httpStatus || 'ERR', value2: result.elapsedMs });
      if (result.ok) {
        ui.details.textContent = `solana-core: ${result.result?.['solana-core'] || 'unknown'} • feature-set: ${result.result?.['feature-set'] || 'unknown'}`;
      } else if (result.networkError) {
        ui.details.textContent = `Browser error: ${result.networkError}`;
      } else if (result.errorMessage) {
        ui.details.textContent = shortenText(result.errorMessage, 180);
      } else {
        ui.details.textContent = result.raw || t('screens.solana_rpc_check_view.text_024');
      }
    });

    await Promise.all(tasks);
    if (token !== runToken) return;

    summary.className = 'status-line is-available';
    summary.textContent = t('screens.solana_rpc_check_view.text_026', { value1: okCount, value2: warnCount, value3: badCount });
    runBtn.disabled = false;
    resetBtn.disabled = false;
  };

  runBtn.addEventListener('click', () => {
    void runChecks();
  });
  resetBtn.addEventListener('click', resetState);

  chrome?.setTopbar(createTopBar({
      title: t('screens.solana_rpc_check_view.text_023'),
      back: { label: '←', onClick: () => navigate('developer-settings-view') },
    }));
  screen.append(
    intro,
    summary,
    grid,
  );

  void runChecks();

  return screen;
}
