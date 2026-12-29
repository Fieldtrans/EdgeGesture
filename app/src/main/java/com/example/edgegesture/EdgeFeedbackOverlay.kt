package com.example.edgegesture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.example.edgegesture.compat.VersionCompat

/**
 * Lightweight, localized visual feedback overlays for edge gestures:
 * - Double-tap staggered dual-ring ripple + feathered edge glow
 * - Single edge action ripple + feathered edge glow
 * - Edge long-press radial charging arc with grace delay, confirm burst, and cancel fade
 */
object EdgeFeedbackOverlay {
    private const val TYPE_MAGNIFICATION_OVERLAY = 2027
    private const val DOUBLE_TAP_SIZE_DP = 104f
    private const val ACTION_PULSE_SIZE_DP = 112f
    private const val LONG_PRESS_SIZE_DP = 88f
    private const val LONG_PRESS_INSET_DP = 30f
    private const val LONG_PRESS_THUMB_OFFSET_Y_DP = 56f
    private const val DOUBLE_TAP_INSET_DP = 4f
    private const val DOUBLE_TAP_DURATION_MS = OverlayMotion.CLICK_RIPPLE_DURATION_MS
    private const val ACTION_PULSE_DURATION_MS = 200L
    private const val LONG_PRESS_MIN_GRACE_DELAY_MS = 160L
    private const val LONG_PRESS_MAX_GRACE_DELAY_MS = 240L
    private const val LONG_PRESS_MIN_CHARGE_MS = 110L
    private const val LONG_PRESS_GRACE_RATIO = 0.52f
    private const val LONG_PRESS_FADE_IN_FRACTION = 0.28f
    private const val LONG_PRESS_CANCEL_MIN_ALPHA = 0.04f
    private const val LONG_PRESS_COMPLETE_DURATION_MS = 310L
    private const val LONG_PRESS_CANCEL_DURATION_MS = 105L

    internal fun computeLongPressGraceDelayMs(delayMs: Long): Long {
        val safeDelay = delayMs.coerceAtLeast(LONG_PRESS_MIN_CHARGE_MS * 2L)
        val desired =
            (safeDelay * LONG_PRESS_GRACE_RATIO)
                .toLong()
                .coerceIn(LONG_PRESS_MIN_GRACE_DELAY_MS, LONG_PRESS_MAX_GRACE_DELAY_MS)
        val maxGrace = (safeDelay - LONG_PRESS_MIN_CHARGE_MS).coerceAtLeast(LONG_PRESS_MIN_CHARGE_MS)
        return desired.coerceAtMost(maxGrace)
    }

    internal fun computeChargingAlpha(chargeProgress: Float): Float {
        val p = chargeProgress.coerceIn(0f, 1f)
        return (p / LONG_PRESS_FADE_IN_FRACTION).coerceIn(0f, 1f)
    }

    internal fun computeChargingScale(chargeProgress: Float): Float {
        val p = chargeProgress.coerceIn(0f, 1f)
        return 0.86f + 0.14f * p
    }

    internal fun computeLongPressCenter(
        edge: EdgeGestureDetector.Edge,
        x: Float,
        y: Float,
        screenW: Int,
        screenH: Int,
        density: Float,
    ): Pair<Float, Float> {
        val safeDensity = density.coerceAtLeast(1f)
        val insetPx = LONG_PRESS_INSET_DP * safeDensity
        val thumbOffsetPx = LONG_PRESS_THUMB_OFFSET_Y_DP * safeDensity
        val edgePadY = 28f * safeDensity
        val maxW = screenW.toFloat().coerceAtLeast(insetPx * 2f)
        val maxH = screenH.toFloat().coerceAtLeast(edgePadY * 2f)

        val centerX =
            when (edge) {
                EdgeGestureDetector.Edge.LEFT -> (x + insetPx).coerceIn(insetPx, maxW - insetPx)
                EdgeGestureDetector.Edge.RIGHT -> (x - insetPx).coerceIn(insetPx, maxW - insetPx)
                else -> x.coerceIn(insetPx, maxW - insetPx)
            }
        val centerY =
            when (edge) {
                EdgeGestureDetector.Edge.BOTTOM ->
                    (y - thumbOffsetPx).coerceIn(edgePadY, maxH - edgePadY)
                EdgeGestureDetector.Edge.TOP ->
                    (y + thumbOffsetPx).coerceIn(edgePadY, maxH - edgePadY)
                EdgeGestureDetector.Edge.LEFT,
                EdgeGestureDetector.Edge.RIGHT,
                -> {
                    val above = y - thumbOffsetPx
                    if (above >= edgePadY) {
                        above.coerceIn(edgePadY, maxH - edgePadY)
                    } else {
                        (y + thumbOffsetPx).coerceIn(edgePadY, maxH - edgePadY)
                    }
                }
            }
        return centerX to centerY
    }

    private fun isMainLooperAvailable(): Boolean {
        return runCatching { Looper.getMainLooper() != null }.getOrDefault(false)
    }

    private fun windowTypeFor(useAccessibilityLayer: Boolean): Int {
        return if (useAccessibilityLayer) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            TYPE_MAGNIFICATION_OVERLAY
        }
    }

    private fun configuredPointerColor(): Int {
        return Color.rgb(
            RuntimeGestureConfig.pointerColorRed.coerceIn(0, 255),
            RuntimeGestureConfig.pointerColorGreen.coerceIn(0, 255),
            RuntimeGestureConfig.pointerColorBlue.coerceIn(0, 255),
        )
    }

    private fun screenBounds(context: Context): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = VersionCompat.getScreenBounds(wm)
        return bounds.width() to bounds.height()
    }

    private fun buildLayoutParams(
        sizePx: Int,
        xPx: Int,
        yPx: Int,
        useAccessibilityLayer: Boolean,
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            sizePx,
            sizePx,
            windowTypeFor(useAccessibilityLayer),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPx
            y = yPx
            VersionCompat.applyCutoutModeAlways(this)
        }
    }

    fun showDoubleTapPulse(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        x: Float,
        y: Float,
        useAccessibilityLayer: Boolean,
    ) {
        if (!isMainLooperAvailable()) return
        runCatching {
            val handler = Handler(Looper.getMainLooper())
            val showTask = {
                DoubleTapSparkOverlay(
                    context = context,
                    edge = edge,
                    x = x,
                    y = y,
                    useAccessibilityLayer = useAccessibilityLayer,
                ).show()
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                showTask()
            } else {
                handler.post(showTask)
            }
        }
    }

    fun showEdgeActionPulse(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        x: Float,
        y: Float,
        useAccessibilityLayer: Boolean,
    ) {
        if (!isMainLooperAvailable()) return
        runCatching {
            val handler = Handler(Looper.getMainLooper())
            val showTask = {
                PulseOverlay(
                    context = context,
                    edge = edge,
                    x = x,
                    y = y,
                    sizeDp = ACTION_PULSE_SIZE_DP,
                    durationMs = ACTION_PULSE_DURATION_MS,
                    doubleRing = false,
                    useAccessibilityLayer = useAccessibilityLayer,
                ).show()
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                showTask()
            } else {
                handler.post(showTask)
            }
        }
    }

    class EdgeLongPressIndicator(
        private val useAccessibilityLayer: Boolean,
    ) {
        private var mainHandler: Handler? = null
        private var graceRunnable: Runnable? = null
        private var windowManager: WindowManager? = null
        private var view: ChargingView? = null
        private var shown = false
        private var chargeAnimator: ValueAnimator? = null
        private var exitAnimator: ValueAnimator? = null
        private var generation = 0

        private fun ensureHandler(): Handler? {
            if (!isMainLooperAvailable()) return null
            return mainHandler ?: Handler(Looper.getMainLooper()).also { mainHandler = it }
        }

        private fun runOnMain(block: () -> Unit) {
            val handler = ensureHandler() ?: return
            if (Looper.myLooper() == handler.looper) {
                block()
            } else {
                handler.post(block)
            }
        }

        fun startCharging(
            context: Context,
            edge: EdgeGestureDetector.Edge,
            x: Float,
            y: Float,
            delayMs: Long,
        ) {
            val appCtx = context.applicationContext ?: context
            runOnMain {
                dismissImmediateInternal()
                val currentGen = ++generation
                val totalDelay = delayMs.coerceAtLeast(LONG_PRESS_MIN_CHARGE_MS * 2L)
                val graceDelayMs = computeLongPressGraceDelayMs(totalDelay)
                val chargeDurationMs = (totalDelay - graceDelayMs).coerceAtLeast(LONG_PRESS_MIN_CHARGE_MS)
                val runnable =
                    Runnable {
                        graceRunnable = null
                        if (generation != currentGen) return@Runnable
                        showChargingView(
                            context = appCtx,
                            edge = edge,
                            x = x,
                            y = y,
                            chargeDurationMs = chargeDurationMs,
                        )
                    }
                graceRunnable = runnable
                ensureHandler()?.postDelayed(runnable, graceDelayMs)
            }
        }

        fun complete() {
            runOnMain {
                generation++
                cancelGrace()
                val activeView = view
                if (!shown || activeView == null) {
                    dismissImmediateInternal()
                    return@runOnMain
                }
                cancelChargeAnimator()
                cancelExitAnimator()
                activeView.mode = ChargingView.Mode.COMPLETE
                activeView.chargeProgress = 1f
                activeView.exitProgress = 0f
                exitAnimator =
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = LONG_PRESS_COMPLETE_DURATION_MS
                        interpolator = OverlayMotion.EMPHASIZED_DECELERATE
                        addUpdateListener { anim ->
                            activeView.exitProgress = anim.animatedValue as Float
                            activeView.postInvalidateOnAnimation()
                        }
                        addListener(
                            object : AnimatorListenerAdapter() {
                                override fun onAnimationEnd(animation: Animator) {
                                    if (exitAnimator === animation) {
                                        exitAnimator = null
                                        dismissImmediateInternal()
                                    }
                                }

                                override fun onAnimationCancel(animation: Animator) {
                                    if (exitAnimator === animation) {
                                        exitAnimator = null
                                    }
                                }
                            },
                        )
                        start()
                    }
            }
        }

        fun cancel() {
            runOnMain {
                generation++
                cancelGrace()
                val activeView = view
                if (!shown || activeView == null) {
                    dismissImmediateInternal()
                    return@runOnMain
                }
                if (activeView.mode != ChargingView.Mode.CHARGING) return@runOnMain
                val currentAlpha = computeChargingAlpha(activeView.chargeProgress)
                if (currentAlpha <= LONG_PRESS_CANCEL_MIN_ALPHA) {
                    dismissImmediateInternal()
                    return@runOnMain
                }
                cancelChargeAnimator()
                cancelExitAnimator()
                activeView.cancelStartAlpha = currentAlpha
                activeView.cancelStartScale = computeChargingScale(activeView.chargeProgress)
                activeView.mode = ChargingView.Mode.CANCEL
                activeView.exitProgress = 0f
                exitAnimator =
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = LONG_PRESS_CANCEL_DURATION_MS
                        interpolator = OverlayMotion.STANDARD_ACCELERATE
                        addUpdateListener { anim ->
                            activeView.exitProgress = anim.animatedValue as Float
                            activeView.postInvalidateOnAnimation()
                        }
                        addListener(
                            object : AnimatorListenerAdapter() {
                                override fun onAnimationEnd(animation: Animator) {
                                    if (exitAnimator === animation) {
                                        exitAnimator = null
                                        dismissImmediateInternal()
                                    }
                                }

                                override fun onAnimationCancel(animation: Animator) {
                                    if (exitAnimator === animation) {
                                        exitAnimator = null
                                    }
                                }
                            },
                        )
                        start()
                    }
            }
        }

        fun dismissImmediate() {
            runOnMain {
                generation++
                dismissImmediateInternal()
            }
        }

        private fun showChargingView(
            context: Context,
            edge: EdgeGestureDetector.Edge,
            x: Float,
            y: Float,
            chargeDurationMs: Long,
        ) {
            val density = context.resources.displayMetrics.density
            val sizePx = (LONG_PRESS_SIZE_DP * density).toInt()
            val (screenW, screenH) = screenBounds(context)
            val (centerX, centerY) =
                computeLongPressCenter(
                    edge = edge,
                    x = x,
                    y = y,
                    screenW = screenW,
                    screenH = screenH,
                    density = density,
                )
            val color = configuredPointerColor()
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val overlayView =
                ChargingView(context, color).apply {
                    onDetached = {
                        cancelChargeAnimator()
                        cancelExitAnimator()
                        if (view === this) {
                            shown = false
                            view = null
                        }
                    }
                }
            val params =
                buildLayoutParams(
                    sizePx = sizePx,
                    xPx = (centerX - sizePx / 2f).toInt(),
                    yPx = (centerY - sizePx / 2f).toInt(),
                    useAccessibilityLayer = useAccessibilityLayer,
                )

            runCatching {
                wm.addView(overlayView, params)
                windowManager = wm
                view = overlayView
                shown = true
            }.onFailure {
                DebugLog.info("edge long press overlay failed: ${it.message}")
                return
            }

            chargeAnimator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = chargeDurationMs
                    interpolator = DecelerateInterpolator(0.6f)
                    addUpdateListener { anim ->
                        overlayView.chargeProgress = anim.animatedValue as Float
                        overlayView.postInvalidateOnAnimation()
                    }
                    start()
                }
        }

        private fun cancelGrace() {
            val runnable = graceRunnable ?: return
            graceRunnable = null
            mainHandler?.removeCallbacks(runnable)
        }

        private fun cancelChargeAnimator() {
            val anim = chargeAnimator ?: return
            chargeAnimator = null
            anim.cancel()
        }

        private fun cancelExitAnimator() {
            val anim = exitAnimator ?: return
            exitAnimator = null
            anim.cancel()
        }

        private fun dismissImmediateInternal() {
            cancelGrace()
            cancelChargeAnimator()
            cancelExitAnimator()
            val activeView = view
            val activeWm = windowManager
            view = null
            val wasShown = shown
            shown = false
            if (wasShown && activeView != null && activeWm != null) {
                runCatching { activeWm.removeView(activeView) }
            }
        }

        private class ChargingView(
            context: Context,
            private val baseColor: Int,
        ) : View(context) {
            enum class Mode {
                CHARGING,
                COMPLETE,
                CANCEL,
            }

            var mode: Mode = Mode.CHARGING
            var chargeProgress: Float = 0f
            var exitProgress: Float = 0f
            var cancelStartAlpha: Float = 1f
            var cancelStartScale: Float = 1f
            var onDetached: (() -> Unit)? = null

            private val arcPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }
            private val fillPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                }
            private val arcRect = RectF()

            override fun onDetachedFromWindow() {
                onDetached?.invoke()
                super.onDetachedFromWindow()
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val density = resources.displayMetrics.density
                val cx = width / 2f
                val cy = height / 2f
                val baseRadius = 15.5f * density
                val stroke = 2.3f * density

                val scale: Float
                val alphaFactor: Float
                val isDone: Boolean
                val doneProgress: Float
                when (mode) {
                    Mode.CHARGING -> {
                        scale = computeChargingScale(chargeProgress)
                        alphaFactor = computeChargingAlpha(chargeProgress)
                        isDone = false
                        doneProgress = 0f
                    }

                    Mode.COMPLETE -> {
                        val t = exitProgress.coerceIn(0f, 1f)
                        val drawFraction =
                            (OverlayMotion.STATUS_MARK_DRAW_DURATION_MS.toFloat() / LONG_PRESS_COMPLETE_DURATION_MS)
                                .coerceIn(0.45f, 0.85f)
                        doneProgress = (t / drawFraction).coerceIn(0f, 1f)
                        val fadeT = ((t - drawFraction) / (1f - drawFraction)).coerceIn(0f, 1f)
                        scale = 1f + 0.08f * doneProgress + 0.10f * fadeT
                        alphaFactor = 1f - fadeT * fadeT
                        isDone = true
                    }

                    Mode.CANCEL -> {
                        val t = exitProgress.coerceIn(0f, 1f)
                        scale = cancelStartScale * (1f - 0.24f * t)
                        alphaFactor = cancelStartAlpha * (1f - t)
                        isDone = false
                        doneProgress = 0f
                    }
                }
                if (alphaFactor <= 0.004f) return

                OverlayMotion.drawStatusMark(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    radius = baseRadius * scale,
                    strokeWidth = stroke,
                    baseColor = baseColor,
                    alphaFactor = alphaFactor,
                    progress = chargeProgress,
                    nowMs = SystemClock.uptimeMillis(),
                    done = isDone,
                    doneProgress = doneProgress,
                    arcRect = arcRect,
                    strokePaint = arcPaint,
                    fillPaint = fillPaint,
                )
            }
        }
    }

    private class DoubleTapSparkOverlay(
        private val context: Context,
        private val edge: EdgeGestureDetector.Edge,
        private val x: Float,
        private val y: Float,
        private val useAccessibilityLayer: Boolean,
    ) {
        private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val color = configuredPointerColor()
        private val density = context.resources.displayMetrics.density
        private val sizePx = (DOUBLE_TAP_SIZE_DP * density).toInt()
        private val directionDeg =
            when (edge) {
                EdgeGestureDetector.Edge.LEFT -> 0f
                EdgeGestureDetector.Edge.RIGHT -> 180f
                EdgeGestureDetector.Edge.TOP -> 90f
                EdgeGestureDetector.Edge.BOTTOM -> -90f
            }
        private val view =
            SparkView(context, color, directionDeg).apply {
                onDetached = {
                    cancelAnimator()
                    shown = false
                }
            }
        private var shown = false
        private var animator: ValueAnimator? = null

        fun show() {
            val (screenW, screenH) = screenBounds(context)
            val insetPx = DOUBLE_TAP_INSET_DP * density
            val centerX =
                when (edge) {
                    EdgeGestureDetector.Edge.LEFT -> insetPx
                    EdgeGestureDetector.Edge.RIGHT -> screenW - insetPx
                    else -> x.coerceIn(insetPx, screenW - insetPx)
                }
            val centerY =
                when (edge) {
                    EdgeGestureDetector.Edge.TOP -> insetPx
                    EdgeGestureDetector.Edge.BOTTOM -> screenH - insetPx
                    else -> y.coerceIn(sizePx * 0.2f, screenH - sizePx * 0.2f)
                }
            val params =
                buildLayoutParams(
                    sizePx = sizePx,
                    xPx = (centerX - sizePx / 2f).toInt(),
                    yPx = (centerY - sizePx / 2f).toInt(),
                    useAccessibilityLayer = useAccessibilityLayer,
                )

            runCatching {
                windowManager.addView(view, params)
                shown = true
            }.onFailure {
                DebugLog.info("edge double tap spark overlay failed: ${it.message}")
                return
            }

            animator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = DOUBLE_TAP_DURATION_MS
                    interpolator = LinearInterpolator()
                    addUpdateListener { anim ->
                        view.progress = anim.animatedValue as Float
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

        private fun cancelAnimator() {
            val anim = animator ?: return
            animator = null
            anim.cancel()
        }

        private fun dismiss() {
            cancelAnimator()
            if (!shown) return
            shown = false
            runCatching { windowManager.removeView(view) }
        }

        private class SparkView(
            context: Context,
            private val baseColor: Int,
            directionDeg: Float,
        ) : View(context) {
            var progress: Float = 0f
            var onDetached: (() -> Unit)? = null
            private val burst =
                OverlayMotion.ClickSparkBurst.createFan(
                    count = 7,
                    directionDeg = directionDeg,
                    spreadDeg = 152f,
                )
            private val sparkPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }

            override fun onDetachedFromWindow() {
                onDetached?.invoke()
                super.onDetachedFromWindow()
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                OverlayMotion.drawClickSpark(
                    canvas = canvas,
                    cx = width / 2f,
                    cy = height / 2f,
                    maxCanvasRadius = minOf(width, height) / 2f,
                    density = resources.displayMetrics.density,
                    progress = progress,
                    baseColor = baseColor,
                    kind = OverlayMotion.FeedbackKind.TAP,
                    burst = burst,
                    sparkPaint = sparkPaint,
                )
            }
        }
    }

    private class PulseOverlay(
        private val context: Context,
        private val edge: EdgeGestureDetector.Edge,
        private val x: Float,
        private val y: Float,
        private val sizeDp: Float,
        private val durationMs: Long,
        private val doubleRing: Boolean,
        private val useAccessibilityLayer: Boolean,
    ) {
        private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val color = configuredPointerColor()
        private val density = context.resources.displayMetrics.density
        private val sizePx = (sizeDp * density).toInt()
        private val view =
            PulseView(context, edge, color, doubleRing).apply {
                onDetached = {
                    cancelAnimator()
                    shown = false
                }
            }
        private var shown = false
        private var animator: ValueAnimator? = null

        fun show() {
            val (screenW, screenH) = screenBounds(context)
            val centerX =
                when (edge) {
                    EdgeGestureDetector.Edge.LEFT -> 0f
                    EdgeGestureDetector.Edge.RIGHT -> screenW.toFloat()
                    else -> x.coerceIn(0f, screenW.toFloat())
                }
            val centerY =
                when (edge) {
                    EdgeGestureDetector.Edge.TOP -> 0f
                    EdgeGestureDetector.Edge.BOTTOM -> screenH.toFloat()
                    else -> y.coerceIn(sizePx * 0.25f, screenH - sizePx * 0.25f)
                }
            val params =
                buildLayoutParams(
                    sizePx = sizePx,
                    xPx = (centerX - sizePx / 2f).toInt(),
                    yPx = (centerY - sizePx / 2f).toInt(),
                    useAccessibilityLayer = useAccessibilityLayer,
                )

            runCatching {
                windowManager.addView(view, params)
                shown = true
            }.onFailure {
                DebugLog.info("edge pulse overlay failed: ${it.message}")
                return
            }

            animator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = durationMs
                    interpolator = OverlayMotion.EMPHASIZED_DECELERATE
                    addUpdateListener { anim ->
                        view.progress = anim.animatedValue as Float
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

        private fun cancelAnimator() {
            val anim = animator ?: return
            animator = null
            anim.cancel()
        }

        private fun dismiss() {
            cancelAnimator()
            if (!shown) return
            shown = false
            runCatching { windowManager.removeView(view) }
        }

        private class PulseView(
            context: Context,
            private val edge: EdgeGestureDetector.Edge,
            private val baseColor: Int,
            private val doubleRing: Boolean,
        ) : View(context) {
            var progress: Float = 0f
            var onDetached: (() -> Unit)? = null

            private val ringPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }
            private val glowPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                }
            private var cachedShader: Shader? = null
            private var cachedSize = -1

            override fun onDetachedFromWindow() {
                onDetached?.invoke()
                super.onDetachedFromWindow()
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val p = progress.coerceIn(0f, 1f)
                val density = resources.displayMetrics.density
                val r = Color.red(baseColor)
                val g = Color.green(baseColor)
                val b = Color.blue(baseColor)
                val cx = width / 2f
                val cy = height / 2f
                val maxRadius = minOf(width, height) * 0.46f

                if (cachedShader == null || cachedSize != width) {
                    cachedSize = width
                    cachedShader =
                        RadialGradient(
                            cx,
                            cy,
                            maxRadius,
                            Color.argb(128, r, g, b),
                            Color.argb(0, r, g, b),
                            Shader.TileMode.CLAMP,
                        )
                }

                // Feathered bezel glow bloom
                glowPaint.shader = cachedShader
                glowPaint.alpha = (255 * (1f - p) * 0.72f).toInt().coerceIn(0, 255)
                val glowRadius = maxRadius * (0.55f + 0.45f * p)
                canvas.drawCircle(cx, cy, glowRadius, glowPaint)

                // Primary ring
                val t1 = p
                val r1 = 10f * density + (maxRadius - 10f * density) * t1
                ringPaint.strokeWidth = (2.6f * density) * (1f - t1 * 0.45f)
                ringPaint.color = Color.argb(((1f - t1) * 225).toInt().coerceIn(0, 225), r, g, b)
                canvas.drawCircle(cx, cy, r1, ringPaint)

                if (doubleRing) {
                    val t2 = ((p - 0.22f) / 0.78f).coerceIn(0f, 1f)
                    if (t2 > 0.01f) {
                        val r2 = 8f * density + (maxRadius * 0.86f - 8f * density) * t2
                        ringPaint.strokeWidth = (2.1f * density) * (1f - t2 * 0.45f)
                        ringPaint.color = Color.argb(((1f - t2) * 210).toInt().coerceIn(0, 210), r, g, b)
                        canvas.drawCircle(cx, cy, r2, ringPaint)
                    }
                }
            }
        }
    }
}
