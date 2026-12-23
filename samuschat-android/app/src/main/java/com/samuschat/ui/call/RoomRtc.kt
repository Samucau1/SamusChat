package com.samuschat.ui.call

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import com.samuschat.BuildConfig
import kotlinx.coroutines.*
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One capture/factory shared by the room's peer connections, including screen projection. */
class RoomRtc(
    private val context: Context, private var ice: List<IceServerConfig>,
    private val onConnection: (String, Boolean) -> Unit,
    private val onVideo: (String, VideoTrack) -> Unit,
    private val onRemoteSharing: (String, Boolean) -> Unit,
    private val onFailure: (String) -> Unit,
    private val onSharingStopped: () -> Unit,
    private val onRemoteCamera: (String, Boolean, Boolean) -> Unit = { _, _, _ -> },
    private val onRemoteMuted: (String, Boolean) -> Unit = { _, _ -> },
    private val onCameraVideo: (String, VideoTrack) -> Unit = { _, _ -> },
    private val onCameraStopped: (String) -> Unit = {},
    private val onUpgrade: (String) -> Unit = {},
    private val onRecovery: (String) -> Unit = {}
) {
    val egl = EglBase.create()
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val oldMode = audio.mode
    private val oldSpeaker = audio.isSpeakerphoneOn
    private val module: JavaAudioDeviceModule
    private val factory: PeerConnectionFactory
    private val audioSource: AudioSource
    private val microphone: AudioTrack
    private val videoSource: VideoSource
    private val screenTrack: VideoTrack
    private val cameraBlank: VideoTrack
    private val videoCapabilities = mutableSetOf<String>()
    private var camera: CameraVideoCapturer? = null
    private var cameraTexture: SurfaceTextureHelper? = null
    private var cameraSource: VideoSource? = null
    private var cameraVideo: VideoTrack? = null
    private var cameraGeneration = 0
    private var muted = false
    /** One capture shared by the local preview and every participant's sender. */
    val localVideo: VideoTrack get() = screenTrack
    val localCamera: VideoTrack? get() = cameraVideo
    private val peers = linkedMapOf<String, Link>()
    private var screen: ScreenCapturerAndroid? = null
    private var texture: SurfaceTextureHelper? = null
    private var screenSizing: ScreenCaptureMonitor? = null
    private var generation = 0
    private var sharing = false
    private var closed = false
    private val deviceAudio = DeviceAudio(context)
    private val audioChannels = java.util.concurrent.CopyOnWriteArrayList<DataChannel>()

    init {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
        module = JavaAudioDeviceModule.builder(context).createAudioDeviceModule()
        factory = PeerConnectionFactory.builder().setAudioDeviceModule(module)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
        audioSource = factory.createAudioSource(MediaConstraints())
        microphone = factory.createAudioTrack("room-microphone", audioSource)
        videoSource = factory.createVideoSource(true)
        screenTrack = factory.createVideoTrack("room-screen", videoSource)
        cameraBlank = factory.createVideoTrack("room-camera-placeholder", videoSource).apply { setEnabled(false) }
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        if (BuildConfig.DEBUG) main.postDelayed(object : Runnable {
            override fun run() {
                if (closed) return
                peers.values.forEach { link -> link.peer.getStats { report ->
                    val inbound = report.statsMap.values.filter { it.type == "inbound-rtp" }.map {
                        "kind=${it.members["kind"]} packets=${it.members["packetsReceived"]} frames=${it.members["framesDecoded"]}"
                    }
                    val transport = report.statsMap.values.firstOrNull { it.type == "transport" && it.members["selectedCandidatePairId"] != null }
                    val pair = report.statsMap[transport?.members?.get("selectedCandidatePairId") as? String]
                    val candidate = report.statsMap[pair?.members?.get("localCandidateId") as? String]
                    android.util.Log.i("RoomStats", "peer=${link.id} inbound=$inbound localCandidate=${candidate?.members?.get("candidateType")}")
                } }
                main.postDelayed(this, 5000)
            }
        }, 5000)
    }
    fun refreshIce(fresh: List<IceServerConfig>) {
        ice = fresh
        for (link in peers.values) check(link.peer.setConfiguration(mediaConfiguration(fresh)))
    }
    inner class Link(val id: String, private val caller: Boolean, private val contact: String) {
        private val dual = contact in videoCapabilities
        private var upgrading = false
        private var remoteCamera = false
        private var remotePrimary = true
        val candidates = java.util.concurrent.CopyOnWriteArrayList<GatheredCandidate>()
        @Volatile var gatheringComplete = false
        var control: DataChannel? = null
        var deviceChannel: DataChannel? = null
        var sent = false
        var answerSet = false
        var localSdp: String? = null
        var disposed = false
        internal val protection = VoiceProtection()
        internal val telemetry = MediaTelemetry(id.take(8))
        internal val recovery = RecoveryDeadline()
        val retryAt get() = recovery.dueAt
        var connected = false
        val peer: PeerConnection
        val screenSender: RtpSender
        var cameraSender: RtpSender? = null; private set
        init {
            val config = mediaConfiguration(ice)
            peer = checkNotNull(factory.createPeerConnection(config, object : PeerConnection.Observer {
                override fun onSignalingChange(state: PeerConnection.SignalingState) {}
                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                    if (state == PeerConnection.IceConnectionState.FAILED) main.post { if (!closed && !disposed) { recovery.disconnected(android.os.SystemClock.elapsedRealtime(), immediate = true); onRecovery(id) } }
                }
                override fun onConnectionChange(state: PeerConnection.PeerConnectionState) { main.post { if (!closed && !disposed) {
                    connected = state == PeerConnection.PeerConnectionState.CONNECTED
                    if (connected) { recovery.connected(); applyScreenProfile() }
                    onConnection(id, connected)
                    if (state == PeerConnection.PeerConnectionState.DISCONNECTED) {
                        recovery.disconnected(android.os.SystemClock.elapsedRealtime())
                        main.postDelayed({ if (!closed && !disposed && !connected && android.os.SystemClock.elapsedRealtime() >= retryAt) onRecovery(id) }, CallRecovery.REACTION_MS)
                    }
                } } }
                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) { gatheringComplete = state == PeerConnection.IceGatheringState.COMPLETE }
                override fun onIceCandidate(candidate: IceCandidate) { candidates.add(GatheredCandidate(candidate.sdpMLineIndex, candidate.sdp)) }
                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
                override fun onAddStream(stream: MediaStream) {}
                override fun onRemoveStream(stream: MediaStream) {}
                override fun onRenegotiationNeeded() {}
                override fun onDataChannel(channel: DataChannel) { main.post { if (!closed && !disposed) attach(channel) else channel.dispose() } }
                override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
                    (receiver.track() as? VideoTrack)?.let { track -> main.post { if (!closed && !disposed) {
                        receivedVideo(receiver, track)
                    } } }
                }
            }))
            peer.addTrack(microphone, listOf("room")); screenSender = checkNotNull(peer.addTrack(screenTrack, listOf("room")))
            cameraSender = if (dual) checkNotNull(peer.addTrack(cameraBlank, listOf("room-camera"))) else null
            applyVideo()
            if (caller) {
                attach(peer.createDataChannel("call-control", DataChannel.Init()))
                attach(peer.createDataChannel("device-audio", DataChannel.Init().apply { ordered = false; maxRetransmits = 0 }))
            }
            main.postDelayed({ if (!closed && !disposed && !connected) onFailure("A conexão de mídia do canal expirou. Confira a rede e o TURN.") }, 60000)
        }
        private fun applyScreenProfile() { applyVideo() }
        private fun receivedVideo(receiver: RtpReceiver, track: VideoTrack) {
            val secondary = peer.transceivers.firstOrNull { it.sender.id() == cameraSender?.id() }?.receiver?.id() == receiver.id()
            if (secondary) onCameraVideo(id, track) else onVideo(id, track)
        }
        fun applyVideo() {
            if (closed || disposed) return
            val plan = roomVideoPlan(dual, cameraVideo != null, sharing)
            screenSender.setTrack(if (plan.primaryCamera) cameraVideo else screenTrack, false)
            cameraSender?.setTrack(cameraVideo ?: cameraBlank, false)
            if (sharing) screenSizing?.profile?.let { configureScreenSender(screenSender, it) }
            if (cameraVideo != null && (dual || !sharing)) configureScreenSender(cameraSender ?: screenSender, ScreenCaptureProfile(720,1280,30,2_500_000))
            advertise()
        }
        private fun attach(channel: DataChannel) {
            if (channel.label() == "device-audio" && deviceChannel == null) {
                deviceChannel = channel
                audioChannels.add(channel)
                channel.registerObserver(object : DataChannel.Observer {
                    override fun onBufferedAmountChange(previousAmount: Long) {}
                    override fun onStateChange() { if (!closed && !disposed) deviceAudio.advertise(channel) }
                    override fun onMessage(buffer: DataChannel.Buffer) {
                        if (!closed && !disposed) deviceAudio.receive(channel, buffer)
                    }
                })
                deviceAudio.advertise(channel)
                return
            }
            if (channel.label() != "call-control" || control != null) { channel.close(); channel.dispose(); return }
            control = channel
            channel.registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) {}
                override fun onStateChange() { main.post { if (!closed && !disposed) advertise() } }
                override fun onMessage(buffer: DataChannel.Buffer) {
                    if (closed || disposed || buffer.binary || buffer.data.remaining() > 32) return
                    val bytes = ByteArray(buffer.data.remaining()); buffer.data.get(bytes)
                    val value = String(bytes, Charsets.UTF_8)
                    main.post { if (!closed && !disposed) when (value) {
                        "room-video:v2" -> { videoCapabilities.add(contact); send("room-video:v2:ack") }
                        "room-video:v2:ack" -> if (caller && !dual && !upgrading) { upgrading = true; onUpgrade(id) }
                        "screen:on", "screen:off" -> onRemoteSharing(id, value == "screen:on")
                        "camera:on", "camera:off" -> { remoteCamera = value == "camera:on"; onRemoteCamera(id, remoteCamera, remotePrimary) }
                        "camera:primary", "camera:secondary" -> { remotePrimary = value == "camera:primary"; onRemoteCamera(id, remoteCamera, remotePrimary) }
                        "mic:muted", "mic:active" -> onRemoteMuted(id, value == "mic:muted")
                    } }
                }
            })
            advertise()
        }
        private fun send(value: String) { control?.takeIf { it.state() == DataChannel.State.OPEN }?.send(DataChannel.Buffer(ByteBuffer.wrap(value.toByteArray()), false)) }
        fun advertise() {
            val plan = roomVideoPlan(dual, cameraVideo != null, sharing)
            send("room-video:v2")
            send(if (plan.announceScreen) "screen:on" else "screen:off")
            send(if (dual) "camera:secondary" else "camera:primary")
            send(if (plan.announceCamera) "camera:on" else "camera:off")
            send(if (muted) "mic:muted" else "mic:active")
        }
        private suspend fun create(offer: Boolean): SessionDescription = suspendCancellableCoroutine { continuation ->
            val observer = object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription) { if (continuation.isActive) continuation.resume(sdp) }
                override fun onCreateFailure(error: String) { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(error)) }
                override fun onSetSuccess() {}
                override fun onSetFailure(error: String) {}
            }
            if (offer) peer.createOffer(observer, MediaConstraints()) else peer.createAnswer(observer, MediaConstraints())
        }
        private suspend fun set(sdp: SessionDescription, local: Boolean): Unit = suspendCancellableCoroutine { continuation ->
            val observer = object : SdpObserver {
                override fun onSetSuccess() { if (continuation.isActive) continuation.resume(Unit) }
                override fun onSetFailure(error: String) { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(error)) }
                override fun onCreateSuccess(sdp: SessionDescription) {}
                override fun onCreateFailure(error: String) {}
            }
            if (local) peer.setLocalDescription(observer, sdp) else peer.setRemoteDescription(observer, sdp)
        }
        suspend fun local(offer: Boolean, remoteOffer: String? = null): String {
            localSdp?.let { return it }
            if (remoteOffer != null) set(SessionDescription(SessionDescription.Type.OFFER, remoteOffer), false)
            set(create(offer), true)
            awaitIceGathering { closed || disposed || gatheringComplete }
            check(!closed && !disposed)
            return completeSdp(peer.localDescription.description, candidates.toList()).also { check(it.contains("a=candidate:")); localSdp = it }
        }
        suspend fun answer(sdp: String) { set(SessionDescription(SessionDescription.Type.ANSWER, sdp), false); answerSet = true }
        fun close() { disposed = true; deviceChannel?.let { audioChannels.remove(it); deviceAudio.detach(it); it.unregisterObserver(); it.close(); it.dispose() }; deviceChannel = null; control?.unregisterObserver(); control?.close(); peer.close(); peer.dispose(); control?.dispose(); control = null }
    }
    fun link(id: String, caller: Boolean, contact: String = ""): Link = peers.getOrPut(id) { Link(id, caller, contact) }
    fun retain(ids: Set<String>) { peers.keys.filter { it !in ids }.forEach { peers.remove(it)?.close() } }
    fun mute(value: Boolean) { muted = value; if (!closed) { module.setMicrophoneMute(value); peers.values.forEach { it.advertise() } } }
    fun speaker(value: Boolean) { audio.isSpeakerphoneOn = value }
    fun startCamera() {
        check(!closed && camera == null)
        val current = ++cameraGeneration
        fun failed(message: String) { main.post { if (!closed && cameraGeneration == current) { stopCamera(); onCameraStopped(message) } } }
        val events = object : CameraVideoCapturer.CameraEventsHandler {
            override fun onCameraError(error: String) = failed("Não foi possível usar a câmera. $error")
            override fun onCameraDisconnected() = failed("A câmera foi desconectada")
            override fun onCameraFreezed(error: String) = failed("A câmera parou de responder. $error")
            override fun onCameraOpening(name: String) {}
            override fun onFirstFrameAvailable() {}
            override fun onCameraClosed() {}
        }
        val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator(true)
        val capturer = enumerator.deviceNames.sortedBy { !enumerator.isFrontFacing(it) }.firstNotNullOfOrNull { enumerator.createCapturer(it, events) }
            ?: throw IllegalStateException("Nenhuma câmera disponível")
        camera = capturer
        try {
            val source = factory.createVideoSource(false); cameraSource = source
            cameraVideo = factory.createVideoTrack("room-camera", source)
            val helper = SurfaceTextureHelper.create("room-camera", egl.eglBaseContext); cameraTexture = helper
            capturer.initialize(helper, context, source.capturerObserver); source.adaptOutputFormat(1280,720,30)
            capturer.startCapture(1280,720,30); peers.values.forEach { it.applyVideo() }
        } catch (error: Exception) { stopCamera(); throw error }
    }
    suspend fun switchCamera(): Unit = suspendCancellableCoroutine { continuation ->
        val capturer = camera
        if (closed || capturer == null) { continuation.resume(Unit); return@suspendCancellableCoroutine }
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) { if (continuation.isActive) continuation.resume(Unit) }
            override fun onCameraSwitchError(error: String) { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(error)) }
        })
    }
    fun stopCamera() {
        cameraGeneration++
        val capture = camera; camera = null
        val track = cameraVideo; cameraVideo = null
        peers.values.forEach { it.applyVideo() }
        try { capture?.stopCapture() } finally { capture?.dispose(); cameraTexture?.dispose(); cameraTexture = null; track?.dispose(); cameraSource?.dispose(); cameraSource = null }
    }
    fun deviceSound(enabled: Boolean) {
        if (!enabled) { deviceAudio.stopCapture(); return }
        if (android.os.Build.VERSION.SDK_INT < 29) throw IllegalStateException("Áudio do dispositivo requer Android 10 ou superior")
        val projection = checkNotNull(screen?.mediaProjection) { "Compartilhe a tela primeiro" }
        deviceAudio.start(projection, { audioChannels.toList() }) {
            main.post { if (!closed) onFailure("Falha na captura do áudio do dispositivo") }
        }
    }
    fun share(permission: Intent) {
        check(!closed && screen == null)
        val current = ++generation
        val capturer = ScreenCapturerAndroid(permission, object : MediaProjection.Callback() {
            override fun onStop() { main.post { if (!closed && current == generation && screen != null) { stopSharing(); onSharingStopped() } } }
            override fun onCapturedContentResize(width: Int, height: Int) {
                main.post { if (!closed && current == generation) screenSizing?.capturedContent(width, height) }
            }
        })
        screen = capturer
        texture = SurfaceTextureHelper.create("room-screen", egl.eglBaseContext)
        capturer.initialize(texture, context, videoSource.capturerObserver)
        val sizing = ScreenCaptureMonitor(context) { size ->
            if (!closed && current == generation && screen === capturer) {
                val profile = screenSizing?.profile ?: return@ScreenCaptureMonitor
                videoSource.adaptOutputFormat(size.width, size.height, profile.fps)
                capturer.changeCaptureFormat(size.width, size.height, profile.fps)
                if (BuildConfig.DEBUG) android.util.Log.i("ScreenCapture", "resized=${size.width}x${size.height}")
            }
        }
        screenSizing = sizing
        peers.values.forEach { configureScreenSender(it.screenSender, sizing.profile) }
        videoSource.adaptOutputFormat(sizing.dimensions.width, sizing.dimensions.height, sizing.profile.fps)
        capturer.startCapture(sizing.dimensions.width, sizing.dimensions.height, sizing.profile.fps)
        if (BuildConfig.DEBUG) android.util.Log.i("ScreenCapture", "room profile=${sizing.profile} size=${sizing.dimensions}")
        sizing.start()
        sharing = true; peers.values.forEach { it.applyVideo() }
    }
    fun stopSharing() {
        deviceAudio.stopCapture()
        screenSizing?.stop(); screenSizing = null
        generation++
        val capture = screen; screen = null
        capture?.stopCapture(); capture?.dispose(); texture?.dispose(); texture = null
        sharing = false; peers.values.forEach { it.applyVideo() }
    }
    fun sampleVoice(callback: (String, Double, Double) -> Unit) {
        if (closed) return
        peers.values.forEach { link -> link.peer.getStats { report ->
            val (local, remote) = audioLevels(report)
            main.post { if (!closed && !link.disposed) { link.telemetry.sample(report); link.protection.sample(report, link.screenSender, screenSizing?.profile); callback(link.id, local, remote) } }
        } }
    }
    fun close() {
        if (closed) return
        stopCamera(); closed = true; stopSharing(); peers.values.forEach { it.close() }; peers.clear(); deviceAudio.close()
        microphone.dispose(); cameraBlank.dispose(); screenTrack.dispose(); audioSource.dispose(); videoSource.dispose(); factory.dispose(); module.release(); egl.release()
        audio.isSpeakerphoneOn = oldSpeaker; audio.mode = oldMode
    }
}
