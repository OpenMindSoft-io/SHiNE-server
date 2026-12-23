import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const read = file => readFileSync(new URL('../' + file, import.meta.url), 'utf8');
test('сохранение и завершение сессии управляют автозапуском', () => {
  const state = read('js/state.js');
  const storage = new Map();
  const localStorage = { setItem: (key,value) => storage.set(key,value), removeItem: key => storage.delete(key) };
  const ctx = { localStorage };
  vm.runInNewContext(state.match(/const AUTO_START_KEY[\s\S]*?const SESSION_STORAGE_KEY[^;]+;/)[0] +
    state.slice(state.indexOf('function persistSession('),state.indexOf('\n}',state.indexOf('function clearStoredSession('))+2),ctx);
  const session = { login:'me@shine',sessionId:'id' };
  ctx.persistSession(session);
  assert.equal(storage.get('SHiNE-autoStart'),'1');
  ctx.persistSession({...session,isLocalDemo:true});
  assert.equal(storage.has('SHiNE-autoStart'),false);
  ctx.persistSession(session);
  ctx.clearStoredSession();
  assert.equal(storage.size,0);
});
test('закреплённая панель учитывает сессию, режим HTML и запуск в PWA', async () => {
  const java = read('../SHiNE-server/src/main/java/server/publichtml/PublicPage.java');
  const script = java.match(/<script type=module>([\s\S]*?)<\/script>/)[1].replace("import('/app/entry.js')",'load()');
  async function run(storage, mode='auto', standalone=false, ios=false) {
    let count = 0;
    const app = { hidden:true, dataset:{mode}, isConnected:true };
    const guest = { hidden:false };
    const handlers = {};
    await vm.runInNewContext('(async()=>{'+script+'})()', {
      document:{ getElementById:key=>key==='open-app'?app:guest }, navigator:{standalone:ios},
      window:{ addEventListener:(key,handler)=>handlers[key]=handler },
      matchMedia:query=>({matches:standalone && query==='(display-mode: standalone)'}),
      localStorage:{ getItem:key=>storage[key]??null }, load:()=>({ start:()=>count++ })
    });
    return {app,guest,handlers,starts:()=>count};
  }
  for (const storage of [{},null]) {
    const guest = await run(storage,'auto',true);
    assert.equal(guest.guest.hidden,false);
    assert.equal(guest.app.hidden,true);
    assert.equal(guest.starts(),0);
  }
  const storage = {'SHiNE-autoStart':'1'};
  for (const panel of [await run(storage),await run(storage,'manual',true),await run({'shine-ui-current-session-v1':'{}'})]) {
    assert.equal(panel.starts(),0);
    assert.equal(panel.app.hidden,false);
    assert.equal(panel.guest.hidden,true);
    await panel.app.onclick({preventDefault(){}});
    assert.equal(panel.starts(),1);
  }
  assert.equal((await run(storage,'auto',true)).starts(),1);
  assert.equal((await run(storage,'auto',false,true)).starts(),1);
  const panel = await run(storage);
  delete storage['SHiNE-autoStart'];
  panel.handlers.storage();
  assert.equal(panel.app.hidden,true);
  assert.equal(panel.guest.hidden,false);
});

test('переход ждёт данных экрана, при сбое WSS или CSS остаётся HTML', async () => {
  const index = read('index.html');
  for (const fail of ['wss','css',null]) {
    const page = { isConnected:true, remove() { this.isConnected = false; } };
    let ready = false;
    const screen = {};
    const shell = { remove() {}, querySelector:()=>screen };
    const modal = { remove() {} };
    const template = {
      documentElement:{textContent:index},
      querySelector:selector=>selector==='.app-shell'?shell:{},
      getElementById:id=>id==='modal-root'?modal:{ textContent:index.match(/id="shine-styles">([^<]+)/)[1] }
    };
    const state = { session:{login:'test@shine',sessionId:'id'},entrySettings:{} };
    const api = {
      state, hasUrlEntrySettingsOverride:()=>false, isSessionInvalidError:()=>false,
      authService:{
        reconnect(){ if (fail==='wss') throw Error(); },getServerEnvironment(){},
        resumeSession:()=>state.session,ws:{isSessionReady:()=>true}, close(){}
      }
    };
    const app = { init() {
      state.session.isServerAuthorized = true;
      screen.initialLoad = new Promise(resolve=>setImmediate(()=>{
        assert.ok(page.isConnected);
        ready = true;
        resolve();
      }));
    }};
    const context = {
      URL,window:{},location:{origin:'https://example.org'},
      fetch:async()=>({ok:true,text:async()=>index}),
      DOMParser:class { parseFromString(){return template;} },
      document:{
        getElementById:id=>id==='public-page'?page:null,querySelector:()=>({}),
        body:{append(){}}, createElement:()=>({remove(){}}),
        head:{append(link){ if (link.onload) fail==='css'?link.onerror():link.onload(); }}
      },
      load:path=>path.includes('state.js')?api:app
    };
    const source = read('app/entry.js').replace('export function start','function start').replaceAll('import(', 'load(');
    await vm.runInNewContext(source+'\nstart()',context);
    assert.equal(page.isConnected,Boolean(fail));
    assert.equal(ready,!fail);
  }
});

test('изменение размеров при показе оболочки откладывается и объединяется в один кадр', () => {
  const app = read('js/app.js');
  const frames = [], writes = [];
  let resize;
  const slot = { childElementCount: 1, offsetHeight: 0 };
  const ctx = {
    requestAnimationFrame: callback => frames.push(callback),
    ResizeObserver: class { constructor(cb) { resize = cb; } observe() {} },
    appShellEl: {style: {getPropertyValue:()=>writes.at(-1), setProperty:(_,v)=>writes.push(v)}}
  };
  vm.runInNewContext(app.slice(app.indexOf('function setShellMetricVar'),app.indexOf('function setKeyboardOffsetPx'))+
    app.slice(app.indexOf('function attachSlotHeightObserver'),app.indexOf('const topbarHeightObserver')),ctx);
  ctx.attachSlotHeightObserver(slot,'--topbar-height');
  slot.offsetHeight = 42;
  resize();
  slot.offsetHeight = 56;
  resize();
  assert.deepEqual(writes,['0px']);
  assert.equal(frames.length,1);
  frames.shift()();
  resize();
  frames.shift()();
  assert.deepEqual(writes,['0px','56px']);
});
