import { formatNumber } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import { getSolanaCluster } from '../services/solana-rpc-gateway.js';
import { createTopBar } from '../components/topbar.js';
import { state } from '../state.js';
import { loadSolanaWeb3 } from '../vendor/solana-web3-loader.js';

export const pageMeta = { id: 'queue', get title() { return t('screens.public_support_queue_view.text_001'); } };

const SHINE_PAYMENTS_PROGRAM_ID = 'SHiPmXbM9Fs9khzRUW3TGKsS2W84aqaXTxs3ZkajW9v';
const SHINE_PAYMENTS_ORACLE_ACCOUNT = '7UVimffxr9ow1uXYxsr4LHAcV58mLzhmwaeKvJ1pjLiE';
const SHINE_PAYMENTS_SEEDS = {
  config: 'shine_payments_config',
  coef: 'shine_payments_coef_limit',
  queues: 'shine_payments_queues',
  q1: 'shine_payments_q1_ticket',
  q2: 'shine_payments_q2_ticket',
  q3: 'shine_payments_q3_ticket',
};

function isTestDeployUi() {
  return getSolanaCluster() === 'devnet';
}

function resolveQueueEndpoint(useMainnetQueue) {
  return state.entrySettings.solanaServer;
}

function utf8Bytes(text) {
  return new TextEncoder().encode(String(text || ''));
}

function u64ToBytes(value) {
  const out = new Uint8Array(8);
  let current = BigInt(value || 0);
  for (let i = 0; i < 8; i += 1) {
    out[i] = Number(current & 0xffn);
    current >>= 8n;
  }
  return out;
}

function readU64(data, offset) {
  let value = 0n;
  for (let i = 0; i < 8; i += 1) {
    value |= BigInt(data[offset + i]) << (8n * BigInt(i));
  }
  return value;
}

function readI64(data, offset) {
  let value = readU64(data, offset);
  if (value > 0x7fffffffffffffffn) {
    value -= 0x10000000000000000n;
  }
  return value;
}

function readI32(data, offset) {
  let value = Number(readU64(data, offset) & 0xffffffffn);
  if (value > 0x7fffffff) value -= 0x100000000;
  return value;
}

function formatQueuePrefix(queueId) {
  if (queueId === 2) return 'Q2';
  if (queueId === 3) return 'Q3';
  return 'Q1';
}

function formatQueueTitle(queueId) {
  if (queueId === 2) return t('screens.public_support_queue_view.text_008');
  if (queueId === 3) return t('screens.public_support_queue_view.text_009');
  return t('screens.public_support_queue_view.text_010');
}

function formatSupportTicketLabel(queueId, index) {
  const cleanIndex = BigInt(index || 0n).toString();
  if (queueId === 2 || queueId === 3) return `${queueId}/${cleanIndex}`;
  return cleanIndex;
}

function formatUsdCentsText(cents) {
  const value = Number(cents || 0n) / 100;
  return formatNumber(value, { minimumFractionDigits: 0, maximumFractionDigits: 2 });
}

function parsePaymentsCoef(data) {
  let offset = 0;
  const version = data[offset];
  offset += 1;
  const coefPpm = readU64(data, offset);
  offset += 8;
  const limitUsdCents = readU64(data, offset);
  offset += 8;
  const callRewardLamports = readU64(data, offset);
  return { version, coefPpm, limitUsdCents, callRewardLamports };
}

function parsePaymentsQueues(data) {
  let offset = 0;
  const version = data[offset];
  offset += 1;
  const q1TicketsTotal = readU64(data, offset); offset += 8;
  const q1TicketsPaid = readU64(data, offset); offset += 8;
  const q1SumTotalUsdCents = readU64(data, offset); offset += 8;
  const q1SumPaidUsdCents = readU64(data, offset); offset += 8;
  const q2TicketsTotal = readU64(data, offset); offset += 8;
  const q2TicketsPaid = readU64(data, offset); offset += 8;
  const q2SumTotalUsdCents = readU64(data, offset); offset += 8;
  const q2SumPaidUsdCents = readU64(data, offset); offset += 8;
  const q3TicketsTotal = readU64(data, offset); offset += 8;
  const q3TicketsPaid = readU64(data, offset); offset += 8;
  const q3SumTotalUsdCents = readU64(data, offset); offset += 8;
  const q3SumPaidUsdCents = readU64(data, offset);
  return {
    version,
    q1TicketsTotal,
    q1TicketsPaid,
    q1SumTotalUsdCents,
    q1SumPaidUsdCents,
    q2TicketsTotal,
    q2TicketsPaid,
    q2SumTotalUsdCents,
    q2SumPaidUsdCents,
    q3TicketsTotal,
    q3TicketsPaid,
    q3SumTotalUsdCents,
    q3SumPaidUsdCents,
  };
}

function parsePaymentsTicket(data) {
  let offset = 0;
  const version = data[offset];
  offset += 1;
  const queueId = data[offset];
  offset += 1;
  const index = readU64(data, offset);
  offset += 8;
  // Байт статуса: 0 — ждёт выплаты, 1 — выплачен, 2 — закрыт пропуском без выплаты
  // (получатель не мог принять перевод, см. step_payout в shine_payments).
  const status = data[offset];
  const isPaid = status !== 0;
  const isSkipped = status === 2;
  offset += 1;
  const solana = window.solanaWeb3;
  const recipientWallet = new solana.PublicKey(data.slice(offset, offset + 32)).toBase58();
  offset += 32;
  const payoutUsdCents = readU64(data, offset);
  offset += 8;
  const debtBeforeUsdCents = readU64(data, offset);
  return {
    version,
    queueId,
    index,
    isPaid,
    isSkipped,
    recipientWallet,
    payoutUsdCents,
    debtBeforeUsdCents,
  };
}

function parseSupportTicketInput(rawValue) {
  const clean = String(rawValue || '').trim();
  if (!clean) throw new Error(t('screens.public_support_queue_view.text_015'));
  if (/^\d+$/.test(clean)) {
    return { queueId: 1, index: BigInt(clean) };
  }
  const match = clean.match(/^([23])\s*\/\s*(\d+)$/);
  if (!match) {
    throw new Error(t('screens.public_support_queue_view.text_016'));
  }
  return {
    queueId: Number(match[1]),
    index: BigInt(match[2]),
  };
}

async function loadSupportPaymentsCore(endpoint) {
  const solana = await loadSolanaWeb3();
  const rpc = String(endpoint || '').trim();
  const connection = new solana.Connection(rpc, 'confirmed');
  const programId = new solana.PublicKey(SHINE_PAYMENTS_PROGRAM_ID);
  const oracleAccount = new solana.PublicKey(SHINE_PAYMENTS_ORACLE_ACCOUNT);
  const [configPda] = solana.PublicKey.findProgramAddressSync([utf8Bytes(SHINE_PAYMENTS_SEEDS.config)], programId);
  const [coefPda] = solana.PublicKey.findProgramAddressSync([utf8Bytes(SHINE_PAYMENTS_SEEDS.coef)], programId);
  const [queuesPda] = solana.PublicKey.findProgramAddressSync([utf8Bytes(SHINE_PAYMENTS_SEEDS.queues)], programId);
  const [oracleAi, configAi, coefAi, queuesAi] = await Promise.all([
    connection.getAccountInfo(oracleAccount, 'confirmed'),
    connection.getAccountInfo(configPda, 'confirmed'),
    connection.getAccountInfo(coefPda, 'confirmed'),
    connection.getAccountInfo(queuesPda, 'confirmed'),
  ]);
  if (!oracleAi) throw new Error(t('screens.public_support_queue_view.text_017'));
  if (!configAi || !coefAi || !queuesAi) throw new Error(t('screens.public_support_queue_view.text_018'));

  const parsePrice = (data) => {
    const price = readI64(data, 73);
    const exponent = readI32(data, 89);
    const publishTime = readI64(data, 93);
    if (price <= 0n) throw new Error(t('screens.public_support_queue_view.text_019'));
    let num = price * 100n;
    let den = 1n;
    if (exponent >= 0) {
      num *= 10n ** BigInt(exponent);
    } else {
      den *= 10n ** BigInt(-exponent);
    }
    return { priceNum: num, priceDen: den, publishTime };
  };

  return {
    connection,
    programId,
    coef: parsePaymentsCoef(coefAi.data),
    queues: parsePaymentsQueues(queuesAi.data),
    pyth: parsePrice(oracleAi.data),
  };
}

function queueStateView(queues, queueId) {
  if (queueId === 2) {
    return {
      ticketsTotal: queues.q2TicketsTotal,
      ticketsPaid: queues.q2TicketsPaid,
      sumTotalUsdCents: queues.q2SumTotalUsdCents,
      sumPaidUsdCents: queues.q2SumPaidUsdCents,
    };
  }
  if (queueId === 3) {
    return {
      ticketsTotal: queues.q3TicketsTotal,
      ticketsPaid: queues.q3TicketsPaid,
      sumTotalUsdCents: queues.q3SumTotalUsdCents,
      sumPaidUsdCents: queues.q3SumPaidUsdCents,
    };
  }
  return {
    ticketsTotal: queues.q1TicketsTotal,
    ticketsPaid: queues.q1TicketsPaid,
    sumTotalUsdCents: queues.q1SumTotalUsdCents,
    sumPaidUsdCents: queues.q1SumPaidUsdCents,
  };
}

function queueSeedFor(queueId) {
  if (queueId === 2) return SHINE_PAYMENTS_SEEDS.q2;
  if (queueId === 3) return SHINE_PAYMENTS_SEEDS.q3;
  return SHINE_PAYMENTS_SEEDS.q1;
}

function styleInputField(field) {
  if (!field) return;
  field.style.color = 'var(--text-primary)';
  field.style.webkitTextFillColor = 'var(--text-primary)';
  field.style.caretColor = 'var(--accent)';
  field.style.backgroundColor = 'var(--surface)';
}

function readTicketFromUrl() {
  try {
    const params = new URLSearchParams(window.location.search || '');
    return String(params.get('ticket') || '').trim();
  } catch {
    return '';
  }
}

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  const content = document.createElement('div');
  content.className = 'stack';

  const status = document.createElement('p');
  status.className = 'meta-muted';
  status.textContent = t('screens.public_support_queue_view.text_002');

  const card = document.createElement('div');
  card.className = 'card stack';
  card.innerHTML = `
    <h2 style="margin:0;">${th('screens.public_support_queue_view.text_025')}</h2>
    <p class="meta-muted" style="margin:0; line-height:1.55;">
      ${th('screens.public_support_queue_view.text_026')}
    </p>
  `;

  const inputLabel = document.createElement('label');
  inputLabel.className = 'meta-muted';
  inputLabel.setAttribute('for', 'public-queue-ticket-query');
  inputLabel.textContent = t('screens.public_support_queue_view.text_003');

  const queryInput = document.createElement('input');
  queryInput.id = 'public-queue-ticket-query';
  queryInput.type = 'text';
  queryInput.placeholder = t('screens.public_support_queue_view.text_004');
  queryInput.autocomplete = 'off';
  queryInput.spellcheck = false;
  styleInputField(queryInput);
  queryInput.value = readTicketFromUrl();

  const actions = document.createElement('div');
  actions.className = 'row';
  actions.innerHTML = `
    <button class="primary-btn" type="button" id="public-queue-load" style="width:100%;">${th('screens.public_support_queue_view.text_027')}</button>
    <button class="ghost-btn" type="button" id="public-queue-reset" style="width:100%;">${th('screens.public_support_queue_view.text_028')}</button>
  `;

  const result = document.createElement('div');
  result.className = 'card stack';
  result.innerHTML = `<p class="meta-muted" style="margin:0;">${th('screens.public_support_queue_view.text_029')}</p>`;

  const testDeploy = isTestDeployUi();
  const mainnetRow = document.createElement('label');
  mainnetRow.className = 'checkbox-row';
  mainnetRow.innerHTML = `
    <input type="checkbox" id="public-queue-mainnet-source" ${testDeploy ? 'checked' : ''} />
    <span>${th('screens.public_support_queue_view.text_030')}</span>
  `;
  mainnetRow.style.display = 'none';
  const mainnetCheckbox = mainnetRow.querySelector('#public-queue-mainnet-source');

  let lastCoreState = null;
  let lastEndpoint = '';

  async function renderTicketInfo() {
    const raw = String(queryInput.value || '').trim();
    if (!raw) {
      result.innerHTML = `<p class="meta-muted" style="margin:0;">${th('screens.public_support_queue_view.text_031')}</p>`;
      status.textContent = t('screens.public_support_queue_view.text_005');
      return;
    }
    try {
      const parsed = parseSupportTicketInput(raw);
      const endpoint = resolveQueueEndpoint(Boolean(testDeploy && mainnetCheckbox?.checked));
      const core = lastCoreState && lastEndpoint === endpoint
        ? lastCoreState
        : await loadSupportPaymentsCore(endpoint);
      lastCoreState = core;
      lastEndpoint = endpoint;
      const solana = await loadSolanaWeb3();
      const ticketPdaSeed = queueSeedFor(parsed.queueId);
      const ticketIndexBytes = u64ToBytes(parsed.index);
      const [ticketPda] = solana.PublicKey.findProgramAddressSync(
        [utf8Bytes(ticketPdaSeed), ticketIndexBytes],
        core.programId,
      );
      const ticketInfo = await core.connection.getAccountInfo(ticketPda, 'confirmed');
      if (!ticketInfo) {
        result.innerHTML = `
          <p class="meta-muted" style="margin:0;">${th('remaining.html_public_support_queue_view.ticket')}${formatSupportTicketLabel(parsed.queueId, parsed.index)}${th('remaining.html_public_support_queue_view.has_not_been_created_yet')}</p>
        `;
        status.textContent = t('screens.public_support_queue_view.text_021', { value1: formatSupportTicketLabel(parsed.queueId, parsed.index) });
        return;
      }
      const ticket = parsePaymentsTicket(ticketInfo.data);
      const queueState = queueStateView(core.queues, parsed.queueId);
      const ticketsBefore = parsed.index > 0n ? parsed.index - 1n : 0n;
      const paidBefore = queueState.ticketsPaid < ticketsBefore ? queueState.ticketsPaid : ticketsBefore;
      const remainingBefore = ticketsBefore > paidBefore ? ticketsBefore - paidBefore : 0n;
      if (ticket.queueId === 2 || ticket.queueId === 3) {
        result.innerHTML = `
          <div>${formatQueueTitle(ticket.queueId)}</div>
          <div><b>${th('screens.public_support_queue_view.text_032')}</b> ${ticket.index.toString()}</div>
          <div><b>${th('screens.public_support_queue_view.text_033')}</b> ${ticket.isSkipped ? t('screens.public_support_queue_view.ticket_skipped') : (ticket.isPaid ? t('screens.public_support_queue_view.text_011') : t('screens.public_support_queue_view.text_012'))}</div>
          <div><b>${th('screens.public_support_queue_view.text_034')}</b> <span style="word-break:break-all;">${ticket.recipientWallet}</span></div>
          <div><b>${th('screens.public_support_queue_view.text_035')}</b> ${formatUsdCentsText(ticket.payoutUsdCents)} USD</div>
        `;
      } else {
        result.innerHTML = `
          <div><b>${th('screens.public_support_queue_view.text_036')}</b> ${formatSupportTicketLabel(parsed.queueId, ticket.index)}</div>
          <div><b>${th('screens.public_support_queue_view.text_037')}</b> ${ticket.isSkipped ? t('screens.public_support_queue_view.ticket_skipped') : (ticket.isPaid ? t('screens.public_support_queue_view.text_013') : t('screens.public_support_queue_view.text_014'))}</div>
          <div><b>${th('screens.public_support_queue_view.text_038')}</b> <span style="word-break:break-all;">${ticket.recipientWallet}</span></div>
          <div><b>${th('screens.public_support_queue_view.text_039')}</b> ${ticketsBefore.toString()}${th('remaining.html_public_support_queue_view.tickets_div')}
          <div><b>${th('screens.public_support_queue_view.text_040')}</b> ${paidBefore.toString()}${th('remaining.html_public_support_queue_view.tickets_div')}
          <div><b>${th('screens.public_support_queue_view.text_041')}</b> ${remainingBefore.toString()}${th('remaining.html_public_support_queue_view.tickets_div')}
          <div><b>${th('screens.public_support_queue_view.text_042')}</b> ${formatUsdCentsText(queueState.sumPaidUsdCents)} USD</div>
          <div><b>${th('screens.public_support_queue_view.text_043')}</b> ${formatUsdCentsText(ticket.payoutUsdCents)} USD</div>
          <div><b>${th('screens.public_support_queue_view.text_044')}</b> ${formatUsdCentsText(ticket.debtBeforeUsdCents)}${th('remaining.html_public_support_queue_view.usd_ahead_of_it_in_the_queue_div')}
        `;
      }
      status.textContent = t('screens.public_support_queue_view.text_022', { value1: formatSupportTicketLabel(ticket.queueId, ticket.index), value2: endpoint });
    } catch (error) {
      result.innerHTML = `<p class="meta-muted" style="margin:0;">${String(error?.message || t('screens.public_support_queue_view.text_020'))}</p>`;
      status.textContent = t('screens.public_support_queue_view.text_023', { value1: error?.message || 'unknown' });
    }
  }

  actions.querySelector('#public-queue-load')?.addEventListener('click', () => {
    void renderTicketInfo();
  });
  mainnetCheckbox?.addEventListener('change', () => {
    lastCoreState = null;
    lastEndpoint = '';
    status.textContent = t('screens.public_support_queue_view.text_024', { value1: resolveQueueEndpoint(Boolean(testDeploy && mainnetCheckbox.checked)) });
  });
  actions.querySelector('#public-queue-reset')?.addEventListener('click', () => {
    queryInput.value = '';
    result.innerHTML = `<p class="meta-muted" style="margin:0;">${th('screens.public_support_queue_view.text_045')}</p>`;
    status.textContent = t('screens.public_support_queue_view.text_006');
  });
  queryInput.addEventListener('keydown', (event) => {
    if (event.key === 'Enter') {
      event.preventDefault();
      void renderTicketInfo();
    }
  });

  content.append(card, mainnetRow, inputLabel, queryInput, actions, result, status);
  chrome?.setTopbar(createTopBar({
      title: t('screens.public_support_queue_view.text_007'),
      back: { label: '←', onClick: () => navigate('start-view') },
    }));
  screen.append(
    content,
  );

  if (queryInput.value) {
    void renderTicketInfo();
  }

  return screen;
}
