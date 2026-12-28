package com.example.edgegesture.ui.screens

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.AppLanguage
import com.example.edgegesture.EdgeTileService
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.R
import com.example.edgegesture.automation.AutomationActivity
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.GlideSelect
import com.example.edgegesture.ui.components.IconCueStyle
import com.example.edgegesture.ui.components.SettingSwitch
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.dampedIconCue
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.drawable.Icon as AndroidIcon

@Composable
fun OverviewPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    hookStatus: HookStatus,
    onOpenTrigger: () -> Unit,
    onOpenPointer: () -> Unit,
    onOpenActions: () -> Unit,
    onOpenPieMenu: () -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.SYSTEM,
    onLanguageChange: (AppLanguage) -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showLsposedGuideDialog by remember { mutableStateOf(false) }
    var showAppBlacklistSheet by remember { mutableStateOf(false) }
    var pendingDiagnosticReport by remember { mutableStateOf<String?>(null) }
    val exportDiagnosticsLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri ->
            val payload = pendingDiagnosticReport
            pendingDiagnosticReport = null
            if (uri == null || payload.isNullOrBlank()) return@rememberLauncherForActivityResult
            scope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { output ->
                                output.write(payload.toByteArray(Charsets.UTF_8))
                            } ?: error("openOutputStream returned null")
                        }
                    }
                result.onSuccess {
                    Toast.makeText(
                        context,
                        t("诊断报告已导出", "Diagnostic report exported"),
                        Toast.LENGTH_SHORT,
                    ).show()
                }.onFailure { e ->
                    Toast.makeText(
                        context,
                        t("导出失败：${e.message}", "Export failed: ${e.message}"),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    val isTracker = settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        HeroGestureCard(
            settings = settings,
            hookStatus = hookStatus,
            onSettingsChange = onSettingsChange,
            onOpenActions = onOpenActions,
        )

        EngineModeCard(
            settings = settings,
            hookStatus = hookStatus,
            onSelectLsposed = {
                when {
                    hookStatus.enhancedActive ->
                        Toast.makeText(
                            context,
                            t("当前已在 LSPosed 增强模式运行", "Already running in LSPosed mode"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    hookStatus.lsposedLoaded && !settings.enabled ->
                        onSettingsChange(settings.copy(enabled = true))
                    else -> showLsposedGuideDialog = true
                }
            },
            onSelectAccessibility = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }.onFailure {
                    Toast.makeText(
                        context,
                        t("无法打开无障碍设置", "Unable to open Accessibility settings"),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BentoTile(
                    icon = Icons.Rounded.TouchApp,
                    title = t("触发区域", "Trigger Area"),
                    metric =
                        t(
                            "宽 ${settings.edgeWidthDp}dp · ±${settings.swipeAngleDegrees}°",
                            "${settings.edgeWidthDp}dp · ±${settings.swipeAngleDegrees}°",
                        ),
                    iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = onOpenTrigger,
                    modifier = Modifier.weight(1f),
                )
                BentoTile(
                    icon = if (isTracker) Icons.Rounded.RadioButtonChecked else Icons.Rounded.NorthWest,
                    title = t("指针手感", "Pointer Feel"),
                    metric =
                        if (isTracker) {
                            t("摇杆 · ${settings.trackerSensitivity}%", "Tracker · ${settings.trackerSensitivity}%")
                        } else {
                            t("直线 · ${settings.pointerSensitivity}%", "Line · ${settings.pointerSensitivity}%")
                        },
                    iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = onOpenPointer,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val hasLongPressAction =
                    GestureConfig.edges.any { edge ->
                        val baseKey = GestureConfig.actionKey(edge, GestureConfig.GESTURE_LONG_PRESS)
                        if (!settings.zoneActionsEnabled) {
                            (settings.actionByKey[baseKey] ?: GestureConfig.ACTION_NONE) != GestureConfig.ACTION_NONE
                        } else {
                            GestureConfig.zones.any { zone ->
                                val zoneKey = GestureConfig.zoneActionKey(edge, zone, GestureConfig.GESTURE_LONG_PRESS)
                                val fallback = settings.actionByKey[baseKey] ?: GestureConfig.ACTION_NONE
                                (settings.actionByKey[zoneKey] ?: fallback) != GestureConfig.ACTION_NONE
                            }
                        }
                    }
                val hasBottomAction =
                    settings.bottomEdgeEnabled &&
                        GestureConfig.bottomZones.any { zone ->
                            GestureConfig.bottomGestures.any { gesture ->
                                val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                                val fallback = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                                (settings.actionByKey[zoneKey] ?: fallback) != GestureConfig.ACTION_NONE
                            }
                        }
                val activeParts =
                    buildList {
                        if (settings.swipeGesturesEnabled) add(t("滑动", "Swipe"))
                        if (settings.doubleTapEnabled) add(t("双击", "2×Tap"))
                        if (hasLongPressAction) add(t("长按", "Hold"))
                        if (hasBottomAction) add(t("底部", "Bottom"))
                    }
                val actionsMetric =
                    if (activeParts.isEmpty()) {
                        t("未开启 · 点击启用", "Off · Tap to enable")
                    } else {
                        t("已启：${activeParts.joinToString(" · ")}", "On: ${activeParts.joinToString(" · ")}")
                    }
                BentoTile(
                    icon = Icons.Rounded.AccountTree,
                    title = t("手势动作", "Actions"),
                    metric = actionsMetric,
                    iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    iconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = onOpenActions,
                    modifier = Modifier.weight(1f),
                )
                BentoTile(
                    icon = Icons.Rounded.Schedule,
                    title = t("自动化任务", "Automation"),
                    metric = t("AutoX 规则 · 悬浮标点", "AutoX · Recorder"),
                    iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    onClick = {
                        context.startActivity(Intent(context, AutomationActivity::class.java))
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            PieMenuBannerCard(
                pieConfig = settings.pieMenuConfig,
                onClick = onOpenPieMenu,
            )
        }

        SceneGuardSection(
            settings = settings,
            onSettingsChange = onSettingsChange,
            onOpenAppBlacklist = { showAppBlacklistSheet = true },
        )

        SettingsSection(
            title = t("系统与快捷", "System & Controls"),
            icon = Icons.Rounded.Vibration,
            iconModifier =
                Modifier.dampedIconCue(
                    active = settings.hapticFeedbackEnabled,
                    style = IconCueStyle.VibrationShake,
                ),
        ) {
            SettingSwitch(
                title = t("触觉反馈", "Haptic Feedback"),
                description =
                    t(
                        "触发热区、跨过取消圈及控件交互时提供细腻震动。",
                        "Crisp tactile cues for triggers, cancel threshold, and UI controls.",
                    ),
                checked = settings.hapticFeedbackEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(hapticFeedbackEnabled = it)) },
                forceHaptic = true,
            )
            SettingsDivider()
            SettingSwitch(
                title = t("在最近任务中隐藏", "Hide from Recents"),
                description =
                    t(
                        "开启后，EdgeGesture 卡片不会出现在系统最近任务列表中。",
                        "Removes EdgeGesture cards from the system Recents switcher.",
                    ),
                checked = settings.excludeFromRecents,
                onCheckedChange = { onSettingsChange(settings.copy(excludeFromRecents = it)) },
            )
            SettingsDivider()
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
                        text = t("应用语言", "Language"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            t(
                                "切换界面与自动化提示语言（同步系统单应用语言）",
                                "Switch app and automation language (syncs with system per-app language)",
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                GlideSelect(
                    options =
                        listOf(
                            GlideOption(
                                value = AppLanguage.SYSTEM,
                                label = t("跟随系统", "Follow System"),
                                tag = t("自动", "Auto"),
                            ),
                            GlideOption(
                                value = AppLanguage.ZH,
                                label = "简体中文",
                                tag = "ZH",
                            ),
                            GlideOption(
                                value = AppLanguage.EN,
                                label = "English",
                                tag = "EN",
                            ),
                        ),
                    selectedValue = appLanguage,
                    onSelect = onLanguageChange,
                    modifier = Modifier.widthIn(max = 168.dp),
                )
            }
            SettingsDivider()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
                            text = t("快捷开关磁贴", "Quick Settings Tile"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text =
                                t(
                                    "一键添加到系统下拉控制中心，随时开关边缘手势",
                                    "Add the EdgeGesture toggle tile to Quick Settings",
                                ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier =
                            Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button) {
                                    haptics?.click()
                                    requestAddQuickSettingsTile(context)
                                },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = t("添加磁贴", "Add Tile"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = t("快捷开关磁贴", "Quick Settings Tile"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            t(
                                "可在系统下拉控制中心编辑添加「边缘手势」磁贴",
                                "Add the EdgeGesture tile from Quick Settings edit",
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilledTonalButton(
                onClick = {
                    haptics?.click()
                    showDiagnosticsSheet = true
                },
                shape = RoundedCornerShape(16.dp),
                colors =
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = t("诊断日志", "Diagnostics"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = {
                    haptics?.click()
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Fieldtrans/EdgeGesture")),
                        )
                    }.onFailure {
                        Toast.makeText(
                            context,
                            t("无法打开链接", "Unable to open link"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors =
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = t("关于项目", "About"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            text =
                t(
                    "启用 LSPosed 模块后建议重启；杀掉 App 不会停止已保存的手势配置。",
                    "Reboot after enabling the LSPosed module; killing this app will not stop saved gestures.",
                ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showAppBlacklistSheet) {
        AppBlacklistSheet(
            blockedPackages = settings.blockedPackages,
            onBlockedPackagesChange = { next ->
                onSettingsChange(settings.copy(blockedPackages = next))
            },
            onDismiss = {
                haptics?.click()
                showAppBlacklistSheet = false
            },
        )
    }

    if (showLsposedGuideDialog) {
        LsposedGuideDialog(
            onDismiss = {
                haptics?.click()
                showLsposedGuideDialog = false
            },
        )
    }

    if (showDiagnosticsSheet) {
        DiagnosticsSheet(
            settings = settings,
            hookStatus = hookStatus,
            onSettingsChange = onSettingsChange,
            onOpenActions = onOpenActions,
            onExportDiagnostics = { report ->
                pendingDiagnosticReport = report
                exportDiagnosticsLauncher.launch("EdgeGesture-diagnostics.txt")
            },
            onDismiss = {
                haptics?.click()
                showDiagnosticsSheet = false
            },
        )
    }
}

@Composable
private fun LsposedGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("切换到 LSPosed 模式", "Switch to LSPosed Mode")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text =
                        t(
                            "LSPosed 增强模式通过系统输入过滤器运行，响应更快且不依赖无障碍悬浮层。",
                            "LSPosed mode runs via the system input filter for lower latency without accessibility edge overlays.",
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text =
                        t(
                            "1. 打开 LSPosed 管理器 → 模块 → 启用 EdgeGesture",
                            "1. Open LSPosed Manager → Modules → Enable EdgeGesture",
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text =
                        t(
                            "2. 在作用域中勾选「系统框架 (System Framework)」和 EdgeGesture",
                            "2. Enable scope for System Framework and EdgeGesture",
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text =
                        t(
                            "3. 重启设备后，LSPosed 会自动接管并优先于无障碍模式运行",
                            "3. Reboot; LSPosed automatically takes priority over Accessibility",
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(t("知道了", "Got it"))
            }
        },
    )
}

@Suppress("NewApi")
private fun requestAddQuickSettingsTile(context: Context) {
    val statusBarManager = context.getSystemService(StatusBarManager::class.java)
    if (statusBarManager == null) {
        Toast.makeText(
            context,
            t("当前系统不支持快捷添加磁贴", "Quick Settings tile request is unavailable"),
            Toast.LENGTH_SHORT,
        ).show()
        return
    }
    val component = ComponentName(context, EdgeTileService::class.java)
    val icon = AndroidIcon.createWithResource(context, R.drawable.ic_qs_edge_gesture)
    val label = t("边缘手势", "EdgeGesture")
    runCatching {
        statusBarManager.requestAddTileService(
            component,
            label,
            icon,
            context.mainExecutor,
        ) { result ->
            val message =
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        t("已添加「边缘手势」磁贴", "EdgeGesture tile added")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        t("磁贴已在控制中心中", "Tile is already in Quick Settings")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                        t("未添加磁贴", "Tile not added")
                    else ->
                        t("添加磁贴失败（错误码 $result）", "Failed to add tile (code $result)")
                }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }.onFailure {
        Toast.makeText(
            context,
            t("无法请求添加磁贴", "Unable to request tile addition"),
            Toast.LENGTH_SHORT,
        ).show()
    }
}
