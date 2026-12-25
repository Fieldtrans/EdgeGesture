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
        ) : State()

        data class DragArmed(
            val startX: Float,
            val startY: Float,
            val endX: Float,
            val endY: Float,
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
                    val distance = hypot(x - current.anchorX, y - current.anchorY)
                    if (distance > jitterSlopPx) {
                        val restarted = State.Charging(anchorX = x, anchorY = y, startedAtMs = nowMs)
                        state = restarted
                        StepResult(state = restarted, chargeProgress = 0f, needsTick = true)
                    } else {
                        val elapsedMs = (nowMs - current.startedAtMs).coerceAtLeast(0L)
                        if (elapsedMs >= effectiveDwellMs) {
                            val armed = State.LongPressArmed(anchorX = current.anchorX, anchorY = current.anchorY)
                            state = armed
                            StepResult(
                                state = armed,
                                chargeProgress = 1f,
                                justArmed = true,
                                needsTick = false,
                            )
                        } else {
                            val progress = (elapsedMs.toFloat() / effectiveDwellMs.toFloat()).coerceIn(0f, 1f)
                            StepResult(state = current, chargeProgress = progress, needsTick = true)
                        }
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
                            val drag =
                                State.DragArmed(
                                    startX = current.anchorX,
                                    startY = current.anchorY,
                                    endX = x,
                                    endY = y,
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
                )
        }
    }

    companion object {
        const val DEFAULT_JITTER_SLOP_DP = 7f
        const val DEFAULT_CANCEL_ARMED_SLOP_DP = 12f
        const val DEFAULT_DRAG_THRESHOLD_DP = 14f
        const val DEFAULT_LONG_PRESS_DURATION_MS = 580L
        const val DEFAULT_DRAG_DURATION_MS = 260L
        const val TICK_INTERVAL_MS = 16L
        const val MIN_VISIBLE_CHARGE_PROGRESS = 0.08f

        fun fromDensity(
            density: Float,
            dwellDurationMs: Long = GestureConfig.DEFAULT_POINTER_DWELL_MS.toLong(),
            mode: String = GestureConfig.DEFAULT_POINTER_DWELL_MODE,
        ): PointerDwellMachine {
            val safeDensity = density.coerceAtLeast(1f)
            return PointerDwellMachine(
                jitterSlopPx = DEFAULT_JITTER_SLOP_DP * safeDensity,
                cancelArmedSlopPx = DEFAULT_CANCEL_ARMED_SLOP_DP * safeDensity,
                dragThresholdPx = DEFAULT_DRAG_THRESHOLD_DP * safeDensity,
                dwellDurationMs = dwellDurationMs,
                mode = mode,
            )
        }
    }
}
