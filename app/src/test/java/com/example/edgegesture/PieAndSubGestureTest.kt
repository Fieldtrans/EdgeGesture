package com.example.edgegesture

import com.example.edgegesture.data.model.SettingsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PieAndSubGestureTest {
    @Test
    fun appActionValidationRejectsMalformedPackages() {
        assertTrue(isAppAction(appAction("com.tencent.mm")))
        assertTrue(isAppAction("app:org.example.app_1"))
        assertEquals("com.tencent.mm", extractAppPackage("app:com.tencent.mm"))

        assertFalse(isAppAction("app:"))
        assertFalse(isAppAction("app:nodot"))
        assertFalse(isAppAction("app:.leading.dot"))
        assertFalse(isAppAction("app:trailing.dot."))
        assertFalse(isAppAction("app:bad..dots"))
        assertFalse(isAppAction("app:bad space.pkg"))
        assertNull(extractAppPackage("back"))
    }

    @Test
    fun sanitizeSlotActionPreventsRecursion() {
        assertEquals(GestureConfig.ACTION_NONE, sanitizeSlotAction(ACTION_PIE_MENU, allowPie = false))
        assertEquals(ACTION_PIE_MENU, sanitizeSlotAction(ACTION_PIE_MENU, allowPie = true))
        assertEquals(GestureConfig.ACTION_NONE, sanitizeSlotAction(ACTION_SUB_GESTURE, allowSubGesture = false))
        assertEquals(ACTION_SUB_GESTURE, sanitizeSlotAction(ACTION_SUB_GESTURE, allowSubGesture = true))
        assertEquals("app:com.android.settings", sanitizeSlotAction("app:com.android.settings"))
        assertEquals("automation:daily_1", sanitizeSlotAction("automation:daily_1"))
        assertEquals(GestureConfig.ACTION_NONE, sanitizeSlotAction("unknown_action"))
    }

    @Test
    fun pieMenuConfigSanitizesAndRoundTripsJson() {
        val raw =
            PieMenuConfig(
                slots =
                    listOf(
                        PieSlot(appAction("com.android.settings"), "  Settings  "),
                        PieSlot(ACTION_PIE_MENU, "Recursive"),
                        PieSlot(GestureConfig.ACTION_HOME, "Home"),
                        PieSlot(GestureConfig.ACTION_RECENTS, "Recents"),
                    ),
                backgroundColor = 0x12345678,
                highlightColor = 0x00146C43,
                panelAlpha = 30,
                outerRadiusDp = 999,
                innerRadiusDp = 10,
                useDynamicM3 = false,
                pinSizeDp = 99,
            )
        val restored = PieMenuConfig.fromJsonString(raw.toJsonString())
        assertEquals(4, restored.slots.size)
        assertEquals("app:com.android.settings", restored.slots[0].action)
        assertEquals("Settings", restored.slots[0].label)
        assertEquals(GestureConfig.ACTION_NONE, restored.slots[1].action)
        assertEquals(0xFF345678.toInt(), restored.backgroundColor)
        assertEquals(0xFF146C43.toInt(), restored.highlightColor)
        assertEquals(PieMenuConfig.MIN_PANEL_ALPHA, restored.panelAlpha)
        assertEquals(PieMenuConfig.MAX_OUTER_RADIUS_DP, restored.outerRadiusDp)
        assertEquals(PieMenuConfig.MIN_INNER_RADIUS_DP, restored.innerRadiusDp)
        assertFalse(restored.useDynamicM3)
        assertEquals(PieMenuConfig.MAX_PIN_SIZE_DP, restored.pinSizeDp)

        val fallback = PieMenuConfig.fromJsonString("{not valid json")
        assertEquals(PieMenuConfig.defaultSlots().size, fallback.slots.size)
        assertTrue(fallback.useDynamicM3)
        assertEquals(PieMenuConfig.DEFAULT_PIN_SIZE_DP, fallback.pinSizeDp)
    }

    @Test
    fun subGestureConfigSanitizesAndRoundTripsJson() {
        val raw =
            SubGestureConfig(
                upAction = ACTION_PIE_MENU,
                downAction = ACTION_SUB_GESTURE,
                inwardAction = appAction("com.example.demo"),
                outwardAction = GestureConfig.ACTION_BACK,
                stepDistanceDp = 10,
                hudScalePercent = 200,
            )
        val restored = SubGestureConfig.fromJsonString(raw.toJsonString())
        assertEquals(ACTION_PIE_MENU, restored.upAction)
        assertEquals(GestureConfig.ACTION_NONE, restored.downAction)
        assertEquals("app:com.example.demo", restored.inwardAction)
        assertEquals(GestureConfig.ACTION_BACK, restored.outwardAction)
        assertEquals(SubGestureConfig.MIN_STEP_DISTANCE_DP, restored.stepDistanceDp)
        assertEquals(SubGestureConfig.MAX_HUD_SCALE_PERCENT, restored.hudScalePercent)
        assertTrue(restored.hasAnyAction())
    }

    @Test
    fun subGestureConfigSupportsPerEdgeAndPerZoneOverridesWithFallback() {
        val base =
            SubGestureConfig(
                upAction = GestureConfig.ACTION_RECENTS,
                downAction = GestureConfig.ACTION_NOTIFICATIONS,
                inwardAction = GestureConfig.ACTION_HOME,
                outwardAction = GestureConfig.ACTION_BACK,
            )
                .withScopeAction("left", SubGestureDirection.UP, GestureConfig.ACTION_SCREENSHOT)
                .withScopeAction("left_top", SubGestureDirection.INWARD, ACTION_PIE_MENU)
                .withScopeAction("right_bottom", SubGestureDirection.DOWN, GestureConfig.shellCommandAction("cmd_wifi"))
                .withScopeAction("invalid_scope", SubGestureDirection.UP, GestureConfig.ACTION_LOCK_SCREEN)

        val restored = SubGestureConfig.fromJsonString(base.toJsonString())
        assertEquals(3, restored.overrides.size)
        assertFalse(restored.hasOverride("invalid_scope"))

        // left_top inherits left's UP (screenshot) and overrides INWARD (pie_menu)
        val leftTop = restored.resolvedFor(EdgeGestureDetector.Edge.LEFT, "top")
        assertEquals(GestureConfig.ACTION_SCREENSHOT, leftTop.upAction)
        assertEquals(ACTION_PIE_MENU, leftTop.inwardAction)
        assertEquals(GestureConfig.ACTION_BACK, leftTop.outwardAction)

        // left_mid has no zone override => falls back to left edge override
        val leftMid = restored.resolvedFor(EdgeGestureDetector.Edge.LEFT, "mid")
        assertEquals(GestureConfig.ACTION_SCREENSHOT, leftMid.upAction)
        assertEquals(GestureConfig.ACTION_HOME, leftMid.inwardAction)

        // right_bottom uses its zone override; right_top falls back to global default
        val rightBottom = restored.resolvedFor(EdgeGestureDetector.Edge.RIGHT, "bottom")
        assertEquals(GestureConfig.shellCommandAction("cmd_wifi"), rightBottom.downAction)
        val rightTop = restored.resolvedFor(EdgeGestureDetector.Edge.RIGHT, "top")
        assertEquals(GestureConfig.ACTION_NOTIFICATIONS, rightTop.downAction)

        // Clearing left_top reverts cleanly to left edge override
        val cleared = restored.clearOverride("left_top")
        assertFalse(cleared.hasOverride("left_top"))
        assertEquals(GestureConfig.ACTION_HOME, cleared.resolvedFor(EdgeGestureDetector.Edge.LEFT, "top").inwardAction)
    }

    @Test
    fun pieGeometryHitTestsLeftRightAndBottomCorrectly() {
        val inner = 40f
        val maxR = 260f
        val slots = 4

        // Dead zone inside inner radius cancels
        assertEquals(
            -1,
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.LEFT, 0f, 500f, 20f, 500f, inner, maxR, slots),
        )
        // Left side: -80..+80 deg, 4 slots => slot 0 (-80..-40), slot 1 (-40..0), slot 2 (0..40), slot 3 (40..80)
        assertEquals(
            0,
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.LEFT, 0f, 500f, 60f, 400f, inner, maxR, slots),
        )
        assertEquals(
            2,
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.LEFT, 0f, 500f, 100f, 535f, inner, maxR, slots),
        )

        // Right side: 100..260 deg, 4 slots => straight left (180 deg) lands on boundary between slot 1 and slot 2
        val rightUpper =
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.RIGHT, 1080f, 500f, 980f, 450f, inner, maxR, slots)
        val rightLower =
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.RIGHT, 1080f, 500f, 980f, 550f, inner, maxR, slots)
        assertEquals(2, rightUpper)
        assertEquals(1, rightLower)

        // Bottom side: 190..350 deg (straight up is 270 deg)
        val bottomLeft =
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.BOTTOM, 540f, 2400f, 440f, 2320f, inner, maxR, slots)
        val bottomRight =
            PieGeometry.hitTestSlot(PieGeometry.PieAnchorSide.BOTTOM, 540f, 2400f, 640f, 2320f, inner, maxR, slots)
        assertEquals(0, bottomLeft)
        assertEquals(3, bottomRight)
    }

    @Test
    fun subGestureTrackerDetectsDirectionsWithHysteresis() {
        val rightTracker =
            SubGestureTracker(
                side = PieGeometry.PieAnchorSide.RIGHT,
                anchorX = 1000f,
                anchorY = 1000f,
                stepDistancePx = 100f,
            )
        assertNull(rightTracker.onMove(950f, 1000f))
        assertEquals(SubGestureDirection.INWARD, rightTracker.onMove(880f, 1000f))
        // Inside hysteresis band (75px > 68px): keeps INWARD
        assertEquals(SubGestureDirection.INWARD, rightTracker.onMove(925f, 1000f))
        // Below hysteresis release (50px < 68px): returns to neutral
        assertNull(rightTracker.onMove(950f, 1000f))
        assertEquals(SubGestureDirection.UP, rightTracker.onMove(1000f, 880f))
        assertEquals(SubGestureDirection.DOWN, rightTracker.onMove(1000f, 1120f))
        assertEquals(SubGestureDirection.OUTWARD, rightTracker.onMove(1120f, 1000f))

        val leftTracker =
            SubGestureTracker(
                side = PieGeometry.PieAnchorSide.LEFT,
                anchorX = 100f,
                anchorY = 1000f,
                stepDistancePx = 100f,
                initialSwipeDirection = SubGestureDirection.INWARD,
            )
        // Diagonal 45° dead-zone stays neutral instead of misfiring
        assertNull(leftTracker.onMove(190f, 910f))
        // Initial swipe momentum guard: 110px inward (< 128px) does not fire INWARD immediately
        assertNull(leftTracker.onMove(210f, 1000f))
        // Beyond 1.28x initial-axis threshold locks INWARD
        assertEquals(SubGestureDirection.INWARD, leftTracker.onMove(235f, 1000f))
        // Sticky switch hysteresis: slight upward wobble while INWARD stays INWARD
        assertEquals(SubGestureDirection.INWARD, leftTracker.onMove(210f, 910f))
        // Clear outward pull switches cleanly
        assertEquals(SubGestureDirection.OUTWARD, leftTracker.onMove(-20f, 1000f))
    }

    @Test
    fun settingsStateExportsAndImportsPieAndSubGestureConfigs() {
        val customPie =
            PieMenuConfig(
                slots =
                    listOf(
                        PieSlot(appAction("com.example.chat"), "Chat"),
                        PieSlot(GestureConfig.ACTION_HOME, "Home"),
                        PieSlot(GestureConfig.ACTION_SCREENSHOT, "Shot"),
                    ),
                backgroundColor = 0xFF17212B.toInt(),
                highlightColor = 0xFF1B6EF3.toInt(),
                panelAlpha = 200,
                outerRadiusDp = 170,
                innerRadiusDp = 52,
            )
        val customSub =
            SubGestureConfig(
                upAction = GestureConfig.ACTION_SCREENSHOT,
                downAction = ACTION_PIE_MENU,
                inwardAction = appAction("com.example.browser"),
                outwardAction = GestureConfig.ACTION_BACK,
                stepDistanceDp = 56,
            )
        val base = SettingsState.default()
        val key = GestureConfig.actionKey("right", GestureConfig.GESTURE_SWIPE_IN)
        val holdKey = GestureConfig.actionKey("right", GestureConfig.GESTURE_LONG_PRESS)
        val updated =
            base.copy(
                actionByKey = base.actionByKey + (key to GestureConfig.ACTION_SUB_GESTURE) + (holdKey to GestureConfig.ACTION_PIE_MENU),
                pieMenuConfig = customPie,
                subGestureConfig = customSub,
            )
        val restored = SettingsState.fromJsonString(updated.toJsonString())
        assertEquals(GestureConfig.ACTION_SUB_GESTURE, restored.actionByKey[key])
        assertEquals(GestureConfig.ACTION_PIE_MENU, restored.actionByKey[holdKey])
        assertEquals(customPie.sanitized(), restored.pieMenuConfig)
        assertEquals(customSub.sanitized(), restored.subGestureConfig)
        val swipeInActions = GestureConfig.actionValuesForGesture(GestureConfig.GESTURE_SWIPE_IN)
        assertNotNull(swipeInActions.firstOrNull { it == GestureConfig.ACTION_PIE_MENU })
        val doubleTapActions = GestureConfig.actionValuesForGesture(GestureConfig.GESTURE_DOUBLE_CLICK)
        assertTrue(GestureConfig.ACTION_PIE_MENU in doubleTapActions)
        assertFalse(GestureConfig.ACTION_ONE_HAND_TAP in doubleTapActions)
        assertFalse(GestureConfig.ACTION_SUB_GESTURE in doubleTapActions)
    }

    @Test
    fun overlayControllers_canConstructAndCancelWithoutMainLooper() {
        val pie = PieMenuController(useAccessibilityLayer = false)
        val hud = SubGestureHudOverlay(useAccessibilityLayer = false)
        assertFalse(pie.isActive())
        assertFalse(hud.isActive())
        pie.cancel(immediate = true)
        hud.dismiss(confirmed = false, immediate = true)
        assertFalse(pie.isActive())
        assertFalse(hud.isActive())
    }
}
