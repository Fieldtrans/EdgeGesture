package com.example.edgegesture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeGestureDetectorDoubleTapTest {
    @Test
    fun matchesValidDoubleTapAcrossZoneBoundary() {
        assertTrue(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 180L,
                timeoutMs = 220L,
                dx = 12f,
                dy = 48f,
                slopPx = 192f,
                sinceLastTriggerMs = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun rejectsMismatchedEdge() {
        assertFalse(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.LEFT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 150L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 0f,
                slopPx = 192f,
                sinceLastTriggerMs = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun rejectsExpiredDoubleTap() {
        assertFalse(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 221L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 0f,
                slopPx = 192f,
                sinceLastTriggerMs = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun rejectsOutOfSlopDoubleTap() {
        assertFalse(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 150L,
                timeoutMs = 220L,
                dx = 120f,
                dy = 160f,
                slopPx = 192f,
                sinceLastTriggerMs = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun rejectsDoubleTapDuringRecentsCooldown() {
        assertFalse(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 150L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 0f,
                slopPx = 192f,
                sinceLastTriggerMs = 349L,
            ),
        )
        assertTrue(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 150L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 0f,
                slopPx = 192f,
                sinceLastTriggerMs = 350L,
            ),
        )
    }
}
