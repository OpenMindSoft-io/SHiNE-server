import { t, th } from '../i18n/index.js';
import { createTopBar } from '../components/topbar.js';

export const pageMeta = { id: 'device-camera-view', get title() { return t('screens.device_camera_view.text_001'); } };

export function render({navigate, chrome}) {
  const screen = document.createElement('section');
  screen.className = 'stack';

  chrome?.setTopbar(createTopBar({
      title: t('screens.device_camera_view.text_002'),
      back: { label: '←', onClick: () => navigate('connect-device-view') },
    }));

  const frame = document.createElement('div');
  frame.className = 'camera-shell';
  frame.innerHTML = `
    <div class="camera-placeholder">${th('screens.device_camera_view.text_003')}</div>
    <div class="camera-frame"></div>
    <div class="camera-hint">${th('screens.device_camera_view.text_004')}</div>
  `;

  screen.append(frame);
  return screen;
}
