package com.example.edgegesture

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
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import com.example.edgegesture.compat.VersionCompat
import de.robv.android.xposed.XposedBridge
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.sqrt

object OneHandPointer {
    private val mainHandlerLock = Any()
    private val sessionLock = Any()
    private val pendingRunnablesLock = Any()

    @Volatile private var mainHandler: Handler? = null

    @Volatile private var session: Session? = null
    private val physicalStreamGeneration = java.util.concurrent.atomic.AtomicLong()
    private val cancelGeneration = java.util.concurrent.atomic.AtomicLong()
    private val pendingPostGestureRunnables = mutableListOf<Runnable>()

    @Volatile private var activeSyntheticStroke: ActiveSyntheticStroke? = null

    private data class ActiveSyntheticStroke(
        val contextRef: WeakReference<Context>,
        val downTime: Long,
        val touchArea: Float,
        @Volatile var lastX: Float,
        @Volatile var lastY: Float,
    )

    @Volatile private var cachedSetDisplayIdMethod: Method? = null

    @Volatile private var cachedImInjectMethod: Method? = null

    @Volatile private var cachedImgInject: Pair<Any, Method>? = null

    @Volatile private var cachedStatusBarExpandMethod: Pair<Class<*>, Method>? = null

    fun onPhysicalDown() {
        physicalStreamGeneration.incrementAndGet()
    }

    private data class Session(
        val contextRef: java.lang.ref.WeakReference<Context>,
        val overlay: PointerOverlay,
        val width: Float,
        val height: Float,
        val margin: Float,
        var anchorX: Float,
        var anchorY: Float,
        val controlRadius: Float,
        val controlAlpha: Int,
        val sensitivity: Float,
        val arrowSize: Float,
        val lineWidth: Float,
        val trackerBallSize: Float,
        val touchArea: Float,
        val color: Int,
        val startupLineLength: Float,
        val startupInset: Float,
        val maxPointerSpeed: Float,
        val notificationHotspotTop: Float,
        val notificationHotspotHeight: Float,
        val notificationOnly: Boolean,
        val controlStyle: String,
        var controlOriginX: Float,
        var controlOriginY: Float,
        var lastFingerX: Float,
        var lastFingerY: Float,
        var basePointerX: Float,
        var basePointerY: Float,
        var pointerX: Float,
        var pointerY: Float,
        var targetX: Float,
        var targetY: Float,
        var waitingForControlOrigin: Boolean = true,
        var settleMoveCount: Int = CONTROL_START_SKIP_MOVES,
        var timeoutRunnable: Runnable? = null,
        var notificationShadeRunnable: Runnable? = null,
        var notificationShadeTriggered: Boolean = false,
        var notificationPreviewProgress: Float = 0f,
        var wasInsideCancelCircle: Boolean = true,
        var wasInsideHotspot: Boolean = false,
        val dwellMachine: PointerDwellMachine,
        var dwellResult: PointerDwellMachine.StepResult = dwellMachine.lastResult,
        var dwellTickRunnable: Runnable? = null,
    )

    fun isActive(): Boolean {
        return session != null
    }

    fun cancel() {
        cancelGeneration.incrementAndGet()
        cancelPendingPostTap()
        val current =
            synchronized(sessionLock) {
                session.also { session = null }
            } ?: return
        stopDwellTicker(current)
        current.dwellMachine.reset()
        cancelNotificationShadeHold(current)
        cancelTimeout(current)
        dismissWithAnimation(current, confirmed = false)
    }

    private fun cancelPendingPostTap() {
        val toRemove: List<Runnable>
        val strokeToCancel: ActiveSyntheticStroke?
        synchronized(pendingRunnablesLock) {
            toRemove = pendingPostGestureRunnables.toList()
            pendingPostGestureRunnables.clear()
            strokeToCancel = activeSyntheticStroke
            activeSyntheticStroke = null
        }
        val handler = mainHandler
        toRemove.forEach { runnable ->
            handler?.removeCallbacks(runnable)
        }
        if (strokeToCancel != null) {
            strokeToCancel.contextRef.get()?.let { ctx ->
                injectCancelStroke(ctx, strokeToCancel)
            }
        }
    }

    private fun ensureMainHandler(): Handler {
        return mainHandler ?: synchronized(mainHandlerLock) {
            mainHandler ?: Handler(Looper.getMainLooper()).also { mainHandler = it }
        }
    }

    private fun schedulePostGesture(
        delayMs: Long,
        block: () -> Unit,
    ) {
        val handler = ensureMainHandler()
        lateinit var runnable: Runnable
        runnable =
            Runnable {
                synchronized(pendingRunnablesLock) {
                    pendingPostGestureRunnables.remove(runnable)
                }
                block()
            }
        synchronized(pendingRunnablesLock) {
            pendingPostGestureRunnables.add(runnable)
        }
        handler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
    }

    fun start(
        context: Context,
        anchorX: Float,
        anchorY: Float,
        fingerX: Float,
        fingerY: Float,
        notificationOnly: Boolean = false,
    ): Boolean {
        synchronized(sessionLock) { if (session != null) return true }

        val bounds = screenBounds(context)
        val overlay = PointerOverlay(context)
        val margin = dp(context, RuntimeGestureConfig.pointerMarginDp.toFloat())
        val controlRadius = dp(context, RuntimeGestureConfig.pointerRadiusDp.toFloat())
        val controlAlpha = RuntimeGestureConfig.pointerControlAlpha.coerceIn(0, 255)
        val sensitivity = RuntimeGestureConfig.pointerSensitivity / 100f
        val arrowSize = dp(context, RuntimeGestureConfig.pointerArrowDp.toFloat())
        val lineWidth = dp(context, RuntimeGestureConfig.pointerLineDp.toFloat())
        val trackerBallSize = dp(context, RuntimeGestureConfig.trackerBallDp.toFloat())
        val controlStyle = RuntimeGestureConfig.pointerControlStyle
        val touchArea =
            if (controlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                dp(context, RuntimeGestureConfig.trackerCursorDp.toFloat())
            } else {
                dp(context, RuntimeGestureConfig.pointerTouchAreaDp.toFloat())
            }
        val maxSpeedPercent =
            if (controlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                RuntimeGestureConfig.trackerMaxSpeed
            } else {
                RuntimeGestureConfig.pointerMaxSpeed
            }
        val speedScale = maxSpeedPercent.coerceIn(40, 500) / 100f
        val maxPointerSpeed = bounds.second * speedScale
        val notificationHotspotTop = 0f
        val notificationHotspotHeight = notificationHotspotHeight(context, bounds.second)
        val pointerColor =
            Color.rgb(
                RuntimeGestureConfig.pointerColorRed.coerceIn(0, 255),
                RuntimeGestureConfig.pointerColorGreen.coerceIn(0, 255),
                RuntimeGestureConfig.pointerColorBlue.coerceIn(0, 255),
            )
        val startX = anchorX.coerceIn(margin, bounds.first - margin)
        val startY = anchorY.coerceIn(margin, bounds.second - margin)
        val startupLineLength = maxOf(dp(context, STARTUP_LINE_LENGTH_DP), arrowSize * 4.2f, touchArea * 2.1f)
        val startupInset = maxOf(dp(context, STARTUP_INSET_DP), arrowSize * 1.4f)
        val initialPointer =
            if (controlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                trackerCursorStart(
                    width = bounds.first,
                    height = bounds.second,
                    anchorX = startX,
                    anchorY = startY,
                    margin = margin,
                    controlRadius = controlRadius,
                    touchArea = touchArea,
                )
            } else {
                startupPointerFor(
                    width = bounds.first,
                    height = bounds.second,
                    margin = margin,
                    anchorX = startX,
                    anchorY = startY,
                    lineLength = startupLineLength,
                    inset = startupInset,
                )
            }

        val newSession =
            Session(
                contextRef = java.lang.ref.WeakReference(context.applicationContext ?: context),
                overlay = overlay,
                width = bounds.first,
                height = bounds.second,
                margin = margin,
                anchorX = startX,
                anchorY = startY,
                controlRadius = controlRadius,
                controlAlpha = controlAlpha,
                sensitivity = sensitivity,
                arrowSize = arrowSize,
                lineWidth = lineWidth,
                trackerBallSize = trackerBallSize,
                touchArea = touchArea,
                color = pointerColor,
                startupLineLength = startupLineLength,
                startupInset = startupInset,
                maxPointerSpeed = maxPointerSpeed,
                notificationHotspotTop = notificationHotspotTop,
                notificationHotspotHeight = notificationHotspotHeight,
                notificationOnly = notificationOnly,
                controlStyle = controlStyle,
                controlOriginX = fingerX,
                controlOriginY = fingerY,
                lastFingerX = fingerX,
                lastFingerY = fingerY,
                basePointerX = initialPointer.first,
                basePointerY = initialPointer.second,
                pointerX = initialPointer.first,
                pointerY = initialPointer.second,
                targetX = initialPointer.first,
                targetY = initialPointer.second,
                waitingForControlOrigin = false,
                settleMoveCount = 0,
                dwellMachine =
                    PointerDwellMachine.fromDensity(
                        density = context.resources.displayMetrics.density,
                        dwellDurationMs =
                            RuntimeGestureConfig.pointerDwellMs
                                .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
                                .toLong(),
                        mode = RuntimeGestureConfig.pointerDwellMode,
                    ),
            )
        val installed =
            synchronized(sessionLock) {
                if (session != null) {
                    false
                } else {
                    session = newSession
                    true
                }
            }
        if (!installed) return true

        overlay.show(
            newSession.anchorX,
            newSession.anchorY,
            controlRadius,
            controlAlpha,
            arrowSize,
            lineWidth,
            newSession.trackerBallSize,
            touchArea,
            pointerColor,
            newSession.pointerX,
            newSession.pointerY,
            newSession.controlStyle,
            newSession.notificationPreviewProgress,
            newSession.dwellResult,
            onShowFailed = {
                val removed =
                    synchronized(sessionLock) {
                        if (session === newSession) {
                            session = null
                            true
                        } else {
                            false
                        }
                    }
                if (removed) {
                    stopDwellTicker(newSession)
                    cancelNotificationShadeHold(newSession)
                    cancelTimeout(newSession)
                }
            },
        )
        overlay.startAppearAnimation()
        scheduleTimeout(newSession)
        updateNotificationShadeHold(newSession)
        updateDwell(newSession, SystemClock.uptimeMillis())
        DebugLog.info("one hand pointer started")
        return true
    }

    fun handleMotion(
        context: Context,
        event: MotionEvent,
    ): Boolean {
        return handleRawMotion(context, event.actionMasked, event.rawX, event.rawY, event.eventTime)
    }

    fun handleRawMotion(
        context: Context,
        actionMasked: Int,
        rawX: Float,
        rawY: Float,
        eventTime: Long,
    ): Boolean {
        val current = session ?: return false

        return when (actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                movePointer(current, rawX, rawY, eventTime)
                true
            }
            MotionEvent.ACTION_UP -> {
                finish(context, current, click = true)
                true
            }
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_CANCEL,
            -> {
                finish(context, current, click = false)
                true
            }
            else -> true
        }
    }

    private fun movePointer(
        current: Session,
        fingerX: Float,
        fingerY: Float,
        eventTime: Long,
    ) {
        if (movePointerByJoystick(current, fingerX, fingerY, eventTime)) {
            renderPointerAtTarget(current)
        }
    }

    private fun movePointerByJoystick(
        current: Session,
        fingerX: Float,
        fingerY: Float,
        eventTime: Long,
    ): Boolean {
        if (current.waitingForControlOrigin) {
            current.controlOriginX = fingerX
            current.controlOriginY = fingerY
            current.lastFingerX = fingerX
            current.lastFingerY = fingerY
            current.basePointerX = current.pointerX
            current.basePointerY = current.pointerY
            current.targetX = current.pointerX
            current.targetY = current.pointerY
            current.waitingForControlOrigin = false
            current.settleMoveCount = CONTROL_START_SKIP_MOVES
            updateTrackerAnchor(current, fingerX, fingerY)
            current.overlay.moveTo(
                current.anchorX,
                current.anchorY,
                current.controlRadius,
                current.controlAlpha,
                current.arrowSize,
                current.lineWidth,
                current.trackerBallSize,
                current.touchArea,
                current.color,
                current.pointerX,
                current.pointerY,
                current.controlStyle,
                current.notificationPreviewProgress,
                current.dwellResult,
            )
            DebugLog.info("pointer control origin set x=$fingerX y=$fingerY")
            return false
        }

        current.lastFingerX = fingerX
        current.lastFingerY = fingerY
        updateTrackerAnchor(current, fingerX, fingerY)

        if (current.settleMoveCount > 0) {
            current.settleMoveCount -= 1
            return false
        }

        val dx = fingerX - current.controlOriginX
        val dy = fingerY - current.controlOriginY
        val distance = sqrt(dx * dx + dy * dy)
        val gain = pointerGain(current)

        val nextTargetX: Float
        val nextTargetY: Float
        if (distance < DEAD_ZONE_PX) {
            nextTargetX = current.basePointerX
            nextTargetY = current.basePointerY
        } else {
            nextTargetX =
                (current.basePointerX + dx * gain)
                    .coerceIn(current.margin, current.width - current.margin)
            nextTargetY =
                (current.basePointerY + dy * gain)
                    .coerceIn(current.margin, current.height - current.margin)
        }

        current.targetX = nextTargetX
        current.targetY = nextTargetY
        return true
    }

    private fun updateTrackerAnchor(
        current: Session,
        fingerX: Float,
        fingerY: Float,
    ) {
        if (current.controlStyle != GestureConfig.POINTER_STYLE_TRACKER_CURSOR) return

        current.anchorX = fingerX.coerceIn(0f, current.width)
        current.anchorY = fingerY.coerceIn(0f, current.height)
    }

    private fun renderPointerAtTarget(current: Session) {
        current.pointerX = current.targetX
        current.pointerY = current.targetY
        val insideCancel = shouldCancelClick(current)
        if (insideCancel != current.wasInsideCancelCircle) {
            current.wasInsideCancelCircle = insideCancel
            current.contextRef.get()?.let { ctx ->
                HapticEngine.perform(ctx, HapticEngine.HapticCue.THRESHOLD_TICK)
            }
        }
        updateDwell(current, SystemClock.uptimeMillis())
        current.overlay.moveTo(
            current.anchorX,
            current.anchorY,
            current.controlRadius,
            current.controlAlpha,
            current.arrowSize,
            current.lineWidth,
            current.trackerBallSize,
            current.touchArea,
            current.color,
            current.pointerX,
            current.pointerY,
            current.controlStyle,
            current.notificationPreviewProgress,
            current.dwellResult,
        )
        updateNotificationShadeHold(current)
    }

    /**
     * Compute linear pointer gain.
     * Fast finger movement no longer increases gain, which avoids an inertial feel.
     */
    private fun pointerGain(current: Session): Float {
        val baseSensitivity =
            if (current.controlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                (RuntimeGestureConfig.trackerSensitivity / 100f).coerceAtLeast(0.1f)
            } else {
                current.sensitivity.coerceAtLeast(0.1f)
            }

        val modeGain =
            if (current.controlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                TRACKER_CURSOR_GAIN
            } else {
                LINE_ARROW_GAIN
            }

        val speedGain = (current.maxPointerSpeed / current.height).coerceIn(0.4f, 5f)
        return baseSensitivity * modeGain * speedGain
    }

    private fun trackerCursorStart(
        width: Float,
        height: Float,
        anchorX: Float,
        anchorY: Float,
        margin: Float,
        controlRadius: Float,
        touchArea: Float,
    ): Pair<Float, Float> {
        return (width * 0.5f).coerceIn(margin, width - margin) to
            (height * 0.5f).coerceIn(margin, height - margin)
    }

    private fun startupPointerFor(
        width: Float,
        height: Float,
        margin: Float,
        anchorX: Float,
        anchorY: Float,
        lineLength: Float,
        inset: Float,
    ): Pair<Float, Float> {
        val safeMargin = max(margin, lineLength * STARTUP_SAFE_MARGIN_FACTOR)
        val minX = safeMargin.coerceAtMost(width / 2f)
        val maxX = (width - safeMargin).coerceAtLeast(width / 2f)
        val minY = safeMargin.coerceAtMost(height / 2f)
        val maxY = (height - safeMargin).coerceAtLeast(height / 2f)
        val left = anchorX
        val right = width - anchorX
        val top = anchorY
        val bottom = height - anchorY
        val minDistance = minOf(left, right, top, bottom)
        val canGoUp = anchorY - lineLength >= minY
        val canGoDown = anchorY + lineLength <= maxY
        val verticalDirection =
            when {
                canGoUp -> -1f
                canGoDown -> 1f
                top > bottom -> -1f
                else -> 1f
            }

        val rawX: Float
        val rawY: Float
        when (minDistance) {
            left -> {
                rawX = anchorX + inset
                rawY = anchorY + verticalDirection * lineLength
            }
            right -> {
                rawX = anchorX - inset
                rawY = anchorY + verticalDirection * lineLength
            }
            top -> {
                rawX = anchorX
                rawY = anchorY + lineLength
            }
            else -> {
                rawX = anchorX
                rawY = anchorY - lineLength
            }
        }

        return rawX.coerceIn(minX, maxX) to rawY.coerceIn(minY, maxY)
    }

    private fun finish(
        context: Context,
        current: Session,
        click: Boolean,
    ) {
        stopDwellTicker(current)
        cancelNotificationShadeHold(current)
        cancelTimeout(current)
        val arrowTipX = current.pointerX
        val arrowTipY = current.pointerY
        val tapTouchArea = current.touchArea
        val shouldClick = click && !shouldCancelClick(current)
        val releaseAction = current.dwellMachine.resolveRelease(arrowTipX, arrowTipY)
        current.dwellResult = current.dwellMachine.reset()

        synchronized(sessionLock) {
            if (session === current) {
                session = null
            }
        }
        dismissWithAnimation(current, confirmed = shouldClick)

        val finishedPhysicalGen = physicalStreamGeneration.get()
        val finishedCancelGen = cancelGeneration.get()
        val appContext = context.applicationContext ?: context
        if (shouldClick) {
            val notificationTap =
                RuntimeGestureConfig.notificationShadeMode ==
                    GestureConfig.NOTIFICATION_SHADE_RELEASE &&
                    isInsideNotificationHotspot(current, arrowTipX, arrowTipY)
            val hapticCue =
                when {
                    notificationTap -> HapticEngine.HapticCue.HOTSPOT_ENTER
                    releaseAction is PointerDwellMachine.ReleaseAction.LongPress -> HapticEngine.HapticCue.ACTION_CONFIRM
                    else -> HapticEngine.HapticCue.TAP_CONFIRM
                }
            HapticEngine.perform(appContext, hapticCue)
            postToMain {
                cancelPendingPostTap()
                if (notificationTap) {
                    schedulePostGesture(TAP_AFTER_OVERLAY_DISMISS_MS) {
                        if (!shouldDispatchPostTap(
                                physicalStreamGeneration.get(),
                                finishedPhysicalGen,
                                cancelGeneration.get(),
                                finishedCancelGen,
                            )
                        ) {
                            return@schedulePostGesture
                        }
                        if (!DeviceState.canRunGestures(appContext)) return@schedulePostGesture
                        val expanded = expandNotificationShade(appContext)
                        DebugLog.info("notification shade clicked by pointer expanded=$expanded")
                    }
                } else {
                    if (!shouldDispatchPostTap(
                            physicalStreamGeneration.get(),
                            finishedPhysicalGen,
                            cancelGeneration.get(),
                            finishedCancelGen,
                        )
                    ) {
                        return@postToMain
                    }
                    val (feedbackX, feedbackY) =
                        when (releaseAction) {
                            is PointerDwellMachine.ReleaseAction.Tap -> releaseAction.x to releaseAction.y
                            is PointerDwellMachine.ReleaseAction.LongPress -> releaseAction.x to releaseAction.y
                            is PointerDwellMachine.ReleaseAction.Drag -> releaseAction.endX to releaseAction.endY
                        }
                    ClickFeedbackOverlay(appContext, feedbackX, feedbackY, tapTouchArea, current.color).show()
                    schedulePostGesture(TAP_AFTER_OVERLAY_DISMISS_MS) {
                        if (!shouldDispatchPostTap(
                                physicalStreamGeneration.get(),
                                finishedPhysicalGen,
                                cancelGeneration.get(),
                                finishedCancelGen,
                            )
                        ) {
                            return@schedulePostGesture
                        }
                        if (!DeviceState.canRunGestures(appContext)) return@schedulePostGesture
                        if (!current.notificationOnly || current.notificationShadeTriggered) {
                            when (releaseAction) {
                                is PointerDwellMachine.ReleaseAction.Tap -> {
                                    injectTap(appContext, releaseAction.x, releaseAction.y, tapTouchArea)
                                    DebugLog.info("tap requested at arrow tip ${releaseAction.x},${releaseAction.y}")
                                }

                                is PointerDwellMachine.ReleaseAction.LongPress -> {
                                    injectLongPress(
                                        appContext,
                                        releaseAction.x,
                                        releaseAction.y,
                                        tapTouchArea,
                                        releaseAction.durationMs,
                                        finishedPhysicalGen,
                                        finishedCancelGen,
                                    )
                                }

                                is PointerDwellMachine.ReleaseAction.Drag -> {
                                    injectDrag(
                                        appContext,
                                        releaseAction.startX,
                                        releaseAction.startY,
                                        releaseAction.endX,
                                        releaseAction.endY,
                                        tapTouchArea,
                                        releaseAction.durationMs,
                                        finishedPhysicalGen,
                                        finishedCancelGen,
                                    )
                                }
                            }
                        } else {
                            DebugLog.info("notification action canceled outside status bar x=$arrowTipX y=$arrowTipY")
                        }
                    }
                }
            }
        } else if (click) {
            HapticEngine.perform(appContext, HapticEngine.HapticCue.CANCEL)
            DebugLog.info("tap canceled length=${lineLength(current)}")
        }
    }

    private fun updateDwell(
        current: Session,
        nowMs: Long,
    ) {
        val insideCancel = shouldCancelClick(current)
        val insideHotspot = isInsideNotificationHotspot(current, current.pointerX, current.pointerY)
        val result =
            current.dwellMachine.update(
                x = current.pointerX,
                y = current.pointerY,
                nowMs = nowMs,
                cancelled = insideCancel,
                insideNotificationHotspot = insideHotspot,
                mode = RuntimeGestureConfig.pointerDwellMode,
                dwellDurationMs =
                    RuntimeGestureConfig.pointerDwellMs
                        .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
                        .toLong(),
            )
        current.dwellResult = result
        if (result.justArmed) {
            current.contextRef.get()?.let { ctx ->
                HapticEngine.perform(ctx, HapticEngine.HapticCue.ACTION_CONFIRM)
            }
        } else if (result.justStartedDrag) {
            current.contextRef.get()?.let { ctx ->
                HapticEngine.perform(ctx, HapticEngine.HapticCue.THRESHOLD_TICK)
            }
        }
        if (result.needsTick) {
            startDwellTickerIfNeeded(current)
        } else {
            stopDwellTicker(current)
        }
    }

    private fun startDwellTickerIfNeeded(current: Session) {
        if (current.dwellTickRunnable != null) return
        val runnable =
            object : Runnable {
                override fun run() {
                    if (session !== current) {
                        current.dwellTickRunnable = null
                        return
                    }
                    updateDwell(current, SystemClock.uptimeMillis())
                    current.overlay.moveTo(
                        current.anchorX,
                        current.anchorY,
                        current.controlRadius,
                        current.controlAlpha,
                        current.arrowSize,
                        current.lineWidth,
                        current.trackerBallSize,
                        current.touchArea,
                        current.color,
                        current.pointerX,
                        current.pointerY,
                        current.controlStyle,
                        current.notificationPreviewProgress,
                        current.dwellResult,
                    )
                    if (current.dwellResult.needsTick && session === current) {
                        ensureMainHandler().postDelayed(this, PointerDwellMachine.TICK_INTERVAL_MS)
                    } else {
                        current.dwellTickRunnable = null
                    }
                }
            }
        current.dwellTickRunnable = runnable
        ensureMainHandler().postDelayed(runnable, PointerDwellMachine.TICK_INTERVAL_MS)
    }

    private fun stopDwellTicker(current: Session) {
        val runnable = current.dwellTickRunnable ?: return
        current.dwellTickRunnable = null
        mainHandler?.removeCallbacks(runnable)
    }

    private fun dismissWithAnimation(
        current: Session,
        confirmed: Boolean = false,
    ) {
        current.overlay.startDismissAnimation(confirmed)
    }

    private fun scheduleTimeout(current: Session) {
        val runnable =
            Runnable {
                val active =
                    synchronized(sessionLock) {
                        if (session !== current) {
                            false
                        } else {
                            session = null
                            true
                        }
                    }
                if (!active) return@Runnable
                stopDwellTicker(current)
                current.dwellMachine.reset()
                cancelNotificationShadeHold(current)
                dismissWithAnimation(current, confirmed = false)
                DebugLog.info("pointer auto canceled by timeout")
            }
        current.timeoutRunnable = runnable
        postToMain {
            mainHandler?.postDelayed(
                runnable,
                RuntimeGestureConfig.pointerTimeoutMs.coerceIn(2_000, 10_000).toLong(),
            )
        }
    }

    private fun cancelTimeout(current: Session) {
        current.timeoutRunnable?.let { runnable ->
            mainHandler?.removeCallbacks(runnable)
        }
        current.timeoutRunnable = null
    }

    private fun updateNotificationShadeHold(current: Session) {
        updateNotificationPreview(current)

        if (RuntimeGestureConfig.notificationShadeMode != GestureConfig.NOTIFICATION_SHADE_TOUCH) return
        if (current.notificationShadeTriggered) return
        if (!isInsideNotificationHotspot(current, current.pointerX, current.pointerY)) return

        current.notificationShadeTriggered = true
        cancelNotificationShadeHold(current)
        postToMain {
            if (session !== current) return@postToMain
            val ctx = current.contextRef.get() ?: return@postToMain
            val expanded = expandNotificationShade(ctx)
            DebugLog.info("notification shade touched by pointer expanded=$expanded")
        }
    }

    private fun cancelNotificationShadeHold(current: Session) {
        val runnable = current.notificationShadeRunnable ?: return
        mainHandler?.removeCallbacks(runnable)
        current.notificationShadeRunnable = null
        DebugLog.info("notification shade hold canceled")
    }

    private fun isInsideNotificationHotspot(
        current: Session,
        x: Float,
        y: Float,
    ): Boolean {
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
        val left = current.width * startPercent
        val right = current.width * endPercent
        val top = current.notificationHotspotTop
        val bottom = top + current.notificationHotspotHeight
        return y >= top &&
            y <= bottom &&
            x >= left &&
            x <= right
    }

    private fun notificationHotspotProgress(
        current: Session,
        x: Float,
        y: Float,
    ): Float {
        if (isInsideNotificationHotspot(current, x, y)) return 1f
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
        val padPx =
            current.contextRef.get()?.resources?.displayMetrics?.density?.let { it * 24f } ?: 48f
        val left = current.width * startPercent - padPx
        val right = current.width * endPercent + padPx
        val approachBottom = current.notificationHotspotTop + current.notificationHotspotHeight * 2.2f
        return if (y <= approachBottom && x in left..right) 0.30f else 0f
    }

    private fun updateNotificationPreview(current: Session) {
        val insideHotspot = isInsideNotificationHotspot(current, current.pointerX, current.pointerY)
        if (insideHotspot && !current.wasInsideHotspot) {
            current.contextRef.get()?.let { ctx ->
                HapticEngine.perform(ctx, HapticEngine.HapticCue.HOTSPOT_ENTER)
            }
        }
        current.wasInsideHotspot = insideHotspot

        val progress = notificationHotspotProgress(current, current.pointerX, current.pointerY)
        if (progress == current.notificationPreviewProgress) return

        current.notificationPreviewProgress = progress
        current.overlay.moveTo(
            current.anchorX,
            current.anchorY,
            current.controlRadius,
            current.controlAlpha,
            current.arrowSize,
            current.lineWidth,
            current.trackerBallSize,
            current.touchArea,
            current.color,
            current.pointerX,
            current.pointerY,
            current.controlStyle,
            current.notificationPreviewProgress,
            current.dwellResult,
        )
    }

    private fun notificationPreviewProgress(current: Session): Float {
        return if (isInsideNotificationHotspot(current, current.pointerX, current.pointerY)) 1f else 0f
    }

    private fun expandNotificationShade(context: Context): Boolean {
        return try {
            val statusBarManager = context.getSystemService("statusbar") ?: return false
            val targetClass = statusBarManager.javaClass
            val cached = cachedStatusBarExpandMethod
            val method =
                if (cached != null && cached.first === targetClass) {
                    cached.second
                } else {
                    resolveStatusBarExpandMethod(targetClass)?.also { resolved ->
                        resolved.isAccessible = true
                        cachedStatusBarExpandMethod = targetClass to resolved
                    }
                } ?: return false

            method.invoke(statusBarManager)
            true
        } catch (t: Throwable) {
            DebugLog.info("notification shade expand failed: ${t.message}")
            false
        }
    }

    private fun resolveStatusBarExpandMethod(targetClass: Class<*>): Method? {
        for (name in STATUS_BAR_EXPAND_METHODS) {
            val found =
                runCatching {
                    targetClass.methods.firstOrNull {
                        it.name == name && it.parameterTypes.isEmpty()
                    } ?: targetClass.getDeclaredMethod(name)
                }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun notificationHotspotHeight(
        context: Context,
        screenHeight: Float,
    ): Float {
        return (
            RuntimeGestureConfig.notificationTopEdgeDp
                .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP) *
                context.resources.displayMetrics.density
        )
    }

    private fun shouldCancelClick(current: Session): Boolean {
        return lineLength(current) <= current.controlRadius
    }

    private fun lineLength(current: Session): Float {
        val dx = current.pointerX - current.anchorX
        val dy = current.pointerY - current.anchorY
        return sqrt(dx * dx + dy * dy)
    }

    private fun injectTap(
        context: Context,
        x: Float,
        y: Float,
        touchArea: Float,
    ) {
        val downTime = SystemClock.uptimeMillis()
        val moveTime = downTime + TAP_MOVE_DELAY_MS
        val upTime = downTime + TAP_DURATION_MS
        val downEvent = createTapEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, touchArea)
        val moveEvent = createTapEvent(downTime, moveTime, MotionEvent.ACTION_MOVE, x, y, touchArea)
        val upEvent = createTapEvent(downTime, upTime, MotionEvent.ACTION_UP, x, y, touchArea)

        try {
            InputInjectionGuard.registerTap(downTime)
            InputInjectionGuard.runIgnoring {
                val downInjected = injectInputEvent(context, downEvent)
                val moveInjected = injectInputEvent(context, moveEvent)
                val upInjected = injectInputEvent(context, upEvent)
                DebugLog.info("tap injected down=$downInjected move=$moveInjected up=$upInjected x=$x y=$y")
            }
        } catch (t: Throwable) {
            XposedBridge.log("EdgeGesture: injectTap failed: ${t.message}")
        } finally {
            downEvent.recycle()
            moveEvent.recycle()
            upEvent.recycle()
        }
    }

    private fun injectLongPress(
        context: Context,
        x: Float,
        y: Float,
        touchArea: Float,
        durationMs: Long,
        finishedPhysicalGen: Long,
        finishedCancelGen: Long,
    ) {
        val downTime = SystemClock.uptimeMillis()
        val stroke = ActiveSyntheticStroke(WeakReference(context), downTime, touchArea, x, y)
        synchronized(pendingRunnablesLock) {
            activeSyntheticStroke = stroke
        }
        InputInjectionGuard.registerTap(downTime)
        val downOk = injectSingleTouchEvent(context, downTime, downTime, MotionEvent.ACTION_DOWN, x, y, touchArea)
        if (!downOk) {
            synchronized(pendingRunnablesLock) {
                if (activeSyntheticStroke === stroke) activeSyntheticStroke = null
            }
            DebugLog.info("long press ACTION_DOWN failed x=$x y=$y")
            return
        }

        val safeDuration = durationMs.coerceAtLeast(LONG_PRESS_HEARTBEAT_MS)
        var heartbeatMs = LONG_PRESS_HEARTBEAT_MS
        while (heartbeatMs < safeDuration) {
            schedulePostGesture(heartbeatMs) {
                if (!isStrokeValid(context, stroke, finishedPhysicalGen, finishedCancelGen)) {
                    abortActiveStroke(stroke)
                    return@schedulePostGesture
                }
                injectSingleTouchEvent(
                    context = context,
                    downTime = downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_MOVE,
                    x = x,
                    y = y,
                    touchArea = touchArea,
                )
            }
            heartbeatMs += LONG_PRESS_HEARTBEAT_MS
        }

        schedulePostGesture(safeDuration) {
            if (!isStrokeValid(context, stroke, finishedPhysicalGen, finishedCancelGen)) {
                abortActiveStroke(stroke)
                return@schedulePostGesture
            }
            val shouldFinish =
                synchronized(pendingRunnablesLock) {
                    if (activeSyntheticStroke === stroke) {
                        activeSyntheticStroke = null
                        true
                    } else {
                        false
                    }
                }
            if (shouldFinish) {
                injectSingleTouchEvent(
                    context = context,
                    downTime = downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_UP,
                    x = x,
                    y = y,
                    touchArea = touchArea,
                )
                DebugLog.info("long press injected x=$x y=$y duration=$safeDuration")
            }
        }
    }

    private fun injectDrag(
        context: Context,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        touchArea: Float,
        durationMs: Long,
        finishedPhysicalGen: Long,
        finishedCancelGen: Long,
    ) {
        val downTime = SystemClock.uptimeMillis()
        val stroke = ActiveSyntheticStroke(WeakReference(context), downTime, touchArea, startX, startY)
        synchronized(pendingRunnablesLock) {
            activeSyntheticStroke = stroke
        }
        InputInjectionGuard.registerTap(downTime)
        val downOk = injectSingleTouchEvent(context, downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, touchArea)
        if (!downOk) {
            synchronized(pendingRunnablesLock) {
                if (activeSyntheticStroke === stroke) activeSyntheticStroke = null
            }
            DebugLog.info("drag ACTION_DOWN failed ($startX,$startY)->($endX,$endY)")
            return
        }

        val safeDuration = durationMs.coerceAtLeast(DRAG_MOVE_STEPS * 4L)
        for (i in 1..DRAG_MOVE_STEPS) {
            val fraction = i.toFloat() / (DRAG_MOVE_STEPS + 1).toFloat()
            val eased = fraction * fraction * (3f - 2f * fraction)
            val stepX = startX + (endX - startX) * eased
            val stepY = startY + (endY - startY) * eased
            val stepDelay = (safeDuration * i / (DRAG_MOVE_STEPS + 1)).coerceAtLeast(1L)
            schedulePostGesture(stepDelay) {
                if (!isStrokeValid(context, stroke, finishedPhysicalGen, finishedCancelGen)) {
                    abortActiveStroke(stroke)
                    return@schedulePostGesture
                }
                stroke.lastX = stepX
                stroke.lastY = stepY
                injectSingleTouchEvent(
                    context = context,
                    downTime = downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_MOVE,
                    x = stepX,
                    y = stepY,
                    touchArea = touchArea,
                )
            }
        }

        schedulePostGesture(safeDuration) {
            if (!isStrokeValid(context, stroke, finishedPhysicalGen, finishedCancelGen)) {
                abortActiveStroke(stroke)
                return@schedulePostGesture
            }
            val shouldFinish =
                synchronized(pendingRunnablesLock) {
                    if (activeSyntheticStroke === stroke) {
                        activeSyntheticStroke = null
                        true
                    } else {
                        false
                    }
                }
            if (shouldFinish) {
                injectSingleTouchEvent(
                    context = context,
                    downTime = downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_UP,
                    x = endX,
                    y = endY,
                    touchArea = touchArea,
                )
                DebugLog.info("drag injected ($startX,$startY)->($endX,$endY) duration=$safeDuration")
            }
        }
    }

    private fun isStrokeValid(
        context: Context,
        stroke: ActiveSyntheticStroke,
        finishedPhysicalGen: Long,
        finishedCancelGen: Long,
    ): Boolean {
        val currentStroke = synchronized(pendingRunnablesLock) { activeSyntheticStroke }
        return currentStroke === stroke &&
            shouldDispatchPostTap(
                physicalStreamGeneration.get(),
                finishedPhysicalGen,
                cancelGeneration.get(),
                finishedCancelGen,
            ) &&
            DeviceState.canRunGestures(context)
    }

    private fun abortActiveStroke(stroke: ActiveSyntheticStroke) {
        val toRemove: List<Runnable>
        val shouldCancel: Boolean
        synchronized(pendingRunnablesLock) {
            toRemove = pendingPostGestureRunnables.toList()
            pendingPostGestureRunnables.clear()
            shouldCancel = activeSyntheticStroke === stroke
            if (shouldCancel) {
                activeSyntheticStroke = null
            }
        }
        val handler = mainHandler
        toRemove.forEach { runnable ->
            handler?.removeCallbacks(runnable)
        }
        if (shouldCancel) {
            stroke.contextRef.get()?.let { ctx ->
                injectCancelStroke(ctx, stroke)
            }
        }
    }

    private fun injectCancelStroke(
        context: Context,
        stroke: ActiveSyntheticStroke,
    ) {
        injectSingleTouchEvent(
            context = context,
            downTime = stroke.downTime,
            eventTime = SystemClock.uptimeMillis(),
            action = MotionEvent.ACTION_CANCEL,
            x = stroke.lastX,
            y = stroke.lastY,
            touchArea = stroke.touchArea,
        )
        DebugLog.info("synthetic pointer stroke aborted with ACTION_CANCEL")
    }

    private fun injectSingleTouchEvent(
        context: Context,
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        touchArea: Float,
    ): Boolean {
        val event = createTapEvent(downTime, eventTime, action, x, y, touchArea)
        return try {
            InputInjectionGuard.runIgnoring {
                injectInputEvent(context, event)
            }
        } catch (t: Throwable) {
            XposedBridge.log("EdgeGesture: injectSingleTouchEvent($action) failed: ${t.message}")
            false
        } finally {
            event.recycle()
        }
    }

    private fun createTapEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        touchArea: Float,
    ): MotionEvent {
        val pointerProperties =
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        val pointerCoords =
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = if (action == MotionEvent.ACTION_UP) 0f else 0.7f
                size = (touchArea / 100f).coerceIn(0.01f, 1f)
                touchMajor = touchArea
                touchMinor = touchArea
                toolMajor = touchArea
                toolMinor = touchArea
            }

        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            arrayOf(pointerProperties),
            arrayOf(pointerCoords),
            0,
            0,
            1f,
            1f,
            InputInjectionGuard.INJECTED_DEVICE_ID,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0,
        ).also { event ->
            event.setLocation(x, y)
            runCatching {
                val method =
                    cachedSetDisplayIdMethod ?: event.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType)
                        .also { cachedSetDisplayIdMethod = it }
                method.invoke(event, 0)
            }
        }
    }

    private fun injectInputEvent(
        context: Context,
        event: InputEvent,
    ): Boolean {
        injectWithInputManager(context, event)?.let { return it }
        injectWithInputManagerGlobal(event)?.let { return it }
        return false
    }

    private fun injectWithInputManager(
        context: Context,
        event: InputEvent,
    ): Boolean? {
        return try {
            val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
            val injectMethod =
                cachedImInjectMethod ?: inputManager.javaClass.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                ).also { cachedImInjectMethod = it }
            (injectMethod.invoke(inputManager, event, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean)
                ?: true
        } catch (t: Throwable) {
            DebugLog.info("tap InputManager inject failed: ${t.message}")
            null
        }
    }

    private fun injectWithInputManagerGlobal(event: InputEvent): Boolean? {
        return try {
            val (instance, injectMethod) =
                cachedImgInject ?: run {
                    val globalClass = Class.forName("android.hardware.input.InputManagerGlobal")
                    val inst = globalClass.getMethod("getInstance").invoke(null) ?: return null
                    val method =
                        globalClass.getMethod(
                            "injectInputEvent",
                            InputEvent::class.java,
                            Int::class.javaPrimitiveType,
                        )
                    (inst to method).also { cachedImgInject = it }
                }
            (injectMethod.invoke(instance, event, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean)
                ?: true
        } catch (t: Throwable) {
            DebugLog.info("tap InputManagerGlobal inject failed: ${t.message}")
            null
        }
    }

    private fun screenBounds(context: Context): Pair<Float, Float> {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = VersionCompat.getScreenBounds(windowManager)
        return bounds.width().toFloat() to bounds.height().toFloat()
    }

    private fun dp(
        context: Context,
        value: Float,
    ): Float {
        return value * context.resources.displayMetrics.density
    }

    private fun postToMain(block: () -> Unit) {
        val handler =
            mainHandler ?: synchronized(mainHandlerLock) {
                mainHandler ?: Handler(Looper.getMainLooper()).also { mainHandler = it }
            }
        if (Looper.myLooper() == handler.looper) {
            block()
        } else {
            handler.post(block)
        }
    }

    private class PointerOverlay(private val context: Context) {
        private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private var shown = false

        @Volatile private var pendingAnchorX = 0f

        @Volatile private var pendingAnchorY = 0f

        @Volatile private var pendingRadius = 0f

        @Volatile private var pendingControlAlpha = 0

        @Volatile private var pendingArrowSize = 0f

        @Volatile private var pendingLineWidth = 0f

        @Volatile private var pendingTrackerBallSize = 0f

        @Volatile private var pendingTouchArea = 0f

        @Volatile private var pendingColor = 0

        @Volatile private var pendingX = 0f

        @Volatile private var pendingY = 0f

        @Volatile private var pendingStyle = GestureConfig.POINTER_STYLE_LINE_ARROW

        @Volatile private var pendingNotificationPreviewProgress = 0f

        @Volatile private var pendingDwellState: PointerDwellMachine.State = PointerDwellMachine.State.Tap

        @Volatile private var pendingDwellProgress = 0f

        @Volatile private var pendingDragStartX = 0f

        @Volatile private var pendingDragStartY = 0f
        private val pendingUpdatePosted = AtomicBoolean(false)
        private var appearAnimator: ValueAnimator? = null
        private var dismissAnimator: ValueAnimator? = null
        private var dismissAnimating = false

        private val screenBounds =
            run {
                val bounds = VersionCompat.getScreenBounds(windowManager)
                bounds.width() to bounds.height()
            }
        private val view =
            PointerView(context, screenBounds.first, screenBounds.second).apply {
                onDetached = {
                    cancelAnimators()
                    shown = false
                }
            }

        private val params =
            WindowManager.LayoutParams(
                screenBounds.first,
                screenBounds.second,
                2027,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                VersionCompat.applyCutoutModeAlways(this)
            }

        fun show(
            anchorX: Float,
            anchorY: Float,
            radius: Float,
            controlAlpha: Int,
            arrowSize: Float,
            lineWidth: Float,
            trackerBallSize: Float,
            touchArea: Float,
            color: Int,
            x: Float,
            y: Float,
            style: String,
            notificationPreviewProgress: Float,
            dwellResult: PointerDwellMachine.StepResult = PointerDwellMachine.StepResult(PointerDwellMachine.State.Tap, 0f),
            onShowFailed: (() -> Unit)? = null,
        ) {
            postToMain {
                try {
                    params.x = 0
                    params.y = 0
                    windowManager.addView(view, params)
                    shown = true
                    view.update(
                        anchorX,
                        anchorY,
                        radius,
                        controlAlpha,
                        arrowSize,
                        lineWidth,
                        trackerBallSize,
                        touchArea,
                        color,
                        x,
                        y,
                        style,
                        notificationPreviewProgress,
                        dwellResult.state,
                        dwellResult.chargeProgress,
                        dwellResult.dragStartX,
                        dwellResult.dragStartY,
                    )
                    DebugLog.info("overlay added")
                } catch (t: Throwable) {
                    shown = false
                    XposedBridge.log("EdgeGesture: show overlay failed: ${t.message}")
                    onShowFailed?.invoke()
                }
            }
        }

        fun moveTo(
            anchorX: Float,
            anchorY: Float,
            radius: Float,
            controlAlpha: Int,
            arrowSize: Float,
            lineWidth: Float,
            trackerBallSize: Float,
            touchArea: Float,
            color: Int,
            x: Float,
            y: Float,
            style: String,
            notificationPreviewProgress: Float,
            dwellResult: PointerDwellMachine.StepResult = PointerDwellMachine.StepResult(PointerDwellMachine.State.Tap, 0f),
        ) {
            pendingAnchorX = anchorX
            pendingAnchorY = anchorY
            pendingRadius = radius
            pendingControlAlpha = controlAlpha
            pendingArrowSize = arrowSize
            pendingLineWidth = lineWidth
            pendingTrackerBallSize = trackerBallSize
            pendingTouchArea = touchArea
            pendingColor = color
            pendingX = x
            pendingY = y
            pendingStyle = style
            pendingNotificationPreviewProgress = notificationPreviewProgress
            pendingDwellState = dwellResult.state
            pendingDwellProgress = dwellResult.chargeProgress
            pendingDragStartX = dwellResult.dragStartX
            pendingDragStartY = dwellResult.dragStartY
            runOnMainForFrame { applyPendingUpdate() }
        }

        private fun runOnMainForFrame(action: () -> Unit) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                action()
                return
            }

            if (!pendingUpdatePosted.compareAndSet(false, true)) return
            postToMain {
                pendingUpdatePosted.set(false)
                action()
            }
        }

        private fun applyPendingUpdate() {
            if (!shown) return

            try {
                view.update(
                    pendingAnchorX,
                    pendingAnchorY,
                    pendingRadius,
                    pendingControlAlpha,
                    pendingArrowSize,
                    pendingLineWidth,
                    pendingTrackerBallSize,
                    pendingTouchArea,
                    pendingColor,
                    pendingX,
                    pendingY,
                    pendingStyle,
                    pendingNotificationPreviewProgress,
                    pendingDwellState,
                    pendingDwellProgress,
                    pendingDragStartX,
                    pendingDragStartY,
                )
            } catch (t: Throwable) {
                DebugLog.info("move overlay failed: ${t.message}")
            }
        }

        fun startAppearAnimation() {
            postToMain {
                if (!shown) return@postToMain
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
        }

        fun startDismissAnimation(confirmed: Boolean) {
            postToMain {
                if (!shown) {
                    dismiss()
                    return@postToMain
                }
                if (dismissAnimating) {
                    return@postToMain
                }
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
                                        dismiss()
                                    }
                                }
                            },
                        )
                        start()
                    }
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

        fun dismiss() {
            postToMain {
                cancelAnimators()
                view.cancelNotificationPreviewAnimator()
                if (!shown) return@postToMain
                shown = false
                try {
                    windowManager.removeView(view)
                } catch (_: Throwable) {
                }
            }
        }

        private fun dp(value: Float): Float {
            return value * context.resources.displayMetrics.density
        }

        private class PointerView(
            context: Context,
            private val screenWidth: Int,
            private val screenHeight: Int,
        ) : View(context) {
            private var anchorX = 0f
            private var anchorY = 0f
            private var controlRadius = 0f
            private var controlAlpha = 0
            private var arrowSize = 0f
            private var trackerBallSize = 0f
            private var touchArea = 0f
            private var pointerX = 0f
            private var pointerY = 0f
            private var style = GestureConfig.POINTER_STYLE_LINE_ARROW
            private var notificationPreviewProgress = 0f
            private var dwellState: PointerDwellMachine.State = PointerDwellMachine.State.Tap
            private var dwellProgress = 0f
            private var dragStartX = 0f
            private var dragStartY = 0f
            private var displayedNotificationProgress = 0f
            private var notificationPreviewAnimator: ValueAnimator? = null
            private var notificationPreviewReady = false
            private var cachedMistShader: Shader? = null
            private var cachedMistLeft = -1f
            private var cachedMistRight = -1f
            private var cachedMistBottom = -1f
            private var cachedMistColor = 0
            private var visualStartX = 0f
            private var visualStartY = 0f
            private var hasDirtyBounds = false
            private var dirtyLeft = 0
            private var dirtyTop = 0
            private var dirtyRight = 0
            private var dirtyBottom = 0
            private var newDirtyLeft = 0
            private var newDirtyTop = 0
            private var newDirtyRight = 0
            private var newDirtyBottom = 0
            private val clipBounds = Rect()
            var animProgress: Float = 1f
            var animMode: AnimMode = AnimMode.APPEAR

            private val linePaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(0, 220, 80)
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
            private val controlPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(85, 0, 220, 80)
                    style = Paint.Style.STROKE
                    strokeWidth = dp(1.5f)
                }
            private val cursorPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(0, 220, 80)
                    style = Paint.Style.FILL
                }
            private val cursorStrokePaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = dp(2f)
                }
            private val notificationAreaPaint =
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
                DashPathEffect(floatArrayOf(dp(7f), dp(5f)), 0f)
            }
            private val notificationAreaRect = RectF()

            fun cancelNotificationPreviewAnimator() {
                val prev = notificationPreviewAnimator
                notificationPreviewAnimator = null
                prev?.cancel()
            }

            override fun onDetachedFromWindow() {
                cancelNotificationPreviewAnimator()
                onDetached?.invoke()
                super.onDetachedFromWindow()
            }

            var onDetached: (() -> Unit)? = null

            fun update(
                anchorX: Float,
                anchorY: Float,
                radius: Float,
                controlAlpha: Int,
                arrowSize: Float,
                lineWidth: Float,
                trackerBallSize: Float,
                touchArea: Float,
                color: Int,
                pointerX: Float,
                pointerY: Float,
                style: String,
                notificationPreviewProgress: Float,
                dwellState: PointerDwellMachine.State,
                dwellProgress: Float,
                dragStartX: Float,
                dragStartY: Float,
            ) {
                val newControlAlpha = controlAlpha.coerceIn(0, 255)
                val newNotificationPreviewProgress = notificationPreviewProgress.coerceIn(0f, 1f)
                val newDwellProgress = dwellProgress.coerceIn(0f, 1f)
                val pointerMoveX = pointerX - this.pointerX
                val pointerMoveY = pointerY - this.pointerY
                val anchorMoveX = anchorX - this.anchorX
                val anchorMoveY = anchorY - this.anchorY
                val movementEpsilon = dp(0.45f).coerceAtLeast(1f)
                val movementEpsilonSquared = movementEpsilon * movementEpsilon
                val oldLeft = dirtyLeft
                val oldTop = dirtyTop
                val oldRight = dirtyRight
                val oldBottom = dirtyBottom
                val hadOldBounds = hasDirtyBounds
                val alphaChanged = hadOldBounds && this.controlAlpha != newControlAlpha
                val dwellChanged =
                    this.dwellState != dwellState ||
                        this.dwellProgress != newDwellProgress ||
                        this.dragStartX != dragStartX ||
                        this.dragStartY != dragStartY
                val controlChanged =
                    !hadOldBounds ||
                        this.anchorX != anchorX ||
                        this.anchorY != anchorY ||
                        this.controlRadius != radius ||
                        this.controlAlpha != newControlAlpha ||
                        this.arrowSize != arrowSize ||
                        this.trackerBallSize != trackerBallSize ||
                        this.style != style ||
                        this.notificationPreviewProgress != newNotificationPreviewProgress ||
                        dwellChanged ||
                        linePaint.strokeWidth != lineWidth ||
                        linePaint.color != color

                if (hadOldBounds &&
                    !controlChanged &&
                    pointerMoveX * pointerMoveX + pointerMoveY * pointerMoveY < movementEpsilonSquared &&
                    anchorMoveX * anchorMoveX + anchorMoveY * anchorMoveY < movementEpsilonSquared
                ) {
                    return
                }

                this.anchorX = anchorX
                this.anchorY = anchorY
                this.controlRadius = radius
                this.controlAlpha = newControlAlpha
                this.arrowSize = arrowSize
                this.trackerBallSize = trackerBallSize
                this.touchArea = touchArea
                this.style = style
                this.dwellState = dwellState
                this.dwellProgress = newDwellProgress
                this.dragStartX = dragStartX
                this.dragStartY = dragStartY
                val previousTarget = this.notificationPreviewProgress
                this.notificationPreviewProgress = newNotificationPreviewProgress
                this.notificationPreviewReady = newNotificationPreviewProgress >= NOTIFICATION_READY_PROGRESS
                if (previousTarget != newNotificationPreviewProgress) {
                    animateNotificationPreviewTo(newNotificationPreviewProgress)
                }
                linePaint.strokeWidth = lineWidth
                linePaint.color = color
                cursorPaint.color = color
                controlPaint.color =
                    Color.argb(
                        this.controlAlpha,
                        Color.red(color),
                        Color.green(color),
                        Color.blue(color),
                    )
                this.pointerX = pointerX
                this.pointerY = pointerY
                updateVisualStart(anchorX, anchorY)
                computeDirtyBounds(anchorX, anchorY, pointerX, pointerY, radius, arrowSize, lineWidth, style, controlChanged)
                dirtyLeft = newDirtyLeft
                dirtyTop = newDirtyTop
                dirtyRight = newDirtyRight
                dirtyBottom = newDirtyBottom
                hasDirtyBounds = true

                if (alphaChanged) {
                    invalidate()
                } else if (!hadOldBounds) {
                    invalidateDirty(newDirtyLeft, newDirtyTop, newDirtyRight, newDirtyBottom)
                } else {
                    invalidateDirty(
                        minOf(oldLeft, newDirtyLeft),
                        minOf(oldTop, newDirtyTop),
                        maxOf(oldRight, newDirtyRight),
                        maxOf(oldBottom, newDirtyBottom),
                    )
                }
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)

                val p = animProgress.coerceIn(0f, 1f)
                if (p <= 0f) return

                drawNotificationPreview(canvas, p)

                val alphaFactor =
                    if (animMode == AnimMode.APPEAR) {
                        (p / 0.45f).coerceIn(0f, 1f)
                    } else {
                        p
                    }

                val savedLineAlpha = linePaint.alpha
                val savedLineWidth = linePaint.strokeWidth
                val savedControlAlpha = controlPaint.alpha
                val savedCursorAlpha = cursorPaint.alpha
                val savedCursorStrokeAlpha = cursorStrokePaint.alpha

                linePaint.alpha = (savedLineAlpha * alphaFactor).toInt()
                controlPaint.alpha = (savedControlAlpha * alphaFactor).toInt()
                cursorPaint.alpha = (savedCursorAlpha * alphaFactor).toInt()
                cursorStrokePaint.alpha = (savedCursorStrokeAlpha * alphaFactor).toInt()

                when (animMode) {
                    AnimMode.APPEAR -> {
                        if (style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                            val trackerScale = 0.82f + 0.18f * p
                            val cursorScale = 0.55f + 0.45f * p
                            drawTracker(canvas, radiusScale = trackerScale)
                            drawSettleHalo(canvas, pointerX, pointerY, p, alphaFactor)
                            drawCursor(canvas, pointerX, pointerY, radiusScale = cursorScale)
                        } else {
                            if (controlAlpha > 0 && circleIntersectsClip(canvas, anchorX, anchorY, controlRadius)) {
                                canvas.drawCircle(anchorX, anchorY, controlRadius * (0.82f + 0.18f * p), controlPaint)
                            }
                            val tipX = visualStartX + (pointerX - visualStartX) * p
                            val tipY = visualStartY + (pointerY - visualStartY) * p
                            drawArrowLine(canvas, visualStartX, visualStartY, tipX, tipY, wingScale = 0.65f + 0.35f * p)
                        }
                        drawDwellOverlay(canvas, pointerX, pointerY, alphaFactor)
                    }

                    AnimMode.CONFIRM_DISMISS -> {
                        val t = 1f - p
                        if (style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                            val ringScale = 1f + 0.08f * t
                            val cursorScale = 1f + 0.12f * t
                            drawTracker(canvas, radiusScale = ringScale, drawBall = true)
                            drawCursor(canvas, pointerX, pointerY, radiusScale = cursorScale)
                        } else {
                            if (controlAlpha > 0 && circleIntersectsClip(canvas, anchorX, anchorY, controlRadius * 1.1f)) {
                                canvas.drawCircle(anchorX, anchorY, controlRadius * (1f + 0.08f * t), controlPaint)
                            }
                            linePaint.strokeWidth = savedLineWidth * (1f - 0.45f * t)
                            drawArrowLine(canvas, visualStartX, visualStartY, pointerX, pointerY)
                        }
                    }

                    AnimMode.CANCEL_DISMISS -> {
                        if (style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                            val retractScale = 0.65f + 0.35f * p
                            drawTracker(canvas, radiusScale = retractScale)
                            drawCursor(canvas, pointerX, pointerY, radiusScale = retractScale)
                        } else {
                            if (controlAlpha > 0 && circleIntersectsClip(canvas, anchorX, anchorY, controlRadius)) {
                                canvas.drawCircle(anchorX, anchorY, controlRadius * (0.72f + 0.28f * p), controlPaint)
                            }
                            val tipX = visualStartX + (pointerX - visualStartX) * p
                            val tipY = visualStartY + (pointerY - visualStartY) * p
                            drawArrowLine(canvas, visualStartX, visualStartY, tipX, tipY)
                        }
                    }
                }

                linePaint.alpha = savedLineAlpha
                linePaint.strokeWidth = savedLineWidth
                controlPaint.alpha = savedControlAlpha
                cursorPaint.alpha = savedCursorAlpha
                cursorStrokePaint.alpha = savedCursorStrokeAlpha
            }

            private fun drawDwellOverlay(
                canvas: Canvas,
                cx: Float,
                cy: Float,
                alphaFactor: Float,
            ) {
                val baseColor = linePaint.color
                val r = Color.red(baseColor)
                val g = Color.green(baseColor)
                val b = Color.blue(baseColor)
                val arcRadius = touchArea * 0.85f + dp(10f)
                val strokePx = dp(2.5f)

                when (dwellState) {
                    is PointerDwellMachine.State.Charging -> {
                        val progress = dwellProgress.coerceIn(0f, 1f)
                        if (progress <= PointerDwellMachine.MIN_VISIBLE_CHARGE_PROGRESS) return
                        dwellArcRect.set(cx - arcRadius, cy - arcRadius, cx + arcRadius, cy + arcRadius)
                        dwellArcPaint.strokeWidth = strokePx
                        dwellArcPaint.color = Color.argb((56 * alphaFactor).toInt().coerceIn(0, 56), r, g, b)
                        canvas.drawCircle(cx, cy, arcRadius, dwellArcPaint)
                        dwellArcPaint.color = Color.argb((235 * alphaFactor).toInt().coerceIn(0, 235), r, g, b)
                        canvas.drawArc(dwellArcRect, -90f, 360f * progress, false, dwellArcPaint)
                    }

                    is PointerDwellMachine.State.LongPressArmed -> {
                        dwellArcPaint.strokeWidth = dp(6f)
                        dwellArcPaint.color = Color.argb((85 * alphaFactor).toInt().coerceIn(0, 85), r, g, b)
                        canvas.drawCircle(cx, cy, arcRadius, dwellArcPaint)
                        dwellArcPaint.strokeWidth = strokePx
                        dwellArcPaint.color = Color.argb((255 * alphaFactor).toInt().coerceIn(0, 255), r, g, b)
                        canvas.drawCircle(cx, cy, arcRadius, dwellArcPaint)
                        val savedCursorColor = cursorPaint.color
                        val savedStrokeColor = cursorStrokePaint.color
                        val savedStrokeWidth = cursorStrokePaint.strokeWidth
                        cursorPaint.color = Color.argb((255 * alphaFactor).toInt().coerceIn(0, 255), r, g, b)
                        canvas.drawCircle(cx, cy, dp(3.5f), cursorPaint)
                        cursorStrokePaint.color = Color.argb((235 * alphaFactor).toInt().coerceIn(0, 235), 255, 255, 255)
                        cursorStrokePaint.strokeWidth = dp(1.2f)
                        canvas.drawCircle(cx, cy, dp(3.5f), cursorStrokePaint)
                        cursorPaint.color = savedCursorColor
                        cursorStrokePaint.color = savedStrokeColor
                        cursorStrokePaint.strokeWidth = savedStrokeWidth
                    }

                    is PointerDwellMachine.State.DragArmed -> {
                        val originRadius = max(touchArea * 0.45f, dp(9f))
                        dwellArcPaint.strokeWidth = dp(2f)
                        dwellArcPaint.color = Color.argb((220 * alphaFactor).toInt().coerceIn(0, 220), r, g, b)
                        canvas.drawCircle(dragStartX, dragStartY, originRadius, dwellArcPaint)
                        val savedCursorColor = cursorPaint.color
                        cursorPaint.color = Color.argb((220 * alphaFactor).toInt().coerceIn(0, 220), r, g, b)
                        canvas.drawCircle(dragStartX, dragStartY, dp(3.5f), cursorPaint)
                        cursorPaint.color = savedCursorColor

                        dwellDragPaint.strokeWidth = dp(2.5f)
                        dwellDragPaint.color = Color.argb((225 * alphaFactor).toInt().coerceIn(0, 225), r, g, b)
                        dwellDragPaint.pathEffect = dwellDashEffect
                        canvas.drawLine(dragStartX, dragStartY, cx, cy, dwellDragPaint)
                        dwellDragPaint.pathEffect = null

                        val dx = cx - dragStartX
                        val dy = cy - dragStartY
                        val length = sqrt(dx * dx + dy * dy)
                        if (length >= dp(12f)) {
                            val ux = dx / length
                            val uy = dy / length
                            val tipSize = max(arrowSize * 0.85f, dp(7f))
                            val wing = tipSize * 0.62f
                            val baseX = cx - ux * tipSize
                            val baseY = cy - uy * tipSize
                            canvas.drawLine(cx, cy, baseX + (-uy) * wing, baseY + ux * wing, dwellDragPaint)
                            canvas.drawLine(cx, cy, baseX - (-uy) * wing, baseY - ux * wing, dwellDragPaint)
                        }
                    }

                    PointerDwellMachine.State.Tap -> Unit
                }
            }

            private fun animateNotificationPreviewTo(target: Float) {
                notificationPreviewAnimator?.cancel()
                val increasing = target > displayedNotificationProgress
                val start = displayedNotificationProgress
                if (start == target) return
                notificationPreviewAnimator =
                    ValueAnimator.ofFloat(start, target).apply {
                        duration = if (increasing) 150L else 120L
                        interpolator = if (increasing) EMPHASIZED_DECELERATE else STANDARD_ACCELERATE
                        addUpdateListener { anim ->
                            displayedNotificationProgress = anim.animatedValue as Float
                            val previewHeight =
                                (
                                    RuntimeGestureConfig.notificationTopEdgeDp
                                        .coerceIn(
                                            GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP,
                                            GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP,
                                        ) * resources.displayMetrics.density
                                ).toInt().coerceAtLeast(1)
                            postInvalidateOnAnimation(0, 0, drawingWidth(), previewHeight + dp(8f).toInt())
                        }
                        addListener(
                            object : AnimatorListenerAdapter() {
                                override fun onAnimationEnd(animation: Animator) {
                                    notificationPreviewAnimator = null
                                }
                            },
                        )
                        start()
                    }
            }

            private fun drawSettleHalo(
                canvas: Canvas,
                cx: Float,
                cy: Float,
                p: Float,
                alphaFactor: Float,
            ) {
                val baseRadius = max(touchArea / 2f, dp(9f))
                val haloRadius = baseRadius * (1.6f - 0.6f * p)
                val haloAlpha = ((1f - p) * 140f * alphaFactor).toInt().coerceIn(0, 140)
                if (haloAlpha <= 0 || !circleIntersectsClip(canvas, cx, cy, haloRadius + dp(2f))) return
                val savedColor = cursorStrokePaint.color
                val savedWidth = cursorStrokePaint.strokeWidth
                cursorStrokePaint.color =
                    Color.argb(
                        haloAlpha,
                        Color.red(linePaint.color),
                        Color.green(linePaint.color),
                        Color.blue(linePaint.color),
                    )
                cursorStrokePaint.strokeWidth = dp(2f)
                canvas.drawCircle(cx, cy, haloRadius, cursorStrokePaint)
                cursorStrokePaint.color = savedColor
                cursorStrokePaint.strokeWidth = savedWidth
            }

            private fun drawNotificationPreview(
                canvas: Canvas,
                overlayAlpha: Float,
            ) {
                val progress = displayedNotificationProgress.coerceIn(0f, 1f)
                if (progress <= 0f) return

                val viewWidth = drawingWidth().toFloat()
                val eased = materialEmphasizedProgress(progress)
                val startPercent =
                    minOf(
                        RuntimeGestureConfig.notificationHotspotStartPercent,
                        RuntimeGestureConfig.notificationHotspotEndPercent,
                    ).coerceIn(
                        GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT,
                        GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
                    ) / 100f
                val endPercent =
                    maxOf(
                        RuntimeGestureConfig.notificationHotspotStartPercent,
                        RuntimeGestureConfig.notificationHotspotEndPercent,
                    ).coerceIn(
                        GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT,
                        GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
                    ) / 100f
                val left = viewWidth * startPercent
                val right = (viewWidth * endPercent).coerceAtLeast(left + dp(1f))
                val bottom =
                    (
                        RuntimeGestureConfig.notificationTopEdgeDp
                            .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP) *
                            resources.displayMetrics.density
                    ).coerceAtLeast(dp(1f))
                val baseColor = linePaint.color
                val baseRed = Color.red(baseColor)
                val baseGreen = Color.green(baseColor)
                val baseBlue = Color.blue(baseColor)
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
                                Color.argb(124, baseRed, baseGreen, baseBlue),
                                Color.argb(44, baseRed, baseGreen, baseBlue),
                                Color.argb(0, baseRed, baseGreen, baseBlue),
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
                notificationAreaRect.set(left, 0f, right, bottom)
                notificationAreaPaint.shader = cachedMistShader
                notificationAreaPaint.alpha = (255 * eased * alphaScale).toInt().coerceIn(0, 255)
                canvas.drawRect(notificationAreaRect, notificationAreaPaint)
            }

            private fun materialEmphasizedProgress(progress: Float): Float {
                val x = progress.coerceIn(0f, 1f)
                return x * x * (3f - 2f * x)
            }

            private fun drawTracker(
                canvas: Canvas,
                radiusScale: Float = 1f,
                drawBall: Boolean = true,
            ) {
                val ringRadius = controlRadius * radiusScale
                if (controlAlpha > 0 && circleIntersectsClip(canvas, anchorX, anchorY, ringRadius)) {
                    canvas.drawCircle(anchorX, anchorY, ringRadius, controlPaint)
                }
                if (drawBall) {
                    val ballRadius = max(trackerBallSize / 2f, dp(3f)) * radiusScale
                    if (circleIntersectsClip(canvas, anchorX, anchorY, ballRadius * 2f)) {
                        canvas.drawCircle(anchorX, anchorY, ballRadius, linePaint)
                    }
                }
            }

            private fun drawCursor(
                canvas: Canvas,
                cx: Float = pointerX,
                cy: Float = pointerY,
                radiusScale: Float = 1f,
            ) {
                val radius = max(touchArea / 2f, dp(9f)) * radiusScale
                if (circleIntersectsClip(canvas, cx, cy, radius)) {
                    canvas.drawCircle(cx, cy, radius, cursorPaint)
                    canvas.drawCircle(cx, cy, radius, cursorStrokePaint)
                }
            }

            private fun updateVisualStart(
                x: Float,
                y: Float,
            ) {
                val viewWidth = drawingWidth()
                val viewHeight = drawingHeight()
                val left = x
                val right = viewWidth - x
                val top = y
                val bottom = viewHeight - y
                val minDistance = minOf(left, right, top, bottom)

                when (minDistance) {
                    left -> {
                        visualStartX = 0f
                        visualStartY = y
                    }
                    right -> {
                        visualStartX = viewWidth.toFloat()
                        visualStartY = y
                    }
                    top -> {
                        visualStartX = x
                        visualStartY = 0f
                    }
                    else -> {
                        visualStartX = x
                        visualStartY = viewHeight.toFloat()
                    }
                }
            }

            private fun drawArrowLine(
                canvas: Canvas,
                startX: Float,
                startY: Float,
                endX: Float,
                endY: Float,
                wingScale: Float = 1f,
            ) {
                val dx = endX - startX
                val dy = endY - startY
                val length = sqrt(dx * dx + dy * dy)
                if (length < dp(12f)) return

                val ux = dx / length
                val uy = dy / length
                val arrowSize = max(this.arrowSize, dp(6f)) * wingScale
                val wing = arrowSize * 0.62f
                val baseX = endX - ux * arrowSize
                val baseY = endY - uy * arrowSize
                val leftX = baseX + (-uy) * wing
                val leftY = baseY + ux * wing
                val rightX = baseX - (-uy) * wing
                val rightY = baseY - ux * wing

                canvas.drawLine(startX, startY, endX, endY, linePaint)
                canvas.drawLine(endX, endY, leftX, leftY, linePaint)
                canvas.drawLine(endX, endY, rightX, rightY, linePaint)
            }

            private fun circleIntersectsClip(
                canvas: Canvas,
                cx: Float,
                cy: Float,
                radius: Float,
            ): Boolean {
                canvas.getClipBounds(clipBounds)
                val pad = max(radius, dp(2f))
                return clipBounds.intersects(
                    (cx - pad).toInt(),
                    (cy - pad).toInt(),
                    (cx + pad).toInt(),
                    (cy + pad).toInt(),
                )
            }

            private fun computeDirtyBounds(
                anchorX: Float,
                anchorY: Float,
                pointerX: Float,
                pointerY: Float,
                radius: Float,
                arrowSize: Float,
                lineWidth: Float,
                style: String,
                includeControl: Boolean,
            ) {
                val viewWidth = drawingWidth()
                val viewHeight = drawingHeight()
                val pad = max(max(arrowSize, lineWidth) * 2.4f, dp(18f))

                var left: Float
                var top: Float
                var right: Float
                var bottom: Float

                if (style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                    val cursorRadius = max(touchArea / 2f, dp(9f)) * 1.7f
                    left = minOf(anchorX - radius, pointerX - cursorRadius) - pad
                    top = minOf(anchorY - radius, pointerY - cursorRadius) - pad
                    right = maxOf(anchorX + radius, pointerX + cursorRadius) + pad
                    bottom = maxOf(anchorY + radius, pointerY + cursorRadius) + pad
                } else {
                    left = minOf(visualStartX, pointerX) - pad
                    top = minOf(visualStartY, pointerY) - pad
                    right = maxOf(visualStartX, pointerX) + pad
                    bottom = maxOf(visualStartY, pointerY) + pad
                }

                if (includeControl && controlAlpha > 0) {
                    val controlPad = dp(4f)
                    left = minOf(left, anchorX - radius - controlPad)
                    top = minOf(top, anchorY - radius - controlPad)
                    right = maxOf(right, anchorX + radius + controlPad)
                    bottom = maxOf(bottom, anchorY + radius + controlPad)
                }

                if (notificationPreviewProgress > 0f || displayedNotificationProgress > 0f) {
                    val previewHeight =
                        RuntimeGestureConfig.notificationTopEdgeDp
                            .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP) *
                            resources.displayMetrics.density
                    left = minOf(left, 0f)
                    top = minOf(top, 0f)
                    right = maxOf(right, viewWidth.toFloat())
                    bottom = maxOf(bottom, previewHeight + dp(8f))
                }

                if (dwellState !is PointerDwellMachine.State.Tap) {
                    val arcPad = touchArea * 0.85f + dp(16f)
                    left = minOf(left, pointerX - arcPad)
                    top = minOf(top, pointerY - arcPad)
                    right = maxOf(right, pointerX + arcPad)
                    bottom = maxOf(bottom, pointerY + arcPad)
                    if (dwellState is PointerDwellMachine.State.DragArmed) {
                        val originPad = max(touchArea * 0.45f, dp(14f))
                        left = minOf(left, dragStartX - originPad)
                        top = minOf(top, dragStartY - originPad)
                        right = maxOf(right, dragStartX + originPad)
                        bottom = maxOf(bottom, dragStartY + originPad)
                    }
                }

                newDirtyLeft = left.toInt().coerceIn(0, viewWidth)
                newDirtyTop = top.toInt().coerceIn(0, viewHeight)
                newDirtyRight = right.toInt().coerceIn(0, viewWidth)
                newDirtyBottom = bottom.toInt().coerceIn(0, viewHeight)
            }

            private fun drawingWidth(): Int {
                return if (width > 0) width else screenWidth
            }

            private fun drawingHeight(): Int {
                return if (height > 0) height else screenHeight
            }

            private fun invalidateDirty(
                left: Int,
                top: Int,
                right: Int,
                bottom: Int,
            ) {
                if (right <= left || bottom <= top) {
                    return
                }
                postInvalidateOnAnimation(left, top, right, bottom)
            }

            private fun dp(value: Float): Float {
                return value * resources.displayMetrics.density
            }
        }
    }

    private class ClickFeedbackOverlay(
        private val context: Context,
        private val centerX: Float,
        private val centerY: Float,
        touchArea: Float,
        private val color: Int,
    ) {
        private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val sizePx = max(touchArea * 3.6f, dp(72f)).toInt()
        private val view =
            ClickFeedbackView(context, color).apply {
                onDetached = {
                    val prev = animator
                    animator = null
                    prev?.cancel()
                    shown = false
                }
            }
        private var shown = false
        private var animator: ValueAnimator? = null

        private val params =
            WindowManager.LayoutParams(
                sizePx,
                sizePx,
                2027,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (centerX - sizePx / 2f).toInt()
                y = (centerY - sizePx / 2f).toInt()
                VersionCompat.applyCutoutModeAlways(this)
            }

        fun show() {
            try {
                windowManager.addView(view, params)
                shown = true
            } catch (t: Throwable) {
                DebugLog.info("click feedback show failed: ${t.message}")
                return
            }

            animator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = CLICK_FEEDBACK_DURATION_MS
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { animation ->
                        view.progress = animation.animatedValue as Float
                        view.postInvalidateOnAnimation()
                    }
                    addListener(
                        object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                dismiss()
                            }

                            override fun onAnimationCancel(animation: Animator) {
                                dismiss()
                            }
                        },
                    )
                    start()
                }
        }

        private fun dismiss() {
            val prev = animator
            animator = null
            prev?.cancel()
            if (!shown) return
            shown = false
            try {
                windowManager.removeView(view)
            } catch (_: Throwable) {
            }
        }

        private fun dp(value: Float): Float {
            return value * context.resources.displayMetrics.density
        }

        private class ClickFeedbackView(context: Context, private val baseColor: Int) : View(context) {
            var progress = 0f
            var onDetached: (() -> Unit)? = null

            override fun onDetachedFromWindow() {
                onDetached?.invoke()
                super.onDetachedFromWindow()
            }

            private val ringPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }
            private val dotPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)

                val cx = width / 2f
                val cy = height / 2f
                val eased = progress.coerceIn(0f, 1f)
                val alpha = ((1f - eased) * 210).toInt().coerceIn(0, 210)
                val ringRadius = dp(8f) + (minOf(width, height) / 2f - dp(8f)) * eased
                val dotRadius = dp(4f) * (1f - eased * 0.45f)

                ringPaint.color = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                ringPaint.strokeWidth = dp(2.2f)
                dotPaint.color = Color.argb((alpha * 0.55f).toInt(), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))

                canvas.drawCircle(cx, cy, ringRadius, ringPaint)
                canvas.drawCircle(cx, cy, dotRadius, dotPaint)
            }

            private fun dp(value: Float): Float {
                return value * resources.displayMetrics.density
            }
        }
    }

    private enum class AnimMode {
        APPEAR,
        CONFIRM_DISMISS,
        CANCEL_DISMISS,
    }

    internal fun shouldDispatchPostTap(
        currentPhysicalGen: Long,
        finishedPhysicalGen: Long,
        currentCancelGen: Long,
        finishedCancelGen: Long,
    ): Boolean {
        return currentPhysicalGen == finishedPhysicalGen && currentCancelGen == finishedCancelGen
    }

    private const val APPEAR_DURATION_MS = OverlayMotion.APPEAR_DURATION_MS
    private const val CONFIRM_DISMISS_DURATION_MS = OverlayMotion.CONFIRM_DISMISS_DURATION_MS
    private const val CANCEL_DISMISS_DURATION_MS = OverlayMotion.CANCEL_DISMISS_DURATION_MS
    private val EMPHASIZED_DECELERATE = OverlayMotion.EMPHASIZED_DECELERATE
    private val STANDARD_ACCELERATE = OverlayMotion.STANDARD_ACCELERATE
    private val EMPHASIZED_ACCELERATE = OverlayMotion.EMPHASIZED_ACCELERATE
    private val STATUS_BAR_EXPAND_METHODS = arrayOf("expandNotificationsPanel", "expand")
    private const val TAP_AFTER_OVERLAY_DISMISS_MS = 70L
    private const val CLICK_FEEDBACK_DURATION_MS = 190L
    private const val TAP_MOVE_DELAY_MS = 28L
    private const val TAP_DURATION_MS = 90L
    private const val LONG_PRESS_HEARTBEAT_MS = 120L
    private const val DRAG_MOVE_STEPS = 14
    private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0
    private const val STARTUP_LINE_LENGTH_DP = 84f
    private const val STARTUP_INSET_DP = 24f
    private const val STARTUP_SAFE_MARGIN_FACTOR = 0.32f
    private const val MAX_FINGER_STEP_DP = 42f
    private const val CONTROL_START_SKIP_MOVES = 0
    private const val LINE_ARROW_GAIN = 1.65f
    private const val TRACKER_CURSOR_GAIN = 2.2f

    private const val DEAD_ZONE_PX = 0.8f
    private const val NOTIFICATION_READY_PROGRESS = 0.88f
    private const val FRAME_FALLBACK_DELAY_MS = 8L
}
