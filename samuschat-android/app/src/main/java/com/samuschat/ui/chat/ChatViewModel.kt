package com.samuschat.ui.chat

import androidx.lifecycle.viewModelScope
import com.samuschat.SamusChatApplication
import com.samuschat.data.model.*
import com.samuschat.ui.AppViewModel
import com.samuschat.util.Constants
import com.samuschat.util.CoalescingRecovery
import com.samuschat.util.RecoveryBackoff
import com.samuschat.util.maintainConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.drop
import com.samuschat.util.networkChanges
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import android.net.Uri
import com.samuschat.data.repository.SelectedAttachment
import com.samuschat.data.repository.ApiFailure
import com.samuschat.data.repository.data
import com.samuschat.data.repository.inspectAttachment
import com.samuschat.data.repository.withAttachmentPart
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class ChatViewModel(app: SamusChatApplication, private val channelId: Long) : AppViewModel(app) {
    val messages = MutableStateFlow<List<Message>>(emptyList())
    val canSend = MutableStateFlow(false)
    val permissionNotice = MutableStateFlow<String?>("Conferindo permissões…")
    private suspend fun updatePermissions() {
        try {
            val available=app.servers.list()
            val server=available.firstOrNull { s->s.channels.any { it.id==channelId } }
            val channel=server?.channels?.firstOrNull { it.id==channelId }
            val muted=server?.myMutedUntil?.let { runCatching { java.time.Instant.parse(it).isAfter(java.time.Instant.now()) }.getOrDefault(false) }?:false
            canSend.value=server!=null && channel!=null && !channel.archived && (server.myPermissions?.contains("SEND_MESSAGES")?:true) && !muted
            permissionNotice.value=when { channel==null->"Canal indisponível para sua conta.";channel.archived->"Canal arquivado. O histórico foi preservado.";muted->"Você está silenciado temporariamente neste servidor.";!canSend.value->"Seu cargo permite somente leitura neste canal.";else->null }
            if(channel==null)messages.value=emptyList()
        } catch(e:CancellationException){throw e} catch(_:Exception){ /* Existing network recovery reports connectivity failures. */ }
    }
    val hasMore = MutableStateFlow(true)
    val connectionError = MutableStateFlow<String?>(null)
    val attachment = MutableStateFlow<SelectedAttachment?>(null)
    val uploading = MutableStateFlow(false)
    val selectingAttachment = MutableStateFlow(false)
    fun selectAttachment(uri: Uri) = viewModelScope.launch {
        if (uploading.value || selectingAttachment.value) return@launch
        selectingAttachment.value = true
        error.value = null
        try { attachment.value = inspectAttachment(app, uri) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error.value = e.message ?: "Não foi possível selecionar o anexo." }
        finally { selectingAttachment.value = false }
    }
    fun removeAttachment() { if (!busy.value) attachment.value = null }
    private val socket = WebSocketManager()
    private var connectionJob: Job? = null
    @Volatile private var socketLive = false
    private val recovery = CoalescingRecovery()
    private var page = 0
    fun connect() {
        if (connectionJob?.isActive == true) return
        connectionJob = viewModelScope.launch {
            launch { while(isActive) { updatePermissions(); delay(10000) } }
            val backoff = RecoveryBackoff()
            launch {
                while (isActive) { delay(backoff.next()); if (!socketLive) refresh() }
            }
            maintainConnection(connect = { opened, closed ->
                val token = app.tokens.getToken()
                if (token == null) closed()
                else {
                    socket.connect(token, channelId,
                        onMessage = { message -> messages.update { mergeMessages(it, listOf(message)) } },
                        onOpen = { opened(); socketLive = true; connectionError.value = null; backoff.reset(); refresh() },
                        onError = { socketLive = false; connectionError.value = it; closed() })
                }
            }, disconnect = { socketLive = false; socket.disconnect() }, changes = networkChanges(app).drop(1))
        }
        refresh()
    }
    fun refresh() = viewModelScope.launch {
        recovery.run {
            try {
                var cursor = messages.value.maxOfOrNull { it.id } ?: 0L
                if (cursor > 0) do {
                    val missed = app.api.messages(app.tokens.authorization(), channelId, 0, Constants.PAGE_SIZE, cursor).data()
                    messages.update { mergeMessages(it, missed) }
                    val next = missed.maxOfOrNull { it.id } ?: cursor
                    if (next <= cursor || missed.size < Constants.PAGE_SIZE) break
                    cursor = next
                } while (true)
                val history = app.messages.history(channelId, 0)
                messages.update { mergeMessages(it, history) }
                if (page <= 1) { page = 1; hasMore.value = history.size == Constants.PAGE_SIZE }
                error.value = null
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (failure is ApiFailure && failure.status == 401) app.tokens.clearSession()
                error.value = failure.message ?: "Sem conexão com o servidor"
            }
        }
    }
    fun loadMore() = runTask {
        val history = app.messages.history(channelId, page)
        messages.update { mergeMessages(it, history) }
        page++; hasMore.value = history.size == Constants.PAGE_SIZE
    }
    fun edit(id: Long, content: String) = runTask {
        require(content.isNotBlank() && content.length <= 2000) { "Use uma mensagem de 1 a 2000 caracteres." }
        val updated = app.api.editMessage(app.tokens.authorization(), channelId, id, MessageRequest(content)).data()
        messages.update { mergeMessages(it, listOf(updated)) }
    }
    fun send(content: String, onSuccess: () -> Unit) = runTask {
        check(!selectingAttachment.value) { "Aguarde a seleção do anexo." }
        val selected = attachment.value
        require(content.length <= 2000 && (content.isNotBlank() || selected != null)) { "Escreva uma mensagem ou escolha um anexo; limite de 2000 caracteres." }
        uploading.value = selected != null
        try {
            val sent = if (selected == null) app.messages.send(channelId, content)
            else withAttachmentPart(app, selected) { file ->
                app.messages.upload(channelId, file, content.trim().takeIf { it.isNotEmpty() }?.toRequestBody("text/plain".toMediaType()))
            }
            messages.update { mergeMessages(it, listOf(sent)) }
            attachment.value = null
            onSuccess()
        } finally { uploading.value = false }
    }
    fun disconnect() { connectionJob?.cancel(); connectionJob = null; socketLive = false; socket.disconnect() }
    override fun onCleared() { disconnect() }
}
