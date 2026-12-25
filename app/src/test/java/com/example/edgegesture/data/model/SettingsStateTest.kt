package com.example.edgegesture.data.model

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
}
