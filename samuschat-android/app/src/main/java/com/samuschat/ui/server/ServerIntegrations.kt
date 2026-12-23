package com.samuschat.ui.server

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.samuschat.SamusChatApplication
import com.samuschat.data.model.*
import com.samuschat.data.repository.data
import com.samuschat.data.repository.checked
import com.samuschat.util.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ServerInvitePreview(app: SamusChatApplication, token: String, close: () -> Unit, accepted: (Long) -> Unit = {}) {
    var invite by remember(token) { mutableStateOf<ServerInvite?>(null) }
    var error by remember(token) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(token) {
        try { invite = app.api.previewServerInvite(app.tokens.authorization(), InviteToken(token)).data() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Não foi possível carregar o convite." }
    }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("Convite para servidor") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            invite?.let { Text(it.serverName, style = MaterialTheme.typography.titleLarge); it.description?.let { text -> Text(text) }; Text(if (it.member) "Você já participa deste servidor." else "Ao aceitar, você terá acesso aos canais deste servidor.") }
            if (invite == null && error == null) Text("Carregando convite…")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("Agora não") } }, confirmButton = {
        if (invite != null) Button(enabled = !busy, onClick = {
            if (!busy) { busy = true; scope.launch {
                try { val result = app.api.acceptServerInvite(app.tokens.authorization(), InviteToken(token)).data(); accepted(result.serverId); close() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Não foi possível aceitar." }
                finally { busy = false }
            } }
        }) { Text(if (busy) "Aguarde…" else if (invite?.member == true) "Abrir servidor" else "Aceitar convite") }
    })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerIntegrations(app: SamusChatApplication, server: Server, botsTab: Boolean, close: () -> Unit) {
    val scope = rememberCoroutineScope(); val context = LocalContext.current; val clipboard = LocalClipboardManager.current
    var busy by remember { mutableStateOf(false) }; var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }; var notice by remember { mutableStateOf<String?>(null) }
    var invites by remember { mutableStateOf(emptyList<ServerInvite>()) }; var friends by remember { mutableStateOf(emptyList<FriendProfile>()) }
    var bots by remember { mutableStateOf(emptyList<ServerBot>()) }; var link by remember { mutableStateOf("") }; var linkId by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(emptySet<String>()) }; var hours by remember { mutableStateOf(24) }; var maxUses by remember { mutableStateOf("25") }
    var name by remember { mutableStateOf("") }; var botId by remember { mutableStateOf("") }; var installing by remember { mutableStateOf(false) }
    var read by remember { mutableStateOf(false) }; var send by remember { mutableStateOf(true) }; var secret by remember { mutableStateOf<ServerBot?>(null) }
    var confirm by remember { mutableStateOf<Pair<ServerBot, String>?>(null) }
    fun run(action: suspend () -> Unit) {
        if (busy) return; busy = true; error = null; notice = null
        scope.launch { try { action() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: "Não foi possível atualizar." } finally { busy = false } }
    }
    fun update(bot: ServerBot) { bots = bots.filterNot { it.id == bot.id } + bot.copy(token = null); if (bot.token != null) secret = bot }
    LaunchedEffect(server.id, botsTab) {
        busy = true
        try {
            val auth = app.tokens.authorization()
            if (botsTab) bots = app.api.serverBots(auth, server.id).data()
            else { invites = app.api.serverInvites(auth, server.id).data(); friends = app.api.friends(auth).data().filter { it.relationship == "FRIEND" } }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message } finally { loading = false; busy = false }
    }
    confirm?.let { (bot, action) -> AlertDialog(onDismissRequest = { if (!busy) confirm = null }, title = { Text("Confirmar alteração") }, text = { Text(if (action == "remove") "Remover ${bot.name} deste servidor?" else "O token atual de ${bot.name} deixará de funcionar em todos os servidores onde está instalado.") }, dismissButton = { TextButton(enabled = !busy, onClick = { confirm = null }) { Text("Cancelar") } }, confirmButton = { Button(enabled = !busy, onClick = { run {
        val auth = app.tokens.authorization()
        when (action) {
            "remove" -> { app.api.removeServerBot(auth, server.id, bot.id).checked(); bots = bots.filterNot { it.id == bot.id } }
            "revoke" -> update(app.api.revokeBotToken(auth, server.id, bot.id).data())
            else -> update(app.api.rotateBotToken(auth, server.id, bot.id).data())
        }
        if (secret?.id == bot.id && action != "rotate") secret = null
        confirm = null; notice = "Bot atualizado."
    } }) { Text("Confirmar") } }) }
    ModalBottomSheet(onDismissRequest = { if (!busy) close() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(if (botsTab) "Bots e integrações" else "Convidar amigos", style = MaterialTheme.typography.headlineSmall); Text(server.name) }
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }; notice?.let { item { Text(it) } }
            if (!botsTab) {
                item { Text("Crie um link com validade e limite de entradas."); Row { listOf(1,24,168).forEach { value -> FilterChip(enabled = !busy, selected = hours == value, onClick = { hours = value }, label = { Text(if (value == 168) "7 dias" else "$value h") }) } } }
                item { OutlinedTextField(maxUses, { maxUses = it.take(3) }, label = { Text("Limite de entradas (1 a 100)") }, enabled = !busy) }
                item { Button(enabled = !busy && !loading && (maxUses.toIntOrNull() ?: 0) in 1..100, onClick = { run { val invite = app.api.createServerInvite(app.tokens.authorization(), server.id, InviteOptions(hours, maxUses.toInt())).data(); link = serverInviteLink(requireNotNull(invite.token), Constants.BASE_URL); linkId = invite.id; sent = emptySet(); invites = listOf(invite) + invites } }) { Text("Criar link de convite") } }
                if (link.isNotEmpty()) {
                    item { OutlinedTextField(link, {}, Modifier.fillMaxWidth(), readOnly = true, label = { Text("Link do convite") }); Row { TextButton(onClick = { clipboard.setText(AnnotatedString(link)); notice = "Link copiado." }) { Text("Copiar link") }; TextButton(onClick = { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "Venha participar de ${server.name}!\n$link") }, "Compartilhar convite")) }) { Text("Compartilhar") } } }
                    item { Text("Enviar para um amigo", style = MaterialTheme.typography.titleMedium) }
                    if (friends.isEmpty()) item { Text("Adicione amigos ou compartilhe o link fora do SamusChat.") }
                    items(friends, key = { "friend-${it.publicId}" }) { friend -> TextButton(enabled = !busy && friend.publicId !in sent, onClick = { run { app.api.sendDirectMessage(app.tokens.authorization(), friend.publicId, MessageRequest("Venha participar de ${server.name}!\n$link")).data(); sent = sent + friend.publicId; notice = "Convite enviado para ${friend.username}." } }) { Text(if (friend.publicId in sent) "Enviado para ${friend.username}" else "Convidar ${friend.username}") } }
                }
                item { HorizontalDivider(); Text("Gerenciar convites", style = MaterialTheme.typography.titleMedium); Text("Links antigos não são exibidos novamente. Crie outro se precisar compartilhar de novo.") }
                items(invites, key = { it.id }) { invite -> Column { Text("${invite.uses}/${invite.maxUses} entradas · ${if (invite.revoked) "Revogado" else "Até ${invite.expiresAt}"}"); if (!invite.revoked && invite.uses < invite.maxUses) TextButton(enabled = !busy, onClick = { run { app.api.revokeServerInvite(app.tokens.authorization(), server.id, invite.id).checked(); invites = invites.map { if (it.id == invite.id) it.copy(revoked = true) else it }; if (linkId == invite.id) link = ""; notice = "Convite revogado." } }) { Text("Revogar convite") } } }
            } else {
                item { Text("O programa Python roda no seu computador ou hospedagem e se conecta com o token.") }
                secret?.let { value -> item { Text("Copie agora o token de ${value.name}. Ele não será exibido novamente."); OutlinedTextField(value.token.orEmpty(), {}, Modifier.fillMaxWidth(), readOnly = true, visualTransformation = PasswordVisualTransformation(), label = { Text("Token secreto") }); Row { TextButton(onClick = { clipboard.setText(AnnotatedString(value.token.orEmpty())); notice = "Token copiado." }) { Text("Copiar token") }; TextButton(onClick = { secret = null }) { Text("Ocultar token") } } } }
                item { Row { FilterChip(selected = !installing, enabled = !busy, onClick = { installing = false }, label = { Text("Criar bot") }); FilterChip(selected = installing, enabled = !busy, onClick = { installing = true }, label = { Text("Instalar existente") }) } }
                item { if (installing) OutlinedTextField(botId, { botId = it.take(36) }, Modifier.fillMaxWidth(), label = { Text("ID do bot") }, enabled = !busy) else OutlinedTextField(name, { name = it.take(64) }, Modifier.fillMaxWidth(), label = { Text("Nome do bot") }, enabled = !busy) }
                item { Text("Permissões em todos os canais de texto deste servidor"); Row { Checkbox(read, { read = it }, enabled = !busy); Text("Ler mensagens e histórico") }; Row { Checkbox(send, { send = it }, enabled = !busy); Text("Enviar mensagens") } }
                item { Button(enabled = !busy && !loading && (read || send) && (if (installing) botId.isNotBlank() else name.isNotBlank()), onClick = { run { val auth = app.tokens.authorization(); update(if (installing) app.api.installServerBot(auth, server.id, BotInstall(botId.trim(), read, send)).data() else app.api.createServerBot(auth, server.id, BotOptions(name.trim(), read, send)).data()); name = ""; botId = ""; notice = "Bot instalado." } }) { Text(if (installing) "Autorizar instalação" else "Criar bot e gerar token") } }
                item { HorizontalDivider(); Text("Bots instalados", style = MaterialTheme.typography.titleMedium) }
                items(bots, key = { it.id }) { bot -> Column { Text("${bot.name} · BOT", style = MaterialTheme.typography.titleMedium); Text("ID: ${bot.id}"); Text("${if (bot.enabled) "Token ativo" else "Token revogado"} · ${if (bot.readMessages) "Pode ler" else "Sem leitura"} · ${if (bot.sendMessages) "Pode enviar" else "Sem envio"}"); TextButton(enabled = !busy, onClick = { installing = true; botId = bot.id; read = bot.readMessages; send = bot.sendMessages }) { Text("Editar permissões") }; if (bot.owner) { TextButton(enabled = !busy, onClick = { confirm = bot to "rotate" }) { Text("Gerar novo token") }; if (bot.enabled) TextButton(enabled = !busy, onClick = { confirm = bot to "revoke" }) { Text("Revogar token") } }; TextButton(enabled = !busy, onClick = { confirm = bot to "remove" }) { Text("Remover bot") } } }
            }
            item { TextButton(enabled = !busy, onClick = close) { Text("Fechar") } }
        }
    }
}
