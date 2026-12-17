// Safari (iOS) может игнорировать user-scalable=no из-за настроек доступности.
// Блокируем только попытки pinch-zoom, сохраняя одиночную прокрутку, свайпы и ввод.
export function preventPagePinchZoom(target = document) {
  const preventGesture = (event) => event.preventDefault();
  const preventMultiTouch = (event) => {
    if (event.touches?.length > 1 && event.cancelable) event.preventDefault();
  };
  target.addEventListener('gesturestart', preventGesture, { passive: false });
  target.addEventListener('gesturechange', preventGesture, { passive: false });
  target.addEventListener('touchmove', preventMultiTouch, { passive: false });
}
