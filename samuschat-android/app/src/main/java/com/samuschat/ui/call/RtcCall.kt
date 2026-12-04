package com.samuschat.ui.call

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.*
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import com.samuschat.BuildConfig
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RtcCall(
    private val context: Context, ice: List<IceServerConfig>, caller: Boolean,
    private val onConnection: (Boolean) -> Unit,
    private val onFailure: (String) -> Unit,
    private val onVideo: (VideoTrack?) -> Unit,
    private val onRemoteSharing: (Boolean) -> Unit,
    private val onSharingStopped: () -> Unit,
    private val onRemoteCamera: (Boolean) -> Unit,
    private val onCameraStopped: (String) -> Unit,
    private val onRemoteMuted: (Boolean) -> Unit = {}
) {
    private val main = Handler(Looper.getMainLooper())
    val egl: EglBase = EglBase.create()
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val previousMode = audioManager.mode
    private val previousSpeaker = audioManager.isSpeakerphoneOn
    @Volatile private var closed = false
    private val factory: PeerConnectionFactory
    private val audioModule: JavaAudioDeviceModule
    private val peer: PeerConnection
    private val audioSource: AudioSource
    private val audioTrack: AudioTrack
    private val videoSource: VideoSource
    private val videoTrack: VideoTrack
    /** The same captured frames sent to the peer, also available for local preview. */
    val localVideo: VideoTrack get() = cameraVideo ?: videoTrack
    private var camera: CameraVideoCapturer? = null
    private var cameraTexture: SurfaceTextureHelper? = null
    private var cameraSource: VideoSource? = null
    private var cameraVideo: VideoTrack? = null
    private var cameraGeneration = 0
    private var screen: ScreenCapturerAndroid? = null
    private var texture: SurfaceTextureHelper? = null
    private var screenSizing: ScreenCaptureMonitor? = null
    private var channel: DataChannel? = null
    private var control: DataChannel? = null
    private var microphoneMuted = false
    private var sharingState = false
    private var sharingGeneration = 0
    private val deviceAudio = DeviceAudio(context)
    private val screenSender: RtpSender
    private val candidates = java.util.concurrent.CopyOnWriteArrayList<GatheredCandidate>()
    @Volatile private var gatheringComplete = false

    init {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
        audioModule = JavaAudioDeviceModule.builder(context).createAudioDeviceModule()
        factory = PeerConnectionFactory.builder().setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        val config = mediaConfiguration(ice)
        peer = checkNotNull(factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                if (state == PeerConnection.IceConnectionState.FAILED) main.post { if (!closed) onFailure("Não foi possível conectar a chamada. Confira a rede e a configuração TURN.") }
            }
            override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
                main.post { if (!closed) onConnection(state == PeerConnection.PeerConnectionState.CONNECTED) }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) { gatheringComplete = state == PeerConnection.IceGatheringState.COMPLETE }
            override fun onIceCandidate(candidate: IceCandidate) {
                candidates.add(GatheredCandidate(candidate.sdpMLineIndex, candidate.sdp))
                if (BuildConfig.DEBUG) android.util.Log.i("CallStats", "gatheredCandidate media=${candidate.sdpMLineIndex}")
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {}
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onDataChannel(dataChannel: DataChannel) { main.post { if (!closed) attachChannel(dataChannel) else dataChannel.dispose() } }
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {
                (receiver.track() as? VideoTrack)?.let { track -> main.post { if (!closed) onVideo(track) } }
            }
        }))
        audioSource = factory.createAudioSource(MediaConstraints())
        audioTrack = factory.createAudioTrack("microphone", audioSource)
        videoSource = factory.createVideoSource(true)
        videoTrack = factory.createVideoTrack("screen", videoSource)
        peer.addTrack(audioTrack, listOf("call")); screenSender = checkNotNull(peer.addTrack(videoTrack, listOf("call")))
        if (caller) {
            attachChannel(peer.createDataChannel("device-audio", DataChannel.Init().apply { ordered = false; maxRetransmits = 0 }))
            attachChannel(peer.createDataChannel("call-control", DataChannel.Init()))
        }
        if (BuildConfig.DEBUG) main.postDelayed(object : Runnable {
            override fun run() {
                if (closed) return
                peer.getStats { report ->
                    val inbound = report.statsMap.values.filter { it.type == "inbound-rtp" }.map {
                        mapOf("kind" to it.members["kind"], "packets" to it.members["packetsReceived"], "frames" to it.members["framesDecoded"],
                            "dropped" to it.members["framesDropped"], "decoder" to it.members["decoderImplementation"],
                            "codec" to report.statsMap[it.members["codecId"] as? String]?.members?.get("mimeType"))
                    }
                    val outbound = report.statsMap.values.filter { it.type == "outbound-rtp" && it.members["kind"] == "video" }.map {
                        mapOf("frames" to it.members["framesEncoded"], "fps" to it.members["framesPerSecond"],
                            "encoder" to it.members["encoderImplementation"], "encodeSeconds" to it.members["totalEncodeTime"],
                            "limitation" to it.members["qualityLimitationReason"])
                    }
                    val transport = report.statsMap.values.firstOrNull { it.type == "transport" && it.members["selectedCandidatePairId"] != null }
                    val pair = report.statsMap[transport?.members?.get("selectedCandidatePairId") as? String]
                    val candidate = report.statsMap[pair?.members?.get("localCandidateId") as? String]
                    android.util.Log.i("CallStats", "inbound=$inbound outbound=$outbound localCandidate=${candidate?.members?.get("candidateType")}")
                }
                main.postDelayed(this, 5000)
            }
        }, 5000)
    }

    private fun attachChannel(value: DataChannel) {
        if (value.label() == "call-control" && control == null) {
            control = value
            value.registerObserver(object : DataChannel.Observer {
                override fun onBufferedAmountChange(previousAmount: Long) {}
                override fun onStateChange() { main.post { if (!closed) sendSharingState() } }
                override fun onMessage(buffer: DataChannel.Buffer) {
                    if (closed || buffer.binary || buffer.data.remaining() > 32) return
                    val bytes = ByteArray(buffer.data.remaining()); buffer.data.get(bytes)
                    val message = String(bytes, Charsets.UTF_8)
                    if (message == "screen:on" || message == "screen:off") main.post { if (!closed) onRemoteSharing(message == "screen:on") }
                    if (message == "camera:on" || message == "camera:off") main.post { if (!closed) onRemoteCamera(message == "camera:on") }
                    if (message == "mic:muted" || message == "mic:active") main.post { if (!closed) onRemoteMuted(message == "mic:muted") }
                }
            })
            return
        }
        if (value.label() != "device-audio" || channel != null) { value.close(); value.dispose(); return }
        channel = value
        value.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() { if (!closed) deviceAudio.advertise(value) }
            override fun onMessage(buffer: DataChannel.Buffer) {
                if (!closed) deviceAudio.receive(value, buffer)
            }
        })
        deviceAudio.advertise(value)
    }

    fun refreshIce(ice: List<IceServerConfig>) { check(peer.setConfiguration(mediaConfiguration(ice))) }
    private val protection = VoiceProtection()
    private val telemetry = MediaTelemetry("direct")
    private var restarting = false
    fun beginRestart() { restarting = true; candidates.clear(); gatheringComplete = false }
    private suspend fun create(offer: Boolean): SessionDescription = suspendCancellableCoroutine { continuation ->
        val observer = object : SdpObserver {
            override fun onCreateSuccess(sdp: SessionDescription) { if (continuation.isActive) continuation.resume(sdp) }
            override fun onCreateFailure(error: String) { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(error)) }
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String) {}
        }
        if (offer) peer.createOffer(observer, MediaConstraints().apply { if (restarting) mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true")) }) else peer.createAnswer(observer, MediaConstraints())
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
    suspend fun offer(): String = localDescription(true)
    suspend fun answer(offer: String): String { set(SessionDescription(SessionDescription.Type.OFFER, offer), false); return localDescription(false) }
    suspend fun remoteAnswer(answer: String) { set(SessionDescription(SessionDescription.Type.ANSWER, answer), false) }
    private suspend fun localDescription(offer: Boolean): String {
        check(!closed) { "Chamada encerrada" }
        set(create(offer), true)
        awaitIceGathering { closed || gatheringComplete }
        check(!closed) { "Chamada encerrada" }
        val sdp = completeSdp(peer.localDescription.description, candidates.toList())
        if (BuildConfig.DEBUG) android.util.Log.i("CallStats", "gatheringComplete candidates=${candidates.size} sdpHasCandidates=${sdp.contains("a=candidate:")}")
        check(sdp.contains("a=candidate:")) { "Nenhum caminho de mídia disponível. Verifique a configuração TURN." }
        restarting = false
        return sdp
    }
    // Keep AudioRecord running: rapid track enable/disable can race its native restart.
    // The audio module replaces microphone samples with silence while muted.
    fun mute(muted: Boolean) { microphoneMuted = muted; if (!closed) { audioModule.setMicrophoneMute(muted); sendSharingState() } }
    fun speaker(enabled: Boolean) { audioManager.isSpeakerphoneOn = enabled }
    fun startCamera() {
        check(!closed && screen == null && camera == null) { "Pare a transmissão antes de ligar a câmera" }
        val generation = ++cameraGeneration
        fun failed(message: String) {
            main.post {
                if (!closed && generation == cameraGeneration) { stopCamera(); onCameraStopped(message) }
            }
        }
        val events = object : CameraVideoCapturer.CameraEventsHandler {
            override fun onCameraError(error: String) = failed("Não foi possível usar a câmera. $error")
            override fun onCameraDisconnected() = failed("A câmera foi desconectada")
            override fun onCameraFreezed(error: String) = failed("A câmera parou de responder. $error")
            override fun onCameraOpening(name: String) {}
            override fun onFirstFrameAvailable() {}
            override fun onCameraClosed() {}
        }
        val enumerator: CameraEnumerator = if (Camera2Enumerator.isSupported(context)) Camera2Enumerator(context) else Camera1Enumerator(true)
        val names = enumerator.deviceNames.sortedBy { !enumerator.isFrontFacing(it) }
        val capturer = names.firstNotNullOfOrNull { enumerator.createCapturer(it, events) }
            ?: throw IllegalStateException("Nenhuma câmera disponível neste dispositivo")
        camera = capturer
        try {
            val source = factory.createVideoSource(false); cameraSource = source
            val track = factory.createVideoTrack("camera", source); cameraVideo = track
            val helper = SurfaceTextureHelper.create("call-camera", egl.eglBaseContext); cameraTexture = helper
            capturer.initialize(helper, context, source.capturerObserver)
            source.adaptOutputFormat(1280, 720, 30)
            configureScreenSender(screenSender, ScreenCaptureProfile(720, 1280, 30, 2_500_000))
            check(screenSender.setTrack(track, false)) { "Não foi possível enviar o vídeo da câmera" }
            capturer.startCapture(1280, 720, 30)
            sendSharingState()
        } catch (error: Exception) { stopCamera(); throw error }
    }
    suspend fun switchCamera(): Unit = suspendCancellableCoroutine { continuation ->
        val capturer = camera
        if (closed || capturer == null) { continuation.resume(Unit); return@suspendCancellableCoroutine }
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) { if (continuation.isActive) continuation.resume(Unit) }
            override fun onCameraSwitchError(error: String) {
                if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Não foi possível trocar a câmera. $error"))
            }
        })
    }
    fun stopCamera() {
        cameraGeneration++
        val capturer = camera; camera = null
        if (capturer == null) return
        screenSender.setTrack(videoTrack, false)
        try { capturer.stopCapture() }
        finally {
            capturer.dispose(); cameraTexture?.dispose(); cameraTexture = null
            cameraVideo?.dispose(); cameraVideo = null; cameraSource?.dispose(); cameraSource = null
            sendSharingState()
        }
    }
    fun share(permission: Intent) {
        check(!closed && screen == null && camera == null) { "Desligue a câmera antes de compartilhar a tela" }
        val generation = ++sharingGeneration
        val capturer = ScreenCapturerAndroid(permission, object : MediaProjection.Callback() {
            override fun onStop() { main.post { if (!closed && generation == sharingGeneration && screen != null) { stopSharing(); onSharingStopped() } } }
            override fun onCapturedContentResize(width: Int, height: Int) {
                main.post { if (!closed && generation == sharingGeneration) screenSizing?.capturedContent(width, height) }
            }
        })
        screen = capturer
        texture = SurfaceTextureHelper.create("call-screen", egl.eglBaseContext)
        capturer.initialize(texture, context, videoSource.capturerObserver)
        val sizing = ScreenCaptureMonitor(context) { size ->
            if (!closed && generation == sharingGeneration && screen === capturer) {
                val profile = screenSizing?.profile ?: return@ScreenCaptureMonitor
                videoSource.adaptOutputFormat(size.width, size.height, profile.fps)
                capturer.changeCaptureFormat(size.width, size.height, profile.fps)
                if (BuildConfig.DEBUG) android.util.Log.i("ScreenCapture", "resized=${size.width}x${size.height}")
            }
        }
        screenSizing = sizing
        configureScreenSender(screenSender, sizing.profile)
        // ScreenCapturerAndroid ignores its fps argument: throttle before encoding.
        videoSource.adaptOutputFormat(sizing.dimensions.width, sizing.dimensions.height, sizing.profile.fps)
        capturer.startCapture(sizing.dimensions.width, sizing.dimensions.height, sizing.profile.fps)
        if (BuildConfig.DEBUG) android.util.Log.i("ScreenCapture", "profile=${sizing.profile} size=${sizing.dimensions}")
        sizing.start()
        sharingState = true; sendSharingState()
    }
    fun deviceSound(enabled: Boolean) {
        if (!enabled) { deviceAudio.stopCapture(); return }
        if (Build.VERSION.SDK_INT < 29) throw IllegalStateException("Áudio do dispositivo requer Android 10 ou superior")
        val projection = checkNotNull(screen?.mediaProjection) { "Compartilhe a tela primeiro" }
        val data = checkNotNull(channel) { "Aguarde a conexão da chamada" }
        check(data.state() == DataChannel.State.OPEN) { "Aguarde a conexão da chamada" }
        deviceAudio.start(projection, { listOf(data) }) { main.post { if (!closed) onFailure("Falha na captura do áudio do dispositivo") } }
    }
    fun stopSharing() {
        screenSizing?.stop(); screenSizing = null
        sharingGeneration++
        deviceAudio.stopCapture()
        val capturer = screen; screen = null
        capturer?.stopCapture(); capturer?.dispose(); texture?.dispose(); texture = null
        sharingState = false; sendSharingState()
    }
    private fun sendSharingState() {
        control?.takeIf { it.state() == DataChannel.State.OPEN }?.let { channel ->
            for (message in listOf(if (sharingState) "screen:on" else "screen:off", if (camera != null) "camera:on" else "camera:off", if (microphoneMuted) "mic:muted" else "mic:active")) {
                channel.send(DataChannel.Buffer(ByteBuffer.wrap(message.toByteArray()), false))
            }
        }
    }
    fun sampleVoice(callback: (Double, Double) -> Unit) {
        if (closed) return
        peer.getStats { report ->
            val (local, remote) = audioLevels(report)
            main.post { if (!closed) { telemetry.sample(report); protection.sample(report, screenSender, screenSizing?.profile); callback(local, remote) } }
        }
    }
    fun close() {
        if (closed) return
        closed = true; stopCamera(); stopSharing(); channel?.unregisterObserver(); channel?.close(); control?.unregisterObserver(); control?.close(); deviceAudio.close()
        peer.close(); peer.dispose(); channel?.dispose(); channel = null; control?.dispose(); control = null
        audioTrack.dispose(); videoTrack.dispose(); audioSource.dispose(); videoSource.dispose(); factory.dispose(); audioModule.release(); egl.release()
        audioManager.isSpeakerphoneOn = previousSpeaker; audioManager.mode = previousMode
    }
}
