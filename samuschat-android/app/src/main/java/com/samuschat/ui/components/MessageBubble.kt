package com.samuschat.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.samuschat.data.model.Message
import com.samuschat.util.Constants
import com.samuschat.util.attachmentUrl
import com.samuschat.util.isProtectedAttachment
import com.samuschat.util.openProtectedAttachment
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import kotlinx.coroutines.launch

@Composable
fun MessageBubble(message: Message, isOwnMessage: Boolean, onEdit: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val app = context.applicationContext as com.samuschat.SamusChatApplication
    val session by app.tokens.session.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var profileOpen by remember { mutableStateOf(false) }
    if (editing && onEdit != null) MessageEditDialog(message.content.orEmpty(), { editing = false }, onEdit)
    if (profileOpen) PublicProfileSheet(app, message.senderEmail) { profileOpen = false }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        InitialAvatar(message.senderUsername, Modifier.clickable(enabled = !message.senderBot) { profileOpen = true }, url = message.senderAvatarUrl)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message.senderUsername, Modifier.weight(1f, fill = false).clickable(enabled = !message.senderBot) { profileOpen = true }, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold, color = if (isOwnMessage) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                Text(message.createdAt.drop(11).take(5), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (message.senderBot) Text("BOT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            message.content?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            MessageInviteButton(message.content)
            if (message.editedAt != null) Text("editada", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isOwnMessage && onEdit != null && !message.content.isNullOrBlank()) TextButton(onClick = { editing = true }, contentPadding = PaddingValues(0.dp)) { Text("Editar") }
            message.attachmentUrl?.let { path ->
                val url = attachmentUrl(Constants.BASE_URL, path)
                if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) {
                    val extension = url.substringAfterLast('.').lowercase()
                    if (extension in setOf("jpg","jpeg","png","gif","webp","mp4","webm","3gp") && isProtectedAttachment(Constants.BASE_URL, url)) {
                        session?.let { key(url, it.token) { AttachmentPreview(url, message.attachmentName) } }
                    } else {
                    TextButton(enabled = !downloading, onClick = { scope.launch {
                        downloading = true; error = null
                        try { openProtectedAttachment(context, url) }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { error = "Não foi possível abrir este anexo." }
                        finally { downloading = false }
                    } }) { Text(if (downloading) "Baixando…" else "Abrir anexo") }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}
