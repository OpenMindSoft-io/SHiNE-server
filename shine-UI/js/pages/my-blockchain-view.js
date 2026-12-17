import { formatDateTime } from '../i18n/format.js';
import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';
import { authService } from '../state.js';
import { KeyRotationClient } from '../services/key-rotation-service.js';
import { inspectBlockchainDataItem } from '../services/blockchain-entry-inspector.js';
import { makeProfileRoute, makeShineChannelRoute, makeShineMessageRoute } from '../services/shine-routes.js';
import { actionErrorText } from '../services/ui-error-texts.js';

export const pageMeta = { id: 'my-blockchain-view', get title() { return t('screens.my_blockchain_view.text_001'); } };

const PROFILE_LABELS = () => new Map([
  ['first_name', t('screens.my_blockchain_view.text_108')],
  ['last_name', t('screens.my_blockchain_view.text_109')],
  ['address', t('screens.my_blockchain_view.text_110')],
  ['web', t('screens.my_blockchain_view.text_111')],
  ['phone', t('screens.my_blockchain_view.text_112')],
  ['about', t('screens.my_blockchain_view.text_113')],
  ['spiritual_path', t('screens.my_blockchain_view.text_114')],
  ['account_role', t('screens.my_blockchain_view.text_115')],
  ['shine', t('screens.my_blockchain_view.text_116')],
  ['gender', t('screens.my_blockchain_view.text_117')],
  ['ava', t('screens.my_blockchain_view.text_118')],
]);

const CONNECTION_LABELS = () => new Map([
  [10, [t('screens.my_blockchain_view.text_119'), t('screens.my_blockchain_view.text_120')]],
  [11, [t('screens.my_blockchain_view.text_121'), t('screens.my_blockchain_view.text_122')]],
  [14, [t('screens.my_blockchain_view.text_123'), t('screens.my_blockchain_view.text_124')]],
  [15, [t('screens.my_blockchain_view.text_125'), t('screens.my_blockchain_view.text_126')]],
  [20, [t('screens.my_blockchain_view.text_127'), t('screens.my_blockchain_view.text_128')]],
  [21, [t('screens.my_blockchain_view.text_129'), t('screens.my_blockchain_view.text_130')]],
  [30, [t('screens.my_blockchain_view.text_131'), t('screens.my_blockchain_view.text_132')]],
  [31, [t('screens.my_blockchain_view.text_133'), t('screens.my_blockchain_view.text_134')]],
  [40, [t('screens.my_blockchain_view.text_135'), t('screens.my_blockchain_view.text_136')]],
  [41, [t('screens.my_blockchain_view.text_137'), t('screens.my_blockchain_view.text_138')]],
  [50, [t('screens.my_blockchain_view.text_139'), t('screens.my_blockchain_view.text_140')]],
  [51, [t('screens.my_blockchain_view.text_141'), t('screens.my_blockchain_view.text_142')]],
  [52, [t('screens.my_blockchain_view.text_143'), t('screens.my_blockchain_view.text_144')]],
  [53, [t('screens.my_blockchain_view.text_145'), t('screens.my_blockchain_view.text_146')]],
  [54, [t('screens.my_blockchain_view.text_147'), t('screens.my_blockchain_view.text_148')]],
  [55, [t('screens.my_blockchain_view.text_149'), t('screens.my_blockchain_view.text_150')]],
  [60, [t('screens.my_blockchain_view.text_151'), t('screens.my_blockchain_view.text_152')]],
  [61, [t('screens.my_blockchain_view.text_153'), t('screens.my_blockchain_view.text_154')]],
  [70, [t('screens.my_blockchain_view.text_155'), t('screens.my_blockchain_view.text_156')]],
  [71, [t('screens.my_blockchain_view.text_157'), t('screens.my_blockchain_view.text_158')]],
  [74, [t('screens.my_blockchain_view.text_159'), t('screens.my_blockchain_view.text_160')]],
  [75, [t('screens.my_blockchain_view.text_161'), t('screens.my_blockchain_view.text_162')]],
  [80, [t('screens.my_blockchain_view.text_163'), t('screens.my_blockchain_view.text_164')]],
  [81, [t('screens.my_blockchain_view.text_165'), t('screens.my_blockchain_view.text_166')]],
]);

const STATUS_LABELS = () => new Map([
  [10, t('screens.my_blockchain_view.text_167')],
  [20, t('screens.my_blockchain_view.text_168')],
  [30, t('screens.my_blockchain_view.text_169')],
  [100, t('screens.my_blockchain_view.text_170')],
  [110, t('screens.my_blockchain_view.text_171')],
  [120, t('screens.my_blockchain_view.text_172')],
  [130, t('screens.my_blockchain_view.text_173')],
  [140, t('screens.my_blockchain_view.text_174')],
  [150, t('screens.my_blockchain_view.text_175')],
]);

const FORK_REASON_LABELS = () => new Map([
  [1, t('screens.my_blockchain_view.text_176')],
  [2, t('screens.my_blockchain_view.text_177')],
  [3, t('screens.my_blockchain_view.text_178')],
  [4, t('screens.my_blockchain_view.text_179')],
]);

function shortHash(value) {
  const text = String(value || '');
  return text.length > 18 ? `${text.slice(0, 9)}…${text.slice(-7)}` : text;
}

function formatDate(ms) {
  try {
    return formatDateTime(new Date(Number(ms) || 0));
  } catch {
    return '';
  }
}

function previewText(value) {
  const rows = String(value || '')
    .replace(/\r\n/g, '\n')
    .replace(/\r/g, '\n')
    .split('\n')
    .slice(0, 3)
    .map((row) => row.trim())
    .filter(Boolean);
  return rows.join('  ');
}

function profileValueLabel(key, value) {
  const clean = String(value || '').trim();
  if (key === 'account_role') {
    if (clean === 'primary') return t('screens.my_blockchain_view.text_030');
    if (clean === 'non_voting') return t('screens.my_blockchain_view.text_031');
  }
  if (key === 'shine') {
    if (clean === 'shining' || clean === 'yes') return t('screens.my_blockchain_view.text_032');
    if (clean === 'not_interested') return t('screens.my_blockchain_view.text_033');
    if (clean === 'unknown') return t('screens.my_blockchain_view.text_034');
  }
  if (key === 'gender') {
    if (clean === 'male') return t('screens.my_blockchain_view.text_035');
    if (clean === 'female') return t('screens.my_blockchain_view.text_036');
    if (clean === 'unknown') return t('screens.my_blockchain_view.text_037');
  }
  if (key === 'ava') return t('screens.my_blockchain_view.text_038');
  return clean;
}

function targetText(target) {
  if (!target) return '';
  const login = String(target.toLogin || '').trim();
  const block = Number(target.toBlockNumber);
  if (login && Number.isInteger(block) && block >= 0) return t('screens.my_blockchain_view.text_072', { value1: login, value2: block });
  if (Number.isInteger(block) && block >= 0) return t('screens.my_blockchain_view.text_073', { value1: block });
  return login || '';
}

function channelNameText(lineCode, channelNames) {
  const code = Number(lineCode);
  if (!Number.isInteger(code) || code < 0) return '';
  const known = channelNames.get(code);
  if (known) return `«${known}»`;
  if (code === 0) return '«stories»';
  return `#${code}`;
}

function channelLabel(lineCode, channelNames) {
  const name = channelNameText(lineCode, channelNames);
  return name ? t('screens.my_blockchain_view.text_074', { value1: name }) : t('screens.my_blockchain_view.text_039');
}

function lineTextKindLabel(subType) {
  if (subType === 100) return t('screens.my_blockchain_view.text_040');
  if (subType === 110) return t('screens.my_blockchain_view.text_041');
  if (subType === 120) return t('screens.my_blockchain_view.text_042');
  if (subType === 130) return t('screens.my_blockchain_view.text_043');
  return t('screens.my_blockchain_view.text_044');
}

function describeEntry(item, inspection, channelNames) {
  if (!inspection?.frame) {
    return {
      title: t('screens.my_blockchain_view.text_075', { value1: item.msgType, value2: item.msgSubType }),
      detailTitle: t('screens.my_blockchain_view.text_076', { value1: item.msgType, value2: item.msgSubType }),
      text: '',
      attachmentsCount: 0,
    };
  }
  const { frame } = inspection;
  const body = frame.body || {};
  const type = Number(frame.type);
  const subType = Number(frame.subType);

  if (type === 0 && subType === 0) {
    return { title: t('screens.my_blockchain_view.text_002'), detailTitle: t('screens.my_blockchain_view.text_045'), text: body.login ? t('screens.my_blockchain_view.text_077', { value1: body.login }) : '', attachmentsCount: 0 };
  }
  if (type === 0 && subType === 1) {
    const displayName = String(body.channelMeta?.title || body.channelName || '').trim() || `#${frame.blockNumber}`;
    return {
      title: t('screens.my_blockchain_view.text_078', { value1: displayName }),
      detailTitle: t('screens.my_blockchain_view.text_046'),
      text: String(body.channelMeta?.description || '').trim(),
      attachmentsCount: 0,
    };
  }
  if (type === 0 && subType === 2) {
    const reason = FORK_REASON_LABELS().get(Number(body.reasonCode)) || t('screens.my_blockchain_view.text_079', { value1: body.reasonCode ?? '—' });
    return {
      title: t('screens.my_blockchain_view.text_080', { value1: reason }),
      detailTitle: t('screens.my_blockchain_view.text_047'),
      text: String(body.comment || '').trim(),
      attachmentsCount: 0,
    };
  }

  if (type === 1 && [10, 100, 110, 120, 130].includes(subType)) {
    const kind = lineTextKindLabel(subType);
    const preview = previewText(body.text) || (body.attachmentsCount ? t('screens.my_blockchain_view.text_081', { value1: body.attachmentsCount }) : t('screens.my_blockchain_view.text_048'));
    return {
      title: t('screens.my_blockchain_view.text_082', { value1: kind, value2: channelLabel(body.line?.lineCode, channelNames), value3: preview }),
      detailTitle: t('screens.my_blockchain_view.text_083', { value1: kind, value2: channelLabel(body.line?.lineCode, channelNames) }),
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }
  if (type === 1 && subType === 11) {
    const preview = previewText(body.text) || (body.attachmentsCount ? t('screens.my_blockchain_view.text_084', { value1: body.attachmentsCount }) : t('screens.my_blockchain_view.text_049'));
    return {
      title: t('screens.my_blockchain_view.text_085', { value1: preview }),
      detailTitle: t('screens.my_blockchain_view.text_050'),
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }
  if (type === 1 && subType === 20) {
    const preview = previewText(body.text) || (body.attachmentsCount ? t('screens.my_blockchain_view.text_086', { value1: body.attachmentsCount }) : t('screens.my_blockchain_view.text_051'));
    return {
      title: t('screens.my_blockchain_view.text_087', { value1: targetText(body.target), value2: preview }),
      detailTitle: t('screens.my_blockchain_view.text_088', { value1: targetText(body.target) }),
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }
  if (type === 1 && subType === 21) {
    const preview = previewText(body.text) || (body.attachmentsCount ? t('screens.my_blockchain_view.text_089', { value1: body.attachmentsCount }) : t('screens.my_blockchain_view.text_052'));
    return {
      title: t('screens.my_blockchain_view.text_090', { value1: preview }),
      detailTitle: t('screens.my_blockchain_view.text_053'),
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }
  if (type === 1 && subType === 30) {
    const preview = previewText(body.text) || t('screens.my_blockchain_view.text_067');
    return {
      title: t('screens.my_blockchain_view.text_091', { value1: targetText(body.target), value2: preview }),
      detailTitle: t('screens.my_blockchain_view.text_092', { value1: targetText(body.target) }),
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }
  if (type === 1 && subType === 50) {
    const preview = previewText(body.text) || t('screens.my_blockchain_view.text_068');
    return {
      title: t('screens.my_blockchain_view.text_093', { value1: channelLabel(body.line?.lineCode, channelNames), value2: preview }),
      detailTitle: t('screens.my_blockchain_view.text_094', { value1: targetText(body.target) }),
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }
  if (type === 1 && subType === 90) {
    const channelName = channelNameText(body.line?.lineCode, channelNames);
    const title = String(body.channelMeta?.title || '').trim();
    const description = previewText(body.channelMeta?.description || '');
    const changed = [title ? t('screens.my_blockchain_view.text_095', { value1: title }) : '', (body.channelMeta?.avatarAr || body.channelMeta?.avatarPr) ? t('screens.my_blockchain_view.text_054') : '', description ? t('screens.my_blockchain_view.text_096', { value1: description }) : ''].filter(Boolean).join(' · ');
    return {
      title: t('screens.my_blockchain_view.text_097', { value1: channelName ? ` ${channelName}` : '', value2: changed ? ` · ${changed}` : '' }),
      detailTitle: t('screens.my_blockchain_view.text_098', { value1: channelName ? ` ${channelName}` : '' }),
      text: String(body.channelMeta?.description || ''),
      attachmentsCount: 0,
    };
  }
  if (type === 1 && subType === 92) {
    return {
      title: t('screens.my_blockchain_view.text_099', { value1: channelNameText(body.line?.lineCode, channelNames) ? ` ${channelNameText(body.line?.lineCode, channelNames)}` : '' }),
      detailTitle: t('screens.my_blockchain_view.text_055'),
      text: '',
      attachmentsCount: 0,
    };
  }

  if (type === 2 && (subType === 1 || subType === 2)) {
    const action = subType === 1 ? t('screens.my_blockchain_view.text_056') : t('screens.my_blockchain_view.text_057');
    return { title: `${action} · ${targetText(body.target)}`, detailTitle: action, text: '', attachmentsCount: 0 };
  }

  if (type === 3) {
    const connection = CONNECTION_LABELS().get(subType);
    const action = connection?.[0] || t('screens.my_blockchain_view.text_100', { value1: subType });
    const target = targetText(body.target);
    return { title: `${action}${target ? ` · ${target}` : ''}`, detailTitle: connection?.[1] || t('screens.my_blockchain_view.text_069'), text: '', attachmentsCount: 0 };
  }

  if (type === 4 && subType === 1) {
    const key = String(body.key || '').trim();
    const label = PROFILE_LABELS().get(key) || key || t('screens.my_blockchain_view.text_070');
    const value = profileValueLabel(key, body.value);
    return {
      title: key === 'ava' ? t('screens.my_blockchain_view.text_058') : t('screens.my_blockchain_view.text_101', { value1: label, value2: previewText(value) || '—' }),
      detailTitle: t('screens.my_blockchain_view.text_102', { value1: label }),
      text: key === 'ava' ? '' : String(value || ''),
      attachmentsCount: 0,
    };
  }

  if (type === 5) {
    const action = STATUS_LABELS().get(subType) || t('screens.my_blockchain_view.text_103', { value1: subType });
    const preview = previewText(body.text);
    return {
      title: `${action} · ${targetText(body.target)}${preview ? `: ${preview}` : ''}`,
      detailTitle: action,
      text: String(body.text || ''),
      attachmentsCount: Number(body.attachmentsCount || 0),
    };
  }

  return {
    title: t('screens.my_blockchain_view.text_104', { value1: type, value2: subType }),
    detailTitle: t('screens.my_blockchain_view.text_105', { value1: type, value2: subType }),
    text: '',
    attachmentsCount: 0,
  };
}

function targetBlockchainName(target) {
  const login = String(target?.toLogin || '').trim();
  const fork = Number(target?.toForkNumber);
  if (!login || !Number.isInteger(fork) || fork < 1 || fork > 999) return '';
  return `${login}-${String(fork).padStart(3, '0')}`;
}

function buildInternalAction({ inspection, blockchainName, login }) {
  const frame = inspection?.frame;
  const body = frame?.body || {};
  const type = Number(frame?.type);
  const subType = Number(frame?.subType);
  if (type === 0 && subType === 1 && body.channelName) {
    const route = makeShineChannelRoute({ ownerBlockchainName: blockchainName, channelName: body.channelName });
    return route ? { label: t('screens.my_blockchain_view.text_003'), route } : null;
  }
  if (type === 1 && [10, 20, 50, 100, 110, 120, 130].includes(subType)) {
    const route = makeShineMessageRoute({ messageBlockchainName: blockchainName, messageBlockNumber: frame.blockNumber });
    return route ? { label: subType === 20 ? t('screens.my_blockchain_view.text_059') : t('screens.my_blockchain_view.text_060'), route } : null;
  }
  if (type === 1 && [11, 21].includes(subType) && Number.isInteger(Number(body.target?.toBlockNumber))) {
    const route = makeShineMessageRoute({ messageBlockchainName: blockchainName, messageBlockNumber: Number(body.target.toBlockNumber) });
    return route ? { label: subType === 11 ? t('screens.my_blockchain_view.text_061') : t('screens.my_blockchain_view.text_062'), route } : null;
  }
  if ((type === 1 && subType === 30) || type === 2 || type === 5) {
    const targetBch = targetBlockchainName(body.target);
    if (!targetBch) return null;
    const route = makeShineMessageRoute({ messageBlockchainName: targetBch, messageBlockNumber: body.target.toBlockNumber });
    return route ? { label: t('screens.my_blockchain_view.text_004'), route } : null;
  }
  if (type === 4) {
    const route = makeProfileRoute(login);
    return route ? { label: t('screens.my_blockchain_view.text_005'), route } : null;
  }
  return null;
}

function addDetailRow(container, label, value, { code = false } = {}) {
  const clean = String(value ?? '').trim();
  if (!clean) return;
  const row = document.createElement('div');
  row.className = 'my-blockchain-entry__detail-row';
  const name = document.createElement('span');
  name.className = 'my-blockchain-entry__detail-key';
  name.textContent = label;
  const content = document.createElement(code ? 'code' : 'span');
  content.className = 'my-blockchain-entry__detail-value';
  content.textContent = clean;
  row.append(name, content);
  container.append(row);
}

function addTargetRows(container, target, fallbackLogin = '') {
  if (!target) return;
  const login = String(target.toLogin || fallbackLogin || '').trim();
  if (login) addDetailRow(container, t('screens.my_blockchain_view.text_012'), login);
  if (Number.isInteger(Number(target.toForkNumber))) addDetailRow(container, t('screens.my_blockchain_view.text_013'), target.toForkNumber);
  if (Number.isInteger(Number(target.toBlockNumber))) addDetailRow(container, t('screens.my_blockchain_view.text_014'), `#${target.toBlockNumber}`);
  if (target.toBlockHash) addDetailRow(container, t('screens.my_blockchain_view.text_015'), target.toBlockHash, { code: true });
}

function createEntryCard({ item, inspection, parseError, channelNames, blockchainName, login, navigate }) {
  const frame = inspection?.frame;
  const description = describeEntry(item, inspection, channelNames);
  const card = document.createElement('article');
  card.className = 'card my-blockchain-entry';

  const head = document.createElement('div');
  head.className = 'my-blockchain-entry__head';
  const copy = document.createElement('div');
  copy.className = 'my-blockchain-entry__copy';
  const title = document.createElement('div');
  title.className = 'my-blockchain-entry__title';
  title.textContent = `#${item.blockNumber} · ${description.title}`;
  title.title = title.textContent;
  const meta = document.createElement('div');
  meta.className = 'my-blockchain-entry__meta meta-muted';
  meta.textContent = `${formatDate(item.timestampMs)} · hash ${shortHash(item.blockHash)}`;
  copy.append(title, meta);

  const toggle = document.createElement('button');
  toggle.type = 'button';
  toggle.className = 'ui-button my-blockchain-entry__toggle';
  toggle.setAttribute('aria-expanded', 'false');
  toggle.setAttribute('aria-label', t('screens.my_blockchain_view.text_106', { value1: item.blockNumber }));
  const triangle = document.createElement('span');
  triangle.className = 'my-blockchain-entry__triangle';
  triangle.setAttribute('aria-hidden', 'true');
  toggle.append(triangle);
  head.append(copy, toggle);

  const details = document.createElement('div');
  details.className = 'my-blockchain-entry__details';
  details.hidden = true;

  const detailTitle = document.createElement('strong');
  detailTitle.className = 'my-blockchain-entry__detail-title';
  detailTitle.textContent = description.detailTitle;
  details.append(detailTitle);

  if (description.text) {
    const fullText = document.createElement('div');
    fullText.className = 'my-blockchain-entry__full-text';
    fullText.textContent = description.text;
    details.append(fullText);
  }
  if (description.attachmentsCount > 0) {
    const attachments = document.createElement('div');
    attachments.className = 'my-blockchain-entry__attachments meta-muted';
    attachments.textContent = description.attachmentsCount === 1 ? t('screens.my_blockchain_view.text_063') : t('screens.my_blockchain_view.text_107', { value1: description.attachmentsCount });
    details.append(attachments);
  }

  const action = buildInternalAction({ inspection, blockchainName, login });
  const actions = document.createElement('div');
  actions.className = 'my-blockchain-entry__actions';
  if (action) {
    const open = document.createElement('button');
    open.type = 'button';
    open.className = 'text-btn my-blockchain-entry__action';
    open.textContent = action.label;
    open.addEventListener('click', () => navigate(action.route));
    actions.append(open);
  }
  if (inspection?.arweaveUrl) {
    const arweave = document.createElement('a');
    arweave.className = 'my-blockchain-entry__action my-blockchain-entry__external';
    arweave.href = inspection.arweaveUrl;
    arweave.target = '_blank';
    arweave.rel = 'noopener noreferrer';
    arweave.textContent = t('screens.my_blockchain_view.text_006');
    actions.append(arweave);
  }
  if (inspection?.contentDataItemId) {
    const content = document.createElement('a');
    content.className = 'my-blockchain-entry__action my-blockchain-entry__external';
    content.href = `https://arweave.net/${inspection.contentDataItemId}`;
    content.target = '_blank';
    content.rel = 'noopener noreferrer';
    content.textContent = t('screens.my_blockchain_view.content_arweave_link');
    actions.append(content);
  }
  if (actions.childElementCount) details.append(actions);

  const info = document.createElement('div');
  info.className = 'my-blockchain-entry__detail-grid';
  const effectiveType = frame ? `${frame.type}/${frame.subType} · v${frame.version}` : `${item.msgType}/${item.msgSubType} · v${item.msgVersion}`;
  addDetailRow(info, t('screens.my_blockchain_view.text_016'), effectiveType);
  addDetailRow(info, t('screens.my_blockchain_view.text_017'), `#${item.blockNumber}`);
  addDetailRow(info, t('screens.my_blockchain_view.text_018'), formatDate(item.timestampMs));
  addDetailRow(info, t('screens.my_blockchain_view.text_019'), item.blockHash, { code: true });
  if (inspection?.dataItemId) addDetailRow(info, 'CORE DataItem ID', inspection.dataItemId, { code: true });
  if (inspection?.contentDataItemId) addDetailRow(info, 'CONTENT DataItem ID', inspection.contentDataItemId, { code: true });

  const body = frame?.body || {};
  if (body.line) {
    if (Number.isInteger(Number(body.line.lineCode))) addDetailRow(info, t('screens.my_blockchain_view.text_020'), `#${body.line.lineCode}`);
    if (Number.isInteger(body.line.lineSequence)) addDetailRow(info, t('screens.my_blockchain_view.text_021'), body.line.lineSequence);
  }
  if (body.kind === 'profile') {
    addDetailRow(info, t('screens.my_blockchain_view.text_022'), body.key);
    addDetailRow(info, t('screens.my_blockchain_view.text_023'), body.value, { code: body.key === 'ava' });
  }
  if (body.kind === 'create_channel') {
    addDetailRow(info, t('screens.my_blockchain_view.text_024'), body.channelName);
    addDetailRow(info, t('screens.my_blockchain_view.text_025'), `${body.channelType} · v${body.channelTypeVersion}`);
  }
  if (body.kind === 'fork') {
    addDetailRow(info, 'Fork point', `#${body.forkPointBlockNumber}`);
    addDetailRow(info, t('screens.my_blockchain_view.text_026'), `#${body.parentTipBlockNumber}`);
    addDetailRow(info, t('screens.my_blockchain_view.text_027'), body.discardedBlocksCount);
  }
  if (body.target) addTargetRows(info, body.target, (frame?.type === 1 && [11, 21].includes(Number(frame?.subType))) ? login : '');
  if (!body.target && item.toLogin) {
    addTargetRows(info, {
      toLogin: item.toLogin,
      toForkNumber: item.toForkNumber,
      toBlockNumber: item.toBlockNumber,
      toBlockHash: item.toBlockHash,
    });
  }
  if (parseError) addDetailRow(info, t('screens.my_blockchain_view.text_028'), parseError);
  details.append(info);

  toggle.addEventListener('click', () => {
    const expanded = toggle.getAttribute('aria-expanded') !== 'true';
    toggle.setAttribute('aria-expanded', String(expanded));
    details.hidden = !expanded;
    card.classList.toggle('is-expanded', expanded);
  });

  card.append(head, details);
  return card;
}

export function render({ navigate, chrome }, { historyOnly = false } = {}) {
  const screen = document.createElement('section');
  screen.className = 'stack my-blockchain-screen';
  chrome?.setTopbar(createTopBar({
    title: historyOnly ? t('screens.my_blockchain_view.text_064') : t('screens.my_blockchain_view.text_065'),
    back: { label: '←', onClick: () => navigate(historyOnly ? 'my-blockchain-view' : 'settings-view') },
  }));

  if (!historyOnly) {
    const intro = document.createElement('div');
    intro.className = 'card stack';
    const historyButton = document.createElement('button');
    historyButton.type = 'button';
    historyButton.className = 'nav-row';
    historyButton.textContent = t('screens.my_blockchain_view.text_007');
    historyButton.addEventListener('click', () => navigate('my-blockchain-history-view'));
    const filesButton = document.createElement('button');
    filesButton.type = 'button';
    filesButton.className = 'nav-row';
    filesButton.textContent = t('screens.my_blockchain_view.text_008');
    filesButton.addEventListener('click', () => navigate('arweave-uploads-view'));
    const remoteButton = document.createElement('button');
    remoteButton.type = 'button';
    remoteButton.className = 'nav-row';
    remoteButton.textContent = t('screens.my_blockchain_view.text_009');
    remoteButton.addEventListener('click', () => navigate('remote-addblock-session-view'));
    const serversButton = document.createElement('button');
    serversButton.type = 'button';
    serversButton.className = 'nav-row';
    serversButton.textContent = t('screens.settings_view.text_013');
    serversButton.addEventListener('click', () => navigate('settings-servers-view'));
    intro.append(historyButton, filesButton, remoteButton, serversButton);
    screen.append(intro);
    return screen;
  }

  const list = document.createElement('div');
  list.className = 'stack my-blockchain-list';
  list.hidden = false;
  screen.append(list);
  const more = document.createElement('button');
  more.type = 'button';
  more.className = 'secondary-btn';
  more.textContent = t('screens.my_blockchain_view.text_010');
  more.hidden = true;
  screen.append(more);

  const client = new KeyRotationClient(authService);
  const channelNames = new Map([[0, 'stories']]);
  let channelsLoaded = false;
  let before = null;
  let loading = false;
  let disposed = false;
  let loadSeq = 0;

  async function ensureChannelNames(login) {
    if (channelsLoaded || !login) return;
    channelsLoaded = true;
    try {
      const payload = await authService.listUserProfileChannels(login, 'owned', 500, 0, true);
      if (disposed) return;
      for (const row of Array.isArray(payload?.channels) ? payload.channels : []) {
        const root = Number(row?.rootBlockNumber);
        if (!Number.isInteger(root) || root < 0) continue;
        const name = String(row?.displayName || row?.slug || '').trim();
        if (name) channelNames.set(root, name);
      }
    } catch {
      // Имена каналов улучшают подписи, но их отсутствие не мешает читать сам сырой блок.
    }
  }

  async function load(reset = false) {
    if (loading || disposed) return;
    loading = true;
    more.disabled = true;
    const seq = ++loadSeq;
    if (reset) {
      list.innerHTML = '';
      before = null;
    }
    try {
      const data = await client.getMyBlockchain({ beforeBlock: before, limit: 50, includeBlockBytes: true });
      if (disposed || seq !== loadSeq) return;
      await ensureChannelNames(String(data.login || '').trim());
      if (disposed || seq !== loadSeq) return;

      if (reset) {
        const head = document.createElement('div');
        head.className = 'card stack';
        head.innerHTML = `<strong>${escapeHtml(data.blockchainName || '—')}</strong><span class="meta-muted">${th('remaining.html_my_blockchain_view.last_block')}${Number(data.tipBlockNumber ?? -1)} · ${shortHash(data.tipBlockHash)}</span>`;
        list.append(head);
      }

      const rows = await Promise.all((data.blocks || []).map(async (item) => {
        if (!item?.blockBytesB64) return { item, inspection: null, parseError: t('screens.my_blockchain_view.text_066') };
        try {
          const inspection = await inspectBlockchainDataItem(item.blockBytesB64, item.thisLineNumber);
          const body = inspection?.frame?.body;
          if (inspection?.frame?.type === 0 && inspection?.frame?.subType === 1) {
            const root = Number(inspection.frame.blockNumber);
            const name = String(body?.channelMeta?.title || body?.channelName || '').trim();
            if (Number.isInteger(root) && root >= 0 && name) channelNames.set(root, name);
          }
          return { item, inspection, parseError: '' };
        } catch (error) {
          return { item, inspection: null, parseError: String(error?.message || error || t('screens.my_blockchain_view.text_071')) };
        }
      }));
      if (disposed || seq !== loadSeq) return;

      for (const row of rows) {
        list.append(createEntryCard({
          ...row,
          channelNames,
          blockchainName: String(data.blockchainName || '').trim(),
          login: String(data.login || '').trim(),
          navigate,
        }));
      }

      before = data.nextBeforeBlock;
      more.hidden = before == null;
      if (!(data.blocks || []).length && reset) {
        const empty = document.createElement('div');
        empty.className = 'card';
        empty.textContent = t('screens.my_blockchain_view.text_011');
        list.append(empty);
      }
    } catch (error) {
      if (disposed || seq !== loadSeq) return;
      const err = document.createElement('div');
      err.className = 'card';
      err.textContent = actionErrorText(t('screens.my_blockchain_view.text_029'), error);
      list.append(err);
    } finally {
      if (seq === loadSeq) {
        loading = false;
        more.disabled = false;
      }
    }
  }

  more.addEventListener('click', () => void load(false));
  void load(true);
  screen.cleanup = () => {
    if (disposed) return;
    disposed = true;
    loadSeq += 1;
  };
  return screen;
}

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"]/g, (char) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[char]));
}
