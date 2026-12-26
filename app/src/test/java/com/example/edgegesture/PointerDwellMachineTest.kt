package com.example.edgegesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerDwellMachineTest {
    private fun createMachine(
        mode: String = GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG,
        dwellMs: Long = 500L,
    ): PointerDwellMachine {
        return PointerDwellMachine(
            jitterSlopPx = 10f,
            cancelArmedSlopPx = 20f,
            dragThresholdPx = 25f,
            dwellDurationMs = dwellMs,
            mode = mode,
        )
    }

    @Test
    fun releaseBeforeDwellCompletesReturnsTap() {
        val machine = createMachine(dwellMs = 500L)
        assertEquals(PointerDwellMachine.ReleaseAction.Tap(100f, 200f), machine.resolveRelease(100f, 200f))

        val start = machine.update(100f, 200f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(start.state is PointerDwellMachine.State.Charging)
        assertEquals(0f, start.chargeProgress, 0.001f)
        assertTrue(start.needsTick)

        val mid = machine.update(103f, 204f, nowMs = 250L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(mid.state is PointerDwellMachine.State.Charging)
        assertEquals(0.5f, mid.chargeProgress, 0.001f)
        assertTrue(mid.needsTick)

        assertEquals(PointerDwellMachine.ReleaseAction.Tap(103f, 204f), machine.resolveRelease(103f, 204f))
    }

    @Test
    fun jitterBeyondSlopRestartsChargingTimer() {
        val machine = createMachine(dwellMs = 500L)
        machine.update(100f, 100f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)

        val moved = machine.update(112f, 100f, nowMs = 400L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(moved.state is PointerDwellMachine.State.Charging)
        assertEquals(0f, moved.chargeProgress, 0.001f)
        assertEquals(400L, (moved.state as PointerDwellMachine.State.Charging).startedAtMs)

        val notArmedYet = machine.update(112f, 100f, nowMs = 800L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(notArmedYet.state is PointerDwellMachine.State.Charging)
        assertEquals(0.8f, notArmedYet.chargeProgress, 0.001f)

        val armed = machine.update(112f, 100f, nowMs = 900L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(armed.state is PointerDwellMachine.State.LongPressArmed)
        assertTrue(armed.justArmed)
        assertEquals(1f, armed.chargeProgress, 0.001f)
    }

    @Test
    fun longPressArmsOnceAndResolvesAtAnchor() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_LONG_PRESS, dwellMs = 500L)
        machine.update(200f, 300f, nowMs = 100L, cancelled = false, insideNotificationHotspot = false)

        val armed = machine.update(204f, 303f, nowMs = 600L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(armed.state is PointerDwellMachine.State.LongPressArmed)
        assertTrue(armed.justArmed)
        assertFalse(armed.needsTick)
        assertEquals(1f, armed.chargeProgress, 0.001f)

        val stillArmed = machine.update(206f, 305f, nowMs = 700L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(stillArmed.state is PointerDwellMachine.State.LongPressArmed)
        assertFalse(stillArmed.justArmed)
        assertFalse(stillArmed.needsTick)

        assertEquals(
            PointerDwellMachine.ReleaseAction.LongPress(200f, 300f, 580L),
            machine.resolveRelease(206f, 305f),
        )
    }

    @Test
    fun longPressOnlyModeResetsToChargingWhenMovedPastCancelSlop() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_LONG_PRESS, dwellMs = 400L)
        machine.update(100f, 100f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        machine.update(100f, 100f, nowMs = 400L, cancelled = false, insideNotificationHotspot = false)

        val stayArmed = machine.update(119f, 100f, nowMs = 450L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(stayArmed.state is PointerDwellMachine.State.LongPressArmed)

        val resetToCharging = machine.update(125f, 100f, nowMs = 500L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(resetToCharging.state is PointerDwellMachine.State.Charging)
        assertEquals(0f, resetToCharging.chargeProgress, 0.001f)
        assertTrue(resetToCharging.needsTick)
    }

    @Test
    fun dragModeTransitionsAtThresholdAndUpdatesEndpoint() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG, dwellMs = 400L)
        machine.update(100f, 200f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        machine.update(100f, 200f, nowMs = 400L, cancelled = false, insideNotificationHotspot = false)

        val belowThreshold = machine.update(124f, 200f, nowMs = 450L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(belowThreshold.state is PointerDwellMachine.State.LongPressArmed)
        assertFalse(belowThreshold.justStartedDrag)

        val startedDrag = machine.update(125f, 200f, nowMs = 460L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(startedDrag.state is PointerDwellMachine.State.DragArmed)
        assertTrue(startedDrag.justStartedDrag)
        assertEquals(100f, startedDrag.dragStartX, 0.001f)
        assertEquals(200f, startedDrag.dragStartY, 0.001f)

        val movedDrag = machine.update(320f, 450f, nowMs = 520L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(movedDrag.state is PointerDwellMachine.State.DragArmed)
        assertFalse(movedDrag.justStartedDrag)
        assertEquals(
            PointerDwellMachine.ReleaseAction.Drag(100f, 200f, 320f, 450f, 260L, holdBeforeDragMs = 60L),
            machine.resolveRelease(320f, 450f),
        )
    }

    @Test
    fun dragResetsToTapWhenEnteringCancelCircle() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG, dwellMs = 400L)
        machine.update(100f, 200f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        machine.update(100f, 200f, nowMs = 400L, cancelled = false, insideNotificationHotspot = false)
        machine.update(140f, 200f, nowMs = 450L, cancelled = false, insideNotificationHotspot = false)

        val cancelledStep = machine.update(140f, 200f, nowMs = 500L, cancelled = true, insideNotificationHotspot = false)
        assertEquals(PointerDwellMachine.State.Tap, cancelledStep.state)
        assertEquals(0f, cancelledStep.chargeProgress, 0.001f)
        assertFalse(cancelledStep.needsTick)
        assertEquals(PointerDwellMachine.ReleaseAction.Tap(140f, 200f), machine.resolveRelease(140f, 200f))
    }

    @Test
    fun notificationHotspotResetsAllActiveStates() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG, dwellMs = 400L)
        machine.update(100f, 200f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        val afterCharging = machine.update(100f, 50f, nowMs = 200L, cancelled = false, insideNotificationHotspot = true)
        assertEquals(PointerDwellMachine.State.Tap, afterCharging.state)

        machine.update(100f, 200f, nowMs = 300L, cancelled = false, insideNotificationHotspot = false)
        machine.update(100f, 200f, nowMs = 700L, cancelled = false, insideNotificationHotspot = false)
        val afterArmed = machine.update(100f, 50f, nowMs = 750L, cancelled = false, insideNotificationHotspot = true)
        assertEquals(PointerDwellMachine.State.Tap, afterArmed.state)
        assertEquals(0f, afterArmed.chargeProgress, 0.001f)

        machine.update(100f, 200f, nowMs = 800L, cancelled = false, insideNotificationHotspot = false)
        machine.update(100f, 200f, nowMs = 1200L, cancelled = false, insideNotificationHotspot = false)
        machine.update(140f, 200f, nowMs = 1250L, cancelled = false, insideNotificationHotspot = false)
        val afterDrag = machine.update(140f, 50f, nowMs = 1300L, cancelled = false, insideNotificationHotspot = true)
        assertEquals(PointerDwellMachine.State.Tap, afterDrag.state)
    }

    @Test
    fun offModeAlwaysStaysTap() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_OFF, dwellMs = 400L)
        val step1 = machine.update(100f, 200f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        val step2 = machine.update(100f, 200f, nowMs = 1000L, cancelled = false, insideNotificationHotspot = false)

        assertEquals(PointerDwellMachine.State.Tap, step1.state)
        assertEquals(PointerDwellMachine.State.Tap, step2.state)
        assertEquals(0f, step2.chargeProgress, 0.001f)
        assertFalse(step2.needsTick)
        assertEquals(PointerDwellMachine.ReleaseAction.Tap(100f, 200f), machine.resolveRelease(100f, 200f))
    }

    @Test
    fun holdBeforeDragMsTracksDurationSinceLongPressArmed() {
        val machine = createMachine(mode = GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG, dwellMs = 400L)
        machine.update(100f, 200f, nowMs = 100L, cancelled = false, insideNotificationHotspot = false)
        val armed = machine.update(100f, 200f, nowMs = 500L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(armed.state is PointerDwellMachine.State.LongPressArmed)
        assertEquals(500L, (armed.state as PointerDwellMachine.State.LongPressArmed).armedAtMs)

        val drag = machine.update(140f, 200f, nowMs = 820L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(drag.state is PointerDwellMachine.State.DragArmed)
        assertEquals(320L, (drag.state as PointerDwellMachine.State.DragArmed).holdBeforeDragMs)

        val release = machine.resolveRelease(200f, 250f) as PointerDwellMachine.ReleaseAction.Drag
        assertEquals(320L, release.holdBeforeDragMs)
    }

    @Test
    fun computeAdaptiveDragDurationScalesWithDistanceAndClamps() {
        val shortMs = PointerDwellMachine.computeAdaptiveDragDurationMs(0f, 0f, 20f, 0f, density = 2f)
        val midMs = PointerDwellMachine.computeAdaptiveDragDurationMs(0f, 0f, 400f, 0f, density = 2f)
        val longMs = PointerDwellMachine.computeAdaptiveDragDurationMs(0f, 0f, 2400f, 0f, density = 2f)
        assertEquals(200L, shortMs)
        assertTrue(midMs in 201L..479L)
        assertEquals(480L, longMs)
    }

    @Test
    fun fromDensityUsesStabilizedDefaultThresholds() {
        val machine = PointerDwellMachine.fromDensity(density = 2f, dwellDurationMs = 500L)
        machine.update(100f, 100f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)

        // 7dp movement (14px at 2x) stays within pre-reveal settle slop (7.5dp / 15px) without resetting timer.
        val preRevealSteady = machine.update(114f, 100f, nowMs = 250L, cancelled = false, insideNotificationHotspot = false)
        assertEquals(0.5f, preRevealSteady.chargeProgress, 0.001f)

        // Past the visible reveal threshold (0.62 -> 310ms), 10dp movement (20px at 2x) stays inside jitter slop (11dp / 22px).
        val postRevealSteady = machine.update(120f, 100f, nowMs = 350L, cancelled = false, insideNotificationHotspot = false)
        assertEquals(0.7f, postRevealSteady.chargeProgress, 0.001f)

        // Arm at 500ms (anchor remains at 100f), then confirm 15dp (30px -> 130f) does NOT yet trigger drag (threshold is 16dp / 32px).
        machine.update(120f, 100f, nowMs = 500L, cancelled = false, insideNotificationHotspot = false)
        val belowDrag = machine.update(130f, 100f, nowMs = 600L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(belowDrag.state is PointerDwellMachine.State.LongPressArmed)

        val startedDrag = machine.update(132f, 100f, nowMs = 650L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(startedDrag.state is PointerDwellMachine.State.DragArmed)
    }

    @Test
    fun gainScaledThresholdsStayBackwardCompatibleAtUnitGainAndScaleAtHighGain() {
        val (unitJitter, unitCancel, unitDrag) = PointerDwellMachine.computeGainScaledThresholdsDp(1f)
        assertEquals(PointerDwellMachine.DEFAULT_JITTER_SLOP_DP, unitJitter, 0.001f)
        assertEquals(PointerDwellMachine.DEFAULT_CANCEL_ARMED_SLOP_DP, unitCancel, 0.001f)
        assertEquals(PointerDwellMachine.DEFAULT_DRAG_THRESHOLD_DP, unitDrag, 0.001f)
        assertEquals(PointerDwellMachine.DEFAULT_SETTLE_SLOP_DP, PointerDwellMachine.computePreRevealSettleSlopDp(1f), 0.001f)

        val (highJitter, highCancel, highDrag) = PointerDwellMachine.computeGainScaledThresholdsDp(3f)
        val highSettle = PointerDwellMachine.computePreRevealSettleSlopDp(3f)
        assertTrue(highJitter > unitJitter)
        assertTrue(highCancel > highJitter)
        assertTrue(highDrag >= highJitter + 5f)
        assertTrue(highJitter <= PointerDwellMachine.MAX_GAIN_SCALED_JITTER_SLOP_DP)
        assertTrue(highSettle < highJitter)

        val machine = PointerDwellMachine.fromDensity(density = 2f, dwellDurationMs = 500L, gainScale = 3f)
        machine.update(100f, 100f, nowMs = 0L, cancelled = false, insideNotificationHotspot = false)
        // Before reveal, an 18dp (36px) slow-aim drift exceeds settle slop (~12.3dp) and resets timer to avoid premature charging.
        val slowAimReset = machine.update(136f, 100f, nowMs = 250L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(slowAimReset.state is PointerDwellMachine.State.Charging)
        assertEquals(0f, slowAimReset.chargeProgress, 0.001f)
        assertEquals(136f, (slowAimReset.state as PointerDwellMachine.State.Charging).anchorX, 0.001f)

        // Stay steady past reveal (elapsed = 350ms -> 0.70 > 0.62), then an 18dp tremor stays inside scaled jitter slop (~23dp).
        machine.update(136f, 100f, nowMs = 600L, cancelled = false, insideNotificationHotspot = false)
        val postRevealSteady = machine.update(172f, 100f, nowMs = 700L, cancelled = false, insideNotificationHotspot = false)
        assertEquals(0.9f, postRevealSteady.chargeProgress, 0.001f)

        val armed = machine.update(172f, 100f, nowMs = 750L, cancelled = false, insideNotificationHotspot = false)
        assertTrue(armed.state is PointerDwellMachine.State.LongPressArmed)
    }

    @Test
    fun computeSmoothingAlphaDampsMicroJitterAndPassesFastMoves() {
        assertEquals(1f, PointerDwellMachine.computeSmoothingAlpha(stepDistanceDp = 1f, smoothingPercent = 0), 0.001f)
        assertEquals(1f, PointerDwellMachine.computeSmoothingAlpha(stepDistanceDp = 14f, smoothingPercent = 60), 0.001f)
        assertEquals(1f, PointerDwellMachine.computeSmoothingAlpha(stepDistanceDp = 24f, smoothingPercent = 90), 0.001f)

        val slowAlpha = PointerDwellMachine.computeSmoothingAlpha(stepDistanceDp = 1f, smoothingPercent = 45)
        val midAlpha = PointerDwellMachine.computeSmoothingAlpha(stepDistanceDp = 7f, smoothingPercent = 45)
        assertTrue(slowAlpha < 0.5f)
        assertTrue(midAlpha > slowAlpha && midAlpha < 1f)
    }

    @Test
    fun visibleChargeProgressDelaysRevealRemapsArcAndFadesInSmoothly() {
        assertEquals(0f, PointerDwellMachine.computeVisibleChargeProgress(0.60f, 750L), 0.0001f)
        val justVisible = PointerDwellMachine.computeVisibleChargeProgress(0.68f, 750L)
        assertTrue(justVisible > 0f && justVisible < 0.25f)
        assertEquals(1f, PointerDwellMachine.computeVisibleChargeProgress(1.0f, 750L), 0.0001f)

        listOf(350L, 520L, 750L, 1000L, 1500L).forEach { dwellMs ->
            val threshold = PointerDwellMachine.computeVisibleChargeThreshold(dwellMs)
            val graceMs = dwellMs * threshold
            val windowMs = dwellMs - graceMs
            assertTrue("window out of bounds for $dwellMs: $windowMs", windowMs in 159.99f..380.01f)
            if (dwellMs == 750L) assertTrue("grace too short for 750ms: $graceMs", graceMs >= 460f)
            if (dwellMs == 520L) assertTrue("grace too short for 520ms: $graceMs", graceMs >= 320f)
            if (dwellMs == 1500L) assertTrue("grace too short for 1500ms: $graceMs", graceMs >= 1100f)
        }

        assertEquals(0f, PointerDwellMachine.computeVisibleChargeAlpha(0f), 0.0001f)
        val midAlpha = PointerDwellMachine.computeVisibleChargeAlpha(PointerDwellMachine.CHARGE_FADE_IN_FRACTION * 0.5f)
        assertTrue(midAlpha > 0f && midAlpha < 1f)
        assertEquals(1f, PointerDwellMachine.computeVisibleChargeAlpha(PointerDwellMachine.CHARGE_FADE_IN_FRACTION), 0.0001f)
        assertEquals(1f, PointerDwellMachine.computeVisibleChargeAlpha(1f), 0.0001f)
    }

    @Test
    fun shouldDeferPointerTimeoutOnlyDefersArmedOrDraggingWithinSafetyCap() {
        assertFalse(PointerDwellMachine.shouldDeferPointerTimeout(PointerDwellMachine.State.Tap, elapsedMs = 2_000L))
        assertFalse(
            PointerDwellMachine.shouldDeferPointerTimeout(
                PointerDwellMachine.State.Charging(10f, 20f, 0L),
                elapsedMs = 2_000L,
            ),
        )

        val armed = PointerDwellMachine.State.LongPressArmed(10f, 20f, 520L)
        val dragging = PointerDwellMachine.State.DragArmed(10f, 20f, 50f, 60f)
        assertTrue(PointerDwellMachine.shouldDeferPointerTimeout(armed, elapsedMs = 6_500L))
        assertTrue(PointerDwellMachine.shouldDeferPointerTimeout(armed, elapsedMs = 29_999L))
        assertFalse(PointerDwellMachine.shouldDeferPointerTimeout(armed, elapsedMs = 30_000L))
        assertFalse(PointerDwellMachine.shouldDeferPointerTimeout(armed, elapsedMs = -1L))

        assertTrue(PointerDwellMachine.shouldDeferPointerTimeout(dragging, elapsedMs = 6_500L))
        assertTrue(PointerDwellMachine.shouldDeferPointerTimeout(dragging, elapsedMs = 29_999L))
        assertFalse(PointerDwellMachine.shouldDeferPointerTimeout(dragging, elapsedMs = 30_000L))
        assertFalse(PointerDwellMachine.shouldDeferPointerTimeout(dragging, elapsedMs = -1L))
    }
}
