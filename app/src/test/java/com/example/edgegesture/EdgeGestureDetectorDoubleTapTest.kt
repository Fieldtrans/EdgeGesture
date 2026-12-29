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

    @Test
    fun interTapGapMatchesWhenSecondTapHoldExceedsTotalTimeout() {
        val tap1UpTime = 1_000L
        val tap2DownTime = 1_180L
        val tap2UpTime = 1_270L
        val timeoutMs = 220L

        // True inter-tap gap (Tap 2 DOWN - Tap 1 UP = 180ms) matches timeout even though Tap 2 UP - Tap 1 UP = 270ms.
        assertTrue(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = tap2DownTime - tap1UpTime,
                timeoutMs = timeoutMs,
                dx = 8f,
                dy = 12f,
                slopPx = 192f,
                sinceLastTriggerMs = Long.MAX_VALUE,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isDoubleTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = tap2UpTime - tap1UpTime,
                timeoutMs = timeoutMs,
                dx = 8f,
                dy = 12f,
                slopPx = 192f,
                sinceLastTriggerMs = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun pendingDoubleTapStaysValidDuringSecondTapHoldPastTimeout() {
        val tap1UpTime = 1_000L
        val tap2DownTime = 1_150L
        val moveTime = 1_265L
        val timeoutMs = 220L

        assertTrue(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = tap2DownTime - tap1UpTime,
                timeoutMs = timeoutMs,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isPendingDoubleTapValid(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = moveTime - tap1UpTime,
                timeoutMs = timeoutMs,
            ),
        )
    }

    @Test
    fun firstTapRemainsHeldPastMaxHoldMsWhenDoubleTapEnabled() {
        // Without long-press armed, a 150ms first tap must NOT yield at MAX_HOLD_MS (110ms)
        // when double-tap is enabled, otherwise Tap 1 leaks to the underlying app.
        assertTrue(
            EdgeGestureDetector.shouldKeepHoldingForTap(
                longPressArmed = false,
                longPressTimeoutMs = 380L,
                doubleTapEnabled = true,
                dx = 4f,
                dy = 6f,
                tapSlopPx = 42f,
                holdTimeMs = 150L,
            ),
        )
        assertFalse(
            EdgeGestureDetector.shouldKeepHoldingForTap(
                longPressArmed = false,
                longPressTimeoutMs = 380L,
                doubleTapEnabled = false,
                dx = 4f,
                dy = 6f,
                tapSlopPx = 42f,
                holdTimeMs = 150L,
            ),
        )
        // Once past TAP_MAX_HOLD_MS (260ms), release hold so underlying app can receive long-press.
        assertFalse(
            EdgeGestureDetector.shouldKeepHoldingForTap(
                longPressArmed = false,
                longPressTimeoutMs = 380L,
                doubleTapEnabled = true,
                dx = 4f,
                dy = 6f,
                tapSlopPx = 42f,
                holdTimeMs = EdgeGestureDetector.TAP_MAX_HOLD_MS,
            ),
        )
    }

    @Test
    fun potentialSecondTapChecksBothTimeoutAndSlop() {
        assertTrue(
            EdgeGestureDetector.isPotentialSecondTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 180L,
                timeoutMs = 220L,
                dx = 20f,
                dy = 30f,
                slopPx = 192f,
            ),
        )
        // Far away on the same edge should flush Tap 1 immediately instead of treating as Tap 2.
        assertFalse(
            EdgeGestureDetector.isPotentialSecondTapMatch(
                pendingEdge = EdgeGestureDetector.Edge.RIGHT,
                currentEdge = EdgeGestureDetector.Edge.RIGHT,
                deltaTimeMs = 100L,
                timeoutMs = 220L,
                dx = 0f,
                dy = 400f,
                slopPx = 192f,
            ),
        )
        assertTrue(
            EdgeGestureDetector.computeDeferredTapFlushDelayMs(220L) ==
                220L + EdgeGestureDetector.DOUBLE_TAP_FLUSH_GRACE_MS,
        )
    }
}
