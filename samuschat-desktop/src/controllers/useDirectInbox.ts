import {useEffect,useRef,useState,type MutableRefObject,type Dispatch,type SetStateAction} from 'react';
import {reconnectingClient,recoveryTask} from '../models/recovery';
import {DirectInbox} from '../models/directInbox';
import {type ApiRepository,type ApiMessage,type User,mergeApiMessages} from '../models/apiRepository';
import type {Conversation} from './useChatController';
import {backgroundPushActive,enableBackgroundPush,disableBackgroundPush} from '../models/browserPush';

export function useDirectInbox(api:ApiRepository,user:User,selected:MutableRefObject<Conversation|null>,setMessages:Dispatch<SetStateAction<ApiMessage[]>>,syncSelected:MutableRefObject<()=>void>,messages:ApiMessage[]){
 const inbox=useRef(new DirectInbox(user.publicId??user.email));
 const live=useRef(false);
 const [connected,setConnected]=useState(false);
 const [unread,setUnread]=useState<Record<string,number>>({});
 const [notice,setNotice]=useState<ApiMessage|null>(null);
 const [visibility,setVisibility]=useState(0);
 const reads=useRef(new Map<string,number>());
 const pendingReads=useRef(new Set<string>());
 const [notificationStatus,setNotificationStatus]=useState('');
 const [notificationBusy,setNotificationBusy]=useState(false);
 const owner=user.publicId??user.email;
 const [pushEnabled,setPushEnabled]=useState(()=>backgroundPushActive(owner));
 async function enableNotifications(){
  if(notificationBusy)return;
  if(!('Notification' in window)){setNotificationStatus('Este navegador não oferece notificações.');return;}
  setNotificationBusy(true);
  try{
   const permission=Notification.permission==='default'?await Notification.requestPermission():Notification.permission;
   if(permission==='granted'){
    const enabled=await enableBackgroundPush(api,owner);setPushEnabled(enabled);
    setNotificationStatus(enabled?'Avisos ativados mesmo com a aba do SamusChat fechada.':'Avisos ativados enquanto o SamusChat estiver aberto. O push com a aba fechada ainda não foi configurado.');
   }else setNotificationStatus(permission==='denied'?'Notificações bloqueadas. Libere nas configurações deste site no navegador.':'Permissão não concedida. Você pode tentar novamente.');
  }catch(problem){setNotificationStatus(problem instanceof Error?problem.message:'Não foi possível ativar os avisos neste navegador.');}
  finally{setNotificationBusy(false);}
 }
 async function disableNotifications(){
  if(notificationBusy)return;setNotificationBusy(true);
  try{await disableBackgroundPush(api,owner);setPushEnabled(false);setNotificationStatus('Avisos com a aba fechada desativados neste navegador.');}
  catch{setNotificationStatus('Não foi possível desativar os avisos. Confira sua conexão e tente novamente.');}
  finally{setNotificationBusy(false);}
 }
 useEffect(()=>{
  if(!backgroundPushActive(owner)||!('Notification' in window)||Notification.permission!=='granted')return;
  let alive=true;
  // Refresh the provider token and the authenticated server registration on each login.
  void enableBackgroundPush(api,owner).then(value=>{if(alive)setPushEnabled(value);}).catch(()=>{if(alive)setNotificationStatus('Não foi possível renovar o push. Ative os avisos para tentar novamente.');});
  return()=>{alive=false;};
 },[api,owner]);
 useEffect(()=>{
  let alive=true;let snapshotVersion=0;const abort=new AbortController();
  const snapshot=async()=>{const version=++snapshotVersion,cursor=inbox.current.snapshotCursor;try{const items=await api.unreadDirect(abort.signal);if(alive&&version===snapshotVersion){inbox.current.replace(items,cursor);setUnread(inbox.current.counts);}}catch{/* retry on focus/reconnection */}};
  const recovery=recoveryTask(snapshot,()=>!live.current);
  const url=new URL('/ws/websocket',window.location.href);url.protocol=url.protocol==='https:'?'wss:':'ws:';
  const session=reconnectingClient({brokerURL:url.href,connectHeaders:{Authorization:`Bearer ${api.token}`},connectionTimeout:10000,
   onConnect:()=>{
    if(!alive)return;live.current=true;setConnected(true);
    client.subscribe('/user/queue/direct-messages-edits',event=>{
     if (!alive) return;
     try {
      const item=JSON.parse(event.body) as ApiMessage, contact=selected.current?.contact, me=user.publicId??user.email;
      if (contact && ((item.senderEmail===contact && item.recipientEmail===me) || (item.senderEmail===me && item.recipientEmail===contact)))
       setMessages(previous=>previous.some(m=>m.id===item.id) ? mergeApiMessages(previous,[item]) : previous);
     } catch { syncSelected.current(); }
    });
    client.subscribe('/user/queue/direct-messages',event=>{
     if(!alive)return;
     try{
      const item=JSON.parse(event.body) as ApiMessage,active=selected.current?.contact;
      const me=user.publicId??user.email;
      if(active&&((item.senderEmail===active&&item.recipientEmail===me)||(item.senderEmail===me&&item.recipientEmail===active)))setMessages(previous=>mergeApiMessages(previous,[item]));
      if(inbox.current.accept(item)){
       setUnread(inbox.current.counts);
       if(document.hidden||active!==item.senderEmail){
        setNotice(item);
        if(document.hidden&&!backgroundPushActive(owner)&&'Notification' in window&&Notification.permission==='granted'){
         const notification=new Notification('Nova mensagem no SamusChat',{body:`${item.senderUsername} enviou uma mensagem`,tag:`dm:${item.senderEmail}`});
         notification.onclick=()=>{
          window.focus();notification.close();
          window.dispatchEvent(new CustomEvent('samuschat:open-notification',{detail:{recipientId:owner,contactId:item.senderEmail}}));
         };
        }
       }
      }
     }catch{void recovery.request();syncSelected.current();}
    });recovery.reset();void recovery.request();syncSelected.current();
   },onWebSocketClose:()=>{live.current=false;if(alive){setConnected(false);recovery.schedule();syncSelected.current();}},onStompError:()=>{live.current=false;if(alive)setConnected(false);client.forceDisconnect();}
  });
  const client=session.client;
  client.activate();void recovery.request();
  const focus=()=>{if(!document.hidden){void recovery.request();syncSelected.current();setVisibility(n=>n+1);}};
  const online=()=>{recovery.reset();recovery.schedule();};
  const offline=()=>{live.current=false;setConnected(false);client.forceDisconnect();};
  window.addEventListener('focus',focus);document.addEventListener('visibilitychange',focus);window.addEventListener('offline',offline);
  window.addEventListener('online',online);
  return()=>{alive=false;live.current=false;recovery.stop();abort.abort();session.stop();window.removeEventListener('online',online);window.removeEventListener('focus',focus);document.removeEventListener('visibilitychange',focus);window.removeEventListener('offline',offline);};
 },[api]);
 const contact=selected.current?.contact;
 useEffect(()=>{
  if(!contact||document.hidden||pendingReads.current.has(contact))return;
  const throughId=Math.max(0,...messages.filter(m=>m.senderEmail===contact&&m.recipientEmail===(user.publicId??user.email)).map(m=>m.id));
  if(!throughId||throughId<=(reads.current.get(contact)??0))return;
  pendingReads.current.add(contact);let succeeded=false;
  void api.readDirect(contact,throughId).then(()=>{reads.current.set(contact,throughId);inbox.current.read(contact,throughId);setUnread(inbox.current.counts);succeeded=true;})
   .catch(()=>{}).finally(()=>{pendingReads.current.delete(contact);if(succeeded)setVisibility(n=>n+1);});
 },[api,contact,messages,visibility]);
 return {unread,notice,dismissNotice:()=>setNotice(null),enableNotifications,disableNotifications,notificationBusy,pushEnabled,notificationStatus,live,connected};
}
