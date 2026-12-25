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
        every { prefs.contains(any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_BLOCKED_PACKAGES,
                GestureConfig.zoneActionKey("left", "top", "swipe_up"),
                GestureConfig.zoneActionKey("left", "mid", "swipe_up"),
                -> true
                else -> false
            }
        }
        every { prefs.getBoolean(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_ENABLED,
                GestureConfig.KEY_PAUSE_IN_LANDSCAPE,
                GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS,
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED,
                -> true
                else -> secondArg()
            }
        }
        every { prefs.getInt(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP -> 999
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT -> -10
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT -> 150
                GestureConfig.KEY_POINTER_TOUCH_AREA_DP -> 1
                GestureConfig.KEY_POINTER_DWELL_MS -> 100
                GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT -> 70
                GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT -> 20
                GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT -> -5
                GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT -> 120
                else -> secondArg()
            }
        }
        every { prefs.getString(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_NOTIFICATION_SHADE_MODE -> "invalid_mode"
                GestureConfig.KEY_POINTER_DWELL_MODE -> "invalid_dwell"
                GestureConfig.KEY_BLOCKED_PACKAGES -> "com.game.test,android,com.example.edgegesture"
                GestureConfig.actionKey("left", "swipe_up") -> GestureConfig.ACTION_BACK
                GestureConfig.actionKey("right", "swipe_up") -> GestureConfig.ACTION_POWER_MENU
                GestureConfig.actionKey("right", "double_click") -> GestureConfig.ACTION_ONE_HAND_TAP
                GestureConfig.zoneActionKey("left", "top", "swipe_up") -> GestureConfig.ACTION_QUICK_SETTINGS
                GestureConfig.zoneActionKey("left", "mid", "swipe_up") -> "automation:run_42"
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
        assertEquals(GestureConfig.DEFAULT_POINTER_DWELL_MODE, RuntimeGestureConfig.pointerDwellMode)
        assertEquals(GestureConfig.POINTER_DWELL_MIN_MS, RuntimeGestureConfig.pointerDwellMs)
        assertTrue(RuntimeGestureConfig.pauseInLandscape)
        assertEquals(setOf("com.game.test"), RuntimeGestureConfig.blockedPackages)
        assertEquals(20 to 70, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.LEFT))
        assertEquals(0 to 100, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.RIGHT))
        assertEquals(GestureConfig.ACTION_BACK, RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "swipe_up"))
        assertEquals(GestureConfig.ACTION_NONE, RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, "swipe_up"))
        assertEquals(GestureConfig.ACTION_NONE, RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, "double_click"))
        assertEquals(
            GestureConfig.ACTION_QUICK_SETTINGS,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "top", "swipe_up"),
        )
        assertEquals(
            "automation:run_42",
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "mid", "swipe_up"),
        )
        // Missing zone key falls back to base action
        assertEquals(
            GestureConfig.ACTION_BACK,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "bottom", "swipe_up"),
        )
        assertTrue(RuntimeGestureConfig.hasAnyActionFor(EdgeGestureDetector.Edge.LEFT, "swipe_up"))
        assertEquals(false, RuntimeGestureConfig.hasAnyActionFor(EdgeGestureDetector.Edge.RIGHT, "swipe_up"))
    }
}
