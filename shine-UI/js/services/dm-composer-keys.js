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
