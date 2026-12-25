package com.example.edgegesture.automation

import android.content.Context
import android.util.AtomicFile
import com.example.edgegesture.DebugLog
import com.example.edgegesture.ui.utils.t
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** All writes happen in the app process, serialized across UI and Binder calls. */
object AutomationStore {
    private const val BACKUP_SUFFIX = ".backup"

    private fun emptyRoot(): JSONObject = JSONObject().put("tasks", JSONArray()).put("history", JSONArray())

    private fun baseFile(context: Context): File = File(context.createDeviceProtectedStorageContext().filesDir, "automation.json")

    private fun file(context: Context) = AtomicFile(baseFile(context))

    internal fun parseRoot(text: String): JSONObject {
        val root = JSONObject(text)
        if (root.optJSONArray("tasks") == null) root.put("tasks", JSONArray())
        if (root.optJSONArray("history") == null) root.put("history", JSONArray())
        return root
    }

    internal fun readRootFromFiles(
        primaryFile: File,
        atomicBakFile: File,
        persistentBakFile: File,
    ): JSONObject {
        if (!primaryFile.exists() && !atomicBakFile.exists() && !persistentBakFile.exists()) {
            return emptyRoot()
        }
        val candidates = listOf(primaryFile, atomicBakFile, persistentBakFile)
        for (candidate in candidates) {
            if (!candidate.exists()) continue
            val parsed = runCatching { parseRoot(candidate.readText(Charsets.UTF_8)) }.getOrNull()
            if (parsed != null) return parsed
        }
        return emptyRoot()
    }

    internal fun writeBackupAtomic(
        backupFile: File,
        payload: ByteArray,
    ) {
        val backupAtomic = AtomicFile(backupFile)
        val out = backupAtomic.startWrite()
        try {
            out.write(payload)
            backupAtomic.finishWrite(out)
        } catch (error: Throwable) {
            backupAtomic.failWrite(out)
            throw error
        }
    }

    @Synchronized
    fun read(context: Context): JSONObject {
        val base = baseFile(context)
        val atomicBakFile = File(base.path + ".bak")
        val persistentBakFile = File(base.path + BACKUP_SUFFIX)
        return readRootFromFiles(base, atomicBakFile, persistentBakFile)
    }

    @Synchronized
    fun tasksJson(context: Context): String {
        val data = read(context)
        val tasksArray = data.optJSONArray("tasks") ?: JSONArray()
        return JSONObject().put("tasks", tasksArray).toString()
    }

    private fun write(
        context: Context,
        data: JSONObject,
    ) {
        // Bundle strings are UTF-16 in Binder; reserve ample room for transaction overhead.
        require(data.getJSONArray("tasks").toString().length <= 150_000) {
            t("任务存储已满，请删除部分轨迹或任务", "Task storage full; remove old tasks or recordings")
        }
        val base = baseFile(context)
        val file = AtomicFile(base)
        val payload = data.toString().toByteArray(Charsets.UTF_8)
        val output = file.startWrite()
        try {
            output.write(payload)
            file.finishWrite(output)
        } catch (error: Throwable) {
            file.failWrite(output)
            throw error
        }
        // Keep a separate last-known-good backup because AtomicFile deletes its internal .bak after finishWrite.
        runCatching {
            writeBackupAtomic(File(base.path + BACKUP_SUFFIX), payload)
        }.onFailure {
            DebugLog.info("automation backup write failed: ${it.message}")
        }
    }

    fun tasks(data: JSONObject): List<AutomationTask> {
        val tasks = data.optJSONArray("tasks") ?: return emptyList()
        return (0 until tasks.length()).mapNotNull { index ->
            runCatching { AutomationTask.fromJson(tasks.getJSONObject(index)) }.getOrNull()
        }
    }

    @Synchronized
    fun save(
        context: Context,
        task: AutomationTask,
    ) {
        AutomationTask.fromJson(task.toJson())
        val data = read(context)
        val old = tasks(data)
        require(old.size < 30 || old.any { it.id == task.id }) { t("最多保存 30 个任务", "At most 30 tasks allowed") }
        val current = old.firstOrNull { it.id == task.id }
        val next = task.copy(lastAttemptDay = current?.lastAttemptDay ?: task.lastAttemptDay)
        data.put("tasks", JSONArray().apply { (old.filterNot { it.id == task.id } + next).forEach { put(it.toJson()) } })
        write(context, data)
    }

    @Synchronized
    fun delete(
        context: Context,
        id: String,
    ) {
        val data = read(context)
        data.put("tasks", JSONArray().apply { tasks(data).filterNot { it.id == id }.forEach { put(it.toJson()) } })
        write(context, data)
    }

    @Synchronized
    fun claimDay(
        context: Context,
        id: String,
        day: String,
    ): Boolean {
        if (runCatching { LocalDate.parse(day) }.isFailure) return false
        val data = read(context)
        val tasks = tasks(data)
        val task = tasks.firstOrNull { it.id == id } ?: return false
        if (!task.enabled || task.steps.isEmpty() || task.lastAttemptDay >= day) return false
        data.put(
            "tasks",
            JSONArray().apply {
                tasks.forEach { put((if (it.id == id) it.copy(lastAttemptDay = day) else it).toJson()) }
            },
        )
        write(context, data)
        return true
    }

    @Synchronized
    fun record(
        context: Context,
        task: AutomationTask,
    ) {
        val data = read(context)
        val current = tasks(data).firstOrNull { it.id == task.id } ?: return
        save(context, current.copy(width = task.width, height = task.height, rotation = task.rotation, steps = task.steps, enabled = false))
    }

    @Synchronized
    fun log(
        context: Context,
        id: String,
        name: String,
        message: String,
    ) {
        val data = read(context)
        val old = data.optJSONArray("history") ?: JSONArray()
        val history = appendHistory(old, id, name, message, System.currentTimeMillis())
        data.put("history", history)
        write(context, data)
    }

    internal fun appendHistory(
        old: JSONArray,
        id: String,
        name: String,
        message: String,
        at: Long,
    ): JSONArray {
        val history =
            JSONArray().put(
                JSONObject()
                    .put("id", id)
                    .put("name", name.take(80))
                    .put("message", message.take(200))
                    .put("at", at),
            )
        for (i in 0 until old.length()) {
            if (history.length() >= 100) break
            old.optJSONObject(i)?.let { history.put(it) }
        }
        return history
    }
}
