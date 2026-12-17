import { NETWORKS } from '../../SHiNE-viewer/network.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { parseServerEnvironment } from '../js/services/server-environment.js';
import { coreTags } from '../js/services/core-content.js';
const read = p => fs.readFileSync(new URL('../../'+p, import.meta.url), 'utf8');
test('GetServerInfo: protocol namespace selects Core/Data and registration App', () => {
  for (const [testMode,solanaCluster,protocolNamespace] of [[true,'devnet','test5511'],[true,'devnet','test5512'],[false,'mainnet-beta','SHiNE']]) {
    const payload={testMode,solanaCluster,protocolNamespace,coreProtocol:`${protocolNamespace}-C`};
    const env=parseServerEnvironment({status:200,payload});
    assert.equal(coreTags({blockNumber:0},env.protocolNamespace)[0].value, `${protocolNamespace}-C`);
    assert.throws(()=>parseServerEnvironment({status:200,payload:{...payload,testMode:!testMode}}));
    assert.throws(()=>parseServerEnvironment({status:200,payload:{...payload,coreProtocol:'wrong-C'}}));
  }
  assert.throws(()=>parseServerEnvironment({status:200,payload:{testMode:false,solanaCluster:'mainnet-beta',protocolNamespace:'test5511',coreProtocol:'test5511-C'}}));
  assert.throws(()=>parseServerEnvironment({status:200,payload:{solanaCluster:'mainnet-beta'}}));
  assert.throws(()=>coreTags({blockNumber:0}));
  assert.throws(()=>coreTags({blockNumber:0},'bad namespace'));
});
test('Server and Viewer use the configured protocol namespace', () => {
  const server=read('SHiNE-server/shine-server-config/src/main/java/utils/config/ServerEnvironment.java');

  const esp=read('ESP32/esp32/ESP32-S3-Touch-AMOLED-2.16/main-device/shine_registration_signer/certificate_v1.h');
  assert.match(server,/PRODUCTION_PROTOCOL_NAMESPACE = "SHiNE"/); assert.match(server,/blockchain.protocolNamespace/);
  assert.equal(NETWORKS.mainnet.ns,'SHiNE'); assert.equal(NETWORKS.test.ns,'test5511');
  assert.match(esp,/avroString\(a,"SHiNE"\)/);
});
