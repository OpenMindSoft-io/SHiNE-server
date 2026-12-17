import { preparePublicFile, PIECES_THRESHOLD, R2_MAX_FILE_BYTES } from './file-preparation-service.js';
import { sha256HexFromArrayBuffer, validateArweaveTxId, buildArweaveDataUrl } from './arweave-file-service.js';

export async function uploadPublicFile({file,login,storagePwd,onStatus,purpose='attachment'}) {
  if (purpose === 'avatar' && (!(file instanceof Blob) || !file.size || file.size > 10 * 1024 * 1024
    || !['image/webp', 'image/jpeg'].includes(file.type))) {
    throw new Error('Аватар должен быть оптимизированным WebP/JPEG размером до 10 МиБ');
  }
  if (!(file instanceof File) || !file.size || file.size>R2_MAX_FILE_BYTES) throw Error('Размер файла должен быть от 1 байта до 500 МиБ');
  const {estimateTurboUploadPrice,uploadFileWithTurbo}=await import('./turbo-upload-service.js');
  const {name,size,mm,pr}=await preparePublicFile(file, { includeRoot: purpose === 'avatar' || file.size > PIECES_THRESHOLD });
  const sha256 = await sha256HexFromArrayBuffer(await file.arrayBuffer());
  const price=await estimateTurboUploadPrice({login,storagePwd,byteLength:size});
  const priceText=price.credits;
  if (!window.confirm('Публичное размещение в Arweave необратимо. Оценка стоимости в кредитах Turbo — '+priceText+'. Продолжить?')) throw Error('Загрузка отменена');
  onStatus?.('Загрузка в Arweave…');
  const {id}=await uploadFileWithTurbo({login,storagePwd,file,shineType:purpose});
  if (!validateArweaveTxId(id) || !/[AEIMQUYcgkosw048]$/.test(id)) throw Error('Turbo не вернул корректный ID');
  return {v:purpose === 'avatar' ? 2 : 3,name,size,mm,sha256,pr,ar:id,uploadedAtMs:Date.now()};
}
export async function resolvePublicFileUrl({ar,gateway}={}) {
  return ar && validateArweaveTxId(ar) ? buildArweaveDataUrl({txId:ar,gateway}) : '';
}
