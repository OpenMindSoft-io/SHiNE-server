// test5511 Core / Data. Uses the existing ANS-104 signer; no new key store or transport.
import { bytesToBase64, base64ToBytes } from './crypto-utils.js';
import { createAns104DataItem, parseAns104DataItem, verifyAns104DataItem } from './ans104-data-item.js';
import { SHINE_CORE_MAX_BLOCK_NUMBER, SHINE_CORE_LINE_PROFILE,
  SHINE_CORE_LINE_CONNECTION, SHINE_CORE_LINE_TECH } from './protocol-tags.js';

export const CORE_MAX_ITEM_BYTES = 8 * 1024 * 1024;
export const CORE_MAX_CONTENT_BYTES = CORE_MAX_ITEM_BYTES - 117;
const zero = new Uint8Array(32);
const channelTypes = new Set([10, 11, 50, 90, 92, 100, 110, 120, 130]);
const equal = (a, b) => a.length === b.length && a.every((v, i) => v === b[i]);
export const coreHex = bytes => Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
export function coreHashBytes(hex) {
  if (typeof hex !== 'string' || !/^[0-9a-f]{64}$/i.test(hex)) throw new Error('Invalid CORE hash');
  return Uint8Array.from(hex.match(/../g), b => parseInt(b, 16));
}
function bytes32(bytes) {
  if (!(bytes instanceof Uint8Array) || bytes.length !== 32) throw new Error('Expected 32 bytes');
  return bytes;
}
function integer(value, max) {
  if (!Number.isInteger(value) || value < 0 || value > max) throw new Error('Integer out of range');
  return value;
}
function timestamp64(value) {
  if (typeof value === 'number' && !Number.isSafeInteger(value)) throw new Error('Invalid timestamp');
  if (typeof value !== 'number' && typeof value !== 'bigint') throw new Error('Invalid timestamp');
  const n = BigInt(value);
  if (n < 0n || n > 0x7fffffffffffffffn) throw new Error('Invalid timestamp');
  return n;
}
const view = b => new DataView(b.buffer, b.byteOffset, b.byteLength);
const sha256 = async b => new Uint8Array(await crypto.subtle.digest('SHA-256', b));
export function encodeContent({ type, subType, version, body }) {
  if (!(body instanceof Uint8Array) || body.length > CORE_MAX_CONTENT_BYTES - 39) throw new Error('Invalid CONTENT body length');
  const out = new Uint8Array(7 + body.length), v = view(out);
  out[0] = 1;
  v.setUint16(1, integer(type, 65535)); v.setUint16(3, integer(subType, 65535)); v.setUint16(5, integer(version, 65535));
  out.set(body, 7);
  return out;
}
export function decodeContent(bytes) {
  if (!(bytes instanceof Uint8Array) || bytes.length < 39 || bytes.length > CORE_MAX_CONTENT_BYTES || bytes[0] !== 1) throw new Error('Invalid CONTENT');
  const v = view(bytes);
  return { type: v.getUint16(1), subType: v.getUint16(3), version: v.getUint16(5), body: bytes.slice(7,-32), coreHash32: bytes.slice(-32) };
}
function prefix({prevCoreHash32, blockNumber, timestamp, contentHash32, line}) {
  integer(blockNumber, SHINE_CORE_MAX_BLOCK_NUMBER);
  if ((blockNumber === 0) !== equal(bytes32(prevCoreHash32), zero) || (!blockNumber && line)) throw Error('Invalid genesis');
  const b = new Uint8Array(line ? 118 : 78), v = view(b);
  b.set([1, line ? 1 : 0]); b.set(prevCoreHash32,2); v.setInt32(34,blockNumber);
  v.setBigInt64(38,timestamp64(timestamp)); b.set(bytes32(contentHash32),46);
  if (line) {
    const code = integer(line.lineCode,2147483647), prev = integer(line.prevLineBlockNumber,SHINE_CORE_MAX_BLOCK_NUMBER);
    if (prev >= blockNumber || (code <= SHINE_CORE_MAX_BLOCK_NUMBER && prev < code) ||
        equal(bytes32(line.prevLineCoreHash32),zero)) throw Error('Invalid line');
    v.setInt32(78,code); v.setInt32(82,prev); b.set(line.prevLineCoreHash32,86);
  }
  return b;
}
export function encodeCore(core) {
  const head = prefix(core), b = new Uint8Array(core.line ? 278 : 206), n=head.length;
  if (core.signature64?.length !== 64 || equal(bytes32(core.prevCoreId32),zero) !== (core.blockNumber===0)
      || equal(bytes32(core.contentDataItemId32),zero)) throw Error('Invalid Core tail');
  b.set(head); b.set(core.signature64,n); b.set(core.prevCoreId32,n+64); b.set(core.contentDataItemId32,n+96);
  if (core.line) {
    if (equal(bytes32(core.prevLineCoreId32),zero)) throw Error('Missing line ID');
    b.set(core.prevLineCoreId32,246);
  }
  return b;
}
export function decodeCore(b) {
  if (!(b instanceof Uint8Array) || b[0]!==1 || b[1]>1 || b.length!==(b[1]?278:206)) throw Error('Invalid CORE');
  const v=view(b), n=b[1]?118:78;
  const core={prevCoreHash32:b.slice(2,34),blockNumber:v.getInt32(34),timestamp:v.getBigInt64(38),
    contentHash32:b.slice(46,78), signature64:b.slice(n,n+64),prevCoreId32:b.slice(n+64,n+96),
    contentDataItemId32:b.slice(n+96,n+128),prevLineCoreId32:b[1]?b.slice(246):null,
    line:b[1]?{lineCode:v.getInt32(78),prevLineBlockNumber:v.getInt32(82),prevLineCoreHash32:b.slice(86,118)}:null};
  encodeCore(core);
  return core;
}
const network = protocolNamespace => {
  const value = protocolNamespace;
  if (typeof value !== 'string' || !/^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$/.test(value)) throw new Error('Invalid protocol namespace');
  return value;
};
export const protocolId = b => bytesToBase64(bytes32(b)).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');
export function dataTags({type, subType, body}, number, protocolNamespace) {
  const tags=[{name:'Protocol',value:network(protocolNamespace)+'-D'},{name:'n',value:String(number)}];
  if (type===0 && subType===0) {
    if (!body[5] || body.length<6+body[5]) throw Error('Invalid HEADER');
    tags.push({name:'user',value:new TextDecoder('utf-8',{fatal:true}).decode(body.slice(6,6+body[5])).toLowerCase()});
  } else if (type===1 && [20,21].includes(subType)) {
    const i=subType===20?7+body[0]:4;
    tags.push({name:'k',value:subType===20?'reply':'replyedit'},{name:'to',value:protocolId(body.slice(i,i+32))});
  }
  return tags;
}
function parsedTags(item) {
  const bytes=item.rawTags, decoder=new TextDecoder('utf-8',{fatal:true});
  let pos=0;
  function read() {
    let n=0;
    for(let shift=0;shift<=28 && pos<bytes.length;shift+=7) {
      const x=bytes[pos++]; n+=(x&127)*2**shift;
      if (!(x&128)) return n%2 ? -(n+1)/2 : n/2;
    }
    throw Error('Invalid tag length');
  }
  function str(max) {
    const n=read();
    if(n<=0 || n>max || pos+n>bytes.length) throw Error('Invalid tag');
    const start=pos; pos+=n; return decoder.decode(bytes.subarray(start,pos));
  }
  const map=new Map();
  for(let count=read();count!==0;count=read()){
    let end;
    if(count<0){count=-count; const size=read(); end=pos+size;}
    if(count+map.size>128) throw Error('Too many tags');
    for(let j=0;j<count;j++){
      const name=str(1024);
      if(map.has(name)) throw Error('Duplicate tag');
      map.set(name,str(3072));
    }
    if(end!==undefined && end!==pos) throw Error('Avro size');
  }
  if(pos!==bytes.length || map.size!==item.tagsCount) throw Error('Invalid pair tags');
  return map;
}
function tagsMatch(item,expected) {
  const map=parsedTags(item);
  return expected.every(t=>map.get(t.name)===t.value);
}
export function coreTags(core, protocolNamespace) {
  const tags = [{ name: 'Protocol', value: network(protocolNamespace)+'-C' }, { name: 'n', value: String(core.blockNumber) }];
  if (core.line) {
    const code = core.line.lineCode;
    const special = { [SHINE_CORE_LINE_PROFILE]: 'P', [SHINE_CORE_LINE_CONNECTION]: 'C', [SHINE_CORE_LINE_TECH]: 'T' };
    if (code > SHINE_CORE_MAX_BLOCK_NUMBER && !special[code]) throw new Error('Reserved CORE line');
    tags.push({ name: 'l', value: special[code] ?? String(code) });
  }
  return tags;
}
function checkEventLine(content, core) {
  const { type, subType, version } = content;
  const header = type === 0 && subType === 0;
  if (version !== 1) throw new Error('Unsupported CONTENT version for creation');
  if (header !== (core.blockNumber === 0)) throw new Error('HEADER must be CORE #0');
  const code = core.line?.lineCode;
  if (type === 0 && !header) { if (code !== SHINE_CORE_LINE_TECH) throw new Error('Wrong TECH line'); }
  else if (type === 3) { if (code !== SHINE_CORE_LINE_CONNECTION) throw new Error('Wrong CONNECTION line'); }
  else if (type === 4) { if (code !== SHINE_CORE_LINE_PROFILE) throw new Error('Wrong PROFILE line'); }
  else if (type === 1 && channelTypes.has(subType)) { integer(code, SHINE_CORE_MAX_BLOCK_NUMBER); }
  else if (core.line !== null) throw new Error('Unexpected CORE line');
}
/** Temporary boundary for existing in-memory body factories. No Frame is constructed or signed. */
export function splitEventBody({ msgType, msgSubType, msgVersion = 1, bodyBytes }) {
  if (!(bodyBytes instanceof Uint8Array)) throw new Error('Invalid event body');
  const fixed = msgType === 3 || msgType === 4;
  const tech = msgType === 0 && msgSubType === 1;
  const channel = msgType === 1 && channelTypes.has(msgSubType);
  if (msgType === 0 && ![0, 1].includes(msgSubType)) throw new Error('Use the dedicated CORE FORK path for rotation');
  const prefix = fixed ? 40 : tech || channel ? 44 : 0;
  if (bodyBytes.length < prefix) throw new Error('Truncated event line prefix');
  let line = null;
  if (prefix) {
    const v = view(bodyBytes), offset = fixed ? 0 : 4;
    if (tech && v.getInt32(0) !== 0) throw new Error('Invalid old TECH selector');
    const code = msgType === 3 ? SHINE_CORE_LINE_CONNECTION : msgType === 4 ? SHINE_CORE_LINE_PROFILE : tech ? SHINE_CORE_LINE_TECH : v.getInt32(0);
    line = { lineCode: code, prevLineBlockNumber: v.getInt32(offset), prevLineCoreHash32: bodyBytes.slice(offset + 4, offset + 36) };
  }
  return { content: { type: msgType, subType: msgSubType, version: msgVersion, body: bodyBytes.slice(prefix) }, line };
}
export async function signCoreContentPair({ owner32, privateKey, content, prevCoreHash32, blockNumber, timestamp, line = null, prevCoreId32 = zero, prevLineCoreId32 = null, protocolNamespace }) {
  network(protocolNamespace);
  bytes32(owner32);
  checkEventLine(content, { blockNumber, line });
  const dataPrefix=encodeContent(content), contentHash32=await sha256(dataPrefix);
  const core={prevCoreHash32,blockNumber,timestamp,contentHash32,line,prevCoreId32,prevLineCoreId32};
  const coreHash32=await sha256(prefix(core));
  core.signature64=new Uint8Array(await crypto.subtle.sign('Ed25519',privateKey,coreHash32));
  const contentBytes=new Uint8Array(dataPrefix.length+32);
  contentBytes.set(dataPrefix); contentBytes.set(coreHash32,dataPrefix.length);
  const contentDataItem=await createAns104DataItem({owner32,privateKey,data:contentBytes,tags:dataTags(content,blockNumber,protocolNamespace)});
  if(contentDataItem.length>CORE_MAX_ITEM_BYTES) throw Error('Data too large');
  const contentDataItemId32=core.contentDataItemId32=await sha256(parseAns104DataItem(contentDataItem).signature);
  const coreBytes = encodeCore(core);
  const coreDataItem = await createAns104DataItem({ owner32, privateKey, data: coreBytes, tags: coreTags(core, protocolNamespace) });
  return { coreBytes, contentBytes, coreDataItem, contentDataItem, coreHash32, coreDataItemId32: await sha256(parseAns104DataItem(coreDataItem).signature), contentHash32, contentDataItemId32 };
}
/** Verifies signed pair and owner binding, not history, semantics or authorization of the owner. */
export async function verifyCoreContentPair(coreItem, contentItem, expectedOwner32, protocolNamespace = null) {
  bytes32(expectedOwner32);
  for (const item of [coreItem, contentItem]) if (!(item instanceof Uint8Array) || item.length > CORE_MAX_ITEM_BYTES) throw new Error('Invalid ANS-104 size');
  const [c, p] = await Promise.all([verifyAns104DataItem(coreItem), verifyAns104DataItem(contentItem)]);
  if (!c.signatureValid || !p.signatureValid || !equal(c.owner32, expectedOwner32) || !equal(p.owner32, expectedOwner32)) throw new Error('Invalid pair signature or owner');
  const core = decodeCore(c.data), content = decodeContent(p.data);
  // This is the canonical encoding produced by the UI. General Arweave import validation is D.
  // Offline proofs may identify either current network; server-bound callers can require one.
  const coreProtocol = parsedTags(c).get('Protocol');
  const inferredNamespace = protocolNamespace ?? (typeof coreProtocol === 'string' && coreProtocol.endsWith('-C') ? coreProtocol.slice(0,-2) : null);
  if (!tagsMatch(c,coreTags(core,inferredNamespace)) || !tagsMatch(p,dataTags(content,core.blockNumber,inferredNamespace))) throw Error('Invalid pair tags');
  const coreHash32=await sha256(prefix(core));
  const key=await crypto.subtle.importKey('raw',expectedOwner32,'Ed25519',false,['verify']);
  if(!await crypto.subtle.verify('Ed25519',key,core.signature64,coreHash32)) throw Error('Internal signature');
  if(!equal(core.contentHash32,await sha256(p.data.slice(0,-32))) || !equal(content.coreHash32,coreHash32) ||
     !equal(core.contentDataItemId32,p.dataItemIdBytes)) throw Error('Data mismatch');
  checkEventLine(content,core);
  return {core,content,coreHash32,coreDataItemId32:c.dataItemIdBytes};
}

// Внутренний контейнер совпадает с Java; проверка подписей выполняется отдельно.
export const CORE_MAX_CORE_ITEM_BYTES = 65994;
export const CORE_MAX_CONTAINER_BYTES = 4 + CORE_MAX_CORE_ITEM_BYTES + CORE_MAX_ITEM_BYTES;
function checkContainerLengths(core, content) {
  if (core < 116 || core > CORE_MAX_CORE_ITEM_BYTES || content < 116 || content > CORE_MAX_ITEM_BYTES) throw new Error('Invalid CORE/CONTENT container lengths');
}
export function packCoreContent(coreDataItem, contentDataItem) {
  if (!(coreDataItem instanceof Uint8Array) || !(contentDataItem instanceof Uint8Array)) throw new Error('Invalid DataItem bytes');
  checkContainerLengths(coreDataItem.length, contentDataItem.length);
  const out = new Uint8Array(4 + coreDataItem.length + contentDataItem.length);
  view(out).setUint32(0, coreDataItem.length);
  out.set(coreDataItem, 4); out.set(contentDataItem, 4 + coreDataItem.length);
  return out;
}
export function unpackCoreContent(bytes) {
  if (!(bytes instanceof Uint8Array) || bytes.length < 236 || bytes.length > CORE_MAX_CONTAINER_BYTES) throw new Error('Invalid CORE/CONTENT container');
  const n = view(bytes).getUint32(0);
  checkContainerLengths(n, bytes.length - 4 - n);
  return { coreDataItem: bytes.slice(4, 4 + n), contentDataItem: bytes.slice(4 + n) };
}

/** Adapter from existing semantic body factories to the wire format. */
export async function signEventContainer({ owner32, privateKey, blockNumber, prevBlockHash, timestamp, protocolNamespace, resolvePreviousId, ...event }) {
  const { content, line } = splitEventBody(event);
  const prevCoreId32=blockNumber ? await resolvePreviousId(blockNumber-1,coreHashBytes(prevBlockHash)) : zero;
  const prevLineCoreId32=line ? await resolvePreviousId(line.prevLineBlockNumber,line.prevLineCoreHash32) : null;
  const pair = await signCoreContentPair({ prevCoreId32, prevLineCoreId32, owner32, privateKey, blockNumber, prevCoreHash32: coreHashBytes(prevBlockHash), timestamp, content, line, protocolNamespace });
  return { bytes: packCoreContent(pair.coreDataItem, pair.contentDataItem), hash: coreHex(pair.coreHash32) };
}

/** Server ordinal is an index, not a signed part of CORE. */
export function readStoredLineMeta(bytes, ordinal) {
  const { coreDataItem } = unpackCoreContent(bytes);
  const { line } = decodeCore(parseAns104DataItem(coreDataItem).data);
  if (!line || !Number.isInteger(ordinal) || ordinal < 0) throw new Error('Missing line or server line ordinal');
  return { lineCode: line.lineCode > SHINE_CORE_MAX_BLOCK_NUMBER ? 0 : line.lineCode,
    prevLineNumber: line.prevLineBlockNumber, prevLineHashHex: coreHex(line.prevLineCoreHash32), lineSequence: ordinal };
}

/** On transport ambiguity retry exactly the same bytes, never re-sign. On a
 * rejection, recognize an already committed event only by exact canonical bytes. */
export async function submitSignedEvent(ws, cursor, signed) {
  const payload = { ...cursor, blockBytesB64: bytesToBase64(signed.bytes) };
  let response, uncertain = false;
  try { response = await ws.request('AddBlock', payload); }
  catch { uncertain = true; }
  if (uncertain) {
    try { response = await ws.request('AddBlock', payload); }
    catch { /* canonical read below may still resolve delivery */ }
  }
  if (response?.status === 200) return response;
  const tip = Number(response?.payload?.serverLastGlobalNumber ?? -1);
  if (uncertain || tip >= cursor.blockNumber) {
    let read;
    try { read = await ws.request('GetBlockchainBlock', { blockchainName: cursor.blockchainName, blockNumber: cursor.blockNumber }); }
    catch (error) { throw new Error('AddBlock outcome unknown; canonical read failed', { cause: error }); }
    if (read?.status === 200 && String(read.payload?.blockHash || '').toLowerCase() === signed.hash &&
        equal(base64ToBytes(read.payload?.blockBytesB64 || ''), signed.bytes)) {
      return { status: 200, payload: { serverLastGlobalNumber: cursor.blockNumber, serverLastGlobalHash: signed.hash } };
    }
    if (read?.status !== 200 && (tip >= cursor.blockNumber || read?.status !== 404)) throw new Error('AddBlock outcome unknown; canonical read unavailable');
  }
  // Even if the second request received a rejection, the first may still be in flight.
  if (uncertain) throw new Error('AddBlock outcome unknown; refresh history before retrying');
  return response;
}
