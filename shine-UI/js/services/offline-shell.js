// Комплект скачивает только Service Worker. Страница ждёт окончания установки.
export async function prepareOfflineShell(build) {
  const registration = await navigator.serviceWorker.register('/firebase-messaging-sw.js', {
    scope: '/', type: 'module', updateViaCache: 'none',
  });
  const worker = registration.installing || registration.waiting || registration.active;
  if (!worker) throw new Error('OFFLINE_WORKER_UNAVAILABLE');
  if (worker.state !== 'activated') {
    await new Promise((resolve, reject) => {
      const check = () => {
        if (worker.state !== 'activated' && worker.state !== 'redundant') return;
        worker.removeEventListener('statechange', check);
        if (worker.state === 'activated') resolve();
        else reject(new Error('OFFLINE_INSTALL_FAILED'));
      };
      worker.addEventListener('statechange', check);
      check();
    });
  }
  return new Promise((resolve, reject) => {
    const channel = new MessageChannel();
    const timer = setTimeout(() => {
      channel.port1.close();
      reject(new Error('OFFLINE_WORKER_TIMEOUT'));
    }, 60_000);
    channel.port1.onmessage = ({ data }) => {
      clearTimeout(timer);
      channel.port1.close();
      if (data?.build === build && data.ready) resolve();
      else reject(new Error('OFFLINE_WORKER_NOT_READY'));
    };
    worker.postMessage({ type: 'SHINE_OFFLINE_STATUS', build }, [channel.port2]);
  });
}
