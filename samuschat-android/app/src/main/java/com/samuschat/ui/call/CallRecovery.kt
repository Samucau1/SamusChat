package com.samuschat.ui.call

/** React quickly, but never replace an ICE negotiation that is still in flight. */
internal object CallRecovery {
    const val REACTION_MS = 1000L
    const val NEGOTIATION_MS = 20000L
    const val POLL_MS = 1000L
}

internal class RecoveryDeadline {
    var dueAt = Long.MAX_VALUE; private set
    private var negotiatingUntil = 0L
    fun disconnected(now: Long, immediate: Boolean = false) {
        dueAt = minOf(dueAt, maxOf(negotiatingUntil, now + if (immediate) 0 else CallRecovery.REACTION_MS))
    }
    fun connected() { dueAt = Long.MAX_VALUE; negotiatingUntil = 0 }
    fun claimed(now: Long) { negotiatingUntil = now + CallRecovery.NEGOTIATION_MS; dueAt = negotiatingUntil }
    fun failed(now: Long) { negotiatingUntil = 0; dueAt = now + CallRecovery.REACTION_MS }
}
