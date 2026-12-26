package com.example.edgegesture

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SavedConfigBroadcasterTest {
    @Test
    fun `direct boot uses device preferences when credential storage is locked`() {
        val context = mockk<Context>()
        val device = mockk<Context>()
        val prefs = mockk<SharedPreferences>()
        every { context.createDeviceProtectedStorageContext() } returns device
        every { device.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE) } returns prefs
        every { context.getSharedPreferences(any(), any()) } throws IllegalStateException("User locked")
        every { prefs.contains(GestureConfig.KEY_ENABLED) } returns true
        assertSame(prefs, SavedConfigBroadcaster.chooseConfigPrefs(context))
    }

    @Test
    fun `newer device config wins over stale credential config`() {
        val context = mockk<Context>()
        val device = mockk<Context>()
        val devicePrefs = mockk<SharedPreferences>()
        val credentialPrefs = mockk<SharedPreferences>()
        every { context.createDeviceProtectedStorageContext() } returns device
        every { device.getSharedPreferences(any(), any()) } returns devicePrefs
        every { context.getSharedPreferences(any(), any()) } returns credentialPrefs
        every { devicePrefs.contains(GestureConfig.KEY_ENABLED) } returns true
        every { credentialPrefs.contains(GestureConfig.KEY_ENABLED) } returns true
        every { devicePrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L) } returns 200L
        every { credentialPrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L) } returns 100L
        assertSame(devicePrefs, SavedConfigBroadcaster.chooseConfigPrefs(context))
    }

    @Test
    fun `copyConfigToEditor copies flags timestamps and zone actions`() {
        val sourceValues =
            mutableMapOf<String, Any?>(
                GestureConfig.KEY_CONFIG_UPDATED_AT to 123456L,
                GestureConfig.KEY_ENABLED to true,
                GestureConfig.KEY_SWIPE_GESTURES_ENABLED to true,
                GestureConfig.KEY_DOUBLE_TAP_ENABLED to false,
                GestureConfig.KEY_PAUSE_ON_KEYBOARD to true,
                GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS to 450,
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED to true,
                GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_ONE_HAND_TAP,
                GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_RECENTS,
                GestureConfig.actionKey("left", GestureConfig.GESTURE_LONG_PRESS) to GestureConfig.ACTION_SCREENSHOT,
            )
        val written = mutableMapOf<String, Any?>()

        val source = mockk<SharedPreferences>(relaxed = true)
        every { source.contains(any()) } answers { sourceValues.containsKey(firstArg()) }
        every { source.getBoolean(any(), any()) } answers {
            sourceValues[firstArg()] as? Boolean ?: secondArg()
        }
        every { source.getInt(any(), any()) } answers {
            sourceValues[firstArg()] as? Int ?: secondArg()
        }
        every { source.getLong(any(), any()) } answers {
            sourceValues[firstArg()] as? Long ?: secondArg()
        }
        every { source.getString(any(), any()) } answers {
            sourceValues[firstArg()] as? String ?: secondArg()
        }

        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { editor.putBoolean(any(), any()) } answers {
            written[firstArg()] = secondArg<Boolean>()
            editor
        }
        every { editor.putInt(any(), any()) } answers {
            written[firstArg()] = secondArg<Int>()
            editor
        }
        every { editor.putLong(any(), any()) } answers {
            written[firstArg()] = secondArg<Long>()
            editor
        }
        every { editor.putString(any(), any()) } answers {
            written[firstArg()] = secondArg<String?>()
            editor
        }

        val resolvedAt = SavedConfigBroadcaster.copyConfigToEditor(source, editor, fallbackUpdatedAt = 999L)

        assertEquals(123456L, resolvedAt)
        assertEquals(123456L, written[GestureConfig.KEY_CONFIG_UPDATED_AT])
        assertEquals(true, written[GestureConfig.KEY_ENABLED])
        assertEquals(true, written[GestureConfig.KEY_SWIPE_GESTURES_ENABLED])
        assertEquals(false, written[GestureConfig.KEY_DOUBLE_TAP_ENABLED])
        assertEquals(true, written[GestureConfig.KEY_PAUSE_ON_KEYBOARD])
        assertEquals(450, written[GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS])
        assertEquals(true, written[GestureConfig.KEY_ZONE_ACTIONS_ENABLED])
        assertEquals(
            GestureConfig.ACTION_ONE_HAND_TAP,
            written[GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_UP)],
        )
        assertEquals(
            GestureConfig.ACTION_RECENTS,
            written[GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_SWIPE_UP)],
        )
        assertEquals(
            GestureConfig.ACTION_ONE_HAND_TAP,
            written[GestureConfig.zoneActionKey("right", "mid", GestureConfig.GESTURE_SWIPE_UP)],
        )
        assertEquals(
            GestureConfig.ACTION_SCREENSHOT,
            written[GestureConfig.actionKey("left", GestureConfig.GESTURE_LONG_PRESS)],
        )
    }

    @Test
    fun `fresh install keeps swipe and double tap disabled`() {
        val prefs = mockPrefs(emptyMap())
        assertEquals(false, GestureConfig.resolveSwipeGesturesEnabled(prefs))
        assertEquals(false, GestureConfig.resolveDoubleTapEnabled(prefs))
    }

    @Test
    fun `legacy v1_4_2 upgrade restores swipe and double tap when actions are configured`() {
        val prefs =
            mockPrefs(
                mapOf(
                    GestureConfig.KEY_ENABLED to true,
                    GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_ONE_HAND_TAP,
                    GestureConfig.actionKey("right", GestureConfig.GESTURE_DOUBLE_CLICK) to GestureConfig.ACTION_RECENTS,
                ),
            )
        assertEquals(true, GestureConfig.resolveSwipeGesturesEnabled(prefs))
        assertEquals(true, GestureConfig.resolveDoubleTapEnabled(prefs))
    }

    @Test
    fun `legacy v2 config with both flags false migrates configured actions once`() {
        val prefs =
            mockPrefs(
                mapOf(
                    GestureConfig.KEY_CONFIG_SCHEMA_VERSION to 2,
                    GestureConfig.KEY_ENABLED to true,
                    GestureConfig.KEY_SWIPE_GESTURES_ENABLED to false,
                    GestureConfig.KEY_DOUBLE_TAP_ENABLED to false,
                    GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_DOWN) to GestureConfig.ACTION_RECENTS,
                    GestureConfig.actionKey("left", GestureConfig.GESTURE_DOUBLE_CLICK) to GestureConfig.ACTION_RECENTS,
                ),
            )
        assertEquals(true, GestureConfig.resolveSwipeGesturesEnabled(prefs))
        assertEquals(true, GestureConfig.resolveDoubleTapEnabled(prefs))
    }

    @Test
    fun `schema v3 respects explicit user disable choices`() {
        val prefs =
            mockPrefs(
                mapOf(
                    GestureConfig.KEY_CONFIG_SCHEMA_VERSION to GestureConfig.CURRENT_CONFIG_SCHEMA_VERSION,
                    GestureConfig.KEY_ENABLED to true,
                    GestureConfig.KEY_SWIPE_GESTURES_ENABLED to false,
                    GestureConfig.KEY_DOUBLE_TAP_ENABLED to false,
                    GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_UP) to GestureConfig.ACTION_ONE_HAND_TAP,
                    GestureConfig.actionKey("right", GestureConfig.GESTURE_DOUBLE_CLICK) to GestureConfig.ACTION_RECENTS,
                ),
            )
        assertEquals(false, GestureConfig.resolveSwipeGesturesEnabled(prefs))
        assertEquals(false, GestureConfig.resolveDoubleTapEnabled(prefs))
    }

    private fun mockPrefs(values: Map<String, Any?>): SharedPreferences {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.contains(any()) } answers { values.containsKey(firstArg()) }
        every { prefs.getBoolean(any(), any()) } answers { values[firstArg()] as? Boolean ?: secondArg() }
        every { prefs.getInt(any(), any()) } answers { values[firstArg()] as? Int ?: secondArg() }
        every { prefs.getLong(any(), any()) } answers { values[firstArg()] as? Long ?: secondArg() }
        every { prefs.getString(any(), any()) } answers { values[firstArg()] as? String ?: secondArg() }
        return prefs
    }
}
