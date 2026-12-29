package com.example.edgegesture

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.example.edgegesture.automation.AutomationBridge
import com.example.edgegesture.automation.AutomationStore
import com.example.edgegesture.automation.AutomationTask
import com.example.edgegesture.logging.AppLogger
import org.json.JSONObject

/** Reads preferences as the app UID, including before the first unlock. */
class SavedConfigProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(
        method: String,
        arg: String?,
        extras: Bundle?,
    ): Bundle? {
        if (method.startsWith("auto_")) {
            val uid = Binder.getCallingUid()
            check(uid == Process.SYSTEM_UID || uid == Process.myUid()) { "Automation caller denied" }
            val ctx = requireNotNull(context)
            return Bundle().apply {
                when (method) {
                    "auto_engine" -> putBinder("engine", AutomationBridge.engine)
                    "auto_connect" -> {
                        check(uid == Process.SYSTEM_UID)
                        AutomationBridge.engine = requireNotNull(extras?.getBinder("engine"))
                        putString("json", AutomationStore.tasksJson(ctx))
                    }
                    "auto_read" -> putString("json", AutomationStore.tasksJson(ctx))
                    "auto_record", "auto_log", "auto_claim" -> {
                        check(uid == Process.SYSTEM_UID)
                        val json = JSONObject(requireNotNull(extras?.getString("json")))
                        when (method) {
                            "auto_record" -> AutomationStore.record(ctx, AutomationTask.fromJson(json))
                            "auto_log" -> AutomationStore.log(ctx, json.getString("id"), json.getString("name"), json.getString("message"))
                            "auto_claim" ->
                                putBoolean(
                                    "claimed",
                                    AutomationStore.claimDay(ctx, json.getString("id"), json.getString("day")),
                                )
                        }
                    }
                    else -> error("Unknown automation method")
                }
            }
        }
        if (method == METHOD_REPORT_STATUS) {
            val uid = Binder.getCallingUid()
            check(uid == Process.SYSTEM_UID || uid == Process.myUid()) { "Status caller denied" }
            val ctx = requireNotNull(context)
            val key = extras?.getString(EXTRA_STATUS_KEY) ?: return null
            val value = extras.getLong(EXTRA_STATUS_VALUE, 0L)
            val bootCount = extras.getInt(EXTRA_STATUS_BOOT_COUNT, -1)
            val message = extras.getString(EXTRA_STATUS_MESSAGE, "") ?: ""
            updateStatus(ctx, key, value, bootCount, message)
            return Bundle()
        }
        if (method == METHOD_APPEND_LOGS) {
            val uid = Binder.getCallingUid()
            check(uid == Process.SYSTEM_UID || uid == Process.myUid()) { "Log caller denied" }
            val ctx = requireNotNull(context)
            val lines = extras?.getStringArrayList(EXTRA_LOG_LINES)
            if (!lines.isNullOrEmpty()) {
                AppLogger.recordRemoteHookLines(ctx, lines)
            }
            return Bundle()
        }
        if (method == METHOD_RUN_SHELL_COMMAND) {
            val uid = Binder.getCallingUid()
            check(uid == Process.SYSTEM_UID || uid == Process.myUid()) { "Shell caller denied" }
            val ctx = requireNotNull(context)
            val commandId = extras?.getString(EXTRA_SHELL_COMMAND_ID) ?: arg
            if (!commandId.isNullOrBlank()) {
                ShellCommandExecutor.executeByIdAsync(ctx, commandId)
            }
            return Bundle()
        }
        if (method != METHOD_READ) return null
        // ContentProvider.call does not enforce readPermission automatically.
        val ctx = requireNotNull(context)
        ctx.enforceCallingOrSelfPermission(android.Manifest.permission.DUMP, "System config reader only")
        return SavedConfigBroadcaster.buildIntent(ctx).extras
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    data class StatusSnapshot(
        val loadedAt: Long,
        val startedAt: Long,
        val bootCount: Int,
        val message: String,
        val hasData: Boolean,
    )

    companion object {
        const val AUTHORITY = "com.example.edgegesture.savedconfig"
        const val METHOD_READ = "read"
        const val METHOD_REPORT_STATUS = "report_status"
        const val METHOD_APPEND_LOGS = "append_logs"
        const val METHOD_RUN_SHELL_COMMAND = "run_shell_command"
        const val EXTRA_STATUS_KEY = "status_key"
        const val EXTRA_STATUS_VALUE = "status_value"
        const val EXTRA_STATUS_BOOT_COUNT = "status_boot_count"
        const val EXTRA_STATUS_MESSAGE = "status_message"
        const val EXTRA_LOG_LINES = "log_lines"
        const val EXTRA_SHELL_COMMAND_ID = "shell_command_id"

        @Volatile private var statusSnapshot =
            StatusSnapshot(
                loadedAt = 0L,
                startedAt = 0L,
                bootCount = -1,
                message = "",
                hasData = false,
            )

        fun readCachedStatus(): StatusSnapshot = statusSnapshot

        internal fun isValidStatusKey(key: String): Boolean {
            return key == GestureConfig.KEY_STATUS_LOADED_AT || key == GestureConfig.KEY_STATUS_STARTED_AT
        }

        internal fun nextStatusSnapshot(
            previous: StatusSnapshot,
            key: String,
            value: Long,
            bootCount: Int,
            message: String,
        ): StatusSnapshot {
            val bootRolledOver = bootCount >= 0 && previous.bootCount >= 0 && bootCount != previous.bootCount
            val baseLoadedAt = if (bootRolledOver) 0L else previous.loadedAt
            val baseStartedAt = if (bootRolledOver) 0L else previous.startedAt
            val nextBootCount = if (bootCount >= 0) bootCount else previous.bootCount
            return StatusSnapshot(
                loadedAt = if (key == GestureConfig.KEY_STATUS_LOADED_AT) value else baseLoadedAt,
                startedAt = if (key == GestureConfig.KEY_STATUS_STARTED_AT) value else baseStartedAt,
                bootCount = nextBootCount,
                message = message,
                hasData = true,
            )
        }

        internal fun updateStatus(
            context: Context,
            key: String,
            value: Long,
            bootCount: Int,
            message: String,
        ) {
            if (!isValidStatusKey(key)) return
            synchronized(this) {
                statusSnapshot = nextStatusSnapshot(statusSnapshot, key, value, bootCount, message)
            }

            runCatching {
                context.createDeviceProtectedStorageContext()
                    .getSharedPreferences(GestureConfig.STATUS_PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(key, value)
                    .putInt(GestureConfig.KEY_STATUS_BOOT_COUNT, bootCount)
                    .putString(GestureConfig.KEY_STATUS_LAST_MESSAGE, message)
                    .apply()
            }
        }
    }
}
