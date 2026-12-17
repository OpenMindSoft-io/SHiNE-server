// Никаких предположений о production при отсутствии ответа сервера.
export function parseServerEnvironment(response) {
  const p = response?.payload ?? response;
  if (response?.status !== 200 || typeof p?.testMode !== 'boolean') throw new Error('Server environment unavailable');
  const cluster = p.testMode ? 'devnet' : 'mainnet-beta';
  const protocolNamespace = p.testMode ? p.protocolNamespace : 'SHiNE';
  if (typeof protocolNamespace !== 'string' || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/.test(protocolNamespace))
    throw new Error('Invalid protocol namespace');
  if (p.protocolNamespace !== protocolNamespace || p.coreProtocol !== `${protocolNamespace}-C`)
    throw new Error('Inconsistent server protocol');
  if (p.solanaCluster !== cluster) throw new Error('Inconsistent server environment');
  return Object.freeze({ testMode: p.testMode, protocolNamespace, solanaCluster: cluster });
}

let storageEnvironment = null;
export function setStorageEnvironment(environment) { storageEnvironment = environment?.protocolNamespace ?? null; }
export function getStorageEnvironment() { return storageEnvironment ?? "unconfirmed"; }
