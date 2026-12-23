/** Solana JSON-RPC transport. Network selection belongs to the connected SHiNE server. */
import { t } from '../i18n/index.js';

let sessionAvailable;
export function setWalletSessionCheck(check) { sessionAvailable = check; }
export function requireWalletConnection() {
  if (globalThis.navigator?.onLine === false || sessionAvailable?.() === false) throw new Error(t('storage.online'));
}

export const DEVNET_FAUCET_RPC = 'https://api.devnet.solana.com';
let cluster = '';
export function setSolanaCluster(value) {
  const next = String(value || '').toLowerCase();
  if (!next) { cluster = ''; return; }
  if (next !== 'devnet' && next !== 'mainnet-beta' && next !== 'testnet') throw new Error(`Unsupported server Solana cluster: ${value}`);
  cluster = next;
}
export function getSolanaCluster() { return cluster; }
export function makeSolanaExplorerTxUrl(signature, endpoint = '') {
  const cleanSignature = String(signature || '').trim();
  if (!cleanSignature) return '';
  const configured = getSolanaCluster();
  const source = String(endpoint || '').trim().toLowerCase();
  const network = configured || (source.includes('devnet') ? 'devnet' : source.includes('testnet') ? 'testnet' : 'mainnet-beta');
  const url = new URL(`https://explorer.solana.com/tx/${encodeURIComponent(cleanSignature)}`);
  if (network !== 'mainnet-beta') url.searchParams.set('cluster', network);
  return url.toString();
}
export function rpcEndpointFromShineHttp(httpBase) {
  const base = String(httpBase || '').trim();
  if (!/^https?:\/\//i.test(base)) throw new Error('SHiNE server HTTP address is unavailable');
  return `${base.replace(/\/+$/, '')}/solana-rpc`;
}
export async function confirmSolanaTransactionHttp(connection, signature, {
  lastValidBlockHeight = null, commitment = 'confirmed', timeoutMs = 90_000,
} = {}) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    const response = await connection.getSignatureStatuses([signature], { searchTransactionHistory: true });
    const status = response?.value?.[0];
    if (status?.err) throw new Error(`Solana transaction failed: ${JSON.stringify(status.err)}`);
    if (status && (status.confirmationStatus === 'finalized' ||
        (commitment !== 'finalized' && status.confirmationStatus === 'confirmed'))) return signature;
    if (lastValidBlockHeight != null) {
      const height = await connection.getBlockHeight('confirmed');
      if (height > lastValidBlockHeight) throw new Error(`Solana transaction expired: ${signature}`);
    }
    await new Promise((resolve) => setTimeout(resolve, 1800));
  }
  throw new Error(`Solana transaction confirmation timed out: ${signature}`);
}
export async function sendAndConfirmSolanaHttp(connection, transaction, signers) {
  requireWalletConnection();
  const latest = await connection.getLatestBlockhash('confirmed');
  transaction.recentBlockhash = latest.blockhash;
  if (!transaction.feePayer && signers?.[0]) transaction.feePayer = signers[0].publicKey;
  transaction.sign(...signers);
  const signature = await connection.sendRawTransaction(transaction.serialize(), { skipPreflight: false });
  await confirmSolanaTransactionHttp(connection, signature, { lastValidBlockHeight: latest.lastValidBlockHeight });
  return signature;
}
