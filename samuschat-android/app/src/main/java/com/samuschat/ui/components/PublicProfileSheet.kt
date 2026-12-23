package com.samuschat.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.samuschat.SamusChatApplication
import com.samuschat.data.model.FriendProfile
import com.samuschat.data.repository.data
import com.samuschat.ui.call.CallContact
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PublicProfileSheet(app: SamusChatApplication, id: String, media: CallContact? = null, close: () -> Unit) {
    var person by remember(id) { mutableStateOf<FriendProfile?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id, revision) {
        try { person = app.api.publicProfile(app.tokens.authorization(), id).data(); error = null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error = "Não foi possível carregar este perfil." }
    }
    fun action(kind: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val token = app.tokens.authorization()
                person = when (kind) { "request" -> app.api.requestFriend(token, id).data(); "accept" -> app.api.acceptFriend(token, id).data(); else -> app.api.removeFriend(token, id).data() }
                error = null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error = "Não foi possível atualizar a amizade." }
            finally { busy = false }
        }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Perfil do usuário", style = MaterialTheme.typography.titleLarge)
            person?.let { p ->
                AppearanceImage(p.bannerUrl, "Capa do perfil", Modifier.fillMaxWidth().height(if (p.bannerUrl == null) 0.dp else 96.dp))
                InitialAvatar(p.username, size = 72.dp, url = p.avatarUrl)
                Text(p.username, style = MaterialTheme.typography.headlineMedium)
                media?.let { MediaStateBadges(it.muted == true, it.cameraEnabled == true, it.sharing == true) }
                Text(p.bio?.takeIf { it.isNotBlank() } ?: "Ainda sem descrição.")
                androidx.compose.foundation.text.selection.SelectionContainer { Text(p.publicId, style = MaterialTheme.typography.labelSmall) }
                when (p.relationship) {
                    "NONE" -> Button(onClick = { action("request") }, enabled = !busy) { Text("Adicionar amigo") }
                    "INCOMING" -> Button(onClick = { action("accept") }, enabled = !busy) { Text("Aceitar amizade") }
                    "OUTGOING" -> OutlinedButton(onClick = { action("remove") }, enabled = !busy) { Text("Cancelar solicitação") }
                    "FRIEND" -> Text("Seu amigo", color = MaterialTheme.colorScheme.primary)
                }
            }
            if (person == null && error == null) CircularProgressIndicator()
            error?.let { ErrorNotice(it); TextButton(onClick = { revision++ }) { Text("Tentar novamente") } }
            TextButton(onClick = close) { Text("Fechar perfil") }
        }
    }
}
