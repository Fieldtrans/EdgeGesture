package com.example.edgegesture.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AutoXHelpersTest {
    @Test
    fun parseKeywordsSplitsAndTrims() {
        val keywords = AccessibilityNodeFinder.parseKeywords(" 签到 | 立即领取 、 打卡 , ")
        assertEquals(listOf("签到", "立即领取", "打卡"), keywords)
    }

    @Test
    fun matchesKeywordsIsCaseInsensitiveSubstring() {
        val keywords = AccessibilityNodeFinder.parseKeywords("Sign In|领金币")
        assertTrue(AccessibilityNodeFinder.matchesKeywords("Daily sign in bonus", keywords))
        assertTrue(AccessibilityNodeFinder.matchesKeywords("点击领金币+100", keywords))
        assertFalse(AccessibilityNodeFinder.matchesKeywords("设置", keywords))
        assertFalse(AccessibilityNodeFinder.matchesKeywords(null, keywords))
    }

    @Test
    fun generateFeedSwipeProducesBoundedMonotonicCurve() {
        val random = Random(42)
        val up = HumanizedGestureGenerator.generateFeedSwipe(1080, 2400, swipeUp = true, random = random)
        assertEquals(10, up.size)
        assertEquals(0L, up.first().timeMs)
        assertTrue(up.first().y > up.last().y)
        assertTrue(up.zipWithNext().all { (a, b) -> b.timeMs > a.timeMs })
        assertTrue(up.all { it.x in 1f..1079f && it.y in 1f..2399f })

        val down = HumanizedGestureGenerator.generateFeedSwipe(1080, 2400, swipeUp = false, random = random)
        assertTrue(down.first().y < down.last().y)
        assertTrue(down.last().timeMs in 240L..420L)
    }

    @Test
    fun nextWaitMsAndApplyJitterStayWithinBounds() {
        val random = Random(7)
        repeat(20) {
            val w = HumanizedGestureGenerator.nextWaitMs(6_000, 14_000, random)
            assertTrue(w in 6_000..14_000)
        }
        val pts = listOf(TouchPoint(0.0f, 1.0f, 0), TouchPoint(0.5f, 0.5f, 120))
        val jittered = HumanizedGestureGenerator.applyJitter(pts, jitterPx = 24f, width = 1080, height = 2400, random = random)
        assertEquals(2, jittered.size)
        assertTrue(jittered.all { it.x in 1f..1079f && it.y in 1f..2399f })
        assertEquals(0L, jittered[0].timeMs)
        assertEquals(120L, jittered[1].timeMs)
    }
}
