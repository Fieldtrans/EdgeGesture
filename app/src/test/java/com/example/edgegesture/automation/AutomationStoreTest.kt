package com.example.edgegesture.automation

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

class AutomationStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()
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

    @Test
    fun parseRootReplacesNonArrayFieldsWithEmptyArrays() {
        val root = AutomationStore.parseRoot("""{"tasks":"oops","history":42}""")
        assertEquals(0, root.getJSONArray("tasks").length())
        assertEquals(0, root.getJSONArray("history").length())
    }

    @Test
    fun appendHistorySkipsMalformedEntries() {
        val old =
            JSONArray()
                .put("corrupt-string")
                .put(JSONObject().put("id", "valid-old").put("name", "n").put("message", "m").put("at", 1L))
                .put(123)
        val updated = AutomationStore.appendHistory(old, "new", "Task", "OK", 2L)
        assertEquals(2, updated.length())
        assertEquals("new", updated.getJSONObject(0).getString("id"))
        assertEquals("valid-old", updated.getJSONObject(1).getString("id"))
    }

    @Test
    fun readRootFromFilesFallsBackThroughAtomicAndPersistentBackups() {
        val primary = tempFolder.newFile("automation.json")
        val atomicBak = tempFolder.newFile("automation.json.bak")
        val persistentBak = tempFolder.newFile("automation.json.backup")

        val validJson = JSONObject().put("tasks", JSONArray().put(validTask.toJson())).put("history", JSONArray()).toString()
        primary.writeText("{corrupt", Charsets.UTF_8)
        atomicBak.writeText("not-json", Charsets.UTF_8)
        persistentBak.writeText(validJson, Charsets.UTF_8)

        val recovered = AutomationStore.readRootFromFiles(primary, atomicBak, persistentBak)
        assertEquals(listOf("task-1"), AutomationStore.tasks(recovered).map { it.id })

        // When atomic .bak is valid, prefer it over older persistent backup
        val bakTask = validTask.copy(id = "from-atomic-bak")
        atomicBak.writeText(
            JSONObject().put("tasks", JSONArray().put(bakTask.toJson())).put("history", JSONArray()).toString(),
            Charsets.UTF_8,
        )
        val fromAtomic = AutomationStore.readRootFromFiles(primary, atomicBak, persistentBak)
        assertEquals(listOf("from-atomic-bak"), AutomationStore.tasks(fromAtomic).map { it.id })

        // When all files are corrupt, return empty root rather than throwing
        persistentBak.writeText("[]", Charsets.UTF_8)
        atomicBak.writeText("[]", Charsets.UTF_8)
        val empty = AutomationStore.readRootFromFiles(primary, atomicBak, persistentBak)
        assertEquals(0, empty.getJSONArray("tasks").length())
        assertEquals(0, empty.getJSONArray("history").length())
    }

    @Test
    fun readRootFromFilesReturnsEmptyWhenNoFilesExist() {
        val root = tempFolder.root
        val result =
            AutomationStore.readRootFromFiles(
                primaryFile = root.resolve("missing.json"),
                atomicBakFile = root.resolve("missing.json.bak"),
                persistentBakFile = root.resolve("missing.json.backup"),
            )
        assertEquals(0, result.getJSONArray("tasks").length())
        assertEquals(0, result.getJSONArray("history").length())
    }

    @Test
    fun parseRunHistorySkipsMalformedRows() {
        val history =
            JSONArray()
                .put(JSONObject().put("name", "签到").put("message", "完成").put("at", 100L))
                .put("bad-entry")
                .put(JSONObject().put("name", "").put("message", "blank").put("at", 200L))
                .put(JSONObject().put("name", "无效时间").put("message", "bad").put("at", -5L))
                .put(JSONObject().put("name", "任务二").put("message", "已停止").put("at", 300L))
        val parsed = parseRunHistory(JSONObject().put("history", history))
        assertEquals(listOf("签到", "任务二"), parsed.map { it.name })
        assertEquals(listOf(100L, 300L), parsed.map { it.at })
    }

    @Test
    fun tasksPreservesWeekdayMaskAndCatchUpAndSkipsInvalidMasks() {
        val custom =
            validTask.copy(
                id = "weekday-task",
                daysOfWeek = AutomationTask.WEEKDAYS_MASK,
                catchUpOnUnlock = false,
            )
        val badMask = validTask.toJson().put("id", "bad-mask").put("daysOfWeek", 999)
        val legacyDefault =
            validTask.toJson().apply {
                put("id", "legacy-task")
                remove("daysOfWeek")
                remove("catchUpOnUnlock")
            }
        val array = JSONArray().put(custom.toJson()).put(badMask).put(legacyDefault)
        val parsed = AutomationStore.tasks(JSONObject().put("tasks", array))
        assertEquals(listOf("weekday-task", "legacy-task"), parsed.map { it.id })
        assertEquals(AutomationTask.WEEKDAYS_MASK, parsed[0].daysOfWeek)
        assertEquals(false, parsed[0].catchUpOnUnlock)
        assertEquals(AutomationTask.ALL_DAYS_MASK, parsed[1].daysOfWeek)
        assertEquals(true, parsed[1].catchUpOnUnlock)
    }
}
