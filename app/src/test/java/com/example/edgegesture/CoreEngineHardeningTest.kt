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

    @Test
    fun edgeLongPressOverlayGraceDelayAndFadeInPreventEarlyFlash() {
        assertEquals(110L, EdgeFeedbackOverlay.computeLongPressGraceDelayMs(220L))
        val defaultGrace = EdgeFeedbackOverlay.computeLongPressGraceDelayMs(380L)
        assertTrue(defaultGrace in 180L..210L)
        assertTrue(380L - defaultGrace >= 150L)
        assertEquals(240L, EdgeFeedbackOverlay.computeLongPressGraceDelayMs(700L))

        val a0 = EdgeFeedbackOverlay.computeChargingAlpha(0f)
        val aMid = EdgeFeedbackOverlay.computeChargingAlpha(0.14f)
        val aFull = EdgeFeedbackOverlay.computeChargingAlpha(0.35f)
        assertEquals(0f, a0, 0.0001f)
        assertTrue(aMid > a0 && aMid < 1f)
        assertEquals(1f, aFull, 0.0001f)
        assertTrue(EdgeFeedbackOverlay.computeChargingScale(0f) < EdgeFeedbackOverlay.computeChargingScale(1f))
    }

    @Test
    fun accessibilityExclusionBoundsRespect200dpCapAndZoneMask() {
        assertEquals(null, EdgeAccessibilityService.computeSystemGestureExclusionBounds(2400, 3f, 0))
        assertEquals(null, EdgeAccessibilityService.computeSystemGestureExclusionBounds(0, 3f, EdgeAccessibilityService.ZONE_MASK_ALL))

        val cappedFull =
            EdgeAccessibilityService.computeSystemGestureExclusionBounds(
                overlayHeightPx = 2400,
                density = 3f,
                swipeInMask = EdgeAccessibilityService.ZONE_MASK_ALL,
            )
        assertEquals(900..1500, cappedFull)

        val midOnly =
            EdgeAccessibilityService.computeSystemGestureExclusionBounds(
                overlayHeightPx = 1200,
                density = 3f,
                swipeInMask = EdgeAccessibilityService.ZONE_MASK_MID,
            )
        assertEquals(400..800, midOnly)

        val topAndBottomCapped =
            EdgeAccessibilityService.computeSystemGestureExclusionBounds(
                overlayHeightPx = 1800,
                density = 2f,
                swipeInMask = EdgeAccessibilityService.ZONE_MASK_TOP or EdgeAccessibilityService.ZONE_MASK_BOTTOM,
            )
        assertEquals(700..1100, topAndBottomCapped)
    }

    @Test
    fun accessibilityNativeBackFallbackDetectsInwardHorizontalSwipesOnly() {
        assertFalse(EdgeAccessibilityService.isNativeBackFallbackMove(EdgeGestureDetector.Edge.LEFT, 32f, 4f, 2f))
        assertTrue(EdgeAccessibilityService.isNativeBackFallbackMove(EdgeGestureDetector.Edge.LEFT, 40f, 10f, 2f))
        assertFalse(EdgeAccessibilityService.isNativeBackFallbackMove(EdgeGestureDetector.Edge.LEFT, -40f, 10f, 2f))
        assertFalse(EdgeAccessibilityService.isNativeBackFallbackMove(EdgeGestureDetector.Edge.LEFT, 40f, 45f, 2f))

        assertTrue(EdgeAccessibilityService.isNativeBackFallbackCommit(EdgeGestureDetector.Edge.RIGHT, -70f, 15f, 2f))
        assertFalse(EdgeAccessibilityService.isNativeBackFallbackCommit(EdgeGestureDetector.Edge.RIGHT, -40f, 10f, 2f))
        assertFalse(EdgeAccessibilityService.isNativeBackFallbackCommit(EdgeGestureDetector.Edge.RIGHT, 70f, 10f, 2f))
    }

    @Test
    fun accessibilitySlopAndPassThroughHelpersSupportForgivingTapAndLongPress() {
        assertTrue(EdgeAccessibilityService.isWithinAccessibilitySlop(36f, 16f, 40f))
        assertFalse(EdgeAccessibilityService.isWithinAccessibilitySlop(36f, 36f, 40f))
        assertFalse(EdgeAccessibilityService.isWithinAccessibilitySlop(0f, 0f, -1f))

        assertEquals(248L, EdgeAccessibilityService.computePassThroughDelayMs(doubleTapEnabled = true, doubleTapTimeoutMs = 220L))
        assertEquals(0L, EdgeAccessibilityService.computePassThroughDelayMs(doubleTapEnabled = false, doubleTapTimeoutMs = 220L))

        assertEquals(380L, EdgeAccessibilityService.computeLongPressDelayMs(baseDelayMs = 380L, isPotentialSecondTap = false))
        assertEquals(380L, EdgeAccessibilityService.computeLongPressDelayMs(baseDelayMs = 380L, isPotentialSecondTap = true))
        assertEquals(340L, EdgeAccessibilityService.computeLongPressDelayMs(baseDelayMs = 220L, isPotentialSecondTap = true))

        assertTrue(
            EdgeAccessibilityService.isPotentialSecondTapMatch(
                pendingAction = GestureConfig.ACTION_RECENTS,
                currentAction = GestureConfig.ACTION_RECENTS,
                deltaTimeMs = 180L,
                timeoutMs = 220L,
                dx = 10f,
                dy = 60f,
                slopPx = 160f,
            ),
        )
        assertFalse(
            EdgeAccessibilityService.isPotentialSecondTapMatch(
                pendingAction = GestureConfig.ACTION_RECENTS,
                currentAction = GestureConfig.ACTION_RECENTS,
                deltaTimeMs = 180L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 180f,
                slopPx = 160f,
            ),
        )
        assertFalse(
            EdgeAccessibilityService.isPotentialSecondTapMatch(
                pendingAction = GestureConfig.ACTION_RECENTS,
                currentAction = GestureConfig.ACTION_RECENTS,
                deltaTimeMs = 221L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 0f,
                slopPx = 160f,
            ),
        )
        assertFalse(
            EdgeAccessibilityService.isPotentialSecondTapMatch(
                pendingAction = GestureConfig.ACTION_RECENTS,
                currentAction = GestureConfig.ACTION_BACK,
                deltaTimeMs = 150L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 0f,
                slopPx = 160f,
            ),
        )
    }

    @Test
    fun accessibilityBottomZoneMaskAndBoundsLeaveUnmappedCenterOpen() {
        val prevEnabled = RuntimeGestureConfig.bottomEdgeEnabled
        try {
            RuntimeGestureConfig.bottomEdgeEnabled = false
            assertEquals(0, EdgeAccessibilityService.bottomZoneMask())

            RuntimeGestureConfig.bottomEdgeEnabled = true
            val mask = EdgeAccessibilityService.bottomZoneMask()
            assertTrue((mask and EdgeAccessibilityService.BOTTOM_MASK_LEFT) != 0)
            assertEquals(0, mask and EdgeAccessibilityService.BOTTOM_MASK_MID)
            assertEquals(0, mask and EdgeAccessibilityService.BOTTOM_MASK_RIGHT)

            assertEquals(0..360, EdgeAccessibilityService.computeBottomZoneBounds(1080, "left"))
            assertEquals(360..720, EdgeAccessibilityService.computeBottomZoneBounds(1080, "mid"))
            assertEquals(720..1080, EdgeAccessibilityService.computeBottomZoneBounds(1080, "right"))
        } finally {
            RuntimeGestureConfig.bottomEdgeEnabled = prevEnabled
        }
    }
}
