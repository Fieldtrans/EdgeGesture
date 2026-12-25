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

class ActionsAndZonesTest {
    private var prevIndependent: Boolean = false
    private var prevSharedStart: Int = 0
    private var prevSharedEnd: Int = 100
    private var prevLeftStart: Int = 0
    private var prevLeftEnd: Int = 100
    private var prevRightStart: Int = 0
    private var prevRightEnd: Int = 100
    private var prevZoneEnabled: Boolean = false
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
        prevActions.clear()
        GestureConfig.edges.forEach { edgeName ->
            val edge = EdgeGestureDetector.Edge.valueOf(edgeName.uppercase())
            GestureConfig.gestures.forEach { gesture ->
                prevActions[GestureConfig.actionKey(edgeName, gesture)] =
                    RuntimeGestureConfig.actionFor(edge, gesture)
                GestureConfig.zones.forEach { zone ->
                    prevActions[GestureConfig.zoneActionKey(edgeName, zone, gesture)] =
                        withZoneEnabled { RuntimeGestureConfig.actionFor(edge, zone, gesture) }
                }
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
        every { prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, any()) } returns prevZoneEnabled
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
    }
}
