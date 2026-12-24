package com.example.edgegesture.ui.haptics

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * Compose UI haptic helper using platform View haptic constants (Android 14+ TOGGLE / SEGMENT ticks).
 */
class AppHaptics(
    private val view: View,
    private val enabled: () -> Boolean,
) {
    private var lastTickAtMs: Long = 0L

    fun toggle(
        checked: Boolean,
        force: Boolean = false,
    ) {
        if (!force && !enabled()) return
        val constant =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                if (checked) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
            } else {
                if (checked) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.CLOCK_TICK
            }
        view.performHapticFeedback(constant)
    }

    fun sliderTick() {
        if (!enabled()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastTickAtMs < SLIDER_TICK_INTERVAL_MS) return
        lastTickAtMs = now
        val constant =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        view.performHapticFeedback(constant)
    }

    fun click() {
        if (!enabled()) return
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    fun press() {
        if (!enabled()) return
        val constant =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        view.performHapticFeedback(constant)
    }

    fun longPress() {
        if (!enabled()) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun confirm() {
        if (!enabled()) return
        val constant =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        view.performHapticFeedback(constant)
    }

    fun reject() {
        if (!enabled()) return
        val constant =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        view.performHapticFeedback(constant)
    }

    private companion object {
        const val SLIDER_TICK_INTERVAL_MS = 28L
    }
}

val LocalAppHaptics = staticCompositionLocalOf<AppHaptics?> { null }

@Composable
fun rememberAppHaptics(enabled: Boolean): AppHaptics {
    val view = LocalView.current
    val enabledState = rememberUpdatedState(enabled)
    return remember(view) {
        AppHaptics(view = view, enabled = { enabledState.value })
    }
}
