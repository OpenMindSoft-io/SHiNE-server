import { t } from '../i18n/index.js';
/** В выборе тарифа счётчик не показываем: он начинается с логина. */
export function createRegistrationStepper(step, total = 4) {
  const current = Math.max(1, Math.min(total, Number(step) || 1));
  const wrapper = document.createElement('div');
  wrapper.className = 'signup-stepper';
  wrapper.setAttribute('aria-label', t('screens.registration_stepper.text_001', { value1: current, value2: total }));
  const dots = document.createElement('div');
  dots.className = 'signup-stepper__dots';
  for (let i = 1; i <= total; i += 1) {
    const dot = document.createElement('span');
    dot.className = `signup-stepper__dot${i === current ? ' is-active' : ''}${i < current ? ' is-complete' : ''}`;
    dots.append(dot);
  }
  const label = document.createElement('span');
  label.className = 'signup-stepper__label';
  label.textContent = t('screens.registration_stepper.text_002', { value1: current, value2: total });
  wrapper.append(dots, label);
  return wrapper;
}
