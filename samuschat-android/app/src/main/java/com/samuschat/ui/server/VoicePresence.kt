package com.samuschat.ui.server

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.samuschat.SamusChatApplication
import com.samuschat.data.repository.data
import com.samuschat.ui.call.VoicePresence
import com.samuschat.util.Constants
import com.samuschat.util.maintainConnection
import io.reactivex.disposables.CompositeDisposable
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import ua.naiksoftware.stomp.Stomp
import ua.naiksoftware.stomp.dto.LifecycleEvent
import ua.naiksoftware.stomp.dto.StompHeader

@Composable fun rememberVoicePresence(app: SamusChatApplication, serverId: Long?, visible: Boolean): List<VoicePresence> {
    var snapshot by remember(serverId) { mutableStateOf(emptyList<VoicePresence>()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session by app.tokens.session.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(serverId, visible, lifecycle, session?.token) {
        snapshot = emptyList()
        val token = session?.token ?: return@LaunchedEffect
        if (serverId == null || !visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val triggers = Channel<Unit>(Channel.CONFLATED)
            val subscriptions = CompositeDisposable()
            var socket: ua.naiksoftware.stomp.StompClient? = null
            try {
                launch {
                    for (ignored in triggers) {
                        try { snapshot = app.api.voicePresence(app.tokens.authorization(), serverId).data() }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { snapshot = emptyList() }
                    }
                }
                launch { while (isActive) { triggers.trySend(Unit); delay(10000) } }
                maintainConnection(connect = { opened, closed ->
                    subscriptions.clear(); socket?.disconnect()
                    val stomp = Stomp.over(Stomp.ConnectionProvider.OKHTTP, Constants.WS_URL)
                    socket = stomp
                    subscriptions.add(stomp.topic("/topic/server/$serverId/voice-presence").subscribe({ triggers.trySend(Unit) }, { closed() }))
                    subscriptions.add(stomp.lifecycle().subscribe({ event ->
                        when (event.type) {
                            LifecycleEvent.Type.OPENED -> { opened(); triggers.trySend(Unit) }
                            LifecycleEvent.Type.CLOSED, LifecycleEvent.Type.ERROR -> { triggers.trySend(Unit); closed() }
                            else -> Unit
                        }
                    }, { closed() }))
                    stomp.connect(listOf(StompHeader("Authorization", "Bearer $token")))
                }, disconnect = { subscriptions.clear(); socket?.disconnect(); socket = null })
            } finally { subscriptions.dispose(); socket?.disconnect(); triggers.close(); snapshot = emptyList() }
        }
    }
    return snapshot
}
