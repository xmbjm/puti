package io.legado.app.help

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderProbeBridgeTest {
    @After
    fun clearListener() {
        ReaderProbeBridge.setListener(null)
    }

    @Test
    fun forwardsSessionAndEventToHostListener() {
        var active = "session-1"
        var recordedSession: String? = null
        var recordedEvent: String? = null
        ReaderProbeBridge.setListener(object : ReaderProbeBridge.Listener {
            override fun beginSession(context: android.content.Context?, detail: String): String = "session-1"
            override fun record(
                context: android.content.Context?,
                sessionId: String?,
                event: String,
                detail: String,
            ): Boolean {
                recordedSession = sessionId
                recordedEvent = event
                return true
            }
            override fun activeSessionId(): String = active
            override fun activateSession(sessionId: String?) {
                if (!sessionId.isNullOrBlank()) active = sessionId
            }
        })

        val session = ReaderProbeBridge.beginSession(null, "surface=legado-book-reader")
        assertEquals("session-1", session)
        assertTrue(ReaderProbeBridge.record(null, session, "legado.tts.request", "service=system"))
        assertEquals("session-1", recordedSession)
        assertEquals("legado.tts.request", recordedEvent)
        ReaderProbeBridge.activateSession("session-2")
        assertEquals("session-2", ReaderProbeBridge.activeSessionId())
    }

    @Test
    fun absentHostListenerIsANoop() {
        ReaderProbeBridge.setListener(null)
        assertEquals(null, ReaderProbeBridge.beginSession(null, "surface=legado-book-reader"))
        assertFalse(ReaderProbeBridge.record(null, null, "legado.tts.request", "service=system"))
        assertEquals(null, ReaderProbeBridge.activeSessionId())
    }
}
