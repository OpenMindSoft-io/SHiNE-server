import { registerUserOnSolana as registerUserOnSolanaShared } from './shine-user-pda-service.js';
import { loadSolanaWeb3 } from '../vendor/solana-web3-loader.js';
import { deriveUserPda, normalizeFullLogin } from './shine-namespace-service.js';

let solanaLibPromise = null;
function loadSolanaLib() {
  if (!solanaLibPromise) solanaLibPromise = loadSolanaWeb3();
  return solanaLibPromise;
}

function safeJson(value) {
  try {
    return JSON.stringify(value);
  } catch {
    return String(value);
  }
}

export function formatSolanaErrorDetails(error) {
  const parts = [];
  const msg = String(error?.message || error || '').trim();
  if (msg) parts.push(msg);

  const logs = error?.logs || error?.transactionLogs || error?.simulationLogs || error?.data?.logs;
  if (Array.isArray(logs) && logs.length) {
    parts.push(`Logs: ${logs.join(' | ')}`);
  }

  const errObj = error?.value?.err || error?.err || error?.data?.err;
  if (errObj) {
    parts.push(`Err: ${safeJson(errObj)}`);
  }

  if (!parts.length) return 'unknown';
  return parts.join(' :: ');
}

export function isSolanaRpcUnavailableError(error) {
  const details = formatSolanaErrorDetails(error).toLowerCase();
  return details.includes('service unavailable')
    || details.includes('503')
    || details.includes('failed to fetch')
    || details.includes('fetch failed')
    || details.includes('networkerror')
    || details.includes('network error')
    || details.includes('rpc unavailable')
    || details.includes('rpc error')
    || details.includes('failed to get info about account');
}

export function isUserAlreadyExistsSolanaError(error) {
  const details = formatSolanaErrorDetails(error);
  return details.includes('UserAlreadyExists')
    || details.includes('custom program error: 0x4')
    || details.includes('"Custom":4')
    || details.includes('"InstructionError":[2,{"Custom":4}]')
    || details.includes('Instruction 2: custom program error: 0x4');
}

export async function precheckLoginClassOnSolana() {
  throw new Error('CLASSIFY_LOGIN_DEPRECATED: новая регистрация использует namespace PDA; UI требуется обновить на этапе 10');
}

export async function checkLoginExistsOnSolana({ login, solanaEndpoint }) {
  const full = normalizeFullLogin(login);
  const solana = await loadSolanaLib();
  const connection = new solana.Connection(String(solanaEndpoint || ''), 'confirmed');
  const userPda = await deriveUserPda(full);
  const ai = await connection.getAccountInfo(userPda, 'confirmed');
  // Для type2 нужно также сверяться с отдельным серверным индексом free сертификатов;
  // отсутствие PDA НЕ является доказательством свободы логина.
  return { exists: Boolean(ai), userPda: userPda.toBase58(), solanaPdaExists: Boolean(ai) };
}

export async function registerUserOnSolana({ login, keyBundle, solanaEndpoint, accessServers, registrarSignature64 = null }) {
  return registerUserOnSolanaShared({ login, keyBundle, solanaEndpoint, accessServers, registrarSignature64 });
}
