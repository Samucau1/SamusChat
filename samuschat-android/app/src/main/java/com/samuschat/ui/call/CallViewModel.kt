package com.samuschat.ui.call

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.samuschat.SamusChatApplication
import com.samuschat.data.repository.data
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import com.samuschat.util.networkChanges
import org.webrtc.VideoTrack
import java.util.UUID

data class CallUiState(
    val contacts: List<CallContact> = emptyList(), val call: CallSession? = null,
    val busy: Boolean = false, val connected: Boolean = false, val muted: Boolean = false,
    val speaker: Boolean = false, val sharing: Boolean = false, val deviceAudio: Boolean = false,
    val ownAvatarUrl: String? = null, val speaking: Set<String> = emptySet(),
    val remoteSharing: Boolean = false, val error: String? = null, val notice: String? = null,
    val cameraEnabled: Boolean = false, val remoteCamera: Boolean = false,
    val pushToTalk: Boolean = false, val remoteMuted: Boolean = false,
    val room: CallRoom? = null, val roomName: String = "", val roomConnected: Set<String> = emptySet(), val roomSharing: Set<String> = emptySet(),
    val roomCamera: Set<String> = emptySet(), val roomPrimaryCamera: Set<String> = emptySet(), val roomMuted: Map<String, Boolean> = emptyMap()
)

class CallViewModel(private val app: SamusChatApplication, val email: String) : ViewModel() {
    private val preferences = app.getSharedPreferences("call_controls", android.content.Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(CallUiState(pushToTalk = preferences.getBoolean("push_to_talk", false), muted = preferences.getBoolean("push_to_talk", false)))
    val state = mutable.asStateFlow()
    val remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val roomVideos = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val roomCameraVideos = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    private var lastMediaState: Pair<Long, VoiceMediaState>? = null
    var roomRtc: RoomRtc? = null; private set
    var rtc: RtcCall? = null; private set
    private val mutex = Mutex()
    private var restartRequested = false
    private var nextRestart = 0L
    private var nextIce = 0L
    private var answeredOffer: String? = null
    private var offerSent = false
    private var answerSet = false
    private var localSdp: String? = null
    private var foreground = true
    private var lastSuccess = System.currentTimeMillis()
    private var acceptedLocally = false
    private var dismissedId: String? = null
    private var connectionTimer: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val mediaJobs = mutableMapOf<String, Job>()
    private val roomNegotiations = kotlinx.coroutines.sync.Semaphore(2)
    private var mediaEpoch = 0L
    private var signalingPauseUntil = 0L
    private var poll: Job

    init {
        refreshContacts()
        viewModelScope.launch {
            networkChanges(app).collect {
                // libwebrtc observes interfaces itself; wake our signaling immediately too.
                if (rtc != null && !mutable.value.connected) restartRequested = true
                wake.trySend(Unit)
            }
        }
        viewModelScope.launch {
            val gates = mutableMapOf<String, SpeakingGate>()
            fun update(id: String, level: Double, muted: Boolean = false) {
                val active = gates.getOrPut(id) { SpeakingGate() }.update(level, android.os.SystemClock.elapsedRealtime(), muted)
                val previous = mutable.value.speaking
                val next = if (active) previous + id else previous - id
                if (next != previous) mutable.value = mutable.value.copy(speaking = next)
            }
            while (isActive) {
                val direct = rtc
                direct?.sampleVoice { local, remote -> if (rtc === direct) {
                    update(email, local, mutable.value.muted); update("remote", remote, mutable.value.remoteMuted)
                } }
                val room = roomRtc
                room?.sampleVoice { id, local, remote -> if (roomRtc === room) {
                    update(email, local, mutable.value.muted); update(id, remote, mutable.value.roomMuted[id] == true)
                } }
                if (direct == null && room == null) { gates.clear(); if (mutable.value.speaking.isNotEmpty()) mutable.value = mutable.value.copy(speaking = emptySet()) }
                delay(250)
            }
        }
        poll = viewModelScope.launch {
            var contactsAt = System.currentTimeMillis()
            while (isActive) {
                if (foreground && System.currentTimeMillis() - contactsAt >= 15000) { refreshContacts(); contactsAt = System.currentTimeMillis() }
                if ((foreground || mutable.value.call != null || mutable.value.room != null) && android.os.SystemClock.elapsedRealtime() >= signalingPauseUntil) {
                    try {
                        mutex.withLock {
                            val token = app.tokens.authorization()
                            val room = mutable.value.room
                            if (room != null) {
                                val snapshot = try { app.api.callRoom(token, room.channelId).data() }
                                catch (e: com.samuschat.data.repository.ApiFailure) {
                                    if (e.message != "Entre no canal primeiro" || mutable.value.room?.channelId != room.channelId) throw e
                                    app.api.joinCallRoom(token, room.channelId).data()
                                }
                                if (mutable.value.room?.channelId == room.channelId) {
                                    handleRoom(snapshot)
                                    val state = mutable.value
                                    val media = VoiceMediaState(state.muted, state.cameraEnabled, state.sharing)
                                    if (lastMediaState != (room.channelId to media)) {
                                        try { app.api.roomMedia(token, room.channelId, media).data(); lastMediaState = room.channelId to media }
                                        catch (failure: com.samuschat.data.repository.ApiFailure) {
                                            if (failure.status !in listOf(404,405)) throw failure
                                            lastMediaState = room.channelId to media
                                            mutable.value = mutable.value.copy(notice = "Atualize o servidor para sincronizar os indicadores de mídia.")
                                        }
                                    }
                                }
                                lastSuccess = System.currentTimeMillis()
                                return@withLock
                            }
                            val current = mutable.value.call
                            val next = if (current == null) app.api.currentCalls(token).data().firstOrNull()
                                else app.api.call(token, current.id).data()
                            lastSuccess = System.currentTimeMillis()
                            if (next != null && next.id != dismissedId) handle(next)
                        }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) {
                        honorRetryAfter(error)
                        val state = mutable.value
                        val transient = error is java.io.IOException || error is com.samuschat.data.repository.ApiFailure &&
                            (error.status == 429 || error.status in 500..599)
                        val graceMs = 20000L
                        val denied = error is com.samuschat.data.repository.ApiFailure && error.status in listOf(401,403,404)
                        if ((state.call != null || state.room != null) && !transient && (denied || error is IllegalStateException || System.currentTimeMillis() - lastSuccess > graceMs)) {
                            end(); mutable.value = mutable.value.copy(error = error.message ?: "Conexão perdida. A chamada foi encerrada.")
                        } else if (foreground) mutable.value = mutable.value.copy(error = error.message ?: "Falha ao atualizar chamadas")
                    }
                }
                withTimeoutOrNull(if (!foreground && mutable.value.call == null && mutable.value.room == null) 5000 else CallRecovery.POLL_MS) { wake.receive() }
            }
        }
    }
    fun foreground(value: Boolean) { foreground = value; if (!value) releaseTalk() }
    fun refreshContacts() = viewModelScope.launch {
        try {
            val contacts = app.api.callContacts(app.tokens.authorization()).data()
            val own = app.api.profile(app.tokens.authorization()).data()
            mutable.value = mutable.value.copy(contacts = contacts, ownAvatarUrl = own.avatarUrl, error = null)
        }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (e: Exception) { mutable.value = mutable.value.copy(error = e.message) }
    }
    private fun execute(action: suspend () -> Unit) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = null, notice = null)
        viewModelScope.launch {
            try { mutex.withLock { action() } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { mutable.value = mutable.value.copy(error = e.message ?: "Não foi possível completar a chamada") }
            finally { mutable.value = mutable.value.copy(busy = false) }
        }
    }
    fun invite(contact: CallContact) = execute {
        check(mutable.value.room == null) { "Saia do canal de chamada primeiro" }
        if (mutable.value.call != null) return@execute
        // Start while the user is interacting with the app, before a delayed remote acceptance.
        try {
            service()
            dismissedId = null; acceptedLocally = true
            handle(app.api.inviteCall(app.tokens.authorization(), CallInvite(contact.email, UUID.randomUUID().toString())).data())
        } catch (e: Exception) {
            finish("Não foi possível iniciar a chamada")
            throw e
        }
    }
    fun accept() = execute {
        val call = mutable.value.call ?: return@execute
        if (!CallPolicy.mayAccept(call, email)) return@execute
        try {
            service()
            acceptedLocally = true
            handle(app.api.callAction(app.tokens.authorization(), call.id, CallAction("accept")).data())
        } catch (e: Exception) {
            end()
            throw e
        }
    }
    fun end(decline: Boolean = false) {
        mutable.value.room?.let { room ->
            finish("Você saiu do canal")
            viewModelScope.launch { runCatching { app.api.leaveCallRoom(app.tokens.authorization(), room.channelId).data() } }
            return
        }
        val current = mutable.value.call ?: return
        // Stop local capture immediately, even when the network is unavailable.
        dismissedId = current.id; finish(if (decline) "Chamada recusada" else "Chamada encerrada")
        viewModelScope.launch {
            runCatching { app.api.callAction(app.tokens.authorization(), current.id, CallAction(if (decline) "decline" else "end")).data() }
        }
    }
    private suspend fun service(screen: Boolean = false, camera: Boolean = false) {
        val ready = CompletableDeferred<Unit>()
        CallMediaService.onReady = { ready.complete(Unit) }
        CallMediaService.onStopRequested = { end() }
        app.startForegroundService(Intent(app, CallMediaService::class.java).putExtra("screen", screen).putExtra("camera", camera))
        check(withTimeoutOrNull(5000) { ready.await(); true } == true) { "Não foi possível iniciar o serviço de chamada" }
    }
    private fun mediaTask(key: String, valid: () -> Boolean, work: suspend () -> Unit) {
        if (android.os.SystemClock.elapsedRealtime() < signalingPauseUntil) return
        if (mediaJobs[key]?.isActive == true) return
        val epoch = mediaEpoch
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try { if (epoch == mediaEpoch && valid()) work() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                honorRetryAfter(failure)
                if (epoch == mediaEpoch && valid()) mutable.value = mutable.value.copy(notice = "Reconectando…", error = failure.message)
            }
        }
        mediaJobs[key] = job
        job.start()
    }
    private fun honorRetryAfter(failure: Exception) {
        if (failure is com.samuschat.data.repository.ApiFailure && failure.status == 429)
            signalingPauseUntil = maxOf(signalingPauseUntil, android.os.SystemClock.elapsedRealtime() + maxOf(1000, failure.retryAfterMs))
    }
    private fun handle(call: CallSession) {
        if (call.ended) { finish(when (call.state) { "DECLINED" -> "Chamada recusada"; "EXPIRED" -> "Chamada expirou"; else -> "Chamada encerrada" }); return }
        mutable.value = mutable.value.copy(call = call, error = null)
        if (call.state == "RINGING") return
        mediaTask("direct:${call.id}", { mutable.value.call?.id == call.id }) { progressCall(call) }
    }
    private suspend fun progressCall(call: CallSession) {
        if (call.ended) { finish(when (call.state) { "DECLINED" -> "Chamada recusada"; "EXPIRED" -> "Chamada expirou"; else -> "Chamada encerrada" }); return }
        mutable.value = mutable.value.copy(call = call, error = null)
        if (call.state == "RINGING") return
        if (!acceptedLocally) {
            // A previous process/device accepted this call; never silently reacquire the microphone.
            end(); return
        }
        if (rtc == null) {
            val ice = app.api.callIce(app.tokens.authorization()).data()
            if (mutable.value.call?.id != call.id) return
            service()
            rtc = RtcCall(app, ice, call.caller == email,
                onConnection = { connected ->
                    mutable.value = mutable.value.copy(connected = connected)
                    if (connected) { mutable.value = mutable.value.copy(notice = null); restartRequested = false; connectionTimer?.cancel(); connectionTimer = null }
                    else watchConnection()
                },
                onFailure = { restartRequested = true; mutable.value = mutable.value.copy(notice = "Reconectando…") },
                onVideo = { remoteVideo.value = it },
                onRemoteSharing = { mutable.value = mutable.value.copy(remoteSharing = it) },
                onSharingStopped = { mutable.value = mutable.value.copy(sharing = false, deviceAudio = false) },
                onRemoteCamera = { mutable.value = mutable.value.copy(remoteCamera = it) },
                onRemoteMuted = { mutable.value = mutable.value.copy(remoteMuted = it) },
                onCameraStopped = { message -> mutable.value = mutable.value.copy(cameraEnabled = false, error = message) })
            nextIce = android.os.SystemClock.elapsedRealtime() + 45 * 60000
            // Apply controls selected while the private call was still ringing.
            rtc?.mute(mutable.value.muted)
            rtc?.speaker(mutable.value.speaker)
            watchConnection()
        }
        val engine = rtc ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (restartRequested && call.answer != null && now >= nextRestart) {
            nextRestart = now + CallRecovery.NEGOTIATION_MS
            try { app.api.callAction(app.tokens.authorization(), call.id, CallAction("restart", call.answer)).data() }
            catch (failure: Exception) { nextRestart = android.os.SystemClock.elapsedRealtime() + CallRecovery.REACTION_MS; throw failure }
            return
        }
        val restarting = call.state == "ACTIVE" && call.answer == null
        val newRound = restarting && offerSent && (call.caller == email && call.offer == null ||
            call.callee == email && call.offer != null && call.offer != answeredOffer)
        if (newRound || now >= nextIce) {
            val fresh = app.api.callIce(app.tokens.authorization()).data()
            if (rtc !== engine) return
            engine.refreshIce(fresh); nextIce = now + 45 * 60000
        }
        if (newRound) {
            engine.beginRestart(); offerSent = false; answerSet = false; localSdp = null
        }
        if (localSdp != null && localSdp == (if (call.caller == email) call.offer else call.answer)) offerSent = true
        if (call.caller == email && !offerSent) {
            val sdp = localSdp ?: engine.offer().also { localSdp = it }
            if (rtc !== engine) return
            app.api.callAction(app.tokens.authorization(), call.id, CallAction("offer", sdp)).data(); offerSent = true
        } else if (call.callee == email && call.offer != null && !offerSent) {
            answeredOffer = call.offer
            val sdp = localSdp ?: engine.answer(call.offer).also { localSdp = it }
            if (rtc !== engine) return
            app.api.callAction(app.tokens.authorization(), call.id, CallAction("answer", sdp)).data(); offerSent = true
        }
        if (call.caller == email && call.answer != null && !answerSet) { engine.remoteAnswer(call.answer); answerSet = true }
    }
    fun joinRoom(id: Long, name: String) = execute {
        check(mutable.value.call == null && mutable.value.room == null) { "Encerre a chamada atual primeiro" }
        try {
            service()
            val room = app.api.joinCallRoom(app.tokens.authorization(), id).data()
            mutable.value = mutable.value.copy(room = room, roomName = name)
            roomRtc = RoomRtc(app, app.api.callIce(app.tokens.authorization()).data(),
                onConnection = { peer, connected ->
                    val previous = mutable.value.roomConnected
                    mutable.value = mutable.value.copy(roomConnected = if (connected) previous + peer else previous - peer)
                }, onVideo = { peer, track -> roomVideos.value = roomVideos.value + (peer to track) },
                onRemoteSharing = { peer, shared -> val previous = mutable.value.roomSharing; mutable.value = mutable.value.copy(roomSharing = if (shared) previous + peer else previous - peer) },
                onFailure = { message -> mutable.value = mutable.value.copy(error = message) },
                onSharingStopped = { mutable.value = mutable.value.copy(sharing = false, deviceAudio = false) },
                onRemoteCamera = { peer, enabled, primary ->
                    val state = mutable.value
                    mutable.value = state.copy(roomCamera = if (enabled) state.roomCamera + peer else state.roomCamera - peer,
                        roomPrimaryCamera = if (primary) state.roomPrimaryCamera + peer else state.roomPrimaryCamera - peer)
                },
                onRemoteMuted = { peer, muted -> mutable.value = mutable.value.copy(roomMuted = mutable.value.roomMuted + (peer to muted)) },
                onCameraVideo = { peer, track -> roomCameraVideos.value = roomCameraVideos.value + (peer to track) },
                onCameraStopped = { message -> mutable.value = mutable.value.copy(cameraEnabled = false, error = message) },
                onUpgrade = { peer -> viewModelScope.launch {
                    try { mutex.withLock {
                        val active = mutable.value.room
                        if (active != null && active.sessions.any { it.id == peer }) app.api.reconnectRoomPeer(app.tokens.authorization(), active.channelId, peer).data()
                    } } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { mutable.value = mutable.value.copy(notice = "Reconectando o vídeo do canal…") }
                } }, onRecovery = { id ->
                    val snapshot = mutable.value.room
                    val engine = roomRtc
                    val session = snapshot?.sessions?.firstOrNull { it.id == id }
                    if (snapshot != null && session != null && engine != null) {
                        val link = engine.link(id, session.caller == email, session.peer(email))
                        mediaTask("room:$id", { roomRtc === engine && !link.disposed }) { progressRoomPeer(snapshot, session, engine, link) }
                    }
                })
            roomRtc?.mute(mutable.value.muted)
            roomRtc?.speaker(mutable.value.speaker)
            nextIce = android.os.SystemClock.elapsedRealtime() + 45 * 60000
            handleRoom(room)
        } catch (e: Exception) {
            runCatching { app.api.leaveCallRoom(app.tokens.authorization(), id).data() }
            finish("Não foi possível entrar no canal"); throw e
        }
    }
    private suspend fun handleRoom(room: CallRoom) {
        val engine = roomRtc ?: return
        mutable.value = mutable.value.copy(room = room, error = null)
        val ids = room.sessions.map { it.id }.toSet()
        roomVideos.value = roomVideos.value.filterKeys { it in ids }
        roomCameraVideos.value = roomCameraVideos.value.filterKeys { it in ids }
        mutable.value = mutable.value.copy(roomConnected = mutable.value.roomConnected.intersect(ids), roomSharing = mutable.value.roomSharing.intersect(ids),
            roomCamera = mutable.value.roomCamera.intersect(ids), roomPrimaryCamera = mutable.value.roomPrimaryCamera.intersect(ids), roomMuted = mutable.value.roomMuted.filterKeys { it in ids })
        engine.retain(ids)
        mediaJobs.keys.filter { it.startsWith("room:") && it.removePrefix("room:") !in ids }.toList().forEach { mediaJobs.remove(it)?.cancel() }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now >= nextIce) {
            val fresh = app.api.callIce(app.tokens.authorization()).data()
            if (roomRtc !== engine) return
            engine.refreshIce(fresh); nextIce = now + 45 * 60000
        }
        for (call in room.sessions) {
            val link = engine.link(call.id, call.caller == email, call.peer(email))
            mediaTask("room:${call.id}", { roomRtc === engine && !link.disposed }) {
                roomNegotiations.acquire()
                try {
                    if (roomRtc !== engine || link.disposed) return@mediaTask
                    progressRoomPeer(room, call, engine, link)
                } finally { roomNegotiations.release() }
            }
        }
    }
    private suspend fun progressRoomPeer(room: CallRoom, call: CallSession, engine: RoomRtc, link: RoomRtc.Link) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= link.retryAt) {
                link.recovery.claimed(now)
                try {
                    if (roomRtc !== engine || link.disposed) return
                    // Credentials are refreshed once per room before expiry, not once per failed peer.
                    app.api.reconnectRoomPeer(app.tokens.authorization(), room.channelId, call.id).data()
                } catch (failure: Exception) { link.recovery.failed(android.os.SystemClock.elapsedRealtime()); throw failure }
                return
            }
            if (!link.sent && (call.caller == email || call.offer != null)) {
                val sdp = link.local(call.caller == email, if (call.callee == email) call.offer else null)
                if (roomRtc !== engine || link.disposed) return
                app.api.callAction(app.tokens.authorization(), call.id, CallAction(if (call.caller == email) "offer" else "answer", sdp)).data()
                link.sent = true
            }
            if (call.caller == email && call.answer != null && !link.answerSet) link.answer(call.answer)
    }
    private fun setMuted(value: Boolean) { rtc?.mute(value); roomRtc?.mute(value); mutable.value = mutable.value.copy(muted = value) }
    fun mute() { if (!mutable.value.pushToTalk) setMuted(!mutable.value.muted) }
    fun pushToTalk(enabled: Boolean) {
        preferences.edit().putBoolean("push_to_talk", enabled).apply()
        mutable.value = mutable.value.copy(pushToTalk = enabled)
        if (enabled) setMuted(true)
    }
    fun pressToTalk(held: Boolean) { if (mutable.value.pushToTalk) setMuted(!CallPolicy.mayTransmitPushToTalk(true, held, foreground, mutable.value.call != null || mutable.value.room != null)) }
    fun releaseTalk() { if (mutable.value.pushToTalk) setMuted(true) }
    fun speaker() { val value = !mutable.value.speaker; rtc?.speaker(value); roomRtc?.speaker(value); mutable.value = mutable.value.copy(speaker = value) }
    fun camera() = execute {
        roomRtc?.let { engine ->
            if (mutable.value.cameraEnabled) { engine.stopCamera(); mutable.value = mutable.value.copy(cameraEnabled = false); return@execute }
            check(foreground) { "Abra a chamada para ligar a câmera" }
            mutable.value.room?.let { room ->
                check(room.canStream != false) { "Seu cargo não permite usar câmera ou transmitir neste servidor." }
                app.api.roomMedia(app.tokens.authorization(),room.channelId,VoiceMediaState(mutable.value.muted,true,mutable.value.sharing)).data()
            }
            service(camera = true, screen = mutable.value.sharing)
            if (roomRtc !== engine) return@execute
            engine.startCamera(); mutable.value = mutable.value.copy(cameraEnabled = true)
            return@execute
        }
        val engine = rtc ?: return@execute
        if (mutable.value.cameraEnabled) {
            engine.stopCamera()
            mutable.value = mutable.value.copy(cameraEnabled = false)
            return@execute
        }
        if (!mutable.value.connected || mutable.value.sharing) return@execute
        check(foreground) { "Abra a chamada para ligar a câmera" }
        service(camera = true)
        if (rtc !== engine) return@execute
        engine.startCamera()
        mutable.value = mutable.value.copy(cameraEnabled = true)
    }
    fun switchCamera() = execute {
        check(withTimeoutOrNull(5000) { if (roomRtc != null) roomRtc?.switchCamera() else rtc?.switchCamera(); true } == true) { "Não foi possível trocar a câmera. Tente novamente." }
    }
    fun cameraPermissionDenied() { mutable.value = mutable.value.copy(error = "Permita o acesso à câmera para ativar o vídeo.") }
    fun share(permission: Intent) = execute {
        roomRtc?.let { engine ->
            if (mutable.value.sharing) return@execute
            mutable.value.room?.let { room ->
                check(room.canStream != false) { "Seu cargo não permite transmitir neste servidor." }
                app.api.roomMedia(app.tokens.authorization(),room.channelId,VoiceMediaState(mutable.value.muted,mutable.value.cameraEnabled,true)).data()
            }
            service(screen = true, camera = mutable.value.cameraEnabled)
            if (roomRtc !== engine) return@execute
            try {
                engine.share(permission)
                val audioEnabled = android.os.Build.VERSION.SDK_INT >= 29 && runCatching { engine.deviceSound(true) }.isSuccess
                mutable.value = mutable.value.copy(sharing = true, deviceAudio = audioEnabled)
            }
            catch (e: Exception) { engine.stopSharing(); throw e }
            return@execute
        }
        if (!CallPolicy.mayShare(mutable.value.connected, mutable.value.sharing) || mutable.value.cameraEnabled) return@execute
        val engine = rtc ?: return@execute
        service(screen = true)
        if (rtc !== engine) return@execute
        try {
            engine.share(permission)
            val audioEnabled = android.os.Build.VERSION.SDK_INT >= 29 && runCatching { engine.deviceSound(true) }.isSuccess
            mutable.value = mutable.value.copy(sharing = true, deviceAudio = audioEnabled)
        }
        catch (e: Exception) { engine.stopSharing(); throw e }
    }
    fun stopSharing() { rtc?.stopSharing(); roomRtc?.stopSharing(); mutable.value = mutable.value.copy(sharing = false, deviceAudio = false) }
    fun deviceAudio() = execute {
        val value = !mutable.value.deviceAudio
        rtc?.deviceSound(value); roomRtc?.deviceSound(value); mutable.value = mutable.value.copy(deviceAudio = value)
    }
    fun permissionDenied() { mutable.value = mutable.value.copy(error = "Permita o microfone para iniciar ou aceitar a chamada.") }
    private fun watchConnection() {
        if (connectionTimer?.isActive == true) return
        connectionTimer = viewModelScope.launch {
            delay(CallRecovery.REACTION_MS)
            if (!mutable.value.connected && mutable.value.call != null) {
                restartRequested = true; mutable.value = mutable.value.copy(notice = "Reconectando…")
                wake.trySend(Unit)
                mutable.value.call?.let { handle(it) }
            }
        }
    }
    private fun finish(notice: String) {
        mediaEpoch++
        signalingPauseUntil = 0
        mediaJobs.values.forEach { it.cancel() }; mediaJobs.clear()
        connectionTimer?.cancel(); connectionTimer = null
        remoteVideo.value = null; rtc?.close(); rtc = null
        roomVideos.value = emptyMap(); roomRtc?.close(); roomRtc = null
        roomCameraVideos.value = emptyMap(); lastMediaState = null
        CallMediaService.onReady = null; CallMediaService.onStopRequested = null
        app.stopService(Intent(app, CallMediaService::class.java))
        restartRequested = false; nextRestart = 0; nextIce = 0; answeredOffer = null
        offerSent = false; answerSet = false; localSdp = null; acceptedLocally = false
        mutable.value = CallUiState(contacts = mutable.value.contacts, ownAvatarUrl = mutable.value.ownAvatarUrl, notice = notice,
            pushToTalk = mutable.value.pushToTalk, muted = mutable.value.pushToTalk)
    }
    override fun onCleared() { poll.cancel(); end(); finish("Chamada encerrada") }
}
