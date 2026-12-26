package com.example.edgegesture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import com.example.edgegesture.compat.VersionCompat
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared Material 3 motion tokens and overlay transition helpers reused by
 * [AccessibilityPointerController], [com.example.edgegesture.automation.AccessibilityAutomationRunner],
 * and [com.example.edgegesture.automation.AutomationRecorderOverlay].
 */
object OverlayMotion {
    const val APPEAR_DURATION_MS = 170L
    const val CONFIRM_DISMISS_DURATION_MS = 130L
    const val CANCEL_DISMISS_DURATION_MS = 140L
    const val CLICK_RIPPLE_DURATION_MS = 180L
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
            (
                when (kind) {
                    FeedbackKind.LONG_PRESS -> 88f
                    FeedbackKind.DRAG -> 68f
                    FeedbackKind.TAP -> 72f
                } * context.resources.displayMetrics.density
            ).toInt()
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
                    duration =
                        when (kind) {
                            FeedbackKind.LONG_PRESS -> 240L
                            FeedbackKind.DRAG -> 180L
                            FeedbackKind.TAP -> CLICK_RIPPLE_DURATION_MS
                        }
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
                val density = resources.displayMetrics.density
                val cx = width / 2f
                val cy = height / 2f
                val eased = progress.coerceIn(0f, 1f)
                val maxR = minOf(width, height) / 2f
                val r = Color.red(baseColor)
                val g = Color.green(baseColor)
                val b = Color.blue(baseColor)

                when (kind) {
                    FeedbackKind.TAP -> {
                        val alpha = ((1f - eased) * 210).toInt().coerceIn(0, 210)
                        val minRadius = 8f * density
                        val ringRadius = minRadius + (maxR - minRadius) * eased
                        val dotRadius = 4f * density * (1f - eased * 0.45f)
                        ringPaint.color = Color.argb(alpha, r, g, b)
                        ringPaint.strokeWidth = 2.2f * density
                        dotPaint.color = Color.argb((alpha * 0.55f).toInt(), r, g, b)
                        canvas.drawCircle(cx, cy, ringRadius, ringPaint)
                        canvas.drawCircle(cx, cy, dotRadius, dotPaint)
                    }

                    FeedbackKind.LONG_PRESS -> {
                        val t1 = eased
                        val r1 = 10f * density + (maxR - 10f * density) * t1
                        ringPaint.strokeWidth = 2.6f * density * (1f - t1 * 0.35f)
                        ringPaint.color = Color.argb(((1f - t1) * 225).toInt().coerceIn(0, 225), r, g, b)
                        canvas.drawCircle(cx, cy, r1, ringPaint)

                        val t2 = ((eased - 0.24f) / 0.76f).coerceIn(0f, 1f)
                        if (t2 > 0.01f) {
                            val r2 = 8f * density + (maxR * 0.84f - 8f * density) * t2
                            ringPaint.strokeWidth = 2.0f * density * (1f - t2 * 0.4f)
                            ringPaint.color = Color.argb(((1f - t2) * 210).toInt().coerceIn(0, 210), r, g, b)
                            canvas.drawCircle(cx, cy, r2, ringPaint)
                        }
                        val dotAlpha = ((1f - eased) * 140).toInt().coerceIn(0, 140)
                        dotPaint.color = Color.argb(dotAlpha, r, g, b)
                        canvas.drawCircle(cx, cy, 5f * density * (1f - eased * 0.3f), dotPaint)
                    }

                    FeedbackKind.DRAG -> {
                        val snapAlpha = ((1f - eased) * 230).toInt().coerceIn(0, 230)
                        val snapRadius = 14f * density + (maxR - 14f * density) * (1f - (1f - eased) * (1f - eased)) * 0.75f
                        ringPaint.strokeWidth = 3f * density * (1f - eased * 0.55f)
                        ringPaint.color = Color.argb(snapAlpha, r, g, b)
                        canvas.drawCircle(cx, cy, snapRadius, ringPaint)
                        val flashAlpha = ((1f - eased * 1.4f).coerceIn(0f, 1f) * 150).toInt()
                        if (flashAlpha > 0) {
                            dotPaint.color = Color.argb(flashAlpha, r, g, b)
                            canvas.drawCircle(cx, cy, 8f * density * (1f - eased * 0.5f), dotPaint)
                        }
                    }
                }
            }
        }
    }
}
