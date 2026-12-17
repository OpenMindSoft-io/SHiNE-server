import { t } from '../i18n/index.js';

// Фоны личных чатов. Новый фон — одна запись здесь, подпись в обоих словарях (screens.dm_background.<id>)
// и две картинки в img/chat-backgrounds/: для тёмной и светлой темы (вертикальные, до 250 КБ).
// id хранится у пользователей (dm-chat-prefs.js): не переименовывать. Выбор чата — только id.
// glow: сообщения и поле ввода светятся оттенком фона; flash (вместе с glow): ещё и отблески у кромки сообщений.
// Цвет микрофона (нужен каждому фону), цвета и картинки отблесков — блоки [data-dm-bg='<id>'] в styles/features/dm-background.css.
const BACKGROUNDS = [
  {
    id: 'nebula',
    get label() { return t('screens.dm_background.nebula'); },
    dark: 'img/chat-backgrounds/nebula-dark.webp',
    light: 'img/chat-backgrounds/nebula-light.webp',
  },
  {
    id: 'eclipse',
    get label() { return t('screens.dm_background.eclipse'); },
    dark: 'img/chat-backgrounds/eclipse-dark.webp',
    light: 'img/chat-backgrounds/eclipse-light.webp',
    glow: true,
  },
  {
    id: 'storm',
    get label() { return t('screens.dm_background.storm'); },
    dark: 'img/chat-backgrounds/storm-dark.webp',
    light: 'img/chat-backgrounds/storm-light.webp',
    glow: true,
    flash: true,
  },
  {
    id: 'aurora',
    get label() { return t('screens.dm_background.aurora'); },
    dark: 'img/chat-backgrounds/aurora-dark.webp',
    light: 'img/chat-backgrounds/aurora-light.webp',
    glow: true,
    flash: true,
  },
];

export function listDmChatBackgrounds() {
  return BACKGROUNDS;
}

// null – фона нет: не выбран или его убрали из приложения.
export function findDmChatBackground(id) {
  return BACKGROUNDS.find((background) => background.id === id) || null;
}

// Отдаёт обе картинки в CSS, нужную по теме выбирает .dm-bg-image. Адрес абсолютный: относительный url()
// в переменной считался бы от файла стилей.
export function paintDmChatBackground(node, background) {
  for (const theme of ['dark', 'light']) {
    if (background) node.style.setProperty(`--dm-bg-${theme}`, `url("${new URL(background[theme], document.baseURI).href}")`);
    else node.style.removeProperty(`--dm-bg-${theme}`);
  }
}
