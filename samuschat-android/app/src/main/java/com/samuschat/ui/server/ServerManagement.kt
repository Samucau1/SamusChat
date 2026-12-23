package com.samuschat.ui.server

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.samuschat.SamusChatApplication
import com.samuschat.data.model.*
import com.samuschat.data.repository.checked
import com.samuschat.data.repository.data
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val managementTabs = listOf("Servidor" to "MANAGE_SERVER", "Canais" to "MANAGE_CHANNELS", "Cargos" to "MANAGE_ROLES", "Moderação" to "MODERATE_MEMBERS", "Histórico" to "VIEW_AUDIT")

@Composable private fun CheckOption(label: String, checked: Boolean, enabled: Boolean, change: (Boolean)->Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked,change,enabled=enabled); Text(label,Modifier.weight(1f)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerManagement(app: SamusChatApplication, server: Server, self: String, changed: ()->Unit, close: ()->Unit) {
    val scope=rememberCoroutineScope()
    var data by remember { mutableStateOf<ServerManagementData?>(null) }; var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }; var notice by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(managementTabs.firstOrNull { serverCan(server,it.second,self) }?.first?:"Servidor") }
    var name by remember { mutableStateOf(server.name) }; var description by remember { mutableStateOf(server.description.orEmpty()) }
    var welcome by remember { mutableStateOf(server.welcomeChannelId) }; var antiSpam by remember { mutableStateOf(server.antiSpam) }
    var channel by remember { mutableStateOf<Channel?>(null) }; var role by remember { mutableStateOf<CustomRole?>(null) }
    var target by remember { mutableStateOf<MemberResponse?>(null) }; var action by remember { mutableStateOf("timeout") }; var reason by remember { mutableStateOf("") }; var minutes by remember { mutableIntStateOf(10) }
    var confirmation by remember { mutableStateOf<String?>(null) }; var pending by remember { mutableStateOf<(suspend ()->Unit)?>(null) }
    fun allowed(permission: String) = data?.myPermissions?.contains(permission)?:serverCan(server,permission,self)
    fun run(operation: suspend ()->Unit) {
        if(busy)return; busy=true; error=null; notice=null
        scope.launch { try { operation(); confirmation=null; pending=null; data=app.api.serverManagement(app.tokens.authorization(),server.id).data(); changed(); notice="Alterações salvas." }
            catch(e:CancellationException){throw e} catch(e:Exception){error=e.message?:"Não foi possível salvar."} finally{busy=false} }
    }
    fun confirm(text: String,operation: suspend ()->Unit) {confirmation=text;pending=operation}
    fun rank(member: MemberResponse): Int = if(member.userEmail==server.ownerEmail)2000 else if(member.role=="ADMIN")1000 else if(member.role=="MOD")100 else data?.roles?.find {it.id==member.customRoleId}?.position?:0
    fun mayTarget(member: MemberResponse): Boolean {val own=data?.members?.find {it.userEmail==self}?:return false;return member.userEmail!=self&&member.userEmail!=server.ownerEmail&&rank(own)>rank(member)}
    fun person(id: String?) = data?.members?.find {it.userEmail==id}?.username?:id.orEmpty()
    LaunchedEffect(server.id) { busy=true; try{data=app.api.serverManagement(app.tokens.authorization(),server.id).data()}catch(e:CancellationException){throw e}catch(e:Exception){error=e.message}finally{busy=false} }
    confirmation?.let { text->AlertDialog(onDismissRequest={if(!busy){confirmation=null;pending=null}},title={Text("Confirmar ação")},text={Text(text)},dismissButton={TextButton(enabled=!busy,onClick={confirmation=null;pending=null}){Text("Cancelar ação")}},confirmButton={Button(enabled=!busy,onClick={pending?.let {run(it)}}){Text("Confirmar ação")}}) }
    ModalBottomSheet(onDismissRequest={if(!busy)close()},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).imePadding()) {
            Text("Gerenciar ${server.name}",Modifier.padding(horizontal=24.dp),style=MaterialTheme.typography.headlineSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)) {managementTabs.filter{allowed(it.second)}.forEach{(label,_)->FilterChip(selected=tab==label,enabled=!busy,onClick={tab=label;channel=null;role=null;target=null},label={Text(label)})}}
            if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().weight(1f),contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                error?.let{item{Text(it,color=MaterialTheme.colorScheme.error)}};notice?.let{item{Text(it)}}
                val current=data
                if(current!=null) when(tab) {
                    "Servidor" -> {
                        item{OutlinedTextField(name,{name=it.take(100)},Modifier.fillMaxWidth(),label={Text("Nome do servidor")},enabled=!busy)}
                        item{OutlinedTextField(description,{description=it.take(500)},Modifier.fillMaxWidth(),label={Text("Descrição")},enabled=!busy)}
                        item{Text("Canal de boas-vindas",style=MaterialTheme.typography.titleMedium);TextButton(enabled=!busy,onClick={welcome=null}){Text(if(welcome==null)"✓ Primeiro canal disponível" else "Primeiro canal disponível")}}
                        items(current.channels.filter{it.type=="TEXT"&&!it.archived&&!it.privateChannel},key={"welcome-${it.id}"}){c->FilterChip(selected=welcome==c.id,enabled=!busy,onClick={welcome=c.id},label={Text("#${c.name}")})}
                        item{CheckOption("Ativar proteção contra spam",antiSpam,!busy){antiSpam=it};Text("Limita membros comuns a cinco mensagens a cada dez segundos. Moderadores e administradores ficam isentos.")}
                        item{Button(enabled=!busy&&name.isNotBlank(),onClick={run{app.api.saveServerSettings(app.tokens.authorization(),server.id,ManagementSettings(name.trim(),description.trim(),welcome,antiSpam)).checked()}}){Text("Salvar servidor")}}
                    }
                    "Canais" -> {
                        val editing=channel
                        if(editing==null) {
                            item{Text("A posição define a ordem. Arquivar preserva o histórico.")}
                            items(current.channels,key={"channel-${it.id}"}){c->Column{Text("${if(c.type=="VOICE")"☎" else "#"} ${c.name}",style=MaterialTheme.typography.titleMedium);Text("${if(c.archived)"Arquivado" else "Ativo"} · ${if(c.privateChannel)"Privado" else "Público"} · posição ${c.position}");TextButton(enabled=!busy,onClick={channel=c}){Text("Editar ${c.name}")};HorizontalDivider()}}
                        } else {
                            item{TextButton(onClick={channel=null},enabled=!busy){Text("Voltar aos canais")};Text("Editar canal",style=MaterialTheme.typography.titleLarge)}
                            item{OutlinedTextField(editing.name,{channel=editing.copy(name=it.take(100))},Modifier.fillMaxWidth(),label={Text("Nome do canal")},enabled=!busy)}
                            item{OutlinedTextField(editing.position.toString(),{value->value.toIntOrNull()?.takeIf{it in 0..10000}?.let{channel=editing.copy(position=it)}},label={Text("Posição")},enabled=!busy)}
                            if(editing.type=="TEXT")item{OutlinedTextField(editing.slowModeSeconds.toString(),{value->value.toIntOrNull()?.takeIf{it in 0..300}?.let{channel=editing.copy(slowModeSeconds=it)}},label={Text("Modo lento (segundos)")},enabled=!busy)}
                            item{CheckOption("Arquivar canal",editing.archived,!busy){channel=editing.copy(archived=it)};CheckOption("Canal privado",editing.privateChannel,!busy){channel=editing.copy(privateChannel=it)}}
                            if(editing.privateChannel) {
                                item{Text("Cargos que podem acessar. Administradores e dono mantêm acesso. Bots não acessam canais privados.")}
                                items(listOf("USER" to "Membro","MOD" to "Moderador")+current.roles.map{it.id to it.name},key={"access-${it.first}"}){(id,label)->CheckOption(label,id in editing.allowedRoles,!busy){checked->channel=editing.copy(allowedRoles=if(checked)editing.allowedRoles+id else editing.allowedRoles-id)}}
                            }
                            item{Button(enabled=!busy&&editing.name.isNotBlank(),onClick={run{app.api.saveChannelSettings(app.tokens.authorization(),server.id,editing.id,ChannelSettings(editing.name.trim(),editing.position,editing.archived,editing.privateChannel,editing.allowedRoles,editing.slowModeSeconds)).data();channel=null}}){Text("Salvar canal")}}
                        }
                    }
                    "Cargos" -> {
                        val editing=role
                        if(editing==null) {
                            item{Text("O cargo personalizado substitui as permissões de membro comum.");Button(enabled=!busy,onClick={role=CustomRole("","","#a969cf",10,setOf("READ_CHANNEL","SEND_MESSAGES","JOIN_VOICE","STREAM"))}){Text("Criar cargo")}}
                            items(current.roles,key={"role-${it.id}"}){r->Column{Text(r.name,style=MaterialTheme.typography.titleMedium);Text("Hierarquia ${r.position}");TextButton(enabled=!busy,onClick={role=r}){Text("Editar cargo ${r.name}")};TextButton(enabled=!busy,onClick={confirm("Excluir ${r.name}? Remova antes seus vínculos com membros e canais."){app.api.deleteCustomRole(app.tokens.authorization(),server.id,r.id).checked()}}){Text("Excluir cargo ${r.name}")};HorizontalDivider()}}
                            item{Text("Atribuir cargos",style=MaterialTheme.typography.titleLarge)}
                            items(current.members,key={"assign-${it.id}"}){m->var open by remember{mutableStateOf(false)};Column{Text(m.username);TextButton(enabled=!busy&&mayTarget(m),onClick={open=true}){Text(current.roles.find{it.id==m.customRoleId}?.name?:"Sem cargo personalizado")};DropdownMenu(expanded=open,onDismissRequest={open=false}){DropdownMenuItem(text={Text("Sem cargo personalizado")},onClick={open=false;run{app.api.assignCustomRole(app.tokens.authorization(),server.id,RoleAssignment(m.userEmail,null)).checked()}});current.roles.forEach{r->DropdownMenuItem(text={Text(r.name)},onClick={open=false;run{app.api.assignCustomRole(app.tokens.authorization(),server.id,RoleAssignment(m.userEmail,r.id)).checked()}})}}}}
                        } else {
                            item{TextButton(enabled=!busy,onClick={role=null}){Text("Voltar aos cargos")};OutlinedTextField(editing.name,{role=editing.copy(name=it.take(64))},Modifier.fillMaxWidth(),label={Text("Nome do cargo")},enabled=!busy)}
                            item{OutlinedTextField(editing.color,{role=editing.copy(color=it.take(7))},label={Text("Cor do cargo (#RRGGBB)")},enabled=!busy)}
                            item{OutlinedTextField(editing.position.toString(),{v->v.toIntOrNull()?.takeIf{it in 1..99}?.let{role=editing.copy(position=it)}},label={Text("Hierarquia (1 a 99)")},enabled=!busy)}
                            items(serverPermissions.toList(),key={"permission-${it.first}"}){(id,label)->CheckOption(label,id in editing.permissions,!busy){checked->role=editing.copy(permissions=if(checked)editing.permissions+id else editing.permissions-id)}}
                            item{Button(enabled=!busy&&editing.name.isNotBlank()&&editing.color.matches(Regex("#[0-9a-fA-F]{6}")),onClick={run{val body=CustomRoleSettings(editing.name.trim(),editing.color,editing.position,editing.permissions);val auth=app.tokens.authorization();if(editing.id.isEmpty())app.api.createCustomRole(auth,server.id,body).data() else app.api.saveCustomRole(auth,server.id,editing.id,body).data();role=null}}){Text("Salvar cargo")}}
                        }
                    }
                    "Moderação" -> {
                        val editing=target
                        if(editing==null) {
                            items(current.members,key={"member-${it.id}"}){m->Column{Text(m.username,style=MaterialTheme.typography.titleMedium);Text(if(m.userEmail==server.ownerEmail)"Dono do servidor" else m.role);m.mutedUntil?.let{Text("Silenciado até $it")};TextButton(enabled=!busy&&mayTarget(m),onClick={target=m;action="timeout";reason=""}){Text("Moderar ${m.username}")};HorizontalDivider()}}
                            item{Text("Banimentos",style=MaterialTheme.typography.titleLarge)}
                            items(current.bans,key={"ban-${it.id}"}){b->Column{Text(person(b.userEmail));Text(b.reason);TextButton(enabled=!busy,onClick={confirm("Remover este banimento? A pessoa precisará entrar novamente."){app.api.moderateMember(app.tokens.authorization(),server.id,ModerationRequest("unban",b.userEmail,"Banimento removido pela administração")).checked()}}){Text("Remover banimento")}}}
                        } else {
                            item{TextButton(enabled=!busy,onClick={target=null}){Text("Voltar aos membros")};Text("Moderar ${editing.username}",style=MaterialTheme.typography.titleLarge)}
                            items(listOf("timeout" to "Silenciar temporariamente","untimeout" to "Remover silenciamento","kick" to "Expulsar","ban" to "Banir")){(id,label)->FilterChip(selected=action==id,enabled=!busy,onClick={action=id},label={Text(label)})}
                            if(action=="timeout")item{Row(Modifier.horizontalScroll(rememberScrollState())){listOf(1 to "1 minuto",10 to "10 minutos",60 to "1 hora",1440 to "1 dia",10080 to "7 dias").forEach{(value,label)->FilterChip(selected=minutes==value,enabled=!busy,onClick={minutes=value},label={Text(label)})}}}
                            item{OutlinedTextField(reason,{reason=it.take(500)},Modifier.fillMaxWidth(),label={Text("Motivo")},enabled=!busy)}
                            item{Button(enabled=!busy&&reason.isNotBlank(),onClick={confirm("Confirmar a ação sobre ${editing.username}? Motivo: $reason"){app.api.moderateMember(app.tokens.authorization(),server.id,ModerationRequest(action,editing.userEmail,reason.trim(),minutes)).checked();target=null}}){Text("Revisar ação")}}
                        }
                    }
                    "Histórico" -> {
                        item{Text("Últimas 100 ações administrativas.")}
                        items(current.audit,key={"audit-${it.id}"}){entry->Column{Text(entry.detail,style=MaterialTheme.typography.titleMedium);Text("${person(entry.actorEmail)} · ${entry.action}");Text(entry.createdAt);entry.target?.let{Text("Destino: ${person(it)}")};HorizontalDivider()}}
                    }
                }
                item{Row{TextButton(enabled=!busy,onClick={run{}}){Text("Atualizar gestão")};TextButton(enabled=!busy,onClick=close){Text("Fechar")}}}
            }
        }
    }
}
