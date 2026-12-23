import { t } from '../i18n/index.js';
import { iconHtml } from './ui-icon.js';
import { isDmChatMuted, setDmChatMuted } from '../services/dm-chat-prefs.js';
import { showToast } from '../services/channels-ux.js';

export function createDmMuteMenuItem(chatId, { iconClass = '', onChange = null } = {}) {
  const muted = isDmChatMuted(chatId);
  return {
    label: muted ? t('screens.dm_mute_menu.text_001') : t('screens.dm_mute_menu.text_002'),
    iconHtml: iconHtml(muted ? 'bell' : 'bell-off', false, iconClass),
    action: () => {
      setDmChatMuted(chatId, !muted);
      showToast(muted ? t('screens.dm_mute_menu.text_003') : t('screens.dm_mute_menu.text_004'), { timeoutMs: 1400 });
      onChange?.(!muted);
    },
  };
}
