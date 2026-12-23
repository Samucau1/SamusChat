package com.samuschat.ui.call

import android.os.SystemClock
import org.webrtc.RTCStatsReport

/** Aggregate diagnostic only: no addresses, SDP, tokens or recorded media. */
internal class MediaTelemetry(private val label: String) {
    private var next = 0L
    fun sample(report: RTCStatsReport) {
        val now = SystemClock.elapsedRealtime()
        if (now < next) return
        next = now + 5000
        val transport = report.statsMap.values.firstOrNull { it.type == "transport" && it.members["selectedCandidatePairId"] != null }
        val pair = report.statsMap[transport?.members?.get("selectedCandidatePairId") as? String]
        val local = report.statsMap[pair?.members?.get("localCandidateId") as? String]
        val audio = report.statsMap.values.firstOrNull { it.type == "inbound-rtp" && it.members["kind"] == "audio" }
        fun millis(value: Any?) = (value as? Number)?.toDouble()?.times(1000)?.toLong()
        android.util.Log.i("MediaQuality", "session=$label route=${local?.members?.get("candidateType")} protocol=${local?.members?.get("relayProtocol") ?: local?.members?.get("protocol")} rttMs=${millis(pair?.members?.get("currentRoundTripTime"))} jitterMs=${millis(audio?.members?.get("jitter"))} packets=${audio?.members?.get("packetsReceived")} lost=${audio?.members?.get("packetsLost")} concealed=${audio?.members?.get("concealedSamples")}")
    }
}
