import {submitSignedEvent, unpackCoreContent, verifyCoreContentPair, coreHex} from './core-content.js';
import {parseAns104DataItem} from './ans104-data-item.js';
import {parseServerEnvironment} from './server-environment.js';

// Store only signed public events. One unresolved position per account and server.
async function transaction(action) {
  const db=await new Promise((resolve,reject)=>{
    const req=indexedDB.open('shine-test5511-public-outbox',1);
    req.onupgradeneeded=()=>req.result.createObjectStore('events');
    req.onsuccess=()=>resolve(req.result);
    req.onerror=()=>reject(req.error);
  });
  try {
    return await new Promise((resolve,reject)=>{
      const tx=db.transaction('events','readwrite');
      const req=action(tx.objectStore('events'));
      tx.oncomplete=()=>resolve(req.result);
      tx.onabort=()=>reject(tx.error);
    });
  } finally {db.close();}
}
function account(ws,name) {return JSON.stringify([ws.url,String(name).toLowerCase()]);}
async function send(ws,key,record) {
  const {cursor,signed}=record;
  const response=await submitSignedEvent(ws,cursor,signed);
  if(response?.status===200 || (response?.status>=400 && response.status<500)){
    await transaction(store=>{
      const req=store.get(key);
      req.onsuccess=()=>{if(req.result?.signed.hash===signed.hash)store.delete(key);};
      return req;
    });
  }
  return response;
}
export async function saveAndSubmit(ws,cursor,signed) {
  const key=account(ws,cursor.blockchainName);
  const record={cursor,signed};
  const pending=await transaction(store=>store.get(key));
  if (pending) {
    const replay=await resumePublicEvent(ws,cursor.blockchainName);
    if (replay?.status===200 && pending.signed.hash===signed.hash) return replay;
    throw Error('Проверена предыдущая отправка. Обновите историю перед новой публикацией.');
  }
  await transaction(store=>store.add(record,key));
  return send(ws,key,record);
}
export async function resumePublicEvent(ws,name) {
  const key=account(ws,name),record=await transaction(store=>store.get(key));
  if(!record)return;
  const {coreDataItem,contentDataItem}=unpackCoreContent(record.signed.bytes);
  const env=parseServerEnvironment(await ws.request('GetServerInfo', {}, 9000));
  const proof=await verifyCoreContentPair(coreDataItem,contentDataItem,parseAns104DataItem(coreDataItem).owner32,env.protocolNamespace);
  if(coreHex(proof.coreHash32)!==record.signed.hash || proof.core.blockNumber!==record.cursor.blockNumber ||
     account(ws,record.cursor.blockchainName)!==key) throw Error('Invalid public outbox');
  // Authorization of the signing key is checked by AddBlock.
  return send(ws,key,record);
}
