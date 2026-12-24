package com.example.edgegesture

import android.os.VibrationEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticEngineTest {
    @Test
    fun selectTierMatchesAndroidApiLevels() {
        assertEquals(HapticEngine.HapticTier.COMPOSITION, HapticEngine.selectTier(sdkInt = 34, compositionSupported = true))
        assertEquals(HapticEngine.HapticTier.COMPOSITION, HapticEngine.selectTier(sdkInt = 30, compositionSupported = true))
        assertEquals(HapticEngine.HapticTier.PREDEFINED, HapticEngine.selectTier(sdkInt = 30, compositionSupported = false))
        assertEquals(HapticEngine.HapticTier.PREDEFINED, HapticEngine.selectTier(sdkInt = 29, compositionSupported = true))
        assertEquals(HapticEngine.HapticTier.ONESHOT, HapticEngine.selectTier(sdkInt = 28, compositionSupported = false))
        assertEquals(HapticEngine.HapticTier.ONESHOT, HapticEngine.selectTier(sdkInt = 26, compositionSupported = false))
    }

    @Test
    fun allCuesHaveDistinctTunedOneShotSpecsWithinSafeBounds() {
        HapticEngine.HapticCue.entries.forEach { cue ->
            val spec = HapticEngine.oneShotSpec(cue)
            assertTrue("duration out of bounds for $cue: ${spec.durationMs}", spec.durationMs in 5L..20L)
            assertTrue("amplitude out of bounds for $cue: ${spec.amplitude}", spec.amplitude in 50..255)
        }
        assertTrue(
            HapticEngine.oneShotSpec(HapticEngine.HapticCue.ACTION_CONFIRM).amplitude >
                HapticEngine.oneShotSpec(HapticEngine.HapticCue.THRESHOLD_TICK).amplitude,
        )
    }

    @Test
    fun predefinedEffectsMapToExpectedConstants() {
        assertEquals(VibrationEffect.EFFECT_CLICK, HapticEngine.predefinedEffectId(HapticEngine.HapticCue.GESTURE_START))
        assertEquals(VibrationEffect.EFFECT_CLICK, HapticEngine.predefinedEffectId(HapticEngine.HapticCue.TAP_CONFIRM))
        assertEquals(VibrationEffect.EFFECT_HEAVY_CLICK, HapticEngine.predefinedEffectId(HapticEngine.HapticCue.ACTION_CONFIRM))
        assertEquals(VibrationEffect.EFFECT_DOUBLE_CLICK, HapticEngine.predefinedEffectId(HapticEngine.HapticCue.HOTSPOT_ENTER))
        assertEquals(VibrationEffect.EFFECT_TICK, HapticEngine.predefinedEffectId(HapticEngine.HapticCue.THRESHOLD_TICK))
        assertEquals(VibrationEffect.EFFECT_TICK, HapticEngine.predefinedEffectId(HapticEngine.HapticCue.CANCEL))
    }
}
