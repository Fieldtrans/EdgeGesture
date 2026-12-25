package com.example.edgegesture

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.lang.ref.WeakReference

/**
 * Unified haptic engine aligned with Android / Google haptics design guidelines:
 * - API 30+: Primitive compositions (PRIMITIVE_CLICK / TICK / LOW_TICK / THUD)
 * - API 29+: Predefined hardware effects (EFFECT_CLICK / HEAVY_CLICK / DOUBLE_CLICK / TICK)
 * - API 26–28: Tuned short one-shot waveforms
 * - API 33+: Dispatched with VibrationAttributes.USAGE_TOUCH
 */
object HapticEngine {
    enum class HapticCue {
        GESTURE_START,
        ACTION_CONFIRM,
        TAP_CONFIRM,
        HOTSPOT_ENTER,
        THRESHOLD_TICK,
        CANCEL,
    }

    enum class HapticTier {
        COMPOSITION,
        PREDEFINED,
        ONESHOT,
    }

    data class OneShotSpec(
        val durationMs: Long,
        val amplitude: Int,
    )

    private const val RATE_LIMIT_MS = 28L
    private const val HOTSPOT_DOUBLE_DELAY_MS = 32

    @Volatile private var cachedContextRef: WeakReference<Context>? = null

    @Volatile private var cachedVibrator: Vibrator? = null

    @Volatile private var lastRateLimitedAtMs: Long = 0L

    fun perform(
        context: Context,
        cue: HapticCue,
    ) {
        if (!RuntimeGestureConfig.hapticFeedbackEnabled) return
        if (shouldRateLimit(cue)) return

        runCatching {
            val vibrator = obtainVibrator(context) ?: return
            if (!vibrator.hasVibrator()) return
            val effect = createEffect(vibrator, cue)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
                vibrator.vibrate(effect, attrs)
            } else {
                vibrator.vibrate(effect)
            }
        }
    }

    private fun shouldRateLimit(cue: HapticCue): Boolean {
        if (cue != HapticCue.THRESHOLD_TICK && cue != HapticCue.HOTSPOT_ENTER) return false
        val now = SystemClock.uptimeMillis()
        if (isRateLimited(now, lastRateLimitedAtMs)) return true
        lastRateLimitedAtMs = now
        return false
    }

    internal fun isRateLimited(
        nowMs: Long,
        lastTriggeredMs: Long,
    ): Boolean {
        return lastTriggeredMs > 0L && (nowMs - lastTriggeredMs) in 0L until RATE_LIMIT_MS
    }

    private fun obtainVibrator(context: Context): Vibrator? {
        val appContext = context.applicationContext ?: context
        if (cachedContextRef?.get() !== appContext) {
            cachedContextRef = WeakReference(appContext)
            cachedVibrator =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
        }
        return cachedVibrator
    }

    internal fun selectTier(
        sdkInt: Int,
        compositionSupported: Boolean,
    ): HapticTier {
        return when {
            sdkInt >= Build.VERSION_CODES.R && compositionSupported -> HapticTier.COMPOSITION
            sdkInt >= Build.VERSION_CODES.Q -> HapticTier.PREDEFINED
            else -> HapticTier.ONESHOT
        }
    }

    internal fun oneShotSpec(cue: HapticCue): OneShotSpec {
        return when (cue) {
            HapticCue.GESTURE_START -> OneShotSpec(12L, 150)
            HapticCue.ACTION_CONFIRM -> OneShotSpec(16L, 200)
            HapticCue.TAP_CONFIRM -> OneShotSpec(12L, 170)
            HapticCue.HOTSPOT_ENTER -> OneShotSpec(10L, 140)
            HapticCue.THRESHOLD_TICK -> OneShotSpec(7L, 85)
            HapticCue.CANCEL -> OneShotSpec(9L, 100)
        }
    }

    internal fun predefinedEffectId(cue: HapticCue): Int {
        return when (cue) {
            HapticCue.GESTURE_START,
            HapticCue.TAP_CONFIRM,
            -> VibrationEffect.EFFECT_CLICK
            HapticCue.ACTION_CONFIRM -> VibrationEffect.EFFECT_HEAVY_CLICK
            HapticCue.HOTSPOT_ENTER -> VibrationEffect.EFFECT_DOUBLE_CLICK
            HapticCue.THRESHOLD_TICK,
            HapticCue.CANCEL,
            -> VibrationEffect.EFFECT_TICK
        }
    }

    private fun createEffect(
        vibrator: Vibrator,
        cue: HapticCue,
    ): VibrationEffect {
        val sdkInt = Build.VERSION.SDK_INT
        val composition = if (sdkInt >= Build.VERSION_CODES.R) buildComposition(vibrator, cue) else null
        return when (selectTier(sdkInt, composition != null)) {
            HapticTier.COMPOSITION -> composition!!
            HapticTier.PREDEFINED -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    VibrationEffect.createPredefined(predefinedEffectId(cue))
                } else {
                    createOneShot(cue)
                }
            }
            HapticTier.ONESHOT -> createOneShot(cue)
        }
    }

    private fun createOneShot(cue: HapticCue): VibrationEffect {
        val spec = oneShotSpec(cue)
        return VibrationEffect.createOneShot(spec.durationMs, spec.amplitude)
    }

    private fun buildComposition(
        vibrator: Vibrator,
        cue: HapticCue,
    ): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val isSOrHigher = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return when (cue) {
            HapticCue.GESTURE_START -> {
                if (!vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) return null
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.75f)
                    .compose()
            }
            HapticCue.ACTION_CONFIRM -> {
                if (!vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) return null
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f)
                    .compose()
            }
            HapticCue.TAP_CONFIRM -> {
                if (!vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) return null
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                    .compose()
            }
            HapticCue.HOTSPOT_ENTER -> {
                if (!vibrator.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                    )
                ) {
                    return null
                }
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.80f, HOTSPOT_DOUBLE_DELAY_MS)
                    .compose()
            }
            HapticCue.THRESHOLD_TICK -> {
                if (isSOrHigher && vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.55f)
                        .compose()
                } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f)
                        .compose()
                } else {
                    null
                }
            }
            HapticCue.CANCEL -> {
                if (isSOrHigher && vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)) {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.60f)
                        .compose()
                } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                    VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.35f)
                        .compose()
                } else {
                    null
                }
            }
        }
    }
}
