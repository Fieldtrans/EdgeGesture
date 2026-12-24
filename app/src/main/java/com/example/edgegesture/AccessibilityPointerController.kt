package com.example.edgegesture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.example.edgegesture.compat.VersionCompat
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
    private val view = PointerOverlayView(service)
    private var shown = false
    private var appearAnimator: ValueAnimator? = null
    private var dismissAnimator: ValueAnimator? = null
    private var dismissAnimating = false
    private var lastFingerX = downX
    private var lastFingerY = downY
    private var baseX = if (edge == EdgeGestureDetector.Edge.LEFT) 0f else screenWidth.toFloat()
    private var baseY = downY
    private var tipX = baseX
    private var tipY = baseY
    private var cursorX = screenWidth * 0.5f
    private var cursorY = screenHeight * 0.5f
    private var trackerX = downX
    private var trackerY = downY
    private var trackerOriginX = downX
    private var trackerOriginY = downY
    private var cancelled = true
    private var wasCancelled = true
    private var wasInsideHotspot = false
    private var notificationTriggered = false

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
            val start = trackerCursorStart(fingerX, fingerY)
            cursorX = start.first
            cursorY = start.second
        }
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
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            startAppearAnimation()
        }.onFailure {
            DebugLog.always("accessibility pointer show failed: ${it.message}")
        }
    }

    fun moveTo(
        fingerX: Float,
        fingerY: Float,
    ) {
        if (!shown || dismissAnimating) return
        updatePointer(fingerX, fingerY)
        if (cancelled != wasCancelled) {
            wasCancelled = cancelled
            HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
        }
        val activeX =
            if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                cursorX
            } else {
                tipX
            }
        val activeY =
            if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                cursorY
            } else {
                tipY
            }
        val insideHotspot = !cancelled && isInsideNotificationHotspot(activeX, activeY)
        if (insideHotspot && !wasInsideHotspot) {
            HapticEngine.perform(service, HapticEngine.HapticCue.HOTSPOT_ENTER)
        }
        wasInsideHotspot = insideHotspot
        maybeTriggerNotificationOnTouch()
        view.invalidate()
    }

    fun finish() {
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
        val isNotificationRelease =
            shouldTap &&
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
                OverlayMotion.showClickRipple(service, tapX, tapY, view.pointerColor())
                HapticEngine.perform(service, HapticEngine.HapticCue.TAP_CONFIRM)
                service.dispatchPointerTap(tapX, tapY)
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
        if (immediate) {
            dismissImmediate()
        } else {
            dismissWithAnimation(confirmed = false)
        }
    }

    private fun startAppearAnimation() {
        appearAnimator?.cancel()
        dismissAnimator?.cancel()
        dismissAnimator = null
        dismissAnimating = false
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
        if (!shown || dismissAnimating) {
            dismissImmediate()
            return
        }
        dismissAnimating = true
        appearAnimator?.cancel()
        dismissAnimator?.cancel()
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
                        override fun onAnimationEnd(animation: Animator) {
                            dismissAnimator = null
                            dismissAnimating = false
                            dismissImmediate()
                        }
                    },
                )
                start()
            }
    }

    private fun dismissImmediate() {
        appearAnimator?.cancel()
        appearAnimator = null
        dismissAnimator?.cancel()
        dismissAnimator = null
        dismissAnimating = false
        if (!shown) return
        runCatching { windowManager.removeView(view) }
        shown = false
    }

    private fun updatePointer(
        fingerX: Float,
        fingerY: Float,
    ) {
        when (RuntimeGestureConfig.pointerControlStyle) {
            GestureConfig.POINTER_STYLE_TRACKER_CURSOR -> updateTrackerCursor(fingerX, fingerY)
            else -> updateLinePointer(fingerX, fingerY)
        }
        lastFingerX = fingerX
        lastFingerY = fingerY
        val activeX =
            if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                cursorX
            } else {
                tipX
            }
        val activeY =
            if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                cursorY
            } else {
                tipY
            }
        view.snapshot =
            Snapshot(
                style = RuntimeGestureConfig.pointerControlStyle,
                baseX = baseX,
                baseY = baseY,
                tipX = tipX,
                tipY = tipY,
                controlX =
                    if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                        trackerOriginX
                    } else {
                        downX
                    },
                controlY =
                    if (RuntimeGestureConfig.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                        trackerOriginY
                    } else {
                        downY
                    },
                trackerX = trackerX,
                trackerY = trackerY,
                cursorX = cursorX,
                cursorY = cursorY,
                cancelled = cancelled,
                notificationProgress = notificationHotspotProgress(activeX, activeY),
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

        tipX = (baseX + (fingerX - downX) * scale).coerceIn(margin, screenWidth - margin)
        tipY = (baseY + (fingerY - downY) * scale).coerceIn(margin, screenHeight - margin)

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
        cursorX = (cursorX + dx).coerceIn(cursorMargin, screenWidth - cursorMargin)
        cursorY = (cursorY + dy).coerceIn(cursorMargin, screenHeight - cursorMargin)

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

    private fun trackerCursorStart(
        fingerX: Float,
        fingerY: Float,
    ): Pair<Float, Float> {
        val density = service.resources.displayMetrics.density
        val cursorMargin = RuntimeGestureConfig.trackerCursorDp.coerceAtLeast(8) * density
        return (screenWidth * 0.5f).coerceIn(cursorMargin, screenWidth - cursorMargin) to
            (screenHeight * 0.5f).coerceIn(cursorMargin, screenHeight - cursorMargin)
    }

    private fun notificationHotspotProgress(
        x: Float,
        y: Float,
    ): Float {
        if (isInsideNotificationHotspot(x, y)) return 1f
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

    private fun maybeTriggerNotificationOnTouch() {
        if (notificationTriggered) return
        if (cancelled) return
        if (RuntimeGestureConfig.notificationShadeMode != GestureConfig.NOTIFICATION_SHADE_TOUCH) return

        val x: Float
        val y: Float
        when (RuntimeGestureConfig.pointerControlStyle) {
            GestureConfig.POINTER_STYLE_TRACKER_CURSOR -> {
                x = cursorX
                y = cursorY
            }

            else -> {
                x = tipX
                y = tipY
            }
        }
        if (!isInsideNotificationHotspot(x, y)) return

        notificationTriggered = true
        AccessibilityActionDispatcher.expandNotifications(service)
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

    private data class Snapshot(
        val style: String,
        val baseX: Float,
        val baseY: Float,
        val tipX: Float,
        val tipY: Float,
        val controlX: Float,
        val controlY: Float,
        val trackerX: Float,
        val trackerY: Float,
        val cursorX: Float,
        val cursorY: Float,
        val cancelled: Boolean,
        val notificationProgress: Float,
    )

    private class PointerOverlayView(context: Context) : View(context) {
        var snapshot: Snapshot? = null
        var animProgress: Float = 1f
        var animMode: AnimMode = AnimMode.APPEAR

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
        private val pillPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
        private val mistRect = RectF()
        private val pillRect = RectF()
        private var cachedMistShader: LinearGradient? = null
        private var cachedMistBottom = -1f
        private var cachedMistColor = 0

        override fun onDraw(canvas: Canvas) {
            val data = snapshot ?: return
            val p = animProgress.coerceIn(0f, 1f)
            if (p <= 0f) return

            val color = pointerColor()
            drawNotificationMist(canvas, data.notificationProgress, color, p)
            val alphaFactor =
                if (animMode == AnimMode.APPEAR) {
                    (p / 0.45f).coerceIn(0f, 1f)
                } else {
                    p
                }
            if (data.style == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                drawTrackerCursor(canvas, data, color, p, alphaFactor)
            } else {
                drawLinePointer(canvas, data, color, p, alphaFactor)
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
            if (cachedMistShader == null || cachedMistBottom != bottom || cachedMistColor != baseColor) {
                cachedMistBottom = bottom
                cachedMistColor = baseColor
                cachedMistShader =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        bottom,
                        intArrayOf(
                            Color.argb(118, r, g, b),
                            Color.argb(42, r, g, b),
                            Color.argb(0, r, g, b),
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
            }
            val alphaScale = overlayAlpha.coerceIn(0f, 1f)
            val corner = 18f * density
            mistRect.set(left, -corner, right, bottom)
            mistPaint.shader = cachedMistShader
            mistPaint.alpha = (255 * eased * alphaScale).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(mistRect, corner, corner, mistPaint)

            if (eased > 0.35f) {
                val pillVisibility = ((eased - 0.35f) / 0.65f).coerceIn(0f, 1f)
                val pillWidth = minOf((right - left) * 0.26f, 42f * density).coerceAtLeast(18f * density)
                val pillHeight = 3.5f * density
                val pillCenterX = (left + right) * 0.5f
                val pillCenterY = (bottom * 0.42f).coerceIn(8f * density, (bottom - 6f * density).coerceAtLeast(8f * density))
                pillRect.set(
                    pillCenterX - pillWidth * 0.5f,
                    pillCenterY - pillHeight * 0.5f,
                    pillCenterX + pillWidth * 0.5f,
                    pillCenterY + pillHeight * 0.5f,
                )
                val ready = progress >= 0.88f
                val pillAlpha = ((if (ready) 220f else 155f) * pillVisibility * alphaScale).toInt().coerceIn(0, 235)
                pillPaint.color = if (ready) Color.argb(pillAlpha, 255, 255, 255) else Color.argb(pillAlpha, r, g, b)
                canvas.drawRoundRect(pillRect, pillHeight * 0.5f, pillHeight * 0.5f, pillPaint)
            }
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

    private companion object {
        const val LINE_POINTER_SCALE = 3.0f
        const val TRACKER_CURSOR_SCALE = 3.0f
        const val ARROW_WING_ANGLE_RADIANS = OverlayMotion.ARROW_WING_ANGLE_RADIANS
        const val PREFERRED_REFRESH_RATE = 120f
        const val APPEAR_DURATION_MS = OverlayMotion.APPEAR_DURATION_MS
        const val CONFIRM_DISMISS_DURATION_MS = OverlayMotion.CONFIRM_DISMISS_DURATION_MS
        const val CANCEL_DISMISS_DURATION_MS = OverlayMotion.CANCEL_DISMISS_DURATION_MS
        val EMPHASIZED_DECELERATE = OverlayMotion.EMPHASIZED_DECELERATE
        val STANDARD_ACCELERATE = OverlayMotion.STANDARD_ACCELERATE
        val EMPHASIZED_ACCELERATE = OverlayMotion.EMPHASIZED_ACCELERATE
    }
}
