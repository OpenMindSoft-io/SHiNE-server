// Используется только в текстовом composer личной переписки.
// Shift/Ctrl/Alt/Meta + Enter — перенос строки, а не отправка.
export function isDmSendEnter(event) {
  return event?.key === 'Enter'
    && !event.shiftKey
    && !event.ctrlKey
    && !event.altKey
    && !event.metaKey
    && !event.isComposing
    && event.keyCode !== 229;
}

// Ширина окна не отличает узкое окно ПК от телефона. iPadOS может представляться macOS.
export function isDmMobileDevice(device = globalThis.navigator) {
  return Boolean(device?.userAgentData?.mobile || /Android|iPhone|iPad|iPod/i.test(device?.userAgent)
    || (device?.platform === 'MacIntel' && device.maxTouchPoints > 1));
}

// true означает, что форма должна отправить сообщение.
export function handleDmEnter(event, input, mobile) {
  if (mobile || input.readOnly || event.key !== 'Enter' || event.isComposing || event.keyCode === 229) return false;
  if (isDmSendEnter(event)) {
    event.preventDefault();
    return true;
  }
  // Shift+Enter работает штатно. Для остальных сочетаний браузер может не вставить перенос.
  if (!event.ctrlKey && !event.altKey && !event.metaKey) return false;
  event.preventDefault();
  if (input.value.length - (input.selectionEnd - input.selectionStart) >= input.maxLength) return false;
  input.setRangeText('\n', input.selectionStart, input.selectionEnd, 'end');
  input.dispatchEvent(new Event('input', { bubbles: true }));
  return false;
}
