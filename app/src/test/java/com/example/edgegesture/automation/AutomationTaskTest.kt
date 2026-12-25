package com.example.edgegesture.automation

import com.example.edgegesture.AppLanguage
import com.example.edgegesture.AppLanguageManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class AutomationTaskTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val tap = AutomationStep(800, listOf(TouchPoint(.4f, .5f, 0), TouchPoint(.4f, .5f, 90)))
    private val task =
        AutomationTask(
            name = "每日签到", packageName = "example.target", activityName = "example.target.Main",
            enabled = true, hour = 8, minute = 0, width = 1080, height = 2400,
            steps = listOf(tap), createdAt = Instant.parse("2026-09-10T00:00:00Z").toEpochMilli(),
        )

    @After
    fun tearDown() {
        AppLanguageManager.setCurrentForTest(AppLanguage.SYSTEM)
    }

    @Test fun recordingSurvivesJsonRoundTrip() {
        assertEquals(task, AutomationTask.fromJson(task.toJson()))
    }

    @Test fun onlyDueAtOrAfterLocalSchedule() {
        assertFalse(task.due(Instant.parse("2026-09-11T23:59:59Z"), zone))
        assertTrue(task.due(Instant.parse("2026-09-12T00:00:00Z"), zone))
        assertTrue(task.due(Instant.parse("2026-09-12T10:00:00Z"), zone))
    }

    @Test fun claimedDayStaysSuppressedAfterReloadUntilTomorrow() {
        val claimed = AutomationTask.fromJson(task.copy(lastAttemptDay = "2026-09-12").toJson())
        assertFalse(claimed.due(Instant.parse("2026-09-12T12:00:00Z"), zone))
        assertTrue(claimed.due(Instant.parse("2026-09-13T00:00:00Z"), zone))
        assertEquals(Instant.parse("2026-09-13T00:00:00Z").toEpochMilli(), claimed.nextTrigger(Instant.parse("2026-09-12T12:00:00Z"), zone))
    }

    @Test fun disabledAndEmptyPlansNeverRun() {
        val now = Instant.parse("2026-09-12T12:00:00Z")
        assertFalse(task.copy(enabled = false).due(now, zone))
        assertFalse(task.copy(steps = emptyList()).due(now, zone))
    }

    @Test fun missedScheduleGetsOneCatchUpAlarm() {
        val now = Instant.parse("2026-09-12T12:00:00Z")
        assertEquals(now.toEpochMilli() + 1_000, task.nextTrigger(now, zone))
    }

    @Test fun springDstGapUsesSameInstantForAlarmAndDueCheck() {
        val dstZone = ZoneId.of("America/New_York")
        val spring = task.copy(hour = 2, minute = 30, createdAt = 0)
        val before = Instant.parse("2026-03-08T07:10:00Z")
        assertEquals(Instant.parse("2026-03-08T07:30:00Z").toEpochMilli(), spring.nextTrigger(before, dstZone))
        assertFalse(spring.due(before, dstZone))
        assertTrue(spring.due(Instant.parse("2026-03-08T07:30:00Z"), dstZone))
    }

    @Test fun autumnDstOverlapDoesNotRepeatClaimedDate() {
        val autumn = task.copy(hour = 1, minute = 30, createdAt = 0, lastAttemptDay = "2026-11-01")
        assertFalse(autumn.due(Instant.parse("2026-11-01T06:30:00Z"), ZoneId.of("America/New_York")))
    }

    @Test fun timezoneChangeUsesNewLocalSchedule() {
        val now = Instant.parse("2026-09-12T01:00:00Z")
        assertTrue(task.due(now, zone))
        assertFalse(task.due(now, ZoneId.of("UTC")))
    }

    @Test fun invalidCoordinatesAndIncompleteStreamsAreRejected() {
        listOf(
            listOf(TouchPoint(.5f, .5f, 0)),
            listOf(TouchPoint(-.1f, .5f, 0), TouchPoint(.5f, .5f, 100)),
            listOf(TouchPoint(.5f, .5f, 5), TouchPoint(.5f, .5f, 100)),
            listOf(TouchPoint(.5f, .5f, 0), TouchPoint(.5f, .5f, 100), TouchPoint(.5f, .5f, 50)),
        ).forEach { points ->
            assertThrows(IllegalArgumentException::class.java) { AutomationStep.fromJson(AutomationStep(points = points).toJson()) }
        }
    }

    @Test fun oversizedSchedulesAndWaitsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { AutomationTask.fromJson(task.copy(steps = List(101) { tap }).toJson()) }
        assertThrows(IllegalArgumentException::class.java) {
            AutomationTask.fromJson(task.copy(steps = List(11) { AutomationStep(60_000) }).toJson())
        }
        assertThrows(IllegalArgumentException::class.java) { AutomationStep.fromJson(AutomationStep(60_001).toJson()) }
        assertThrows(IllegalArgumentException::class.java) { AutomationTask.fromJson(task.copy(hour = 24).toJson()) }
    }

    @Test fun emptyRecordingAndWaitStepRoundTrip() {
        val empty = task.copy(enabled = false, steps = emptyList(), width = 0, height = 0)
        assertEquals(empty, AutomationTask.fromJson(empty.toJson()))
        assertEquals(AutomationStep(2_000), AutomationStep.fromJson(AutomationStep(2_000).toJson()))
    }

    @Test fun coordinatePayloadCannotExceedBinderBudget() {
        val path = AutomationStep(0, List(256) { TouchPoint(.1234567f, .7654321f, it * 20L) })
        assertThrows(IllegalArgumentException::class.java) {
            AutomationTask.fromJson(task.copy(steps = List(20) { path }).toJson())
        }
    }

    @Test fun clockRollbackDoesNotRepeatEarlierDatesOrSpinAlarms() {
        val claimed = task.copy(lastAttemptDay = "2026-09-13")
        val now = Instant.parse("2026-09-12T10:00:00Z")
        assertFalse(claimed.due(now, zone))
        assertEquals(Instant.parse("2026-09-14T00:00:00Z").toEpochMilli(), claimed.nextTrigger(now, zone))
        val future = task.copy(createdAt = Instant.parse("2026-09-14T00:00:00Z").toEpochMilli())
        assertFalse(future.due(now, zone))
        assertEquals(Instant.parse("2026-09-14T00:00:00Z").toEpochMilli(), future.nextTrigger(now, zone))
    }

    @Test fun taskCreatedAfterTodayScheduleWaitsUntilTomorrow() {
        // 2026-09-12T06:00Z is 14:00 Asia/Shanghai; schedule is 08:00 Asia/Shanghai (00:00Z)
        val createdAt = Instant.parse("2026-09-12T06:00:00Z").toEpochMilli()
        val sameDayLate = task.copy(createdAt = createdAt)
        val checkNow = Instant.parse("2026-09-12T06:05:00Z")
        assertFalse(sameDayLate.due(checkNow, zone))
        assertEquals(
            Instant.parse("2026-09-13T00:00:00Z").toEpochMilli(),
            sameDayLate.nextTrigger(checkNow, zone),
        )
    }

    @Test fun stepLabelsMatchGestureTypes() {
        AppLanguageManager.setCurrentForTest(AppLanguage.ZH)
        assertEquals("等待", AutomationStep(1_000, emptyList()).label)
        assertEquals("点击", AutomationStep(0, listOf(TouchPoint(.5f, .5f, 0), TouchPoint(.5f, .5f, 90))).label)
        assertEquals("长按", AutomationStep(0, listOf(TouchPoint(.5f, .5f, 0), TouchPoint(.5f, .5f, 500))).label)
        assertEquals("滑动", AutomationStep(0, listOf(TouchPoint(.2f, .5f, 0), TouchPoint(.6f, .5f, 150))).label)

        AppLanguageManager.setCurrentForTest(AppLanguage.EN)
        assertEquals("Wait", AutomationStep(1_000, emptyList()).label)
        assertEquals("Tap", AutomationStep(0, listOf(TouchPoint(.5f, .5f, 0), TouchPoint(.5f, .5f, 90))).label)
        assertEquals("Long Press", AutomationStep(0, listOf(TouchPoint(.5f, .5f, 0), TouchPoint(.5f, .5f, 500))).label)
        assertEquals("Swipe", AutomationStep(0, listOf(TouchPoint(.2f, .5f, 0), TouchPoint(.6f, .5f, 150))).label)
    }

    @Test fun invalidLastAttemptDayIsRejected() {
        val bad = task.toJson().put("lastAttemptDay", "not-a-date")
        assertThrows(IllegalArgumentException::class.java) { AutomationTask.fromJson(bad) }
    }

    @Test fun autoXStepKindsAndTemplatesRoundTripWithoutScreenDimensions() {
        AppLanguageManager.setCurrentForTest(AppLanguage.ZH)
        val checkIn = AutomationTask.checkInTemplate("签到测试", "example.app", "example.app.Main")
        assertTrue(checkIn.requiresAccessibility)
        assertFalse(checkIn.hasRecordedTouches)
        assertEquals(checkIn, AutomationTask.fromJson(checkIn.toJson()))

        val videoFeed =
            AutomationTask.videoFeedTemplate("刷视频测试", "example.video", "example.video.Main")
                .copy(repeatCount = 3, jitterDp = 8)
        assertTrue(videoFeed.requiresAccessibility)
        assertEquals(videoFeed, AutomationTask.fromJson(videoFeed.toJson()))
        assertEquals("找字点击", checkIn.steps[1].label)
        assertEquals("刷视频循环", videoFeed.steps[1].label)
        assertEquals("返回桌面", videoFeed.steps[2].label)

        AppLanguageManager.setCurrentForTest(AppLanguage.EN)
        assertEquals("Find & Tap", checkIn.steps[1].label)
        assertEquals("Video Feed Loop", videoFeed.steps[1].label)
        assertEquals("Home", videoFeed.steps[2].label)
    }

    @Test fun invalidAutoXStepsAndBoundsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            AutomationStep.fromJson(
                AutomationStep(kind = AutomationStep.KIND_FIND_CLICK, targetText = "").toJson(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AutomationStep.fromJson(
                AutomationStep(kind = AutomationStep.KIND_GLOBAL_ACTION, targetText = "invalid").toJson(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AutomationStep.fromJson(
                AutomationStep(kind = AutomationStep.KIND_SWIPE_FEED, minWaitMs = 10_000, maxWaitMs = 5_000).toJson(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AutomationTask.fromJson(task.copy(repeatCount = 201).toJson())
        }
        assertThrows(IllegalArgumentException::class.java) {
            AutomationTask.fromJson(task.copy(jitterDp = 30).toJson())
        }
    }
}
