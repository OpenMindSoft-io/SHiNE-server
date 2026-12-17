import { base64ToBytes, bytesToBase58, publicKeyB64FromPkcs8Ed25519 } from './crypto-utils.js';
import { extractSeed32FromPkcs8B64 } from './client-key-utils.js';

// Ed25519/Solana keypair export: seed32 || public32, not an expanded scalar.
export async function exportStoredEd25519(pkcs8) {
  const seed = extractSeed32FromPkcs8B64(pkcs8);
  const publicBytes = base64ToBytes(await publicKeyB64FromPkcs8Ed25519(pkcs8));
  if (seed.length !== 32 || publicBytes.length !== 32) throw new Error('Invalid Ed25519 key length');
  const full = new Uint8Array(64);
  full.set(seed); full.set(publicBytes, 32);
  try {
    return { publicKey: bytesToBase58(publicBytes), shortKey: bytesToBase58(seed), fullKey: bytesToBase58(full) };
  } finally {
    seed.fill(0); full.fill(0);
  }
}
