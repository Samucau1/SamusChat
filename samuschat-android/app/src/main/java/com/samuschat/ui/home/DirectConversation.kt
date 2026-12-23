package com.samuschat.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.samuschat.SamusChatApplication
import com.samuschat.data.model.*
import com.samuschat.data.repository.data
import com.samuschat.ui.call.*
import kotlinx.coroutines.*
import com.samuschat.util.CoalescingRecovery
import com.samuschat.util.RecoveryBackoff

@Composable
fun DirectConversation(app: SamusChatApplication, email: String, contact: CallContact, calls: CallViewModel, inbox: DirectInbox, visible: Boolean, onBack: () -> Unit) {
    var messages by remember(contact.email) { mutableStateOf(emptyList<DirectMessage>()) }
    var draft by rememberSaveable(contact.email) { mutableStateOf("") }
    var error by remember(contact.email) { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var loadingOlder by remember { mutableStateOf(false) }
    var oldestPage by remember { mutableStateOf(0) }
    var hasOlder by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<DirectMessage?>(null) }
    var profile by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session by app.tokens.session.collectAsStateWithLifecycle(initialValue = null)
    profile?.let { id -> com.samuschat.ui.components.PublicProfileSheet(app, id) { profile = null } }
    editing?.let { message -> com.samuschat.ui.components.MessageEditDialog(message.content, { editing = null }) { content ->
        sending = true
        scope.launch {
            try { messages = mergeDirectMessages(messages, listOf(app.api.editDirectMessage(app.tokens.authorization(), message.id, contact.email, MessageRequest(content)).data())); error = null }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) { error = failure.message ?: "Não foi possível editar a mensagem." }
            finally { sending = false }
        }
    } }
    fun merge(incoming: List<DirectMessage>) {
        messages = mergeDirectMessages(messages, incoming)
    }
    LaunchedEffect(contact.email, lifecycle, session?.token) {
        val token = session?.token ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val recovery = CoalescingRecovery()
            val backoff = RecoveryBackoff()
            suspend fun sync() = recovery.run {
                try {
                    var cursor = messages.maxOfOrNull { it.id } ?: 0L
                    if (cursor > 0) do {
                        val missed = app.api.directMessages(app.tokens.authorization(), contact.email, 0, cursor).data()
                        merge(missed)
                        val next = missed.maxOfOrNull { it.id } ?: cursor
                        if (next <= cursor || missed.size < 50) break
                        cursor = next
                    } while (true)
                    val latest = app.api.directMessages(app.tokens.authorization(), contact.email, 0).data()
                    merge(latest)
                    if (oldestPage == 0) hasOlder = latest.size == 50
                    error = null
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (failure: Exception) { error = failure.message }
            }
            launch { inbox.events.collect { message ->
                if (belongsToDirectConversation(message, email, contact.email)) merge(listOf(message))
            } }
            launch { snapshotFlow { inbox.live }.collect { connected -> live = connected; if (connected) { backoff.reset(); sync() } } }
            sync()
            while (isActive) { delay(backoff.next()); if (!inbox.live) sync() }
        }
    }
    LaunchedEffect(messages, lifecycle, visible) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val throughId = messages.filter { it.senderEmail == contact.email && it.recipientEmail == email }.maxOfOrNull { it.id }
            if (throughId != null) try {
                app.api.readDirect(app.tokens.authorization(), contact.email, throughId).data()
                inbox.refresh(app)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* retry on next history/focus */ }
            awaitCancellation()
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar aos amigos") }
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(contact.username, style = MaterialTheme.typography.titleLarge)
                Text(if (live) "Ao vivo" else "Reconectando", style = MaterialTheme.typography.labelSmall)
            }
            FriendCallButton(calls, contact)
        }
        error?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
        LazyColumn(Modifier.weight(1f), reverseLayout = true, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(messages, key = { it.id }) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.senderEmail == email) Arrangement.End else Arrangement.Start) {
                    com.samuschat.ui.components.InitialAvatar(message.senderUsername, Modifier.clickable { profile = message.senderEmail }, url = message.senderAvatarUrl)
                    Surface(color = if (message.senderEmail == email) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.widthIn(max = 280.dp).padding(12.dp)) {
                            Text(message.content)
                            com.samuschat.ui.components.MessageInviteButton(message.content)
                            Text(message.createdAt.drop(11).take(5), style = MaterialTheme.typography.labelSmall)
                            if (message.editedAt != null) Text("editada", style = MaterialTheme.typography.labelSmall)
                            if (message.senderEmail == email) TextButton(onClick = { editing = message }, enabled = !sending) { Text("Editar") }
                        }
                    }
                }
            }
            if (messages.isEmpty()) item { Text("Comece a conversa com ${contact.username}.") }
            if (hasOlder) item {
                TextButton(enabled = !loadingOlder, onClick = {
                    loadingOlder = true
                    scope.launch {
                        try {
                            val older = app.api.directMessages(app.tokens.authorization(), contact.email, oldestPage + 1).data()
                            merge(older); oldestPage++; hasOlder = older.size == 50
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (failure: Exception) { error = failure.message }
                        finally { loadingOlder = false }
                    }
                }) { Text("Carregar mensagens anteriores") }
            }
        }
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)) {
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), maxLines = 4, enabled = !sending,
                placeholder = { Text("Conversar com ${contact.username}") }, isError = draft.length > 2000)
            IconButton(enabled = !sending && draft.isNotBlank() && draft.length <= 2000, onClick = {
                sending = true
                scope.launch {
                    try {
                        merge(listOf(app.api.sendDirectMessage(app.tokens.authorization(), contact.email, MessageRequest(draft.trim())).data()))
                        draft = ""; error = null
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { error = failure.message ?: "Não foi possível enviar a mensagem" }
                    finally { sending = false }
                }
            }) { Icon(Icons.AutoMirrored.Filled.Send, "Enviar mensagem") }
        }
    }
}
