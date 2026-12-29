package com.example.edgegesture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import com.example.edgegesture.compat.VersionCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared Material 3 motion tokens and overlay transition helpers reused by
 * [AccessibilityPointerController], [com.example.edgegesture.automation.AccessibilityAutomationRunner],
 * and [com.example.edgegesture.automation.AutomationRecorderOverlay].
 */
object OverlayMotion {
    const val APPEAR_DURATION_MS = 170L
    const val CONFIRM_DISMISS_DURATION_MS = 130L
    const val CANCEL_DISMISS_DURATION_MS = 140L
    const val CLICK_RIPPLE_DURATION_MS = 270L
    const val CLICK_SPARK_LONG_PRESS_DURATION_MS = 330L
    const val CLICK_SPARK_DRAG_DURATION_MS = 240L
    const val STATUS_MARK_SPIN_DURATION_MS = 1100L
    const val STATUS_MARK_DRAW_DURATION_MS = 240L
    const val STATUS_MARK_DASHES = 8
    const val ARROW_WING_ANGLE_RADIANS = 0.68f

    val EMPHASIZED_DECELERATE: PathInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val STANDARD_ACCELERATE: PathInterpolator = PathInterpolator(0.3f, 0f, 1f, 1f)
    val EMPHASIZED_ACCELERATE: PathInterpolator = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

    fun animateOverlayAppear(
        view: View,
        slideOffsetYPx: Float = 0f,
    ) {
        view.animate().cancel()
        view.alpha = 0f
        view.scaleX = 0.88f
        view.scaleY = 0.88f
        view.translationY = slideOffsetYPx
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(APPEAR_DURATION_MS)
            .setInterpolator(EMPHASIZED_DECELERATE)
            .setListener(null)
            .start()
    }

    fun animateOverlayDismiss(
        view: View,
        confirmed: Boolean,
        slideOffsetYPx: Float = 0f,
        onEnd: () -> Unit,
    ) {
        view.animate().cancel()
        val finished = AtomicBoolean(false)
        val finishOnce = {
            if (finished.compareAndSet(false, true)) {
                onEnd()
            }
        }
        val animator =
            if (confirmed) {
                view.animate()
                    .alpha(0f)
                    .scaleX(1.04f)
                    .scaleY(1.04f)
                    .setDuration(CONFIRM_DISMISS_DURATION_MS)
                    .setInterpolator(STANDARD_ACCELERATE)
            } else {
                view.animate()
                    .alpha(0f)
                    .scaleX(0.86f)
                    .scaleY(0.86f)
                    .translationY(slideOffsetYPx)
                    .setDuration(CANCEL_DISMISS_DURATION_MS)
                    .setInterpolator(EMPHASIZED_ACCELERATE)
            }
        animator
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        finishOnce()
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        finishOnce()
                    }
                },
            )
            .start()
    }

    enum class FeedbackKind {
        TAP,
        LONG_PRESS,
        DRAG,
    }

    /**
     * Precomputed per-click burst parameters matching React Bits' `Click Spark`
     * (pure radial `line` streaks with subtle organic randomness, no ring).
     */
    class ClickSparkBurst internal constructor(
        val angles: FloatArray,
        val distanceScales: FloatArray,
        val lengthScales: FloatArray,
    ) {
        val count: Int
            get() = angles.size

        companion object {
            fun create(
                kind: FeedbackKind,
                random: Random = Random.Default,
            ): ClickSparkBurst {
                val count =
                    when (kind) {
                        FeedbackKind.LONG_PRESS -> 10
                        FeedbackKind.DRAG -> 6
                        FeedbackKind.TAP -> 8
                    }
                val baseOffset = random.nextFloat() * (2f * PI.toFloat() / count)
                val step = (2f * PI.toFloat()) / count
                val maxAngleJitter = step * 0.14f
                val angles = FloatArray(count)
                val distScales = FloatArray(count)
                val lenScales = FloatArray(count)
                for (i in 0 until count) {
                    val angleJitter = (random.nextFloat() * 2f - 1f) * maxAngleJitter
                    angles[i] = baseOffset + step * i + angleJitter
                    distScales[i] = 0.90f + random.nextFloat() * 0.22f
                    lenScales[i] = 0.86f + random.nextFloat() * 0.28f
                }
                return ClickSparkBurst(angles, distScales, lenScales)
            }

            /**
             * Directional inward fan burst for edge double-tap sparks (`spreadDeg` centered on
             * [directionDeg] in Canvas coordinates: 0 = right, 90 = down, 180 = left, -90 = up).
             */
            fun createFan(
                count: Int = 7,
                directionDeg: Float,
                spreadDeg: Float = 152f,
                random: Random = Random.Default,
            ): ClickSparkBurst {
                val safeCount = count.coerceAtLeast(3)
                val halfSpreadRad = Math.toRadians((spreadDeg.coerceIn(30f, 360f) * 0.5f).toDouble()).toFloat()
                val centerRad = Math.toRadians(directionDeg.toDouble()).toFloat()
                val step = if (safeCount > 1) (halfSpreadRad * 2f) / (safeCount - 1) else 0f
                val maxJitter = step * 0.14f
                val angles = FloatArray(safeCount)
                val distScales = FloatArray(safeCount)
                val lenScales = FloatArray(safeCount)
                for (i in 0 until safeCount) {
                    val jitter = (random.nextFloat() * 2f - 1f) * maxJitter
                    angles[i] = centerRad - halfSpreadRad + step * i + jitter
                    distScales[i] = 0.88f + random.nextFloat() * 0.24f
                    lenScales[i] = 0.85f + random.nextFloat() * 0.30f
                }
                return ClickSparkBurst(angles, distScales, lenScales)
            }
        }
    }

    fun clickSparkDurationMs(kind: FeedbackKind): Long {
        return when (kind) {
            FeedbackKind.LONG_PRESS -> CLICK_SPARK_LONG_PRESS_DURATION_MS
            FeedbackKind.DRAG -> CLICK_SPARK_DRAG_DURATION_MS
            FeedbackKind.TAP -> CLICK_RIPPLE_DURATION_MS
        }
    }

    fun clickSparkOverlaySizeDp(kind: FeedbackKind): Float {
        return when (kind) {
            FeedbackKind.LONG_PRESS -> 100f
            FeedbackKind.DRAG -> 80f
            FeedbackKind.TAP -> 86f
        }
    }

    /**
     * Renders pure short-ray React Bits `Click Spark` radial burst in [baseColor] (matches the
     * pointer arrow's custom RGB color; zero ring / zero center dot). Zero per-frame allocations.
     */
    fun drawClickSpark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        maxCanvasRadius: Float,
        density: Float,
        progress: Float,
        baseColor: Int,
        kind: FeedbackKind,
        burst: ClickSparkBurst,
        sparkPaint: Paint,
    ) {
        val t = progress.coerceIn(0f, 1f)
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)

        val inv = 1f - t
        val travelEased = 1f - inv * inv * inv
        val sparkFade = (1f - ((t - 0.32f) / 0.68f).coerceIn(0f, 1f)).toDouble().pow(1.35).toFloat()

        val startR =
            when (kind) {
                FeedbackKind.LONG_PRESS -> 5.5f * density
                FeedbackKind.DRAG -> 4.5f * density
                FeedbackKind.TAP -> 4f * density
            }
        val targetEndR =
            when (kind) {
                FeedbackKind.LONG_PRESS -> 36f * density
                FeedbackKind.DRAG -> 25f * density
                FeedbackKind.TAP -> 30f * density
            }.coerceAtMost((maxCanvasRadius - 5f * density).coerceAtLeast(startR + 6f * density))
        val baseSparkLen =
            when (kind) {
                FeedbackKind.LONG_PRESS -> 13.5f * density
                FeedbackKind.DRAG -> 9.5f * density
                FeedbackKind.TAP -> 11.5f * density
            }
        val baseStrokeW =
            when (kind) {
                FeedbackKind.LONG_PRESS -> 2.4f * density
                FeedbackKind.DRAG -> 2.2f * density
                FeedbackKind.TAP -> 2.2f * density
            }

        val mainAlpha = (sparkFade * 248f).toInt().coerceIn(0, 248)
        if (mainAlpha <= 2) return
        val glowAlpha = (sparkFade * 64f).toInt().coerceIn(0, 64)
        val strokeW = baseStrokeW * (1f - 0.35f * t)
        val maxAllowedR = (maxCanvasRadius - strokeW).coerceAtLeast(startR)

        for (i in 0 until burst.count) {
            val angle = burst.angles[i]
            val cosA = cos(angle)
            val sinA = sin(angle)
            val dist =
                (startR + (targetEndR - startR) * travelEased * burst.distanceScales[i])
                    .coerceAtMost(maxAllowedR)
            val len = (baseSparkLen * (1f - travelEased) * burst.lengthScales[i]).coerceAtLeast(0f)
            val endR = (dist + len).coerceAtMost(maxAllowedR)
            if (endR - dist <= 0.4f) continue

            val x1 = cx + cosA * dist
            val y1 = cy + sinA * dist
            val x2 = cx + cosA * endR
            val y2 = cy + sinA * endR

            if (glowAlpha > 2) {
                sparkPaint.strokeWidth = strokeW * 2.1f
                sparkPaint.color = Color.argb(glowAlpha, r, g, b)
                canvas.drawLine(x1, y1, x2, y2, sparkPaint)
            }
            sparkPaint.strokeWidth = strokeW
            sparkPaint.color = Color.argb(mainAlpha, r, g, b)
            canvas.drawLine(x1, y1, x2, y2, sparkPaint)
        }
    }

    /**
     * Renders React Bits `StatusMark` progress/completion ring:
     * - Subtle circular backdrop tint (`fillOpacity = 0.06`, rising to `0.13` when done)
     * - Rotating 8-dash segmented track (`dashes = 8`, `spinDuration = 1100ms`)
     * - Crisp clockwise progress arc (`progress: 0..1`)
     * - In `done` mode, solid completed ring + animated 2-segment rounded checkmark (`doneProgress: 0..1`).
     */
    fun drawStatusMark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        strokeWidth: Float,
        baseColor: Int,
        alphaFactor: Float,
        progress: Float,
        nowMs: Long,
        done: Boolean,
        doneProgress: Float,
        arcRect: RectF,
        strokePaint: Paint,
        fillPaint: Paint,
        dashes: Int = STATUS_MARK_DASHES,
        fillOpacity: Float = 0.06f,
    ) {
        val alpha = alphaFactor.coerceIn(0f, 1f)
        if (alpha <= 0.004f || radius <= 1f) return
        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)

        val savedStrokeCap = strokePaint.strokeCap
        val savedStrokeJoin = strokePaint.strokeJoin
        val savedStrokeWidth = strokePaint.strokeWidth
        val savedStrokeColor = strokePaint.color
        val savedFillColor = fillPaint.color

        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeJoin = Paint.Join.ROUND
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        // Subtle tinted inner disc (`fillOpacity`)
        val effectiveFillOpacity = if (done) (fillOpacity + 0.08f * doneProgress.coerceIn(0f, 1f)) else fillOpacity
        val fillAlpha = (effectiveFillOpacity * 255f * alpha).toInt().coerceIn(0, 64)
        if (fillAlpha > 0) {
            fillPaint.color = Color.argb(fillAlpha, r, g, b)
            canvas.drawCircle(cx, cy, radius, fillPaint)
        }

        if (!done) {
            // Rotating segmented 8-dash ring (`dashes = 8`, `spinDuration = 1100ms`)
            val dashCount = dashes.coerceAtLeast(4)
            val stepDeg = 360f / dashCount
            val dashSweep = stepDeg * 0.50f
            val spinDeg = ((nowMs % STATUS_MARK_SPIN_DURATION_MS).toFloat() / STATUS_MARK_SPIN_DURATION_MS) * 360f
            strokePaint.strokeWidth = strokeWidth
            strokePaint.color = Color.argb((84f * alpha).toInt().coerceIn(0, 84), r, g, b)
            for (i in 0 until dashCount) {
                val startAngle = -90f + spinDeg + i * stepDeg
                canvas.drawArc(arcRect, startAngle, dashSweep, false, strokePaint)
            }

            // Solid determinate progress arc sweeping clockwise from top
            val clampedProgress = progress.coerceIn(0f, 1f)
            if (clampedProgress > 0.005f) {
                strokePaint.color = Color.argb((245f * alpha).toInt().coerceIn(0, 245), r, g, b)
                canvas.drawArc(arcRect, -90f, 360f * clampedProgress, false, strokePaint)
            }
        } else {
            val dp = doneProgress.coerceIn(0f, 1f)
            // Solid completed ring
            strokePaint.strokeWidth = strokeWidth
            strokePaint.color = Color.argb((250f * alpha).toInt().coerceIn(0, 250), r, g, b)
            canvas.drawCircle(cx, cy, radius, strokePaint)

            // Animated checkmark drawn cleanly in 2 segments over `doneProgress`
            val checkEased = 1f - (1f - dp) * (1f - dp)
            val p0x = cx - radius * 0.34f
            val p0y = cy + radius * 0.02f
            val p1x = cx - radius * 0.09f
            val p1y = cy + radius * 0.27f
            val p2x = cx + radius * 0.37f
            val p2y = cy - radius * 0.23f

            strokePaint.strokeWidth = strokeWidth * 1.05f
            strokePaint.color = Color.argb((255f * alpha).toInt().coerceIn(0, 255), r, g, b)
            val leg1Split = 0.38f
            if (checkEased > 0.01f) {
                val t1 = (checkEased / leg1Split).coerceIn(0f, 1f)
                val end1x = p0x + (p1x - p0x) * t1
                val end1y = p0y + (p1y - p0y) * t1
                canvas.drawLine(p0x, p0y, end1x, end1y, strokePaint)
            }
            if (checkEased > leg1Split) {
                val t2 = ((checkEased - leg1Split) / (1f - leg1Split)).coerceIn(0f, 1f)
                val end2x = p1x + (p2x - p1x) * t2
                val end2y = p1y + (p2y - p1y) * t2
                canvas.drawLine(p1x, p1y, end2x, end2y, strokePaint)
            }
        }

        strokePaint.strokeCap = savedStrokeCap
        strokePaint.strokeJoin = savedStrokeJoin
        strokePaint.strokeWidth = savedStrokeWidth
        strokePaint.color = savedStrokeColor
        fillPaint.color = savedFillColor
    }

    fun showClickRipple(
        context: Context,
        centerX: Float,
        centerY: Float,
        baseColor: Int,
        kind: FeedbackKind = FeedbackKind.TAP,
    ) {
        ClickRippleOverlay(context, centerX, centerY, baseColor, kind).show()
    }

    private class ClickRippleOverlay(
        private val context: Context,
        centerX: Float,
        centerY: Float,
        private val baseColor: Int,
        private val kind: FeedbackKind,
    ) {
        private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val sizePx =
            (clickSparkOverlaySizeDp(kind) * context.resources.displayMetrics.density).toInt()
        private val view = RippleView(context, baseColor, kind)
        private var shown = false
        private var animator: ValueAnimator? = null

        private val params =
            WindowManager.LayoutParams(
                sizePx,
                sizePx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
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
            runCatching {
                windowManager.addView(view, params)
                shown = true
            }.onFailure {
                DebugLog.info("click ripple failed: ${it.message}")
                return
            }

            animator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = clickSparkDurationMs(kind)
                    interpolator = LinearInterpolator()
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
            if (!shown) return
            runCatching { windowManager.removeView(view) }
            shown = false
            animator = null
        }

        private class RippleView(
            context: Context,
            private val baseColor: Int,
            private val kind: FeedbackKind,
        ) : View(context) {
            var progress = 0f
            private val burst = ClickSparkBurst.create(kind)

            private val sparkPaint =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                drawClickSpark(
                    canvas = canvas,
                    cx = width / 2f,
                    cy = height / 2f,
                    maxCanvasRadius = minOf(width, height) / 2f,
                    density = resources.displayMetrics.density,
                    progress = progress,
                    baseColor = baseColor,
                    kind = kind,
                    burst = burst,
                    sparkPaint = sparkPaint,
                )
            }
        }
    }
}
