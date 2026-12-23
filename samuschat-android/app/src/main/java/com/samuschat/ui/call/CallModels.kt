package com.samuschat.ui.call

data class CallContact(val email: String, val username: String, val avatarUrl: String? = null,
    val muted: Boolean? = null, val cameraEnabled: Boolean? = null, val sharing: Boolean? = null)
data class VoicePresence(val channelId: Long, val participants: List<CallContact>)
data class VoiceMediaState(val muted: Boolean, val cameraEnabled: Boolean, val sharing: Boolean)
data class IceServerConfig(val urls: List<String>, val username: String, val credential: String)
data class CallInvite(val callee: String, val requestId: String)
data class CallAction(val action: String, val sdp: String? = null)
data class CallRoom(val channelId: Long, val participants: List<CallContact>, val sessions: List<CallSession>, val capacity: Int, val canStream: Boolean? = null)
data class CallSession(val id: String, val caller: String, val callee: String, val state: String, val offer: String?, val answer: String?, val channelId: Long? = null) {
    val ended get() = state in setOf("ENDED", "DECLINED", "EXPIRED")
    fun peer(email: String) = if (caller == email) callee else caller
}

object CallPolicy {
    fun mayTransmitPushToTalk(enabled: Boolean, held: Boolean, foreground: Boolean, active: Boolean) = enabled && held && foreground && active
    fun mayAccept(call: CallSession?, email: String) = call?.state == "RINGING" && call.callee == email
    fun mayShare(connected: Boolean, sharing: Boolean) = connected && !sharing
    fun validAudioPacket(bytes: Int) = bytes == 640 // 20 ms, 16 kHz, mono PCM16
    fun mayQueueAudio(buffered: Long) = buffered < 640 * 5 // at most 100 ms queued
}

data class RoomVideoPlan(val primaryCamera: Boolean, val secondaryCamera: Boolean, val announceScreen: Boolean, val announceCamera: Boolean)
fun roomVideoPlan(dual: Boolean, camera: Boolean, sharing: Boolean) = RoomVideoPlan(
    primaryCamera = camera && !dual && !sharing, secondaryCamera = camera && dual,
    announceScreen = sharing || camera && !dual, announceCamera = camera && (dual || !sharing))
