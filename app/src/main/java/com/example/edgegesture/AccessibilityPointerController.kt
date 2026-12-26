package com.example.edgegesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.logging.AppLogger
import com.example.edgegesture.logging.LogLevel
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class AccessibilityPointerController(
    private val service: EdgeAccessibilityService,
    private val edge: EdgeGestureDetector.Edge,
    private val screenWidth: Int,
    private val screenHeight: Int,
    private val downX: Float,
    private val downY: Float,
    private val notificationOnly: Boolean = false,
) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initialGain =
        if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
            (RuntimeGestureConfig.trackerSensitivity.coerceIn(40, 220) / 100f) * TRACKER_CURSOR_SCALE
        } else {
            (RuntimeGestureConfig.pointerSensitivity.coerceIn(40, 220) / 100f) * LINE_POINTER_SCALE
        }
    private val dwellMachine =
        PointerDwellMachine.fromDensity(
            density = service.resources.displayMetrics.density,
            dwellDurationMs =
                RuntimeGestureConfig.pointerDwellMs
                    .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
                    .toLong(),
            mode = RuntimeGestureConfig.pointerDwellMode,
            gainScale = initialGain,
        )
    private var dwellResult: PointerDwellMachine.StepResult = dwellMachine.lastResult
    private var dwellTickScheduled = false
    private val dwellTickRunnable: Runnable =
        object : Runnable {
            override fun run() {
                dwellTickScheduled = false
                if (!shown || dismissAnimating) return
                val isTracker = RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR
                val activeX = if (isTracker) cursorX else tipX
                val activeY = if (isTracker) cursorY else tipY
                val insideHotspot = !cancelled && isInsideNotificationHotspot(activeX, activeY)
                stepDwell(activeX, activeY, insideHotspot)
                pushSnapshot(
                    style = RuntimeGestureConfig.pointerControlStyle,
                    isTracker = isTracker,
                    notificationProgress = lastNotificationProgress,
                )
                view.postInvalidateOnAnimation()
                if (dwellResult.needsTick) {
                    scheduleDwellTick()
                }
            }
        }
    private val view =
        PointerOverlayView(service).apply {
            onDetached = {
                cancelTimeout()
                cancelDwellTick()
                cancelAnimators()
                shown = false
            }
        }
    private var shown = false
    private var startedAtMs = 0L
    private var timeoutRunnable: Runnable? = null
    private var appearAnimator: ValueAnimator? = null
    private var dismissAnimator: ValueAnimator? = null
    private var dismissAnimating = false
    private var lastFingerX = downX
    private var lastFingerY = downY
    private var baseX =
        when (edge) {
            EdgeGestureDetector.Edge.LEFT -> 0f
            EdgeGestureDetector.Edge.RIGHT -> screenWidth.toFloat()
            EdgeGestureDetector.Edge.TOP,
            EdgeGestureDetector.Edge.BOTTOM,
            -> downX.coerceIn(0f, screenWidth.toFloat())
        }
    private var baseY =
        when (edge) {
            EdgeGestureDetector.Edge.TOP -> 0f
            EdgeGestureDetector.Edge.BOTTOM -> screenHeight.toFloat()
            EdgeGestureDetector.Edge.LEFT,
            EdgeGestureDetector.Edge.RIGHT,
            -> downY.coerceIn(0f, screenHeight.toFloat())
        }
    private var tipX = baseX
    private var tipY = baseY
    private var cursorX = screenWidth * 0.5f
    private var cursorY = screenHeight * 0.5f
    private var targetCursorX = cursorX
    private var targetCursorY = cursorY
    private var pointerInitialized = false
    private var trackerX = downX
    private var trackerY = downY
    private var trackerOriginX = downX
    private var trackerOriginY = downY
    private var cancelled = true
    private var wasCancelled = true
    private var wasInsideHotspot = false
    private var notificationTriggered = false
    private var lastNotificationProgress = 0f

    fun start(
        fingerX: Float,
        fingerY: Float,
    ) {
        if (shown) return
        if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
            trackerOriginX = fingerX
            trackerOriginY = fingerY
            lastFingerX = fingerX
            lastFingerY = fingerY
            trackerX = fingerX
            trackerY = fingerY
            val start = trackerCursorStart()
            cursorX = start.first
            cursorY = start.second
            targetCursorX = start.first
            targetCursorY = start.second
        }
        pointerInitialized = false
        updatePointer(fingerX, fingerY)
        val params =
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                preferredRefreshRate = PREFERRED_REFRESH_RATE
                VersionCompat.applyCutoutModeAlways(this)
            }

        runCatching {
            windowManager.addView(view, params)
            shown = true
            startedAtMs = SystemClock.uptimeMillis()
            scheduleTimeout()
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            startAppearAnimation()
            AppLogger.a11y(
                LogLevel.INFO,
                "Pointer",
                "started style=${RuntimeGestureConfig.pointerControlStyle} " +
                    "dwellMode=${RuntimeGestureConfig.pointerDwellMode} " +
                    "dwellMs=${RuntimeGestureConfig.pointerDwellMs} " +
                    "gain=${"%.2f".format(initialGain)} " +
                    "cancelDp=${RuntimeGestureConfig.pointerRadiusDp}",
            )
        }.onFailure {
            shown = false
            DebugLog.always("accessibility pointer show failed: ${it.message}")
        }
    }

    fun moveTo(
        fingerX: Float,
        fingerY: Float,
    ) {
        if (!shown || dismissAnimating) return
        val prevCancelled = cancelled
        val prevNotificationProgress = lastNotificationProgress
        val prevDwellState = dwellResult.state
        val prevDwellProgress = dwellResult.chargeProgress
        val prevTipX = tipX
        val prevTipY = tipY
        val prevCursorX = cursorX
        val prevCursorY = cursorY
        val prevTrackerX = trackerX
        val prevTrackerY = trackerY

        val insideHotspot = updatePointer(fingerX, fingerY)
        if (cancelled != wasCancelled) {
            wasCancelled = cancelled
            HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
        }
        if (insideHotspot && !wasInsideHotspot) {
            HapticEngine.perform(service, HapticEngine.HapticCue.HOTSPOT_ENTER)
        }
        wasInsideHotspot = insideHotspot
        maybeTriggerNotificationOnTouch(insideHotspot)

        val stateChanged =
            cancelled != prevCancelled ||
                lastNotificationProgress != prevNotificationProgress ||
                dwellResult.state != prevDwellState ||
                dwellResult.chargeProgress != prevDwellProgress
        val movementEpsilon = (0.45f * service.resources.displayMetrics.density).coerceAtLeast(1f)
        val epsSq = movementEpsilon * movementEpsilon
        val movedEnough =
            distanceSquared(tipX - prevTipX, tipY - prevTipY) >= epsSq ||
                distanceSquared(cursorX - prevCursorX, cursorY - prevCursorY) >= epsSq ||
                distanceSquared(trackerX - prevTrackerX, trackerY - prevTrackerY) >= epsSq
        if (stateChanged || movedEnough) {
            view.postInvalidateOnAnimation()
        }
    }

    fun finish() {
        if (!shown || dismissAnimating) return
        cancelTimeout()
        val tapX: Float
        val tapY: Float
        when (RuntimeGestureConfig.pointerControlStyle) {
            GestureConfig.POINTER_STYLE_TRACKER_CURSOR -> {
                tapX = cursorX
                tapY = cursorY
            }

            else -> {
                tapX = tipX
                tapY = tipY
            }
        }

        val shouldTap = !cancelled
        val wasDragging = dwellMachine.state is PointerDwellMachine.State.DragArmed
        val releaseAction = dwellMachine.resolveRelease(tapX, tapY)
        cancelDwellTick()
        dwellResult = dwellMachine.reset()
        AppLogger.a11y(
            LogLevel.INFO,
            "Pointer",
            "finish cancelled=$cancelled action=${releaseAction::class.simpleName}",
        )
        // Keep the pre-reset dwell snapshot inside PointerOverlayView so it fades/collapses smoothly during dismiss.
        val isNotificationRelease =
            shouldTap &&
                !wasDragging &&
                RuntimeGestureConfig.notificationShadeMode == GestureConfig.NOTIFICATION_SHADE_RELEASE &&
                isInsideNotificationHotspot(tapX, tapY)
        val willTap = shouldTap && !isNotificationRelease && (!notificationOnly || notificationTriggered)
        val confirmed = shouldTap && (isNotificationRelease || !notificationOnly || notificationTriggered)

        dismissWithAnimation(confirmed = confirmed)

        if (shouldTap) {
            if (isNotificationRelease) {
                AccessibilityActionDispatcher.expandNotifications(service)
                DebugLog.info("accessibility notifications clicked by pointer x=$tapX y=$tapY")
            } else if (willTap) {
                when (releaseAction) {
                    is PointerDwellMachine.ReleaseAction.Tap -> {
                        OverlayMotion.showClickRipple(
                            service,
                            releaseAction.x,
                            releaseAction.y,
                            view.pointerColor(),
                            OverlayMotion.FeedbackKind.TAP,
                        )
                        HapticEngine.perform(service, HapticEngine.HapticCue.TAP_CONFIRM)
                        service.dispatchPointerTap(releaseAction.x, releaseAction.y)
                    }

                    is PointerDwellMachine.ReleaseAction.LongPress -> {
                        OverlayMotion.showClickRipple(
                            service,
                            releaseAction.x,
                            releaseAction.y,
                            view.pointerColor(),
                            OverlayMotion.FeedbackKind.LONG_PRESS,
                        )
                        HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                        service.setEdgeOverlaysSuspended(true)
                        mainHandler.postDelayed({
                            if (!DeviceState.canRunGestures(service)) {
                                service.setEdgeOverlaysSuspended(false)
                                return@postDelayed
                            }
                            AccessibilityActionDispatcher.tap(
                                service,
                                releaseAction.x,
                                releaseAction.y,
                                durationMs = releaseAction.durationMs,
                            ) {
                                service.setEdgeOverlaysSuspended(false)
                            }
                        }, POST_FINISH_DISPATCH_DELAY_MS)
                        DebugLog.info(
                            "accessibility long press dispatched x=${releaseAction.x} y=${releaseAction.y} dur=${releaseAction.durationMs}",
                        )
                    }

                    is PointerDwellMachine.ReleaseAction.Drag -> {
                        OverlayMotion.showClickRipple(
                            service,
                            releaseAction.endX,
                            releaseAction.endY,
                            view.pointerColor(),
                            OverlayMotion.FeedbackKind.DRAG,
                        )
                        HapticEngine.perform(service, HapticEngine.HapticCue.TAP_CONFIRM)
                        service.setEdgeOverlaysSuspended(true)
                        mainHandler.postDelayed({
                            dispatchDragGesture(releaseAction)
                        }, POST_FINISH_DISPATCH_DELAY_MS)
                    }
                }
            } else {
                HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
                DebugLog.info("accessibility notification action canceled outside status bar x=$tapX y=$tapY")
            }
        } else {
            HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
            DebugLog.info("accessibility pointer cancelled")
        }
    }

    fun cancel(immediate: Boolean = false) {
        cancelTimeout()
        cancelDwellTick()
        if (immediate) {
            dismissImmediate()
        } else if (!dismissAnimating) {
            cancelled = true
            dwellResult = dwellMachine.reset()
            dismissWithAnimation(confirmed = false)
        }
    }

    private fun scheduleTimeout() {
        cancelTimeout()
        lateinit var runnable: Runnable
        runnable =
            Runnable {
                if (!shown || dismissAnimating || timeoutRunnable !== runnable) return@Runnable
                val timeoutMs = RuntimeGestureConfig.pointerTimeoutMs.coerceIn(2_000, 10_000).toLong()
                val elapsedMs = SystemClock.uptimeMillis() - startedAtMs
                if (PointerDwellMachine.shouldDeferPointerTimeout(dwellMachine.state, elapsedMs)) {
                    mainHandler.postDelayed(runnable, timeoutMs)
                    return@Runnable
                }
                timeoutRunnable = null
                cancelled = true
                cancelDwellTick()
                dwellResult = dwellMachine.reset()
                dismissWithAnimation(confirmed = false)
                AppLogger.a11y(LogLevel.INFO, "Pointer", "pointer auto canceled by timeout")
            }
        timeoutRunnable = runnable
        mainHandler.postDelayed(
            runnable,
            RuntimeGestureConfig.pointerTimeoutMs.coerceIn(2_000, 10_000).toLong(),
        )
    }

    private fun cancelTimeout() {
        val runnable = timeoutRunnable ?: return
        timeoutRunnable = null
        mainHandler.removeCallbacks(runnable)
    }

    private fun startAppearAnimation() {
        if (!shown) return
        cancelAnimators()
        view.animMode = AnimMode.APPEAR
        view.animProgress = 0f
        appearAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = APPEAR_DURATION_MS
                interpolator = EMPHASIZED_DECELERATE
                addUpdateListener {
                    view.animProgress = it.animatedValue as Float
                    view.postInvalidateOnAnimation()
                }
                start()
            }
    }

    private fun dismissWithAnimation(confirmed: Boolean) {
        if (!shown) {
            dismissImmediate()
            return
        }
        if (dismissAnimating) return
        dismissAnimating = true
        val prevAppear = appearAnimator
        appearAnimator = null
        prevAppear?.cancel()
        val prevDismiss = dismissAnimator
        dismissAnimator = null
        prevDismiss?.cancel()
        view.animMode =
            if (confirmed) {
                AnimMode.CONFIRM_DISMISS
            } else {
                AnimMode.CANCEL_DISMISS
            }
        val startProgress = view.animProgress.coerceIn(0f, 1f)
        dismissAnimator =
            ValueAnimator.ofFloat(startProgress, 0f).apply {
                duration = if (confirmed) CONFIRM_DISMISS_DURATION_MS else CANCEL_DISMISS_DURATION_MS
                interpolator = if (confirmed) STANDARD_ACCELERATE else EMPHASIZED_ACCELERATE
                addUpdateListener {
                    view.animProgress = it.animatedValue as Float
                    view.postInvalidateOnAnimation()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        private var canceled = false

                        override fun onAnimationCancel(animation: Animator) {
                            canceled = true
                        }

                        override fun onAnimationEnd(animation: Animator) {
                            if (dismissAnimator === animation) {
                                dismissAnimator = null
                            }
                            dismissAnimating = false
                            if (!canceled) {
                                dismissImmediate()
                            }
                        }
                    },
                )
                start()
            }
    }

    private fun cancelAnimators() {
        val prevAppear = appearAnimator
        appearAnimator = null
        prevAppear?.cancel()
        val prevDismiss = dismissAnimator
        dismissAnimator = null
        dismissAnimating = false
        prevDismiss?.cancel()
    }

    private fun dispatchDragGesture(action: PointerDwellMachine.ReleaseAction.Drag) {
        if (!DeviceState.canRunGestures(service)) {
            service.setEdgeOverlaysSuspended(false)
            return
        }
        val density = service.resources.displayMetrics.density
        val startX = action.startX.coerceAtLeast(1f)
        val startY = action.startY.coerceAtLeast(1f)
        val endX = action.endX.coerceAtLeast(1f)
        val endY = action.endY.coerceAtLeast(1f)
        val travelMs = PointerDwellMachine.computeAdaptiveDragDurationMs(startX, startY, endX, endY, density)
        val settleMs = PointerDwellMachine.DRAG_SETTLE_HOLD_MS
        val useLongPressStage = action.holdBeforeDragMs >= PointerDwellMachine.LONG_PRESS_BEFORE_DRAG_THRESHOLD_MS

        val movePath =
            Path().apply {
                moveTo(startX, startY)
                if (startX == endX && startY == endY) {
                    lineTo(endX + 0.1f, endY + 0.1f)
                } else {
                    lineTo(endX, endY)
                }
            }
        val settlePath =
            Path().apply {
                moveTo(endX, endY)
                lineTo(endX + 0.1f, endY + 0.1f)
            }

        val dispatchSettle = { prevStroke: GestureDescription.StrokeDescription ->
            val settleStroke = prevStroke.continueStroke(settlePath, 0L, settleMs, false)
            val settleGesture = GestureDescription.Builder().addStroke(settleStroke).build()
            val okSettle =
                service.dispatchGesture(
                    settleGesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            DebugLog.info("accessibility drag completed ($startX,$startY)->($endX,$endY)")
                            service.setEdgeOverlaysSuspended(false)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            DebugLog.info("accessibility drag settle cancelled ($startX,$startY)->($endX,$endY)")
                            service.setEdgeOverlaysSuspended(false)
                        }
                    },
                    null,
                )
            if (!okSettle) {
                service.setEdgeOverlaysSuspended(false)
            }
        }

        val dispatchMove = { moveStroke: GestureDescription.StrokeDescription ->
            val moveGesture = GestureDescription.Builder().addStroke(moveStroke).build()
            val okMove =
                service.dispatchGesture(
                    moveGesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (!DeviceState.canRunGestures(service)) {
                                service.setEdgeOverlaysSuspended(false)
                                return
                            }
                            dispatchSettle(moveStroke)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            DebugLog.info("accessibility drag move cancelled ($startX,$startY)->($endX,$endY)")
                            service.setEdgeOverlaysSuspended(false)
                        }
                    },
                    null,
                )
            if (!okMove) {
                service.setEdgeOverlaysSuspended(false)
            }
        }

        if (useLongPressStage) {
            val holdPath =
                Path().apply {
                    moveTo(startX, startY)
                    lineTo(startX + 0.1f, startY + 0.1f)
                }
            val holdStroke = GestureDescription.StrokeDescription(holdPath, 0L, LONG_PRESS_DRAG_HOLD_STAGE_MS, true)
            val holdGesture = GestureDescription.Builder().addStroke(holdStroke).build()
            val okHold =
                service.dispatchGesture(
                    holdGesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (!DeviceState.canRunGestures(service)) {
                                service.setEdgeOverlaysSuspended(false)
                                return
                            }
                            val continuedMove = holdStroke.continueStroke(movePath, 0L, travelMs, true)
                            dispatchMove(continuedMove)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            DebugLog.info("accessibility drag hold cancelled ($startX,$startY)")
                            service.setEdgeOverlaysSuspended(false)
                        }
                    },
                    null,
                )
            DebugLog.info("accessibility 2-stage drag dispatched ($startX,$startY)->($endX,$endY) result=$okHold")
            if (!okHold) {
                service.setEdgeOverlaysSuspended(false)
            }
        } else {
            val moveStroke = GestureDescription.StrokeDescription(movePath, 0L, travelMs, true)
            dispatchMove(moveStroke)
            DebugLog.info("accessibility drag dispatched ($startX,$startY)->($endX,$endY) travel=${travelMs}ms")
        }
    }

    private fun scheduleDwellTick() {
        if (dwellTickScheduled || !shown || dismissAnimating) return
        dwellTickScheduled = true
        view.postOnAnimation(dwellTickRunnable)
    }

    private fun cancelDwellTick() {
        if (!dwellTickScheduled) return
        dwellTickScheduled = false
        view.removeCallbacks(dwellTickRunnable)
    }

    private fun stepDwell(
        activeX: Float,
        activeY: Float,
        insideHotspot: Boolean,
    ) {
        val result =
            dwellMachine.update(
                x = activeX,
                y = activeY,
                nowMs = SystemClock.uptimeMillis(),
                cancelled = cancelled,
                insideNotificationHotspot = insideHotspot,
                mode = RuntimeGestureConfig.pointerDwellMode,
                dwellDurationMs =
                    RuntimeGestureConfig.pointerDwellMs
                        .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
                        .toLong(),
            )
        dwellResult = result
        if (result.justArmed) {
            AppLogger.a11y(LogLevel.INFO, "Pointer", "dwell armed x=$activeX y=$activeY")
            HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
        } else if (result.justStartedDrag) {
            AppLogger.a11y(
                LogLevel.INFO,
                "Pointer",
                "dwell drag started (${result.dragStartX},${result.dragStartY})->($activeX,$activeY)",
            )
            HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
        }
        if (result.needsTick) {
            scheduleDwellTick()
        } else {
            cancelDwellTick()
        }
    }

    private fun dismissImmediate() {
        cancelTimeout()
        cancelDwellTick()
        cancelAnimators()
        view.cancelNotificationAnimator()
        if (!shown) return
        shown = false
        runCatching { windowManager.removeView(view) }
    }

    private fun updatePointer(
        fingerX: Float,
        fingerY: Float,
    ): Boolean {
        val style = RuntimeGestureConfig.pointerControlStyle
        val isTracker = style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR
        if (isTracker) {
            updateTrackerCursor(fingerX, fingerY)
        } else {
            updateLinePointer(fingerX, fingerY)
        }
        lastFingerX = fingerX
        lastFingerY = fingerY
        val activeX = if (isTracker) cursorX else tipX
        val activeY = if (isTracker) cursorY else tipY
        val isDragging = dwellMachine.state is PointerDwellMachine.State.DragArmed
        val insideHotspot = !cancelled && !isDragging && isInsideNotificationHotspot(activeX, activeY)
        val notificationProgress =
            if (isDragging) {
                0f
            } else if (insideHotspot) {
                1f
            } else {
                notificationApproachProgress(activeX, activeY)
            }
        lastNotificationProgress = notificationProgress
        stepDwell(activeX, activeY, insideHotspot)
        pushSnapshot(style, isTracker, notificationProgress)
        return insideHotspot
    }

    private fun pushSnapshot(
        style: String,
        isTracker: Boolean,
        notificationProgress: Float,
    ) {
        view.updateSnapshot(
            style = style,
            baseX = baseX,
            baseY = baseY,
            tipX = tipX,
            tipY = tipY,
            controlX = if (isTracker) trackerOriginX else downX,
            controlY = if (isTracker) trackerOriginY else downY,
            trackerX = trackerX,
            trackerY = trackerY,
            cursorX = cursorX,
            cursorY = cursorY,
            cancelled = cancelled,
            notificationProgress = notificationProgress,
            dwellState = dwellResult.state,
            dwellProgress = dwellResult.chargeProgress,
            dragStartX = dwellResult.dragStartX,
            dragStartY = dwellResult.dragStartY,
        )
    }

    private fun updateLinePointer(
        fingerX: Float,
        fingerY: Float,
    ) {
        val density = service.resources.displayMetrics.density
        val scale =
            (RuntimeGestureConfig.pointerSensitivity.coerceIn(40, 220) / 100f) *
                LINE_POINTER_SCALE
        val margin = RuntimeGestureConfig.pointerMarginDp.coerceAtLeast(0) * density
        val rawDx = fingerX - downX
        val rawDy = fingerY - downY
        val distSq = distanceSquared(rawDx, rawDy)

        val rawTargetX: Float
        val rawTargetY: Float
        if (distSq < DEAD_ZONE_PX * DEAD_ZONE_PX) {
            rawTargetX = baseX.coerceIn(margin, screenWidth - margin)
            rawTargetY = baseY.coerceIn(margin, screenHeight - margin)
        } else {
            rawTargetX = (baseX + rawDx * scale).coerceIn(margin, screenWidth - margin)
            rawTargetY = (baseY + rawDy * scale).coerceIn(margin, screenHeight - margin)
        }
        if (!pointerInitialized) {
            tipX = rawTargetX
            tipY = rawTargetY
            pointerInitialized = true
        } else {
            val stepDp = hypot(rawTargetX - tipX, rawTargetY - tipY) / density.coerceAtLeast(1f)
            val alpha = PointerDwellMachine.computeSmoothingAlpha(stepDp, RuntimeGestureConfig.pointerSmoothing)
            tipX += (rawTargetX - tipX) * alpha
            tipY += (rawTargetY - tipY) * alpha
        }

        val cancelRadius = RuntimeGestureConfig.pointerRadiusDp.coerceAtLeast(32) * density
        cancelled = hypot(tipX - downX, tipY - downY) <= cancelRadius
    }

    private fun updateTrackerCursor(
        fingerX: Float,
        fingerY: Float,
    ) {
        val density = service.resources.displayMetrics.density
        val scale =
            (RuntimeGestureConfig.trackerSensitivity.coerceIn(40, 220) / 100f) *
                TRACKER_CURSOR_SCALE
        val cursorMargin = RuntimeGestureConfig.trackerCursorDp.coerceAtLeast(8) * density
        val trackerRadius = RuntimeGestureConfig.pointerRadiusDp.coerceAtLeast(32) * density
        val cancelRadius = RuntimeGestureConfig.trackerCancelRadiusDp.coerceAtLeast(24) * density

        val dx = (fingerX - lastFingerX) * scale
        val dy = (fingerY - lastFingerY) * scale
        targetCursorX = (targetCursorX + dx).coerceIn(cursorMargin, screenWidth - cursorMargin)
        targetCursorY = (targetCursorY + dy).coerceIn(cursorMargin, screenHeight - cursorMargin)
        if (!pointerInitialized) {
            cursorX = targetCursorX
            cursorY = targetCursorY
            pointerInitialized = true
        } else {
            val stepDp = hypot(targetCursorX - cursorX, targetCursorY - cursorY) / density.coerceAtLeast(1f)
            val alpha = PointerDwellMachine.computeSmoothingAlpha(stepDp, RuntimeGestureConfig.trackerSmoothing)
            cursorX += (targetCursorX - cursorX) * alpha
            cursorY += (targetCursorY - cursorY) * alpha
        }

        val rawTrackerDx = fingerX - trackerOriginX
        val rawTrackerDy = fingerY - trackerOriginY
        val rawDistance = hypot(rawTrackerDx, rawTrackerDy)
        val trackerScale =
            if (rawDistance > trackerRadius && rawDistance > 0f) {
                trackerRadius / rawDistance
            } else {
                1f
            }
        trackerX = trackerOriginX + rawTrackerDx * trackerScale
        trackerY = trackerOriginY + rawTrackerDy * trackerScale

        cancelled = hypot(trackerX - trackerOriginX, trackerY - trackerOriginY) <= cancelRadius
    }

    private fun trackerCursorStart(): Pair<Float, Float> {
        val density = service.resources.displayMetrics.density
        val cursorMargin = RuntimeGestureConfig.trackerCursorDp.coerceAtLeast(8) * density
        return (screenWidth * 0.5f).coerceIn(cursorMargin, screenWidth - cursorMargin) to
            (screenHeight * 0.5f).coerceIn(cursorMargin, screenHeight - cursorMargin)
    }

    private fun notificationApproachProgress(
        x: Float,
        y: Float,
    ): Float {
        val density = service.resources.displayMetrics.density
        val hotspotHeight =
            RuntimeGestureConfig.notificationTopEdgeDp
                .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP) * density
        val startPercent =
            minOf(
                RuntimeGestureConfig.notificationHotspotStartPercent,
                RuntimeGestureConfig.notificationHotspotEndPercent,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
        val endPercent =
            maxOf(
                RuntimeGestureConfig.notificationHotspotStartPercent,
                RuntimeGestureConfig.notificationHotspotEndPercent,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
        val padPx = 24f * density
        val left = screenWidth * startPercent - padPx
        val right = screenWidth * endPercent + padPx
        return if (y <= hotspotHeight * 2.2f && x in left..right) 0.30f else 0f
    }

    private fun maybeTriggerNotificationOnTouch(insideHotspot: Boolean) {
        if (notificationTriggered || cancelled || !insideHotspot) return
        if (RuntimeGestureConfig.notificationShadeMode != GestureConfig.NOTIFICATION_SHADE_TOUCH) return

        notificationTriggered = true
        AccessibilityActionDispatcher.expandNotifications(service)
        val isTracker = RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR
        val x = if (isTracker) cursorX else tipX
        val y = if (isTracker) cursorY else tipY
        DebugLog.info("accessibility notifications touched by pointer x=$x y=$y")
    }

    private fun isInsideNotificationHotspot(
        x: Float,
        y: Float,
    ): Boolean {
        val density = service.resources.displayMetrics.density
        val hotspotHeight =
            RuntimeGestureConfig.notificationTopEdgeDp
                .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP) * density
        val hotspotTop = 0f
        val hotspotBottom = hotspotTop + hotspotHeight
        val startPercent =
            minOf(
                RuntimeGestureConfig.notificationHotspotStartPercent,
                RuntimeGestureConfig.notificationHotspotEndPercent,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
        val endPercent =
            maxOf(
                RuntimeGestureConfig.notificationHotspotStartPercent,
                RuntimeGestureConfig.notificationHotspotEndPercent,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
        return y >= hotspotTop && y <= hotspotBottom && x >= screenWidth * startPercent && x <= screenWidth * endPercent
    }

    private enum class AnimMode {
        APPEAR,
        CONFIRM_DISMISS,
        CANCEL_DISMISS,
    }

    private class Snapshot(
        var style: String = GestureConfig.POINTER_STYLE_LINE_ARROW,
        var baseX: Float = 0f,
        var baseY: Float = 0f,
        var tipX: Float = 0f,
        var tipY: Float = 0f,
        var controlX: Float = 0f,
        var controlY: Float = 0f,
        var trackerX: Float = 0f,
        var trackerY: Float = 0f,
        var cursorX: Float = 0f,
        var cursorY: Float = 0f,
        var cancelled: Boolean = true,
        var notificationProgress: Float = 0f,
        var dwellState: PointerDwellMachine.State = PointerDwellMachine.State.Tap,
        var dwellProgress: Float = 0f,
        var dragStartX: Float = 0f,
        var dragStartY: Float = 0f,
    )

    private class PointerOverlayView(context: Context) : View(context) {
        private val snapshot = Snapshot()
        private var hasSnapshot = false
        private var displayedNotificationProgress = 0f
        private var notificationAnimator: ValueAnimator? = null
        private var armPopProgress = 1f
        private var armPopAnimator: ValueAnimator? = null
        private var dwellLoopActive = false
        private val dwellLoopRunnable: Runnable =
            object : Runnable {
                override fun run() {
                    if (!dwellLoopActive) return
                    val state = snapshot.dwellState
                    if (state is PointerDwellMachine.State.LongPressArmed ||
                        state is PointerDwellMachine.State.DragArmed
                    ) {
                        postInvalidateOnAnimation()
                        postOnAnimation(this)
                    } else {
                        dwellLoopActive = false
                    }
                }
            }
        var animProgress: Float = 1f
        var animMode: AnimMode = AnimMode.APPEAR
        var onDetached: (() -> Unit)? = null

        private fun startArmPopAnimation() {
            armPopAnimator?.cancel()
            armPopProgress = 0f
            armPopAnimator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 220L
                    interpolator = DecelerateInterpolator(1.2f)
                    addUpdateListener { anim ->
                        armPopProgress = anim.animatedValue as Float
                        postInvalidateOnAnimation()
                    }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                if (armPopAnimator === animation) armPopAnimator = null
                            }
                        },
                    )
                    start()
                }
        }

        private fun ensureDwellLoop() {
            if (dwellLoopActive) return
            dwellLoopActive = true
            postOnAnimation(dwellLoopRunnable)
        }

        private fun stopDwellLoop() {
            dwellLoopActive = false
            removeCallbacks(dwellLoopRunnable)
        }

        private fun stopDwellVisualAnimations() {
            stopDwellLoop()
            armPopAnimator?.cancel()
            armPopAnimator = null
        }

        fun updateSnapshot(
            style: String,
            baseX: Float,
            baseY: Float,
            tipX: Float,
            tipY: Float,
            controlX: Float,
            controlY: Float,
            trackerX: Float,
            trackerY: Float,
            cursorX: Float,
            cursorY: Float,
            cancelled: Boolean,
            notificationProgress: Float,
            dwellState: PointerDwellMachine.State,
            dwellProgress: Float,
            dragStartX: Float,
            dragStartY: Float,
        ) {
            val prevTarget = snapshot.notificationProgress
            val prevDwellState = snapshot.dwellState
            snapshot.style = style
            snapshot.baseX = baseX
            snapshot.baseY = baseY
            snapshot.tipX = tipX
            snapshot.tipY = tipY
            snapshot.controlX = controlX
            snapshot.controlY = controlY
            snapshot.trackerX = trackerX
            snapshot.trackerY = trackerY
            snapshot.cursorX = cursorX
            snapshot.cursorY = cursorY
            snapshot.cancelled = cancelled
            snapshot.notificationProgress = notificationProgress.coerceIn(0f, 1f)
            snapshot.dwellState = dwellState
            snapshot.dwellProgress = dwellProgress.coerceIn(0f, 1f)
            snapshot.dragStartX = dragStartX
            snapshot.dragStartY = dragStartY
            hasSnapshot = true
            if (dwellState is PointerDwellMachine.State.LongPressArmed &&
                prevDwellState !is PointerDwellMachine.State.LongPressArmed
            ) {
                startArmPopAnimation()
                ensureDwellLoop()
            } else if (dwellState is PointerDwellMachine.State.DragArmed) {
                ensureDwellLoop()
            } else if (dwellState is PointerDwellMachine.State.Tap || dwellState is PointerDwellMachine.State.Charging) {
                stopDwellLoop()
                if (dwellState is PointerDwellMachine.State.Tap) {
                    armPopAnimator?.cancel()
                    armPopAnimator = null
                    armPopProgress = 1f
                }
            }
            if (prevTarget != snapshot.notificationProgress) {
                animateNotificationMistTo(snapshot.notificationProgress)
            }
        }

        fun cancelNotificationAnimator() {
            stopDwellVisualAnimations()
            val prev = notificationAnimator
            notificationAnimator = null
            prev?.cancel()
        }

        override fun onDetachedFromWindow() {
            cancelNotificationAnimator()
            onDetached?.invoke()
            super.onDetachedFromWindow()
        }

        private fun animateNotificationMistTo(target: Float) {
            val prev = notificationAnimator
            notificationAnimator = null
            prev?.cancel()
            val start = displayedNotificationProgress
            if (start == target) return
            val increasing = target > start
            notificationAnimator =
                ValueAnimator.ofFloat(start, target).apply {
                    duration = if (increasing) 150L else 120L
                    interpolator = if (increasing) EMPHASIZED_DECELERATE else STANDARD_ACCELERATE
                    addUpdateListener { anim ->
                        displayedNotificationProgress = anim.animatedValue as Float
                        postInvalidateOnAnimation()
                    }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                if (notificationAnimator === animation) {
                                    notificationAnimator = null
                                }
                            }
                        },
                    )
                    start()
                }
        }

        private val linePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        private val fillPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
        private val circlePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
        private val mistPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
        private val dwellArcPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
        private val dwellDragPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
            }
        private val dwellArcRect = RectF()
        private val dwellDashEffect: DashPathEffect by lazy {
            val density = resources.displayMetrics.density
            DashPathEffect(floatArrayOf(7f * density, 5f * density), 0f)
        }
        private val mistRect = RectF()
        private var cachedMistShader: Shader? = null
        private var cachedMistLeft = -1f
        private var cachedMistRight = -1f
        private var cachedMistBottom = -1f
        private var cachedMistColor = 0

        override fun onDraw(canvas: Canvas) {
            if (!hasSnapshot) return
            val data = snapshot
            val p = animProgress.coerceIn(0f, 1f)
            if (p <= 0f) return

            val color = pointerColor()
            drawNotificationMist(canvas, displayedNotificationProgress, color, p)
            val alphaFactor =
                if (animMode == AnimMode.APPEAR) {
                    (p / 0.45f).coerceIn(0f, 1f)
                } else {
                    p
                }
            val dismissT = if (animMode == AnimMode.APPEAR) 0f else (1f - p)
            val isConfirmDismiss = animMode == AnimMode.CONFIRM_DISMISS
            if (data.style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                drawTrackerCursor(canvas, data, color, p, alphaFactor)
                drawDwellOverlay(
                    canvas,
                    data,
                    data.cursorX,
                    data.cursorY,
                    color,
                    alphaFactor,
                    isTracker = true,
                    dismissT = dismissT,
                    isConfirmDismiss = isConfirmDismiss,
                )
            } else {
                drawLinePointer(canvas, data, color, p, alphaFactor)
                drawDwellOverlay(
                    canvas,
                    data,
                    data.tipX,
                    data.tipY,
                    color,
                    alphaFactor,
                    isTracker = false,
                    dismissT = dismissT,
                    isConfirmDismiss = isConfirmDismiss,
                )
            }
        }

        private fun drawDwellOverlay(
            canvas: Canvas,
            data: Snapshot,
            activeX: Float,
            activeY: Float,
            color: Int,
            alphaFactor: Float,
            isTracker: Boolean,
            dismissT: Float,
            isConfirmDismiss: Boolean,
        ) {
            val density = resources.displayMetrics.density
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)
            val touchAreaPx =
                if (isTracker) {
                    RuntimeGestureConfig.trackerCursorDp.coerceAtLeast(8) * density
                } else {
                    RuntimeGestureConfig.pointerTouchAreaDp.coerceAtLeast(1) * density
                }
            val baseArcRadius = touchAreaPx * 0.85f + 10f * density
            val strokePx = 2.5f * density
            val nowMs = SystemClock.uptimeMillis()

            when (val state = data.dwellState) {
                is PointerDwellMachine.State.Charging -> {
                    val drawX = state.anchorX
                    val drawY = state.anchorY
                    val dwellMs =
                        RuntimeGestureConfig.pointerDwellMs
                            .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
                            .toLong()
                    val visible = PointerDwellMachine.computeVisibleChargeProgress(data.dwellProgress, dwellMs)
                    if (visible <= 0f) return
                    val fadeIn = PointerDwellMachine.computeVisibleChargeAlpha(visible)
                    val chargeAlpha = alphaFactor * fadeIn
                    if (chargeAlpha <= 0.004f) return
                    val eased = visible * visible * (3f - 2f * visible)
                    val enterScale = 0.88f + 0.12f * fadeIn
                    val anticipation = if (visible > 0.85f) 1f - 0.07f * ((visible - 0.85f) / 0.15f) else 1f
                    val dismissScale = if (isConfirmDismiss) 1f + 0.12f * dismissT else 1f - 0.18f * dismissT
                    val arcRadius = baseArcRadius * enterScale * anticipation * dismissScale
                    dwellArcRect.set(
                        drawX - arcRadius,
                        drawY - arcRadius,
                        drawX + arcRadius,
                        drawY + arcRadius,
                    )
                    dwellArcPaint.strokeWidth = strokePx
                    dwellArcPaint.color = Color.argb((60 * chargeAlpha).toInt().coerceIn(0, 60), r, g, b)
                    canvas.drawCircle(drawX, drawY, arcRadius, dwellArcPaint)
                    dwellArcPaint.color = Color.argb((235 * chargeAlpha).toInt().coerceIn(0, 235), r, g, b)
                    val sweep = 360f * eased
                    canvas.drawArc(dwellArcRect, -90f, sweep, false, dwellArcPaint)

                    val tipAngle = Math.toRadians((-90f + sweep).toDouble())
                    val tipX = drawX + (cos(tipAngle) * arcRadius).toFloat()
                    val tipY = drawY + (sin(tipAngle) * arcRadius).toFloat()
                    fillPaint.color = Color.argb((255 * chargeAlpha).toInt().coerceIn(0, 255), r, g, b)
                    canvas.drawCircle(tipX, tipY, 3.1f * density, fillPaint)
                    fillPaint.color = Color.argb((235 * chargeAlpha).toInt().coerceIn(0, 235), 255, 255, 255)
                    canvas.drawCircle(tipX, tipY, 1.4f * density, fillPaint)
                }

                is PointerDwellMachine.State.LongPressArmed -> {
                    val drawX = state.anchorX
                    val drawY = state.anchorY
                    val pop = armPopProgress.coerceIn(0f, 1f)
                    val overshoot =
                        if (pop < 0.6f) {
                            0.88f + (1.12f - 0.88f) * (pop / 0.6f)
                        } else {
                            1.12f + (1f - 1.12f) * ((pop - 0.6f) / 0.4f)
                        }
                    val breathe = (sin(nowMs * 0.0085) * 0.5 + 0.5).toFloat()
                    val dismissScale = if (isConfirmDismiss) 1f + 0.16f * dismissT else 1f - 0.22f * dismissT
                    val arcRadius = baseArcRadius * overshoot * dismissScale

                    if (pop < 1f) {
                        val waveRadius = baseArcRadius * (1f + 0.75f * pop)
                        dwellArcPaint.strokeWidth = 2.4f * density * (1f - pop * 0.5f)
                        dwellArcPaint.color = Color.argb(((1f - pop) * 195 * alphaFactor).toInt().coerceIn(0, 195), r, g, b)
                        canvas.drawCircle(drawX, drawY, waveRadius, dwellArcPaint)
                    }

                    dwellArcPaint.strokeWidth = (5.5f + 1.5f * breathe) * density
                    val haloAlpha = ((72 + 24 * breathe) * alphaFactor).toInt().coerceIn(0, 110)
                    dwellArcPaint.color = Color.argb(haloAlpha, r, g, b)
                    canvas.drawCircle(drawX, drawY, arcRadius, dwellArcPaint)
                    dwellArcPaint.strokeWidth = strokePx
                    dwellArcPaint.color = Color.argb((255 * alphaFactor).toInt().coerceIn(0, 255), r, g, b)
                    canvas.drawCircle(drawX, drawY, arcRadius, dwellArcPaint)
                    fillPaint.color = Color.argb((255 * alphaFactor).toInt().coerceIn(0, 255), r, g, b)
                    canvas.drawCircle(drawX, drawY, 3.8f * density, fillPaint)
                    circlePaint.color = Color.argb((235 * alphaFactor).toInt().coerceIn(0, 235), 255, 255, 255)
                    circlePaint.strokeWidth = 1.3f * density
                    canvas.drawCircle(drawX, drawY, 3.8f * density, circlePaint)
                }

                is PointerDwellMachine.State.DragArmed -> {
                    val pulse = (sin(nowMs * 0.007) * 0.5 + 0.5).toFloat()
                    val startX = data.dragStartX
                    val startY = data.dragStartY
                    val lineStartX = if (isConfirmDismiss) startX + (activeX - startX) * dismissT else startX
                    val lineStartY = if (isConfirmDismiss) startY + (activeY - startY) * dismissT else startY
                    val originRadius = (touchAreaPx * 0.45f).coerceAtLeast(9f * density) * (1f + 0.10f * pulse)
                    dwellArcPaint.strokeWidth = 2f * density
                    dwellArcPaint.color = Color.argb((220 * alphaFactor).toInt().coerceIn(0, 220), r, g, b)
                    canvas.drawCircle(startX, startY, originRadius, dwellArcPaint)
                    fillPaint.color = Color.argb((220 * alphaFactor).toInt().coerceIn(0, 220), r, g, b)
                    canvas.drawCircle(startX, startY, 3.5f * density, fillPaint)

                    val dashPhase = -((nowMs % 1000L) / 1000f) * 42f * density
                    dwellDragPaint.strokeWidth = 2.6f * density
                    dwellDragPaint.color = Color.argb((230 * alphaFactor).toInt().coerceIn(0, 230), r, g, b)
                    dwellDragPaint.pathEffect = DashPathEffect(floatArrayOf(7f * density, 5f * density), dashPhase)
                    canvas.drawLine(lineStartX, lineStartY, activeX, activeY, dwellDragPaint)
                    dwellDragPaint.pathEffect = null

                    dwellArcPaint.strokeWidth = 1.8f * density
                    dwellArcPaint.color = Color.argb((215 * alphaFactor).toInt().coerceIn(0, 215), r, g, b)
                    val reticleScale = if (isConfirmDismiss) 1f + 0.15f * dismissT else 1f
                    val reticleR = (touchAreaPx * 0.58f).coerceAtLeast(12f * density) * reticleScale
                    canvas.drawCircle(activeX, activeY, reticleR, dwellArcPaint)

                    drawArrowHead(
                        canvas = canvas,
                        baseX = lineStartX,
                        baseY = lineStartY,
                        tipX = activeX,
                        tipY = activeY,
                        color = color,
                        wingScale = 0.85f,
                        strokeWidth = 2.6f * density,
                        alphaFactor = alphaFactor,
                    )
                }

                PointerDwellMachine.State.Tap -> Unit
            }
        }

        private fun drawNotificationMist(
            canvas: Canvas,
            rawProgress: Float,
            baseColor: Int,
            overlayAlpha: Float,
        ) {
            val progress = rawProgress.coerceIn(0f, 1f)
            if (progress <= 0f) return
            val density = resources.displayMetrics.density
            val eased = progress * progress * (3f - 2f * progress)
            val startPercent =
                minOf(
                    RuntimeGestureConfig.notificationHotspotStartPercent,
                    RuntimeGestureConfig.notificationHotspotEndPercent,
                ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
            val endPercent =
                maxOf(
                    RuntimeGestureConfig.notificationHotspotStartPercent,
                    RuntimeGestureConfig.notificationHotspotEndPercent,
                ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
            val viewWidth = width.toFloat().takeIf { it > 0f } ?: resources.displayMetrics.widthPixels.toFloat()
            val left = viewWidth * startPercent
            val right = (viewWidth * endPercent).coerceAtLeast(left + density)
            val bottom =
                (
                    RuntimeGestureConfig.notificationTopEdgeDp
                        .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP) * density
                ).coerceAtLeast(density)
            val r = Color.red(baseColor)
            val g = Color.green(baseColor)
            val b = Color.blue(baseColor)
            if (
                cachedMistShader == null ||
                cachedMistLeft != left ||
                cachedMistRight != right ||
                cachedMistBottom != bottom ||
                cachedMistColor != baseColor
            ) {
                cachedMistLeft = left
                cachedMistRight = right
                cachedMistBottom = bottom
                cachedMistColor = baseColor
                val verticalMist =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        bottom,
                        intArrayOf(
                            Color.argb(124, r, g, b),
                            Color.argb(44, r, g, b),
                            Color.argb(0, r, g, b),
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                val horizontalFeather =
                    LinearGradient(
                        left,
                        0f,
                        right,
                        0f,
                        intArrayOf(
                            0x00FFFFFF,
                            0xFFFFFFFF.toInt(),
                            0xFFFFFFFF.toInt(),
                            0x00FFFFFF,
                        ),
                        floatArrayOf(0f, 0.18f, 0.82f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                cachedMistShader = ComposeShader(verticalMist, horizontalFeather, PorterDuff.Mode.DST_IN)
            }
            val alphaScale = overlayAlpha.coerceIn(0f, 1f)
            mistRect.set(left, 0f, right, bottom)
            mistPaint.shader = cachedMistShader
            mistPaint.alpha = (255 * eased * alphaScale).toInt().coerceIn(0, 255)
            canvas.drawRect(mistRect, mistPaint)
        }

        private fun drawLinePointer(
            canvas: Canvas,
            data: Snapshot,
            color: Int,
            p: Float,
            alphaFactor: Float,
        ) {
            val density = resources.displayMetrics.density
            val controlRadius = RuntimeGestureConfig.pointerRadiusDp.coerceAtLeast(32) * density
            val baseAlpha = RuntimeGestureConfig.pointerControlAlpha.coerceIn(0, 255)
            val baseLineWidth = RuntimeGestureConfig.pointerLineDp.coerceAtLeast(1) * density

            val ringScale: Float
            val drawTipX: Float
            val drawTipY: Float
            val wingScale: Float
            val drawLineWidth: Float

            when (animMode) {
                AnimMode.APPEAR -> {
                    ringScale = 0.82f + 0.18f * p
                    drawTipX = data.baseX + (data.tipX - data.baseX) * p
                    drawTipY = data.baseY + (data.tipY - data.baseY) * p
                    wingScale = 0.65f + 0.35f * p
                    drawLineWidth = baseLineWidth
                }

                AnimMode.CONFIRM_DISMISS -> {
                    val t = 1f - p
                    ringScale = 1f + 0.08f * t
                    drawTipX = data.tipX
                    drawTipY = data.tipY
                    wingScale = 1f
                    drawLineWidth = baseLineWidth * (1f - 0.45f * t)
                }

                AnimMode.CANCEL_DISMISS -> {
                    ringScale = 0.72f + 0.28f * p
                    drawTipX = data.baseX + (data.tipX - data.baseX) * p
                    drawTipY = data.baseY + (data.tipY - data.baseY) * p
                    wingScale = 1f
                    drawLineWidth = baseLineWidth
                }
            }

            if (baseAlpha > 0) {
                circlePaint.color = Color.argb((baseAlpha * alphaFactor).toInt().coerceIn(0, 255), 255, 255, 255)
                circlePaint.strokeWidth = 1.5f * density
                canvas.drawCircle(data.controlX, data.controlY, controlRadius * ringScale, circlePaint)
            }

            linePaint.color =
                Color.argb(
                    (255 * alphaFactor).toInt().coerceIn(0, 255),
                    Color.red(color),
                    Color.green(color),
                    Color.blue(color),
                )
            linePaint.strokeWidth = drawLineWidth
            canvas.drawLine(data.baseX, data.baseY, drawTipX, drawTipY, linePaint)
            drawArrowHead(canvas, data.baseX, data.baseY, drawTipX, drawTipY, color, wingScale, drawLineWidth, alphaFactor)
            linePaint.alpha = 255
            linePaint.strokeWidth = baseLineWidth
        }

        private fun drawTrackerCursor(
            canvas: Canvas,
            data: Snapshot,
            color: Int,
            p: Float,
            alphaFactor: Float,
        ) {
            val density = resources.displayMetrics.density
            val controlRadius = RuntimeGestureConfig.pointerRadiusDp.coerceAtLeast(32) * density
            val cancelRadius = RuntimeGestureConfig.trackerCancelRadiusDp.coerceAtLeast(24) * density
            val ballRadius = RuntimeGestureConfig.trackerBallDp.coerceAtLeast(6) * density
            val cursorRadius = RuntimeGestureConfig.trackerCursorDp.coerceAtLeast(8) * density
            val baseAlpha = RuntimeGestureConfig.pointerControlAlpha.coerceIn(0, 255)

            val ringScale: Float
            val cursorScale: Float
            val drawCursorX: Float
            val drawCursorY: Float

            when (animMode) {
                AnimMode.APPEAR -> {
                    ringScale = 0.82f + 0.18f * p
                    cursorScale = 0.55f + 0.45f * p
                    drawCursorX = data.cursorX
                    drawCursorY = data.cursorY
                }

                AnimMode.CONFIRM_DISMISS -> {
                    val t = 1f - p
                    ringScale = 1f + 0.08f * t
                    cursorScale = 1f + 0.12f * t
                    drawCursorX = data.cursorX
                    drawCursorY = data.cursorY
                }

                AnimMode.CANCEL_DISMISS -> {
                    ringScale = 0.65f + 0.35f * p
                    cursorScale = 0.65f + 0.35f * p
                    drawCursorX = data.cursorX
                    drawCursorY = data.cursorY
                }
            }

            if (baseAlpha > 0) {
                circlePaint.color = Color.argb((baseAlpha * alphaFactor).toInt().coerceIn(0, 255), 255, 255, 255)
                circlePaint.strokeWidth = 1.5f * density
                canvas.drawCircle(data.controlX, data.controlY, controlRadius * ringScale, circlePaint)
                circlePaint.color = Color.argb((baseAlpha * 0.8f * alphaFactor).toInt().coerceIn(0, 255), 255, 80, 80)
                canvas.drawCircle(data.controlX, data.controlY, cancelRadius * ringScale, circlePaint)
            }

            val ballColor =
                if (data.cancelled) {
                    Color.argb(
                        (210 * alphaFactor).toInt().coerceIn(0, 255),
                        255,
                        80,
                        80,
                    )
                } else {
                    Color.argb(
                        (255 * alphaFactor).toInt().coerceIn(0, 255),
                        Color.red(color),
                        Color.green(color),
                        Color.blue(color),
                    )
                }
            fillPaint.color = ballColor
            canvas.drawCircle(data.trackerX, data.trackerY, ballRadius * ringScale, fillPaint)

            val drawRadius = cursorRadius * cursorScale
            if (animMode == AnimMode.APPEAR) {
                val haloRadius = cursorRadius * (1.6f - 0.6f * p)
                val haloAlpha = ((1f - p) * 140f * alphaFactor).toInt().coerceIn(0, 140)
                if (haloAlpha > 0) {
                    circlePaint.color = Color.argb(haloAlpha, Color.red(color), Color.green(color), Color.blue(color))
                    circlePaint.strokeWidth = 2f * density
                    canvas.drawCircle(drawCursorX, drawCursorY, haloRadius, circlePaint)
                }
            }
            circlePaint.color =
                Color.argb(
                    (255 * alphaFactor).toInt().coerceIn(0, 255),
                    Color.red(color),
                    Color.green(color),
                    Color.blue(color),
                )
            circlePaint.strokeWidth = 2.5f * density
            canvas.drawCircle(drawCursorX, drawCursorY, drawRadius, circlePaint)
            canvas.drawLine(drawCursorX - drawRadius, drawCursorY, drawCursorX + drawRadius, drawCursorY, circlePaint)
            canvas.drawLine(drawCursorX, drawCursorY - drawRadius, drawCursorX, drawCursorY + drawRadius, circlePaint)
        }

        private fun drawArrowHead(
            canvas: Canvas,
            baseX: Float,
            baseY: Float,
            tipX: Float,
            tipY: Float,
            color: Int,
            wingScale: Float,
            strokeWidth: Float,
            alphaFactor: Float,
        ) {
            val density = resources.displayMetrics.density
            if (!shouldDrawArrowHead(baseX, baseY, tipX, tipY, MIN_ARROW_LINE_LENGTH_DP * density)) return
            val arrowSize = RuntimeGestureConfig.pointerArrowDp.coerceAtLeast(8) * density * wingScale
            val angle = atan2(tipY - baseY, tipX - baseX)
            val wingAngleA = angle + ARROW_WING_ANGLE_RADIANS
            val wingAngleB = angle - ARROW_WING_ANGLE_RADIANS
            linePaint.color =
                Color.argb(
                    (255 * alphaFactor).toInt().coerceIn(0, 255),
                    Color.red(color),
                    Color.green(color),
                    Color.blue(color),
                )
            linePaint.strokeWidth = strokeWidth
            canvas.drawLine(
                tipX,
                tipY,
                tipX - cos(wingAngleA) * arrowSize,
                tipY - sin(wingAngleA) * arrowSize,
                linePaint,
            )
            canvas.drawLine(
                tipX,
                tipY,
                tipX - cos(wingAngleB) * arrowSize,
                tipY - sin(wingAngleB) * arrowSize,
                linePaint,
            )
        }

        fun pointerColor(): Int {
            return Color.rgb(
                RuntimeGestureConfig.pointerColorRed.coerceIn(0, 255),
                RuntimeGestureConfig.pointerColorGreen.coerceIn(0, 255),
                RuntimeGestureConfig.pointerColorBlue.coerceIn(0, 255),
            )
        }
    }

    internal companion object {
        const val LINE_POINTER_SCALE = 3.0f
        const val TRACKER_CURSOR_SCALE = 3.0f
        const val DEAD_ZONE_PX = 0.8f
        const val MIN_ARROW_LINE_LENGTH_DP = 12f
        const val POST_FINISH_DISPATCH_DELAY_MS = 12L
        const val LONG_PRESS_DRAG_HOLD_STAGE_MS = 540L
        const val ARROW_WING_ANGLE_RADIANS = OverlayMotion.ARROW_WING_ANGLE_RADIANS
        const val PREFERRED_REFRESH_RATE = 120f
        const val APPEAR_DURATION_MS = OverlayMotion.APPEAR_DURATION_MS
        const val CONFIRM_DISMISS_DURATION_MS = OverlayMotion.CONFIRM_DISMISS_DURATION_MS
        const val CANCEL_DISMISS_DURATION_MS = OverlayMotion.CANCEL_DISMISS_DURATION_MS
        val EMPHASIZED_DECELERATE = OverlayMotion.EMPHASIZED_DECELERATE
        val STANDARD_ACCELERATE = OverlayMotion.STANDARD_ACCELERATE
        val EMPHASIZED_ACCELERATE = OverlayMotion.EMPHASIZED_ACCELERATE

        internal fun distanceSquared(
            dx: Float,
            dy: Float,
        ): Float = dx * dx + dy * dy

        internal fun shouldDrawArrowHead(
            baseX: Float,
            baseY: Float,
            tipX: Float,
            tipY: Float,
            minLengthPx: Float,
        ): Boolean {
            return distanceSquared(tipX - baseX, tipY - baseY) >= minLengthPx * minLengthPx
        }
    }
}
