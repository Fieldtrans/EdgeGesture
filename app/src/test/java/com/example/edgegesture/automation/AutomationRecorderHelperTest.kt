package com.example.edgegesture.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationRecorderHelperTest {
    @Test
    fun buildStepsFromTapMarkerProducesNormalizedTouchStep() {
        val steps =
            buildStepsFromMarkers(
                markers = listOf(RecordedMarker.TapMarker(id = 1, x = 540f, y = 1200f, delayMs = 750L)),
                screenW = 1080,
                screenH = 2400,
            )
        assertEquals(1, steps.size)
        val step = steps.first()
        assertEquals(AutomationStep.KIND_TOUCH, step.kind)
        assertEquals(750L, step.delayMs)
        assertEquals(2, step.points.size)
        assertEquals(0.5f, step.points[0].x, 0.0001f)
        assertEquals(0.5f, step.points[0].y, 0.0001f)
        assertEquals(0L, step.points[0].timeMs)
        assertEquals(60L, step.points[1].timeMs)
        assertFalse(step.requiresAccessibility)
    }

    @Test
    fun buildStepsFromSwipeMarkerProducesCurvedTenPointStepAndRoundTripsJson() {
        val steps =
            buildStepsFromMarkers(
                markers =
                    listOf(
                        RecordedMarker.SwipeMarker(
                            id = 2,
                            startX = 540f,
                            startY = 1800f,
                            endX = 540f,
                            endY = 600f,
                            durationMs = 360L,
                            delayMs = 500L,
                        ),
                    ),
                screenW = 1080,
                screenH = 2400,
            )
        assertEquals(1, steps.size)
        val step = steps.first()
        assertEquals(10, step.points.size)
        assertEquals(0.5f, step.points.first().x, 0.0001f)
        assertEquals(0.75f, step.points.first().y, 0.0001f)
        assertEquals(0.5f, step.points.last().x, 0.0001f)
        assertEquals(0.25f, step.points.last().y, 0.0001f)
        assertEquals(0L, step.points.first().timeMs)
        assertTrue(step.points.zipWithNext().all { (a, b) -> b.timeMs >= a.timeMs })
        val decoded = AutomationStep.fromJson(step.toJson())
        assertEquals(step.points.size, decoded.points.size)
        assertEquals(step.delayMs, decoded.delayMs)
    }

    @Test
    fun buildStepsFromFindTextMarkerCreatesFindClickRequiringAccessibility() {
        val steps =
            buildStepsFromMarkers(
                markers = listOf(RecordedMarker.FindTextMarker(id = 3, x = 200f, y = 400f, targetText = "立即签到", delayMs = 600L)),
                screenW = 1080,
                screenH = 2400,
            )
        assertEquals(1, steps.size)
        val step = steps.first()
        assertEquals(AutomationStep.KIND_FIND_CLICK, step.kind)
        assertEquals("立即签到", step.targetText)
        assertTrue(step.requiresAccessibility)
    }

    @Test
    fun pickBestNodeAtPointSelectsSmallestContainingBox() {
        val candidates =
            listOf(
                AccessibilityNodeFinder.CandidateBox("外层容器", 0, 0, 1080, 2400),
                AccessibilityNodeFinder.CandidateBox("签到", 400, 1000, 680, 1120),
                AccessibilityNodeFinder.CandidateBox("  ", 450, 1020, 600, 1080),
            )
        val match = AccessibilityNodeFinder.pickBestNodeAtPoint(candidates, 500f, 1050f)
        assertNotNull(match)
        assertEquals("签到", match!!.matchedText)
        assertEquals(540f, match.centerX, 0.01f)
        assertEquals(1060f, match.centerY, 0.01f)
        assertNull(AccessibilityNodeFinder.pickBestNodeAtPoint(candidates, 1200f, 100f))
    }

    @Test
    fun parseExcludedRectAndHitTestValidateBoundsSafely() {
        val rect = AutomationEngine.parseExcludedRect("40,100,900,320")
        assertNotNull(rect)
        assertTrue(AutomationEngine.isPointInsideRect(rect, 40f, 100f))
        assertTrue(AutomationEngine.isPointInsideRect(rect, 500f, 200f))
        assertTrue(AutomationEngine.isPointInsideRect(rect, 900f, 320f))
        assertFalse(AutomationEngine.isPointInsideRect(rect, 39f, 200f))
        assertFalse(AutomationEngine.isPointInsideRect(rect, 500f, 321f))

        assertNull(AutomationEngine.parseExcludedRect(""))
        assertNull(AutomationEngine.parseExcludedRect("10,20,30"))
        assertNull(AutomationEngine.parseExcludedRect("100,100,50,200"))
        assertNull(AutomationEngine.parseExcludedRect("a,b,c,d"))
    }

    @Test
    fun buildStepsFromMarkersHandlesInvalidDimensionsBlankTextAndClamping() {
        val markers =
            listOf(
                RecordedMarker.FindTextMarker(id = 1, x = 100f, y = 100f, targetText = "   "),
                RecordedMarker.TapMarker(id = 2, x = -200f, y = 5000f, delayMs = 99_999L),
            )
        assertTrue(buildStepsFromMarkers(markers, screenW = 0, screenH = 2400).isEmpty())
        assertTrue(buildStepsFromMarkers(markers, screenW = 1080, screenH = -10).isEmpty())

        val steps = buildStepsFromMarkers(markers, screenW = 1080, screenH = 2400)
        assertEquals(1, steps.size)
        assertEquals(60_000L, steps.first().delayMs)
        assertEquals(0f, steps.first().points.first().x, 0.0001f)
        assertEquals(1f, steps.first().points.first().y, 0.0001f)
    }

    @Test
    fun pickBestNodeAtPointIgnoresDegenerateBoxesAndTruncatesLongLabels() {
        val longLabel = "x".repeat(90)
        val candidates =
            listOf(
                AccessibilityNodeFinder.CandidateBox("零宽度", 500, 1000, 500, 1100),
                AccessibilityNodeFinder.CandidateBox("反向矩形", 600, 1000, 400, 1100),
                AccessibilityNodeFinder.CandidateBox(longLabel, 400, 1000, 600, 1100),
            )
        val match = AccessibilityNodeFinder.pickBestNodeAtPoint(candidates, 500f, 1050f)
        assertNotNull(match)
        assertEquals(60, match!!.matchedText.length)
    }

    @Test
    fun pickBestInteractiveTargetPrefersSmallestClickableAndSkipsFullscreenRoot() {
        val candidates =
            listOf(
                AccessibilityNodeFinder.CandidateBox("Root", 0, 0, 1080, 2400, interactive = true),
                AccessibilityNodeFinder.CandidateBox("Card", 80, 800, 1000, 1400, interactive = false),
                AccessibilityNodeFinder.CandidateBox("立即领取", 360, 1020, 720, 1140, interactive = true),
                AccessibilityNodeFinder.CandidateBox("微小噪点", 500, 1050, 506, 1056, interactive = true),
            )
        val target =
            AccessibilityNodeFinder.pickBestInteractiveTargetAtPoint(
                candidates = candidates,
                x = 502f,
                y = 1052f,
                screenWidth = 1080,
                screenHeight = 2400,
                minSizePx = 12,
            )
        assertNotNull(target)
        assertEquals("立即领取", target!!.label)
        assertEquals(360, target.left)
        assertEquals(720, target.right)
        assertEquals(360, target.width)
        assertEquals(120, target.height)
    }

    @Test
    fun crosshairMotionStateSmoothsCoordinatesLocksTargetsAndExpiresClickPulse() {
        val factor60 = CrosshairMotionState.frameFollowFactor(0.35f, CrosshairMotionState.FRAME_MS / 1000f)
        assertTrue(factor60 in 0.20f..0.28f)
        val factor120 = CrosshairMotionState.frameFollowFactor(0.35f, (CrosshairMotionState.FRAME_MS * 0.5f) / 1000f)
        assertTrue(factor120 in 0.10f..0.16f)

        val state = CrosshairMotionState(initialX = 100f, initialY = 200f)
        state.setTarget(500f, 800f)
        assertTrue(state.step(nowMs = 1_000L))
        assertTrue(state.currentX in 160f..260f)
        assertTrue(state.currentY in 300f..440f)

        var t = 1_000L
        var settled = false
        for (i in 0 until 60) {
            t += 16L
            if (!state.step(t)) {
                settled = true
                break
            }
        }
        assertTrue(settled)
        assertEquals(500f, state.currentX, 0.05f)
        assertEquals(800f, state.currentY, 0.05f)

        // Target lock snaps smoothly onto bounds and clears cleanly when unlocked
        val box = AccessibilityNodeFinder.TargetNodeBox(left = 400, top = 740, right = 620, bottom = 860, label = "签到")
        state.setLockedTarget(box)
        for (i in 0 until 60) {
            t += 16L
            state.step(t)
        }
        assertEquals(1f, state.lockAlpha, 0.02f)
        assertEquals(400f, state.lockLeft, 1f)
        assertEquals(620f, state.lockRight, 1f)

        state.setLockedTarget(null)
        for (i in 0 until 75) {
            t += 16L
            state.step(t)
        }
        assertEquals(0f, state.lockAlpha, 0.01f)

        // Click pulse activates flash + pulse entry and expires cleanly
        state.triggerClickPulse(x = 500f, y = 800f, nowMs = t, stepNumber = 1)
        assertEquals(1, state.pulses.size)
        assertEquals(1f, state.lineFlashAlpha, 0.01f)
        assertTrue(state.step(t + 50L))
        assertTrue(state.lineFlashAlpha in 0.1f..0.9f)
        assertFalse(state.step(t + CrosshairMotionState.PULSE_LIFETIME_MS + 50L))
        assertTrue(state.pulses.isEmpty())
        assertEquals(0f, state.lineFlashAlpha, 0.001f)
    }

    @Test
    fun globalActionMarkerBuildsLspCompatibleBackStepAndEdgeBackDetectionIsStrict() {
        val steps =
            buildStepsFromMarkers(
                markers = listOf(RecordedMarker.GlobalActionMarker(id = 4, action = "back", delayMs = 450L)),
                screenW = 1080,
                screenH = 2400,
            )
        assertEquals(1, steps.size)
        val backStep = steps.first()
        assertEquals(AutomationStep.KIND_GLOBAL_ACTION, backStep.kind)
        assertEquals("back", backStep.targetText)
        assertEquals(450L, backStep.delayMs)
        assertFalse(backStep.requiresAccessibility)

        val density = 3f
        val leftEdgeBack =
            listOf(
                TouchPoint(x = 12f / 1080f, y = 0.5f, timeMs = 0L),
                TouchPoint(x = 240f / 1080f, y = 0.505f, timeMs = 140L),
            )
        val rightEdgeBack =
            listOf(
                TouchPoint(x = 1070f / 1080f, y = 0.6f, timeMs = 0L),
                TouchPoint(x = 840f / 1080f, y = 0.59f, timeMs = 160L),
            )
        val midScreenSwipe =
            listOf(
                TouchPoint(x = 0.3f, y = 0.5f, timeMs = 0L),
                TouchPoint(x = 0.7f, y = 0.5f, timeMs = 180L),
            )
        val verticalEdgeScroll =
            listOf(
                TouchPoint(x = 10f / 1080f, y = 0.7f, timeMs = 0L),
                TouchPoint(x = 180f / 1080f, y = 0.3f, timeMs = 200L),
            )
        assertTrue(AutomationEngine.isEdgeBackSwipe(leftEdgeBack, 1080, 2400, density))
        assertTrue(AutomationEngine.isEdgeBackSwipe(rightEdgeBack, 1080, 2400, density))
        assertFalse(AutomationEngine.isEdgeBackSwipe(midScreenSwipe, 1080, 2400, density))
        assertFalse(AutomationEngine.isEdgeBackSwipe(verticalEdgeScroll, 1080, 2400, density))
    }
}
