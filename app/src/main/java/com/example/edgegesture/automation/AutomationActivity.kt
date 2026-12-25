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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.example.edgegesture.AppLanguage
import com.example.edgegesture.AppLanguageManager
import com.example.edgegesture.EdgeAccessibilityService
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.SavedConfigBroadcaster
import com.example.edgegesture.ui.components.BellToggle
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideActionMenu
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.IconCueStyle
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SquishSwitch
import com.example.edgegesture.ui.components.dampedIconCue
import com.example.edgegesture.ui.components.physicalPressSurface
import com.example.edgegesture.ui.components.rememberPhysicalPressState
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.haptics.rememberAppHaptics
import com.example.edgegesture.ui.theme.EdgeGestureTheme
import com.example.edgegesture.ui.utils.t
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
    private var appLanguageState by mutableStateOf(AppLanguage.SYSTEM)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLanguageState = AppLanguageManager.sync(this)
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
        setContent {
            key(appLanguageState) {
                EdgeGestureTheme { AutomationScreen(model, ::finish) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appLanguageState = AppLanguageManager.sync(this)
    }
}

internal data class LauncherApp(val label: String, val packageName: String, val activityName: String)

internal data class RunHistory(val name: String, val message: String, val at: Long)

private enum class TaskTemplate {
    CheckIn,
    VideoFeed,
    Blank,
    ;

    fun label(): String =
        when (this) {
            CheckIn -> t("每日签到", "Daily Check-in")
            VideoFeed -> t("刷视频", "Video Feed")
            Blank -> t("空白录制", "Blank Recording")
        }

    fun suffix(): String =
        when (this) {
            CheckIn -> t(" 签到", " Check-in")
            VideoFeed -> t(" 刷视频", " Feed")
            Blank -> t(" 任务", " Task")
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
        mutate {
            withContext(Dispatchers.IO) { AutomationBridge.command(context, "record", id) }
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
    var showLsposedGuide by rememberSaveable { mutableStateOf(false) }
    val hapticEnabled =
        remember(context) {
            runCatching {
                SavedConfigBroadcaster.chooseConfigPrefs(context)
                    .getBoolean(
                        GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED,
                        GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED,
                    )
            }.getOrDefault(GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED)
        }
    val haptics = rememberAppHaptics(hapticEnabled)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    LaunchedEffect(selectedId) {
        scrollBehavior.state.contentOffset = 0f
    }
    BackHandler(selectedId != null) { selectedId = null }

    CompositionLocalProvider(LocalAppHaptics provides haptics) {
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            topBar = {
                TopAppBar(
                    title = {
                        AnimatedContent(
                            targetState = selected != null,
                            transitionSpec = {
                                (
                                    fadeIn(animationSpec = tween(220)) +
                                        slideInHorizontally(
                                            animationSpec = tween(220, easing = AutomationEmphasizedEasing),
                                        ) { width -> width / 8 }
                                ) togetherWith (
                                    fadeOut(animationSpec = tween(140)) +
                                        slideOutHorizontally(
                                            animationSpec = tween(160, easing = AutomationEmphasizedEasing),
                                        ) { width -> -width / 10 }
                                )
                            },
                            label = "automationTopBarTitle",
                        ) { inDetail ->
                            val titleText = if (inDetail) t("任务详情", "Task Details") else t("自动化", "Automation")
                            val titleIcon = if (inDetail) Icons.Rounded.Tune else Icons.Rounded.Schedule
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = titleIcon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = titleText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors =
                        TopAppBarDefaults.topAppBarColors(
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
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, t("返回", "Back"))
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                haptics.click()
                                showHistory = true
                            },
                        ) {
                            Icon(Icons.Rounded.History, t("执行记录", "Run History"))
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
                        text = { Text(t("新建任务", "New Task")) },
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
                            onOpenLsposedGuide = {
                                haptics.click()
                                showLsposedGuide = true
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
                                    TextButton(onClick = onDismissError) { Text(t("知道了", "Got it")) }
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
                        item {
                            Text(
                                t("AutoX 规则 + 触控录制双引擎", "Dual Engine: AutoX Rules + Touch Recording"),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        item {
                            Text(
                                t(
                                    "支持「找字点击」「自动关弹窗」「刷视频拟人循环」「签到结果校验」与「悬浮标点 / LSPosed 实录」。",
                                    "Supports Find & Tap, Auto Popup Dismissal, Video Feed Loops, " +
                                        "Check-in Verification, and Floating / LSPosed Recording.",
                                ),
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
                                    Text(t("还没有自动化任务", "No automation tasks yet"), style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        t(
                                            "点击右下角「新建任务」，可直接套用每日签到或刷视频模板。",
                                            "Tap \"New Task\" below to start from a Check-in or Video Feed template.",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                        items(state.tasks, key = { it.id }) { task ->
                            val engineTag = if (task.requiresAccessibility) "AutoX" else t("录制/通用", "Touch")
                            val engineReady =
                                if (task.requiresAccessibility) {
                                    state.accessibilityConnected
                                } else {
                                    state.lsposedConnected || state.accessibilityConnected
                                }
                            val canQuickRun = !state.busy && task.steps.isNotEmpty() && engineReady
                            val canToggleSchedule = !state.busy && task.steps.isNotEmpty()
                            val badgeContainer by animateColorAsState(
                                targetValue =
                                    when {
                                        !engineReady -> MaterialTheme.colorScheme.errorContainer
                                        task.enabled -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                animationSpec = tween(200),
                                label = "taskBadgeContainer",
                            )
                            val badgeContent by animateColorAsState(
                                targetValue =
                                    when {
                                        !engineReady -> MaterialTheme.colorScheme.onErrorContainer
                                        task.enabled -> MaterialTheme.colorScheme.onPrimaryContainer
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                animationSpec = tween(200),
                                label = "taskBadgeContent",
                            )
                            val tileShape = RoundedCornerShape(22.dp)
                            val pressState = rememberPhysicalPressState()
                            val cardInteraction = remember { MutableInteractionSource() }
                            Surface(
                                shape = tileShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .physicalPressSurface(
                                            state = pressState,
                                            shape = tileShape,
                                            discColor = MaterialTheme.colorScheme.onSurface,
                                            maxTiltDegrees = 4.5f,
                                            pressedScale = 0.965f,
                                            onPressDown = { haptics.press() },
                                        )
                                        .clickable(
                                            interactionSource = cardInteraction,
                                            indication = null,
                                            role = Role.Button,
                                        ) {
                                            haptics.click()
                                            selectedId = task.id
                                        },
                            ) {
                                ListItem(
                                    headlineContent = { Text(task.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        val scheduleText =
                                            when {
                                                task.steps.isEmpty() -> t("待添加步骤", "No steps")
                                                !engineReady ->
                                                    if (task.requiresAccessibility) {
                                                        t("需开启无障碍", "Needs Accessibility")
                                                    } else {
                                                        t("需开启引擎", "Needs engine")
                                                    }
                                                task.enabled -> t("每天 %02d:%02d", "Daily %02d:%02d").format(task.hour, task.minute)
                                                else -> t("定时已关闭", "Schedule off")
                                            }
                                        val loopTag =
                                            if (task.repeatCount > 1) {
                                                t(" · 循环 ${task.repeatCount} 轮", " · ${task.repeatCount} loops")
                                            } else {
                                                ""
                                            }
                                        Text(
                                            text =
                                                t(
                                                    "$engineTag · ${task.steps.size} 步$loopTag · $scheduleText",
                                                    "$engineTag · ${task.steps.size} steps$loopTag · $scheduleText",
                                                ),
                                            color =
                                                if (!engineReady && task.steps.isNotEmpty()) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                        )
                                    },
                                    leadingContent = {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = badgeContainer,
                                            contentColor = badgeContent,
                                            modifier = Modifier.size(38.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector =
                                                        if (!engineReady && task.steps.isNotEmpty()) {
                                                            Icons.Rounded.Warning
                                                        } else {
                                                            Icons.Rounded.Schedule
                                                        },
                                                    contentDescription = null,
                                                    modifier =
                                                        Modifier
                                                            .size(20.dp)
                                                            .dampedIconCue(
                                                                active = task.enabled,
                                                                style = IconCueStyle.BellSwing,
                                                            ),
                                                )
                                            }
                                        }
                                    },
                                    trailingContent = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (canQuickRun) {
                                                FilledTonalIconButton(
                                                    onClick = {
                                                        haptics.confirm()
                                                        onRun(task)
                                                    },
                                                    modifier = Modifier.size(34.dp),
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, t("立即运行", "Run now"), modifier = Modifier.size(18.dp))
                                                }
                                            }
                                            SquishSwitch(
                                                checked = task.enabled,
                                                enabled = canToggleSchedule,
                                                onCheckedChange = { next ->
                                                    onSave(task.copy(enabled = next))
                                                },
                                            )
                                            Icon(
                                                Icons.Rounded.ChevronRight,
                                                t("查看任务", "Open task"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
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
                                onOpenAccessibility = {
                                    haptics.click()
                                    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                },
                            )
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    t("操作步骤 · ${detailTask.steps.size}", "Steps · ${detailTask.steps.size}"),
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
                                        Text(t("添加步骤", "Add Step"))
                                    }
                                    val stepOptions =
                                        listOf(
                                            GlideOption(
                                                value = "find_click",
                                                label = t("找字点击（签到/领取）", "Find & Tap (Check-in/Claim)"),
                                                tag = "AutoX",
                                                icon = Icons.Rounded.TouchApp,
                                            ),
                                            GlideOption(
                                                value = "swipe_feed",
                                                label = t("刷视频循环（拟人滑）", "Video Feed Loop (Humanized)"),
                                                tag = t("拟人", "Feed"),
                                                icon = Icons.Rounded.Repeat,
                                            ),
                                            GlideOption(
                                                value = "dismiss_popup",
                                                label = t("关闭弹窗", "Dismiss Popup"),
                                                tag = t("弹窗", "Popup"),
                                                icon = Icons.Rounded.Close,
                                            ),
                                            GlideOption(
                                                value = "wait_text",
                                                label = t("校验文字（验证结果）", "Verify Text (Check Result)"),
                                                tag = t("校验", "Verify"),
                                                icon = Icons.Rounded.Check,
                                            ),
                                            GlideOption(
                                                value = "wait",
                                                label = t("等待", "Wait"),
                                                tag = t("延时", "Delay"),
                                                icon = Icons.Rounded.Schedule,
                                            ),
                                            GlideOption(
                                                value = "global_action",
                                                label = t("系统按键（返回/桌面）", "System Key (Back/Home)"),
                                                tag = t("系统", "System"),
                                                icon = Icons.Rounded.Tune,
                                            ),
                                        )
                                    GlideActionMenu(
                                        expanded = addStepMenuOpen,
                                        onDismissRequest = { addStepMenuOpen = false },
                                        options = stepOptions,
                                        menuWidth = 256.dp,
                                        alignEnd = true,
                                        onSelect = { stepType ->
                                            val addAndEdit: (AutomationStep) -> Unit = { newStep ->
                                                val nextIndex = detailTask.steps.size
                                                onSave(detailTask.copy(steps = detailTask.steps + newStep))
                                                editingStepIndex = nextIndex
                                            }
                                            when (stepType) {
                                                "find_click" ->
                                                    addAndEdit(
                                                        AutomationStep(
                                                            delayMs = 600,
                                                            kind = AutomationStep.KIND_FIND_CLICK,
                                                            targetText = t("签到|立即领取", "Check in|Claim"),
                                                            timeoutMs = 8_000,
                                                        ),
                                                    )
                                                "swipe_feed" ->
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
                                                "dismiss_popup" ->
                                                    addAndEdit(
                                                        AutomationStep(
                                                            delayMs = 500,
                                                            kind = AutomationStep.KIND_DISMISS_POPUP,
                                                            targetText = AutomationStep.DEFAULT_POPUP_KEYWORDS,
                                                            timeoutMs = 3_000,
                                                            optional = true,
                                                        ),
                                                    )
                                                "wait_text" ->
                                                    addAndEdit(
                                                        AutomationStep(
                                                            delayMs = 800,
                                                            kind = AutomationStep.KIND_WAIT_TEXT,
                                                            targetText = t("已签到|明日再来", "Checked in|Come back tomorrow"),
                                                            timeoutMs = 6_000,
                                                            optional = true,
                                                        ),
                                                    )
                                                "wait" ->
                                                    onSave(detailTask.copy(steps = detailTask.steps + AutomationStep(delayMs = 1_000)))
                                                "global_action" ->
                                                    addAndEdit(
                                                        AutomationStep(
                                                            delayMs = 600,
                                                            kind = AutomationStep.KIND_GLOBAL_ACTION,
                                                            targetText = "home",
                                                        ),
                                                    )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        if (detailTask.steps.isEmpty()) {
                            item {
                                Text(
                                    t(
                                        "点击右上角「添加步骤」配置 AutoX 规则，或点击「悬浮标点 / 录制」可视化添加操作。",
                                        "Tap \"Add Step\" to add AutoX rules, or tap \"Floating Recorder\" to record visually.",
                                    ),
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
                    accessibilityConnected = state.accessibilityConnected,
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

        if (showLsposedGuide) {
            AlertDialog(
                onDismissRequest = { showLsposedGuide = false },
                icon = { Icon(Icons.Rounded.Bolt, null) },
                title = { Text(t("LSPosed 实录引擎", "LSPosed Live Recording")) },
                text = {
                    Text(
                        t(
                            "开启 LSPosed 模块并勾选「系统框架 (System Framework)」作用域重启设备后，" +
                                "即可在目标应用中直接实录单指点击、长按和滑动，并自动排除悬浮控制栏区域。\n\n" +
                                "未开启时仍可使用无障碍模式进行 AutoX 找字、关弹窗、刷视频和悬浮摆点。",
                            "After enabling the LSPosed module with System Framework scope and rebooting, " +
                                "you can record real taps, long presses, and swipes directly in target apps " +
                                "while excluding the control bar.\n\n" +
                                "Without LSPosed, Accessibility mode still supports AutoX text lookup, " +
                                "popup dismissal, feed loops, and floating pins.",
                        ),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showLsposedGuide = false }) { Text(t("知道了", "Got it")) }
                },
            )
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
                title = {
                    Text(
                        if (state.accessibilityConnected) {
                            t("打开悬浮标点 / 录制？", "Open Floating Recorder?")
                        } else {
                            t("开始录制操作？", "Start Recording?")
                        },
                    )
                },
                text = {
                    val body =
                        when {
                            state.accessibilityConnected && state.lsposedConnected ->
                                t(
                                    "将打开目标应用并弹出可拖动悬浮控制栏：\n\n" +
                                        "• 摆点模式（免 Root）：+点击、+滑动（起点→终点连线）、+取字（拖到按钮自动读文字），保存时追加到当前任务。\n" +
                                        "• 实录模式（LSPosed）：同一栏可点「开始实录 / 暂停 / 保存 / 取消」，避免误录开屏广告。",
                                    "Opens the target app with a draggable floating bar:\n\n" +
                                        "• Pin Mode (Rootless): +Tap, +Swipe (start→end arrow), " +
                                        "+Text (drop on a button to read label), appended on Save.\n" +
                                        "• Live Mode (LSPosed): Use Start Live Record / Pause / Save / Cancel " +
                                        "from the same bar to skip splash ads.",
                                )
                            state.accessibilityConnected ->
                                t(
                                    "将打开目标应用并弹出可拖动悬浮控制栏：\n\n" +
                                        "• +点击：摆放编号点击靶心\n• +滑动：摆放起点→终点连线箭头\n" +
                                        "• +取字：拖到按钮上自动识别文字生成找字规则\n\n" +
                                        "点「保存」后追加到当前任务，可随时撤销或取消。",
                                    "Opens the target app with a draggable floating bar:\n\n" +
                                        "• +Tap: Place numbered tap targets\n• +Swipe: Place start→end swipe arrows\n" +
                                        "• +Text: Drop on a button to auto-read text for AutoX\n\n" +
                                        "Tap Save to append steps, or Undo/Cancel anytime.",
                                )
                            else ->
                                t(
                                    "将打开目标应用。请等顶部出现「正在录制」后再操作；按音量下键保存。\n\n支持单指点击、长按和滑动。新录制包含完整步骤时会替换旧步骤，并关闭定时。",
                                    "Opens the target app. Wait until \"Recording\" appears, then interact; " +
                                        "press Vol- to save.\n\n" +
                                        "Supports single-finger taps, long presses, and swipes. " +
                                        "Saving replaces previous steps and turns off the schedule.",
                                )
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
                    ) { Text(if (state.accessibilityConnected) t("打开悬浮栏", "Open Overlay") else t("开始录制", "Start Recording")) }
                },
                dismissButton = { TextButton(onClick = { recordId = null }) { Text(t("取消", "Cancel")) } },
            )
        }
        if (deleteId != null) {
            AlertDialog(
                onDismissRequest = { deleteId = null },
                title = { Text(t("删除任务？", "Delete task?")) },
                text = { Text(t("任务和步骤将被删除，执行记录保留。", "The task and its steps will be removed; history is kept.")) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            haptics.confirm()
                            onDelete(deleteId!!)
                            deleteId = null
                            selectedId = null
                        },
                        enabled = !state.busy,
                    ) { Text(t("删除", "Delete")) }
                },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text(t("取消", "Cancel")) } },
            )
        }
        if (showHistory) {
            ModalBottomSheet(onDismissRequest = { showHistory = false }) {
                Text(t("执行记录", "Run History"), Modifier.padding(24.dp), style = MaterialTheme.typography.headlineSmall)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
                    if (state.history.isEmpty()) item { Text(t("暂无执行记录", "No run history yet"), Modifier.padding(24.dp)) }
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
    onOpenLsposedGuide: () -> Unit,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    val showAlarmPrompts =
        state.accessibilityConnected &&
            !state.lsposedConnected &&
            state.tasks.any { it.enabled }

    val bothConnected = state.accessibilityConnected && state.lsposedConnected
    val anyConnected = state.accessibilityConnected || state.lsposedConnected
    val cardContainer by animateColorAsState(
        targetValue =
            when {
                state.busy -> MaterialTheme.colorScheme.tertiaryContainer
                bothConnected -> MaterialTheme.colorScheme.primaryContainer
                anyConnected -> MaterialTheme.colorScheme.secondaryContainer
                else -> MaterialTheme.colorScheme.errorContainer
            },
        animationSpec = tween(220),
        label = "automationEngineContainer",
    )
    val cardContent by animateColorAsState(
        targetValue =
            when {
                state.busy -> MaterialTheme.colorScheme.onTertiaryContainer
                bothConnected -> MaterialTheme.colorScheme.onPrimaryContainer
                anyConnected -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onErrorContainer
            },
        animationSpec = tween(220),
        label = "automationEngineContent",
    )

    Card(
        shape = RoundedCornerShape(24.dp),
        colors =
            CardDefaults.cardColors(
                containerColor = cardContainer,
                contentColor = cardContent,
            ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                EngineCapabilityChip(
                    icon = Icons.Rounded.TouchApp,
                    title = t("AutoX 无障碍", "AutoX Accessibility"),
                    subtitle =
                        if (state.accessibilityConnected) {
                            t("已开启 · 可找字/标点", "On · AutoX/Pins")
                        } else {
                            t("未开启 · 去设置", "Off · Open settings")
                        },
                    active = state.accessibilityConnected,
                    onClick = onOpenAccessibility,
                    modifier = Modifier.weight(1f),
                )
                EngineCapabilityChip(
                    icon = Icons.Rounded.Bolt,
                    title = t("LSPosed 录制", "LSPosed Record"),
                    subtitle = if (state.lsposedConnected) t("已连接 · 可实录", "Connected · Live") else t("未连接 · 查看说明", "Offline · Guide"),
                    active = state.lsposedConnected,
                    onClick = onOpenLsposedGuide,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = cardContent,
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .background(
                                    color =
                                        if (anyConnected) {
                                            cardContent.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                    shape = CircleShape,
                                ),
                    )
                }
                Text(
                    text = state.status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cardContent,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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
                        Text(t("允许精确闹钟", "Allow Exact Alarms"))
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
                        Text(t("后台无限制", "Unrestricted Battery"))
                    }
                }
                if (state.busy) {
                    FilledTonalButton(
                        onClick = onStop,
                        enabled = !state.pending,
                    ) {
                        Icon(Icons.Rounded.Stop, null)
                        Spacer(Modifier.width(6.dp))
                        Text(t("停止任务", "Stop Task"))
                    }
                }
            }
        }
    }
}

@Composable
private fun EngineCapabilityChip(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val bgColor by animateColorAsState(
        targetValue =
            if (active) {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        animationSpec = tween(180),
        label = "capabilityBg",
    )
    val fgColor by animateColorAsState(
        targetValue =
            if (active) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(180),
        label = "capabilityFg",
    )
    val chipShape = RoundedCornerShape(18.dp)
    val pressState = rememberPhysicalPressState()
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        shape = chipShape,
        color = bgColor,
        contentColor = fgColor,
        modifier =
            modifier
                .physicalPressSurface(
                    state = pressState,
                    shape = chipShape,
                    discColor = fgColor,
                    maxTiltDegrees = 6.5f,
                    pressedScale = 0.95f,
                    onPressDown = { haptics?.press() },
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                ) {
                    haptics?.click()
                    onClick()
                },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (active) Icons.Rounded.Check else icon,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else fgColor,
                modifier =
                    Modifier
                        .size(18.dp)
                        .dampedIconCue(
                            active = active,
                            style = if (icon == Icons.Rounded.Bolt) IconCueStyle.BoltPop else IconCueStyle.BellSwing,
                        ),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = fgColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
        }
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
    onOpenAccessibility: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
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

    val engineReady =
        if (task.requiresAccessibility) {
            state.accessibilityConnected
        } else {
            state.lsposedConnected || state.accessibilityConnected
        }
    val canRun = !state.busy && task.steps.isNotEmpty() && engineReady
    val timeBadgeBg by animateColorAsState(
        targetValue =
            if (task.enabled) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        animationSpec = tween(200),
        label = "taskTimeBadgeBg",
    )
    val timeBadgeFg by animateColorAsState(
        targetValue =
            if (task.enabled) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(200),
        label = "taskTimeBadgeFg",
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(task.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { rename = true }, enabled = !state.busy) { Icon(Icons.Rounded.Edit, t("修改名称", "Rename")) }
        }
        Text(
            task.packageName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (engineReady) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(
                        text =
                            if (task.requiresAccessibility) {
                                t("AutoX 无障碍已就绪", "AutoX Accessibility Ready")
                            } else {
                                t("双引擎 / 录制引擎已就绪", "Engine Ready")
                            },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text =
                            if (task.requiresAccessibility) {
                                t(
                                    "此任务包含 AutoX 步骤，需开启无障碍后才能运行",
                                    "This task uses AutoX steps and requires Accessibility",
                                )
                            } else {
                                t(
                                    "未检测到可用引擎，开启无障碍或 LSPosed 后可运行",
                                    "No engine detected; enable Accessibility or LSPosed to run",
                                )
                            },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenAccessibility) {
                        Text(t("去开启无障碍", "Enable"))
                    }
                }
            }
        }
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = t("每日执行", "Daily Schedule"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (task.steps.isEmpty()) {
                                t("添加步骤或录制后可开启", "Add steps or record first")
                            } else {
                                t("解锁且空闲时执行，当天只尝试一次", "Runs once daily when unlocked and idle")
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BellToggle(
                    checked = task.enabled,
                    onCheckedChange = { onSave(task.copy(enabled = it)) },
                    inactiveLabel = t("开启定时", "Enable"),
                    activeLabel = t("已开启", "Enabled"),
                    enabled = !state.busy && task.steps.isNotEmpty(),
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            ListItem(
                headlineContent = { Text(t("执行时间", "Scheduled Time")) },
                supportingContent = {
                    Text(
                        if (task.enabled) {
                            t("每天 %02d:%02d · 已启用", "Daily %02d:%02d · Active").format(task.hour, task.minute)
                        } else {
                            t("每天 %02d:%02d · 开启每日执行后生效", "Daily %02d:%02d · Enable schedule to activate").format(task.hour, task.minute)
                        },
                    )
                },
                leadingContent = {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = timeBadgeBg,
                        contentColor = timeBadgeFg,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Schedule,
                                contentDescription = null,
                                modifier =
                                    Modifier
                                        .size(18.dp)
                                        .dampedIconCue(active = task.enabled, style = IconCueStyle.BellSwing),
                            )
                        }
                    }
                },
                trailingContent = {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        t("修改时间", "Change time"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier =
                    Modifier
                        .alpha(if (task.enabled) 1f else 0.72f)
                        .clickable(enabled = !state.busy) {
                            haptics?.click()
                            showTimePicker = true
                        },
            )
        }
        ExpandableSettingsSection(
            title = t("高级执行参数", "Advanced Parameters"),
            subtitle = t("循环 ${task.repeatCount} 轮 · 防检测抖动 ${task.jitterDp}dp", "${task.repeatCount} loops · ${task.jitterDp}dp jitter"),
        ) {
            SettingSlider(
                title = t("任务循环次数", "Task Loop Count"),
                valueText = t("${task.repeatCount} 轮", "${task.repeatCount}×"),
                description = t("重复执行整套步骤（适合挂机/多次领取）。", "Repeat the entire step list."),
                value = task.repeatCount,
                defaultValue = 1,
                range = 1..50,
                onValueChange = { onSave(task.copy(repeatCount = it)) },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SettingSlider(
                title = t("坐标防检测抖动", "Coordinate Jitter"),
                valueText = "${task.jitterDp}dp",
                description = t("对录制点击/滑动施加随机微小偏移，降低机械特征。", "Adds slight random offset to recorded touches."),
                value = task.jitterDp,
                defaultValue = 0,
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
                Text(if (task.steps.isNotEmpty()) t("标点 / 重录", "Pins / Record") else t("悬浮标点 / 录制", "Floating Recorder"))
            }
            Button(
                onClick = { onRun(task) },
                enabled = canRun,
                modifier = Modifier.weight(1f),
            ) {
                Text(t("立即运行", "Run Now"))
            }
        }
        TextButton(onClick = onDelete, enabled = !state.busy) {
            Icon(Icons.Rounded.DeleteOutline, null)
            Spacer(Modifier.width(8.dp))
            Text(t("删除任务", "Delete Task"))
        }
    }
    if (rename) {
        TextValueDialog(t("任务名称", "Task Name"), task.name, false, { rename = false }) { value ->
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
                    Icon(Icons.Rounded.Edit, t("编辑第 ${index + 1} 步", "Edit step ${index + 1}"))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onUp?.invoke() }, enabled = enabled && onUp != null) { Text(t("上移", "Up")) }
                TextButton(onClick = { onDown?.invoke() }, enabled = enabled && onDown != null) { Text(t("下移", "Down")) }
                TextButton(onClick = onDelete, enabled = enabled) { Text(t("删除", "Delete")) }
            }
        }
    }
}

@Composable
private fun DialogToggleCard(
    title: String,
    activeSubtitle: String,
    inactiveSubtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    warningSubtitle: String? = null,
) {
    val haptics = LocalAppHaptics.current
    val hasWarning = checked && warningSubtitle != null
    val bgColor by animateColorAsState(
        targetValue =
            when {
                hasWarning -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                checked -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = tween(180),
        label = "dialogToggleBg",
    )
    val subtitleColor by animateColorAsState(
        targetValue =
            if (hasWarning) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(180),
        label = "dialogToggleSubtitle",
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = checked,
                        role = Role.Switch,
                        onValueChange = { next ->
                            haptics?.toggle(next)
                            onCheckedChange(next)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        when {
                            hasWarning -> warningSubtitle!!
                            checked -> activeSubtitle
                            else -> inactiveSubtitle
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                )
            }
            SquishSwitch(checked = checked, onCheckedChange = null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditStepDialog(
    step: AutomationStep,
    accessibilityConnected: Boolean,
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
        title = { Text(t("编辑：${step.label}", "Edit: ${step.label}")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = delayText,
                    onValueChange = { delayText = it },
                    label = { Text(t("前置等待（毫秒）", "Delay before (ms)")) },
                    singleLine = true,
                    isError = !delayValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                when (step.kind) {
                    AutomationStep.KIND_FIND_CLICK, AutomationStep.KIND_WAIT_TEXT, AutomationStep.KIND_DISMISS_POPUP -> {
                        OutlinedTextField(
                            value = keywords,
                            onValueChange = { keywords = it.take(200) },
                            label = { Text(t("关键词（用 | 分隔多个）", "Keywords (separate with |)")) },
                            supportingText = {
                                Text(
                                    if (step.kind == AutomationStep.KIND_DISMISS_POPUP) {
                                        t("留空使用默认关闭词", "Leave blank for default dismiss keywords")
                                    } else {
                                        t("例如：签到|立即领取|打卡", "e.g. Check in|Claim|Reward")
                                    },
                                )
                            },
                            isError = !keywordValid,
                        )
                        OutlinedTextField(
                            value = timeoutSec,
                            onValueChange = { timeoutSec = it },
                            label = { Text(t("最长等待超时（秒）", "Timeout (seconds)")) },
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
                                    label = { Text(t("${sec}秒", "${sec}s")) },
                                )
                            }
                        }
                        if (step.kind != AutomationStep.KIND_DISMISS_POPUP) {
                            DialogToggleCard(
                                title =
                                    if (step.kind == AutomationStep.KIND_WAIT_TEXT) {
                                        t("找不到仅记录不报错", "Log only if missing")
                                    } else {
                                        t("找不到则跳过不报错", "Skip if not found")
                                    },
                                activeSubtitle =
                                    if (step.kind == AutomationStep.KIND_WAIT_TEXT) {
                                        t("已开启 · 未匹配到文字时仅记录日志并继续", "On · Logs missing text and continues")
                                    } else {
                                        t("已开启 · 超时未找到目标时跳过此步", "On · Skips this step on timeout")
                                    },
                                inactiveSubtitle =
                                    if (step.kind == AutomationStep.KIND_WAIT_TEXT) {
                                        t("已关闭 · 超时未匹配到文字将判定任务失败", "Off · Fails task if text is missing")
                                    } else {
                                        t("已关闭 · 超时未找到目标将中止任务", "Off · Aborts task on timeout")
                                    },
                                checked = optional,
                                onCheckedChange = { optional = it },
                            )
                        }
                    }

                    AutomationStep.KIND_SWIPE_FEED -> {
                        OutlinedTextField(
                            value = repeatCount,
                            onValueChange = { repeatCount = it },
                            label = { Text(t("滑动次数（1–500）", "Swipe count (1–500)")) },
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
                                    label = { Text(t("${count}次", "$count×")) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = minWaitSec,
                                onValueChange = { minWaitSec = it },
                                label = { Text(t("最短停留(秒)", "Min wait (s)")) },
                                singleLine = true,
                                isError = !waitRangeValid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = maxWaitSec,
                                onValueChange = { maxWaitSec = it },
                                label = { Text(t("最长停留(秒)", "Max wait (s)")) },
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
                                    label = { Text(t("$lo–${hi}秒", "$lo–${hi}s")) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = swipeUp,
                                onClick = { swipeUp = true },
                                label = { Text(t("上滑（下一条）", "Swipe Up (Next)")) },
                            )
                            FilterChip(
                                selected = !swipeUp,
                                onClick = { swipeUp = false },
                                label = { Text(t("下滑（上一条）", "Swipe Down (Prev)")) },
                            )
                        }
                        DialogToggleCard(
                            title = t("每轮顺手关闭弹窗", "Auto-dismiss popups each swipe"),
                            activeSubtitle =
                                t(
                                    "已开启 · 每次滑动前尝试关闭常见弹窗（需无障碍）",
                                    "On · Checks common popups before swiping (Accessibility)",
                                ),
                            inactiveSubtitle =
                                t(
                                    "已关闭 · 仅执行拟人滑动，不检测弹窗",
                                    "Off · Swipes only without popup checks",
                                ),
                            warningSubtitle =
                                if (!accessibilityConnected) {
                                    t(
                                        "已开启，但当前未开启无障碍服务，运行时将无法关弹窗",
                                        "Enabled, but Accessibility is off so popups cannot be dismissed",
                                    )
                                } else {
                                    null
                                },
                            checked = dismissPopups,
                            onCheckedChange = { dismissPopups = it },
                        )
                    }

                    AutomationStep.KIND_GLOBAL_ACTION -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "back" to t("返回", "Back"),
                                "home" to t("桌面", "Home"),
                                "recents" to t("最近", "Recents"),
                            ).forEach { (value, label) ->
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
            ) { Text(t("保存", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } },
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
                supportingText = {
                    Text(if (numeric) t("范围：0–60000 毫秒", "Range: 0–60000 ms") else t("最多 80 个字符", "Max 80 characters"))
                },
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
            )
        },
        confirmButton = {
            TextButton(onClick = { save(value) }, enabled = valid) { Text(t("保存", "Save")) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(t("取消", "Cancel")) } },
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
        title = { Text(t("新建自动化任务", "New Automation Task")) },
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
                                if (selected != null && TaskTemplate.entries.any { name.endsWith(it.suffix()) }) {
                                    name = selected.label.take(70) + option.suffix()
                                }
                            },
                            label = { Text(option.label()) },
                        )
                    }
                }
                OutlinedTextField(name, { name = it.take(80) }, label = { Text(t("任务名称", "Task Name")) }, singleLine = true)
                OutlinedTextField(
                    query,
                    { query = it },
                    label = { Text(t("搜索目标应用", "Search target app")) },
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
                        item { Text(t("未找到可启动应用", "No launchable apps found"), Modifier.padding(16.dp)) }
                    } else {
                        items(visible, key = { it.packageName + "/" + it.activityName }) { app ->
                            ListItem(
                                headlineContent = { Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(app.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingContent = { if (app == selected) Icon(Icons.Rounded.Check, t("已选择", "Selected")) },
                                modifier =
                                    Modifier.clickable {
                                        packageKey = app.packageName + "/" + app.activityName
                                        if (name.isBlank()) name = app.label.take(70) + template.suffix()
                                    },
                            )
                        }
                    }
                }
                selected?.let {
                    Text(
                        t("已选择：${it.label} · ${template.label()}模板", "Selected: ${it.label} · ${template.label()} template"),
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
            ) { Text(t("创建", "Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } },
    )
}
