package com.example.edgegesture

import kotlin.math.hypot

/**
 * Pure-Kotlin dwell state machine powering long-press and drag-and-drop gestures
 * for both the LSPosed pointer overlay and the Accessibility pointer overlay.
 */
class PointerDwellMachine(
    private val jitterSlopPx: Float,
    private val cancelArmedSlopPx: Float,
    private val dragThresholdPx: Float,
    private val dwellDurationMs: Long = GestureConfig.DEFAULT_POINTER_DWELL_MS.toLong(),
    private val mode: String = GestureConfig.DEFAULT_POINTER_DWELL_MODE,
    private val settleSlopPx: Float = jitterSlopPx,
) {
    sealed class State {
        data object Tap : State()

        data class Charging(
            val anchorX: Float,
            val anchorY: Float,
            val startedAtMs: Long,
        ) : State()

        data class LongPressArmed(
            val anchorX: Float,
            val anchorY: Float,
            val armedAtMs: Long = 0L,
        ) : State()

        data class DragArmed(
            val startX: Float,
            val startY: Float,
            val endX: Float,
            val endY: Float,
            val holdBeforeDragMs: Long = 0L,
        ) : State()
    }

    sealed class ReleaseAction {
        data class Tap(
            val x: Float,
            val y: Float,
        ) : ReleaseAction()

        data class LongPress(
            val x: Float,
            val y: Float,
            val durationMs: Long = DEFAULT_LONG_PRESS_DURATION_MS,
        ) : ReleaseAction()

        data class Drag(
            val startX: Float,
            val startY: Float,
            val endX: Float,
            val endY: Float,
            val durationMs: Long = DEFAULT_DRAG_DURATION_MS,
            val holdBeforeDragMs: Long = 0L,
        ) : ReleaseAction()
    }

    data class StepResult(
        val state: State,
        val chargeProgress: Float,
        val dragStartX: Float = 0f,
        val dragStartY: Float = 0f,
        val justArmed: Boolean = false,
        val justStartedDrag: Boolean = false,
        val needsTick: Boolean = false,
    )

    var state: State = State.Tap
        private set

    var lastResult: StepResult = StepResult(state = State.Tap, chargeProgress = 0f)
        private set

    fun update(
        x: Float,
        y: Float,
        nowMs: Long,
        cancelled: Boolean,
        insideNotificationHotspot: Boolean,
        mode: String = this.mode,
        dwellDurationMs: Long = this.dwellDurationMs,
    ): StepResult {
        val activeMode = GestureConfig.sanitizePointerDwellMode(mode)
        if (cancelled || insideNotificationHotspot || activeMode == GestureConfig.POINTER_DWELL_OFF) {
            return reset()
        }

        val effectiveDwellMs = dwellDurationMs.coerceAtLeast(1L)
        val result =
            when (val current = state) {
                State.Tap -> {
                    val next = State.Charging(anchorX = x, anchorY = y, startedAtMs = nowMs)
                    state = next
                    StepResult(state = next, chargeProgress = 0f, needsTick = true)
                }

                is State.Charging -> {
                    val elapsedMs = (nowMs - current.startedAtMs).coerceAtLeast(0L)
                    val rawProgress = (elapsedMs.toFloat() / effectiveDwellMs.toFloat()).coerceIn(0f, 1f)
                    val visibleThreshold = computeVisibleChargeThreshold(effectiveDwellMs)
                    val activeSlopPx = if (rawProgress <= visibleThreshold) minOf(settleSlopPx, jitterSlopPx) else jitterSlopPx
                    val distance = hypot(x - current.anchorX, y - current.anchorY)
                    if (distance > activeSlopPx) {
                        val restarted = State.Charging(anchorX = x, anchorY = y, startedAtMs = nowMs)
                        state = restarted
                        StepResult(state = restarted, chargeProgress = 0f, needsTick = true)
                    } else if (elapsedMs >= effectiveDwellMs) {
                        val armed =
                            State.LongPressArmed(
                                anchorX = current.anchorX,
                                anchorY = current.anchorY,
                                armedAtMs = nowMs,
                            )
                        state = armed
                        StepResult(
                            state = armed,
                            chargeProgress = 1f,
                            justArmed = true,
                            needsTick = false,
                        )
                    } else {
                        StepResult(state = current, chargeProgress = rawProgress, needsTick = true)
                    }
                }

                is State.LongPressArmed -> {
                    val distance = hypot(x - current.anchorX, y - current.anchorY)
                    if (activeMode == GestureConfig.POINTER_DWELL_LONG_PRESS) {
                        if (distance > cancelArmedSlopPx) {
                            val restarted = State.Charging(anchorX = x, anchorY = y, startedAtMs = nowMs)
                            state = restarted
                            StepResult(state = restarted, chargeProgress = 0f, needsTick = true)
                        } else {
                            StepResult(state = current, chargeProgress = 1f, needsTick = false)
                        }
                    } else {
                        if (distance >= dragThresholdPx) {
                            val holdBeforeDragMs = (nowMs - current.armedAtMs).coerceAtLeast(0L)
                            val drag =
                                State.DragArmed(
                                    startX = current.anchorX,
                                    startY = current.anchorY,
                                    endX = x,
                                    endY = y,
                                    holdBeforeDragMs = holdBeforeDragMs,
                                )
                            state = drag
                            StepResult(
                                state = drag,
                                chargeProgress = 1f,
                                dragStartX = drag.startX,
                                dragStartY = drag.startY,
                                justStartedDrag = true,
                                needsTick = false,
                            )
                        } else {
                            StepResult(state = current, chargeProgress = 1f, needsTick = false)
                        }
                    }
                }

                is State.DragArmed -> {
                    val updated = current.copy(endX = x, endY = y)
                    state = updated
                    StepResult(
                        state = updated,
                        chargeProgress = 1f,
                        dragStartX = updated.startX,
                        dragStartY = updated.startY,
                        needsTick = false,
                    )
                }
            }

        lastResult = result
        return result
    }

    fun reset(): StepResult {
        state = State.Tap
        return StepResult(state = State.Tap, chargeProgress = 0f, needsTick = false).also {
            lastResult = it
        }
    }

    fun resolveRelease(
        x: Float,
        y: Float,
    ): ReleaseAction {
        return when (val current = state) {
            State.Tap,
            is State.Charging,
            -> ReleaseAction.Tap(x = x, y = y)

            is State.LongPressArmed ->
                ReleaseAction.LongPress(
                    x = current.anchorX,
                    y = current.anchorY,
                    durationMs = DEFAULT_LONG_PRESS_DURATION_MS,
                )

            is State.DragArmed ->
                ReleaseAction.Drag(
                    startX = current.startX,
                    startY = current.startY,
                    endX = x,
                    endY = y,
                    durationMs = DEFAULT_DRAG_DURATION_MS,
                    holdBeforeDragMs = current.holdBeforeDragMs,
                )
        }
    }

    companion object {
        const val DEFAULT_SETTLE_SLOP_DP = 7.5f
        const val MAX_GAIN_SCALED_SETTLE_SLOP_DP = 13f
        const val DEFAULT_JITTER_SLOP_DP = 11f
        const val DEFAULT_CANCEL_ARMED_SLOP_DP = 15f
        const val DEFAULT_DRAG_THRESHOLD_DP = 16f
        const val MAX_GAIN_SCALED_JITTER_SLOP_DP = 26f
        const val SMOOTHING_FAST_STEP_DP = 14f
        const val DEFAULT_LONG_PRESS_DURATION_MS = 580L
        const val DEFAULT_DRAG_DURATION_MS = 260L
        const val LONG_PRESS_BEFORE_DRAG_THRESHOLD_MS = 260L
        const val DRAG_SETTLE_HOLD_MS = 45L
        const val TICK_INTERVAL_MS = 16L
        const val MAX_ACTIVE_DWELL_SESSION_MS = 30_000L
        const val MIN_VISIBLE_CHARGE_PROGRESS = 0.62f

        fun shouldDeferPointerTimeout(
            state: State,
            elapsedMs: Long,
            maxActiveDwellSessionMs: Long = MAX_ACTIVE_DWELL_SESSION_MS,
        ): Boolean {
            val isArmedOrDragging = state is State.LongPressArmed || state is State.DragArmed
            return isArmedOrDragging && elapsedMs in 0L until maxActiveDwellSessionMs
        }

        const val MIN_VISIBLE_CHARGE_DELAY_MS = 220L
        const val MIN_VISIBLE_CHARGE_WINDOW_MS = 160L
        const val MAX_VISIBLE_CHARGE_WINDOW_MS = 380L
        const val VISIBLE_CHARGE_GRACE_RATIO = 0.62f
        const val CHARGE_FADE_IN_FRACTION = 0.30f

        fun computeVisibleChargeThreshold(dwellDurationMs: Long): Float {
            val safeDwell = dwellDurationMs.coerceAtLeast(1L).toFloat()
            val proportionalGraceMs = safeDwell * VISIBLE_CHARGE_GRACE_RATIO
            val minGraceForCapMs = (safeDwell - MAX_VISIBLE_CHARGE_WINDOW_MS).coerceAtLeast(0f)
            val desiredGraceMs = maxOf(proportionalGraceMs, MIN_VISIBLE_CHARGE_DELAY_MS.toFloat(), minGraceForCapMs)
            val maxGraceMs = (safeDwell - MIN_VISIBLE_CHARGE_WINDOW_MS).coerceAtLeast(safeDwell * 0.45f)
            val effectiveGraceMs = desiredGraceMs.coerceAtMost(maxGraceMs)
            return (effectiveGraceMs / safeDwell).coerceIn(0.45f, 0.80f)
        }

        fun computePreRevealSettleSlopDp(gainScale: Float): Float {
            val effectiveGain = gainScale.coerceIn(1f, 3.5f)
            return (DEFAULT_SETTLE_SLOP_DP * (1f + (effectiveGain - 1f) * 0.32f))
                .coerceIn(DEFAULT_SETTLE_SLOP_DP, MAX_GAIN_SCALED_SETTLE_SLOP_DP)
        }

        fun computeVisibleChargeProgress(
            rawProgress: Float,
            dwellDurationMs: Long,
        ): Float {
            val threshold = computeVisibleChargeThreshold(dwellDurationMs)
            if (rawProgress <= threshold) return 0f
            return ((rawProgress - threshold) / (1f - threshold)).coerceIn(0f, 1f)
        }

        fun computeVisibleChargeAlpha(visibleProgress: Float): Float {
            if (visibleProgress <= 0f) return 0f
            return (visibleProgress / CHARGE_FADE_IN_FRACTION).coerceIn(0f, 1f)
        }

        fun computeGainScaledThresholdsDp(gainScale: Float): Triple<Float, Float, Float> {
            val effectiveGain = gainScale.coerceIn(1f, 3.5f)
            val jitterDp =
                (DEFAULT_JITTER_SLOP_DP * (1f + (effectiveGain - 1f) * 0.55f))
                    .coerceIn(DEFAULT_JITTER_SLOP_DP, MAX_GAIN_SCALED_JITTER_SLOP_DP)
            val cancelArmedDp = maxOf(DEFAULT_CANCEL_ARMED_SLOP_DP, jitterDp + 4f)
            val dragDp = maxOf(DEFAULT_DRAG_THRESHOLD_DP, jitterDp + 5f)
            return Triple(jitterDp, cancelArmedDp, dragDp)
        }

        fun computeSmoothingAlpha(
            stepDistanceDp: Float,
            smoothingPercent: Int,
        ): Float {
            val s = smoothingPercent.coerceIn(0, 90) / 100f
            if (s <= 0.01f) return 1f
            val minAlpha = (0.55f - s * 0.45f).coerceIn(0.14f, 0.55f)
            val speedT = (stepDistanceDp.coerceAtLeast(0f) / SMOOTHING_FAST_STEP_DP).coerceIn(0f, 1f)
            return (minAlpha + (1f - minAlpha) * speedT).coerceIn(minAlpha, 1f)
        }

        fun computeAdaptiveDragDurationMs(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            density: Float,
        ): Long {
            val safeDensity = density.coerceAtLeast(1f)
            val distDp = hypot(endX - startX, endY - startY) / safeDensity
            return (180L + (distDp * 0.55f).toLong()).coerceIn(200L, 480L)
        }

        fun fromDensity(
            density: Float,
            dwellDurationMs: Long = GestureConfig.DEFAULT_POINTER_DWELL_MS.toLong(),
            mode: String = GestureConfig.DEFAULT_POINTER_DWELL_MODE,
            gainScale: Float = 1f,
        ): PointerDwellMachine {
            val safeDensity = density.coerceAtLeast(1f)
            val (jitterDp, cancelArmedDp, dragDp) = computeGainScaledThresholdsDp(gainScale)
            val settleDp = computePreRevealSettleSlopDp(gainScale)
            return PointerDwellMachine(
                jitterSlopPx = jitterDp * safeDensity,
                cancelArmedSlopPx = cancelArmedDp * safeDensity,
                dragThresholdPx = dragDp * safeDensity,
                dwellDurationMs = dwellDurationMs,
                mode = mode,
                settleSlopPx = settleDp * safeDensity,
            )
        }
    }
}
