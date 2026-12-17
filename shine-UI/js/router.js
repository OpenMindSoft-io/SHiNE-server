import { allowShareNavigation } from './services/share-flow.js';
import { parseShineRouteParts, parsePublicShineRoute } from './services/shine-routes.js';

let previousTrackedPath = '';
let currentTrackedPath = String(window.location.pathname || '').trim() || '/';
const PRETTY_PATHS = new Map([
  ['start-view', 'start'],
  ['entry-settings-view', 'entry-settings'],
  ['register-view', 'register'],
  ['registration-intro-view', 'register/welcome'],
  ['registration-choice-view', 'register/choose'],
  ['registration-success-view', 'register/success'],
  ['registration-email-view', 'register/email'],
  ['registration-licenses-view', 'register/licenses'],
  ['registration-upgrade-view', 'settings/solana-upgrade'],
  ['registration-faq-view', 'register/faq'],
  ['registration-payment-view', 'register/payment'],
  ['registration-draft-keys-view', 'register/draft-keys'],
  ['topup-view', 'topup'],
  ['devnet-topup-view', 'devnet-topup'],
  ['login-view', 'login'],
  ['login-camera-view', 'login/camera'],
  ['login-other-device-view', 'login/device'],
  ['login-password-view', 'login/password'],
  ['profile-view', 'profile'],
  ['profile-edit-view', 'profile/edit'],
  ['profiles-view', 'profiles'],
  ['messages-list', 'messages'],
  ['contact-search-view', 'contacts'],
  ['search-view', 'search'],
  ['chat-view', 'chat'],
  ['channels-list', 'channels'],
  ['add-channel-view', 'channels/new'],
  ['add-personal-public-chat-view', 'channels/new-public-chat'],
  ['channel-view', 'channel'],
  ['channel-about-view', 'channel/about'],
  ['channel-donate-view', 'channel/donate'],
  ['channel-thread-view', 'thread'],
  ['network-view', 'network'],
  ['notifications-view', 'notifications'],
  ['settings-view', 'settings'],
  ['access-keys-view', 'settings/keys'],
  ['my-blockchain-view', 'settings/blockchain'],
  ['my-blockchain-history-view', 'settings/blockchain/history'],
  ['key-rotation-view', 'settings/key-rotation'],
  ['access-servers-view', 'settings/access-servers'],
  ['settings-servers-view', 'settings/server-options'],
  ['server-settings-view', 'settings/servers'],
  ['arweave-uploads-view', 'settings/arweave-uploads'],
  ['developer-settings-view', 'settings/developer'],
  ['about-app-view', 'settings/about'],
  ['advanced-settings-view', 'settings/advanced'],
  ['trusted-device-login-settings-view', 'settings/device-login'],
  ['language-view', 'settings/language'],
  ['appearance-view', 'settings/appearance'],
  ['notification-settings-view', 'settings/notifications'],
  ['application-settings-view', 'settings/application'],
  ['app-log-view', 'settings/app-log'],
  ['pwa-diagnostics-view', 'settings/pwa-diagnostics'],
  ['startup-diagnostics-view', 'settings/startup-diagnostics'],
  ['solana-users-init-view', 'settings/solana-users-init'],
  ['solana-rpc-check-view', 'settings/solana-rpc-check'],
  ['wallet-view', 'wallet'],
  ['wallet-transfer-view', 'wallet/transfer'],
  ['wallet-swap-view', 'wallet/swap'],
  ['queue', 'quene'],
  ['device-view', 'devices'],
  ['device-session-view', 'devices'],
  ['connect-device-view', 'devices/connect'],
  ['device-pairing-view', 'devices/pairing'],
  ['device-qr-view', 'devices/qr'],
  ['device-camera-view', 'devices/camera'],
  ['show-keys-view', 'devices/keys'],
  ['remote-addblock-session-view', 'remote-addblock-session'],
]);

function looksLikeBlockchainName(value) {
  return /^.+-\d+$/.test(String(value || '').trim());
}

export const PRE_AUTH_PAGES = [
  'start-view',
  'entry-settings-view',
  'register-view',
  'registration-intro-view',
  'registration-choice-view',
  'registration-email-view',
  'registration-licenses-view',
  'registration-faq-view',
  'registration-payment-view',
  'registration-draft-keys-view',
  'topup-view',
  'devnet-topup-view',
  'login-view',
  'login-camera-view',
  'login-other-device-view',
  'login-password-view',
];

export function parseRouteFromPath(pathname = '') {
  const currentPath = String(pathname || '').trim();
  const raw = currentPath
    .replace(/^\/+/, '')
    .replace(/^index\.html$/i, '')
    .replace(/^index\.html\//i, '')
    .replace(/\/+$/, '');
  if (!raw) return { pageId: '', params: {} };

  const segments = raw.split('/').filter(Boolean);
  const pageId = segments[0] || '';
  const dynamicId = segments[1] || '';

  const decodePart = (value) => {
    try {
      return decodeURIComponent(value || '');
    } catch {
      return value || '';
    }
  };
  const isLikelyBlockNumber = (value) => /^[0-9]+$/.test(String(value || '').trim());

  const publicRoute = parsePublicShineRoute(segments);
  if (publicRoute) {
    const { kind, login, channelName, ordinal, scope, listKind, blockchainName, blockNumber } = publicRoute;
    switch (kind) {
      case 'profile': return { pageId: 'user', params: { login, fromPage: 'messages-list', section: 'profile' } };
      case 'links': return { pageId: 'network-view', params: { mode: 'keep-history', login } };
      case 'manage': return { pageId: 'user-relation-manage-view', params: { login } };
      case 'list': return { pageId: 'user-profile-list-view', params: { login, kind: listKind } };
      case 'channels': return { pageId: 'user-profile-list-view', params: { login, kind: `channels_${scope}` } };
      case 'about':
      case 'donate': return { pageId: kind === 'about' ? 'channel-about-view' : 'channel-donate-view', params: { ownerBlockchainName: login, channelName, publicChannel: true } };
      case 'channel':
      case 'feed': return { pageId: 'channel-view', params: { ownerBlockchainName: login, channelName, channelId: '', publicChannel: true, ...(kind === 'feed' ? { scrollToMessageOrdinal: ordinal } : {}) } };
      case 'publication': return { pageId: 'channel-thread-view', params: { ownerBlockchainName: login, channelName, messageOrdinal: ordinal, messageBlockHash: '', messageBlockchainName: '', channelOwnerBlockchainName: login, channelRootBlockNumber: '', channelRootBlockHash: '', publicChannel: true } };
      case 'block': return { pageId: 'channel-thread-view', params: { messageBlockchainName: blockchainName, messageBlockNumber: blockNumber, messageBlockHash: '', channelOwnerBlockchainName: '', channelRootBlockNumber: '', channelRootBlockHash: '' } };
      default: return { pageId: 'start-view', params: {} };
    }
  }

  const shineRoute = parseShineRouteParts(segments);
  if (shineRoute?.entity) {
    const shineLogin = shineRoute.entity;
    const baseOffset = Number(shineRoute.offset || 0);
    const section = decodePart(segments[baseOffset] || '').toLowerCase();
    if (!section) {
      return { pageId: 'user', params: { login: shineLogin, fromPage: 'messages-list', section: 'profile' } };
    }
    if (section === 'links') {
      return { pageId: 'network-view', params: { mode: 'keep-history', login: shineLogin } };
    }
    if (section === 'manage') {
      return { pageId: 'user-relation-manage-view', params: { login: shineLogin } };
    }
    if (section === 'list') {
      return { pageId: 'user-profile-list-view', params: { login: shineLogin, kind: decodePart(segments[baseOffset + 1] || '') } };
    }
    if (section === 'channels') {
      const sub = decodePart(segments[baseOffset + 1] || '').toLowerCase();
      return { pageId: 'user-profile-list-view', params: { login: shineLogin, kind: ['owned', 'following'].includes(sub) ? `channels_${sub}` : 'channels_all' } };
    }
    if (segments.length === baseOffset + 1 && isLikelyBlockNumber(segments[baseOffset])) {
      return {
        pageId: 'channel-thread-view',
        params: {
          messageBlockchainName: shineLogin,
          messageBlockNumber: segments[baseOffset] || '',
          messageBlockHash: '',
          channelOwnerBlockchainName: '',
          channelRootBlockNumber: '',
          channelRootBlockHash: '',
        },
      };
    }
    if (segments.length >= baseOffset + 1) {
      const ownerBlockchainName = shineLogin;
      const channelName = decodePart(segments[baseOffset] || '');
      const streamMode = decodePart(segments[baseOffset + 1] || '').toLowerCase() === 's';
      const streamOrdinal = streamMode ? decodePart(segments[baseOffset + 2] || '') : '';
      if (ownerBlockchainName && channelName && streamMode && /^[1-9][0-9]*$/.test(streamOrdinal) && segments.length === baseOffset + 3) {
        return { pageId: 'channel-view', params: { ownerBlockchainName, channelName, channelId: '', scrollToMessageOrdinal: streamOrdinal } };
      }
      const messageOrdinal = segments[baseOffset + 1] || '';
      if (ownerBlockchainName && channelName && /^[1-9][0-9]*$/.test(messageOrdinal) && segments.length === baseOffset + 2) {
        return {
          pageId: 'channel-thread-view',
          params: {
            ownerBlockchainName,
            channelName,
            messageOrdinal,
            messageBlockHash: '',
            messageBlockchainName: '',
            channelOwnerBlockchainName: ownerBlockchainName,
            channelRootBlockNumber: '',
            channelRootBlockHash: '',
          },
        };
      }
      if (ownerBlockchainName && channelName) {
        return {
          pageId: 'channel-view',
          params: { ownerBlockchainName, channelName, channelId: '' },
        };
      }
    }
  }

  if (segments.length >= 2 && looksLikeBlockchainName(segments[0])) {
    const ownerBlockchainName = decodePart(segments[0]);
    const channelName = decodePart(segments[1] || '');
    const sub = decodePart(segments[2] || '').toLowerCase();
    if (ownerBlockchainName && channelName) {
      if (sub === 'about' || sub === 'donate') {
        return {
          pageId: sub === 'donate' ? 'channel-donate-view' : 'channel-about-view',
          params: {
            ownerBlockchainName,
            channelRootBlockNumber: '',
            channelRootBlockHash: '',
            channelId: '',
            channelName,
          },
        };
      }
      return {
        pageId: 'channel-view',
        params: {
          ownerBlockchainName,
          channelName,
          channelId: '',
        },
      };
    }
  }

  if (pageId === 'chat' || pageId === 'chat-view') {
    if (decodePart(segments[2] || '').toLowerCase() === 'media') {
      return { pageId: 'chat-media-view', params: { chatId: decodePart(dynamicId) } };
    }
    return { pageId: 'chat-view', params: { chatId: dynamicId ? decodeURIComponent(dynamicId) : '' } };
  }

  if (pageId === 'start') {
    return { pageId: 'start-view', params: {} };
  }

  if (pageId === 'entry-settings') {
    return { pageId: 'entry-settings-view', params: {} };
  }

  if (pageId === 'register') {
    const sub = decodePart(segments[1] || '').toLowerCase();
    if (sub === 'welcome') return { pageId: 'registration-intro-view', params: {} };
    if (sub === 'choose') return { pageId: 'registration-choice-view', params: {} };
    if (sub === 'success') return { pageId: 'registration-success-view', params: {} };
    if (sub === 'email') return { pageId: 'registration-email-view', params: {} };
    if (sub === 'licenses') return { pageId: 'registration-licenses-view', params: {} };
    if (sub === 'faq') return { pageId: 'registration-faq-view', params: {} };
    if (sub === 'payment') return { pageId: 'registration-payment-view', params: {} };
    if (sub === 'draft-keys') return { pageId: 'registration-draft-keys-view', params: {} };
    if (sub === 'keys') return { pageId: 'register-view', params: {} };
    return { pageId: 'register-view', params: {} };
  }

  if (pageId === 'topup') {
    return { pageId: 'topup-view', params: {} };
  }

  if (pageId === 'devnet-topup') {
    return { pageId: 'devnet-topup-view', params: {} };
  }

  if (pageId === 'login') {
    const sub = decodePart(segments[1] || '').toLowerCase();
    if (sub === 'camera') return { pageId: 'login-camera-view', params: {} };
    if (sub === 'device') return { pageId: 'login-other-device-view', params: {} };
    if (sub === 'password') return { pageId: 'login-password-view', params: {} };
    return { pageId: 'login-view', params: {} };
  }

  if (pageId === 'key-storage') {
    return { pageId: 'login-view', params: {} };
  }

  if (pageId === 'profile') {
    const sub = decodePart(segments[1] || '').toLowerCase();
    if (sub === 'edit') return { pageId: 'profile-edit-view', params: {} };
    return { pageId: 'profile-view', params: {} };
  }

  if (pageId === 'profiles') {
    return { pageId: 'profile-view', params: {} }; // Multi-profile mode temporarily disabled.
  }

  if (pageId === 'messages') {
    return { pageId: 'messages-list', params: {} };
  }

  if (pageId === 'search') return { pageId: 'search-view', params: {} };

  if (pageId === 'contacts') {
    return { pageId: 'contact-search-view', params: { mode: decodePart(segments[1] || '') } };
  }

  if (pageId === 'channels') {
    const sub = decodePart(segments[1] || '').toLowerCase();
    if (sub === 'new') return { pageId: 'add-channel-view', params: {} };
    if (sub === 'new-public-chat') return { pageId: 'add-personal-public-chat-view', params: {} };
    return { pageId: 'channels-list', params: { mode: segments[1] ? decodePart(segments[1]) : '' } };
  }

  if (pageId === 'channel') {
    if (segments.length >= 5) {
      const sub = decodePart(segments[4] || '').toLowerCase();
      if (sub === 'about' || sub === 'donate') {
        return {
          pageId: sub === 'donate' ? 'channel-donate-view' : 'channel-about-view',
          params: {
            ownerBlockchainName: decodePart(segments[1]),
            channelRootBlockNumber: segments[2] || '',
            channelRootBlockHash: segments[3] || '',
            channelId: '',
          },
        };
      }
    }
    if (segments.length >= 4) {
      return {
        pageId: 'channel-view',
        params: {
          ownerBlockchainName: decodePart(segments[1]),
          channelRootBlockNumber: segments[2] || '',
          channelRootBlockHash: segments[3] || '',
          channelId: '',
        },
      };
    }
    return { pageId: 'channel-view', params: { channelId: dynamicId || '' } };
  }

  if (pageId === 'thread') {
    return {
      pageId: 'channel-thread-view',
      params: {
        messageBlockchainName: decodePart(segments[1]),
        messageBlockNumber: segments[2] || '',
        messageBlockHash: '',
        channelOwnerBlockchainName: decodePart(segments[3]),
        channelRootBlockNumber: segments[4] || '',
        channelRootBlockHash: segments[5] || '',
      },
    };
  }

  if (pageId === 'network') {
    return { pageId: 'network-view', params: { mode: segments[1] ? decodePart(segments[1]) : '' } };
  }

  if (pageId === 'notifications') {
    return { pageId: 'notifications-view', params: {} };
  }

  if (pageId === 'settings') {
    const sub = decodePart(segments[1] || '').toLowerCase();
    if (sub === 'solana-upgrade') return { pageId: 'registration-upgrade-view', params: {} };
    if (sub === 'keys') return { pageId: 'access-keys-view', params: { help: segments[2] === 'help' } };
    if (sub === 'server-options') return { pageId: 'settings-servers-view', params: {} };
    if (sub === 'access-servers') return { pageId: 'access-servers-view', params: {} };
    if (sub === 'blockchain' && decodePart(segments[2] || '').toLowerCase() === 'history') return { pageId: 'my-blockchain-history-view', params: {} };
    if (sub === 'blockchain') return { pageId: 'my-blockchain-view', params: {} };
    if (sub === 'key-rotation') return { pageId: 'key-rotation-view', params: {} };
    if (sub === 'servers') return { pageId: 'server-settings-view', params: {} };
    if (sub === 'arweave-uploads') return { pageId: 'arweave-uploads-view', params: {} };
    if (sub === 'startup-diagnostics') return { pageId: 'startup-diagnostics-view', params: {} };
    if (sub === 'developer') return { pageId: 'developer-settings-view', params: {} };
    if (sub === 'about') return { pageId: 'about-app-view', params: {} };
    if (sub === 'advanced') return { pageId: 'advanced-settings-view', params: {} };
    if (sub === 'device-login') return { pageId: 'trusted-device-login-settings-view', params: {} };
    if (sub === 'language') return { pageId: 'language-view', params: {} };
    if (sub === 'appearance') return { pageId: 'appearance-view', params: {} };
    if (sub === 'notifications') return { pageId: 'notification-settings-view', params: {} };
    if (sub === 'application') return { pageId: 'application-settings-view', params: {} };
    if (sub === 'app-log') return { pageId: 'app-log-view', params: {} };
    if (sub === 'pwa-diagnostics') return { pageId: 'pwa-diagnostics-view', params: {} };
    if (sub === 'solana-users-init') return { pageId: 'solana-users-init-view', params: {} };
    if (sub === 'solana-rpc-check') return { pageId: 'solana-rpc-check-view', params: {} };
    return { pageId: 'settings-view', params: {} };
  }

  if (pageId === 'wallet') {
    if (decodePart(segments[1] || '').toLowerCase() === 'swap') {
      return { pageId: 'wallet-swap-view', params: {} };
    }
    if (decodePart(segments[1] || '').toLowerCase() === 'transfer') {
      return { pageId: 'wallet-transfer-view', params: { recipientLogin: decodePart(segments[2] || '') } };
    }
    return { pageId: 'wallet-view', params: {} };
  }

  if (pageId === 'quene' || pageId === 'queue') {
    return { pageId: 'queue', params: {} };
  }

  if (pageId === 'devices') {
    const sub = decodePart(segments[1] || '').toLowerCase();
    if (sub === 'connect') return { pageId: 'connect-device-view', params: {} };
    if (sub === 'pairing') return { pageId: 'device-pairing-view', params: {} };
    if (sub === 'qr') return { pageId: 'device-qr-view', params: {} };
    if (sub === 'camera') return { pageId: 'device-camera-view', params: {} };
    if (sub === 'keys') return { pageId: 'show-keys-view', params: { kind: ['access', 'blockchain'].includes(decodePart(segments[2] || '').toLowerCase()) ? decodePart(segments[2]).toLowerCase() : null } };
    if (dynamicId) {
      return { pageId: 'device-session-view', params: { sessionId: decodeURIComponent(dynamicId) } };
    }
    return { pageId: 'device-view', params: {} };
  }

  if (pageId === 'remote-addblock-session') {
    return { pageId: 'remote-addblock-session-view', params: {} };
  }

  if (pageId === 'channel-donate-view' || pageId === 'channel-about-view') {
    return {
      pageId,
      params: {
        ownerBlockchainName: decodePart(segments[1]),
        channelRootBlockNumber: segments[2] || '',
        channelRootBlockHash: segments[3] || '',
        channelId: '',
      },
    };
  }

  if (pageId === 'channel-view') {
    if (segments.length >= 4) {
      return {
        pageId,
        params: {
          ownerBlockchainName: decodePart(segments[1]),
          channelRootBlockNumber: segments[2] || '',
          channelRootBlockHash: segments[3] || '',
          channelId: '',
        },
      };
    }
    return { pageId, params: { channelId: dynamicId || '' } };
  }

  if (pageId === 'channel-thread-view') {
    return {
      pageId,
      params: {
        messageBlockchainName: decodePart(segments[1]),
        messageBlockNumber: segments[2] || '',
        messageBlockHash: '',
        channelOwnerBlockchainName: decodePart(segments[3]),
        channelRootBlockNumber: segments[4] || '',
        channelRootBlockHash: segments[5] || '',
      },
    };
  }

  if (pageId === 'device-session-view') {
    return { pageId, params: { sessionId: dynamicId ? decodeURIComponent(dynamicId) : '' } };
  }

  if (pageId === 'network-view') {
    return { pageId, params: { mode: segments[1] ? decodePart(segments[1]) : '' } };
  }

  if (pageId === 'channels-list') {
    return { pageId, params: { mode: segments[1] ? decodePart(segments[1]) : '' } };
  }

  // Публичная короткая ссылка канала не содержит внутренний номер блокчейна:
  // /<login>/<channel>. Старый /<login>-001/<channel> обрабатывается выше.
  if (segments.length === 2 || (segments.length === 3 && ['about', 'donate'].includes(decodePart(segments[2] || '').toLowerCase()))) {
    const ownerBlockchainName = decodePart(segments[0] || '');
    const channelName = decodePart(segments[1] || '');
    if (ownerBlockchainName && channelName) {
      if (segments.length === 3) {
        const sub = decodePart(segments[2] || '').toLowerCase();
        return {
          pageId: sub === 'donate' ? 'channel-donate-view' : 'channel-about-view',
          params: {
            ownerBlockchainName,
            channelRootBlockNumber: '',
            channelRootBlockHash: '',
            channelId: '',
            channelName,
          },
        };
      }
      return {
        pageId: 'channel-view',
        params: { ownerBlockchainName, channelName, channelId: '' },
      };
    }
  }

  return { pageId, params: {} };
}

export function getRoute() {
  const path = window.location.pathname || '';
  // Нормализуем старые ссылки чатов также при прямом входе и Back/Forward.
  const pretty = path.replace(/^(\/(?:chat|chat-view)\/)([^/]+)/i, (_, prefix, id) => prefix + id.replace(/%40/gi, '@'));
  if (pretty !== path) {
    window.history.replaceState(window.history.state, '', pretty + window.location.search + window.location.hash);
    if (currentTrackedPath === path) currentTrackedPath = pretty;
  }
  return parseRouteFromPath(pretty);
}

export function navigate(path) {
  const cleanPath = toPrettyPath(path);
  const nextPath = cleanPath ? `/${cleanPath}` : '/';
  const fromPath = window.location.pathname;
  if (!allowShareNavigation(nextPath)) return;
  if (fromPath !== nextPath) {
    previousTrackedPath = currentTrackedPath;
    currentTrackedPath = nextPath;
  }
  if (fromPath !== nextPath) {
    // Запись помнит, откуда на неё пришли: «назад» в шапке может вернуться по истории, а не открывать страницу заново.
    window.history.pushState({ shineFrom: fromPath }, '', nextPath);
  }
  window.dispatchEvent(new PopStateEvent('popstate'));
}

// Слой поверх экрана (редактор) кладёт в историю запись с тем же адресом, чтобы «назад» закрывало его.
// Роутер разбирает такие возвраты первым: закрывает слой и не пересоздаёт экран под ним.
const historyLayers = [];
let ownLayerPops = 0;

export function openHistoryLayer(onBack) {
  const id = `${Date.now()}:${Math.random()}`;
  window.history.pushState({ ...window.history.state, shineLayer: id }, '', window.location.href);
  const layer = { onBack };
  historyLayers.push(layer);
  return {
    // Закрытие изнутри (крестик, отправка) убирает свою запись из истории.
    close() {
      const index = historyLayers.indexOf(layer);
      if (index < 0) return;
      historyLayers.splice(index, 1);
      if (window.history.state?.shineLayer === id) {
        ownLayerPops += 1;
        window.history.back();
      }
    },
  };
}

export function consumeHistoryLayerPop() {
  if (ownLayerPops > 0) {
    ownLayerPops -= 1;
    return true;
  }
  const layer = historyLayers.pop();
  if (!layer) return false;
  layer.onBack();
  return true;
}

export function toPrettyPath(path) {
  const raw = String(path || '').replace(/^\/+/, '').replace(/\/+$/, '');
  if (!raw) return '';
  const segments = raw.split('/').filter(Boolean);
  if (!segments.length) return '';
  const [head, ...tail] = segments;
  const prettyHead = PRETTY_PATHS.get(head) || head;
  // Старые вызовы навигации могут передавать %40 через encodeURIComponent.
  // Для публичных SHiNE-путей оставляем @ видимым, сохраняя остальные escape-коды.
  if (['shine', 'chat'].includes(prettyHead.toLowerCase())) {
    return [prettyHead, ...tail.map((segment) => segment.replace(/%40/gi, '@'))].join('/');
  }
  return [prettyHead, ...tail].join('/');
}

// Стрелка «назад» в шапке: если сюда пришли со страницы, которую isParent признаёт своей, – шаг по истории
// (как стек: ответ → запись → канал), иначе переход на fallback. Повторный navigate гонял бы по кругу две страницы.
export function navigateUp(isParent, fallback) {
  const from = String(window.history.state?.shineFrom || '');
  if (from && isParent(parseRouteFromPath(from), from)) {
    window.history.back();
    return;
  }
  navigate(fallback);
}

export function navigateBack() {
  if (window.history.length <= 1) return;
  window.history.back();
}

// Чужой профиль открывают из чатов, связей и каналов — подсвечиваем вкладку, откуда пришли.
let lastToolbarTab = 'messages-list';

export function resolveToolbarActive(pageId) {
  if (pageId === 'user') return lastToolbarTab;
  const tab = resolveToolbarTab(pageId);
  lastToolbarTab = tab;
  return tab;
}

function resolveToolbarTab(pageId) {
  if (
    pageId === 'messages-list'
    || pageId === 'channels-list'
    || pageId === 'network-view'
    || pageId === 'notifications-view'
    || pageId === 'profile-view'
  ) return pageId;
  if (
    pageId === 'profile-edit-view' ||
    pageId === 'profiles-view' ||
    pageId === 'wallet-view' ||
    pageId === 'wallet-transfer-view' ||
    pageId === 'wallet-swap-view' ||
    pageId === 'settings-view' ||
    pageId === 'registration-upgrade-view' ||
    pageId === 'access-keys-view' ||
    pageId === 'my-blockchain-view' ||
    pageId === 'my-blockchain-history-view' ||
    pageId === 'key-rotation-view' ||
    pageId === 'access-servers-view' ||
    pageId === 'settings-servers-view' ||
    pageId === 'developer-settings-view' ||
    pageId === 'startup-diagnostics-view' ||
    pageId === 'about-app-view' ||
    pageId === 'advanced-settings-view' ||
    pageId === 'server-settings-view' ||
    pageId === 'arweave-uploads-view' ||
    pageId === 'remote-addblock-session-view' ||
    pageId === 'device-view' ||
    pageId === 'connect-device-view' ||
    pageId === 'device-pairing-view' ||
    pageId === 'trusted-device-login-settings-view' ||
    pageId === 'device-qr-view' ||
    pageId === 'device-camera-view' ||
    pageId === 'show-keys-view' ||
    pageId === 'device-session-view' ||
    pageId === 'language-view' ||
    pageId === 'appearance-view' ||
    pageId === 'notification-settings-view' ||
    pageId === 'app-log-view' ||
    pageId === 'pwa-diagnostics-view' ||
    pageId === 'solana-users-init-view'
  ) return 'profile-view';
  if (pageId === 'chat-view' || pageId === 'chat-media-view' || pageId === 'contact-search-view') return 'messages-list';
  if (pageId === 'search-view' || pageId === 'channel-view' || pageId === 'channel-about-view' || pageId === 'channel-donate-view' || pageId === 'channel-thread-view' || pageId === 'add-channel-view' || pageId === 'add-personal-public-chat-view') return 'channels-list';
  return 'profile-view';
}

export function syncTrackedRouteHistory(pathname = '') {
  const nextPath = String(pathname || '').trim() || '/';
  if (nextPath === currentTrackedPath) return;
  previousTrackedPath = currentTrackedPath;
  currentTrackedPath = nextPath;
}

export function getPreviousTrackedPath() {
  return previousTrackedPath;
}
