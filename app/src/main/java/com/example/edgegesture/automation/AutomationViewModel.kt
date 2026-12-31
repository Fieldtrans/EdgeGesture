package com.example.edgegesture.automation

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.edgegesture.EdgeAccessibilityService
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

internal data class LauncherApp(val label: String, val packageName: String, val activityName: String)

internal data class RunHistory(val name: String, val message: String, val at: Long)

internal data class AutomationUiState(
    val tasks: List<AutomationTask> = emptyList(),
    val apps: List<LauncherApp> = emptyList(),
    val appsLoaded: Boolean = true,
    val history: List<RunHistory> = emptyList(),
    val lsposedConnected: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val needsExactAlarm: Boolean = false,
    val needsBatteryWhitelist: Boolean = false,
    val loading: Boolean = false,
    val pending: Boolean = false,
    val busy: Boolean = false,
    val status: String = "",
    val error: String? = null,
)

internal fun parseRunHistory(stored: JSONObject): List<RunHistory> {
    val logs = stored.optJSONArray("history") ?: return emptyList()
    return (0 until logs.length()).mapNotNull { index ->
        val row = logs.optJSONObject(index) ?: return@mapNotNull null
        val name = row.optString("name", "")
        val message = row.optString("message", "")
        val at = row.optLong("at", -1L)
        if (name.isBlank() || at < 0L) null else RunHistory(name, message, at)
    }
}

class AutomationViewModel(application: Application) : AndroidViewModel(application) {
    var tasks by mutableStateOf(emptyList<AutomationTask>())
        private set
    internal var apps by mutableStateOf(emptyList<LauncherApp>())
        private set
    internal var appsLoaded by mutableStateOf(false)
        private set
    internal var history by mutableStateOf(emptyList<RunHistory>())
        private set
    var lsposedConnected by mutableStateOf(false)
        private set
    var accessibilityConnected by mutableStateOf(false)
        private set
    var autoXRunning by mutableStateOf(false)
        private set
    var overlayRecording by mutableStateOf(false)
        private set
    var needsExactAlarm by mutableStateOf(false)
        private set
    var needsBatteryWhitelist by mutableStateOf(false)
        private set
    var loading by mutableStateOf(true)
        private set
    var pending by mutableStateOf(false)
        private set
    var mode by mutableStateOf("idle")
        private set
    var status by mutableStateOf(t("正在检查引擎状态…", "Checking engine status…"))
        private set
    var error by mutableStateOf<String?>(null)
        private set
    val busy get() = pending || mode != "idle" || autoXRunning || overlayRecording
    private var appsLoading = false
    private val refreshGeneration = AtomicInteger(0)
    private val context get() = getApplication<Application>()

    fun ensureAppsLoaded() {
        if (appsLoaded || appsLoading) return
        appsLoading = true
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    context.packageManager.queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                        0,
                    ).filter { it.activityInfo.exported && it.activityInfo.packageName != context.packageName }
                        .map {
                            LauncherApp(
                                it.loadLabel(context.packageManager).toString(),
                                it.activityInfo.packageName,
                                it.activityInfo.name,
                            )
                        }
                        .distinctBy { it.packageName + "/" + it.activityName }.sortedBy { it.label }
                }
            }.onSuccess { apps = it }.onFailure { error = it.message }
            appsLoaded = true
            appsLoading = false
        }
    }

    suspend fun refresh() {
        val gen = refreshGeneration.incrementAndGet()
        try {
            val (stored, endpoint) =
                withContext(Dispatchers.IO) {
                    AutomationStore.read(context) to runCatching { AutomationBridge.command(context, "status") }
                }
            if (gen != refreshGeneration.get()) return
            tasks = AutomationStore.tasks(stored).sortedBy { it.createdAt }
            history = parseRunHistory(stored)
            lsposedConnected = endpoint.isSuccess
            accessibilityConnected = EdgeAccessibilityService.activeInstance() != null
            autoXRunning = AccessibilityAutomationRunner.isRunning
            overlayRecording = AutomationRecorderOverlay.isActive
            needsExactAlarm =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == false
            needsBatteryWhitelist =
                context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == false
            val state = endpoint.getOrNull()
            mode = state?.optString("mode", "idle") ?: "idle"
            status =
                when {
                    overlayRecording -> AutomationRecorderOverlay.statusText.ifBlank { t("悬浮标点 / 录制面板运行中…", "Floating overlay active…") }
                    autoXRunning -> AccessibilityAutomationRunner.message
                    mode != "idle" -> state?.optString("message") ?: t("任务进行中", "Task running")
                    accessibilityConnected || lsposedConnected ->
                        t("引擎就绪 · 可运行 AutoX 规则或录制回放", "Ready · Run AutoX rules or recordings")
                    else ->
                        t(
                            "请开启 EdgeGesture 无障碍服务（AutoX 找字/刷视频）或在 LSPosed 启用模块（录制回放）。",
                            "Enable EdgeGesture Accessibility (AutoX) or the LSPosed module (recording).",
                        )
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (gen == refreshGeneration.get()) {
                error = t("读取任务失败：${failure.message}", "Failed to load tasks: ${failure.message}")
            }
        } finally {
            if (gen == refreshGeneration.get()) {
                loading = false
            }
        }
    }

    fun dismissError() {
        error = null
    }

    private fun mutate(work: suspend () -> Unit) {
        if (pending) return
        pending = true
        viewModelScope.launch {
            try {
                work()
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: t("操作失败", "Operation failed")
            } finally {
                pending = false
            }
        }
    }

    fun save(task: AutomationTask) {
        if (busy) return
        mutate {
            withContext(Dispatchers.IO) {
                AutomationStore.save(context, task)
                runCatching { AutomationBridge.command(context, "sync") }
                EdgeAccessibilityService.activeInstance()?.let { AccessibilityAutomationRunner.scheduleNextDailyAlarm(it) }
            }
        }
    }

    fun importTaskJson(
        rawJson: String,
        onImported: (AutomationTask) -> Unit = {},
    ) {
        if (busy || pending) return
        pending = true
        viewModelScope.launch {
            try {
                val imported =
                    withContext(Dispatchers.IO) {
                        val parsed = AutomationTask.fromShareJsonString(rawJson)
                        AutomationStore.save(context, parsed)
                        runCatching { AutomationBridge.command(context, "sync") }
                        EdgeAccessibilityService.activeInstance()?.let { AccessibilityAutomationRunner.scheduleNextDailyAlarm(it) }
                        parsed
                    }
                refresh()
                onImported(imported)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: t("导入任务失败", "Failed to import task")
            } finally {
                pending = false
            }
        }
    }

    fun delete(id: String) {
        if (busy) return
        mutate {
            withContext(Dispatchers.IO) {
                AutomationStore.delete(context, id)
                runCatching { AutomationBridge.command(context, "sync") }
                EdgeAccessibilityService.activeInstance()?.let { AccessibilityAutomationRunner.scheduleNextDailyAlarm(it) }
            }
        }
    }

    fun record(
        id: String,
        useCrosshair: Boolean = true,
    ) {
        if (busy) return
        val task = tasks.firstOrNull { it.id == id }
        val service = EdgeAccessibilityService.activeInstance()
        if (task != null && service != null) {
            val started =
                AutomationRecorderOverlay.start(
                    service = service,
                    task = task,
                    lsposedConnected = lsposedConnected,
                    startInCrosshair = useCrosshair,
                )
            if (!started) {
                error = t("无法启动悬浮标点/录制面板，请稍后重试", "Failed to start floating overlay; try again")
            } else {
                overlayRecording = true
            }
            return
        }
        if (!lsposedConnected) {
            error =
                t(
                    "请先开启 EdgeGesture 无障碍服务以使用悬浮标点 / 录制",
                    "Enable EdgeGesture Accessibility to use the floating recorder",
                )
            return
        }
        val cmd = if (useCrosshair) "record_crosshair" else "record"
        mutate {
            withContext(Dispatchers.IO) { AutomationBridge.command(context, cmd, id) }
            delay(250)
        }
    }

    fun runTask(task: AutomationTask) {
        if (busy) return
        if (task.steps.isEmpty()) {
            error = t("请先添加步骤或录制操作", "Add steps or record gestures first")
            return
        }
        val useAutoX = task.requiresAccessibility || !lsposedConnected
        if (useAutoX) {
            val service = EdgeAccessibilityService.activeInstance()
            if (service == null) {
                error =
                    t(
                        "请先开启 EdgeGesture 无障碍服务以运行 AutoX 任务",
                        "Enable EdgeGesture Accessibility to run AutoX tasks",
                    )
                return
            }
            mutate {
                val started = AccessibilityAutomationRunner.start(service, task, scheduled = false)
                if (!started) error(AccessibilityAutomationRunner.message)
                delay(200)
            }
        } else {
            mutate {
                withContext(Dispatchers.IO) { AutomationBridge.command(context, "run", task.id) }
                delay(250)
            }
        }
    }

    fun stopRunning() {
        mutate {
            if (AutomationRecorderOverlay.isActive) {
                AutomationRecorderOverlay.cancel(t("用户停止", "Stopped by user"))
            }
            if (AccessibilityAutomationRunner.isRunning) {
                AccessibilityAutomationRunner.stop(t("用户点击停止", "Stopped by user"))
            }
            if (mode != "idle" && lsposedConnected) {
                withContext(Dispatchers.IO) { runCatching { AutomationBridge.command(context, "stop") } }
            }
            delay(200)
        }
    }
}
