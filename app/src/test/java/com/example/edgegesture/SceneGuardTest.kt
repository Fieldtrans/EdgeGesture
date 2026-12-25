package com.example.edgegesture

import android.content.res.Configuration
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
        // 2 edges * 2 gestures = 4 base keys; 2 edges * 3 zones * 2 gestures = 12 zone keys
        assertEquals(16, keys.size)
        assertTrue("action_left_swipe_up" in keys)
        assertTrue("action_right_double_click" in keys)
        assertTrue("action_left_top_swipe_up" in keys)
        assertTrue("action_right_bottom_double_click" in keys)
    }
}
