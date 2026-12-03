package io.legado.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadAloudNotificationChannelsTest {

    @Test
    fun createsChannelOnlyWhenItIsMissing() {
        var createCalls = 0

        ensureChannelCreatedIfMissing(channelExists = false) { createCalls++ }

        assertEquals(1, createCalls)
    }

    @Test
    fun existingChannelIsLeftAloneToPreserveUserSettings() {
        var createCalls = 0

        ensureChannelCreatedIfMissing(channelExists = true) { createCalls++ }

        assertEquals(0, createCalls)
    }

    @Test
    fun channelEnsureRunsBeforeForegroundPromotion() {
        val events = mutableListOf<String>()

        val started = startForegroundAfterEnsuringReadAloudChannel(
            ensureChannel = {
                events += "channel"
                true
            },
            startForeground = { events += "foreground" }
        )

        assertTrue(started)
        assertEquals(listOf("channel", "foreground"), events)
    }

    @Test
    fun foregroundPromotionIsSkippedWhenChannelCannotBeEnsured() {
        var foregroundCalls = 0

        val started = startForegroundAfterEnsuringReadAloudChannel(
            ensureChannel = { false },
            startForeground = { foregroundCalls++ }
        )

        assertFalse(started)
        assertEquals(0, foregroundCalls)
    }
}
