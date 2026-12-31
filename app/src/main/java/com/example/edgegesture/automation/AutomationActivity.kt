package com.example.edgegesture.automation

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.edgegesture.AppLanguage
import com.example.edgegesture.AppLanguageManager
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.SavedConfigBroadcaster
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.haptics.rememberAppHaptics
import com.example.edgegesture.ui.theme.EdgeGestureTheme
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AutomationActivity : ComponentActivity() {
    private val model: AutomationViewModel by viewModels()
    private var appLanguageState by mutableStateOf(AppLanguage.SYSTEM)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appLanguageState = AppLanguageManager.sync(this)
        applyExcludeFromRecentsFromPrefs()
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
        applyExcludeFromRecentsFromPrefs()
    }

    private fun applyExcludeFromRecentsFromPrefs() {
        runCatching {
            val exclude =
                SavedConfigBroadcaster.chooseConfigPrefs(this)
                    .getBoolean(
                        GestureConfig.KEY_EXCLUDE_FROM_RECENTS,
                        GestureConfig.DEFAULT_EXCLUDE_FROM_RECENTS,
                    )
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            activityManager.appTasks.forEach { task ->
                task.setExcludeFromRecents(exclude)
            }
        }
    }
}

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
        onImportJson = model::importTaskJson,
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
    onRecord: (String, Boolean) -> Unit = { _, _ -> },
    onRun: (AutomationTask) -> Unit = {},
    onStop: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onRequestApps: () -> Unit = {},
    onImportJson: (String, (AutomationTask) -> Unit) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    var selectedId by rememberSaveable(initialSelectedId) { mutableStateOf(initialSelectedId) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var recordId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var addStepMenuOpen by remember { mutableStateOf(false) }
    var editingStepIndex by remember { mutableStateOf<Int?>(null) }
    var pendingExportTask by remember { mutableStateOf<AutomationTask?>(null) }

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
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val target = pendingExportTask
            pendingExportTask = null
            if (uri == null || target == null) return@rememberLauncherForActivityResult
            runCatching {
                val jsonBytes = target.toShareJsonString().toByteArray(Charsets.UTF_8)
                val out = context.contentResolver.openOutputStream(uri) ?: error("Output stream unavailable")
                out.use { it.write(jsonBytes) }
            }.onSuccess {
                haptics.confirm()
                Toast.makeText(context, t("已导出任务 JSON", "Task JSON exported"), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    t("导出失败：${err.message}", "Export failed: ${err.message}"),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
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
                                showImportDialog = true
                            },
                            enabled = !state.busy,
                        ) {
                            Icon(Icons.Rounded.FileDownload, t("导入任务", "Import Task"))
                        }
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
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
                            TaskListCard(
                                task = task,
                                state = state,
                                onSelect = { selectedId = task.id },
                                onRun = { onRun(task) },
                                onToggleSchedule = { next -> onSave(task.copy(enabled = next)) },
                            )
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
                                onCopyJson = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("EdgeGestureTask", detailTask.toShareJsonString()))
                                    haptics.confirm()
                                    Toast.makeText(context, t("已复制任务 JSON", "Task JSON copied"), Toast.LENGTH_SHORT).show()
                                },
                                onExportJson = {
                                    haptics.click()
                                    pendingExportTask = detailTask
                                    val safeName =
                                        detailTask.name
                                            .replace(Regex("""[\\/:*?"<>|]"""), "_")
                                            .trim()
                                            .ifBlank { "task" }
                                            .take(48)
                                    exportLauncher.launch("$safeName.json")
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
                                AddStepButton(
                                    expanded = addStepMenuOpen,
                                    enabled = !state.busy && detailTask.steps.size < 100,
                                    onExpandedChange = { addStepMenuOpen = it },
                                    onAddStep = { newStep, openEditor ->
                                        val nextIndex = detailTask.steps.size
                                        onSave(detailTask.copy(steps = detailTask.steps + newStep))
                                        if (openEditor) editingStepIndex = nextIndex
                                    },
                                )
                            }
                        }
                        if (detailTask.steps.isEmpty()) {
                            item {
                                Text(
                                    t(
                                        "点击右上角「添加步骤」配置 AutoX 规则，或点击「悬浮标点 / 录制」可视化添加操作。",
                                        "Tap \"Add Step\" to add AutoX rules, or tap \"Recorder\" to record visually.",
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
            LsposedGuideDialog(onDismiss = { showLsposedGuide = false })
        }
        if (creating) {
            CreateTaskDialog(state.apps, state.appsLoaded, onDismiss = { creating = false }) { task ->
                onSave(task)
                creating = false
                selectedId = task.id
            }
        }
        if (recordId != null) {
            RecordConfirmDialog(
                accessibilityConnected = state.accessibilityConnected,
                lsposedConnected = state.lsposedConnected,
                busy = state.busy,
                onConfirm = { useCrosshair ->
                    haptics.confirm()
                    onRecord(recordId!!, useCrosshair)
                    recordId = null
                },
                onDismiss = { recordId = null },
            )
        }
        if (deleteId != null) {
            DeleteTaskDialog(
                busy = state.busy,
                onConfirm = {
                    haptics.confirm()
                    onDelete(deleteId!!)
                    deleteId = null
                    selectedId = null
                },
                onDismiss = { deleteId = null },
            )
        }
        if (showImportDialog) {
            ImportTaskDialog(
                busy = state.busy,
                onDismiss = { showImportDialog = false },
                onImport = { rawJson ->
                    onImportJson(rawJson) { imported ->
                        haptics.confirm()
                        showImportDialog = false
                        selectedId = imported.id
                        Toast.makeText(
                            context,
                            t("已导入：${imported.name}", "Imported: ${imported.name}"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )
        }
        if (showHistory) {
            RunHistorySheet(history = state.history, onDismiss = { showHistory = false })
        }
    }
}
