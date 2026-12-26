package com.example.edgegesture

import android.content.SharedPreferences
import com.example.edgegesture.ui.screens.copyEdgeZones
import com.example.edgegesture.ui.screens.copyZonePresets
import com.example.edgegesture.ui.screens.findDifferentZones
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ActionsAndZonesTest {
    private var prevIndependent: Boolean = false
    private var prevSharedStart: Int = 0
    private var prevSharedEnd: Int = 100
    private var prevLeftStart: Int = 0
    private var prevLeftEnd: Int = 100
    private var prevRightStart: Int = 0
    private var prevRightEnd: Int = 100
    private var prevZoneEnabled: Boolean = false
    private var prevLeftSwipeGesturesEnabled: Boolean = false
    private var prevRightSwipeGesturesEnabled: Boolean = false
    private var prevLeftDoubleTapEnabled: Boolean = false
    private var prevRightDoubleTapEnabled: Boolean = false
    private var prevBottomEdgeEnabled: Boolean = false
    private var prevLongPressTimeoutMs: Int = GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS
    private val prevActions = mutableMapOf<String, String>()

    @Before
    fun saveConfig() {
        prevIndependent = RuntimeGestureConfig.independentEdgeRegions
        prevSharedStart = RuntimeGestureConfig.triggerRegionStartPercent
        prevSharedEnd = RuntimeGestureConfig.triggerRegionEndPercent
        prevLeftStart = RuntimeGestureConfig.leftTriggerStartPercent
        prevLeftEnd = RuntimeGestureConfig.leftTriggerEndPercent
        prevRightStart = RuntimeGestureConfig.rightTriggerStartPercent
        prevRightEnd = RuntimeGestureConfig.rightTriggerEndPercent
        prevZoneEnabled = RuntimeGestureConfig.zoneActionsEnabled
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
        val prefs = mockPrefs(prevActions)
        every { prefs.getBoolean(GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS, any()) } returns prevIndependent
        every { prefs.getInt(GestureConfig.KEY_TRIGGER_REGION_START_PERCENT, any()) } returns prevSharedStart
        every { prefs.getInt(GestureConfig.KEY_TRIGGER_REGION_END_PERCENT, any()) } returns prevSharedEnd
        every { prefs.getInt(GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT, any()) } returns prevLeftStart
        every { prefs.getInt(GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT, any()) } returns prevLeftEnd
        every { prefs.getInt(GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT, any()) } returns prevRightStart
        every { prefs.getInt(GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT, any()) } returns prevRightEnd
        every { prefs.getInt(GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS, any()) } returns prevLongPressTimeoutMs
        every { prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, any()) } returns prevZoneEnabled
        every { prefs.getBoolean(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, any()) } returns
            (prevLeftSwipeGesturesEnabled || prevRightSwipeGesturesEnabled)
        every { prefs.getBoolean(GestureConfig.KEY_DOUBLE_TAP_ENABLED, any()) } returns
            (prevLeftDoubleTapEnabled || prevRightDoubleTapEnabled)
        every { prefs.getBoolean(GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED, any()) } returns prevLeftSwipeGesturesEnabled
        every { prefs.getBoolean(GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED, any()) } returns prevRightSwipeGesturesEnabled
        every { prefs.getBoolean(GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED, any()) } returns prevLeftDoubleTapEnabled
        every { prefs.getBoolean(GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED, any()) } returns prevRightDoubleTapEnabled
        every { prefs.getBoolean(GestureConfig.KEY_BOTTOM_EDGE_ENABLED, any()) } returns prevBottomEdgeEnabled
        RuntimeGestureConfig.updateFromPreferences(prefs)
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

    private fun mockPrefs(actions: Map<String, String>): SharedPreferences {
        val prefs = mockk<SharedPreferences>(relaxed = true)
        every { prefs.contains(any()) } answers { firstArg<String>() in actions }
        every { prefs.getBoolean(any(), any()) } answers { secondArg() }
        every { prefs.getInt(any(), any()) } answers { secondArg() }
        every { prefs.getString(any(), any()) } answers { actions[firstArg<String>()] ?: secondArg() }
        return prefs
    }

    @Test
    fun triggerRangeForSupportsSharedAndIndependentModes() {
        RuntimeGestureConfig.independentEdgeRegions = false
        RuntimeGestureConfig.triggerRegionStartPercent = 25
        RuntimeGestureConfig.triggerRegionEndPercent = 85
        RuntimeGestureConfig.leftTriggerStartPercent = 10
        RuntimeGestureConfig.leftTriggerEndPercent = 40
        RuntimeGestureConfig.rightTriggerStartPercent = 60
        RuntimeGestureConfig.rightTriggerEndPercent = 95

        assertEquals(25 to 85, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.LEFT))
        assertEquals(25 to 85, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.RIGHT))

        RuntimeGestureConfig.independentEdgeRegions = true
        assertEquals(10 to 40, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.LEFT))
        assertEquals(60 to 95, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.RIGHT))

        // Reversed and out-of-bounds values are normalized and clamped.
        RuntimeGestureConfig.leftTriggerStartPercent = 120
        RuntimeGestureConfig.leftTriggerEndPercent = 30
        assertEquals(30 to 100, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.LEFT))
    }

    @Test
    fun verticalZoneForRangeDividesActiveBandIntoEqualThirds() {
        // Full height 0..100
        assertEquals("top", EdgeGestureDetector.verticalZoneForRange(100f, 1000f, 0, 100))
        assertEquals("mid", EdgeGestureDetector.verticalZoneForRange(500f, 1000f, 0, 100))
        assertEquals("bottom", EdgeGestureDetector.verticalZoneForRange(900f, 1000f, 0, 100))

        // Restricted band 20..80 => band=[200..800], thirds at 400 and 600
        assertEquals("top", EdgeGestureDetector.verticalZoneForRange(200f, 1000f, 20, 80))
        assertEquals("top", EdgeGestureDetector.verticalZoneForRange(399f, 1000f, 20, 80))
        assertEquals("mid", EdgeGestureDetector.verticalZoneForRange(401f, 1000f, 20, 80))
        assertEquals("mid", EdgeGestureDetector.verticalZoneForRange(599f, 1000f, 20, 80))
        assertEquals("bottom", EdgeGestureDetector.verticalZoneForRange(601f, 1000f, 20, 80))
        assertEquals("bottom", EdgeGestureDetector.verticalZoneForRange(800f, 1000f, 20, 80))

        // Lower-half band 50..100 => band=[1000..2000], thirds at 1333 and 1666
        assertEquals("top", EdgeGestureDetector.verticalZoneForRange(1100f, 2000f, 50, 100))
        assertEquals("mid", EdgeGestureDetector.verticalZoneForRange(1500f, 2000f, 50, 100))
        assertEquals("bottom", EdgeGestureDetector.verticalZoneForRange(1900f, 2000f, 50, 100))

        // Reversed range produces identical split
        assertEquals("mid", EdgeGestureDetector.verticalZoneForRange(500f, 1000f, 80, 20))
    }

    @Test
    fun actionForFallsBackFromUnsetZoneToBaseAndRespectsToggle() {
        val actions =
            mapOf(
                GestureConfig.actionKey("left", "swipe_up") to GestureConfig.ACTION_BACK,
                GestureConfig.zoneActionKey("left", "top", "swipe_up") to GestureConfig.ACTION_SCREENSHOT,
                GestureConfig.actionKey("right", "double_click") to GestureConfig.ACTION_NONE,
                GestureConfig.zoneActionKey("right", "bottom", "double_click") to GestureConfig.ACTION_LAST_APP,
            )
        val prefs = mockPrefs(actions)
        every { prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, any()) } returns false
        every { prefs.getBoolean(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, any()) } returns true
        every { prefs.getBoolean(GestureConfig.KEY_DOUBLE_TAP_ENABLED, any()) } returns true
        RuntimeGestureConfig.updateFromPreferences(prefs)

        assertEquals(
            GestureConfig.ACTION_BACK,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "top", "swipe_up"),
        )
        assertFalse(RuntimeGestureConfig.hasAnyActionFor(EdgeGestureDetector.Edge.RIGHT, "double_click"))

        every { prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, any()) } returns true
        RuntimeGestureConfig.updateFromPreferences(prefs)

        assertEquals(
            GestureConfig.ACTION_SCREENSHOT,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "top", "swipe_up"),
        )
        assertEquals(
            GestureConfig.ACTION_BACK,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "mid", "swipe_up"),
        )
        assertEquals(
            GestureConfig.ACTION_BACK,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, "bottom", "swipe_up"),
        )
        assertTrue(RuntimeGestureConfig.hasAnyActionFor(EdgeGestureDetector.Edge.RIGHT, "double_click"))
    }

    @Test
    fun doubleTapActionMatchingSupportsNonRecentsAndRejectsMismatches() {
        assertTrue(
            EdgeGestureDetector.isDoubleTapActionMatch(
                GestureConfig.ACTION_BACK,
                GestureConfig.ACTION_BACK,
            ),
        )
        assertTrue(
            EdgeGestureDetector.isDoubleTapActionMatch(
                GestureConfig.ACTION_SCREENSHOT,
                GestureConfig.ACTION_SCREENSHOT,
            ),
        )
        assertTrue(
            EdgeGestureDetector.isDoubleTapActionMatch(
                "automation:daily_checkin",
                "automation:daily_checkin",
            ),
        )
        assertFalse(
            EdgeGestureDetector.isDoubleTapActionMatch(
                GestureConfig.ACTION_BACK,
                GestureConfig.ACTION_HOME,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isDoubleTapActionMatch(
                GestureConfig.ACTION_NONE,
                GestureConfig.ACTION_NONE,
            ),
        )
    }

    @Test
    fun sanitizeAutomationTaskActionsValidatesIdsAndGestures() {
        assertTrue(GestureConfig.isAutomationTaskAction("automation:task-1_ok"))
        assertEquals("automation:task-1_ok", GestureConfig.sanitizeAction("swipe_up", "automation:task-1_ok"))
        assertEquals("automation:task-1_ok", GestureConfig.sanitizeAction("double_click", "automation:task-1_ok"))
        assertEquals(
            "automation:task-1_ok",
            GestureConfig.sanitizeActionKey("action_right_top_double_click", "automation:task-1_ok"),
        )

        // Blank, whitespace, control characters, and over-long IDs are sanitized to ACTION_NONE
        assertFalse(GestureConfig.isAutomationTaskAction("automation:"))
        assertFalse(GestureConfig.isAutomationTaskAction("automation:has space"))
        assertFalse(GestureConfig.isAutomationTaskAction("automation:bad\nid"))
        assertFalse(GestureConfig.isAutomationTaskAction("automation:" + "a".repeat(81)))
        assertEquals(GestureConfig.ACTION_NONE, GestureConfig.sanitizeAction("swipe_up", "automation:"))
        assertEquals(GestureConfig.ACTION_NONE, GestureConfig.sanitizeAction("double_click", "automation:bad id"))
        assertEquals(GestureConfig.ACTION_NONE, GestureConfig.sanitizeAction("unknown_gesture", "automation:task-1"))
        assertEquals("automation:task-2", GestureConfig.sanitizeAction(GestureConfig.GESTURE_SWIPE_DOWN, "automation:task-2"))
        assertEquals("automation:task-3", GestureConfig.sanitizeAction(GestureConfig.GESTURE_SWIPE_IN, "automation:task-3"))
        assertEquals("automation:task-4", GestureConfig.sanitizeAction(GestureConfig.GESTURE_LONG_PRESS, "automation:task-4"))
    }

    @Test
    fun directionalSwipeMatchersHandleAllDirectionsWithoutDiagonalOverlap() {
        val threshold = 100f
        assertTrue(EdgeGestureDetector.isSwipeUpMatch(dx = 10f, dy = -120f, thresholdPx = threshold, swipeAngleDegrees = 30))
        assertFalse(EdgeGestureDetector.isSwipeUpMatch(dx = 10f, dy = 120f, thresholdPx = threshold, swipeAngleDegrees = 30))
        assertTrue(EdgeGestureDetector.isSwipeDownMatch(dx = 10f, dy = 120f, thresholdPx = threshold, swipeAngleDegrees = 30))
        assertFalse(EdgeGestureDetector.isSwipeDownMatch(dx = 10f, dy = -120f, thresholdPx = threshold, swipeAngleDegrees = 30))

        // Inward matches strictly opposite directions for left vs right edges.
        assertTrue(
            EdgeGestureDetector.isSwipeInMatch(
                EdgeGestureDetector.Edge.LEFT,
                dx = 130f,
                dy = 20f,
                thresholdPx = threshold,
                swipeAngleDegrees = 30,
            ),
        )
        assertFalse(
            EdgeGestureDetector.isSwipeInMatch(
                EdgeGestureDetector.Edge.LEFT,
                dx = -130f,
                dy = 20f,
                thresholdPx = threshold,
                swipeAngleDegrees = 30,
            ),
        )
        assertTrue(
            EdgeGestureDetector.isSwipeInMatch(
                EdgeGestureDetector.Edge.RIGHT,
                dx = -130f,
                dy = 20f,
                thresholdPx = threshold,
                swipeAngleDegrees = 30,
            ),
        )

        // Exact 45-degree diagonal at max angle (85) must not match both vertical and inward.
        val swipeInUp =
            EdgeGestureDetector.isSwipeUpMatch(
                dx = 120f,
                dy = -120f,
                thresholdPx = threshold,
                swipeAngleDegrees = 85,
                requireVerticalDominance = true,
            )
        val swipeInDown =
            EdgeGestureDetector.isSwipeDownMatch(
                dx = 120f,
                dy = 120f,
                thresholdPx = threshold,
                swipeAngleDegrees = 85,
                requireVerticalDominance = true,
            )
        val swipeInLeft =
            EdgeGestureDetector.isSwipeInMatch(
                EdgeGestureDetector.Edge.LEFT,
                dx = 120f,
                dy = -120f,
                thresholdPx = threshold,
                swipeAngleDegrees = 85,
            )
        assertFalse(swipeInUp)
        assertFalse(swipeInDown)
        assertFalse(swipeInLeft)
    }

    @Test
    fun hasAnyActionForEdgeDetectsNewGesturesWhenBaseGesturesAreNone() {
        val actions =
            GestureConfig.allActionKeys().associateWith { GestureConfig.ACTION_NONE }.toMutableMap().apply {
                put(GestureConfig.actionKey("left", GestureConfig.GESTURE_SWIPE_DOWN), GestureConfig.ACTION_NOTIFICATIONS)
                put(GestureConfig.actionKey("right", GestureConfig.GESTURE_LONG_PRESS), GestureConfig.ACTION_LOCK_SCREEN)
            }
        val prefs = mockPrefs(actions)
        every { prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, any()) } returns false
        every { prefs.getBoolean(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, any()) } returns true
        every { prefs.getBoolean(GestureConfig.KEY_DOUBLE_TAP_ENABLED, any()) } returns true
        RuntimeGestureConfig.updateFromPreferences(prefs)

        assertTrue(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.LEFT))
        assertTrue(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.RIGHT))

        val emptyActions = GestureConfig.allActionKeys().associateWith { GestureConfig.ACTION_NONE }
        RuntimeGestureConfig.updateFromPreferences(mockPrefs(emptyActions))
        assertFalse(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.LEFT))
        assertFalse(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.RIGHT))
    }

    @Test
    fun copyZonePresetsAndFindDifferentZonesWorkAcrossAllGestures() {
        val base =
            GestureConfig.allActionKeys().associateWith { GestureConfig.ACTION_NONE }.toMutableMap().apply {
                put(GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_SWIPE_UP), GestureConfig.ACTION_RECENTS)
                put(GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_SWIPE_DOWN), GestureConfig.ACTION_NOTIFICATIONS)
                put(GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_SWIPE_IN), GestureConfig.ACTION_BACK)
                put(GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_DOUBLE_CLICK), GestureConfig.ACTION_HOME)
                put(GestureConfig.zoneActionKey("right", "top", GestureConfig.GESTURE_LONG_PRESS), GestureConfig.ACTION_SCREENSHOT)
                put(GestureConfig.zoneActionKey("right", "mid", GestureConfig.GESTURE_SWIPE_UP), GestureConfig.ACTION_ONE_HAND_TAP)
            }

        assertEquals(setOf("mid", "bottom"), findDifferentZones(base, "right", "top"))

        val synced = copyZonePresets(base, "right", "top", listOf("mid", "bottom"))
        assertEquals(emptySet<String>(), findDifferentZones(synced, "right", "top"))
        GestureConfig.zones.forEach { zone ->
            assertEquals(
                GestureConfig.ACTION_RECENTS,
                synced[GestureConfig.zoneActionKey("right", zone, GestureConfig.GESTURE_SWIPE_UP)],
            )
            assertEquals(
                GestureConfig.ACTION_NOTIFICATIONS,
                synced[GestureConfig.zoneActionKey("right", zone, GestureConfig.GESTURE_SWIPE_DOWN)],
            )
            assertEquals(
                GestureConfig.ACTION_SCREENSHOT,
                synced[GestureConfig.zoneActionKey("right", zone, GestureConfig.GESTURE_LONG_PRESS)],
            )
        }

        val mirrored = copyEdgeZones(synced, sourceEdge = "right", targetEdge = "left")
        assertEquals(emptySet<String>(), findDifferentZones(mirrored, "left", "top"))
        assertEquals(
            GestureConfig.ACTION_RECENTS,
            mirrored[GestureConfig.zoneActionKey("left", "bottom", GestureConfig.GESTURE_SWIPE_UP)],
        )
        assertEquals(
            GestureConfig.ACTION_HOME,
            mirrored[GestureConfig.zoneActionKey("left", "mid", GestureConfig.GESTURE_DOUBLE_CLICK)],
        )
    }

    @Test
    fun bottomEdgeZonesAndHorizontalSplitsAreAlwaysThreeZonesAndIgnoreSideSettings() {
        assertEquals("left", EdgeGestureDetector.horizontalZone(0f, 1080f))
        assertEquals("left", EdgeGestureDetector.horizontalZone(359f, 1080f))
        assertEquals("mid", EdgeGestureDetector.horizontalZone(360f, 1080f))
        assertEquals("mid", EdgeGestureDetector.horizontalZone(719f, 1080f))
        assertEquals("right", EdgeGestureDetector.horizontalZone(720f, 1080f))
        assertEquals("right", EdgeGestureDetector.horizontalZone(1080f, 1080f))
        assertEquals("mid", EdgeGestureDetector.horizontalZone(100f, 0f))

        RuntimeGestureConfig.independentEdgeRegions = true
        RuntimeGestureConfig.triggerRegionStartPercent = 20
        RuntimeGestureConfig.triggerRegionEndPercent = 80
        assertEquals(0 to 100, RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.BOTTOM))

        val prefs =
            mockPrefs(
                mapOf(
                    GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP) to
                        GestureConfig.ACTION_ONE_HAND_TAP,
                    GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "mid", GestureConfig.GESTURE_SWIPE_UP) to
                        GestureConfig.ACTION_NONE,
                    GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "right", GestureConfig.GESTURE_LONG_PRESS) to
                        GestureConfig.ACTION_SCREENSHOT,
                ),
            )
        every { prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, any()) } returns false
        every { prefs.getBoolean(GestureConfig.KEY_BOTTOM_EDGE_ENABLED, any()) } returns false
        RuntimeGestureConfig.updateFromPreferences(prefs)
        assertFalse(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.BOTTOM))
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP),
        )

        RuntimeGestureConfig.bottomEdgeEnabled = true
        assertTrue(RuntimeGestureConfig.hasAnyActionForEdge(EdgeGestureDetector.Edge.BOTTOM))
        assertEquals(
            GestureConfig.ACTION_ONE_HAND_TAP,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_NONE,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "mid", GestureConfig.GESTURE_SWIPE_UP),
        )
        assertEquals(
            GestureConfig.ACTION_SCREENSHOT,
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.BOTTOM, "right", GestureConfig.GESTURE_LONG_PRESS),
        )

        val bottomBase =
            mapOf(
                GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "left", GestureConfig.GESTURE_SWIPE_UP) to
                    GestureConfig.ACTION_ONE_HAND_TAP,
                GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "mid", GestureConfig.GESTURE_SWIPE_UP) to
                    GestureConfig.ACTION_NONE,
                GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "right", GestureConfig.GESTURE_SWIPE_UP) to
                    GestureConfig.ACTION_NONE,
            )
        assertEquals(setOf("mid", "right"), findDifferentZones(bottomBase, GestureConfig.EDGE_BOTTOM, "left"))
        val syncedBottom = copyZonePresets(bottomBase, GestureConfig.EDGE_BOTTOM, "left", listOf("mid", "right"))
        assertEquals(emptySet<String>(), findDifferentZones(syncedBottom, GestureConfig.EDGE_BOTTOM, "left"))
        assertEquals(
            GestureConfig.ACTION_ONE_HAND_TAP,
            syncedBottom[GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, "right", GestureConfig.GESTURE_SWIPE_UP)],
        )
    }

    @Test
    fun resolveEdgeCandidatePrefersCloserBezelAndFallbacksToActiveBottomCorner() {
        val w = 1000f
        val h = 2000f
        val edgeW = 60f

        // Bottom-left corner where bottom is physically closer than left -> BOTTOM
        val closerBottom =
            EdgeGestureDetector.resolveEdgeCandidate(
                width = w,
                height = h,
                edgeWidth = edgeW,
                x = 30f,
                y = 1990f,
                bottomEdgeEnabled = true,
                isSideInTriggerRegion = { true },
                resolveZone = { if (it == EdgeGestureDetector.Edge.BOTTOM) "left" else "bottom" },
                hasAction = { _, _ -> true },
            )
        assertEquals(EdgeGestureDetector.Edge.BOTTOM to "left", closerBottom)

        // Side trigger stops at 85% -> bottom-left corner still triggers BOTTOM
        val sideClipped =
            EdgeGestureDetector.resolveEdgeCandidate(
                width = w,
                height = h,
                edgeWidth = edgeW,
                x = 10f,
                y = 1960f,
                bottomEdgeEnabled = true,
                isSideInTriggerRegion = { false },
                resolveZone = { "left" },
                hasAction = { edge, _ -> edge == EdgeGestureDetector.Edge.BOTTOM },
            )
        assertEquals(EdgeGestureDetector.Edge.BOTTOM to "left", sideClipped)

        // Bottom disabled -> side edge wins
        val bottomDisabled =
            EdgeGestureDetector.resolveEdgeCandidate(
                width = w,
                height = h,
                edgeWidth = edgeW,
                x = 10f,
                y = 1990f,
                bottomEdgeEnabled = false,
                isSideInTriggerRegion = { true },
                resolveZone = { "bottom" },
                hasAction = { edge, _ -> edge == EdgeGestureDetector.Edge.LEFT },
            )
        assertEquals(EdgeGestureDetector.Edge.LEFT to "bottom", bottomDisabled)
    }
}
