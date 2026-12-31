package com.example.edgegesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScrollActionEngineTest {
    @Test
    fun clickSparkBurst_generatesValidBoundedSparksPerKind() {
        val tapBurst = OverlayMotion.ClickSparkBurst.create(OverlayMotion.FeedbackKind.TAP, Random(42))
        val longPressBurst = OverlayMotion.ClickSparkBurst.create(OverlayMotion.FeedbackKind.LONG_PRESS, Random(42))
        val dragBurst = OverlayMotion.ClickSparkBurst.create(OverlayMotion.FeedbackKind.DRAG, Random(42))

        assertEquals(8, tapBurst.count)
        assertEquals(10, longPressBurst.count)
        assertEquals(6, dragBurst.count)

        for (burst in listOf(tapBurst, longPressBurst, dragBurst)) {
            assertTrue(burst.distanceScales.all { it in 0.89f..1.13f })
            assertTrue(burst.lengthScales.all { it in 0.85f..1.15f })
        }
        assertTrue(OverlayMotion.clickSparkDurationMs(OverlayMotion.FeedbackKind.TAP) >= 240L)
        assertTrue(OverlayMotion.clickSparkOverlaySizeDp(OverlayMotion.FeedbackKind.LONG_PRESS) >= 96f)

        val fan = OverlayMotion.ClickSparkBurst.createFan(count = 7, directionDeg = 0f, spreadDeg = 152f, random = Random(42))
        assertEquals(7, fan.count)
        assertTrue("Left-edge fan sparks should point inward (+x)", fan.angles.all { kotlin.math.cos(it) > 0f })
    }

    @Test
    fun edgeLongPressCenter_sitsOneThumbAboveTriggerAndFlipsNearTop() {
        val density = 3f
        val (rx, ry) =
            EdgeFeedbackOverlay.computeLongPressCenter(
                edge = EdgeGestureDetector.Edge.RIGHT,
                x = 1080f,
                y = 1200f,
                screenW = 1080,
                screenH = 2400,
                density = density,
            )
        assertTrue("Right edge indicator should sit inward from bezel", rx < 1080f - 25f * density)
        assertEquals(1200f - 56f * density, ry, 0.5f)

        val (_, flippedY) =
            EdgeFeedbackOverlay.computeLongPressCenter(
                edge = EdgeGestureDetector.Edge.LEFT,
                x = 0f,
                y = 60f,
                screenW = 1080,
                screenH = 2400,
                density = density,
            )
        assertTrue("Near top of screen, indicator should flip below trigger point", flippedY > 60f + 40f * density)
    }

    @Test
    fun topFling_dragsDownwardAndStaysBelowPullToRefreshThreshold() {
        val density = 3f
        val spec =
            ScrollActionEngine.computeFlingSpec(
                direction = ScrollActionEngine.Direction.TOP,
                screenWidth = 1080f,
                screenHeight = 2400f,
                density = density,
            )

        assertEquals(540f, spec.x, 0.5f)
        assertEquals("Single fling prevents repeated boundary spring twitching", 1, spec.repeatCount)
        assertTrue("TOP fling must drag downward (endY > startY)", spec.endY > spec.startY)
        val dragDp = (spec.endY - spec.startY) / density
        assertTrue("TOP drag distance ($dragDp dp) must stay safely below 120dp pull-to-refresh", dragDp <= 100f)
        assertTrue("TOP drag distance ($dragDp dp) must exceed touch slop", dragDp >= 56f)
        assertTrue("TOP fling velocity must be fast (>= 2000 dp/s)", dragDp / (spec.durationMs / 1000f) >= 2000f)
    }

    @Test
    fun bottomFling_dragsUpwardWithHighVelocityInSafeVerticalBand() {
        val density = 3f
        val spec =
            ScrollActionEngine.computeFlingSpec(
                direction = ScrollActionEngine.Direction.BOTTOM,
                screenWidth = 1080f,
                screenHeight = 2400f,
                density = density,
            )

        assertEquals(540f, spec.x, 0.5f)
        assertTrue("BOTTOM fling must drag upward (endY < startY)", spec.endY < spec.startY)
        assertTrue("startY should stay clear of bottom gesture bar", spec.startY <= 2400f * 0.78f)
        assertTrue("endY should stay clear of top status bar", spec.endY >= 2400f * 0.20f)
        val dragDp = (spec.startY - spec.endY) / density
        assertTrue("BOTTOM fling velocity must be fast (>= 3000 dp/s)", dragDp / (spec.durationMs / 1000f) >= 3000f)
    }

    @Test
    fun selectScrollCandidate_prefersCenterLargestActionableAndDetectsBoundary() {
        val fullListAtMiddle =
            ScrollActionEngine.ScrollNodeCandidate(
                id = 1,
                left = 0,
                top = 120,
                right = 1080,
                bottom = 2280,
                supportsForward = true,
                supportsBackward = true,
            )
        val sideBanner =
            ScrollActionEngine.ScrollNodeCandidate(
                id = 2,
                left = 0,
                top = 120,
                right = 1080,
                bottom = 600,
                supportsForward = true,
                supportsBackward = true,
            )

        val picked =
            ScrollActionEngine.selectScrollCandidate(
                candidates = listOf(sideBanner, fullListAtMiddle),
                direction = ScrollActionEngine.Direction.TOP,
                screenWidth = 1080f,
                screenHeight = 2400f,
            )
        assertEquals(ScrollActionEngine.ScrollNodeSelection.Scrollable(1), picked)

        // Already at top: only forward scroll is advertised.
        val listAtTop = fullListAtMiddle.copy(supportsBackward = false, supportsForward = true)
        val boundaryTop =
            ScrollActionEngine.selectScrollCandidate(
                candidates = listOf(listAtTop),
                direction = ScrollActionEngine.Direction.TOP,
                screenWidth = 1080f,
                screenHeight = 2400f,
            )
        assertEquals(ScrollActionEngine.ScrollNodeSelection.AlreadyAtBoundary, boundaryTop)

        // Already at bottom: only backward scroll is advertised.
        val listAtBottom = fullListAtMiddle.copy(supportsBackward = true, supportsForward = false)
        val boundaryBottom =
            ScrollActionEngine.selectScrollCandidate(
                candidates = listOf(listAtBottom),
                direction = ScrollActionEngine.Direction.BOTTOM,
                screenWidth = 1080f,
                screenHeight = 2400f,
            )
        assertEquals(ScrollActionEngine.ScrollNodeSelection.AlreadyAtBoundary, boundaryBottom)

        // Empty list falls back to gesture flings.
        val none =
            ScrollActionEngine.selectScrollCandidate(
                candidates = emptyList(),
                direction = ScrollActionEngine.Direction.TOP,
                screenWidth = 1080f,
                screenHeight = 2400f,
            )
        assertEquals(ScrollActionEngine.ScrollNodeSelection.NoneFound, none)
    }

    @Test
    fun scrollActions_areAllowedInEdgeGesturesDoubleTapPieAndSubGesture() {
        val actions =
            listOf(
                GestureConfig.ACTION_SCROLL_TO_TOP,
                GestureConfig.ACTION_SCROLL_TO_BOTTOM,
                GestureConfig.ACTION_FREEFORM,
            )
        for (action in actions) {
            assertTrue(action in GestureConfig.actionValues)
            assertEquals(action, GestureConfig.sanitizeAction(GestureConfig.GESTURE_SWIPE_UP, action))
            assertEquals(action, GestureConfig.sanitizeAction(GestureConfig.GESTURE_DOUBLE_CLICK, action))
            assertEquals(action, GestureConfig.sanitizeAction(GestureConfig.GESTURE_LONG_PRESS, action))
            assertTrue(action in PIE_SYSTEM_ACTIONS)
            assertTrue(action in SUB_GESTURE_SYSTEM_ACTIONS)
            assertEquals(action, sanitizeSlotAction(action, allowPie = false, allowSubGesture = false))
            assertEquals(action, sanitizeSlotAction(action, allowPie = true, allowSubGesture = false))
        }
    }
}
