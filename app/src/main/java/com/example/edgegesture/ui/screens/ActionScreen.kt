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
import androidx.compose.ui.unit.dp
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.GlideSelect
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.utils.actionLabel
import com.example.edgegesture.ui.utils.actionValuesForGesture
import com.example.edgegesture.ui.utils.edgeLabel
import com.example.edgegesture.ui.utils.gestureLabel
import com.example.edgegesture.ui.utils.t

@Composable
fun ActionPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    var selectedEdge by remember { mutableStateOf("right") }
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
        }

        SettingsSection(t("${edgeLabel(selectedEdge)}动作", "${edgeLabel(selectedEdge)} Actions"), Icons.Rounded.TouchApp) {
            GestureConfig.gestures.forEachIndexed { index, gesture ->
                val key = GestureConfig.actionKey(selectedEdge, gesture)
                ActionDropdownRow(
                    title = gestureLabel(gesture),
                    gesture = gesture,
                    selectedAction = settings.actionByKey[key] ?: GestureConfig.defaultAction(selectedEdge, gesture),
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
    onActionSelected: (String) -> Unit,
) {
    val actions = remember(gesture) { actionValuesForGesture(gesture) }
    val displayAction = selectedAction.takeIf { it in actions } ?: GestureConfig.ACTION_NONE
    val noneTag = t("关闭", "Off")
    val pointerTag = t("指针", "Pointer")
    val switchTag = t("切换", "Switch")
    val glideOptions =
        actions.map { action ->
            val tag =
                when (action) {
                    GestureConfig.ACTION_NONE -> noneTag
                    GestureConfig.ACTION_ONE_HAND_TAP -> pointerTag
                    GestureConfig.ACTION_RECENTS -> switchTag
                    else -> null
                }
            GlideOption(
                value = action,
                label = actionLabel(action),
                tag = tag,
            )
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
            menuWidth = 220.dp,
            alignEnd = true,
        )
    }
}
