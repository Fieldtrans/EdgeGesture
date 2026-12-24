package com.example.edgegesture

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.lang.reflect.Method

object DebugLog {
    private const val TAG = "EdgeGesture"

    private val xposedLogMethod: Method? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            Class.forName("de.robv.android.xposed.XposedBridge")
                .getMethod("log", String::class.java)
        }.getOrNull()
    }

    fun info(message: String) {
        write(message)
    }

    fun always(message: String) {
        write(message)
    }

    private fun write(message: String) {
        val line = "$TAG: $message"
        if (!writeXposed(line)) {
            Log.i(TAG, message)
        }
    }

    private fun writeXposed(line: String): Boolean {
        val method = xposedLogMethod ?: return false
        return try {
            method.invoke(null, line)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun markStatus(
        context: Context,
        key: String,
        message: String,
    ) {
        writeStatus(context, key, SystemClock.elapsedRealtime(), message)
    }

    fun clearStatus(
        context: Context,
        key: String,
        message: String,
    ) {
        writeStatus(context, key, 0L, message)
    }

    fun currentBootCount(context: Context): Int {
        return runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
    }

    fun isStatusFresh(
        timestamp: Long,
        nowElapsedMs: Long,
        savedBootCount: Int,
        currentBootCount: Int,
    ): Boolean {
        if (timestamp <= 0L || timestamp > nowElapsedMs) return false
        if (savedBootCount >= 0 && currentBootCount >= 0) {
            return savedBootCount == currentBootCount
        }
        return true
    }

    private fun writeStatus(
        context: Context,
        key: String,
        value: Long,
        message: String,
    ) {
        val bootCount = currentBootCount(context)
        val reportedViaProvider =
            runCatching {
                val bundle =
                    Bundle().apply {
                        putString(SavedConfigProvider.EXTRA_STATUS_KEY, key)
                        putLong(SavedConfigProvider.EXTRA_STATUS_VALUE, value)
                        putInt(SavedConfigProvider.EXTRA_STATUS_BOOT_COUNT, bootCount)
                        putString(SavedConfigProvider.EXTRA_STATUS_MESSAGE, message)
                    }
                context.contentResolver.call(
                    Uri.parse("content://${SavedConfigProvider.AUTHORITY}"),
                    SavedConfigProvider.METHOD_REPORT_STATUS,
                    null,
                    bundle,
                ) != null
            }.getOrDefault(false)
        if (reportedViaProvider) return

        try {
            val moduleContext =
                context.createPackageContext(
                    "com.example.edgegesture",
                    Context.CONTEXT_IGNORE_SECURITY,
                )
            moduleContext.createDeviceProtectedStorageContext()
                .getSharedPreferences(GestureConfig.STATUS_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(key, value)
                .putInt(GestureConfig.KEY_STATUS_BOOT_COUNT, bootCount)
                .putString(GestureConfig.KEY_STATUS_LAST_MESSAGE, message)
                .commit()
        } catch (t: Throwable) {
            always("status write failed: ${t.message}")
        }
    }
}
