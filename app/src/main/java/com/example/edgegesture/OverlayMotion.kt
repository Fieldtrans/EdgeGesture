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

    fun showClickRipple(
        context: Context,
        centerX: Float,
        centerY: Float,
        baseColor: Int,
    ) {
        ClickRippleOverlay(context, centerX, centerY, baseColor).show()
    }

    private class ClickRippleOverlay(
        private val context: Context,
        centerX: Float,
        centerY: Float,
        private val baseColor: Int,
    ) {
        private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        private val sizePx = (72f * context.resources.displayMetrics.density).toInt()
        private val view = RippleView(context, baseColor)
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
                    duration = CLICK_RIPPLE_DURATION_MS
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

        private class RippleView(context: Context, private val baseColor: Int) : View(context) {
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
                val alpha = ((1f - eased) * 210).toInt().coerceIn(0, 210)
                val minRadius = 8f * density
                val ringRadius = minRadius + (minOf(width, height) / 2f - minRadius) * eased
                val dotRadius = 4f * density * (1f - eased * 0.45f)

                ringPaint.color = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                ringPaint.strokeWidth = 2.2f * density
                dotPaint.color = Color.argb((alpha * 0.55f).toInt(), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))

                canvas.drawCircle(cx, cy, ringRadius, ringPaint)
                canvas.drawCircle(cx, cy, dotRadius, dotPaint)
            }
        }
    }
}
