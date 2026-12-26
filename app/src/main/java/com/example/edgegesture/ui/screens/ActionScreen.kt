package com.example.edgegesture.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DoubleArrow
import androidx.compose.material.icons.rounded.SwipeVertical
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.automation.AutomationStore
import com.example.edgegesture.automation.AutomationTask
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideActionMenu
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.GlideSelect
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingSwitch
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.actionLabel
import com.example.edgegesture.ui.utils.actionValuesForGesture
import com.example.edgegesture.ui.utils.edgeLabel
import com.example.edgegesture.ui.utils.gestureLabel
import com.example.edgegesture.ui.utils.t
import com.example.edgegesture.ui.utils.zoneLabel
import kotlinx.coroutines.delay

private const val UNDO_BANNER_TIMEOUT_MS = 4_500L
private const val FIRST_ZONE_HINT_PULSE_MS = 1_100L

internal fun copyZonePresets(
    actionByKey: Map<String, String>,
    edge: String,
    sourceZone: String,
    targetZones: Collection<String>,
): Map<String, String> {
    val next = actionByKey.toMutableMap()
    GestureConfig.gestures.forEach { gesture ->
        val baseAction = actionByKey[GestureConfig.actionKey(edge, gesture)] ?: GestureConfig.defaultAction(edge, gesture)
        val sourceValue = actionByKey[GestureConfig.zoneActionKey(edge, sourceZone, gesture)] ?: baseAction
        targetZones.forEach { targetZone ->
            if (targetZone != sourceZone) {
                next[GestureConfig.zoneActionKey(edge, targetZone, gesture)] = sourceValue
            }
        }
    }
    return next
}

internal fun copyEdgeZones(
    actionByKey: Map<String, String>,
    sourceEdge: String,
    targetEdge: String,
): Map<String, String> {
    val next = actionByKey.toMutableMap()
    GestureConfig.gestures.forEach { gesture ->
        val sourceBase =
            actionByKey[GestureConfig.actionKey(sourceEdge, gesture)]
                ?: GestureConfig.defaultAction(sourceEdge, gesture)
        next[GestureConfig.actionKey(targetEdge, gesture)] = sourceBase
        GestureConfig.zones.forEach { zone ->
            val sourceZoneValue =
                actionByKey[GestureConfig.zoneActionKey(sourceEdge, zone, gesture)] ?: sourceBase
            next[GestureConfig.zoneActionKey(targetEdge, zone, gesture)] = sourceZoneValue
        }
    }
    return next
}

internal fun findDifferentZones(
    actionByKey: Map<String, String>,
    edge: String,
    referenceZone: String,
): Set<String> {
    return GestureConfig.zones
        .asSequence()
        .filter { candidate -> candidate != referenceZone }
        .filter { candidate ->
            GestureConfig.gestures.any { gesture ->
                val baseAction =
                    actionByKey[GestureConfig.actionKey(edge, gesture)]
                        ?: GestureConfig.defaultAction(edge, gesture)
                val refAction =
                    actionByKey[GestureConfig.zoneActionKey(edge, referenceZone, gesture)] ?: baseAction
                val candidateAction =
                    actionByKey[GestureConfig.zoneActionKey(edge, candidate, gesture)] ?: baseAction
                refAction != candidateAction
            }
        }
        .toSet()
}

private data class ZoneUndoState(
    val previousActions: Map<String, String>,
    val message: String,
)

@Composable
fun ActionPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val automationTasks =
        remember(context) {
            runCatching { AutomationStore.tasks(AutomationStore.read(context)) }.getOrDefault(emptyList())
        }
    var selectedEdge by remember { mutableStateOf("right") }
    var selectedZone by remember { mutableStateOf("mid") }
    var holdingZone by remember { mutableStateOf<String?>(null) }
    var syncMenuExpanded by remember { mutableStateOf(false) }
    var syncPulseId by remember { mutableIntStateOf(0) }
    var lastSyncedZones by remember { mutableStateOf<Set<String>>(emptySet()) }
    var undoState by remember { mutableStateOf<ZoneUndoState?>(null) }
    var hintPulseActive by remember { mutableStateOf(false) }
    var hasPulsedZoneHint by remember { mutableStateOf(false) }

    LaunchedEffect(undoState) {
        if (undoState != null) {
            delay(UNDO_BANNER_TIMEOUT_MS)
            undoState = null
        }
    }

    LaunchedEffect(hintPulseActive) {
        if (hintPulseActive) {
            delay(FIRST_ZONE_HINT_PULSE_MS)
            hintPulseActive = false
        }
    }

    fun applySync(
        nextActions: Map<String, String>,
        targetZones: Set<String>,
        message: String,
    ) {
        undoState = ZoneUndoState(previousActions = settings.actionByKey, message = message)
        lastSyncedZones = targetZones
        syncPulseId += 1
        onSettingsChange(settings.copy(actionByKey = nextActions))
    }

    val diffZones =
        remember(settings.actionByKey, selectedEdge, selectedZone, settings.zoneActionsEnabled) {
            if (settings.zoneActionsEnabled) {
                findDifferentZones(settings.actionByKey, selectedEdge, selectedZone)
            } else {
                emptySet()
            }
        }

    fun keyFor(gesture: String): String {
        return if (settings.zoneActionsEnabled) {
            GestureConfig.zoneActionKey(selectedEdge, selectedZone, gesture)
        } else {
            GestureConfig.actionKey(selectedEdge, gesture)
        }
    }

    fun selectedActionFor(gesture: String): String {
        val baseKey = GestureConfig.actionKey(selectedEdge, gesture)
        val fallback = settings.actionByKey[baseKey] ?: GestureConfig.defaultAction(selectedEdge, gesture)
        return settings.actionByKey[keyFor(gesture)] ?: fallback
    }

    fun gestureSubtitle(gesture: String): String? {
        return when (gesture) {
            GestureConfig.GESTURE_SWIPE_IN ->
                if (selectedEdge == "left") {
                    t("向右内划（开启后接管左侧返回）", "Swipe right inward (replaces left back)")
                } else {
                    t("向左内划（开启后接管右侧返回）", "Swipe left inward (replaces right back)")
                }
            GestureConfig.GESTURE_LONG_PRESS ->
                t("按住边缘 ${settings.longPressTimeoutMs}ms 触发", "Hold edge for ${settings.longPressTimeoutMs}ms")
            else -> null
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingsSection(t("边缘与分段", "Edge & Zones"), Icons.Rounded.AccountTree) {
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
                        if (!hasPulsedZoneHint) {
                            hasPulsedZoneHint = true
                            hintPulseActive = true
                        }
                        onSettingsChange(settings.copy(zoneActionsEnabled = true, actionByKey = nextActions))
                    } else {
                        holdingZone = null
                        undoState = null
                        onSettingsChange(settings.copy(zoneActionsEnabled = false))
                    }
                },
            )
            AnimatedVisibility(
                visible = settings.zoneActionsEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsDivider()
                    SlidingSegmentedControl(
                        options = GestureConfig.zones.map { zone -> SegmentedOption(zone, zoneLabel(zone)) },
                        selectedValue = selectedZone,
                        onSelect = { selectedZone = it },
                        diffValues = diffZones,
                        syncedValues = lastSyncedZones,
                        syncPulseId = syncPulseId,
                        onHoldStateChange = { zone, holding ->
                            holdingZone =
                                when {
                                    holding -> zone
                                    holdingZone == zone -> null
                                    else -> holdingZone
                                }
                        },
                        onHoldConfirm = { sourceZone ->
                            val targets = GestureConfig.zones.filter { it != sourceZone }
                            val nextActions = copyZonePresets(settings.actionByKey, selectedEdge, sourceZone, targets)
                            val targetLabels = targets.joinToString(t("、", ", ")) { zoneLabel(it) }
                            selectedZone = sourceZone
                            applySync(
                                nextActions = nextActions,
                                targetZones = targets.toSet(),
                                message =
                                    t(
                                        "已将「${zoneLabel(sourceZone)}」同步到$targetLabels",
                                        "Synced ${zoneLabel(sourceZone)} to $targetLabels",
                                    ),
                            )
                        },
                        holdActionLabel = t("同步该分段预设到其余两段", "Sync this zone to the other zones"),
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                    )

                    ZoneSyncHintBar(
                        selectedEdge = selectedEdge,
                        selectedZone = selectedZone,
                        holdingZone = holdingZone,
                        undoState = undoState,
                        hintPulseActive = hintPulseActive,
                        syncMenuExpanded = syncMenuExpanded,
                        onExpandMenu = {
                            haptics?.click()
                            syncMenuExpanded = true
                        },
                        onDismissMenu = { syncMenuExpanded = false },
                        onUndo = {
                            val snapshot = undoState ?: return@ZoneSyncHintBar
                            haptics?.click()
                            undoState = null
                            onSettingsChange(settings.copy(actionByKey = snapshot.previousActions))
                        },
                        onSelectSyncOption = { option ->
                            val others = GestureConfig.zones.filter { it != selectedZone }
                            val otherEdge = if (selectedEdge == "left") "right" else "left"
                            when (option) {
                                "all" -> {
                                    val nextActions =
                                        copyZonePresets(settings.actionByKey, selectedEdge, selectedZone, others)
                                    val targetLabels = others.joinToString(t("、", ", ")) { zoneLabel(it) }
                                    applySync(
                                        nextActions = nextActions,
                                        targetZones = others.toSet(),
                                        message =
                                            t(
                                                "已将「${zoneLabel(selectedZone)}」同步到$targetLabels",
                                                "Synced ${zoneLabel(selectedZone)} to $targetLabels",
                                            ),
                                    )
                                }
                                "edge" -> {
                                    val nextActions =
                                        copyEdgeZones(settings.actionByKey, selectedEdge, otherEdge)
                                    applySync(
                                        nextActions = nextActions,
                                        targetZones = GestureConfig.zones.toSet(),
                                        message =
                                            t(
                                                "已将${edgeLabel(selectedEdge)}三段同步到${edgeLabel(otherEdge)}",
                                                "Synced ${edgeLabel(selectedEdge)} zones to ${edgeLabel(otherEdge)}",
                                            ),
                                    )
                                }
                                else -> {
                                    if (option in others) {
                                        val nextActions =
                                            copyZonePresets(
                                                settings.actionByKey,
                                                selectedEdge,
                                                selectedZone,
                                                listOf(option),
                                            )
                                        applySync(
                                            nextActions = nextActions,
                                            targetZones = setOf(option),
                                            message =
                                                t(
                                                    "已复制到「${zoneLabel(option)}」",
                                                    "Copied to ${zoneLabel(option)}",
                                                ),
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }

        val zoneSuffix =
            if (settings.zoneActionsEnabled) {
                " · ${zoneLabel(selectedZone)}"
            } else {
                ""
            }
        SettingsSection(
            title = t("${edgeLabel(selectedEdge)}$zoneSuffix · 边缘滑动", "${edgeLabel(selectedEdge)}$zoneSuffix · Edge Swipes"),
            icon = Icons.Rounded.SwipeVertical,
        ) {
            SettingSwitch(
                title = t("启用边缘滑动", "Enable Edge Swipes"),
                description =
                    t(
                        "默认关闭；开启后响应上滑、下滑与内划动作。",
                        "Off by default; enables swipe up, down, and inward actions.",
                    ),
                checked = settings.swipeGesturesEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(swipeGesturesEnabled = it)) },
            )
            AnimatedVisibility(
                visible = settings.swipeGesturesEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val swipeGestures =
                    listOf(
                        GestureConfig.GESTURE_SWIPE_UP,
                        GestureConfig.GESTURE_SWIPE_DOWN,
                        GestureConfig.GESTURE_SWIPE_IN,
                    )
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsDivider()
                    swipeGestures.forEachIndexed { index, gesture ->
                        val targetKey = keyFor(gesture)
                        ActionDropdownRow(
                            title = gestureLabel(gesture),
                            subtitle = gestureSubtitle(gesture),
                            gesture = gesture,
                            selectedAction = selectedActionFor(gesture),
                            automationTasks = automationTasks,
                            onActionSelected = { action ->
                                onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (targetKey to action)))
                            },
                        )
                        if (index < swipeGestures.lastIndex) {
                            SettingsDivider()
                        }
                    }
                }
            }
        }

        SettingsSection(
            title = t("${edgeLabel(selectedEdge)}$zoneSuffix · 边缘双击", "${edgeLabel(selectedEdge)}$zoneSuffix · Double-Tap"),
            icon = Icons.Rounded.DoubleArrow,
        ) {
            SettingSwitch(
                title = t("启用边缘双击", "Enable Edge Double-Tap"),
                description =
                    t(
                        "默认关闭以避免边缘单击干扰；开启后连续轻触两次触发。",
                        "Off by default to keep edge taps instant; enable for double-tap actions.",
                    ),
                checked = settings.doubleTapEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(doubleTapEnabled = it)) },
            )
            AnimatedVisibility(
                visible = settings.doubleTapEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val targetKey = keyFor(GestureConfig.GESTURE_DOUBLE_CLICK)
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsDivider()
                    ActionDropdownRow(
                        title = gestureLabel(GestureConfig.GESTURE_DOUBLE_CLICK),
                        gesture = GestureConfig.GESTURE_DOUBLE_CLICK,
                        selectedAction = selectedActionFor(GestureConfig.GESTURE_DOUBLE_CLICK),
                        automationTasks = automationTasks,
                        onActionSelected = { action ->
                            onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (targetKey to action)))
                        },
                    )
                }
            }
        }

        SettingsSection(
            title = t("${edgeLabel(selectedEdge)}$zoneSuffix · 边缘长按", "${edgeLabel(selectedEdge)}$zoneSuffix · Long-Press"),
            icon = Icons.Rounded.TouchApp,
        ) {
            val targetKey = keyFor(GestureConfig.GESTURE_LONG_PRESS)
            ActionDropdownRow(
                title = gestureLabel(GestureConfig.GESTURE_LONG_PRESS),
                subtitle = gestureSubtitle(GestureConfig.GESTURE_LONG_PRESS),
                gesture = GestureConfig.GESTURE_LONG_PRESS,
                selectedAction = selectedActionFor(GestureConfig.GESTURE_LONG_PRESS),
                automationTasks = automationTasks,
                onActionSelected = { action ->
                    onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (targetKey to action)))
                },
            )
        }

        ExpandableSettingsSection(
            title = t("高级判定参数", "Advanced Timing"),
            subtitle =
                t(
                    "双击等待 ${settings.doubleTapTimeoutMs}ms · 长按 ${settings.longPressTimeoutMs}ms",
                    "Double-tap ${settings.doubleTapTimeoutMs}ms · Long-press ${settings.longPressTimeoutMs}ms",
                ),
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
            SettingsDivider()
            SettingSlider(
                title = t("长按触发时间", "Long-Press Delay"),
                valueText = "${settings.longPressTimeoutMs}ms",
                description =
                    t(
                        "手指按住边缘且不明显移动多久后触发长按动作。",
                        "How long to hold still on the edge before triggering the long-press action.",
                    ),
                value = settings.longPressTimeoutMs,
                defaultValue = GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS,
                range = GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS..GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS,
                onValueChange = { onSettingsChange(settings.copy(longPressTimeoutMs = it)) },
            )
        }
    }
}

@Composable
private fun ZoneSyncHintBar(
    selectedEdge: String,
    selectedZone: String,
    holdingZone: String?,
    undoState: ZoneUndoState?,
    hintPulseActive: Boolean,
    syncMenuExpanded: Boolean,
    onExpandMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onUndo: () -> Unit,
    onSelectSyncOption: (String) -> Unit,
) {
    val barColor by animateColorAsState(
        targetValue =
            when {
                holdingZone != null || hintPulseActive ->
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                undoState != null ->
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                else ->
                    MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = tween(220),
        label = "zoneSyncBarColor",
    )
    val otherZones = GestureConfig.zones.filter { it != selectedZone }
    val otherEdge = if (selectedEdge == "left") "right" else "left"
    val modeKey =
        when {
            holdingZone != null -> "holding:$holdingZone"
            undoState != null -> "undo:${undoState.message}"
            else -> "idle"
        }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = barColor,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedContent(
                targetState = modeKey,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                modifier = Modifier.weight(1f),
                label = "zoneSyncHintContent",
            ) { state ->
                when {
                    state.startsWith("holding:") -> {
                        val source = holdingZone ?: selectedZone
                        val targets = GestureConfig.zones.filter { it != source }
                        val targetText = targets.joinToString(t("、", ", ")) { zoneLabel(it) }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text =
                                    t(
                                        "继续按住，同步「${zoneLabel(source)}」到$targetText…",
                                        "Keep holding to sync ${zoneLabel(source)} to $targetText…",
                                    ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    undoState != null -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = undoState.message,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(role = Role.Button, onClick = onUndo),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = t("撤销", "Undo"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text =
                                    t(
                                        "长按分段同步预设，圆点表示与当前段不同",
                                        "Hold a zone to sync; dot marks differences",
                                    ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Box {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onExpandMenu),
                ) {
                    Text(
                        text = t("同步", "Sync"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }

                val menuOptions =
                    buildList {
                        val otherLabels = otherZones.joinToString(t("、", ", ")) { zoneLabel(it) }
                        add(
                            GlideOption(
                                value = "all",
                                label = t("同步到其余两段（$otherLabels）", "Sync to $otherLabels"),
                                tag = t("全同步", "All"),
                            ),
                        )
                        otherZones.forEach { target ->
                            add(
                                GlideOption(
                                    value = target,
                                    label = t("仅复制到${zoneLabel(target)}", "Copy to ${zoneLabel(target)}"),
                                ),
                            )
                        }
                        add(
                            GlideOption(
                                value = "edge",
                                label =
                                    t(
                                        "将${edgeLabel(selectedEdge)}三段同步到${edgeLabel(otherEdge)}",
                                        "Sync ${edgeLabel(selectedEdge)} to ${edgeLabel(otherEdge)}",
                                    ),
                                tag = t("双侧", "Edge"),
                            ),
                        )
                    }
                GlideActionMenu(
                    expanded = syncMenuExpanded,
                    onDismissRequest = onDismissMenu,
                    options = menuOptions,
                    menuWidth = 256.dp,
                    alignEnd = true,
                    anchorOffsetDp = 34.dp,
                    onSelect = onSelectSyncOption,
                )
            }
        }
    }
}

@Composable
private fun ActionDropdownRow(
    title: String,
    subtitle: String? = null,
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
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        GlideSelect(
            options = glideOptions,
            selectedValue = displayAction,
            onSelect = onActionSelected,
            showTags = true,
            menuWidth = 248.dp,
            alignEnd = true,
            modifier = Modifier.widthIn(max = 200.dp),
        )
    }
}
