package com.example.edgegesture

import android.content.res.Configuration
import android.os.IBinder
import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneGuardTest {
    @Test
    fun parseBlockedPackages_splitsFiltersAndExcludesSystemSelf() {
        val raw =
            """
            com.zeta.game, com.alpha.video
            android
            com.example.edgegesture
            invalid
            ab
            com.bad..pkg
            com.bad.pkg.
            .com.bad.pkg
            com.has space.pkg
            com.ok_1.app_2,com.zeta.game
            a.b
            """.trimIndent()
        val parsed = SceneGuard.parseBlockedPackages(raw)
        assertEquals(
            listOf("a.b", "com.alpha.video", "com.ok_1.app_2", "com.zeta.game"),
            parsed.toList(),
        )
    }

    @Test
    fun parseBlockedPackages_handlesNullAndBlank() {
        assertTrue(SceneGuard.parseBlockedPackages(null).isEmpty())
        assertTrue(SceneGuard.parseBlockedPackages("").isEmpty())
        assertTrue(SceneGuard.parseBlockedPackages(" , \n , ").isEmpty())
    }

    @Test
    fun parseBlockedPackages_enforcesMaxLength200() {
        val prefix = "com.test."
        val valid200 = prefix + "a".repeat(200 - prefix.length)
        val tooLong201 = prefix + "b".repeat(201 - prefix.length)
        val parsed = SceneGuard.parseBlockedPackages("$valid200,$tooLong201")
        assertEquals(setOf(valid200), parsed)
    }

    @Test
    fun serializeBlockedPackages_sortsAndFilters() {
        val serialized =
            SceneGuard.serializeBlockedPackages(
                setOf("com.zeta.app", "com.alpha.app", "android", "com.example.edgegesture", "bad"),
            )
        assertEquals("com.alpha.app,com.zeta.app", serialized)
        assertEquals("", SceneGuard.serializeBlockedPackages(emptySet()))
    }

    @Test
    fun isLandscapeDisplay_detectsRotationOrOrientation() {
        assertTrue(SceneGuard.isLandscapeDisplay(Surface.ROTATION_90, Configuration.ORIENTATION_PORTRAIT))
        assertTrue(SceneGuard.isLandscapeDisplay(Surface.ROTATION_270, Configuration.ORIENTATION_PORTRAIT))
        assertTrue(SceneGuard.isLandscapeDisplay(Surface.ROTATION_0, Configuration.ORIENTATION_LANDSCAPE))
        assertFalse(SceneGuard.isLandscapeDisplay(Surface.ROTATION_0, Configuration.ORIENTATION_PORTRAIT))
        assertFalse(SceneGuard.isLandscapeDisplay(Surface.ROTATION_180, Configuration.ORIENTATION_PORTRAIT))
    }

    @Test
    fun gestureConfig_allActionKeysIncludesBaseAndZoneKeys() {
        val keys = GestureConfig.allActionKeys()
        // 2 side edges * 5 gestures = 10 base; 2 * 3 * 5 = 30 side zone; 3 bottom zones * 3 bottom gestures = 9
        assertEquals(49, keys.size)
        assertTrue("action_left_swipe_up" in keys)
        assertTrue("action_left_swipe_down" in keys)
        assertTrue("action_left_swipe_in" in keys)
        assertTrue("action_right_double_click" in keys)
        assertTrue("action_right_long_press" in keys)
        assertTrue("action_left_top_swipe_up" in keys)
        assertTrue("action_right_bottom_double_click" in keys)
        assertTrue("action_left_mid_swipe_in" in keys)
        assertTrue("action_right_top_long_press" in keys)
        assertTrue("action_bottom_left_swipe_up" in keys)
        assertTrue("action_bottom_mid_double_click" in keys)
        assertTrue("action_bottom_right_long_press" in keys)
    }

    @Test
    fun imeWindowVisVisible_checksVisibleFlagBit() {
        assertFalse(SceneGuard.isImeWindowVisVisible(0))
        assertFalse(SceneGuard.isImeWindowVisVisible(0x1))
        assertTrue(SceneGuard.isImeWindowVisVisible(0x2))
        assertTrue(SceneGuard.isImeWindowVisVisible(0x3))
    }

    @Test
    fun extractImeVisFromArgs_supportsAndroid8Through17Signatures() {
        val binder = io.mockk.mockk<IBinder>()

        // Android 8-9: (IBinder token, int vis, int backDisposition, boolean showImeSwitcher)
        val api27 =
            SceneGuard.extractImeVisFromArgs(
                arrayOf(
                    IBinder::class.java,
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Boolean::class.javaPrimitiveType!!,
                ),
                arrayOf(binder, 0x3, 0, true),
            )
        assertEquals(0 to 0x3, api27)

        // Android 10-13: (int displayId, IBinder token, int vis, int backDisposition, boolean showImeSwitcher)
        val api30 =
            SceneGuard.extractImeVisFromArgs(
                arrayOf(
                    Int::class.javaPrimitiveType!!,
                    IBinder::class.java,
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Boolean::class.javaPrimitiveType!!,
                ),
                arrayOf(0, binder, 0x2, 0, false),
            )
        assertEquals(0 to 0x2, api30)

        // Android 14-17: (int displayId, int vis, int backDisposition, boolean showImeSwitcher)
        val api37 =
            SceneGuard.extractImeVisFromArgs(
                arrayOf(
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Boolean::class.javaPrimitiveType!!,
                ),
                arrayOf(2, 0x2, 0, true),
            )
        assertEquals(2 to 0x2, api37)
    }

    @Test
    fun updateAccessibilityKeyboardVisible_returnsTrueOnlyOnStateChange() {
        SceneGuard.resetKeyboardStateForTests()
        assertFalse(SceneGuard.updateAccessibilityKeyboardVisible(false))
        assertTrue(SceneGuard.updateAccessibilityKeyboardVisible(true))
        assertFalse(SceneGuard.updateAccessibilityKeyboardVisible(true))
        assertTrue(SceneGuard.updateAccessibilityKeyboardVisible(false))
        SceneGuard.resetKeyboardStateForTests()
    }
}
