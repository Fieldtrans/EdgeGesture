package com.example.edgegesture.automation

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class AutomationStoreTest {
    private val validTask =
        AutomationTask(
            id = "task-1",
            name = "签到",
            packageName = "example.target",
            activityName = "example.target.Main",
            enabled = true,
            hour = 8,
            minute = 0,
            width = 1080,
            height = 2400,
            steps = listOf(AutomationStep(500, listOf(TouchPoint(.5f, .5f, 0), TouchPoint(.5f, .5f, 80)))),
            createdAt = Instant.parse("2026-09-10T00:00:00Z").toEpochMilli(),
        )

    @Test
    fun parseRootEnsuresTasksAndHistoryArrays() {
        val root = AutomationStore.parseRoot("{}")
        assertTrue(root.has("tasks"))
        assertTrue(root.has("history"))
        assertEquals(0, root.getJSONArray("tasks").length())
        assertEquals(0, root.getJSONArray("history").length())
    }

    @Test
    fun tasksSkipsMalformedEntriesInsteadOfFailingAll() {
        val array =
            JSONArray()
                .put(validTask.toJson())
                .put(JSONObject().put("id", "bad-task"))
                .put(validTask.copy(id = "task-2", name = "任务二").toJson())
        val parsed = AutomationStore.tasks(JSONObject().put("tasks", array))
        assertEquals(listOf("task-1", "task-2"), parsed.map { it.id })
    }

    @Test
    fun appendHistoryCapsAt100AndTruncatesLongStrings() {
        val old = JSONArray()
        repeat(105) { i ->
            old.put(JSONObject().put("id", "old-$i").put("name", "n").put("message", "m").put("at", i.toLong()))
        }
        val longName = "a".repeat(120)
        val longMessage = "b".repeat(260)
        val updated = AutomationStore.appendHistory(old, "new", longName, longMessage, 999L)
        assertEquals(100, updated.length())
        val head = updated.getJSONObject(0)
        assertEquals("new", head.getString("id"))
        assertEquals(80, head.getString("name").length)
        assertEquals(200, head.getString("message").length)
        assertEquals("old-0", updated.getJSONObject(1).getString("id"))
        assertEquals("old-98", updated.getJSONObject(99).getString("id"))
    }
}
