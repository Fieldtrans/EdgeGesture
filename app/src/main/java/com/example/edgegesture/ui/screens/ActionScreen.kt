package com.example.edgegesture.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.actionLabel
import com.example.edgegesture.ui.utils.actionValuesForGesture
import com.example.edgegesture.ui.utils.edgeLabel
import com.example.edgegesture.ui.utils.gestureLabel
import com.example.edgegesture.ui.utils.t

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    var selectedEdge by remember { mutableStateOf("right") }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsSection(t("边缘", "Edge"), Icons.Rounded.AccountTree) {
            SingleChoiceSegmentedButtonRow(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                GestureConfig.edges.forEachIndexed { index, edge ->
                    val selected = selectedEdge == edge
                    SegmentedButton(
                        selected = selected,
                        onClick = {
                            if (!selected) {
                                haptics?.click()
                                selectedEdge = edge
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = GestureConfig.edges.size),
                        label = { Text(edgeLabel(edge), maxLines = 1) },
                    )
                }
            }
        }

        SettingsSection(t("动作参数", "Action Timing"), Icons.Rounded.Tune) {
            SettingSlider(
                title = t("双击等待时间", "Double-Tap Wait"),
                valueText = "${settings.doubleTapTimeoutMs}ms",
                description =
                    t(
                        "用于判断两次点击是否属于双击；普通边缘点击会优先穿透。",
                        "Used to decide whether two taps count as a double-tap; normal edge taps pass through first.",
                    ),
                value = settings.doubleTapTimeoutMs,
                range = 120..320,
                onValueChange = { onSettingsChange(settings.copy(doubleTapTimeoutMs = it)) },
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
    }
}

@Composable
private fun ActionDropdownRow(
    title: String,
    gesture: String,
    selectedAction: String,
    onActionSelected: (String) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    var expanded by remember { mutableStateOf(false) }
    val actions = remember(gesture) { actionValuesForGesture(gesture) }
    val displayAction = selectedAction.takeIf { it in actions } ?: GestureConfig.ACTION_NONE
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
        Box {
            FilledTonalButton(
                onClick = {
                    haptics?.click()
                    expanded = true
                },
            ) {
                Text(actionLabel(displayAction))
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                actions.forEach { action ->
                    val isCurrent = action == displayAction
                    DropdownMenuItem(
                        text = { Text(actionLabel(action)) },
                        trailingIcon =
                            if (isCurrent) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                            } else {
                                null
                            },
                        onClick = {
                            expanded = false
                            haptics?.click()
                            onActionSelected(action)
                        },
                    )
                }
            }
        }
    }
}
