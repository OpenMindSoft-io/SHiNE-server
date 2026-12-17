// Настройки этого устройства (не аккаунта): звук сообщений и т. п. Хранятся в localStorage;
// в приватном режиме живут до закрытия вкладки.
const STORAGE_KEY = 'shine-device-prefs-v1';
export const DEVICE_PREFS_EVENT = 'shine-device-prefs-updated';

let memory = null;

function readAll() {
  if (memory) return memory;
  try {
    const raw = JSON.parse(localStorage.getItem(STORAGE_KEY) || '{}');
    memory = raw && typeof raw === 'object' && !Array.isArray(raw) ? raw : {};
  } catch {
    memory = {};
  }
  return memory;
}

export function getDevicePref(name, fallback) {
  const value = readAll()[name];
  return value === undefined ? fallback : value;
}

export function setDevicePref(name, value) {
  const all = { ...readAll(), [name]: value };
  memory = all;
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(all));
  } catch {
    // Нет места или приватный режим – настройка действует до перезагрузки.
  }
  window.dispatchEvent(new CustomEvent(DEVICE_PREFS_EVENT, { detail: { name, value } }));
}
