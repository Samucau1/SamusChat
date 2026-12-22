package com.samuschat.ui.server
import com.samuschat.data.repository.data

import com.samuschat.data.model.serverCan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.samuschat.ui.components.*
import com.samuschat.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerListScreen(viewModel: ServerViewModel, email: String, visible: Boolean = true, spaceType: String = "COMMUNITY", onJoinedSpace: (String) -> Unit = {}, onChannelClick: (Long, String, String) -> Unit) {
    val allServers by viewModel.servers.collectAsStateWithLifecycle()
    val servers = allServers.filter { if (spaceType == "WORK") it.spaceType == "WORK" else it.spaceType != "WORK" }
    var testTeamsEnabled by remember { mutableStateOf(false) }
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var appearanceOpen by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var channelType by rememberSaveable { mutableStateOf("TEXT") }
    var query by rememberSaveable { mutableStateOf("") }
    var inviteId by rememberSaveable { mutableStateOf("") }
    var managementOpen by remember { mutableStateOf(false) }
    var integrations by remember { mutableStateOf<Boolean?>(null) }
    var inviteLink by rememberSaveable { mutableStateOf("") }
    var inviteToken by remember { mutableStateOf<String?>(null) }
    val current = servers.firstOrNull { it.id == selectedId } ?: servers.firstOrNull()
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.samuschat.SamusChatApplication
    LaunchedEffect(visible) { if (visible) { viewModel.refresh(); try { testTeamsEnabled = app.api.workCapabilities(app.tokens.authorization()).data()["testTeamsEnabled"] == true } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled } catch (_: Exception) { testTeamsEnabled = false } } }
    if (current != null && integrations != null) key(current.id, integrations) { ServerIntegrations(app, current, integrations == true) { integrations = null } }
    inviteToken?.let { token -> ServerInvitePreview(app, token, { inviteToken = null }) { id -> selectedId = id; viewModel.refresh(); sheet = null; inviteLink = ""; onJoinedSpace("REFRESH:$id") } }
    if (current != null && managementOpen) key(current.id) { ServerManagement(app,current,email,{viewModel.refresh()}){managementOpen=false} }
    val presence = rememberVoicePresence(app, current?.id, visible)
    var viewing by remember { mutableStateOf<com.samuschat.ui.call.CallContact?>(null) }
    viewing?.let { person -> PublicProfileSheet(app, person.email, person) { viewing = null } }
    val results = remember(servers, query) { findServers(servers, query) }
    val openSheet: (String) -> Unit = { viewModel.error.value = null; sheet = it }

    Column(Modifier.fillMaxSize()) {
        // These primary actions remain fixed at the requested top corners.
        Row(Modifier.fillMaxWidth().background(RailBackground).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            FilledIconButton(onClick = { openSheet("create") }, enabled = spaceType != "WORK" || testTeamsEnabled,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Blurple)) {
                Icon(Icons.Default.Add, contentDescription = if (spaceType == "WORK") "Criar equipe de teste" else "Criar comunidade")
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("SamusChat", style = MaterialTheme.typography.titleLarge)
                Text(if (spaceType == "WORK") "TRABALHO" else "COMUNIDADES", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { openSheet("search") }) {
                Icon(Icons.Default.Search, contentDescription = "Procurar servidor")
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (sheet == null) error?.let { ErrorNotice(it, Modifier.padding(12.dp)) }
        Row(Modifier.weight(1f)) {
            LazyColumn(Modifier.width(76.dp).fillMaxHeight().background(RailBackground),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(servers, key = { it.id }) { server ->
                    val active = current?.id == server.id
                    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).height(if (active) 32.dp else 8.dp)
                            .background(if (active) Color.White else Color.Transparent, RoundedCornerShape(4.dp)))
                        Spacer(Modifier.width(8.dp))
                        Surface(onClick = { selectedId = server.id }, modifier = Modifier.size(52.dp)
                            .semantics { contentDescription = "Servidor ${server.name}"; selected = active },
                            shape = RoundedCornerShape(if (active) 16.dp else 26.dp),
                            color = if (active) Blurple else ChatBackground) {
                            Box(contentAlignment = Alignment.Center) {
                                if (server.iconUrl != null) AppearanceImage(server.iconUrl, null, Modifier.fillMaxSize())
                                else Text(server.name.take(2).uppercase(), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AppearanceImage(current?.backgroundUrl, null, Modifier.matchParentSize())
                Column(Modifier.fillMaxSize().background(appBackgroundGradient())) {
                if (current != null) {
                    AppearanceImage(current.bannerUrl, "Capa do servidor", Modifier.fillMaxWidth().height(if (current.bannerUrl == null) 0.dp else 100.dp))
                    Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(appearanceColor(current.accentColor, Color(0xFF252A68)).copy(alpha = 0.65f), PanelBackground)))
                        .padding(horizontal = 20.dp, vertical = 24.dp)) {
                        Column {
                            if (current.spaceType == "WORK") Text("Premium de teste: ${current.premiumSeatsUsed} de ${current.premiumSeatLimit} licenças em uso. Sem cobrança.", color = MaterialTheme.colorScheme.primary)
                            Text(current.name, style = MaterialTheme.typography.headlineMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(current.description?.takeIf { it.isNotBlank() } ?: "Seu espaço para conversar e compartilhar.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(12.dp))
                            if (current.myRole == "ADMIN" || current.ownerEmail == email) current.inviteCode?.let { Text("Código do servidor: $it", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    if (current.myRole == "ADMIN" || current.ownerEmail == email) TextButton(onClick = { viewModel.error.value = null; appearanceOpen = true }, enabled = !busy) { Text("Personalizar servidor") }
                    if (serverCan(current,"INVITE_MEMBERS",email) || serverCan(current,"MANAGE_BOTS",email)) Row {
                        if(serverCan(current,"INVITE_MEMBERS",email)) TextButton(onClick = { integrations = false }, enabled = !busy) { Text("Convidar amigos") }
                        if(serverCan(current,"MANAGE_BOTS",email)) TextButton(onClick = { integrations = true }, enabled = !busy) { Text("Bots e integrações") }
                    }
                    if (listOf("MANAGE_SERVER","MANAGE_CHANNELS","MANAGE_ROLES","MODERATE_MEMBERS","VIEW_AUDIT").any { serverCan(current,it,email) }) TextButton(enabled=!busy,onClick={managementOpen=true}){ Text("Gerenciar servidor") }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("CANAIS", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (serverCan(current,"MANAGE_CHANNELS",email)) IconButton(onClick = { name = ""; channelType = "TEXT"; openSheet("channel") }, enabled = !busy) {
                            Icon(Icons.Default.Add, "Criar canal")
                        }
                        IconButton(onClick = { viewModel.refresh() }, enabled = !busy) {
                            Icon(Icons.Default.Refresh, "Atualizar servidores", Modifier.size(20.dp))
                        }
                    }
                    LazyColumn(contentPadding = PaddingValues(horizontal = 10.dp)) {
                        item { Text("CANAIS DE CHAT", Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall) }
                        items(current.channels.filter { it.type == "TEXT" }, key = { it.id }) { channel ->
                            Surface(onClick = { onChannelClick(channel.id, channel.name, channel.type) },
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                color = ChatBackground, shape = RoundedCornerShape(8.dp)) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("#", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(channel.name + (if(channel.privateChannel) " \uD83D\uDD12" else "") + (if(channel.archived) " (arquivado)" else ""), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                                    Icon(Icons.Default.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        if (current.channels.none { it.type == "TEXT" }) item {
                            Text("Este servidor ainda não tem canais de texto.", Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        item { Text("CANAIS DE CHAMADA", Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall) }
                        items(current.channels.filter { it.type == "VOICE" && !it.archived && serverCan(current,"JOIN_VOICE",email) }, key = { it.id }) { channel ->
                            Column {
                            Surface(onClick = { onChannelClick(channel.id, channel.name, channel.type) }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), color = ChatBackground, shape = RoundedCornerShape(8.dp)) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Phone, null)
                                    Text(channel.name, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                                    Icon(Icons.Default.KeyboardArrowRight, null)
                                }
                            }
                            val participants = presence.firstOrNull { it.channelId == channel.id }?.participants.orEmpty()
                            participants.chunked(4).forEach { row ->
                                Row(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    row.forEach { person -> VoiceAvatar(person) { viewing = person } }
                                }
                            }
                            }
                        }
                        if (current.channels.none { it.type == "VOICE" }) item { Text("Nenhum canal de chamada ainda.", Modifier.padding(12.dp)) }
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
                        Text("Seu próximo papo\ncomeça aqui.", style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.height(12.dp))
                        Text("Crie um servidor no + ou use a lupa para entrar com um ID.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { viewModel.refresh() }, enabled = !busy) { Text("Atualizar") }
                    }
                }
            }
            }
        }
    }

    if (appearanceOpen && current != null) ServerAppearanceDialog(current, viewModel, busy, error) { appearanceOpen = false }

    if (sheet != null) {
        ModalBottomSheet(onDismissRequest = { if (!busy) sheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = PanelBackground) {
            LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(when (sheet) { "create" -> if (spaceType == "WORK") "Equipe de teste" else "Crie sua comunidade"; "channel" -> "Criar canal"; else -> "Procurar servidor" },
                            Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                        IconButton(onClick = { sheet = null }, enabled = !busy) { Icon(Icons.Default.Close, "Fechar") }
                    }
                    Text(when (sheet) { "create" -> if (spaceType == "WORK") "10 licenças, incluindo o dono. Cada membro usa uma. Sem cobrança; gravação, transcrição e IA ficam para próximas etapas." else "Um lugar só seu para reunir a galera."; "channel" -> "Escolha um canal de chat ou chamada."; else -> "Encontre seus servidores ou entre usando um ID." },
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                error?.let { item { ErrorNotice(it) } }
                if (sheet == "channel" && current != null) {
                    item { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nome do canal") }, singleLine = true, enabled = !busy) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            FilterChip(selected = channelType == "TEXT", onClick = { channelType = "TEXT" }, label = { Text("Chat") })
                            FilterChip(selected = channelType == "VOICE", onClick = { channelType = "VOICE" }, label = { Text("Chamada") })
                        }
                    }
                    item { Button(onClick = { viewModel.createChannel(current.id, name, channelType) { name = ""; sheet = null } }, enabled = !busy && name.trim().isNotEmpty() && name.trim().length <= 255) { Text("Salvar canal") } }
                } else if (sheet == "create") {
                    item {
                        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nome do servidor") },
                            placeholder = { Text("Ex.: Cantinho dos games") }, singleLine = true, enabled = !busy)
                    }
                    item {
                        Button(onClick = { viewModel.create(name, spaceType == "WORK") { selectedId = it; name = ""; sheet = null } },
                            modifier = Modifier.fillMaxWidth(), enabled = !busy && name.isNotBlank() && name.trim().length <= 255) {
                            Text(if (busy) "Criando…" else if (spaceType == "WORK") "Criar equipe de teste" else "Criar comunidade", Modifier.padding(6.dp))
                        }
                    }
                } else {
                    item {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, null) }, label = { Text("Buscar por nome ou ID") })
                    }
                    item { Text("SEUS SERVIDORES", style = MaterialTheme.typography.labelSmall) }
                    items(results, key = { "result-${it.id}" }) { server ->
                        ServerItem(server) { selectedId = server.id; sheet = null }
                    }
                    if (results.isEmpty()) item {
                        Text("Nenhum servidor encontrado na sua lista.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                    item {
                        Text("Recebeu um link de convite?", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(inviteLink, { inviteLink = it.take(2048) }, Modifier.fillMaxWidth(), label = { Text("Link do convite") }, singleLine = true, enabled = !busy)
                        TextButton(enabled = !busy && inviteLink.isNotBlank(), onClick = {
                            val token = com.samuschat.util.serverInviteToken(inviteLink, com.samuschat.util.Constants.BASE_URL)
                            if (token != null) inviteToken = token else viewModel.error.value = "Use um link de convite deste SamusChat."
                        }) { Text("Ver convite") }
                    }
                    item {
                        Text("Recebeu um código?", style = MaterialTheme.typography.titleMedium)
                        Text("Peça o código a um administrador para entrar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item {
                        OutlinedTextField(inviteId, { inviteId = it.take(3) }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Código do servidor (3 caracteres)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii), enabled = !busy)
                    }
                    item {
                        Button(onClick = { viewModel.join(inviteId) { selectedId = it; inviteId = ""; sheet = null; onJoinedSpace(viewModel.servers.value.firstOrNull { server -> server.id == it }?.spaceType ?: "COMMUNITY") } },
                            modifier = Modifier.fillMaxWidth(), enabled = !busy && inviteId.trim().length == 3) {
                            Text(if (busy) "Entrando…" else "Entrar no servidor", Modifier.padding(6.dp))
                        }
                    }
                }
            }
        }
    }
}
