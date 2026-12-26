package com.example.edgegesture

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RuntimeGestureConfigTest {
    private var prevEnabled: Boolean = false
    private var prevNotificationShadeMode: String = GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE
    private var prevNotificationTopEdgeDp: Int = GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP
    private var prevNotificationHotspotStartPercent: Int = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT
    private var prevNotificationHotspotEndPercent: Int = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT
    private var prevPointerTouchAreaDp: Int = GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP
    private var prevPointerDwellMode: String = GestureConfig.DEFAULT_POINTER_DWELL_MODE
    private var prevPointerDwellMs: Int = GestureConfig.DEFAULT_POINTER_DWELL_MS
    private var prevPauseInLandscape: Boolean = false
    private var prevPauseOnKeyboard: Boolean = false
    private var prevBlockedPackages: Set<String> = emptySet()
    private var prevIndependentEdgeRegions: Boolean = false
    private var prevLeftTriggerStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT
    private var prevLeftTriggerEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT
    private var prevRightTriggerStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT
    private var prevRightTriggerEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT
    private var prevZoneActionsEnabled: Boolean = false
    private var prevLeftSwipeGesturesEnabled: Boolean = false
    private var prevRightSwipeGesturesEnabled: Boolean = false
    private var prevLeftDoubleTapEnabled: Boolean = false
    private var prevRightDoubleTapEnabled: Boolean = false
    private var prevBottomEdgeEnabled: Boolean = false
    private var prevLongPressTimeoutMs: Int = GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS
    private val prevActions = mutableMapOf<String, String>()

    @Before
    fun saveConfig() {
        prevEnabled = RuntimeGestureConfig.enabled
        prevNotificationShadeMode = RuntimeGestureConfig.notificationShadeMode
        prevNotificationTopEdgeDp = RuntimeGestureConfig.notificationTopEdgeDp
        prevNotificationHotspotStartPercent = RuntimeGestureConfig.notificationHotspotStartPercent
        prevNotificationHotspotEndPercent = RuntimeGestureConfig.notificationHotspotEndPercent
        prevPointerTouchAreaDp = RuntimeGestureConfig.pointerTouchAreaDp
        prevPointerDwellMode = RuntimeGestureConfig.pointerDwellMode
        prevPointerDwellMs = RuntimeGestureConfig.pointerDwellMs
        prevPauseInLandscape = RuntimeGestureConfig.pauseInLandscape
        prevPauseOnKeyboard = RuntimeGestureConfig.pauseOnKeyboard
        prevBlockedPackages = RuntimeGestureConfig.blockedPackages
        prevIndependentEdgeRegions = RuntimeGestureConfig.independentEdgeRegions
        prevLeftTriggerStartPercent = RuntimeGestureConfig.leftTriggerStartPercent
        prevLeftTriggerEndPercent = RuntimeGestureConfig.leftTriggerEndPercent
        prevRightTriggerStartPercent = RuntimeGestureConfig.rightTriggerStartPercent
        prevRightTriggerEndPercent = RuntimeGestureConfig.rightTriggerEndPercent
        prevZoneActionsEnabled = RuntimeGestureConfig.zoneActionsEnabled
        prevLeftSwipeGesturesEnabled = RuntimeGestureConfig.leftSwipeGesturesEnabled
        prevRightSwipeGesturesEnabled = RuntimeGestureConfig.rightSwipeGesturesEnabled
        prevLeftDoubleTapEnabled = RuntimeGestureConfig.leftDoubleTapEnabled
        prevRightDoubleTapEnabled = RuntimeGestureConfig.rightDoubleTapEnabled
        prevBottomEdgeEnabled = RuntimeGestureConfig.bottomEdgeEnabled
        prevLongPressTimeoutMs = RuntimeGestureConfig.longPressTimeoutMs
        prevActions.clear()
        GestureConfig.edges.forEach { edgeName ->
            val edge = EdgeGestureDetector.Edge.valueOf(edgeName.uppercase())
            GestureConfig.gestures.forEach { gesture ->
                prevActions[GestureConfig.actionKey(edgeName, gesture)] =
                    RuntimeGestureConfig.rawActionFor(edge, gesture)
                GestureConfig.zones.forEach { zone ->
                    prevActions[GestureConfig.zoneActionKey(edgeName, zone, gesture)] =
                        RuntimeGestureConfig.rawActionFor(edge, zone, gesture)
                }
            }
        }
        GestureConfig.bottomZones.forEach { zone ->
            GestureConfig.bottomGestures.forEach { gesture ->
                prevActions[GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)] =
                    RuntimeGestureConfig.rawActionFor(EdgeGestureDetector.Edge.BOTTOM, zone, gesture)
            }
        }
    }

    @After
    fun restoreConfig() {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.contains(any()) } answers {
            val key = firstArg<String>()
            key == GestureConfig.KEY_BLOCKED_PACKAGES || key in prevActions
        }
        every { prefs.getBoolean(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_ENABLED -> prevEnabled
                GestureConfig.KEY_PAUSE_IN_LANDSCAPE -> prevPauseInLandscape
                GestureConfig.KEY_PAUSE_ON_KEYBOARD -> prevPauseOnKeyboard
                GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS -> prevIndependentEdgeRegions
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED -> prevZoneActionsEnabled
                GestureConfig.KEY_SWIPE_GESTURES_ENABLED -> prevLeftSwipeGesturesEnabled || prevRightSwipeGesturesEnabled
                GestureConfig.KEY_DOUBLE_TAP_ENABLED -> prevLeftDoubleTapEnabled || prevRightDoubleTapEnabled
                GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED -> prevLeftSwipeGesturesEnabled
                GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED -> prevRightSwipeGesturesEnabled
                GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED -> prevLeftDoubleTapEnabled
                GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED -> prevRightDoubleTapEnabled
                GestureConfig.KEY_BOTTOM_EDGE_ENABLED -> prevBottomEdgeEnabled
                else -> secondArg()
            }
        }
        every { prefs.getInt(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP -> prevNotificationTopEdgeDp
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT -> prevNotificationHotspotStartPercent
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT -> prevNotificationHotspotEndPercent
                GestureConfig.KEY_POINTER_TOUCH_AREA_DP -> prevPointerTouchAreaDp
                GestureConfig.KEY_POINTER_DWELL_MS -> prevPointerDwellMs
                GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS -> prevLongPressTimeoutMs
                GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT -> prevLeftTriggerStartPercent
                GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT -> prevLeftTriggerEndPercent
                GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT -> prevRightTriggerStartPercent
                GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT -> prevRightTriggerEndPercent
                else -> secondArg()
            }
        }
        every { prefs.getString(any(), any()) } answers {
            val key = firstArg<String>()
            when (key) {
                GestureConfig.KEY_NOTIFICATION_SHADE_MODE -> prevNotificationShadeMode
                GestureConfig.KEY_POINTER_DWELL_MODE -> prevPointerDwellMode
                GestureConfig.KEY_BLOCKED_PACKAGES -> prevBlockedPackages.joinToString(",")
                else -> prevActions[key] ?: secondArg()
            }
        }
        RuntimeGestureConfig.updateFromPreferences(prefs)
        RuntimeGestureConfig.blockedPackages = prevBlockedPackages
    }

    private fun <T> withZoneEnabled(block: () -> T): T {
        val saved = RuntimeGestureConfig.zoneActionsEnabled
        RuntimeGestureConfig.zoneActionsEnabled = true
        return try {
            block()
        } finally {
            RuntimeGestureConfig.zoneActionsEnabled = saved
        }
    }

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
                GestureConfig.KEY_PAUSE_ON_KEYBOARD,
                GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS,
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED,
                GestureConfig.KEY_SWIPE_GESTURES_ENABLED,
                GestureConfig.KEY_DOUBLE_TAP_ENABLED,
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
                GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS -> 9999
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
                GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_DOWN) -> GestureConfig.ACTION_HOME
                GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_IN) -> GestureConfig.ACTION_LAST_APP
                GestureConfig.actionKey("left", GestureConfig.GESTURE_LONG_PRESS) -> GestureConfig.ACTION_SCREENSHOT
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
        assertEquals(GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS, RuntimeGestureConfig.longPressTimeoutMs)
        assertEquals(
            GestureConfig.ACTION_HOME,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_DOWN),
        )
        assertEquals(
            GestureConfig.ACTION_LAST_APP,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_IN),
        )
        assertEquals(
            GestureConfig.ACTION_SCREENSHOT,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_LONG_PRESS),
        )
        assertTrue(RuntimeGestureConfig.pauseInLandscape)
        assertTrue(RuntimeGestureConfig.pauseOnKeyboard)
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

    @Test
    fun featureSwitchesGateSwipeAndDoubleTapWithoutErasingSavedActions() {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        val actions =
            mapOf(
                GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_BACK,
                GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_DOWN) to GestureConfig.ACTION_HOME,
                GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_IN) to GestureConfig.ACTION_LAST_APP,
                GestureConfig.actionKey("left", GestureConfig.GESTURE_DOUBLE_CLICK) to GestureConfig.ACTION_RECENTS,
                GestureConfig.actionKey("left", GestureConfig.GESTURE_LONG_PRESS) to GestureConfig.ACTION_SCREENSHOT,
            )
        every { prefs.contains(any()) } answers { firstArg<String>() in actions }
        every { prefs.getBoolean(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_SWIPE_GESTURES_ENABLED -> false
                GestureConfig.KEY_DOUBLE_TAP_ENABLED -> false
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED -> false
                else -> secondArg()
            }
        }
        every { prefs.getInt(any(), any()) } answers { secondArg() }
        every { prefs.getString(any(), any()) } answers { actions[firstArg<String>()] ?: secondArg() }

        RuntimeGestureConfig.updateFromPreferences(prefs)
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_DOWN),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_IN),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_DOUBLE_CLICK),
        )
        assertEquals(
            GestureConfig.ACTION_SCREENSHOT,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_LONG_PRESS),
        )

        RuntimeGestureConfig.swipeGesturesEnabled = true
        RuntimeGestureConfig.doubleTapEnabled = true
        assertEquals(
            GestureConfig.ACTION_BACK,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_HOME,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_DOWN),
        )
        assertEquals(
            GestureConfig.ACTION_LAST_APP,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_IN),
        )
        assertEquals(
            GestureConfig.ACTION_RECENTS,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_DOUBLE_CLICK),
        )
    }

    @Test
    fun allEdgesReportNoActionWhenEveryGestureIsSetToNone() {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.contains(any()) } returns false
        every { prefs.getBoolean(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_ENABLED,
                GestureConfig.KEY_SWIPE_GESTURES_ENABLED,
                GestureConfig.KEY_DOUBLE_TAP_ENABLED,
                -> true
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED -> false
                else -> secondArg()
            }
        }
        every { prefs.getInt(any(), any()) } answers { secondArg() }
        every { prefs.getString(any(), any()) } answers {
            val key = firstArg<String>()
            if (key.startsWith("action_")) GestureConfig.ACTION_NONE else secondArg()
        }

        RuntimeGestureConfig.updateFromPreferences(prefs)

        assertFalse(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.LEFT))
        assertFalse(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.RIGHT))
    }

    @Test
    fun perEdgeFeatureSwitchesGateLeftAndRightIndependently() {
        val actions =
            mapOf(
                GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_BACK,
                GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_HOME,
                GestureConfig.actionKey("left", GestureConfig.GESTURE_DOUBLE_CLICK) to GestureConfig.ACTION_RECENTS,
                GestureConfig.actionKey("right", GestureConfig.GESTURE_DOUBLE_CLICK) to GestureConfig.ACTION_LAST_APP,
            )
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.contains(any()) } answers {
            val key = firstArg<String>()
            key in actions ||
                key == GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED ||
                key == GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED ||
                key == GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED ||
                key == GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED
        }
        every { prefs.getBoolean(any(), any()) } answers {
            when (firstArg<String>()) {
                GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED -> false
                GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED -> true
                GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED -> true
                GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED -> false
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED -> false
                else -> secondArg()
            }
        }
        every { prefs.getInt(any(), any()) } answers { secondArg() }
        every { prefs.getString(any(), any()) } answers { actions[firstArg<String>()] ?: secondArg() }

        RuntimeGestureConfig.updateFromPreferences(prefs)

        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_HOME,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_RECENTS,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_DOUBLE_CLICK),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, GestureConfig.GESTURE_DOUBLE_CLICK),
        )
        assertTrue(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.LEFT))
        assertTrue(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.RIGHT))

        RuntimeGestureConfig.leftDoubleTapEnabled = false
        assertFalse(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.LEFT))
        assertTrue(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.RIGHT))
    }

    @Test
    fun bottomEdgeDefaultsAndSwitchGateLeftMidRightZones() {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.contains(any()) } returns false
        every { prefs.getBoolean(any(), any()) } answers { secondArg() }
        every { prefs.getInt(any(), any()) } answers { secondArg() }
        every { prefs.getString(any(), any()) } answers { secondArg() }

        RuntimeGestureConfig.bottomEdgeEnabled = false
        RuntimeGestureConfig.updateFromPreferences(prefs)
        assertFalse(RuntimeGestureConfig.bottomEdgeEnabled)
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_ONE_HAND_TAP,
            RuntimeGestureConfig.rawActionFor(EdgeGestureDetector.Edge.BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.rawActionFor(EdgeGestureDetector.Edge.BOTTOM, "mid", GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.rawActionFor(EdgeGestureDetector.Edge.BOTTOM, "right", GestureConfig.GESTURE_SWIPE_UP),
        )

        RuntimeGestureConfig.bottomEdgeEnabled = true
        assertEquals(
            GestureConfig.ACTION_ONE_HAND_TAP,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "mid", GestureConfig.GESTURE_SWIPE_UP),
        )
    }
}
