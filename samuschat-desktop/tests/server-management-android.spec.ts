import { test, expect } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { mkdirSync, writeFileSync } from 'node:fs';
import path from 'node:path';

test('USB: configura servidor, organiza canal, cria cargo e modera com confirmação',async({request},info)=>{
  const serial=process.env.SAMUSCHAT_ANDROID_SERIAL;
  test.skip(!serial,'Requires an explicitly selected USB phone and the isolated validation application');
  test.setTimeout(480000);expect(serial).toMatch(/^[A-Za-z0-9_-]+$/);
  const adbPath=path.resolve('../.android-sdk/platform-tools/adb.exe'), app='com.samuschat.validation';
  const adb=(...args:string[])=>execFileSync(adbPath,['-s',serial!,...args],{encoding:'utf8',timeout:25000});
  const decode=(s:string)=>s.replace(/&quot;/g,'"').replace(/&apos;/g,"'").replace(/&amp;/g,'&').replace(/&#10;/g,'\n');
  const nodes=()=>{try{if(!adb('shell','uiautomator','dump','--compressed','/sdcard/samus-management.xml').includes('dumped to:'))return[];return[...adb('shell','cat','/sdcard/samus-management.xml').matchAll(/<node\b([^>]+)>/g)].map(m=>Object.fromEntries([...m[1].matchAll(/([\w-]+)="([^"]*)"/g)].map(a=>[a[1],decode(a[2])])));}catch{return[];}};
  const center=(node:Record<string,string>)=>{const b=node.bounds.match(/\d+/g)!.map(Number);return[(b[0]+b[2])>>1,(b[1]+b[3])>>1];};
  const tapNode=(node:Record<string,string>)=>{const[x,y]=center(node);adb('shell','input','tap',String(x),String(y));};
  async function tap(text:string,scroll=false){let node:Record<string,string>|undefined;
    if(text==='Histórico')for(let i=0;i<4&&!nodes().some(n=>n.text===text);i++){const anchor=nodes().find(n=>n.text==='Moderação'||n.text==='Cargos');const y=anchor?center(anchor)[1]:280;adb('shell','input','swipe','650',String(y),'140',String(y),'250');}
    for(let attempt=0;attempt<(scroll?9:1);attempt++){node=nodes().find(n=>n.text===text||n['content-desc']===text);if(node)break;if(scroll)adb('shell','input','swipe','550','1150','550','550','250');}
    await expect.poll(()=>{const matches=nodes().filter(n=>n.text===text||n['content-desc']===text);node=matches.find(n=>n.clickable==='true')??matches.at(-1);return!!node;},{timeout:20000,intervals:[500]}).toBe(true);tapNode(node!);
  }
  async function fill(index:number,value:string){let field:Record<string,string>|undefined;await expect.poll(()=>{field=nodes().filter(n=>n.class==='android.widget.EditText')[index];return!!field;},{timeout:20000}).toBe(true);tapNode(field!);adb('shell','input','keyevent','123');for(let n=0;n<Math.min((field!.text??'').length,120);n++)adb('shell','input','keyevent','67');adb('shell','input','text',value);adb('shell','input','keyevent','4');}
  const shot=(name:string)=>{mkdirSync('../logs/server-management-usb',{recursive:true});writeFileSync('../logs/server-management-usb/'+name+'.png',execFileSync(adbPath,['-s',serial!,'exec-out','screencap','-p'],{timeout:20000}));};
  const password='ManagementTest42!';const accounts=[];
  for(const prefix of['Owner','Guest']){const username=prefix+crypto.randomUUID().slice(0,8),email=username+'@example.test';const response=await request.post('/api/auth/register',{data:{username,email,password}});expect(response.ok()).toBe(true);const token=(await response.json()).data.token;const profile=await request.get('/api/users/me',{headers:{Authorization:'Bearer '+token}});accounts.push({username,email,token,publicId:(await profile.json()).data.publicId});}
  const[owner,guest]=accounts,headers={Authorization:'Bearer '+owner.token};
  const created=await request.post('/api/servers',{headers,data:{name:'USB Community'}});expect(created.ok()).toBe(true);const server=(await created.json()).data,channel=server.channels[0];
  expect((await request.post('/api/servers/join',{headers:{Authorization:'Bearer '+guest.token},data:{code:server.inviteCode}})).ok()).toBe(true);
  await request.post(`/api/channels/${channel.id}/messages`,{headers,data:{content:'USB preserved history'}});
  const management=async()=>{const response=await request.get(`/api/servers/${server.id}/management`,{headers});expect(response.ok()).toBe(true);return(await response.json()).data;};
  adb('reverse','tcp:18584','tcp:18584');
  // Only this application's disposable test state is cleared. The main app is preserved.
  adb('shell','pm','clear',app);adb('shell','am','start','-n',`${app}/com.samuschat.MainActivity`);
  await fill(0,owner.email);await fill(1,password);await tap('Entrar');await tap('Servidores');
  await tap('Gerenciar servidor',true);await fill(0,'USB_Renamed');await tap('Salvar servidor',true);
  await expect.poll(async()=>(await request.get(`/api/servers/${server.id}`,{headers})).json().then(v=>v.data.name),{timeout:15000}).toBe('USB_Renamed');
  await tap('Canais');await tap('Editar geral',true);await fill(0,'USB_Announcements');await tap('Salvar canal',true);
  await expect.poll(async()=>(await management()).channels[0].name).toBe('USB_Announcements');shot('channels');
  await tap('Cargos');await tap('Criar cargo');await fill(0,'USB_Helpers');await tap('Salvar cargo',true);
  await expect.poll(async()=>(await management()).roles.some((r:{name:string})=>r.name==='USB_Helpers')).toBe(true);shot('roles');
  await tap('Moderação');await tap('Moderar '+guest.username,true);await tap('Motivo',true).catch(()=>{});await fill(0,'USB_test_timeout');await tap('Revisar ação',true);
  expect((await management()).members.find((m:{userEmail:string})=>m.userEmail===guest.publicId).mutedUntil).toBeFalsy();
  await tap('Confirmar ação');await expect.poll(async()=>(await management()).members.find((m:{userEmail:string})=>m.userEmail===guest.publicId).mutedUntil).toBeTruthy();
  const blocked=await request.post(`/api/channels/${channel.id}/messages`,{headers:{Authorization:'Bearer '+guest.token},data:{content:'Must be blocked after USB timeout'}});expect(blocked.status()).toBe(403);
  await tap('Histórico');await expect.poll(()=>nodes().map(n=>n.text).join('\n'),{timeout:20000}).toContain('USB_test_timeout');shot('audit');
  await info.attach('usb-management',{body:JSON.stringify({model:adb('shell','getprop','ro.product.model').trim(),serverEdited:true,channelRenamed:true,roleCreated:true,timeoutConfirmed:true,writeBlocked:true,app}),contentType:'application/json'});
});
