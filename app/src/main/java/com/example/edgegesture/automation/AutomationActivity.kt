package com.example.edgegesture.automation

import android.app.AlarmManager
import android.app.Application
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.example.edgegesture.EdgeAccessibilityService
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingSwitch
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.haptics.rememberAppHaptics
import com.example.edgegesture.ui.theme.EdgeGestureTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger

class AutomationActivity : ComponentActivity() {
    private val model: AutomationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sendBroadcast(Intent(GestureConfig.ACTION_CONFIG_CHANGED).setPackage("android"))
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    model.refresh()
                    delay(if (model.busy) 900L else 5_000L)
                }
            }
        }
        setContent { EdgeGestureTheme { AutomationScreen(model, ::finish) } }
    }
}

internal data class LauncherApp(val label: String, val packageName: String, val activityName: String)

internal data class RunHistory(val name: String, val message: String, val at: Long)

private enum class TaskTemplate(val label: String, val suffix: String) {
    CheckIn("每日签到", " 签到"),
    VideoFeed("刷视频", " 刷视频"),
    Blank("空白录制", " 任务"),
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
    var status by mutableStateOf("正在检查引擎状态…")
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
            val logs = stored.getJSONArray("history")
            history =
                (0 until logs.length()).map {
                    logs.getJSONObject(it).let { row -> RunHistory(row.getString("name"), row.getString("message"), row.getLong("at")) }
                }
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
                    overlayRecording -> AutomationRecorderOverlay.statusText.ifBlank { "悬浮标点 / 录制面板运行中…" }
                    autoXRunning -> AccessibilityAutomationRunner.message
                    mode != "idle" -> state?.optString("message") ?: "任务进行中"
                    accessibilityConnected || lsposedConnected -> "引擎就绪 · 可运行 AutoX 规则或录制回放"
                    else -> "请开启 EdgeGesture 无障碍服务（AutoX 找字/刷视频）或在 LSPosed 启用模块（录制回放）。"
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (gen == refreshGeneration.get()) {
                error = "读取任务失败：${failure.message}"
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
                error = failure.message ?: "操作失败"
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

    fun record(id: String) {
        if (busy) return
        val task = tasks.firstOrNull { it.id == id }
        val service = EdgeAccessibilityService.activeInstance()
        if (task != null && service != null) {
            val started = AutomationRecorderOverlay.start(service, task, lsposedConnected)
            if (!started) {
                error = "无法启动悬浮标点/录制面板，请稍后重试"
            } else {
                overlayRecording = true
            }
            return
        }
        if (!lsposedConnected) {
            error = "请先开启 EdgeGesture 无障碍服务以使用悬浮标点 / 录制"
            return
        }
        mutate {
            withContext(Dispatchers.IO) { AutomationBridge.command(context, "record", id) }
            delay(250)
        }
    }

    fun runTask(task: AutomationTask) {
        if (busy) return
        if (task.steps.isEmpty()) {
            error = "请先添加步骤或录制操作"
            return
        }
        val useAutoX = task.requiresAccessibility || !lsposedConnected
        if (useAutoX) {
            val service = EdgeAccessibilityService.activeInstance()
            if (service == null) {
                error = "请先开启 EdgeGesture 无障碍服务以运行 AutoX 任务"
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
                AutomationRecorderOverlay.cancel("用户停止")
            }
            if (AccessibilityAutomationRunner.isRunning) {
                AccessibilityAutomationRunner.stop("用户点击停止")
            }
            if (mode != "idle" && lsposedConnected) {
                withContext(Dispatchers.IO) { runCatching { AutomationBridge.command(context, "stop") } }
            }
            delay(200)
        }
    }
}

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

@Composable
private fun AutomationScreen(
    model: AutomationViewModel,
    close: () -> Unit,
) {
    AutomationContent(
        state =
            AutomationUiState(
                tasks = model.tasks,
                apps = model.apps,
                appsLoaded = model.appsLoaded,
                history = model.history,
                lsposedConnected = model.lsposedConnected,
                accessibilityConnected = model.accessibilityConnected,
                needsExactAlarm = model.needsExactAlarm,
                needsBatteryWhitelist = model.needsBatteryWhitelist,
                loading = model.loading,
                pending = model.pending,
                busy = model.busy,
                status = model.status,
                error = model.error,
            ),
        onClose = close,
        onSave = model::save,
        onDelete = model::delete,
        onRecord = model::record,
        onRun = model::runTask,
        onStop = model::stopRunning,
        onDismissError = model::dismissError,
        onRequestApps = model::ensureAppsLoaded,
    )
}

private const val AUTOMATION_SHARED_AXIS_MS = 260
private val AutomationEmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutomationContent(
    state: AutomationUiState,
    initialSelectedId: String? = null,
    onClose: () -> Unit = {},
    onSave: (AutomationTask) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onRecord: (String) -> Unit = {},
    onRun: (AutomationTask) -> Unit = {},
    onStop: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onRequestApps: () -> Unit = {},
) {
    val context = LocalContext.current
    var selectedId by rememberSaveable(initialSelectedId) { mutableStateOf(initialSelectedId) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var recordId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var addStepMenuOpen by remember { mutableStateOf(false) }
    var editingStepIndex by remember { mutableStateOf<Int?>(null) }

    val selected = state.tasks.firstOrNull { it.id == selectedId }
    val haptics = rememberAppHaptics(true)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    BackHandler(selectedId != null) { selectedId = null }

    CompositionLocalProvider(LocalAppHaptics provides haptics) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                MediumTopAppBar(
                    title = { Text(if (selected != null) "任务详情" else "自动化", maxLines = 1) },
                    scrollBehavior = scrollBehavior,
                    colors =
                        TopAppBarDefaults.mediumTopAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                haptics.click()
                                if (selectedId != null) selectedId = null else onClose()
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                haptics.click()
                                showHistory = true
                            },
                        ) {
                            Icon(Icons.Rounded.History, "执行记录")
                        }
                    },
                )
            },
            floatingActionButton = {
                if (selected == null && !state.busy) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            haptics.click()
                            onRequestApps()
                            creating = true
                        },
                        icon = { Icon(Icons.Rounded.Add, null) },
                        text = { Text("新建任务") },
                    )
                }
            },
        ) { padding ->
            AnimatedContent(
                targetState = selected?.id,
                transitionSpec = {
                    val goingForward = targetState != null
                    if (goingForward) {
                        (
                            slideInHorizontally(
                                animationSpec = tween(AUTOMATION_SHARED_AXIS_MS, easing = AutomationEmphasizedEasing),
                            ) { width -> width / 5 } +
                                fadeIn(animationSpec = tween(AUTOMATION_SHARED_AXIS_MS))
                        ) togetherWith (
                            slideOutHorizontally(
                                animationSpec = tween(AUTOMATION_SHARED_AXIS_MS, easing = AutomationEmphasizedEasing),
                            ) { width -> -width / 6 } +
                                fadeOut(animationSpec = tween(160))
                        )
                    } else {
                        (
                            slideInHorizontally(
                                animationSpec = tween(AUTOMATION_SHARED_AXIS_MS, easing = AutomationEmphasizedEasing),
                            ) { width -> -width / 5 } +
                                fadeIn(animationSpec = tween(AUTOMATION_SHARED_AXIS_MS))
                        ) togetherWith (
                            slideOutHorizontally(
                                animationSpec = tween(AUTOMATION_SHARED_AXIS_MS, easing = AutomationEmphasizedEasing),
                            ) { width -> width / 6 } +
                                fadeOut(animationSpec = tween(160))
                        )
                    }
                },
                modifier = Modifier.fillMaxSize().padding(padding),
                label = "automationDestinationTransition",
            ) { currentSelectedId ->
                val detailTask = currentSelectedId?.let { id -> state.tasks.firstOrNull { it.id == id } }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        EngineStatusCard(
                            state = state,
                            onOpenAccessibility = {
                                haptics.click()
                                runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            },
                            onStop = {
                                haptics.confirm()
                                onStop()
                            },
                        )
                    }

                    state.error?.let { error ->
                        item {
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(error, color = MaterialTheme.colorScheme.onErrorContainer)
                                    TextButton(onClick = onDismissError) { Text("知道了") }
                                }
                            }
                        }
                    }

                    if (state.loading) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                    } else if (detailTask == null) {
                        item { Text("AutoX 规则 + 触控录制双引擎", style = MaterialTheme.typography.titleLarge) }
                        item {
                            Text(
                                "支持「找字点击」「自动关弹窗」「刷视频拟人循环」「签到结果校验」与「悬浮标点 / LSPosed 实录」。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.tasks.isEmpty()) {
                            item {
                                Column(
                                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Rounded.TouchApp, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("还没有自动化任务", style = MaterialTheme.typography.titleMedium)
                                    Text("点击右下角「新建任务」，可直接套用每日签到或刷视频模板。", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        items(state.tasks, key = { it.id }) { task ->
                            val engineTag = if (task.requiresAccessibility) "AutoX" else "录制/通用"
                            val canQuickRun =
                                !state.busy &&
                                    task.steps.isNotEmpty() &&
                                    if (task.requiresAccessibility) {
                                        state.accessibilityConnected
                                    } else {
                                        state.lsposedConnected || state.accessibilityConnected
                                    }
                            Card(
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                onClick = { selectedId = task.id },
                            ) {
                                ListItem(
                                    headlineContent = { Text(task.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        val scheduleText =
                                            if (task.enabled) "每天 %02d:%02d".format(task.hour, task.minute) else "定时未开启"
                                        val loopTag = if (task.repeatCount > 1) " · 循环 ${task.repeatCount} 轮" else ""
                                        Text("$engineTag · ${task.steps.size} 步$loopTag · $scheduleText")
                                    },
                                    leadingContent = { Icon(Icons.Rounded.Schedule, null) },
                                    trailingContent = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (canQuickRun) {
                                                FilledTonalIconButton(
                                                    onClick = {
                                                        haptics.confirm()
                                                        onRun(task)
                                                    },
                                                    modifier = Modifier.size(36.dp),
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, "立即运行", modifier = Modifier.size(20.dp))
                                                }
                                                Spacer(Modifier.width(4.dp))
                                            }
                                            Icon(Icons.Rounded.ChevronRight, "查看任务")
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                )
                            }
                        }
                    } else {
                        item {
                            TaskControls(
                                task = detailTask,
                                state = state,
                                onSave = onSave,
                                onRun = onRun,
                                onRecord = { recordId = detailTask.id },
                                onDelete = { deleteId = detailTask.id },
                            )
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "操作步骤 · ${detailTask.steps.size}",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Box {
                                    FilledTonalButton(
                                        onClick = {
                                            haptics.click()
                                            addStepMenuOpen = true
                                        },
                                        enabled = !state.busy && detailTask.steps.size < 100,
                                    ) {
                                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("添加步骤")
                                    }
                                    DropdownMenu(
                                        expanded = addStepMenuOpen,
                                        onDismissRequest = { addStepMenuOpen = false },
                                    ) {
                                        val addAndEdit: (AutomationStep) -> Unit = { newStep ->
                                            addStepMenuOpen = false
                                            val nextIndex = detailTask.steps.size
                                            onSave(detailTask.copy(steps = detailTask.steps + newStep))
                                            editingStepIndex = nextIndex
                                        }
                                        DropdownMenuItem(
                                            text = { Text("找字点击（签到/领取）") },
                                            onClick = {
                                                addAndEdit(
                                                    AutomationStep(
                                                        delayMs = 600,
                                                        kind = AutomationStep.KIND_FIND_CLICK,
                                                        targetText = "签到|立即领取",
                                                        timeoutMs = 8_000,
                                                    ),
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("刷视频循环（拟人滑）") },
                                            onClick = {
                                                addAndEdit(
                                                    AutomationStep(
                                                        delayMs = 500,
                                                        kind = AutomationStep.KIND_SWIPE_FEED,
                                                        repeatCount = 20,
                                                        minWaitMs = 6_000,
                                                        maxWaitMs = 14_000,
                                                        swipeUp = true,
                                                        dismissPopups = true,
                                                    ),
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("关闭弹窗") },
                                            onClick = {
                                                addAndEdit(
                                                    AutomationStep(
                                                        delayMs = 500,
                                                        kind = AutomationStep.KIND_DISMISS_POPUP,
                                                        targetText = AutomationStep.DEFAULT_POPUP_KEYWORDS,
                                                        timeoutMs = 3_000,
                                                        optional = true,
                                                    ),
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("校验文字（验证结果）") },
                                            onClick = {
                                                addAndEdit(
                                                    AutomationStep(
                                                        delayMs = 800,
                                                        kind = AutomationStep.KIND_WAIT_TEXT,
                                                        targetText = "已签到|明日再来",
                                                        timeoutMs = 6_000,
                                                        optional = true,
                                                    ),
                                                )
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("等待") },
                                            onClick = {
                                                addStepMenuOpen = false
                                                onSave(detailTask.copy(steps = detailTask.steps + AutomationStep(delayMs = 1_000)))
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("系统按键（返回/桌面）") },
                                            onClick = {
                                                addAndEdit(
                                                    AutomationStep(
                                                        delayMs = 600,
                                                        kind = AutomationStep.KIND_GLOBAL_ACTION,
                                                        targetText = "home",
                                                    ),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (detailTask.steps.isEmpty()) {
                            item {
                                Text(
                                    "点击右上角「添加步骤」配置 AutoX 规则，或点击「悬浮标点 / 录制」可视化添加操作。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        itemsIndexed(
                            detailTask.steps,
                            key = { index, step -> "$index-${step.kind}-${step.delayMs}-${step.targetText}-${step.points.size}" },
                        ) { index, step ->
                            StepRow(
                                index = index,
                                step = step,
                                enabled = !state.busy,
                                onEdit = { editingStepIndex = index },
                                onDelete = {
                                    val nextSteps = detailTask.steps.filterIndexed { i, _ -> i != index }
                                    onSave(
                                        detailTask.copy(
                                            steps = nextSteps,
                                            enabled = if (nextSteps.isEmpty()) false else detailTask.enabled,
                                        ),
                                    )
                                },
                                onUp =
                                    if (index == 0) {
                                        null
                                    } else {
                                        {
                                            onSave(
                                                detailTask.copy(
                                                    steps = detailTask.steps.toMutableList().apply { add(index - 1, removeAt(index)) },
                                                ),
                                            )
                                        }
                                    },
                                onDown =
                                    if (index >= detailTask.steps.lastIndex) {
                                        null
                                    } else {
                                        {
                                            onSave(
                                                detailTask.copy(
                                                    steps = detailTask.steps.toMutableList().apply { add(index + 1, removeAt(index)) },
                                                ),
                                            )
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }

        if (editingStepIndex != null && selected != null) {
            val step = selected.steps.getOrNull(editingStepIndex!!)
            if (step != null) {
                val targetIndex = editingStepIndex!!
                EditStepDialog(
                    step = step,
                    onDismiss = { editingStepIndex = null },
                    onSave = { updated ->
                        onSave(selected.copy(steps = selected.steps.toMutableList().apply { set(targetIndex, updated) }))
                        editingStepIndex = null
                    },
                )
            } else {
                editingStepIndex = null
            }
        }

        if (creating) {
            CreateTaskDialog(state.apps, state.appsLoaded, onDismiss = { creating = false }) { task ->
                onSave(task)
                creating = false
                selectedId = task.id
            }
        }
        if (recordId != null) {
            AlertDialog(
                onDismissRequest = { recordId = null },
                icon = { Icon(Icons.Rounded.FiberManualRecord, null) },
                title = { Text(if (state.accessibilityConnected) "打开悬浮标点 / 录制？" else "开始录制操作？") },
                text = {
                    val body =
                        when {
                            state.accessibilityConnected && state.lsposedConnected ->
                                "将打开目标应用并弹出可拖动悬浮控制栏：\n\n" +
                                    "• 摆点模式（免 Root）：+点击、+滑动（起点→终点连线）、+取字（拖到按钮自动读文字），保存时追加到当前任务。\n" +
                                    "• 实录模式（LSPosed）：同一栏可点「开始实录 / 暂停 / 保存 / 取消」，避免误录开屏广告。"
                            state.accessibilityConnected ->
                                "将打开目标应用并弹出可拖动悬浮控制栏：\n\n" +
                                    "• +点击：摆放编号点击靶心\n• +滑动：摆放起点→终点连线箭头\n" +
                                    "• +取字：拖到按钮上自动识别文字生成找字规则\n\n" +
                                    "点「保存」后追加到当前任务，可随时撤销或取消。"
                            else ->
                                "将打开目标应用。请等顶部出现「正在录制」后再操作；按音量下键保存。\n\n支持单指点击、长按和滑动。新录制包含完整步骤时会替换旧步骤，并关闭定时。"
                        }
                    Text(body)
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            haptics.confirm()
                            onRecord(recordId!!)
                            recordId = null
                        },
                        enabled = !state.busy,
                    ) { Text(if (state.accessibilityConnected) "打开悬浮栏" else "开始录制") }
                },
                dismissButton = { TextButton(onClick = { recordId = null }) { Text("取消") } },
            )
        }
        if (deleteId != null) {
            AlertDialog(
                onDismissRequest = { deleteId = null },
                title = { Text("删除任务？") },
                text = { Text("任务和步骤将被删除，执行记录保留。") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            haptics.confirm()
                            onDelete(deleteId!!)
                            deleteId = null
                            selectedId = null
                        },
                        enabled = !state.busy,
                    ) { Text("删除") }
                },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text("取消") } },
            )
        }
        if (showHistory) {
            ModalBottomSheet(onDismissRequest = { showHistory = false }) {
                Text("执行记录", Modifier.padding(24.dp), style = MaterialTheme.typography.headlineSmall)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
                    if (state.history.isEmpty()) item { Text("暂无执行记录", Modifier.padding(24.dp)) }
                    items(state.history) { row ->
                        ListItem(
                            headlineContent = { Text(row.name) },
                            supportingContent = {
                                Text(
                                    row.message + "\n" +
                                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(row.at)),
                                )
                            },
                            leadingContent = { Icon(Icons.Rounded.History, null) },
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EngineStatusCard(
    state: AutomationUiState,
    onOpenAccessibility: () -> Unit,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    val showAlarmPrompts =
        state.accessibilityConnected &&
            !state.lsposedConnected &&
            state.tasks.any { it.enabled }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (state.accessibilityConnected || state.lsposedConnected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
            ),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge("AutoX 无障碍", state.accessibilityConnected)
                StatusBadge("LSPosed 录制", state.lsposedConnected)
            }
            Text(state.status, style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!state.accessibilityConnected) {
                    FilledTonalButton(onClick = onOpenAccessibility) {
                        Text("去开启无障碍")
                    }
                }
                if (showAlarmPrompts && state.needsExactAlarm) {
                    FilledTonalButton(
                        onClick = {
                            val exactIntent =
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:${context.packageName}"),
                                    )
                                } else {
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                }
                            runCatching { context.startActivity(exactIntent) }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                                    )
                                }
                            }
                        },
                    ) {
                        Text("允许精确闹钟")
                    }
                }
                if (showAlarmPrompts && state.needsBatteryWhitelist) {
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        },
                    ) {
                        Text("后台无限制")
                    }
                }
                if (state.busy) {
                    FilledTonalButton(
                        onClick = onStop,
                        enabled = !state.pending,
                    ) {
                        Icon(Icons.Rounded.Stop, null)
                        Spacer(Modifier.width(6.dp))
                        Text("停止任务")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    label: String,
    active: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color =
            if (active) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
            },
        contentColor =
            if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    ) {
        Text(
            text = "$label · ${if (active) "已就绪" else "未开启"}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun TaskControls(
    task: AutomationTask,
    state: AutomationUiState,
    onSave: (AutomationTask) -> Unit,
    onRun: (AutomationTask) -> Unit,
    onRecord: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var rename by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    if (showTimePicker) {
        DisposableEffect(task.id, task.hour, task.minute) {
            val dialog =
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        showTimePicker = false
                        onSave(task.copy(hour = hour, minute = minute))
                    },
                    task.hour,
                    task.minute,
                    true,
                ).apply {
                    setOnDismissListener { showTimePicker = false }
                    show()
                }
            onDispose { dialog.dismiss() }
        }
    }

    val canRun =
        !state.busy &&
            task.steps.isNotEmpty() &&
            if (task.requiresAccessibility) {
                state.accessibilityConnected
            } else {
                state.lsposedConnected || state.accessibilityConnected
            }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(task.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { rename = true }, enabled = !state.busy) { Icon(Icons.Rounded.Edit, "修改名称") }
        }
        Text(
            "${task.packageName} · ${if (task.requiresAccessibility) "将由无障碍 AutoX 引擎执行" else "可由 LSPosed 或无障碍执行"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            SettingSwitch(
                "每日执行",
                if (task.steps.isEmpty()) "添加步骤或录制后可开启" else "解锁且空闲时执行，当天只尝试一次",
                task.enabled,
                onCheckedChange = { onSave(task.copy(enabled = it)) },
                enabled = !state.busy && task.steps.isNotEmpty(),
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            ListItem(
                headlineContent = { Text("执行时间") },
                supportingContent = { Text("每天 %02d:%02d · 跟随手机时区".format(task.hour, task.minute)) },
                trailingContent = { Icon(Icons.Rounded.Schedule, "修改时间") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(enabled = !state.busy) { showTimePicker = true },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SettingSlider(
                title = "任务循环次数",
                valueText = "${task.repeatCount} 轮",
                description = "重复执行整套步骤（适合挂机/多次领取）。",
                value = task.repeatCount,
                range = 1..50,
                onValueChange = { onSave(task.copy(repeatCount = it)) },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SettingSlider(
                title = "坐标防检测抖动",
                valueText = "${task.jitterDp}dp",
                description = "对录制点击/滑动施加随机微小偏移，降低机械特征。",
                value = task.jitterDp,
                range = 0..24,
                onValueChange = { onSave(task.copy(jitterDp = it)) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(
                onClick = onRecord,
                enabled = (state.accessibilityConnected || state.lsposedConnected) && !state.busy,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (task.steps.isNotEmpty()) "标点 / 重录" else "悬浮标点 / 录制")
            }
            Button(
                onClick = { onRun(task) },
                enabled = canRun,
                modifier = Modifier.weight(1f),
            ) {
                Text("立即运行")
            }
        }
        TextButton(onClick = onDelete, enabled = !state.busy) {
            Icon(Icons.Rounded.DeleteOutline, null)
            Spacer(Modifier.width(8.dp))
            Text("删除任务")
        }
    }
    if (rename) {
        TextValueDialog("任务名称", task.name, false, { rename = false }) { value ->
            if (value.isNotBlank() && value.length <= 80) {
                onSave(task.copy(name = value.trim()))
                rename = false
            }
        }
    }
}

@Composable
private fun StepRow(
    index: Int,
    step: AutomationStep,
    enabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${index + 1}. ${step.label}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        step.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onEdit, enabled = enabled) {
                    Icon(Icons.Rounded.Edit, "编辑第 ${index + 1} 步")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onUp?.invoke() }, enabled = enabled && onUp != null) { Text("上移") }
                TextButton(onClick = { onDown?.invoke() }, enabled = enabled && onDown != null) { Text("下移") }
                TextButton(onClick = onDelete, enabled = enabled) { Text("删除") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditStepDialog(
    step: AutomationStep,
    onDismiss: () -> Unit,
    onSave: (AutomationStep) -> Unit,
) {
    var delayText by remember(step) { mutableStateOf(step.delayMs.toString()) }
    var keywords by remember(step) { mutableStateOf(step.targetText) }
    var timeoutSec by remember(step) { mutableStateOf((step.timeoutMs / 1000L).coerceAtLeast(1L).toString()) }
    var optional by remember(step) { mutableStateOf(step.optional) }
    var repeatCount by remember(step) { mutableStateOf(step.repeatCount.toString()) }
    var minWaitSec by remember(step) { mutableStateOf((step.minWaitMs / 1000L).coerceAtLeast(1L).toString()) }
    var maxWaitSec by remember(step) { mutableStateOf((step.maxWaitMs / 1000L).coerceAtLeast(1L).toString()) }
    var swipeUp by remember(step) { mutableStateOf(step.swipeUp) }
    var dismissPopups by remember(step) { mutableStateOf(step.dismissPopups) }

    val delayValid = delayText.toLongOrNull()?.let { it in 0..60_000 } == true
    val timeoutValid = timeoutSec.toLongOrNull()?.let { it in 1..60 } == true
    val repeatValid = repeatCount.toIntOrNull()?.let { it in 1..500 } == true
    val minSecVal = minWaitSec.toLongOrNull()
    val maxSecVal = maxWaitSec.toLongOrNull()
    val waitRangeValid = minSecVal != null && maxSecVal != null && minSecVal in 1..60 && maxSecVal in minSecVal..60
    val keywordRequired = step.kind == AutomationStep.KIND_FIND_CLICK || step.kind == AutomationStep.KIND_WAIT_TEXT
    val keywordValid = !keywordRequired || keywords.isNotBlank()

    val allValid =
        when (step.kind) {
            AutomationStep.KIND_FIND_CLICK, AutomationStep.KIND_WAIT_TEXT -> delayValid && timeoutValid && keywordValid
            AutomationStep.KIND_DISMISS_POPUP -> delayValid && timeoutValid
            AutomationStep.KIND_SWIPE_FEED -> delayValid && repeatValid && waitRangeValid
            AutomationStep.KIND_GLOBAL_ACTION -> delayValid
            else -> delayValid
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑：${step.label}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = delayText,
                    onValueChange = { delayText = it },
                    label = { Text("前置等待（毫秒）") },
                    singleLine = true,
                    isError = !delayValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                when (step.kind) {
                    AutomationStep.KIND_FIND_CLICK, AutomationStep.KIND_WAIT_TEXT, AutomationStep.KIND_DISMISS_POPUP -> {
                        OutlinedTextField(
                            value = keywords,
                            onValueChange = { keywords = it.take(200) },
                            label = { Text("关键词（用 | 分隔多个）") },
                            supportingText = {
                                Text(
                                    if (step.kind == AutomationStep.KIND_DISMISS_POPUP) {
                                        "留空使用默认关闭词"
                                    } else {
                                        "例如：签到|立即领取|打卡"
                                    },
                                )
                            },
                            isError = !keywordValid,
                        )
                        OutlinedTextField(
                            value = timeoutSec,
                            onValueChange = { timeoutSec = it },
                            label = { Text("最长等待超时（秒）") },
                            singleLine = true,
                            isError = !timeoutValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("3", "8", "15").forEach { sec ->
                                FilterChip(
                                    selected = timeoutSec == sec,
                                    onClick = { timeoutSec = sec },
                                    label = { Text("${sec}秒") },
                                )
                            }
                        }
                        if (step.kind != AutomationStep.KIND_DISMISS_POPUP) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    if (step.kind == AutomationStep.KIND_WAIT_TEXT) "找不到仅记录不报错" else "找不到则跳过不报错",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Switch(checked = optional, onCheckedChange = { optional = it })
                            }
                        }
                    }

                    AutomationStep.KIND_SWIPE_FEED -> {
                        OutlinedTextField(
                            value = repeatCount,
                            onValueChange = { repeatCount = it },
                            label = { Text("滑动次数（1–500）") },
                            singleLine = true,
                            isError = !repeatValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("15", "30", "60").forEach { count ->
                                FilterChip(
                                    selected = repeatCount == count,
                                    onClick = { repeatCount = count },
                                    label = { Text("${count}次") },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minWaitSec,
                                onValueChange = { minWaitSec = it },
                                label = { Text("最短停留(秒)") },
                                singleLine = true,
                                isError = !waitRangeValid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = maxWaitSec,
                                onValueChange = { maxWaitSec = it },
                                label = { Text("最长停留(秒)") },
                                singleLine = true,
                                isError = !waitRangeValid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("5" to "12", "8" to "18").forEach { (lo, hi) ->
                                FilterChip(
                                    selected = minWaitSec == lo && maxWaitSec == hi,
                                    onClick = {
                                        minWaitSec = lo
                                        maxWaitSec = hi
                                    },
                                    label = { Text("$lo–${hi}秒") },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = swipeUp,
                                onClick = { swipeUp = true },
                                label = { Text("上滑（下一条）") },
                            )
                            FilterChip(
                                selected = !swipeUp,
                                onClick = { swipeUp = false },
                                label = { Text("下滑（上一条）") },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("每轮顺手关闭弹窗（需无障碍）", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = dismissPopups, onCheckedChange = { dismissPopups = it })
                        }
                    }

                    AutomationStep.KIND_GLOBAL_ACTION -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("back" to "返回", "home" to "桌面", "recents" to "最近").forEach { (value, label) ->
                                FilterChip(
                                    selected = keywords == value,
                                    onClick = { keywords = value },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = allValid,
                onClick = {
                    onSave(
                        step.copy(
                            delayMs = delayText.toLong(),
                            targetText = keywords.trim(),
                            timeoutMs = (timeoutSec.toLongOrNull() ?: 5L) * 1000L,
                            optional = optional,
                            repeatCount = repeatCount.toIntOrNull() ?: step.repeatCount,
                            minWaitMs = (minSecVal ?: 6L) * 1000L,
                            maxWaitMs = (maxSecVal ?: 14L) * 1000L,
                            swipeUp = swipeUp,
                            dismissPopups = dismissPopups,
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun TextValueDialog(
    title: String,
    initial: String,
    numeric: Boolean,
    dismiss: () -> Unit,
    save: (String) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initial) }
    val valid = if (numeric) value.toLongOrNull()?.let { it in 0..60_000 } == true else value.isNotBlank() && value.length <= 80
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value,
                { value = it },
                singleLine = true,
                isError = !valid,
                supportingText = { Text(if (numeric) "范围：0–60000 毫秒" else "最多 80 个字符") },
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
            )
        },
        confirmButton = {
            TextButton(onClick = { save(value) }, enabled = valid) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateTaskDialog(
    apps: List<LauncherApp>,
    appsLoaded: Boolean,
    onDismiss: () -> Unit,
    onCreate: (AutomationTask) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var packageKey by rememberSaveable { mutableStateOf("") }
    var template by rememberSaveable { mutableStateOf(TaskTemplate.CheckIn) }
    val selected = apps.firstOrNull { it.packageName + "/" + it.activityName == packageKey }
    val visible =
        remember(apps, query) {
            apps.filter { it.label.contains(query, true) || it.packageName.contains(query, true) }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建自动化任务") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TaskTemplate.entries.forEach { option ->
                        FilterChip(
                            selected = template == option,
                            onClick = {
                                template = option
                                if (selected != null && (name.endsWith(" 签到") || name.endsWith(" 刷视频") || name.endsWith(" 任务"))) {
                                    name = selected.label.take(70) + option.suffix
                                }
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("任务名称") }, singleLine = true)
                OutlinedTextField(
                    query,
                    { query = it },
                    label = { Text("搜索目标应用") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                )
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    if (!appsLoaded) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp))
                            }
                        }
                    } else if (visible.isEmpty()) {
                        item { Text("未找到可启动应用", Modifier.padding(16.dp)) }
                    } else {
                        items(visible, key = { it.packageName + "/" + it.activityName }) { app ->
                            ListItem(
                                headlineContent = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(app.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingContent = { if (app == selected) Icon(Icons.Rounded.Check, "已选择") },
                                modifier =
                                    Modifier.clickable {
                                        packageKey = app.packageName + "/" + app.activityName
                                        if (name.isBlank()) name = app.label.take(70) + template.suffix
                                    },
                            )
                        }
                    }
                }
                selected?.let {
                    Text(
                        "已选择：${it.label} · ${template.label}模板",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    selected?.let { app ->
                        val created =
                            when (template) {
                                TaskTemplate.CheckIn -> AutomationTask.checkInTemplate(name.trim(), app.packageName, app.activityName)
                                TaskTemplate.VideoFeed -> AutomationTask.videoFeedTemplate(name.trim(), app.packageName, app.activityName)
                                TaskTemplate.Blank ->
                                    AutomationTask(
                                        name = name.trim(),
                                        packageName = app.packageName,
                                        activityName = app.activityName,
                                    )
                            }
                        onCreate(created)
                    }
                },
                enabled = name.isNotBlank() && selected != null,
            ) { Text("创建") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
