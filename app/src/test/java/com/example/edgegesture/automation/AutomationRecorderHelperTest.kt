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
}
