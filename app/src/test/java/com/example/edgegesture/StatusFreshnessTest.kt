package com.example.edgegesture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusFreshnessTest {
    @Test
    fun `rejects zero negative or future timestamps`() {
        assertFalse(DebugLog.isStatusFresh(timestamp = 0L, nowElapsedMs = 10_000L, savedBootCount = 5, currentBootCount = 5))
        assertFalse(DebugLog.isStatusFresh(timestamp = -1L, nowElapsedMs = 10_000L, savedBootCount = 5, currentBootCount = 5))
        assertFalse(DebugLog.isStatusFresh(timestamp = 10_001L, nowElapsedMs = 10_000L, savedBootCount = 5, currentBootCount = 5))
    }

    @Test
    fun `matches same boot count and rejects previous boot`() {
        assertTrue(DebugLog.isStatusFresh(timestamp = 5_000L, nowElapsedMs = 10_000L, savedBootCount = 7, currentBootCount = 7))
        assertFalse(DebugLog.isStatusFresh(timestamp = 5_000L, nowElapsedMs = 10_000L, savedBootCount = 6, currentBootCount = 7))
    }

    @Test
    fun `falls back to timestamp check when boot count is unavailable`() {
        assertTrue(DebugLog.isStatusFresh(timestamp = 5_000L, nowElapsedMs = 10_000L, savedBootCount = -1, currentBootCount = 7))
        assertTrue(DebugLog.isStatusFresh(timestamp = 5_000L, nowElapsedMs = 10_000L, savedBootCount = 7, currentBootCount = -1))
        assertTrue(DebugLog.isStatusFresh(timestamp = 5_000L, nowElapsedMs = 10_000L, savedBootCount = -1, currentBootCount = -1))
    }
}
