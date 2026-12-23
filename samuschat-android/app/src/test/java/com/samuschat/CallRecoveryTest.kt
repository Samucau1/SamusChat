package com.samuschat

import com.samuschat.ui.call.RecoveryDeadline
import org.junit.Assert.*
import org.junit.Test

class CallRecoveryTest {
    @Test fun repeatedDisconnectEventsDoNotPostponeOneSecondReaction() {
        val state = RecoveryDeadline()
        state.disconnected(100)
        state.disconnected(900)
        assertEquals(1100L, state.dueAt)
    }
    @Test fun failureReactsImmediatelyButDoesNotReplaceInFlightNegotiation() {
        val state = RecoveryDeadline()
        state.disconnected(100, immediate = true)
        assertEquals(100L, state.dueAt)
        state.claimed(100)
        state.disconnected(200, immediate = true)
        assertEquals(20100L, state.dueAt)
        state.failed(500)
        assertEquals(1500L, state.dueAt)
        state.connected()
        assertEquals(Long.MAX_VALUE, state.dueAt)
    }
}
