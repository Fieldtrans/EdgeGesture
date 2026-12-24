package com.example.edgegesture.automation

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.TextView
import java.util.concurrent.atomic.AtomicBoolean

/** Passive system overlay: it cannot receive focus or steal a recorded touch. */
internal class AutomationIndicator(private val context: Context, private val onFailure: (Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var view: TextView? = null
    private var revision = 0

    fun show(
        sessionToken: Int,
        status: () -> String,
    ) {
        main.post {
            remove()
            val token = ++revision
            try {
                val density = context.resources.displayMetrics.density
                val label =
                    TextView(context).apply {
                        text = status()
                        textSize = 12f
                        setTextColor(Color.WHITE)
                        setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
                        background =
                            GradientDrawable().apply {
                                setColor(Color.rgb(46, 49, 46))
                                cornerRadius = 24 * density
                            }
                    }
                val params =
                    WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        // TYPE_MAGNIFICATION_OVERLAY (2027), same trusted system surface as OneHandPointer.
                        2027,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                        PixelFormat.TRANSLUCENT,
                    ).apply {
                        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        y = (40 * density).toInt()
                        setTitle("EdgeGesture automation")
                    }
                context.getSystemService(WindowManager::class.java).addView(label, params)
                view = label
                label.alpha = 0f
                label.scaleX = 0.92f
                label.scaleY = 0.92f
                label.translationY = -12f * density
                label.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setDuration(APPEAR_DURATION_MS)
                    .setInterpolator(EMPHASIZED_DECELERATE)
                    .setListener(null)
                    .start()

                fun update() {
                    if (token != revision || view == null) return
                    label.text = status()
                    main.postDelayed({ update() }, 400)
                }
                update()
            } catch (_: Throwable) {
                remove()
                onFailure(sessionToken)
            }
        }
    }

    fun hide() {
        main.post {
            ++revision
            main.removeCallbacksAndMessages(null)
            val current = view ?: return@post
            view = null
            current.animate().cancel()
            val removed = AtomicBoolean(false)
            val removeOnce = {
                if (removed.compareAndSet(false, true)) {
                    runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(current) }
                }
            }
            current.animate()
                .alpha(0f)
                .scaleX(1.03f)
                .scaleY(1.03f)
                .setDuration(DISMISS_DURATION_MS)
                .setInterpolator(STANDARD_ACCELERATE)
                .setListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            removeOnce()
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            removeOnce()
                        }
                    },
                )
                .start()
        }
    }

    private fun remove() {
        main.removeCallbacksAndMessages(null)
        view?.let {
            it.animate().cancel()
            runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(it) }
        }
        view = null
    }

    private companion object {
        const val APPEAR_DURATION_MS = 170L
        const val DISMISS_DURATION_MS = 130L
        val EMPHASIZED_DECELERATE = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
        val STANDARD_ACCELERATE = PathInterpolator(0.3f, 0f, 1f, 1f)
    }
}
