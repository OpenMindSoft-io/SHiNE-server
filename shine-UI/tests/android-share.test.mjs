import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import { shareText, MAX_SHARE_BYTES, MAX_SHARE_FILES } from '../js/services/share-inbox.js';
import { UPGRADE_TEST_TOPUP_SOL } from '../js/services/registration-upgrade-helpers.js';
import { profileCardHtml } from '../js/components/profile-card.js';
const read = path => fs.readFileSync(new URL('../' + path, import.meta.url), 'utf8');

test('Android shares text, URL and any file through a local POST', () => {
  const target = JSON.parse(read('manifest.webmanifest')).share_target;
  assert.equal(target.action, '/share-target');
  assert.equal(target.method, 'POST');
  assert.equal(target.enctype, 'multipart/form-data');
  assert.deepEqual(target.params.files, [{ name: 'files', accept: ['*/*'] }]);
  assert.equal(shareText({title:'Example',text:'https://example.com',url:'https://example.com'}),'Example\nhttps://example.com');
  assert.equal(shareText({text:'note',url:'https://example.com'}),'note\nhttps://example.com');
  assert.equal(MAX_SHARE_FILES, 10);
  assert.equal(MAX_SHARE_BYTES, 500*1024*1024);
});

test('worker consumes share POST and redirects to contact picker without network fetch', async () => {
  const events = {};
  let received;
  const source = read('firebase-messaging-sw.js').replace(/^import .*;\n/gm,'');
  vm.runInNewContext(source, { URL, Response, self:{registration:{scope:'https://t2.shineup.me/'},addEventListener:(name,fn)=>events[name]=fn},saveShare:async form=>{received=form; return 'local-id';} });
  const payload = new FormData(); payload.set('text','hello'); payload.append('files',new Blob(['abc']), 'file.txt');
  let response;
  events.fetch({request:{method:'POST',url:'https://t2.shineup.me/share-target',formData:async()=>payload},respondWith:p=>{response=p;}});
  const result=await response;
  assert.equal(received,payload);
  assert.equal(result.status,303);
  assert.equal(result.headers.get('location'),'https://t2.shineup.me/contacts?shine-share=local-id');
  response=null;
  events.fetch({request:{method:'GET',url:'https://t2.shineup.me/share-target'},respondWith:p=>{response=p;}});
  assert.equal(response,null);
});

test('share flow allows recipient selection but asks before leaving, and blocks navigation during sending', async () => {
  const source = read('js/services/share-flow.js').replace(/^import .*;\n/gm,'').replace(/^export /gm,'');
  const deleted=[]; const store=new Map(); let confirm=false; let asks=0;
  const location=new URL('https://t2.shineup.me/contacts?shine-share=local-id');
  const history={replaceState(_,__,url){location.href=new URL(url,location).href;},pushState(_,__,url){location.href=new URL(url,location).href;}};
  const flow=vm.runInNewContext(source+'\n({restoreShare,activateShare,chooseShareRecipient,allowShareNavigation,shareForChat,setShareSending,getPendingShare,restoreSharePath})',{URL,location,history,sessionStorage:{getItem:k=>store.get(k),setItem:(k,v)=>store.set(k,v),removeItem:k=>store.delete(k)},readShare:async id=>({id,text:'test',files:[]}),deleteShare:async id=>deleted.push(id),t:k=>k,window:{confirm(){asks++;return confirm;}}});
  assert.equal(await flow.restoreShare(),''); assert.equal(location.search,'');
  assert.equal(flow.activateShare('alice'),true);
  assert.equal(flow.allowShareNavigation('/channels'),false); assert.equal(asks,1);
  flow.chooseShareRecipient('bob@free','/chat/bob@free'); assert.equal(flow.allowShareNavigation('/chat/bob@free'),true);
  assert.equal(flow.shareForChat('bob@free').text,'test');
  flow.setShareSending(true); assert.equal(flow.allowShareNavigation('/profile'),false); assert.equal(asks,1);
  flow.setShareSending(false); confirm=true; assert.equal(flow.allowShareNavigation('/profile'),true);
  assert.equal(flow.getPendingShare(),null); assert.deepEqual(deleted,['local-id']);
});

test('profile has two equally styled friend counts and no standalone publications tile', () => {
  const html=profileCardHtml({card:{login:'test@free',stats:{friendsCount:12,closeFriendsCount:3}}});
  assert.match(html,/pf-stat-relation"><strong class="pf-stat-value">3<\/strong>/);
  assert.match(html,/pf-stat-relation"><strong class="pf-stat-value">12<\/strong>/);
  assert.doesNotMatch(read('js/pages/profile-view.js'),/data-self-profile-action="publications"/);
  assert.doesNotMatch(read('js/pages/user-profile-view.js'),/data-profile-action="publications"/);
  assert.match(read('js/pages/user-profile-list-view.js'),/remaining\.share\.user_publications/);
});

test('both devnet topups use 0.04 SOL from a shared constant',()=>{
  assert.equal(UPGRADE_TEST_TOPUP_SOL,0.04);
  assert.match(read('js/pages/registration-payment-view.js'),/TEST_TOPUP_AMOUNT_SOL = UPGRADE_TEST_TOPUP_SOL/);
  assert.match(read('js/pages/registration-upgrade-view.js'),/UPGRADE_TEST_TOPUP_SOL/);
});
