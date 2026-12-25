package com.example.edgegesture.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.automation.AutomationStore
import com.example.edgegesture.automation.AutomationTask
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.GlideSelect
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingSwitch
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.utils.actionLabel
import com.example.edgegesture.ui.utils.actionValuesForGesture
import com.example.edgegesture.ui.utils.edgeLabel
import com.example.edgegesture.ui.utils.gestureLabel
import com.example.edgegesture.ui.utils.t
import com.example.edgegesture.ui.utils.zoneLabel

@Composable
fun ActionPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val context = LocalContext.current
    val automationTasks =
        remember(context) {
            runCatching { AutomationStore.tasks(AutomationStore.read(context)) }.getOrDefault(emptyList())
        }
    var selectedEdge by remember { mutableStateOf("right") }
    var selectedZone by remember { mutableStateOf("mid") }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsSection(t("边缘", "Edge"), Icons.Rounded.AccountTree) {
            SlidingSegmentedControl(
                options = GestureConfig.edges.map { edge -> SegmentedOption(edge, edgeLabel(edge)) },
                selectedValue = selectedEdge,
                onSelect = { selectedEdge = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
            SettingsDivider()
            SettingSwitch(
                title = t("按上/中/下三段独立动作", "Split Edge into Top / Mid / Bottom"),
                description =
                    t(
                        "开启后，将当前有效触发范围等分为上、中、下三段并可分别设置动作。",
                        "Splits the active trigger range into three equal zones with independent actions.",
                    ),
                checked = settings.zoneActionsEnabled,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        val nextActions = settings.actionByKey.toMutableMap()
                        GestureConfig.edges.forEach { edge ->
                            GestureConfig.gestures.forEach { gesture ->
                                val baseKey = GestureConfig.actionKey(edge, gesture)
                                val baseAction = nextActions[baseKey] ?: GestureConfig.defaultAction(edge, gesture)
                                GestureConfig.zones.forEach { zone ->
                                    val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                                    if (nextActions[zoneKey].isNullOrBlank()) {
                                        nextActions[zoneKey] = baseAction
                                    }
                                }
                            }
                        }
                        onSettingsChange(settings.copy(zoneActionsEnabled = true, actionByKey = nextActions))
                    } else {
                        onSettingsChange(settings.copy(zoneActionsEnabled = false))
                    }
                },
            )
            if (settings.zoneActionsEnabled) {
                SettingsDivider()
                SlidingSegmentedControl(
                    options = GestureConfig.zones.map { zone -> SegmentedOption(zone, zoneLabel(zone)) },
                    selectedValue = selectedZone,
                    onSelect = { selectedZone = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        val sectionTitle =
            if (settings.zoneActionsEnabled) {
                t(
                    "${edgeLabel(selectedEdge)} · ${zoneLabel(selectedZone)}动作",
                    "${edgeLabel(selectedEdge)} · ${zoneLabel(selectedZone)} Actions",
                )
            } else {
                t("${edgeLabel(selectedEdge)}动作", "${edgeLabel(selectedEdge)} Actions")
            }
        SettingsSection(sectionTitle, Icons.Rounded.TouchApp) {
            GestureConfig.gestures.forEachIndexed { index, gesture ->
                val baseKey = GestureConfig.actionKey(selectedEdge, gesture)
                val key =
                    if (settings.zoneActionsEnabled) {
                        GestureConfig.zoneActionKey(selectedEdge, selectedZone, gesture)
                    } else {
                        baseKey
                    }
                val fallbackAction = settings.actionByKey[baseKey] ?: GestureConfig.defaultAction(selectedEdge, gesture)
                ActionDropdownRow(
                    title = gestureLabel(gesture),
                    gesture = gesture,
                    selectedAction = settings.actionByKey[key] ?: fallbackAction,
                    automationTasks = automationTasks,
                    onActionSelected = { action ->
                        onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (key to action)))
                    },
                )
                if (index < GestureConfig.gestures.lastIndex) {
                    SettingsDivider()
                }
            }
        }

        ExpandableSettingsSection(
            title = t("高级判定参数", "Advanced Timing"),
            subtitle = t("双击等待 ${settings.doubleTapTimeoutMs}ms", "Double-tap wait ${settings.doubleTapTimeoutMs}ms"),
        ) {
            SettingSlider(
                title = t("双击等待时间", "Double-Tap Wait"),
                valueText = "${settings.doubleTapTimeoutMs}ms",
                description =
                    t(
                        "用于判断两次点击是否属于双击；普通边缘点击会优先穿透。",
                        "Used to decide whether two taps count as a double-tap; normal edge taps pass through first.",
                    ),
                value = settings.doubleTapTimeoutMs,
                defaultValue = GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS,
                range = 120..320,
                onValueChange = { onSettingsChange(settings.copy(doubleTapTimeoutMs = it)) },
            )
        }
    }
}

@Composable
private fun ActionDropdownRow(
    title: String,
    gesture: String,
    selectedAction: String,
    automationTasks: List<AutomationTask>,
    onActionSelected: (String) -> Unit,
) {
    val actions = remember(gesture) { actionValuesForGesture(gesture) }
    val noneTag = t("关闭", "Off")
    val pointerTag = t("指针", "Pointer")
    val navTag = t("导航", "Nav")
    val systemTag = t("系统", "System")
    val autoTag = t("自动化", "Auto")
    val baseOptions =
        actions.map { action ->
            val tag =
                when (action) {
                    GestureConfig.ACTION_NONE -> noneTag
                    GestureConfig.ACTION_ONE_HAND_TAP -> pointerTag
                    GestureConfig.ACTION_BACK,
                    GestureConfig.ACTION_HOME,
                    GestureConfig.ACTION_RECENTS,
                    GestureConfig.ACTION_LAST_APP,
                    -> navTag
                    GestureConfig.ACTION_NOTIFICATIONS,
                    GestureConfig.ACTION_QUICK_SETTINGS,
                    GestureConfig.ACTION_SCREENSHOT,
                    GestureConfig.ACTION_LOCK_SCREEN,
                    GestureConfig.ACTION_SPLIT_SCREEN,
                    -> systemTag
                    GestureConfig.ACTION_OPEN_AUTOMATION -> autoTag
                    else -> null
                }
            GlideOption(
                value = action,
                label = actionLabel(action),
                tag = tag,
            )
        }
    val taskOptions =
        automationTasks.map { task ->
            GlideOption(
                value = "${GestureConfig.ACTION_AUTOMATION_PREFIX}${task.id}",
                label = t("运行：${task.name}", "Run: ${task.name}"),
                tag = autoTag,
            )
        }
    val allOptions = baseOptions + taskOptions
    val hasSelectedOption = allOptions.any { it.value == selectedAction }
    val isDeletedAutomation = !hasSelectedOption && GestureConfig.isAutomationTaskAction(selectedAction)
    val glideOptions =
        if (isDeletedAutomation) {
            allOptions +
                GlideOption(
                    value = selectedAction,
                    label = t("自动化任务（已删除）", "Automation (Deleted)"),
                    tag = autoTag,
                )
        } else {
            allOptions
        }
    val displayAction =
        if (hasSelectedOption || isDeletedAutomation) {
            selectedAction
        } else {
            GestureConfig.ACTION_NONE
        }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        GlideSelect(
            options = glideOptions,
            selectedValue = displayAction,
            onSelect = onActionSelected,
            showTags = true,
            menuWidth = 248.dp,
            alignEnd = true,
        )
    }
}
