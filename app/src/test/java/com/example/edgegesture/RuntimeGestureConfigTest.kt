package com.example.edgegesture

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeGestureConfigTest {
    @Test
    fun updateFromPreferencesClampsRangesAndSanitizesActions() {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.getBoolean(GestureConfig.KEY_ENABLED, any()) } returns true
        every { prefs.getInt(GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP, any()) } returns 999
        every { prefs.getInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT, any()) } returns -10
        every { prefs.getInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT, any()) } returns 150
        every { prefs.getInt(GestureConfig.KEY_POINTER_TOUCH_AREA_DP, any()) } returns 1
        every { prefs.getInt(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP -> 999
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT -> -10
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT -> 150
                GestureConfig.KEY_POINTER_TOUCH_AREA_DP -> 1
                else -> secondArg()
            }
        }
        every { prefs.getString(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_NOTIFICATION_SHADE_MODE -> "invalid_mode"
                GestureConfig.actionKey("left", "swipe_up") -> GestureConfig.ACTION_BACK
                else -> secondArg()
            }
        }

        RuntimeGestureConfig.updateFromPreferences(prefs)

        assertTrue(RuntimeGestureConfig.enabled)
        assertEquals(GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP, RuntimeGestureConfig.notificationTopEdgeDp)
        assertEquals(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, RuntimeGestureConfig.notificationHotspotStartPercent)
        assertEquals(GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT, RuntimeGestureConfig.notificationHotspotEndPercent)
        assertEquals(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, RuntimeGestureConfig.pointerTouchAreaDp)
        assertEquals(GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE, RuntimeGestureConfig.notificationShadeMode)
        assertEquals(GestureConfig.ACTION_NONE, RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "swipe_up"))
    }
}
