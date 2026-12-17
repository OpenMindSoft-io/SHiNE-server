import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { KeyRotationClient } from '../js/services/key-rotation-service.js';
import { packCoreContent, unpackCoreContent, verifyCoreContentPair, coreHex } from '../js/services/core-content.js';
const rows=fs.readFileSync(new URL('../../docs/Blockchain/vectors/core-content-v1.tsv',import.meta.url),'utf8').trim().split('\n').slice(1).map(x=>x.split('\t'));
const h=x=>Buffer.from(x,'hex');
const b64=x=>Buffer.from(x).toString('base64');
const key=await crypto.subtle.importKey('pkcs8',Buffer.concat([h('302e020100300506032b657004220420'),Buffer.alloc(32,42)]),{name:'Ed25519'},true,['sign']);
const owner=Buffer.from((await crypto.subtle.exportKey('jwk',key)).x,'base64url');
const stored=rows.map(r=>({blockHash:r[3],blockBytesB64:b64(packCoreContent(h(r[6]),h(r[8])))}));
for (const cutoff of [0,2,7]) test(`M5 FORK at #${cutoff}: test5511 rejects before signing`,async()=>{
  const calls=[];
  const client=new KeyRotationClient({getServerEnvironment:async()=>({testMode:true,protocolNamespace:"test5511"}),ws:{ws:{},connectionGeneration:1,async request(op,p){
    if(op==='GetBlockchainBlock'){assert.equal(p.blockchainName,'Alice-001');return {status:200,payload:stored[p.blockNumber]};}
    assert.equal(op,'KeyRotationAddBlock');calls.push(p);return {status:200,payload:{}};
  }}});
  const rotation={forkFromBlock:cutoff,sourceBlockchainName:'Alice-001',sourceTipBlock:7,oldBlockchainKey:b64(h(rows[0][1])),newBlockchainKey:b64(owner),forkFromHash:rows[cutoff][3],sourceTipHash:rows[7][3],createdAtMs:1700000010000,reasonCode:3,comment:'  test\r\nFORK  '};
  const args={rotation,newBundle:{blockchainPair:{publicKeyB64:b64(owner),privateKey:key}}};
  await assert.rejects(client.copyCandidateChain(args),/KEY_ROTATION_DISABLED/);
  assert.deepEqual(calls,[]);
});
