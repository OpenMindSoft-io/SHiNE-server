// Экран V4 использует ту же модель/состояние/фильтры, что и V3.
import { pageMeta, renderExplorer } from '../network-explorer/network-view.js';
export { pageMeta };
export function render(context = {}) {
  return renderExplorer(context, { canvas: true });
}
