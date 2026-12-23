import { useEffect, useRef, useState } from 'react';
import type { ApiRepository, ApiServer, Channel, Member } from '../models/apiRepository';
import { can, permissions, type Management, type CustomRole, type Permission } from '../models/serverManagement';

type Tab = 'server'|'channels'|'roles'|'members'|'audit';
const tabs: [Tab,string,Permission][] = [['server','Servidor','MANAGE_SERVER'],['channels','Canais','MANAGE_CHANNELS'],['roles','Cargos','MANAGE_ROLES'],['members','Moderação','MODERATE_MEMBERS'],['audit','Histórico','VIEW_AUDIT']];
export function ServerManagement({ api, server, self, refresh, close }: { api: ApiRepository; server: ApiServer; self: string; refresh(): Promise<unknown>; close(): void }) {
  const dialog=useRef<HTMLDialogElement>(null); const working=useRef(false);
  const [data,setData]=useState<Management|null>(null); const [tab,setTab]=useState<Tab>(()=>tabs.find(([, ,p])=>can(server,p))?.[0]??'server');
  const [busy,setBusy]=useState(false); const [error,setError]=useState(''); const [notice,setNotice]=useState('');
  const [name,setName]=useState(server.name); const [description,setDescription]=useState(server.description??'');
  const [welcome,setWelcome]=useState(server.welcomeChannelId?.toString()??''); const [antiSpam,setAntiSpam]=useState(server.antiSpam??false);
  const [channel,setChannel]=useState<Channel|null>(null); const [role,setRole]=useState<CustomRole|null>(null);
  const [target,setTarget]=useState<Member|null>(null); const [action,setAction]=useState('timeout'); const [reason,setReason]=useState(''); const [minutes,setMinutes]=useState(10);
  const [confirmation,setConfirmation]=useState<null|{ title:string; operation():Promise<unknown> }>(null);
  useEffect(()=>{dialog.current?.showModal();let alive=true;void api.management(server.id).then(value=>{if(alive)setData(value);}).catch(e=>{if(alive)setError(e.message);});return()=>{alive=false;};},[api,server.id]);
  async function run(operation:()=>Promise<unknown>) {
    if(working.current)return;working.current=true;setBusy(true);setError('');setNotice('');
    try {await operation();setConfirmation(null);setData(await api.management(server.id));await refresh();setNotice('Alterações salvas.');}
    catch(e){setError(e instanceof Error?e.message:'Não foi possível salvar.');}
    finally{working.current=false;setBusy(false);}
  }
  const allowed=(p:Permission)=>data?.myPermissions.includes(p)??can(server,p);
  const roleNames=[{id:'USER',name:'Membro'},{id:'MOD',name:'Moderador'},{id:'ADMIN',name:'Administrador'},...(data?.roles??[])];
  const rank=(member:Member)=>member.userEmail===server.ownerEmail?2000:member.role==='ADMIN'?1000:member.role==='MOD'?100:data?.roles.find(r=>r.id===member.customRoleId)?.position??0;
  const own=data?.members.find(m=>m.userEmail===self);
  const mayTarget=(member:Member)=>member.userEmail!==self && member.userEmail!==server.ownerEmail && !!own && rank(own)>rank(member);
  function editChannel(value:Channel) {setChannel({...value,allowedRoles:value.allowedRoles??[],position:value.position??0,slowModeSeconds:value.slowModeSeconds??0});setNotice('');}
  function newRole() {setRole({id:'',name:'',color:'#a969cf',position:10,permissions:['READ_CHANNEL','SEND_MESSAGES','JOIN_VOICE','STREAM']});}
  const person=(id?:string)=>data?.members.find(m=>m.userEmail===id)?.username??id??'';
  return <dialog ref={dialog} className="server-management-dialog" aria-labelledby="management-title" onCancel={e=>{e.preventDefault();if(!busy)close();}}>
    <h2 id="management-title">Gerenciar {server.name}</h2>
    <div className="management-tabs" role="tablist" aria-label="Gestão do servidor">{tabs.filter(([, ,p])=>allowed(p)).map(([id,label])=><button key={id} role="tab" aria-selected={tab===id} onClick={()=>{setTab(id);setConfirmation(null);}}>{label}</button>)}</div>
    {error&&<p className="error-notice" role="alert">{error}</p>}{notice&&<p role="status">{notice}</p>}{!data&&!error&&<p role="status">Carregando…</p>}
    {data&&tab==='server'&&allowed('MANAGE_SERVER')&&<form onSubmit={e=>{e.preventDefault();void run(()=>api.saveServerSettings(server.id,{name:name.trim(),description:description.trim(),welcomeChannelId:welcome?Number(welcome):null,antiSpam}));}}>
      <label>Nome do servidor<input required maxLength={100} value={name} disabled={busy} onChange={e=>setName(e.target.value)}/></label>
      <label>Descrição<textarea maxLength={500} value={description} disabled={busy} onChange={e=>setDescription(e.target.value)}/></label>
      <label>Canal de boas-vindas<select disabled={busy} value={welcome} onChange={e=>setWelcome(e.target.value)}><option value="">Primeiro canal disponível</option>{data.channels.filter(c=>c.type==='TEXT'&&!c.archived&&!c.privateChannel).map(c=><option key={c.id} value={c.id}>#{c.name}</option>)}</select></label>
      <label className="management-check"><input type="checkbox" checked={antiSpam} disabled={busy} onChange={e=>setAntiSpam(e.target.checked)}/>Ativar proteção contra spam</label><p className="muted">Limita membros comuns a cinco mensagens a cada dez segundos no servidor. Moderadores e administradores ficam isentos.</p>
      <button className="primary" disabled={busy}>Salvar servidor</button>
    </form>}
    {data&&tab==='channels'&&allowed('MANAGE_CHANNELS')&&<section><p className="muted">Organize pela posição. Arquivar preserva o histórico e impede mensagens e chamadas.</p>
      <ul className="management-list">{data.channels.map(c=><li key={c.id}><span>{c.type==='VOICE'?'☎':'#'} {c.name}<small>{c.archived?'Arquivado':'Ativo'} · {c.privateChannel?'Privado':'Público'} · posição {c.position??0}</small></span><button disabled={busy} onClick={()=>editChannel(c)}>Editar {c.name}</button></li>)}</ul>
      {channel&&<form onSubmit={e=>{e.preventDefault();void run(()=>api.saveChannelSettings(server.id,channel.id,{name:channel.name.trim(),position:channel.position??0,archived:!!channel.archived,privateChannel:!!channel.privateChannel,allowedRoles:channel.allowedRoles??[],slowModeSeconds:channel.slowModeSeconds??0}));}}>
        <h3>Editar canal</h3><label>Nome do canal<input required maxLength={100} value={channel.name} disabled={busy} onChange={e=>setChannel({...channel,name:e.target.value})}/></label>
        <div className="management-fields"><label>Posição<input type="number" min={0} max={10000} required value={channel.position} disabled={busy} onChange={e=>setChannel({...channel,position:Number(e.target.value)})}/></label>{channel.type==='TEXT'&&<label>Modo lento (segundos)<input type="number" min={0} max={300} required value={channel.slowModeSeconds} disabled={busy} onChange={e=>setChannel({...channel,slowModeSeconds:Number(e.target.value)})}/></label>}</div>
        <label className="management-check"><input type="checkbox" checked={!!channel.archived} disabled={busy} onChange={e=>setChannel({...channel,archived:e.target.checked})}/>Arquivar canal</label>
        <label className="management-check"><input type="checkbox" checked={!!channel.privateChannel} disabled={busy} onChange={e=>setChannel({...channel,privateChannel:e.target.checked})}/>Canal privado</label>
        {channel.privateChannel&&<fieldset disabled={busy}><legend>Cargos que podem acessar</legend><p className="muted">O dono e administradores mantêm acesso. Bots não acessam canais privados nesta versão.</p>{roleNames.filter(r=>r.id!=='ADMIN').map(r=><label className="management-check" key={r.id}><input type="checkbox" checked={channel.allowedRoles?.includes(r.id)??false} onChange={e=>setChannel({...channel,allowedRoles:e.target.checked?[...(channel.allowedRoles??[]),r.id]:(channel.allowedRoles??[]).filter(id=>id!==r.id)})}/>{r.name}</label>)}</fieldset>}
        <button className="primary" disabled={busy}>Salvar canal</button><button type="button" disabled={busy} onClick={()=>setChannel(null)}>Fechar edição do canal</button>
      </form>}
    </section>}
    {data&&tab==='roles'&&allowed('MANAGE_ROLES')&&<section><p className="muted">Cada membro pode receber um cargo personalizado. Suas permissões substituem as de membro comum; a hierarquia continua protegendo moderadores, administradores e o dono.</p>
      <button disabled={busy} onClick={newRole}>Criar cargo</button><ul className="management-list">{data.roles.map(r=><li key={r.id}><span><strong style={{color:r.color}}>{r.name}</strong><small>Posição {r.position}</small></span><button disabled={busy} onClick={()=>setRole({...r})}>Editar cargo {r.name}</button><button disabled={busy} onClick={()=>setConfirmation({title:`Excluir o cargo ${r.name}? Ele precisa estar sem membros e sem vínculo com canais.`,operation:()=>api.deleteCustomRole(server.id,r.id)})}>Excluir cargo {r.name}</button></li>)}</ul>
      {role&&<form onSubmit={e=>{e.preventDefault();void run(async()=>{await api.saveCustomRole(server.id,role.id||null,{name:role.name,color:role.color,position:role.position,permissions:role.permissions});setRole(null);});}}>
        <label>Nome do cargo<input required maxLength={64} value={role.name} disabled={busy} onChange={e=>setRole({...role,name:e.target.value})}/></label><div className="management-fields"><label>Cor do cargo<input type="color" value={role.color} disabled={busy} onChange={e=>setRole({...role,color:e.target.value})}/></label><label>Hierarquia (1 a 99)<input type="number" min={1} max={99} required value={role.position} disabled={busy} onChange={e=>setRole({...role,position:Number(e.target.value)})}/></label></div>
        <fieldset disabled={busy}><legend>Permissões do cargo</legend>{Object.entries(permissions).map(([id,label])=><label className="management-check" key={id}><input type="checkbox" checked={role.permissions.includes(id as Permission)} onChange={e=>setRole({...role,permissions:e.target.checked?[...role.permissions,id as Permission]:role.permissions.filter(p=>p!==id)})}/>{label}</label>)}</fieldset>
        <button className="primary" disabled={busy}>Salvar cargo</button><button type="button" disabled={busy} onClick={()=>setRole(null)}>Cancelar edição do cargo</button>
      </form>}
      <h3>Atribuir cargos</h3><ul className="management-list">{data.members.map(m=><li key={m.id}><span>{m.username}<small>{m.role==='ADMIN'?'Administrador':m.role==='MOD'?'Moderador':'Membro'}</small></span><select aria-label={`Cargo personalizado de ${m.username}`} value={m.customRoleId??''} disabled={busy||!mayTarget(m)} onChange={e=>void run(()=>api.assignCustomRole(server.id,m.userEmail,e.target.value||null))}><option value="">Sem cargo personalizado</option>{data.roles.map(r=><option value={r.id} key={r.id}>{r.name}</option>)}</select></li>)}</ul>
    </section>}
    {data&&tab==='members'&&allowed('MODERATE_MEMBERS')&&<section><h3>Membros</h3><ul className="management-list">{data.members.map(m=><li key={m.id}><span>{m.username}<small>{m.userEmail===server.ownerEmail?'Dono do servidor':m.role}{m.mutedUntil&&new Date(m.mutedUntil).getTime()>Date.now()?` · silenciado até ${new Date(m.mutedUntil).toLocaleString('pt-BR')}`:''}</small></span><button disabled={busy||!mayTarget(m)} onClick={()=>{setTarget(m);setAction('timeout');setReason('');setConfirmation(null);}}>Moderar {m.username}</button></li>)}</ul>
      {target&&<form onSubmit={e=>{e.preventDefault();setConfirmation({title:`Confirmar ${action==='ban'?'banimento':action==='kick'?'expulsão':action==='timeout'?'silenciamento':'remoção do silenciamento'} de ${target.username}? Motivo: ${reason}`,operation:async()=>{await api.moderateMember(server.id,target.userEmail,action,reason,minutes);setTarget(null);}});}}>
        <h3>Moderar {target.username}</h3><label>Ação<select value={action} disabled={busy} onChange={e=>setAction(e.target.value)}><option value="timeout">Silenciar temporariamente</option><option value="untimeout">Remover silenciamento</option><option value="kick">Expulsar</option><option value="ban">Banir</option></select></label>
        {action==='timeout'&&<label>Duração<select value={minutes} disabled={busy} onChange={e=>setMinutes(Number(e.target.value))}>{[[1,'1 minuto'],[10,'10 minutos'],[60,'1 hora'],[1440,'1 dia'],[10080,'7 dias'],[40320,'28 dias']].map(([v,label])=><option key={v} value={v}>{label}</option>)}</select></label>}
        <label>Motivo<textarea required maxLength={500} value={reason} disabled={busy} onChange={e=>setReason(e.target.value)}/></label><button className="primary" disabled={busy}>Revisar ação</button>
      </form>}
      <h3>Banimentos</h3>{!data.bans.length&&<p className="muted">Nenhum banimento.</p>}<ul className="management-list">{data.bans.map(b=><li key={b.id}><span>{person(b.userEmail)}<small>{b.reason}</small></span><button disabled={busy} onClick={()=>setConfirmation({title:`Remover o banimento de ${person(b.userEmail)}? A pessoa precisará entrar novamente.`,operation:()=>api.moderateMember(server.id,b.userEmail,'unban','Banimento removido pela administração')})}>Remover banimento</button></li>)}</ul>
    </section>}
    {data&&tab==='audit'&&allowed('VIEW_AUDIT')&&<section><p className="muted">Últimas 100 ações administrativas.</p><ol className="management-list">{data.audit.map(entry=><li key={entry.id}><span><strong>{entry.detail}</strong><small>{person(entry.actorEmail)} · {entry.action} · {new Date(entry.createdAt).toLocaleString('pt-BR')}</small>{entry.target&&<small>Destino: {person(entry.target)}</small>}</span></li>)}</ol>{!data.audit.length&&<p>Nenhuma ação registrada.</p>}</section>}
    {confirmation&&<section className="bot-confirmation" role="group" aria-label="Confirmar ação administrativa"><p>{confirmation.title}</p><button disabled={busy} onClick={()=>setConfirmation(null)}>Cancelar ação</button><button className="danger" disabled={busy} onClick={()=>void run(confirmation.operation)}>Confirmar ação</button></section>}
    <div className="dialog-actions"><button disabled={busy} onClick={()=>void run(async()=>{})}>Atualizar gestão</button><button disabled={busy} onClick={close}>Fechar</button></div>
  </dialog>;
}
