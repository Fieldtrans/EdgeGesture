package com.example.edgegesture.automation

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.utils.t
import java.text.DateFormat
import java.util.Date

internal enum class TaskTemplate {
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

@Composable
internal fun LsposedGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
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
            TextButton(onClick = onDismiss) { Text(t("知道了", "Got it")) }
        },
    )
}

@Composable
internal fun RecordConfirmDialog(
    accessibilityConnected: Boolean,
    lsposedConnected: Boolean,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FiberManualRecord, null) },
        title = {
            Text(
                if (accessibilityConnected) {
                    t("打开悬浮标点 / 录制？", "Open Floating Recorder?")
                } else {
                    t("开始录制操作？", "Start Recording?")
                },
            )
        },
        text = {
            val body =
                when {
                    accessibilityConnected && lsposedConnected ->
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
                    accessibilityConnected ->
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
                onClick = onConfirm,
                enabled = !busy,
            ) { Text(if (accessibilityConnected) t("打开悬浮栏", "Open Overlay") else t("开始录制", "Start Recording")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } },
    )
}

@Composable
internal fun DeleteTaskDialog(
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("删除任务？", "Delete task?")) },
        text = { Text(t("任务和步骤将被删除，执行记录保留。", "The task and its steps will be removed; history is kept.")) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !busy,
            ) { Text(t("删除", "Delete")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RunHistorySheet(
    history: List<RunHistory>,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(t("执行记录", "Run History"), Modifier.padding(24.dp), style = MaterialTheme.typography.headlineSmall)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (history.isEmpty()) item { Text(t("暂无执行记录", "No run history yet"), Modifier.padding(24.dp)) }
            items(history) { row ->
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditStepDialog(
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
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
internal fun TextValueDialog(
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
internal fun CreateTaskDialog(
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
                OutlinedTextField(
                    name,
                    { name = it.take(80) },
                    label = { Text(t("任务名称", "Task Name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    query,
                    { query = it },
                    label = { Text(t("搜索目标应用", "Search target app")) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    modifier = Modifier.fillMaxWidth(),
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

@Composable
internal fun ImportTaskDialog(
    busy: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit,
) {
    val context = LocalContext.current
    var jsonText by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }

    val openFileLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching {
                val input = context.contentResolver.openInputStream(uri) ?: error(t("无法打开文件", "Unable to open file"))
                val maxBytes = 250_000
                val bytes =
                    input.use { stream ->
                        val buffer = ByteArray(maxBytes + 1)
                        var total = 0
                        while (total < buffer.size) {
                            val read = stream.read(buffer, total, buffer.size - total)
                            if (read <= 0) break
                            total += read
                        }
                        if (total > maxBytes) {
                            error(t("文件过大（超过 250 KB）", "File too large (over 250 KB)"))
                        }
                        buffer.copyOf(total)
                    }
                bytes.toString(Charsets.UTF_8)
            }.onSuccess { content ->
                jsonText = content
                localError = null
            }.onFailure { err ->
                localError = err.message ?: t("读取文件失败", "Failed to read file")
            }
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FileDownload, null) },
        title = { Text(t("导入任务 JSON", "Import Task JSON")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip =
                                clipboard?.primaryClip
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                            if (clip.isNullOrBlank()) {
                                localError = t("剪贴板为空", "Clipboard is empty")
                            } else {
                                jsonText = clip
                                localError = null
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(t("粘贴剪贴板", "Paste"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = { openFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(t("选择文件", "Choose File"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        localError = null
                    },
                    label = { Text(t("任务 JSON 内容", "Task JSON")) },
                    placeholder = {
                        Text(t("粘贴 EdgeGestureTask JSON 或选择 .json 文件", "Paste EdgeGestureTask JSON or choose a .json file"))
                    },
                    isError = localError != null,
                    supportingText = {
                        Text(
                            localError
                                ?: t(
                                    "导入后会自动生成新 ID 并关闭定时，确认无误后再开启。",
                                    "Imported tasks receive a new ID with schedule disabled until you enable it.",
                                ),
                        )
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && jsonText.isNotBlank(),
                onClick = {
                    val result = runCatching { AutomationTask.fromShareJsonString(jsonText) }
                    if (result.isSuccess) {
                        localError = null
                        onImport(jsonText)
                    } else {
                        localError = result.exceptionOrNull()?.message ?: t("任务 JSON 格式无效", "Invalid task JSON")
                    }
                },
            ) { Text(t("导入", "Import")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } },
    )
}
