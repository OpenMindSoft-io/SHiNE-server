import { t } from '../i18n/index.js';
import { render as renderBlockchain } from './my-blockchain-view.js';

export const pageMeta = { id: 'my-blockchain-history-view', get title() { return t('screens.my_blockchain_history_view.text_001'); } };
export function render(context) {
  return renderBlockchain(context, { historyOnly: true });
}
