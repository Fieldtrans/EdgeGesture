package com.example.edgegesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreEngineHardeningTest {
    @Test
    fun pendingDoubleTapRejectsNegativeDeltaAndExpiredEvents() {
        assertTrue(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 0L,
                timeoutMs = 220L,
            ),
        )
        assertTrue(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 220L,
                timeoutMs = 220L,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = -5L,
                timeoutMs = 220L,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 221L,
                timeoutMs = 220L,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.LEFT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 100L,
                timeoutMs = 220L,
            ),
        )
    }

    @Test
    fun postTapDispatchStopsWhenPhysicalOrCancelGenerationChanges() {
        assertTrue(
            OneHandPointer.shouldDispatchPostTap(
                currentPhysicalGen = 5L,
                finishedPhysicalGen = 5L,
                currentCancelGen = 2L,
                finishedCancelGen = 2L,
            ),
        )
        assertFalse(
            OneHandPointer.shouldDispatchPostTap(
                currentPhysicalGen = 6L,
                finishedPhysicalGen = 5L,
                currentCancelGen = 2L,
                finishedCancelGen = 2L,
            ),
        )
        assertFalse(
            OneHandPointer.shouldDispatchPostTap(
                currentPhysicalGen = 5L,
                finishedPhysicalGen = 5L,
                currentCancelGen = 3L,
                finishedCancelGen = 2L,
            ),
        )
    }

    @Test
    fun accessibilityPointerSkipsArrowHeadWhenLineIsTooShort() {
        assertFalse(AccessibilityPointerController.shouldDrawArrowHead(0f, 500f, 0f, 500f, 36f))
        assertFalse(AccessibilityPointerController.shouldDrawArrowHead(0f, 500f, 20f, 520f, 36f))
        assertTrue(AccessibilityPointerController.shouldDrawArrowHead(0f, 500f, 36f, 500f, 36f))
        assertTrue(AccessibilityPointerController.shouldDrawArrowHead(0f, 500f, 30f, 530f, 36f))
    }

    @Test
    fun savedConfigStatusSnapshotValidatesKeysAndResetsOnBootRollover() {
        assertTrue(SavedConfigProvider.isValidStatusKey(GestureConfig.KEY_STATUS_LOADED_AT))
        assertTrue(SavedConfigProvider.isValidStatusKey(GestureConfig.KEY_STATUS_STARTED_AT))
        assertFalse(SavedConfigProvider.isValidStatusKey("arbitrary_key"))

        val initial =
            SavedConfigProvider.StatusSnapshot(
                loadedAt = 1_000L,
                startedAt = 2_000L,
                bootCount = 10,
                message = "boot 10 active",
                hasData = true,
            )
        val sameBoot =
            SavedConfigProvider.nextStatusSnapshot(
                previous = initial,
                key = GestureConfig.KEY_STATUS_LOADED_AT,
                value = 3_000L,
                bootCount = 10,
                message = "refreshed",
            )
        assertEquals(3_000L, sameBoot.loadedAt)
        assertEquals(2_000L, sameBoot.startedAt)
        assertEquals(10, sameBoot.bootCount)

        val nextBoot =
            SavedConfigProvider.nextStatusSnapshot(
                previous = sameBoot,
                key = GestureConfig.KEY_STATUS_LOADED_AT,
                value = 500L,
                bootCount = 11,
                message = "boot 11 loaded",
            )
        assertEquals(500L, nextBoot.loadedAt)
        assertEquals(0L, nextBoot.startedAt)
        assertEquals(11, nextBoot.bootCount)

        val unknownBoot =
            SavedConfigProvider.nextStatusSnapshot(
                previous = nextBoot,
                key = GestureConfig.KEY_STATUS_STARTED_AT,
                value = 800L,
                bootCount = -1,
                message = "started",
            )
        assertEquals(500L, unknownBoot.loadedAt)
        assertEquals(800L, unknownBoot.startedAt)
        assertEquals(11, unknownBoot.bootCount)
    }

    @Test
    fun hapticRateLimitHandlesNormalAndBackwardsClock() {
        assertFalse(HapticEngine.isRateLimited(nowMs = 10L, lastTriggeredMs = 0L))
        assertTrue(HapticEngine.isRateLimited(nowMs = 120L, lastTriggeredMs = 100L))
        assertFalse(HapticEngine.isRateLimited(nowMs = 128L, lastTriggeredMs = 100L))
        assertFalse(HapticEngine.isRateLimited(nowMs = 90L, lastTriggeredMs = 100L))
    }
}
