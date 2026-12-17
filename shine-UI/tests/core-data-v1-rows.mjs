import fs from 'node:fs';
import {createHash} from 'node:crypto';
import {unpackCoreContent} from '../js/services/core-content.js';
import {parseAns104DataItem} from '../js/services/ans104-data-item.js';
const hex=b=>Buffer.from(b).toString('hex');
const hash=b=>createHash('sha256').update(b).digest('hex');
export const vectors=fs.readFileSync(new URL('../../docs/Blockchain/vectors/core-data-v1.b64',import.meta.url),'utf8').trim().split('\n').map((r,i)=>{
  const pair=unpackCoreContent(Buffer.from(r,'base64'));
  const c=parseAns104DataItem(pair.coreDataItem),d=parseAns104DataItem(pair.contentDataItem);
  return [String(i),hex(c.owner32),hex(c.data),hash(c.data.slice(0,c.data[1]?118:78)),hex(d.data),hash(d.data.slice(0,-32)),hex(c.raw),hash(c.signature),hex(d.raw),hash(d.signature)];
});
