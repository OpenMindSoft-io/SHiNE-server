import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { AuthService } from '../js/services/auth-service.js';
import {
  makeProfileRoute, makeSharedProfileRoute, makeProfileLinksRoute, makeProfileManageRoute,
  makeProfileListRoute, makeProfileChannelsRoute, makeShineChannelShortRoute, makeShineMessageRoute,
  makeShineChannelStreamRoute, makeShineChannelAboutRoute, makeShineChannelDonateRoute,
  makeShineChannelRootRoute, matchesPublicChannelName, parsePublicShineRoute,
} from '../js/services/shine-routes.js';
import { resolveShineTextLink } from '../js/services/shine-message-links.js';
import { validateNewPublicChannelAddress } from '../js/services/channel-name-rules.js';

const login = 'Aidar@shine', channel = 'Journey', root = 'stories';
const hash = 'a'.repeat(64), chain = 'Aidar@shine-002';
const build = (channelName, ordinal = 12) => ({ ownerLogin: login, channelName, messageOrdinal: ordinal });
const src = (name) => readFileSync(new URL(name, import.meta.url), 'utf8');

test('Все согласованные публичные адреса: генератор и настоящий router согласованы', async () => {
  const prior = globalThis.window;
  globalThis.window = { location: { pathname: '/' } };
  try {
    const { parseRouteFromPath } = await import('../js/router.js');
    const cases = [
      [makeShineChannelShortRoute(build(root)), 'SHiNE/Aidar@shine', 'channel-view', {ownerBlockchainName:login,channelName:root,publicChannel:true}],
      [makeShineMessageRoute(build(root)), 'SHiNE/Aidar@shine/12', 'channel-thread-view', {channelName:root,messageOrdinal:'12',publicChannel:true}],
      [makeShineChannelShortRoute(build(channel)), 'SHiNE/Aidar@shine/Journey', 'channel-view', {channelName:channel,publicChannel:true}],
      [makeShineMessageRoute(build(channel)), 'SHiNE/Aidar@shine/Journey/12', 'channel-thread-view', {channelName:channel,messageOrdinal:'12'}],
      [makeProfileRoute(login), 'SHiNE/profile/Aidar@shine', 'user', {login}],
      [makeSharedProfileRoute(login), 'SHiNE/profile/Aidar@shine', 'user', {login}],
      [makeProfileLinksRoute(login), 'SHiNE/links/Aidar@shine', 'network-view', {login}],
      [makeProfileManageRoute(login), 'SHiNE/manage/Aidar@shine', 'user-relation-manage-view', {login}],
      [makeProfileListRoute(login,'friends'), 'SHiNE/list/Aidar@shine/friends', 'user-profile-list-view', {login,kind:'friends'}],
      [makeProfileListRoute(login,'close_friends'), 'SHiNE/list/Aidar@shine/close_friends', 'user-profile-list-view', {login,kind:'close_friends'}],
      [makeProfileChannelsRoute(login), 'SHiNE/channels/Aidar@shine', 'user-profile-list-view', {login,kind:'channels_all'}],
      [makeProfileChannelsRoute(login,'owned'), 'SHiNE/channels/Aidar@shine/owned', 'user-profile-list-view', {login,kind:'channels_owned'}],
      [makeProfileListRoute(login,'channels_following'), 'SHiNE/channels/Aidar@shine/following', 'user-profile-list-view', {login,kind:'channels_following'}],
      [makeShineChannelAboutRoute(build(channel)), 'SHiNE/about/Aidar@shine/Journey', 'channel-about-view', {ownerBlockchainName:login,channelName:channel}],
      [makeShineChannelAboutRoute(build(root)), 'SHiNE/about/Aidar@shine', 'channel-about-view', {channelName:root}],
      [makeShineChannelDonateRoute(build(channel)), 'SHiNE/donate/Aidar@shine/Journey', 'channel-donate-view', {channelName:channel}],
      [makeShineChannelDonateRoute(build(root)), 'SHiNE/donate/Aidar@shine', 'channel-donate-view', {channelName:root}],
      [makeShineChannelStreamRoute(build(root)), 'SHiNE/feed/Aidar@shine/12', 'channel-view', {channelName:root,scrollToMessageOrdinal:'12'}],
      [makeShineChannelStreamRoute(build(channel)), 'SHiNE/feed/Aidar@shine/Journey/12', 'channel-view', {channelName:channel,scrollToMessageOrdinal:'12'}],
      [makeShineMessageRoute({messageBlockchainName:chain,messageBlockNumber:42}), 'SHiNE/block/Aidar@shine-002/42', 'channel-thread-view', {messageBlockchainName:chain,messageBlockNumber:'42'}],
    ];
    for (const [actual, expected, pageId, params] of cases) {
      assert.equal(actual,expected);
      for (const path of ['/'+actual, '/'+actual.replaceAll('@','%40')+'/', '/shine/'+actual.slice(6)]) {
        const route = parseRouteFromPath(path);
        assert.equal(route.pageId,pageId,path);
        for (const [k,v] of Object.entries(params)) assert.equal(route.params[k],v,path+' '+k);
      }
    }
    for (const name of ['links','manage','list','channels','profile','about','donate','feed','block','LINKS']) {
      const route = parseRouteFromPath('/SHiNE/'+login+'/'+name);
      assert.equal(route.pageId,'channel-view',name);
      assert.equal(route.params.channelName,name);
      assert.equal(parseRouteFromPath('/SHiNE/'+login+'/'+name+'/12').params.messageOrdinal,'12');
    }
    for (const [path,page,params] of [
      ['SHiNE/Prof/'+login,'user',{login}],
      ['SHiNE/'+login+'/stories','channel-view',{channelName:root}],
      ['SHiNE/'+login+'/stories/12','channel-thread-view',{channelName:root,messageOrdinal:'12'}],
      ['SHiNE/'+login+'/Journey/s/12','channel-view',{scrollToMessageOrdinal:'12'}],
      ['SHiNE/'+login+'/list/friends','user-profile-list-view',{kind:'friends'}],
      ['SHiNE/'+login+'/channels/owned','user-profile-list-view',{kind:'channels_owned'}],
      ['SHiNE/'+chain+'/42','channel-thread-view',{messageBlockchainName:chain,messageBlockNumber:'42'}],
      ['SHiNE/'+chain+'/Journey','channel-view',{ownerBlockchainName:chain,channelName:channel}],
      ['SHiNE/aidar','user',{login:'aidar'}],
      ['SHiNE/aidar/links','network-view',{login:'aidar'}],
      ['SHiNE. aidar'.replace(' ',''),'user',{login:'aidar'}],
    ]) {
      const route = parseRouteFromPath('/'+path);
      assert.equal(route.pageId,page,path);
      for (const [k,v] of Object.entries(params)) assert.equal(route.params[k],v,path);
    }
    // Private/group channel navigation keeps exact root, not a public name lookup.
    const technical = makeShineChannelRootRoute({ownerBlockchainName:chain,channelRootBlockNumber:8,channelRootBlockHash:hash});
    const privateAbout = makeShineChannelAboutRoute({ownerLogin:login,channelName:channel,channelTypeCode:100,ownerBlockchainName:chain,channelRootBlockNumber:8,channelRootBlockHash:hash});
    assert.equal(privateAbout,technical+'/about');
    assert.equal(parseRouteFromPath('/'+privateAbout).params.channelRootBlockHash,hash);
  } finally { globalThis.window = prior; }
});

test('Text links: root and named publications convert into feed; block, profile, lists and explicit feed do not', () => {
  for (const name of [root, channel, 'Links']) {
    const route = makeShineMessageRoute(build(name));
    const feed = makeShineChannelStreamRoute(build(name));
    assert.equal(resolveShineTextLink(route,{viewMode:'feed'}).route, feed);
    assert.equal(resolveShineTextLink(route,{viewMode:'thread'}).route, route);
    assert.equal(resolveShineTextLink(feed,{viewMode:'thread'}).route, feed);
  }
  for (const route of [makeProfileRoute(login),makeProfileLinksRoute(login),makeProfileChannelsRoute(login,'owned'),makeProfileListRoute(login,'friends'),makeShineMessageRoute({messageBlockchainName:chain,messageBlockNumber:42})]) {
    assert.equal(resolveShineTextLink('/'+route+'/',{viewMode:'feed'}).route,route);
  }
  assert.equal(parsePublicShineRoute(['SHiNE',login,'0']).kind,'invalid');
  assert.equal(resolveShineTextLink('SHiNE/'+login+'/Journey/12/other'),null);
  assert.equal(makeShineMessageRoute({messageBlockchainName:chain,messageBlockNumber:0}), 'SHiNE/block/'+chain+'/0');
});

test('Public name lookup ignores case but distinguishes channel type and root 0', () => {
  assert.equal(matchesPublicChannelName({channelName:'journey',channelTypeCode:1,channelRoot:{blockNumber:4}},'Journey'),true);
  assert.equal(matchesPublicChannelName({channelName:'journey',channelTypeCode:100,channelRoot:{blockNumber:4}},'Journey'),false);
  assert.equal(matchesPublicChannelName({channelName:'journey',channelTypeCode:200,channelRoot:{blockNumber:4}},'Journey'),false);
  assert.equal(matchesPublicChannelName({slug:'stories',rootBlockNumber:0},'Stories'),true);
  assert.equal(matchesPublicChannelName({slug:'stories',rootBlockNumber:7},'Stories'),false);
});

test('Original case survives actual CreateChannel body bytes; canonical slug is lowercase', async () => {
  const check=validateNewPublicChannelAddress('Links');
  assert.equal(check.ok,true);
  let frame;
  const mock={
    runLineWriteLocked: async (_key, fn)=>fn(),
    ensureChainInitializedForLineOps: async ()=>({blockchainName:chain}),
    resolveFixedLineTail: async ()=>({prevLineNumber:0,prevLineHashHex:hash,thisLineNumber:1}),
    addBlockSigned: async data=>{frame=data;return {serverLastGlobalNumber:8,serverLastGlobalHash:hash};},
    rememberLineTail: ()=>{},
  };
  await AuthService.prototype.addBlockCreateChannel.call(mock,{login,channelName:check.normalized,channelProfileTitle:'Заголовок',storagePwd:'test'});
  assert.equal(frame.channelSlug,'links');
  const bytes=new Uint8Array(frame.bodyBytes);
  assert.equal(new TextDecoder().decode(bytes.slice(45,45+bytes[44])),'Links');
});

test('profile lists use requested login and distinct public scope, never own private feed', () => {
  const js=src('../js/pages/user-profile-list-view.js');
  assert.match(js,/authService\.listUserProfileChannels\(login, mode/);
  assert.match(js,/\['owned', 'following'\]/);
  assert.doesNotMatch(js,/listSubscriptionsFeed\(/);
  // All direct links in profile and chat are delegated to route builders.
  for(const name of ['profile-view','user-profile-view','user-profile-list-view','chat-view']) {
    assert.doesNotMatch(src('../js/pages/'+name+'.js'),/navigate\(`SHiNE\//);
  }
});

test('Direct public lookup finds an exact case-insensitive name beyond the first page', async () => {
  const {findPublicChannelByName}=await import('../js/services/public-channel-route-resolution.js');
  const pages=[];
  const authService={listUserProfileChannels:async (owner,mode,limit,offset,deleted)=>{
    assert.equal(owner,login); assert.equal(mode,'owned'); assert.equal(limit,500); assert.equal(deleted,true);
    pages.push(offset);
    if(offset===0) return {channels:Array.from({length:500},(_,i)=>({ownerLogin:login,slug:'channel'+i,ownerBlockchainName:chain,rootBlockNumber:i+1,rootBlockHashHex:hash}))};
    return {channels:[{ownerLogin:'wrong@shine',slug:'journey',ownerBlockchainName:'wrong@shine-002',rootBlockNumber:3,rootBlockHashHex:hash},{ownerLogin:login,slug:'journey',ownerBlockchainName:chain,rootBlockNumber:501,rootBlockHashHex:hash}]};
  }};
  const hit=await findPublicChannelByName({authService,ownerLogin:login,channelName:'JOURNEY'});
  assert.equal(hit.rootBlockNumber,501);
  assert.deepEqual(pages,[0,500]);
  assert.equal(await findPublicChannelByName({authService,ownerLogin:login,channelName:'JOURNEY',isCurrent:()=>false}),null);
});
