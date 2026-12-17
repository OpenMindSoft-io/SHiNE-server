import test from 'node:test';
import assert from 'node:assert/strict';
import {writeFileSync,readFileSync} from 'node:fs';
import {createPrivateKey,createPublicKey} from 'node:crypto';
import {signCoreContentPair,verifyCoreContentPair,decodeCore,coreTags,dataTags,packCoreContent,protocolId} from '../js/services/core-content.js';
import {createAns104DataItem} from '../js/services/ans104-data-item.js';
const pkcs8=Buffer.from('302e020100300506032b657004220420'+'00'.repeat(32),'hex');
const owner32=new Uint8Array(createPublicKey(createPrivateKey({key:pkcs8,format:'der',type:'pkcs8'})).export({format:'der',type:'spki'}).subarray(-32));
const privateKey=await crypto.subtle.importKey('pkcs8',pkcs8,'Ed25519',false,['sign']);
const app='SHiNE', zero=new Uint8Array(32), ascii=s=>new TextEncoder().encode(s);
const h={type:0,subType:0,version:1,body:Uint8Array.of(...ascii('SHiNE'),10,...ascii('Ivan@shine'),1,0,0,0,0,...owner32)};
const rows=[];
test('server protocol namespace controls both signed tags',async()=>{
  const pair=await signCoreContentPair({owner32,privateKey,content:h,prevCoreHash32:zero,
    blockNumber:0,timestamp:1700000000,protocolNamespace:'test5512'});
  assert.equal(coreTags(decodeCore(pair.coreBytes),'test5512')[0].value,'test5512-C');
  assert.equal(dataTags(h,0,'test5512')[0].value,'test5512-D');
  await verifyCoreContentPair(pair.coreDataItem,pair.contentDataItem,owner32,'test5512');
  await assert.rejects(verifyCoreContentPair(pair.coreDataItem,pair.contentDataItem,owner32,'SHiNE'));
});
async function append(content,prev,lineRoot) {
  const blockNumber=rows.length;
  const line=lineRoot?{lineCode:0,prevLineBlockNumber:rows.indexOf(lineRoot),prevLineCoreHash32:lineRoot.coreHash32}:null;
  const pair=await signCoreContentPair({owner32,privateKey,content,prevCoreHash32:prev?.coreHash32??zero,
    blockNumber,timestamp:1700000000+blockNumber,line,prevCoreId32:prev?.coreDataItemId32??zero,
    prevLineCoreId32:lineRoot?.coreDataItemId32??null,protocolNamespace:app});
  rows.push(pair);
  assert.equal(pair.coreBytes.length,line?278:206);
  const proof=await verifyCoreContentPair(pair.coreDataItem,pair.contentDataItem,owner32,app);
  assert.deepEqual(proof.coreHash32,pair.coreHash32);
  assert.deepEqual(proof.content.body,content.body);
  return pair;
}
test('HEADER, POST, REPLY, EDIT_REPLY and next POST',async()=>{
  const header=await append(h);
  assert.equal(dataTags(h,0,app)[2].value,'ivan@shine');
  const post={type:1,subType:10,version:1,body:Uint8Array.of(0,1,65)};
  const first=await append(post,header,header);
  const reply={...post,subType:20,body:Uint8Array.of(10,...ascii('Ivan@shine'),0,1,0,0,0,1,...first.coreHash32,0,1,66)};
  const response=await append(reply,first);
  assert.equal(dataTags(reply,2,app)[3].value,protocolId(first.coreHash32));
  const edit={...post,subType:21,body:Uint8Array.of(0,0,0,2,...response.coreHash32,0,1,67)};
  const updated=await append(edit,response);
  assert.equal(dataTags(edit,3,app)[2].value,'replyedit');
  const last=await append(post,updated,first);
  assert.deepEqual(decodeCore(last.coreBytes).prevLineCoreId32,first.coreDataItemId32);
  if(process.env.WRITE_CORE_DATA_VECTOR)writeFileSync(process.env.WRITE_CORE_DATA_VECTOR,rows.map(r=>Buffer.from(packCoreContent(r.coreDataItem,r.contentDataItem)).toString('base64')).join('\n')+'\n');
  assert.deepEqual(rows.map(r=>Buffer.from(packCoreContent(r.coreDataItem,r.contentDataItem)).toString('base64')),
    readFileSync(new URL('../../docs/Blockchain/vectors/core-data-v1.b64',import.meta.url),'utf8').trim().split('\n'));
  const tags=coreTags(decodeCore(first.coreBytes),app);
  const sign=(data,tags)=>createAns104DataItem({data,tags,owner32,privateKey});
  for(const i of [1,34,46,118,214]){
    const b=first.coreBytes.slice(); b[i]^=2;
    await assert.rejects(verifyCoreContentPair(await sign(b,tags),first.contentDataItem,owner32,app));
  }
  await assert.rejects(verifyCoreContentPair(await sign(first.coreBytes,[...tags,tags[0]]),first.contentDataItem,owner32,app));
  await verifyCoreContentPair(await sign(first.coreBytes,[...tags,{name:'future',value:'x'}]),first.contentDataItem,owner32,app);
  await assert.rejects(verifyCoreContentPair(first.coreDataItem,first.contentDataItem,zero,app));
  assert.throws(()=>decodeCore(first.coreBytes.slice(0,206)));
});

test('outbox survives ambiguous AddBlock and clears only after acknowledgement',async()=>{
  // In-memory IndexedDB double, no network or private keys in the outbox.
  const db=new Map();
  globalThis.indexedDB={open(){
    const req={result:{close(){},transaction(){
      const tx={objectStore(){
        const run=fn=>{const r={};queueMicrotask(()=>{r.result=fn();r.onsuccess?.();queueMicrotask(()=>tx.oncomplete());});return r;};
        return {add:(obj,key)=>run(()=>db.set(key,structuredClone(obj))),get:key=>run(()=>db.get(key)),delete:key=>run(()=>db.delete(key))};
      }};return tx;
    }}};
    queueMicrotask(()=>req.onsuccess());return req;
  }};
  try{
    const {saveAndSubmit,resumePublicEvent}=await import('../js/services/public-outbox.js');
    const r=rows[0], bytes=packCoreContent(r.coreDataItem,r.contentDataItem);
    const signed={bytes,hash:Buffer.from(r.coreHash32).toString('hex')};
    const ws={url:'test',request:async()=>{throw Error('offline')}};
    const cursor={blockchainName:'Ivan@shine-001',blockNumber:0};
    await assert.rejects(saveAndSubmit(ws,cursor,signed),/unknown/);
    assert.equal(db.size,1);
    let count=0;
    ws.request=async(op,payload)=>{
      if(op==='GetServerInfo')return {status:200,payload:{testMode:false,protocolNamespace:'SHiNE',coreProtocol:'SHiNE-C',solanaCluster:'mainnet-beta'}};
      count++;
      assert.equal(op,'AddBlock');
      assert.equal(payload.blockBytesB64,Buffer.from(bytes).toString('base64'));
      return {status:200};
    };
    await resumePublicEvent(ws,cursor.blockchainName);
    await resumePublicEvent(ws,cursor.blockchainName);
    assert.equal(count,1);assert.equal(db.size,0);
  }finally{delete globalThis.indexedDB;}
});
