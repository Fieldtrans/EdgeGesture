package com.example.edgegesture

import android.view.MotionEvent
import com.example.edgegesture.data.model.SettingsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomSwipeRecentsBridgeTest {
    private val width = 1080f
    private val height = 2400f
    private val density = 3f

    @Test
    fun bottomAnchorStaysNearBottomCenter() {
        val (ax, ay) = BottomSwipeRecentsBridge.bottomAnchor(width, height, density)
        assertEquals(540f, ax, 0.01f)
        assertEquals(2394f, ay, 0.01f)
    }

    @Test
    fun computeVirtualPointMapsSwipeDownUpAndBackToCancelZone() {
        val (_, anchorY) = BottomSwipeRecentsBridge.bottomAnchor(width, height, density)
        val primerPx = BottomSwipeRecentsBridge.PRIMER_STEP_DP.last() * density

        val atClaim =
            BottomSwipeRecentsBridge.computeVirtualPoint(
                gesture = GestureConfig.GESTURE_SWIPE_DOWN,
                edge = EdgeGestureDetector.Edge.RIGHT,
                claimX = 1040f,
                claimY = 900f,
                rawX = 1040f,
                rawY = 900f,
                screenWidth = width,
                screenHeight = height,
                density = density,
            )
        assertEquals(540f, atClaim.x, 0.01f)
        assertEquals(anchorY - primerPx, atClaim.y, 0.01f)
        assertEquals(primerPx, atClaim.liftPx, 0.01f)

        val draggedDown =
            BottomSwipeRecentsBridge.computeVirtualPoint(
                gesture = GestureConfig.GESTURE_SWIPE_DOWN,
                edge = EdgeGestureDetector.Edge.RIGHT,
                claimX = 1040f,
                claimY = 900f,
                rawX = 840f,
                rawY = 1100f,
                screenWidth = width,
                screenHeight = height,
                density = density,
            )
        assertEquals(540f - 200f * BottomSwipeRecentsBridge.LATERAL_GAIN, draggedDown.x, 0.01f)
        assertEquals(primerPx + 200f * BottomSwipeRecentsBridge.VERTICAL_GAIN, draggedDown.liftPx, 0.01f)

        val draggedBackUp =
            BottomSwipeRecentsBridge.computeVirtualPoint(
                gesture = GestureConfig.GESTURE_SWIPE_DOWN,
                edge = EdgeGestureDetector.Edge.RIGHT,
                claimX = 1040f,
                claimY = 900f,
                rawX = 1040f,
                rawY = 760f,
                screenWidth = width,
                screenHeight = height,
                density = density,
            )
        assertEquals(anchorY, draggedBackUp.y, 0.01f)
        assertEquals(0f, draggedBackUp.liftPx, 0.01f)
    }

    @Test
    fun computeVirtualPointHandlesSwipeUpAndSwipeIn() {
        val primerPx = BottomSwipeRecentsBridge.PRIMER_STEP_DP.last() * density

        val up =
            BottomSwipeRecentsBridge.computeVirtualPoint(
                gesture = GestureConfig.GESTURE_SWIPE_UP,
                edge = EdgeGestureDetector.Edge.RIGHT,
                claimX = 1040f,
                claimY = 1400f,
                rawX = 1040f,
                rawY = 1280f,
                screenWidth = width,
                screenHeight = height,
                density = density,
            )
        assertEquals(primerPx + 120f * BottomSwipeRecentsBridge.VERTICAL_GAIN, up.liftPx, 0.01f)

        val rightIn =
            BottomSwipeRecentsBridge.computeVirtualPoint(
                gesture = GestureConfig.GESTURE_SWIPE_IN,
                edge = EdgeGestureDetector.Edge.RIGHT,
                claimX = 960f,
                claimY = 1400f,
                rawX = 840f,
                rawY = 1400f,
                screenWidth = width,
                screenHeight = height,
                density = density,
            )
        assertEquals(primerPx + 120f * BottomSwipeRecentsBridge.VERTICAL_GAIN, rightIn.liftPx, 0.01f)

        val leftIn =
            BottomSwipeRecentsBridge.computeVirtualPoint(
                gesture = GestureConfig.GESTURE_SWIPE_IN,
                edge = EdgeGestureDetector.Edge.LEFT,
                claimX = 120f,
                claimY = 1400f,
                rawX = 240f,
                rawY = 1400f,
                screenWidth = width,
                screenHeight = height,
                density = density,
            )
        assertEquals(primerPx + 120f * BottomSwipeRecentsBridge.VERTICAL_GAIN, leftIn.liftPx, 0.01f)
    }

    @Test
    fun computePrimerFramesAreMonotonicFromZeroTo42Dp() {
        val frames = BottomSwipeRecentsBridge.computePrimerFrames(1_000L, 540f, 2394f, density)
        assertEquals(4, frames.size)
        assertEquals(MotionEvent.ACTION_DOWN, frames.first().action)
        assertEquals(976L, frames.first().eventTimeMs)
        assertEquals(2394f, frames.first().y, 0.01f)
        for (i in 1 until frames.size) {
            assertEquals(MotionEvent.ACTION_MOVE, frames[i].action)
            assertTrue(frames[i].eventTimeMs > frames[i - 1].eventTimeMs)
            assertTrue(frames[i].y < frames[i - 1].y)
        }
        assertEquals(1_000L, frames.last().eventTimeMs)
        assertEquals(2394f - 42f * density, frames.last().y, 0.01f)
    }

    @Test
    fun evaluateReleasePlanCoversCancelImmediateUpAndSettle() {
        assertEquals(
            BottomSwipeRecentsBridge.ReleasePlan.Cancel,
            BottomSwipeRecentsBridge.evaluateReleasePlan(20f * density, 500L, density),
        )
        assertEquals(
            BottomSwipeRecentsBridge.ReleasePlan.ImmediateUp,
            BottomSwipeRecentsBridge.evaluateReleasePlan(140f * density, 200L, density),
        )

        val flick =
            BottomSwipeRecentsBridge.evaluateReleasePlan(65f * density, 0L, density)
                as BottomSwipeRecentsBridge.ReleasePlan.GlideAndHold
        assertEquals(152f * density, flick.targetLiftPx, 0.01f)
        assertEquals(96L, flick.glideMs)
        assertEquals(152L, flick.holdMs)

        val highMoving =
            BottomSwipeRecentsBridge.evaluateReleasePlan(170f * density, 20L, density)
                as BottomSwipeRecentsBridge.ReleasePlan.GlideAndHold
        assertEquals(174f * density, highMoving.targetLiftPx, 0.01f)
        assertEquals(0L, highMoving.glideMs)
        assertEquals(132L, highMoving.holdMs)
    }

    @Test
    fun computeSettleYDeceleratesSmoothlyWithZeroVelocityTail() {
        val startY = 2200f
        val targetY = 1938f
        val creepPx = BottomSwipeRecentsBridge.SETTLE_CREEP_DP * density
        val glideMs = BottomSwipeRecentsBridge.SETTLE_GLIDE_MS
        val holdMs = BottomSwipeRecentsBridge.SETTLE_HOLD_MS
        val totalMs = glideMs + holdMs

        var prevY = startY
        var t = 0L
        while (t <= totalMs) {
            val y = BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, t, glideMs, holdMs)
            assertTrue("expected non-increasing y at t=$t (y=$y prev=$prevY)", y <= prevY + 0.001f)
            prevY = y
            t += BottomSwipeRecentsBridge.SETTLE_FRAME_MS
        }

        val glideStep =
            BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, 0L, glideMs, holdMs) -
                BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, 8L, glideMs, holdMs)
        val creepStep =
            BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, 104L, glideMs, holdMs) -
                BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, 112L, glideMs, holdMs)
        assertTrue("expected creep step ($creepStep) < initial glide step ($glideStep)", creepStep < glideStep)

        val tailStart = totalMs - BottomSwipeRecentsBridge.FINAL_ZERO_VEL_MS
        assertEquals(
            targetY,
            BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, tailStart, glideMs, holdMs),
            0.01f,
        )
        assertEquals(
            targetY,
            BottomSwipeRecentsBridge.computeSettleY(startY, targetY, creepPx, totalMs, glideMs, holdMs),
            0.01f,
        )
    }

    @Test
    fun supportedActionsIncludeHomeAndRecentsOnly() {
        assertTrue(BottomSwipeRecentsBridge.isSupportedAction(GestureConfig.ACTION_RECENTS))
        assertTrue(BottomSwipeRecentsBridge.isSupportedAction(GestureConfig.ACTION_HOME))
        assertFalse(BottomSwipeRecentsBridge.isSupportedAction(GestureConfig.ACTION_BACK))
        assertFalse(BottomSwipeRecentsBridge.isSupportedAction(GestureConfig.ACTION_NONE))

        assertEquals(
            BottomSwipeRecentsBridge.TargetMode.RECENTS,
            BottomSwipeRecentsBridge.targetModeForAction(GestureConfig.ACTION_RECENTS),
        )
        assertEquals(
            BottomSwipeRecentsBridge.TargetMode.HOME,
            BottomSwipeRecentsBridge.targetModeForAction(GestureConfig.ACTION_HOME),
        )
        assertEquals(
            null,
            BottomSwipeRecentsBridge.targetModeForAction(GestureConfig.ACTION_BACK),
        )
    }

    @Test
    fun evaluateHomeReleasePlanCoversCancelImmediateUpShortFlickSlowDragAndLateralDominance() {
        assertEquals(
            BottomSwipeRecentsBridge.ReleasePlan.Cancel,
            BottomSwipeRecentsBridge.evaluateHomeReleasePlan(
                liftPx = 20f * density,
                upwardVelocityPxPerMs = 2.0f * density,
                lateralVelocityPxPerMs = 0f,
                stillDurationMs = 0L,
                pauseBeforeUpMs = 8L,
                density = density,
            ),
        )
        assertEquals(
            BottomSwipeRecentsBridge.ReleasePlan.ImmediateUp,
            BottomSwipeRecentsBridge.evaluateHomeReleasePlan(
                liftPx = 110f * density,
                upwardVelocityPxPerMs = 1.5f * density,
                lateralVelocityPxPerMs = 0.2f * density,
                stillDurationMs = 0L,
                pauseBeforeUpMs = 8L,
                density = density,
            ),
        )

        val lateral =
            BottomSwipeRecentsBridge.evaluateHomeReleasePlan(
                liftPx = 110f * density,
                upwardVelocityPxPerMs = 1.5f * density,
                lateralVelocityPxPerMs = 1.4f * density,
                stillDurationMs = 0L,
                pauseBeforeUpMs = 8L,
                density = density,
            ) as BottomSwipeRecentsBridge.ReleasePlan.FlingUp
        assertEquals(166f * density, lateral.targetLiftPx, 0.01f)
        assertEquals(32L, lateral.durationMs)

        val shortFlick =
            BottomSwipeRecentsBridge.evaluateHomeReleasePlan(
                liftPx = 42f * density,
                upwardVelocityPxPerMs = 2.0f * density,
                lateralVelocityPxPerMs = 0f,
                stillDurationMs = 0L,
                pauseBeforeUpMs = 8L,
                density = density,
            ) as BottomSwipeRecentsBridge.ReleasePlan.FlingUp
        assertEquals(128f * density, shortFlick.targetLiftPx, 0.01f)
        assertEquals(32L, shortFlick.durationMs)

        val slowDrag =
            BottomSwipeRecentsBridge.evaluateHomeReleasePlan(
                liftPx = 150f * density,
                upwardVelocityPxPerMs = 0f,
                lateralVelocityPxPerMs = 0f,
                stillDurationMs = 200L,
                pauseBeforeUpMs = 8L,
                density = density,
            ) as BottomSwipeRecentsBridge.ReleasePlan.FlingUp
        assertEquals(206f * density, slowDrag.targetLiftPx, 0.01f)
        assertEquals(32L, slowDrag.durationMs)

        val staleVel =
            BottomSwipeRecentsBridge.evaluateHomeReleasePlan(
                liftPx = 120f * density,
                upwardVelocityPxPerMs = 2.0f * density,
                lateralVelocityPxPerMs = 0f,
                stillDurationMs = 0L,
                pauseBeforeUpMs = 60L,
                density = density,
            ) as BottomSwipeRecentsBridge.ReleasePlan.FlingUp
        assertEquals(176f * density, staleVel.targetLiftPx, 0.01f)
        assertEquals(32L, staleVel.durationMs)
    }

    @Test
    fun computeFlingUpYAcceleratesMonotonicallyIntoRelease() {
        val startY = 2200f
        val targetY = 1900f
        val durationMs = BottomSwipeRecentsBridge.HOME_FLING_DURATION_MS

        val y0 = BottomSwipeRecentsBridge.computeFlingUpY(startY, targetY, 0L, durationMs)
        val y8 = BottomSwipeRecentsBridge.computeFlingUpY(startY, targetY, 8L, durationMs)
        val y16 = BottomSwipeRecentsBridge.computeFlingUpY(startY, targetY, 16L, durationMs)
        val y24 = BottomSwipeRecentsBridge.computeFlingUpY(startY, targetY, 24L, durationMs)
        val y32 = BottomSwipeRecentsBridge.computeFlingUpY(startY, targetY, 32L, durationMs)

        assertEquals(startY, y0, 0.01f)
        assertEquals(targetY, y32, 0.01f)
        assertTrue(y8 < y0 && y16 < y8 && y24 < y16 && y32 < y24)
        assertTrue("expected final 8ms step (${y24 - y32}) > first 8ms step (${y0 - y8})", (y24 - y32) > (y0 - y8))
    }

    @Test
    fun settingsStateRoundTripsLiveRecentsSwipeAndDefaultsTrueOnLegacyJson() {
        val custom = SettingsState.default().copy(liveRecentsSwipe = false)
        val restored = SettingsState.fromJsonString(custom.toJsonString())
        assertFalse(restored.liveRecentsSwipe)

        val legacyJson = """{"schemaVersion":1,"app":"EdgeGesture"}"""
        val legacyRestored = SettingsState.fromJsonString(legacyJson)
        assertTrue(legacyRestored.liveRecentsSwipe)
    }
}
