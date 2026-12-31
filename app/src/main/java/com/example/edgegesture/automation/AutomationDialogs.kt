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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecordConfirmDialog(
    accessibilityConnected: Boolean,
    lsposedConnected: Boolean,
    busy: Boolean,
    onConfirm: (useCrosshair: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var showCrosshair by rememberSaveable(accessibilityConnected, lsposedConnected) { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.FiberManualRecord, null) },
        title = {
            Text(
                if (accessibilityConnected && !lsposedConnected) {
                    t("打开悬浮录制面板？", "Open Floating Recorder?")
                } else {
                    t("开始手势实录？", "Start Live Gesture Recording?")
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = showCrosshair,
                        onClick = { showCrosshair = !showCrosshair },
                        leadingIcon =
                            if (showCrosshair) {
                                { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            },
                        label = { Text(t("叠加十字坐标准星", "Overlay Crosshair Aim")) },
                    )
                }
                val body =
                    when {
                        !accessibilityConnected ->
                            t(
                                "手势实录全程生效，十字准星直接叠加在实录画面上（录制中也可随时开关）：\n\n" +
                                    "• 直接操作屏幕：点击、长按、滑动与边缘侧滑返回都会实时录下，十字自动跟随显示坐标\n" +
                                    "• 精细瞄准点击：拖动十字中心准星定位，按「音量+」或点浮栏「模拟点击」即可真实点击并录制\n" +
                                    "• 系统返回：直接侧滑返回、按返回键或点浮栏「系统返回」均可录入\n" +
                                    "• 点「保存」或按「音量-」追加保存全部步骤（支持随时撤销）",
                                "Live gesture recording stays active with the crosshair overlaid on top (toggleable anytime):\n\n" +
                                    "• Interact directly: taps, long presses, swipes, and edge-back swipes record live " +
                                    "while the crosshair tracks coordinates\n" +
                                    "• Precision aim: drag the center reticle and press Vol+ or tap Sim Tap " +
                                    "to dispatch & record a real click\n" +
                                    "• System Back: edge-back swipe, Back key, or the HUD Back button all record a Back step\n" +
                                    "• Tap Save or press Vol- to append & save all steps (with live Undo)",
                            )
                        lsposedConnected ->
                            t(
                                "将打开悬浮录制控制栏，支持十字坐标准星直接叠加在手势实录之上：\n\n" +
                                    "• 实录模式（LSPosed）：点击、滑动、长按、返回全程实录，同时可用十字瞄准 + 音量+ 模拟点击\n" +
                                    "• 摆点模式（免 Root）：+点击、+滑动、+取字、系统返回，保存时追加到当前任务",
                                "Opens the floating recorder bar with the crosshair overlaid directly on live recording:\n\n" +
                                    "• Live Mode (LSPosed): records real taps, swipes, long presses & Back, " +
                                    "plus crosshair Vol+ simulated clicks\n" +
                                    "• Pin Mode: +Tap, +Swipe, +Text & Back, appended on Save",
                            )
                        else ->
                            t(
                                "将打开无障碍悬浮录制面板（默认叠加十字准星）：\n\n" +
                                    "• 拖动十字瞄准目标（自动直角框锁定控件），按「音量+」或点「模拟点击」真实点击并录制\n" +
                                    "• 点「返回」可真实返回并录下系统返回；关闭十字后可摆放 +点击 / +滑动 / +取字 标点",
                                "Opens the Accessibility floating recorder (with crosshair overlay enabled by default):\n\n" +
                                    "• Drag the crosshair to lock UI targets; press Vol+ or Sim Tap to click and record\n" +
                                    "• Tap Back to navigate back and record a Back step; " +
                                    "hide crosshair anytime for +Tap / +Swipe / +Text pins",
                            )
                    }
                Text(body)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(showCrosshair) },
                enabled = !busy,
            ) {
                Text(t("开始录制", "Start Recording"))
            }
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
                verticalArrangement = Arrangement.spacedBy(14.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    placeholder = {
                        if (template == TaskTemplate.Blank) {
                            Text(t("例如：通用点击录制", "e.g. Quick Tap Script"))
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (template == TaskTemplate.Blank) {
                    FilterChip(
                        selected = selected == null,
                        onClick = { packageKey = "" },
                        label = {
                            Text(
                                t(
                                    "不绑定应用（当前界面直接录制/运行）",
                                    "No target app (record/run on current screen)",
                                ),
                            )
                        },
                    )
                }
                OutlinedTextField(
                    query,
                    { query = it },
                    label = {
                        Text(
                            if (template == TaskTemplate.Blank) {
                                t("搜索目标应用（可选）", "Search target app (optional)")
                            } else {
                                t("搜索目标应用", "Search target app")
                            },
                        )
                    },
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
                                headlineContent = { Text(app.label, maxLines = 2) },
                                supportingContent = { Text(app.packageName, maxLines = 2) },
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
                if (selected != null) {
                    Text(
                        t("已选择：${selected.label} · ${template.label()}模板", "Selected: ${selected.label} · ${template.label()} template"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (template == TaskTemplate.Blank) {
                    Text(
                        t("当前为通用空白任务，无需绑定应用即可直接创建与录制。", "Generic blank task — can be created and recorded without binding an app."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val created =
                        when (template) {
                            TaskTemplate.CheckIn ->
                                selected?.let { app ->
                                    AutomationTask.checkInTemplate(name.trim(), app.packageName, app.activityName)
                                }
                            TaskTemplate.VideoFeed ->
                                selected?.let { app ->
                                    AutomationTask.videoFeedTemplate(name.trim(), app.packageName, app.activityName)
                                }
                            TaskTemplate.Blank ->
                                AutomationTask(
                                    name = name.trim(),
                                    packageName = selected?.packageName.orEmpty(),
                                    activityName = selected?.activityName.orEmpty(),
                                )
                        }
                    if (created != null) {
                        onCreate(created)
                    }
                },
                enabled = name.isNotBlank() && (template == TaskTemplate.Blank || selected != null),
            ) { Text(t("创建", "Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("取消", "Cancel")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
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
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
                    ) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("粘贴剪贴板", "Paste"))
                    }
                    FilledTonalButton(
                        onClick = { openFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        enabled = !busy,
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("选择文件", "Choose File"))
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
