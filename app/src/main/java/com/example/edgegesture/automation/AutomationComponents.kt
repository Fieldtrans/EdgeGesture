package com.example.edgegesture.automation

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.components.BellToggle
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideActionMenu
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.IconCueStyle
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SquishSwitch
import com.example.edgegesture.ui.components.dampedIconCue
import com.example.edgegesture.ui.components.isLargeFontLayout
import com.example.edgegesture.ui.components.physicalPressSurface
import com.example.edgegesture.ui.components.rememberPhysicalPressState
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EngineStatusCard(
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

    val largeFont = isLargeFontLayout()
    Card(
        shape = RoundedCornerShape(24.dp),
        colors =
            CardDefaults.cardColors(
                containerColor = cardContainer,
                contentColor = cardContent,
            ),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val autoXChip: @Composable (Modifier) -> Unit = { mod ->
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
                    modifier = mod,
                )
            }
            val lsposedChip: @Composable (Modifier) -> Unit = { mod ->
                EngineCapabilityChip(
                    icon = Icons.Rounded.Bolt,
                    title = t("LSPosed 录制", "LSPosed Record"),
                    subtitle = if (state.lsposedConnected) t("已连接 · 可实录", "Connected · Live") else t("未连接 · 查看说明", "Offline · Guide"),
                    active = state.lsposedConnected,
                    onClick = onOpenLsposedGuide,
                    modifier = mod,
                )
            }
            if (largeFont) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    autoXChip(Modifier.fillMaxWidth())
                    lsposedChip(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    autoXChip(Modifier.weight(1f))
                    lsposedChip(Modifier.weight(1f))
                }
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
internal fun EngineCapabilityChip(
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
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = fgColor.copy(alpha = 0.78f),
                )
            }
        }
    }
}

@Composable
internal fun TaskListCard(
    task: AutomationTask,
    state: AutomationUiState,
    onSelect: () -> Unit,
    onRun: () -> Unit,
    onToggleSchedule: (Boolean) -> Unit,
) {
    val haptics = LocalAppHaptics.current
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
                    onPressDown = { haptics?.press() },
                )
                .clickable(
                    interactionSource = cardInteraction,
                    indication = null,
                    role = Role.Button,
                ) {
                    haptics?.click()
                    onSelect()
                },
    ) {
        ListItem(
            modifier = Modifier.padding(vertical = 4.dp),
            headlineContent = { Text(task.name) },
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
                        task.enabled -> task.scheduleSummary()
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
                                haptics?.confirm()
                                onRun()
                            },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, t("立即运行", "Run now"), modifier = Modifier.size(18.dp))
                        }
                    }
                    SquishSwitch(
                        checked = task.enabled,
                        enabled = canToggleSchedule,
                        onCheckedChange = onToggleSchedule,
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

@Composable
internal fun AddStepButton(
    expanded: Boolean,
    enabled: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onAddStep: (step: AutomationStep, openEditor: Boolean) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    Box {
        FilledTonalButton(
            onClick = {
                haptics?.click()
                onExpandedChange(true)
            },
            enabled = enabled,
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
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            options = stepOptions,
            menuWidth = 256.dp,
            alignEnd = true,
            onSelect = { stepType ->
                when (stepType) {
                    "find_click" ->
                        onAddStep(
                            AutomationStep(
                                delayMs = 600,
                                kind = AutomationStep.KIND_FIND_CLICK,
                                targetText = t("签到|立即领取", "Check in|Claim"),
                                timeoutMs = 8_000,
                            ),
                            true,
                        )
                    "swipe_feed" ->
                        onAddStep(
                            AutomationStep(
                                delayMs = 500,
                                kind = AutomationStep.KIND_SWIPE_FEED,
                                repeatCount = 20,
                                minWaitMs = 6_000,
                                maxWaitMs = 14_000,
                                swipeUp = true,
                                dismissPopups = true,
                            ),
                            true,
                        )
                    "dismiss_popup" ->
                        onAddStep(
                            AutomationStep(
                                delayMs = 500,
                                kind = AutomationStep.KIND_DISMISS_POPUP,
                                targetText = AutomationStep.DEFAULT_POPUP_KEYWORDS,
                                timeoutMs = 3_000,
                                optional = true,
                            ),
                            true,
                        )
                    "wait_text" ->
                        onAddStep(
                            AutomationStep(
                                delayMs = 800,
                                kind = AutomationStep.KIND_WAIT_TEXT,
                                targetText = t("已签到|明日再来", "Checked in|Come back tomorrow"),
                                timeoutMs = 6_000,
                                optional = true,
                            ),
                            true,
                        )
                    "wait" -> onAddStep(AutomationStep(delayMs = 1_000), false)
                    "global_action" ->
                        onAddStep(
                            AutomationStep(
                                delayMs = 600,
                                kind = AutomationStep.KIND_GLOBAL_ACTION,
                                targetText = "home",
                            ),
                            true,
                        )
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskControls(
    task: AutomationTask,
    state: AutomationUiState,
    onSave: (AutomationTask) -> Unit,
    onRun: (AutomationTask) -> Unit,
    onRecord: () -> Unit,
    onDelete: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onCopyJson: () -> Unit = {},
    onExportJson: () -> Unit = {},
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

    val largeFont = isLargeFontLayout()
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(task.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { rename = true }, enabled = !state.busy) { Icon(Icons.Rounded.Edit, t("修改名称", "Rename")) }
        }
        Text(
            if (task.hasTargetApp) task.packageName else t("当前界面（不限应用）", "Current screen (any app)"),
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
                        Text(t("去开启无障碍", "Enable"), maxLines = 1)
                    }
                }
            }
        }
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            val scheduleTextBlock: @Composable (Modifier) -> Unit = { mod ->
                Column(
                    modifier = mod,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = t("定时执行", "Schedule"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (task.steps.isEmpty()) {
                                t("添加步骤或录制后可开启", "Add steps or record first")
                            } else {
                                t("按星期定时执行，解锁且空闲时尝试一次", "Runs once on scheduled days when unlocked and idle")
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val scheduleToggle: @Composable () -> Unit = {
                BellToggle(
                    checked = task.enabled,
                    onCheckedChange = { onSave(task.copy(enabled = it)) },
                    inactiveLabel = t("开启定时", "Enable"),
                    activeLabel = t("已开启", "Enabled"),
                    enabled = !state.busy && task.steps.isNotEmpty(),
                )
            }
            if (largeFont) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    scheduleTextBlock(Modifier.fillMaxWidth())
                    scheduleToggle()
                }
            } else {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    scheduleTextBlock(Modifier.weight(1f))
                    scheduleToggle()
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp))
            ListItem(
                headlineContent = { Text(t("执行时间", "Scheduled Time")) },
                supportingContent = {
                    val summary = task.scheduleSummary()
                    Text(
                        if (task.enabled) {
                            t("$summary · 已启用", "$summary · Active")
                        } else {
                            t("$summary · 开启定时后生效", "$summary · Enable schedule to activate")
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
            HorizontalDivider(Modifier.padding(horizontal = 18.dp))
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        AutomationTask.ALL_DAYS_MASK to t("每天", "Daily"),
                        AutomationTask.WEEKDAYS_MASK to t("工作日", "Weekdays"),
                        AutomationTask.WEEKENDS_MASK to t("周末", "Weekends"),
                    ).forEach { (mask, label) ->
                        FilterChip(
                            selected = task.daysOfWeek == mask,
                            enabled = !state.busy,
                            onClick = {
                                haptics?.click()
                                if (task.daysOfWeek != mask) {
                                    onSave(task.copy(daysOfWeek = mask))
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }
                val dayLabels =
                    listOf(
                        t("一", "M"),
                        t("二", "T"),
                        t("三", "W"),
                        t("四", "T"),
                        t("五", "F"),
                        t("六", "S"),
                        t("日", "S"),
                    )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    dayLabels.forEachIndexed { index, label ->
                        val bit = 1 shl index
                        val selected = (task.daysOfWeek and bit) != 0
                        val chipBg by animateColorAsState(
                            targetValue =
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            animationSpec = tween(160),
                            label = "dayChipBg$index",
                        )
                        val chipFg by animateColorAsState(
                            targetValue =
                                if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            animationSpec = tween(160),
                            label = "dayChipFg$index",
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = chipBg,
                            contentColor = chipFg,
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .clickable(enabled = !state.busy) {
                                        val nextMask = task.daysOfWeek xor bit
                                        if (nextMask == 0) return@clickable
                                        haptics?.click()
                                        onSave(task.copy(daysOfWeek = nextMask))
                                    },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 10.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = task.catchUpOnUnlock,
                            enabled = !state.busy,
                            role = Role.Switch,
                            onValueChange = { next ->
                                haptics?.toggle(next)
                                onSave(task.copy(catchUpOnUnlock = next))
                            },
                        )
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = t("解锁后自动补跑", "Catch-up After Unlock"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (task.catchUpOnUnlock) {
                                t(
                                    "锁屏错过定时后，解锁时倒计时 5 秒补跑（可跳过）",
                                    "Runs with a skippable 5s countdown after unlocking",
                                )
                            } else {
                                t(
                                    "超过定时 15 分钟未执行则跳过当日",
                                    "Skips the day if missed by over 15 minutes",
                                )
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SquishSwitch(
                    checked = task.catchUpOnUnlock,
                    enabled = !state.busy,
                    onCheckedChange = null,
                )
            }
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
        val recordBtn: @Composable (Modifier) -> Unit = { mod ->
            FilledTonalButton(
                onClick = onRecord,
                enabled = (state.accessibilityConnected || state.lsposedConnected) && !state.busy,
                modifier = mod.heightIn(min = 48.dp),
            ) {
                Text(
                    if (task.steps.isNotEmpty()) t("十字预录 / 重录", "Crosshair / Record") else t("十字预录 / 录制", "Crosshair / Record"),
                )
            }
        }
        val runBtn: @Composable (Modifier) -> Unit = { mod ->
            Button(
                onClick = { onRun(task) },
                enabled = canRun,
                modifier = mod.heightIn(min = 48.dp),
            ) {
                Text(t("立即运行", "Run Now"))
            }
        }
        val copyBtn: @Composable (Modifier) -> Unit = { mod ->
            FilledTonalButton(
                onClick = onCopyJson,
                enabled = !state.busy,
                modifier = mod.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("复制 JSON", "Copy JSON"))
            }
        }
        val exportBtn: @Composable (Modifier) -> Unit = { mod ->
            FilledTonalButton(
                onClick = onExportJson,
                enabled = !state.busy,
                modifier = mod.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.FileUpload, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("导出文件", "Export JSON"))
            }
        }
        if (largeFont) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                recordBtn(Modifier.fillMaxWidth())
                runBtn(Modifier.fillMaxWidth())
                copyBtn(Modifier.fillMaxWidth())
                exportBtn(Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                recordBtn(Modifier.weight(1f))
                runBtn(Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                copyBtn(Modifier.weight(1f))
                exportBtn(Modifier.weight(1f))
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
internal fun StepRow(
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
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
internal fun DialogToggleCard(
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
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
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
