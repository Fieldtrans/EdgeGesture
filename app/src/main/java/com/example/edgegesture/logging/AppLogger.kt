package com.example.edgegesture.logging

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.util.Log
import com.example.edgegesture.CrashReporter
import com.example.edgegesture.DebugLog
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.RuntimeGestureConfig
import com.example.edgegesture.SavedConfigProvider
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.utils.t
import timber.log.Timber
import java.io.File
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

object AppLogger {
    private const val LOG_DIR_NAME = "logs"
    private const val HOOK_BUFFER_LIMIT = 250
    private const val HOOK_FLUSH_DEBOUNCE_MS = 1_200L
    private const val DEFAULT_LOGCAT_TAG = "EdgeGesture"
    private val IMMEDIATE_FLUSH_CATEGORIES = setOf("Hook", "Config", "Action", "Crash")

    private val appInitialized = AtomicBoolean(false)
    private val hookInitialized = AtomicBoolean(false)
    private val storeLock = Any()

    @Volatile private var logStore: RollingLogStore? = null

    @Volatile private var defaultSource: LogSource = LogSource.APP

    @Volatile private var hookTree: XposedHookTree? = null

    private val xposedLogMethod: Method? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            Class.forName("de.robv.android.xposed.XposedBridge")
                .getMethod("log", String::class.java)
        }.getOrNull()
    }

    fun initApp(context: Context) {
        val appContext = context.applicationContext ?: context
        ensureStore(appContext)
        if (!appInitialized.compareAndSet(false, true)) return
        defaultSource = LogSource.APP
        Timber.plant(LogcatTree())
        Timber.plant(RollingFileTree(ensureStore(appContext)))
    }

    fun initHook() {
        if (!hookInitialized.compareAndSet(false, true)) return
        defaultSource = LogSource.HOOK
        val tree = XposedHookTree()
        hookTree = tree
        Timber.plant(tree)
    }

    fun attachHookContext(
        context: Context,
        flushHandler: Handler,
    ) {
        initHook()
        hookTree?.attach(context, flushHandler)
    }

    fun d(
        category: String,
        message: String,
        source: LogSource = defaultSource,
    ) {
        log(LogLevel.DEBUG, source, category, message, null)
    }

    fun i(
        category: String,
        message: String,
        source: LogSource = defaultSource,
    ) {
        log(LogLevel.INFO, source, category, message, null)
    }

    fun w(
        category: String,
        message: String,
        throwable: Throwable? = null,
        source: LogSource = defaultSource,
    ) {
        log(LogLevel.WARN, source, category, message, throwable)
    }

    fun e(
        category: String,
        message: String,
        throwable: Throwable? = null,
        source: LogSource = defaultSource,
    ) {
        log(LogLevel.ERROR, source, category, message, throwable)
    }

    fun a11y(
        level: LogLevel,
        category: String,
        message: String,
        throwable: Throwable? = null,
    ) {
        log(level, LogSource.A11Y, category, message, throwable)
    }

    fun recordRemoteHookLines(
        context: Context,
        lines: List<String>,
    ) {
        if (lines.isEmpty()) return
        ensureStore(context).appendBatchAsync(lines)
    }

    fun recordCrash(
        context: Context,
        throwable: Throwable,
        threadName: String,
    ) {
        val stack = Log.getStackTraceString(throwable).ifBlank { throwable.toString() }
        val entry =
            LogRecord(
                timestampText = formatTimestamp(),
                level = LogLevel.ERROR,
                source = LogSource.CRASH,
                category = "Crash",
                message = "Uncaught exception on thread=$threadName\n$stack",
            ).formatLine()
        ensureStore(context).appendNow(entry)
    }

    fun readRecords(
        context: Context,
        maxRecords: Int = 300,
    ): List<LogRecord> {
        return ensureStore(context).readRecords(maxRecords)
    }

    fun clear(context: Context) {
        ensureStore(context).clear()
        CrashReporter.clearCrashLog(context)
    }

    fun hasAnyActiveAction(settings: SettingsState): Boolean {
        val sideActive =
            GestureConfig.edges.any { edge ->
                val hasSwipe =
                    settings.isSwipeEnabledForEdge(edge) &&
                        listOf(
                            GestureConfig.GESTURE_SWIPE_UP,
                            GestureConfig.GESTURE_SWIPE_DOWN,
                            GestureConfig.GESTURE_SWIPE_IN,
                        ).any { gesture -> hasActiveAction(settings, edge, gesture) }
                val hasDoubleTap =
                    settings.isDoubleTapEnabledForEdge(edge) &&
                        hasActiveAction(settings, edge, GestureConfig.GESTURE_DOUBLE_CLICK)
                val hasLongPress = hasActiveAction(settings, edge, GestureConfig.GESTURE_LONG_PRESS)
                hasSwipe || hasDoubleTap || hasLongPress
            }
        val bottomActive =
            settings.bottomEdgeEnabled &&
                GestureConfig.bottomZones.any { zone ->
                    GestureConfig.bottomGestures.any { gesture ->
                        val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                        val fallback = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                        (settings.actionByKey[zoneKey] ?: fallback) != GestureConfig.ACTION_NONE
                    }
                }
        return sideActive || bottomActive
    }

    private fun hasActiveAction(
        settings: SettingsState,
        edge: String,
        gesture: String,
    ): Boolean {
        val baseKey = GestureConfig.actionKey(edge, gesture)
        val baseAction = settings.actionByKey[baseKey] ?: GestureConfig.ACTION_NONE
        if (!settings.zoneActionsEnabled) {
            return baseAction != GestureConfig.ACTION_NONE
        }
        return GestureConfig.zones.any { zone ->
            val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
            (settings.actionByKey[zoneKey] ?: baseAction) != GestureConfig.ACTION_NONE
        }
    }

    fun diagnoseConfigWarnings(
        settings: SettingsState,
        hookStatus: HookStatus,
    ): List<String> {
        val warnings = mutableListOf<String>()
        if (!hookStatus.active) {
            warnings.add(
                t(
                    "运行引擎未激活：LSPosed 与无障碍模式均未就绪。",
                    "No engine active: neither LSPosed nor Accessibility is ready.",
                ),
            )
        }
        if (!settings.enabled) {
            warnings.add(
                t(
                    "总开关已关闭：边缘手势当前处于暂停状态。",
                    "Master switch is off: edge gestures are currently paused.",
                ),
            )
        } else {
            if (!settings.swipeGesturesEnabled && !settings.doubleTapEnabled && !settings.bottomEdgeEnabled) {
                warnings.add(
                    t(
                        "「边缘滑动」与「边缘双击」开关均为关闭，目前仅长按动作可触发。",
                        "Both Edge Swipes and Double-Tap switches are off; only Long-Press can trigger.",
                    ),
                )
            }
            if (!hasAnyActiveAction(settings)) {
                warnings.add(
                    t(
                        "当前没有任何已生效的边缘动作，请到「手势动作」中配置并开启。",
                        "No edge actions are active. Configure and enable one in Gesture Actions.",
                    ),
                )
            }
        }
        return warnings
    }

    fun buildDiagnosticReport(
        context: Context,
        settings: SettingsState,
        hookStatus: HookStatus,
        records: List<LogRecord>,
    ): String {
        val appVersion =
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                "${info.versionName} (${info.longVersionCode})"
            }.getOrDefault("unknown")
        val bootCount = DebugLog.currentBootCount(context)
        val warnings = diagnoseConfigWarnings(settings, hookStatus)
        val crashLog = CrashReporter.getLastCrashLog(context)?.trim()

        return buildString {
            appendLine("=== EdgeGesture Diagnostic Report ===")
            appendLine("Generated: ${formatTimestamp()}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("App Version: $appVersion")
            appendLine("Boot Count: $bootCount")
            appendLine()
            appendLine("--- Engine Status ---")
            appendLine(
                "active=${hookStatus.active} enhanced=${hookStatus.enhancedActive} " +
                    "a11y=${hookStatus.accessibilityActive} lsposedLoaded=${hookStatus.lsposedLoaded}",
            )
            appendLine("statusText=${hookStatus.text}")
            appendLine()
            appendLine("--- Config Summary ---")
            appendLine(
                "enabled=${settings.enabled} " +
                    "swipe=L:${settings.leftSwipeGesturesEnabled}/R:${settings.rightSwipeGesturesEnabled} " +
                    "doubleTap=L:${settings.leftDoubleTapEnabled}/R:${settings.rightDoubleTapEnabled} " +
                    "zones=${settings.zoneActionsEnabled} " +
                    "edgeWidth=${settings.edgeWidthDp}dp angle=${settings.swipeAngleDegrees}° " +
                    "distance=${settings.swipeDistanceDp}dp style=${settings.pointerControlStyle}",
            )
            appendLine(
                "pauseLandscape=${settings.pauseInLandscape} pauseKeyboard=${settings.pauseOnKeyboard} " +
                    "bottomEdge=${settings.bottomEdgeEnabled} excludeRecents=${settings.excludeFromRecents} " +
                    "blockedApps=${settings.blockedPackages.size} verboseLogging=${settings.verboseLogging}",
            )
            GestureConfig.edges.forEach { edge ->
                val summary =
                    GestureConfig.gestures.joinToString(", ") { gesture ->
                        val base = settings.actionByKey[GestureConfig.actionKey(edge, gesture)] ?: GestureConfig.ACTION_NONE
                        "$gesture=$base"
                    }
                appendLine("$edge: $summary")
            }
            if (settings.bottomEdgeEnabled) {
                val bottomSummary =
                    GestureConfig.bottomZones.joinToString(" | ") { zone ->
                        val acts =
                            GestureConfig.bottomGestures.joinToString(",") { gesture ->
                                val key = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                                val fallback = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                                "$gesture=${settings.actionByKey[key] ?: fallback}"
                            }
                        "$zone:[$acts]"
                    }
                appendLine("bottom: $bottomSummary")
            }
            if (warnings.isNotEmpty()) {
                appendLine()
                appendLine("--- Diagnostic Warnings ---")
                warnings.forEach { appendLine("! $it") }
            }
            appendLine()
            appendLine("--- Recent Logs (${records.size}) ---")
            records.forEach { appendLine(it.formatLine()) }
            if (!crashLog.isNullOrBlank()) {
                appendLine()
                appendLine("--- Last Crash Log ---")
                appendLine(crashLog)
            }
        }
    }

    private fun log(
        level: LogLevel,
        source: LogSource,
        category: String,
        message: String,
        throwable: Throwable?,
    ) {
        if (level == LogLevel.DEBUG && !RuntimeGestureConfig.verboseLogging) return
        val tag = "${source.label}|$category"
        runCatching {
            val tree = Timber.tag(tag)
            when (level) {
                LogLevel.DEBUG -> if (throwable != null) tree.d(throwable, "%s", message) else tree.d("%s", message)
                LogLevel.INFO -> if (throwable != null) tree.i(throwable, "%s", message) else tree.i("%s", message)
                LogLevel.WARN -> if (throwable != null) tree.w(throwable, "%s", message) else tree.w("%s", message)
                LogLevel.ERROR -> if (throwable != null) tree.e(throwable, "%s", message) else tree.e("%s", message)
            }
        }
    }

    private fun ensureStore(context: Context): RollingLogStore {
        val existing = logStore
        if (existing != null) return existing
        return synchronized(storeLock) {
            logStore ?: RollingLogStore(File(resolveLogBaseDir(context), LOG_DIR_NAME)).also {
                logStore = it
            }
        }
    }

    private fun resolveLogBaseDir(context: Context): File {
        val deviceFiles =
            runCatching { context.createDeviceProtectedStorageContext().filesDir }.getOrNull()
        return deviceFiles ?: context.filesDir
    }

    private fun parseTag(tag: String?): Pair<LogSource, String> {
        if (tag.isNullOrBlank()) return defaultSource to "Runtime"
        val sep = tag.indexOf('|')
        if (sep <= 0 || sep >= tag.lastIndex) return defaultSource to tag
        return LogSource.fromLabel(tag.substring(0, sep)) to tag.substring(sep + 1)
    }

    private fun writeXposed(line: String): Boolean {
        val method = xposedLogMethod ?: return false
        return runCatching {
            method.invoke(null, line)
            true
        }.getOrDefault(false)
    }

    private class LogcatTree : Timber.Tree() {
        override fun log(
            priority: Int,
            tag: String?,
            message: String,
            t: Throwable?,
        ) {
            if (priority == Log.DEBUG && !RuntimeGestureConfig.verboseLogging) return
            val (_, category) = parseTag(tag)
            val logTag = "$DEFAULT_LOGCAT_TAG/$category"
            runCatching {
                Log.println(priority, logTag, message)
            }
        }
    }

    private class RollingFileTree(
        private val store: RollingLogStore,
    ) : Timber.Tree() {
        override fun log(
            priority: Int,
            tag: String?,
            message: String,
            t: Throwable?,
        ) {
            if (priority == Log.DEBUG && !RuntimeGestureConfig.verboseLogging) return
            val (source, category) = parseTag(tag)
            val entry =
                LogRecord(
                    timestampText = formatTimestamp(),
                    level = LogLevel.fromPriority(priority),
                    source = source,
                    category = category,
                    message = message,
                ).formatLine()
            store.appendAsync(entry)
        }
    }

    private class XposedHookTree : Timber.Tree() {
        private val bufferLock = Any()
        private val pendingLines = ArrayDeque<String>()

        @Volatile private var hookContext: Context? = null

        @Volatile private var flushHandler: Handler? = null

        @Volatile private var flushScheduled = false

        private val flushRunnable =
            Runnable {
                flushScheduled = false
                flushNow()
            }

        fun attach(
            context: Context,
            handler: Handler,
        ) {
            hookContext = context
            flushHandler = handler
            scheduleFlush()
        }

        override fun log(
            priority: Int,
            tag: String?,
            message: String,
            t: Throwable?,
        ) {
            if (priority == Log.DEBUG && !RuntimeGestureConfig.verboseLogging) return
            val (_, category) = parseTag(tag)
            val level = LogLevel.fromPriority(priority)
            val xposedLine = "$DEFAULT_LOGCAT_TAG: [$category] $message"
            writeXposed(xposedLine)
            runCatching {
                Log.println(priority, DEFAULT_LOGCAT_TAG, "[$category] $message")
            }

            val formatted =
                LogRecord(
                    timestampText = formatTimestamp(),
                    level = level,
                    source = LogSource.HOOK,
                    category = category,
                    message = message,
                ).formatLine()
            synchronized(bufferLock) {
                if (pendingLines.size >= HOOK_BUFFER_LIMIT) {
                    pendingLines.removeFirst()
                }
                pendingLines.addLast(formatted)
            }

            val shouldFlush =
                priority >= Log.WARN ||
                    category in IMMEDIATE_FLUSH_CATEGORIES ||
                    RuntimeGestureConfig.verboseLogging
            if (shouldFlush) {
                scheduleFlush()
            }
        }

        private fun scheduleFlush() {
            val handler = flushHandler ?: return
            if (flushScheduled) return
            flushScheduled = true
            handler.postDelayed(flushRunnable, HOOK_FLUSH_DEBOUNCE_MS)
        }

        private fun flushNow() {
            val context = hookContext ?: return
            val batch =
                synchronized(bufferLock) {
                    if (pendingLines.isEmpty()) return
                    ArrayList(pendingLines).also { pendingLines.clear() }
                }
            val result =
                runCatching {
                    val extras =
                        Bundle().apply {
                            putStringArrayList(SavedConfigProvider.EXTRA_LOG_LINES, batch)
                        }
                    context.contentResolver.call(
                        Uri.parse("content://${SavedConfigProvider.AUTHORITY}"),
                        SavedConfigProvider.METHOD_APPEND_LOGS,
                        null,
                        extras,
                    ) != null
                }.getOrDefault(false)
            if (!result) {
                synchronized(bufferLock) {
                    for (i in batch.lastIndex downTo 0) {
                        if (pendingLines.size >= HOOK_BUFFER_LIMIT) break
                        pendingLines.addFirst(batch[i])
                    }
                }
            }
        }
    }
}
