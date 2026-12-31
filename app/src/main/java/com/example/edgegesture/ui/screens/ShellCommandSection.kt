package com.example.edgegesture.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ShellCommandExecutor
import com.example.edgegesture.ShellCommandPreset
import com.example.edgegesture.ShellExecutionResult
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SquishSwitch
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ShellCommandTemplate(
    val id: String,
    val categoryZh: String,
    val categoryEn: String,
    val nameZh: String,
    val nameEn: String,
    val command: String,
    val useRoot: Boolean,
)

private val BUILTIN_SHELL_TEMPLATES =
    listOf(
        // 网络与连接
        ShellCommandTemplate(
            id = "tpl_toggle_wifi",
            categoryZh = "网络与连接",
            categoryEn = "Network",
            nameZh = "切换 Wi-Fi",
            nameEn = "Toggle Wi-Fi",
            command = "if [ \"\$(settings get global wifi_on)\" = \"1\" ]; then svc wifi disable; else svc wifi enable; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_data",
            categoryZh = "网络与连接",
            categoryEn = "Network",
            nameZh = "切换移动数据",
            nameEn = "Toggle Mobile Data",
            command =
                "if [ \"\$(settings get global mobile_data)\" = \"1\" ]; then " +
                    "svc data disable; else svc data enable; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_bt",
            categoryZh = "网络与连接",
            categoryEn = "Network",
            nameZh = "切换蓝牙",
            nameEn = "Toggle Bluetooth",
            command =
                "if [ \"\$(settings get global bluetooth_on)\" = \"1\" ]; then " +
                    "svc bluetooth disable; else svc bluetooth enable; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_airplane",
            categoryZh = "网络与连接",
            categoryEn = "Network",
            nameZh = "切换飞行模式",
            nameEn = "Toggle Airplane Mode",
            command =
                "if [ \"\$(settings get global airplane_mode_on)\" = \"1\" ]; then " +
                    "cmd connectivity airplane-mode disable; else cmd connectivity airplane-mode enable; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_nfc",
            categoryZh = "网络与连接",
            categoryEn = "Network",
            nameZh = "切换 NFC",
            nameEn = "Toggle NFC",
            command = "if dumpsys nfc | grep -q 'mState=on'; then svc nfc disable; else svc nfc enable; fi",
            useRoot = true,
        ),
        // 显示与系统开关
        ShellCommandTemplate(
            id = "tpl_toggle_dark",
            categoryZh = "显示与开关",
            categoryEn = "Display & System",
            nameZh = "切换深色模式",
            nameEn = "Toggle Dark Mode",
            command = "if cmd uimode night | grep -q 'yes'; then cmd uimode night no; else cmd uimode night yes; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_rotation",
            categoryZh = "显示与开关",
            categoryEn = "Display & System",
            nameZh = "切换自动旋转",
            nameEn = "Toggle Auto-Rotate",
            command =
                "if [ \"\$(settings get system accelerometer_rotation)\" = \"1\" ]; then " +
                    "settings put system accelerometer_rotation 0; else settings put system accelerometer_rotation 1; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_dnd",
            categoryZh = "显示与开关",
            categoryEn = "Display & System",
            nameZh = "切换勿扰模式",
            nameEn = "Toggle Do Not Disturb",
            command =
                "if [ \"\$(settings get global zen_mode)\" = \"0\" ]; then " +
                    "cmd notification set_dnd priority; else cmd notification set_dnd off; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_battery_saver",
            categoryZh = "显示与开关",
            categoryEn = "Display & System",
            nameZh = "切换省电模式",
            nameEn = "Toggle Battery Saver",
            command =
                "if [ \"\$(settings get global low_power)\" = \"1\" ]; then " +
                    "settings put global low_power 0; else settings put global low_power 1; fi",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_toggle_stay_awake",
            categoryZh = "显示与开关",
            categoryEn = "Display & System",
            nameZh = "切换屏幕常亮",
            nameEn = "Toggle Stay Awake",
            command =
                "if [ \"\$(settings get global stay_on_while_plugged_in)\" = \"0\" ]; then " +
                    "svc power stayon true; else svc power stayon false; fi",
            useRoot = true,
        ),
        // 媒体与按键
        ShellCommandTemplate(
            id = "tpl_media_play_pause",
            categoryZh = "媒体与按键",
            categoryEn = "Media & Keys",
            nameZh = "播放 / 暂停音乐",
            nameEn = "Play / Pause Media",
            command = "input keyevent 85",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_media_next",
            categoryZh = "媒体与按键",
            categoryEn = "Media & Keys",
            nameZh = "切下一首",
            nameEn = "Next Track",
            command = "input keyevent 87",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_media_prev",
            categoryZh = "媒体与按键",
            categoryEn = "Media & Keys",
            nameZh = "切上一首",
            nameEn = "Previous Track",
            command = "input keyevent 88",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_media_mute",
            categoryZh = "媒体与按键",
            categoryEn = "Media & Keys",
            nameZh = "切换静音",
            nameEn = "Toggle Mute",
            command = "input keyevent 164",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_power_menu",
            categoryZh = "媒体与按键",
            categoryEn = "Media & Keys",
            nameZh = "弹出电源菜单",
            nameEn = "Open Power Menu",
            command = "input keyevent --longpress 26",
            useRoot = true,
        ),
        // Root 系统维护
        ShellCommandTemplate(
            id = "tpl_restart_systemui",
            categoryZh = "Root 维护",
            categoryEn = "Root Tools",
            nameZh = "重启系统界面 (SystemUI)",
            nameEn = "Restart SystemUI",
            command = "pkill -f com.android.systemui",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_soft_reboot",
            categoryZh = "Root 维护",
            categoryEn = "Root Tools",
            nameZh = "软重启 (zygote)",
            nameEn = "Soft Reboot (zygote)",
            command = "setprop ctl.restart zygote",
            useRoot = true,
        ),
        ShellCommandTemplate(
            id = "tpl_kill_bg",
            categoryZh = "Root 维护",
            categoryEn = "Root Tools",
            nameZh = "清理后台进程",
            nameEn = "Kill Background Processes",
            command = "am kill-all",
            useRoot = true,
        ),
        // 免 Root 示例
        ShellCommandTemplate(
            id = "tpl_sh_settings",
            categoryZh = "免 Root 示例",
            categoryEn = "No-Root Examples",
            nameZh = "打开系统设置 (sh)",
            nameEn = "Open Settings (sh)",
            command = "am start -a android.settings.SETTINGS",
            useRoot = false,
        ),
        ShellCommandTemplate(
            id = "tpl_sh_device_info",
            categoryZh = "免 Root 示例",
            categoryEn = "No-Root Examples",
            nameZh = "查看机型与时间 (sh)",
            nameEn = "Device Model & Time (sh)",
            command = "echo \"\$(getprop ro.product.model) · \$(date '+%H:%M:%S')\"",
            useRoot = false,
        ),
    )

@Composable
fun ShellCommandLibrarySection(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val commands = remember(settings.shellCommands) { ShellCommandPreset.sanitizeList(settings.shellCommands) }
    var editingPreset by remember { mutableStateOf<ShellCommandPreset?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showTemplateSheet by remember { mutableStateOf(false) }
    var runningId by remember { mutableStateOf<String?>(null) }
    var lastTestSummary by remember { mutableStateOf<Pair<String, ShellExecutionResult>?>(null) }

    val rootCount = remember(commands) { commands.count { it.useRoot } }
    val subtitle =
        if (commands.isEmpty()) {
            t(
                "内置 ${BUILTIN_SHELL_TEMPLATES.size} 条常用模板，支持 sh / su 并绑定到全手势与 Pie",
                "${BUILTIN_SHELL_TEMPLATES.size} built-in templates · sh / su for all gestures & Pie",
            )
        } else {
            t(
                "已保存 ${commands.size} 条 · 其中 su $rootCount 条",
                "${commands.size} saved · $rootCount with su",
            )
        }

    ExpandableSettingsSection(
        title = t("Shell 指令库", "Shell Commands"),
        subtitle = subtitle,
        initiallyExpanded = commands.isNotEmpty(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text =
                    t(
                        "在应用后台进程执行 sh / su 指令（不阻塞系统输入线程）；开启 su 需 Root 管理器授权。导入他人备份时 su 开关默认重置为关闭。",
                        "Runs sh / su in the app background process (never blocks system input). " +
                            "Enabling su requires Root approval; imported backups reset su to OFF.",
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )

            if (lastTestSummary != null) {
                val (label, res) = lastTestSummary!!
                ShellResultBanner(
                    title = label,
                    result = res,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (commands.isNotEmpty()) {
                SettingsDivider()
                commands.forEachIndexed { index, preset ->
                    ShellCommandRow(
                        preset = preset,
                        isRunning = runningId == preset.id,
                        onEdit = {
                            haptics?.click()
                            editingPreset = preset
                        },
                        onRun = {
                            if (runningId != null) return@ShellCommandRow
                            haptics?.click()
                            runningId = preset.id
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { ShellCommandExecutor.executeBlocking(preset) }
                                lastTestSummary = preset.name to result
                                runningId = null
                            }
                        },
                        onDelete = {
                            haptics?.click()
                            val next = commands.filterNot { it.id == preset.id }
                            onSettingsChange(settings.copy(shellCommands = next))
                            if (lastTestSummary?.first == preset.name) {
                                lastTestSummary = null
                            }
                        },
                    )
                    if (index < commands.lastIndex) {
                        SettingsDivider()
                    }
                }
            }

            SettingsDivider()

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    enabled = commands.size < ShellCommandPreset.MAX_COMMANDS,
                    onClick = {
                        haptics?.click()
                        showTemplateSheet = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 46.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = t("常用模板 (${BUILTIN_SHELL_TEMPLATES.size})", "Templates (${BUILTIN_SHELL_TEMPLATES.size})"),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }

                FilledTonalButton(
                    enabled = commands.size < ShellCommandPreset.MAX_COMMANDS,
                    onClick = {
                        haptics?.click()
                        showCreateDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.heightIn(min = 46.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = t("新建指令", "New"),
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }

    if (showTemplateSheet) {
        ShellTemplatePickerSheet(
            existingCommands = commands,
            onAddTemplate = { preset ->
                if (commands.none { it.id == preset.id } && commands.size < ShellCommandPreset.MAX_COMMANDS) {
                    val next = ShellCommandPreset.sanitizeList(commands + preset)
                    onSettingsChange(settings.copy(shellCommands = next))
                }
            },
            onDismiss = { showTemplateSheet = false },
        )
    }

    if (showCreateDialog) {
        ShellCommandEditorDialog(
            initial = null,
            onDismiss = { showCreateDialog = false },
            onSave = { created ->
                val next = ShellCommandPreset.sanitizeList(commands + created)
                onSettingsChange(settings.copy(shellCommands = next))
                showCreateDialog = false
            },
        )
    }

    val activeEdit = editingPreset
    if (activeEdit != null) {
        ShellCommandEditorDialog(
            initial = activeEdit,
            onDismiss = { editingPreset = null },
            onSave = { updated ->
                val next =
                    ShellCommandPreset.sanitizeList(
                        commands.map { if (it.id == updated.id) updated else it },
                    )
                onSettingsChange(settings.copy(shellCommands = next))
                editingPreset = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShellTemplatePickerSheet(
    existingCommands: List<ShellCommandPreset>,
    onAddTemplate: (ShellCommandPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val existingIds = remember(existingCommands) { existingCommands.map { it.id }.toSet() }
    val existingBodies = remember(existingCommands) { existingCommands.map { it.command.trim() }.toSet() }

    val filtered =
        remember(query) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) {
                BUILTIN_SHELL_TEMPLATES
            } else {
                BUILTIN_SHELL_TEMPLATES.filter { tpl ->
                    tpl.nameZh.lowercase().contains(q) ||
                        tpl.nameEn.lowercase().contains(q) ||
                        tpl.categoryZh.lowercase().contains(q) ||
                        tpl.categoryEn.lowercase().contains(q) ||
                        tpl.command.lowercase().contains(q)
                }
            }
        }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = t("常用 Shell 模板", "Shell Command Templates"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = t("点选即可一键加入指令库，添加后可继续修改", "Tap any template to add; customize anytime"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(t("完成", "Done"))
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(t("搜索命令名称、分类或关键词…", "Search templates…")) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.id }) { tpl ->
                    val alreadyAdded = tpl.id in existingIds || tpl.command.trim() in existingBodies
                    val title = t(tpl.nameZh, tpl.nameEn)
                    val category = t(tpl.categoryZh, tpl.categoryEn)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color =
                            if (alreadyAdded) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = !alreadyAdded) {
                                    haptics?.confirm()
                                    val preset =
                                        ShellCommandPreset(
                                            id = tpl.id,
                                            name = title,
                                            command = tpl.command,
                                            useRoot = tpl.useRoot,
                                        ).sanitized()
                                    if (preset != null) {
                                        onAddTemplate(preset)
                                    }
                                },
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
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ) {
                                        Text(
                                            text = category,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color =
                                            if (tpl.useRoot) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHighest
                                            },
                                        contentColor =
                                            if (tpl.useRoot) {
                                                MaterialTheme.colorScheme.onErrorContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                    ) {
                                        Text(
                                            text = if (tpl.useRoot) "SU" else "sh",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = tpl.command,
                                    style =
                                        MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (alreadyAdded) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = t("已添加", "Added"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = t("添加", "Add"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShellCommandRow(
    preset: ShellCommandPreset,
    isRunning: Boolean,
    onEdit: () -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onEdit,
                )
                .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color =
                if (preset.useRoot) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
            contentColor =
                if (preset.useRoot) {
                    MaterialTheme.colorScheme.onTertiaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
            modifier = Modifier.size(38.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Surface(
                    shape = CircleShape,
                    color =
                        if (preset.useRoot) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    contentColor =
                        if (preset.useRoot) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                ) {
                    Text(
                        text = if (preset.useRoot) "SU" else "sh",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = preset.command.replace('\n', ' '),
                style =
                    MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(onClick = onRun, enabled = !isRunning) {
            if (isRunning) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = t("测试运行", "Test run"),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = t("删除指令", "Delete command"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShellCommandEditorDialog(
    initial: ShellCommandPreset?,
    onDismiss: () -> Unit,
    onSave: (ShellCommandPreset) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalAppHaptics.current
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var command by remember(initial) { mutableStateOf(initial?.command.orEmpty()) }
    var useRoot by remember(initial) { mutableStateOf(initial?.useRoot ?: false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ShellExecutionResult?>(null) }

    val canSave = command.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                    if (initial == null) {
                        t("新建 Shell 指令", "New Shell Command")
                    } else {
                        t("编辑 Shell 指令", "Edit Shell Command")
                    },
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(ShellCommandPreset.MAX_NAME_LENGTH) },
                    label = { Text(t("名称（如：开关 Wi-Fi）", "Name (e.g. Toggle Wi-Fi)")) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it.take(ShellCommandPreset.MAX_COMMAND_LENGTH) },
                    label = { Text(t("Shell 命令", "Shell Command")) },
                    placeholder = {
                        Text(
                            text = "input keyevent 26",
                            fontFamily = FontFamily.Monospace,
                        )
                    },
                    minLines = 2,
                    maxLines = 5,
                    textStyle =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .toggleable(
                                    value = useRoot,
                                    role = Role.Switch,
                                    onValueChange = { next ->
                                        haptics?.toggle(next)
                                        useRoot = next
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = t("使用 su（Root）权限", "Run with su (Root)"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text =
                                    if (useRoot) {
                                        t("将通过 su -c 执行，需授予 Root 权限", "Executes via su -c (requires Root)")
                                    } else {
                                        t("将通过普通 sh -c 执行", "Executes via standard sh -c")
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SquishSwitch(
                            checked = useRoot,
                            onCheckedChange = null,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    FilledTonalButton(
                        enabled = canSave && !testing,
                        onClick = {
                            haptics?.click()
                            val draft =
                                ShellCommandPreset(
                                    id = initial?.id ?: ShellCommandPreset.newId(),
                                    name = name,
                                    command = command,
                                    useRoot = useRoot,
                                )
                            testing = true
                            testResult = null
                            scope.launch {
                                testResult = withContext(Dispatchers.IO) { ShellCommandExecutor.executeBlocking(draft) }
                                testing = false
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = t("测试运行", "Test Run"),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }

                val activeResult = testResult
                if (activeResult != null) {
                    ShellResultBanner(
                        title = if (useRoot) "su -c" else "sh -c",
                        result = activeResult,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    val saved =
                        ShellCommandPreset(
                            id = initial?.id ?: ShellCommandPreset.newId(),
                            name = name,
                            command = command,
                            useRoot = useRoot,
                        ).sanitized()
                    if (saved != null) {
                        haptics?.confirm()
                        onSave(saved)
                    }
                },
            ) {
                Text(t("保存", "Save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t("取消", "Cancel"))
            }
        },
    )
}

@Composable
private fun ShellResultBanner(
    title: String,
    result: ShellExecutionResult,
    modifier: Modifier = Modifier,
) {
    val containerColor =
        if (result.isSuccess) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.errorContainer
        }
    val contentColor =
        if (result.isSuccess) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
    val statusLine =
        when {
            result.timedOut -> t("$title · 执行超时（15s）", "$title · Timed out (15s)")
            result.error != null -> "$title · ${result.error}"
            else -> t("$title · 退出码 ${result.exitCode}", "$title · Exit ${result.exitCode}")
        }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = statusLine,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (result.output.isNotBlank()) {
                Text(
                    text = result.output.take(260),
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
