import { t } from '../i18n/index.js';

export async function recreateHistory(auth,login,storagePwd) {
  let user=await auth.getUser(login);
  if(user.blockchainName) {
    const {resumePublicEvent}=await import('./public-outbox.js');
    const recovered=await resumePublicEvent(auth.ws,user.blockchainName);
    if(recovered?.status===200) {
      user=await auth.getUser(login);
      const {publishPendingBlocks}=await import('./block-publication-service.js');
      void publishPendingBlocks({ws:auth.ws,login,storagePwd,blockchainName:user.blockchainName});
    }
  }
  if (!user.requiresHeaderRecreation || user.serverLastGlobalNumber!==-1) return;
  const tr=k=>t(`screens.history_reset.${k}`);
  const dialog=document.createElement('dialog');
  dialog.style.cssText='max-width:min(92vw,29rem);max-height:90dvh;overflow:auto;border:0;border-radius:20px;padding:1.35rem;color:inherit;background:var(--surface,Canvas)';
  const form=document.createElement('form');
  form.className='stack'; dialog.append(form);
  function add(tag,text) {
    const el=document.createElement(tag); el.textContent=text; form.append(el); return el;
  }
  add('h2',tr('title')); add('strong',login); add('p',tr('body'));
  for(const [id,key] of [[1,'primary'],[0,'alternative']]){
    const label=add('label','');
    label.style.cssText='display:block;font-size:1.05rem;font-weight:650;padding:.75rem;border:1px solid currentColor;border-radius:12px';
    const radio=document.createElement('input');
    Object.assign(radio,{type:'radio',name:'kind',value:String(id),required:true});
    label.append(radio,document.createTextNode(' '+tr(key)));
    const detail=document.createElement('small'); detail.textContent=tr(`${key}_detail`);
    detail.style.cssText='display:block;font-weight:400;margin:.4rem 0 0 1.5rem';
    label.append(detail);
  }
  add('p',tr('immutable'));
  for(const [name,id] of [['CC BY-NC 4.0','Xtym3vUAyt7OgFBINBh1ene-5360Ah76c6D-O9ywxVE'],['SHiNE-CDL 1.0','Q6mC26N5J1I2oudliGa-e-TTKjoQLigpXh7yH9EXjro']]){
    Object.assign(add('a',name),{href:'https://arweave.net/'+id,target:'_blank',rel:'noopener noreferrer'});
  }
  const accept=document.createElement('input'); Object.assign(accept,{type:'checkbox',required:true});
  add('label',' '+tr('agree')).prepend(accept);
  const status=add('p',''); status.setAttribute('role','alert');
  const submit=add('button',tr('submit')); submit.className='primary-btn'; submit.type='submit';
  document.body.append(dialog); dialog.showModal();
  try {
    await new Promise((resolve,reject)=>{
      dialog.oncancel=()=>reject(Error(tr('failed')));
      form.onsubmit=async e=>{
        e.preventDefault();
        if(submit.disabled || !form.reportValidity()) return;
        submit.disabled=true;
        const accountType=Number(new FormData(form).get('kind'));
        try {
          await auth.ensureBlockchainHeader(login,storagePwd,{accountType,previousAccounts:[]});
          const current=await auth.getUser(login);
          if(!(current.serverLastGlobalNumber>=0) || current.requiresHeaderRecreation) throw Error(tr('failed'));
          resolve();
        } catch(error) { status.textContent=error.message || tr('failed'); submit.disabled=false; }
      };
    });
  } finally { dialog.remove(); }
}
