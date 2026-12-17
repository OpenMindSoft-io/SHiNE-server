import { t } from '../i18n/index.js';
// «Оформление»: тема (Авто / Светлая / Тёмная) и палитра – образцами, применяются сразу.
// Тонкая ручная настройка цветов – прежний редактор палитры.
import { createTopBar } from '../components/topbar.js';
import { iconHtml } from '../components/ui-icon.js';
import { openPaletteEditor } from '../components/palette-editor.js';
import {
  PALETTE_PRESETS, getPaletteSettings, getThemeMode, resolvePalette, resolveThemeMode, setPaletteSettings, setThemeMode,
} from '../services/theme-service.js';

export const pageMeta = { id: 'appearance-view', get title() { return t('screens.appearance_view.text_001'); } };

const THEME_MODES = () => [
  ['system', t('screens.appearance_view.text_012')],
  ['light', t('screens.appearance_view.text_013')],
  ['dark', t('screens.appearance_view.text_014')],
];

export function render({ navigate, chrome } = {}) {
  const screen = document.createElement('section');
  screen.className = 'stack appearance-screen';
  let closeEditor = null; // openPaletteEditor возвращает функцию закрытия

  chrome?.setTopbar(createTopBar({
    title: t('screens.appearance_view.text_002'),
    back: { onClick: () => navigate('settings-view') },
  }));

  // --- тема ---
  const themeTitle = document.createElement('p');
  themeTitle.className = 'nav-list__title';
  themeTitle.textContent = t('screens.appearance_view.text_003');
  const themeTabs = document.createElement('div');
  themeTabs.className = 'tabs tabs--three appearance-theme';
  themeTabs.setAttribute('role', 'radiogroup');
  themeTabs.setAttribute('aria-label', t('screens.appearance_view.text_015'));
  const themeHint = document.createElement('p');
  themeHint.className = 'meta-muted appearance-hint';
  for (const [mode, label] of THEME_MODES()) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'tab-btn';
    button.dataset.mode = mode;
    button.setAttribute('role', 'radio');
    button.textContent = label;
    button.addEventListener('click', () => {
      setThemeMode(mode);
      sync();
    });
    themeTabs.append(button);
  }

  // --- палитра ---
  const paletteTitle = document.createElement('p');
  paletteTitle.className = 'nav-list__title';
  paletteTitle.textContent = t('screens.appearance_view.text_004');
  const grid = document.createElement('div');
  grid.className = 'palette-grid';
  grid.setAttribute('role', 'radiogroup');
  grid.setAttribute('aria-label', t('screens.appearance_view.text_016'));
  const swatches = new Map();
  for (const [id, preset] of Object.entries(PALETTE_PRESETS)) {
    const button = document.createElement('button');
    button.type = 'button';
    button.className = 'palette-swatch';
    button.setAttribute('role', 'radio');
    button.setAttribute('aria-label', preset.label);
    button.innerHTML = `
      <span class="palette-swatch__sample" aria-hidden="true">
        <span class="palette-swatch__bar"></span>
        <span class="palette-swatch__bubble"></span>
        <span class="palette-swatch__dot"></span>
        <span class="palette-swatch__check">${iconHtml('check')}</span>
      </span>
      <span class="palette-swatch__label"></span>
    `;
    button.querySelector('.palette-swatch__label').textContent = preset.label;
    button.addEventListener('click', () => {
      // Выбор готовой палитры сбрасывает ручные правки – иначе выбор выглядел бы «не тем».
      setPaletteSettings({ preset: id, custom: { dark: {}, light: {} } });
      sync();
    });
    swatches.set(id, button);
    grid.append(button);
  }

  const more = document.createElement('div');
  more.className = 'nav-list';
  const customRow = document.createElement('button');
  customRow.type = 'button';
  customRow.className = 'nav-row';
  customRow.innerHTML = t('screens.appearance_view.text_009');
  customRow.addEventListener('click', () => {
    closeEditor?.();
    closeEditor = openPaletteEditor({ onClose: () => { closeEditor = null; sync(); } });
  });
  more.append(customRow);

  function sync() {
    const mode = getThemeMode();
    const resolved = resolveThemeMode(mode);
    themeTabs.querySelectorAll('.tab-btn').forEach((button) => {
      button.setAttribute('aria-checked', String(button.dataset.mode === mode));
    });
    themeHint.textContent = mode === 'system'
      ? t('screens.appearance_view.text_010', { value1: resolved === 'light' ? t('screens.appearance_view.text_005') : t('screens.appearance_view.text_006') })
      : t('screens.appearance_view.text_007');
    const settings = getPaletteSettings();
    const customized = Object.keys(settings.custom.dark).length + Object.keys(settings.custom.light).length > 0;
    swatches.forEach((button, id) => {
      // Образцы показывают ту тему, что сейчас на экране.
      const colors = resolvePalette(resolved, { preset: id, custom: { dark: {}, light: {} } });
      const sample = button.querySelector('.palette-swatch__sample');
      sample.style.setProperty('--swatch-bg', colors.background);
      sample.style.setProperty('--swatch-surface', colors.surface);
      sample.style.setProperty('--swatch-accent', colors.accent);
      sample.style.setProperty('--swatch-bubble', colors['bubble-out']);
      sample.style.setProperty('--swatch-on-accent', colors['on-accent']);
      button.setAttribute('aria-checked', String(settings.preset === id && !customized));
    });
    customRow.querySelector('.nav-row__hint').textContent = customized
      ? t('screens.appearance_view.text_011', { value1: PALETTE_PRESETS[settings.preset]?.label || settings.preset })
      : t('screens.appearance_view.text_008');
  }

  sync();
  screen.append(themeTitle, themeTabs, themeHint, paletteTitle, grid, more);
  screen.cleanup = () => {
    const close = closeEditor;
    closeEditor = null;
    close?.();
  };
  return screen;
}
