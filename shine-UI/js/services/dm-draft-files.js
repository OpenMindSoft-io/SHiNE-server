import { deriveAesKeyFromStoragePwd, randomBytes } from './crypto-utils.js';

const CHUNK = 4 * 1024 ** 2;
const algorithm = (id, index, iv) => ({
  name: 'AES-GCM', iv, additionalData: new TextEncoder().encode(id + ':' + index),
});

// Независимая соль на файл. Имя, тип и параметры голоса входят в зашифрованный черновик.
export async function sealDraftFile(file, password, id) {
  if (file.size > 500 * 1024 ** 2) throw new Error('DM_FILE_TOO_LARGE');
  const salt = randomBytes(16);
  const key = await deriveAesKeyFromStoragePwd(password, salt);
  const chunks = [];
  for (let offset = 0; offset < file.size; offset += CHUNK) {
    const iv = randomBytes(12);
    const plain = await file.slice(offset, offset + CHUNK).arrayBuffer();
    chunks.push(iv, new Blob([await crypto.subtle.encrypt(algorithm(id, offset, iv), key, plain)]));
  }
  return new Blob([salt, ...chunks]);
}

export async function openDraftFile(blob, meta, password, id) {
  if (blob?.size !== 16 + meta.size + 28 * Math.ceil(meta.size / CHUNK)) throw new Error('DM_FILE_INCOMPLETE');
  const key = await deriveAesKeyFromStoragePwd(password, await blob.slice(0, 16).arrayBuffer());
  const parts = [];
  let pos = 16;
  for (let offset = 0; offset < meta.size; offset += CHUNK) {
    const iv = await blob.slice(pos, pos + 12).arrayBuffer();
    const cipher = await blob.slice(pos + 12, pos + 28 + CHUNK).arrayBuffer();
    parts.push(new Blob([await crypto.subtle.decrypt(algorithm(id, offset, iv), key, cipher)]));
    pos += 28 + CHUNK;
  }
  return new File(parts, meta.name, { type: meta.type });
}
