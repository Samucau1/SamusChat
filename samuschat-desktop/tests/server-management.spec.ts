import { test, expect, type Page } from '@playwright/test';
const all=['READ_CHANNEL','SEND_MESSAGES','JOIN_VOICE','STREAM','INVITE_MEMBERS','MANAGE_CHANNELS','MANAGE_ROLES','MODERATE_MEMBERS','MANAGE_SERVER','MANAGE_BOTS','VIEW_AUDIT'];
const user={id:1,username:'Owner',email:'owner@example.test',publicId:'usr_owner'};
async function setup(page:Page, readOnly=false) {
  await page.addInitScript(user=>localStorage.setItem('samuschat.desktop.session',JSON.stringify({token:'preview',refreshToken:'preview',user})),user);
  const server={id:123,name:'Comunidade',description:'Descrição',ownerEmail:'usr_owner',myRole:readOnly?'USER':'ADMIN',myPermissions:readOnly?['READ_CHANNEL']:all,welcomeChannelId:44,antiSpam:false,channels:[{id:44,name:'geral',type:'TEXT',position:0,archived:false,privateChannel:false,allowedRoles:[],slowModeSeconds:0}]};
  const management={channels:server.channels,roles:[] as unknown[],members:[{id:1,userEmail:'usr_owner',username:'Owner',role:'ADMIN'},{id:2,userEmail:'usr_guest',username:'Convidado',role:'USER'}],bans:[] as unknown[],audit:[] as unknown[],myPermissions:all};
  const calls:{path:string;method:string;body:unknown}[]=[];
  await page.route('**/api/**',route=>{
    const path=new URL(route.request().url()).pathname,method=route.request().method();let data:unknown=[];
    if(method!=='GET')calls.push({path,method,body:route.request().postData()?route.request().postDataJSON():null});
    if(path==='/api/users/me')data=user;
    if(path==='/api/servers')data=[server];
    if(path==='/api/servers/123/management') {if(method==='PUT')Object.assign(server,route.request().postDataJSON());data=management;}
    if(path==='/api/servers/123/management/roles'&&method==='POST'){const role={...route.request().postDataJSON(),id:'role-1'};management.roles.push(role);data=role;}
    if(path==='/api/servers/123/management/channels/44'&&method==='PUT'){Object.assign(server.channels[0],route.request().postDataJSON());data=server.channels[0];}
    if(path==='/api/servers/123/management/moderation'&&method==='POST'){management.audit.push({id:1,actorEmail:'usr_owner',action:'TIMEOUT',target:'usr_guest',detail:'Teste de moderação',createdAt:'2026-12-11T12:00:00Z'});}
    return route.fulfill({json:{success:true,data}});
  });
  await page.goto('/');await page.getByRole('button',{name:'Comunidade',exact:true}).click();
  return {server,management,calls};
}
async function open(page:Page) {await page.getByRole('button',{name:'Configurações do servidor',exact:true}).click();await page.getByRole('button',{name:'Gerenciar servidor',exact:true}).click();return page.getByRole('dialog');}

test('edita servidor e configura canal de boas-vindas e antispam',async({page})=>{
  const state=await setup(page);const dialog=await open(page);
  await dialog.getByLabel('Nome do servidor',{exact:true}).fill('Comunidade renovada');
  await dialog.getByLabel('Ativar proteção contra spam',{exact:true}).check();
  await dialog.getByRole('button',{name:'Salvar servidor',exact:true}).click();
  await expect(dialog.getByRole('status')).toContainText('Alterações salvas');
  expect(state.server.name).toBe('Comunidade renovada');expect(state.server.antiSpam).toBe(true);
});
test('organiza canal, configura privacidade e arquiva preservando histórico',async({page})=>{
  const state=await setup(page);const dialog=await open(page);await dialog.getByRole('tab',{name:'Canais',exact:true}).click();
  await dialog.getByRole('button',{name:'Editar geral',exact:true}).click();
  await dialog.getByLabel('Nome do canal',{exact:true}).fill('avisos');await dialog.getByLabel('Posição',{exact:true}).fill('2');
  await dialog.getByLabel('Canal privado',{exact:true}).check();await dialog.getByLabel('Moderador',{exact:true}).check();
  await dialog.getByLabel('Arquivar canal',{exact:true}).check();await dialog.getByRole('button',{name:'Salvar canal',exact:true}).click();
  await expect(dialog.getByRole('status')).toContainText('Alterações salvas');
  expect(state.server.channels[0]).toMatchObject({name:'avisos',position:2,privateChannel:true,archived:true,allowedRoles:['MOD']});
  await page.screenshot({path:'../logs/server-management-channels.png'});
});
test('cria cargo de leitura e atribui ao membro',async({page})=>{
  const state=await setup(page);const dialog=await open(page);await dialog.getByRole('tab',{name:'Cargos',exact:true}).click();await dialog.getByRole('button',{name:'Criar cargo',exact:true}).click();
  await dialog.getByLabel('Nome do cargo',{exact:true}).fill('Leitores');
  for(const name of ['Enviar mensagens','Entrar em chamadas','Usar câmera e transmitir'])await dialog.getByLabel(name,{exact:true}).uncheck();
  await dialog.getByRole('button',{name:'Salvar cargo',exact:true}).click();await expect(dialog.getByRole('status')).toContainText('Alterações salvas');
  expect(state.management.roles[0]).toMatchObject({name:'Leitores',permissions:['READ_CHANNEL']});
  await dialog.getByLabel('Cargo personalizado de Convidado',{exact:true}).selectOption('role-1');
  await expect.poll(()=>state.calls.some(call=>call.path.endsWith('/assignment'))).toBe(true);
});
test('moderação exige motivo e confirmação antes de agir e aparece no histórico',async({page})=>{
  const state=await setup(page);const dialog=await open(page);await dialog.getByRole('tab',{name:'Moderação',exact:true}).click();
  await expect(dialog.getByRole('button',{name:'Moderar Owner',exact:true})).toBeDisabled();
  await dialog.getByRole('button',{name:'Moderar Convidado',exact:true}).click();await dialog.getByLabel('Motivo',{exact:true}).fill('Mensagens repetidas');
  await dialog.getByRole('button',{name:'Revisar ação',exact:true}).click();expect(state.calls.some(c=>c.path.endsWith('/moderation'))).toBe(false);
  await dialog.getByRole('button',{name:'Confirmar ação',exact:true}).click();await expect(dialog.getByRole('status')).toContainText('Alterações salvas');
  expect(state.calls.find(c=>c.path.endsWith('/moderation'))?.body).toMatchObject({userEmail:'usr_guest',reason:'Mensagens repetidas',action:'timeout',minutes:10});
  await dialog.getByRole('tab',{name:'Histórico',exact:true}).click();await expect(dialog).toContainText('Teste de moderação');
  await page.setViewportSize({width:390,height:844});await page.screenshot({path:'../logs/server-management-mobile.png'});expect(await dialog.evaluate(el=>el.scrollWidth<=el.clientWidth)).toBe(true);
});
test('cargo somente leitura oculta ações de escrita e gestão',async({page})=>{
  await setup(page,true);await expect(page.getByRole('status').filter({hasText:'Seu cargo permite somente leitura'})).toBeVisible();await expect(page.getByRole('textbox',{name:'Mensagem para geral',exact:true})).toHaveCount(0);
  await page.getByRole('button',{name:'Configurações do servidor',exact:true}).click();await expect(page.getByRole('button',{name:'Gerenciar servidor',exact:true})).toHaveCount(0);
});
