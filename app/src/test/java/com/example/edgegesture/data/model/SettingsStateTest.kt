package com.example.edgegesture.data.model

import com.example.edgegesture.GestureConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SettingsStateTest {
    @Test
    fun `default state has correct values`() {
        val state = SettingsState.default()
        assertEquals(false, state.enabled)
        assertEquals(72, state.pointerRadiusDp)
        assertEquals(130, state.pointerCurve)
        assertEquals(true, state.hapticFeedbackEnabled)
        assertEquals(false, state.pauseOnKeyboard)
        assertEquals(false, state.swipeGesturesEnabled)
        assertEquals(false, state.doubleTapEnabled)
        assertEquals(false, state.verboseLogging)
    }

    @Test
    fun `toJsonString contains all fields`() {
        val json = SettingsState.default().toJsonString()
        assertTrue(json.contains("schemaVersion"))
        assertTrue(json.contains("EdgeGesture"))
        assertTrue(json.contains("pointerRadiusDp"))
        assertTrue(json.contains("hapticFeedbackEnabled"))
    }

    @Test
    fun `fromJsonString roundtrip preserves values`() {
        val original =
            SettingsState.default().copy(
                enabled = true,
                pointerSensitivity = 150,
                hapticFeedbackEnabled = false,
            )
        val json = original.toJsonString()
        val restored = SettingsState.fromJsonString(json)
        assertEquals(original.enabled, restored.enabled)
        assertEquals(original.pointerSensitivity, restored.pointerSensitivity)
        assertEquals(original.hapticFeedbackEnabled, restored.hapticFeedbackEnabled)
    }

    @Test
    fun `withRecommendedValues resets to defaults`() {
        val custom = SettingsState.default().copy(pointerSensitivity = 180)
        val reset = custom.withRecommendedValues()
        assertEquals(100, reset.pointerSensitivity)
    }

    @Test
    fun `fromJsonString rejects invalid schema version`() {
        val invalidJson = """{"schemaVersion": 99, "app": "EdgeGesture"}"""
        try {
            SettingsState.fromJsonString(invalidJson)
            fail("Should throw on unsupported schema version")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("schema") == true || e.message?.contains("Schema") == true)
        }
    }

    @Test
    fun `fromJsonString preserves full UI slider bounds for radius and margin`() {
        val original =
            SettingsState.default().copy(
                pointerRadiusDp = 320,
                pointerMarginDp = 48,
            )
        val restored = SettingsState.fromJsonString(original.toJsonString())
        assertEquals(320, restored.pointerRadiusDp)
        assertEquals(48, restored.pointerMarginDp)
    }

    @Test
    fun `fromJsonString normalizes inverted trigger and hotspot ranges`() {
        val original =
            SettingsState.default().copy(
                triggerRegionStartPercent = 85,
                triggerRegionEndPercent = 20,
                notificationHotspotStartPercent = 90,
                notificationHotspotEndPercent = 10,
            )
        val restored = SettingsState.fromJsonString(original.toJsonString())
        assertEquals(20, restored.triggerRegionStartPercent)
        assertEquals(85, restored.triggerRegionEndPercent)
        assertEquals(10, restored.notificationHotspotStartPercent)
        assertEquals(90, restored.notificationHotspotEndPercent)
    }

    @Test
    fun `fromJsonString strips UTF-8 BOM and whitespace`() {
        val original = SettingsState.default().copy(enabled = true, edgeWidthDp = 24)
        val bomJson = "\uFEFF  \n" + original.toJsonString() + "\n  "
        val restored = SettingsState.fromJsonString(bomJson)
        assertEquals(true, restored.enabled)
        assertEquals(24, restored.edgeWidthDp)
    }

    @Test
    fun `fromJsonString rejects blank and malformed JSON`() {
        for (bad in listOf("", "   ", "\uFEFF", "{not valid json")) {
            try {
                SettingsState.fromJsonString(bad)
                fail("Should throw for input: '$bad'")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun `fromJsonString rejects foreign app identifier`() {
        val json = """{"schemaVersion": 1, "app": "OtherApp"}"""
        try {
            SettingsState.fromJsonString(json)
            fail("Should throw on foreign app identifier")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("app") == true)
        }
    }

    @Test
    fun `fromJsonString handles explicit JSON null fields safely`() {
        val json =
            """
            {
              "schemaVersion": 1,
              "app": null,
              "pointerControlStyle": null,
              "notificationShadeMode": null,
              "actionByKey": {
                "action_left_swipe_up": null,
                "action_right_double_click": "invalid_action"
              }
            }
            """.trimIndent()
        val restored = SettingsState.fromJsonString(json)
        val defaults = SettingsState.default()
        assertEquals(defaults.pointerControlStyle, restored.pointerControlStyle)
        assertEquals(defaults.notificationShadeMode, restored.notificationShadeMode)
        assertEquals(defaults.actionByKey["action_left_swipe_up"], restored.actionByKey["action_left_swipe_up"])
        assertEquals(defaults.actionByKey["action_right_double_click"], restored.actionByKey["action_right_double_click"])
    }

    @Test
    fun `fromJsonString supports legacy actions object and clamps out-of-range numbers`() {
        val json =
            """
            {
              "schemaVersion": 1,
              "edgeWidthDp": 999,
              "swipeDistanceDp": -50,
              "swipeAngleDegrees": 180,
              "pointerColorRed": 300,
              "pointerColorGreen": -10,
              "pointerControlStyle": "unknown_style",
              "actions": {
                "action_left_swipe_up": "none",
                "action_right_double_click": "one_hand_tap"
              }
            }
            """.trimIndent()
        val restored = SettingsState.fromJsonString(json)
        assertEquals(32, restored.edgeWidthDp)
        assertEquals(20, restored.swipeDistanceDp)
        assertEquals(85, restored.swipeAngleDegrees)
        assertEquals(255, restored.pointerColorRed)
        assertEquals(0, restored.pointerColorGreen)
        assertEquals(SettingsState.default().pointerControlStyle, restored.pointerControlStyle)
        assertEquals("none", restored.actionByKey["action_left_swipe_up"])
        // one_hand_tap is invalid for double_click -> sanitized to none
        assertEquals("none", restored.actionByKey["action_right_double_click"])
    }

    @Test
    fun `pointerColor clamps out-of-range RGB components`() {
        val state =
            SettingsState.default().copy(
                pointerColorRed = 500,
                pointerColorGreen = -20,
                pointerColorBlue = 128,
            )
        val color = state.pointerColor
        assertEquals(1f, color.red, 0.001f)
        assertEquals(0f, color.green, 0.001f)
        assertEquals(128f / 255f, color.blue, 0.001f)
    }

    @Test
    fun `roundtrip preserves extended track A B C fields and zone automation actions`() {
        val base = SettingsState.default()
        val updatedActions =
            base.actionByKey.toMutableMap().apply {
                put("action_left_swipe_up", "automation:task_01")
                put("action_left_top_swipe_up", GestureConfig.ACTION_QUICK_SETTINGS)
                put("action_right_bottom_double_click", "automation:task_02")
                put("action_right_mid_double_click", GestureConfig.ACTION_LOCK_SCREEN)
                put("action_left_swipe_down", GestureConfig.ACTION_NOTIFICATIONS)
                put("action_left_swipe_in", GestureConfig.ACTION_BACK)
                put("action_right_long_press", GestureConfig.ACTION_SCREENSHOT)
            }
        val original =
            base.copy(
                actionByKey = updatedActions,
                pointerDwellMode = GestureConfig.POINTER_DWELL_LONG_PRESS,
                pointerDwellMs = 680,
                pauseInLandscape = true,
                pauseOnKeyboard = true,
                swipeGesturesEnabled = true,
                doubleTapEnabled = true,
                verboseLogging = true,
                blockedPackages = setOf("com.game.alpha", "com.video.beta"),
                independentEdgeRegions = true,
                leftTriggerStartPercent = 15,
                leftTriggerEndPercent = 65,
                rightTriggerStartPercent = 30,
                rightTriggerEndPercent = 90,
                zoneActionsEnabled = true,
                longPressTimeoutMs = 520,
            )
        val json = original.toJsonString()
        val restored = SettingsState.fromJsonString(json)

        assertEquals(GestureConfig.POINTER_DWELL_LONG_PRESS, restored.pointerDwellMode)
        assertEquals(680, restored.pointerDwellMs)
        assertEquals(true, restored.pauseInLandscape)
        assertEquals(true, restored.pauseOnKeyboard)
        assertEquals(true, restored.swipeGesturesEnabled)
        assertEquals(true, restored.doubleTapEnabled)
        assertEquals(true, restored.verboseLogging)
        assertEquals(setOf("com.game.alpha", "com.video.beta"), restored.blockedPackages)
        assertEquals(true, restored.independentEdgeRegions)
        assertEquals(15, restored.leftTriggerStartPercent)
        assertEquals(65, restored.leftTriggerEndPercent)
        assertEquals(30, restored.rightTriggerStartPercent)
        assertEquals(90, restored.rightTriggerEndPercent)
        assertEquals(true, restored.zoneActionsEnabled)
        assertEquals(520, restored.longPressTimeoutMs)
        assertEquals("automation:task_01", restored.actionByKey["action_left_swipe_up"])
        assertEquals(GestureConfig.ACTION_QUICK_SETTINGS, restored.actionByKey["action_left_top_swipe_up"])
        assertEquals("automation:task_02", restored.actionByKey["action_right_bottom_double_click"])
        assertEquals(GestureConfig.ACTION_LOCK_SCREEN, restored.actionByKey["action_right_mid_double_click"])
        assertEquals(GestureConfig.ACTION_NOTIFICATIONS, restored.actionByKey["action_left_swipe_down"])
        assertEquals(GestureConfig.ACTION_BACK, restored.actionByKey["action_left_swipe_in"])
        assertEquals(GestureConfig.ACTION_SCREENSHOT, restored.actionByKey["action_right_long_press"])
    }

    @Test
    fun `fromJsonString sanitizes extended fields and invalid automation ids`() {
        val json =
            """
            {
              "schemaVersion": 1,
              "pointerDwellMode": "bad_mode",
              "pointerDwellMs": 9999,
              "longPressTimeoutMs": 50,
              "blockedPackages": ["com.valid.app", "android", "com.example.edgegesture", "bad"],
              "leftTriggerStartPercent": 80,
              "leftTriggerEndPercent": 20,
              "rightTriggerStartPercent": -10,
              "rightTriggerEndPercent": 150,
              "actionByKey": {
                "action_left_swipe_up": "automation:has space",
                "action_left_top_swipe_up": "back",
                "action_right_top_double_click": "one_hand_tap"
              }
            }
            """.trimIndent()
        val restored = SettingsState.fromJsonString(json)

        assertEquals(GestureConfig.DEFAULT_POINTER_DWELL_MODE, restored.pointerDwellMode)
        assertEquals(GestureConfig.POINTER_DWELL_MAX_MS, restored.pointerDwellMs)
        assertEquals(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, restored.longPressTimeoutMs)
        assertEquals(setOf("com.valid.app"), restored.blockedPackages)
        assertEquals(20, restored.leftTriggerStartPercent)
        assertEquals(80, restored.leftTriggerEndPercent)
        assertEquals(0, restored.rightTriggerStartPercent)
        assertEquals(100, restored.rightTriggerEndPercent)
        assertEquals(GestureConfig.ACTION_ONE_HAND_TAP, restored.actionByKey["action_left_swipe_up"])
        assertEquals(GestureConfig.ACTION_BACK, restored.actionByKey["action_left_top_swipe_up"])
        assertEquals(GestureConfig.ACTION_NONE, restored.actionByKey["action_right_top_double_click"])
    }

    @Test
    fun `fromJsonString falls back missing zone actions to base action`() {
        val json =
            """
            {
              "schemaVersion": 1,
              "actionByKey": {
                "action_left_swipe_up": "screenshot",
                "action_right_double_click": "last_app"
              }
            }
            """.trimIndent()
        val restored = SettingsState.fromJsonString(json)

        assertEquals(GestureConfig.ACTION_SCREENSHOT, restored.actionByKey["action_left_top_swipe_up"])
        assertEquals(GestureConfig.ACTION_SCREENSHOT, restored.actionByKey["action_left_mid_swipe_up"])
        assertEquals(GestureConfig.ACTION_SCREENSHOT, restored.actionByKey["action_left_bottom_swipe_up"])
        assertEquals(GestureConfig.ACTION_LAST_APP, restored.actionByKey["action_right_top_double_click"])
        assertEquals(GestureConfig.ACTION_LAST_APP, restored.actionByKey["action_right_mid_double_click"])
        assertEquals(GestureConfig.ACTION_LAST_APP, restored.actionByKey["action_right_bottom_double_click"])
    }

    @Test
    fun `automation task action validation enforces prefix length and characters`() {
        assertEquals(true, GestureConfig.isAutomationTaskAction("automation:abc-123"))
        assertEquals(true, GestureConfig.isAutomationTaskAction("automation:" + "a".repeat(80)))
        assertEquals(false, GestureConfig.isAutomationTaskAction("automation:"))
        assertEquals(false, GestureConfig.isAutomationTaskAction("automation:" + "a".repeat(81)))
        assertEquals(false, GestureConfig.isAutomationTaskAction("automation:bad id"))
        assertEquals(false, GestureConfig.isAutomationTaskAction("automation:bad\nid"))
        assertEquals(false, GestureConfig.isAutomationTaskAction("other:abc"))
    }

    @Test
    fun `legacy json infers feature toggles only from explicit non-none actions`() {
        val minimal = SettingsState.fromJsonString("""{"schemaVersion": 1}""")
        assertEquals(false, minimal.swipeGesturesEnabled)
        assertEquals(false, minimal.doubleTapEnabled)
        assertEquals(false, minimal.pauseOnKeyboard)

        val allNone =
            SettingsState.fromJsonString(
                """
                {
                  "schemaVersion": 1,
                  "actionByKey": {
                    "action_left_swipe_up": "none",
                    "action_right_double_click": "none"
                  }
                }
                """.trimIndent(),
            )
        assertEquals(false, allNone.swipeGesturesEnabled)
        assertEquals(false, allNone.doubleTapEnabled)

        val legacyActive =
            SettingsState.fromJsonString(
                """
                {
                  "schemaVersion": 1,
                  "actionByKey": {
                    "action_left_swipe_up": "recents",
                    "action_right_double_click": "back"
                  }
                }
                """.trimIndent(),
            )
        assertEquals(true, legacyActive.swipeGesturesEnabled)
        assertEquals(true, legacyActive.doubleTapEnabled)
    }
}
