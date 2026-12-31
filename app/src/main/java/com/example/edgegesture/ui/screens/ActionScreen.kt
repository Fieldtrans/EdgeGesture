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
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.unit.dp
import com.example.edgegesture.EdgeGestureDetector
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.ShellCommandPreset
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
import com.example.edgegesture.ui.components.isLargeFontLayout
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
    GestureConfig.gesturesForEdge(edge).forEach { gesture ->
        val baseAction = actionByKey[GestureConfig.actionKey(edge, gesture)] ?: GestureConfig.defaultAction(edge, gesture)
        val sourceValue =
            actionByKey[GestureConfig.zoneActionKey(edge, sourceZone, gesture)]
                ?: if (edge == GestureConfig.EDGE_BOTTOM) {
                    GestureConfig.defaultZoneAction(edge, sourceZone, gesture)
                } else {
                    baseAction
                }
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
    val edgeZones = GestureConfig.zonesForEdge(edge)
    val edgeGestures = GestureConfig.gesturesForEdge(edge)
    return edgeZones
        .asSequence()
        .filter { candidate -> candidate != referenceZone }
        .filter { candidate ->
            edgeGestures.any { gesture ->
                val baseAction =
                    actionByKey[GestureConfig.actionKey(edge, gesture)]
                        ?: GestureConfig.defaultAction(edge, gesture)
                val refFallback =
                    if (edge == GestureConfig.EDGE_BOTTOM) {
                        GestureConfig.defaultZoneAction(edge, referenceZone, gesture)
                    } else {
                        baseAction
                    }
                val candidateFallback =
                    if (edge == GestureConfig.EDGE_BOTTOM) {
                        GestureConfig.defaultZoneAction(edge, candidate, gesture)
                    } else {
                        baseAction
                    }
                val refAction = actionByKey[GestureConfig.zoneActionKey(edge, referenceZone, gesture)] ?: refFallback
                val candidateAction =
                    actionByKey[GestureConfig.zoneActionKey(edge, candidate, gesture)] ?: candidateFallback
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
    onPreviewFocusChange: (TriggerPreviewFocus) -> Unit = {},
    onOpenPieMenu: () -> Unit = {},
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val automationTasks =
        remember(context) {
            runCatching { AutomationStore.tasks(AutomationStore.read(context)) }.getOrDefault(emptyList())
        }
    var selectedEdge by remember { mutableStateOf(GestureConfig.EDGE_RIGHT) }
    var selectedSideZone by remember { mutableStateOf("mid") }
    var selectedBottomZone by remember { mutableStateOf("left") }
    var holdingZone by remember { mutableStateOf<String?>(null) }
    var syncMenuExpanded by remember { mutableStateOf(false) }
    var syncPulseId by remember { mutableIntStateOf(0) }
    var lastSyncedZones by remember { mutableStateOf<Set<String>>(emptySet()) }
    var undoState by remember { mutableStateOf<ZoneUndoState?>(null) }
    var hintPulseActive by remember { mutableStateOf(false) }
    var hasPulsedZoneHint by remember { mutableStateOf(false) }
    val isBottomEdge = selectedEdge == GestureConfig.EDGE_BOTTOM
    val selectedZone = if (isBottomEdge) selectedBottomZone else selectedSideZone
    val edgeZones = GestureConfig.zonesForEdge(selectedEdge)
    val updateSelectedZone: (String) -> Unit = { zone ->
        if (isBottomEdge) selectedBottomZone = zone else selectedSideZone = zone
    }

    LaunchedEffect(selectedEdge, selectedZone, settings.zoneActionsEnabled, settings.bottomEdgeEnabled) {
        onPreviewFocusChange(
            TriggerPreviewFocus(
                edge = selectedEdge,
                zone = if (isBottomEdge || settings.zoneActionsEnabled) selectedZone else null,
            ),
        )
    }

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
        remember(
            settings.actionByKey,
            selectedEdge,
            selectedZone,
            settings.zoneActionsEnabled,
            settings.bottomEdgeEnabled,
        ) {
            if (isBottomEdge) {
                if (settings.bottomEdgeEnabled) {
                    findDifferentZones(settings.actionByKey, selectedEdge, selectedZone)
                } else {
                    emptySet()
                }
            } else if (settings.zoneActionsEnabled) {
                findDifferentZones(settings.actionByKey, selectedEdge, selectedZone)
            } else {
                emptySet()
            }
        }

    fun keyFor(gesture: String): String {
        return if (isBottomEdge || settings.zoneActionsEnabled) {
            GestureConfig.zoneActionKey(selectedEdge, selectedZone, gesture)
        } else {
            GestureConfig.actionKey(selectedEdge, gesture)
        }
    }

    fun selectedActionFor(gesture: String): String {
        if (isBottomEdge) {
            val fallback = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, selectedZone, gesture)
            return settings.actionByKey[keyFor(gesture)] ?: fallback
        }
        val baseKey = GestureConfig.actionKey(selectedEdge, gesture)
        val fallback = settings.actionByKey[baseKey] ?: GestureConfig.defaultAction(selectedEdge, gesture)
        return settings.actionByKey[keyFor(gesture)] ?: fallback
    }

    fun gestureSubtitle(gesture: String): String? {
        return when (gesture) {
            GestureConfig.GESTURE_SWIPE_UP ->
                if (isBottomEdge) {
                    t(
                        "从底部向上滑动（推荐在「下左」配置单手指针）",
                        "Swipe up from the bottom edge (pointer works well on Bottom Left)",
                    )
                } else {
                    null
                }
            GestureConfig.GESTURE_SWIPE_IN ->
                if (selectedEdge == "left") {
                    t(
                        "向右内滑（LSPosed 全高度接管返回；无障碍受系统 200dp 限制，建议用上/下滑）",
                        "Swipe right inward (full takeover in LSPosed; A11y capped at 200dp by Android, prefer up/down)",
                    )
                } else {
                    t(
                        "向左内滑（LSPosed 全高度接管返回；无障碍受系统 200dp 限制，建议用上/下滑）",
                        "Swipe left inward (full takeover in LSPosed; A11y capped at 200dp by Android, prefer up/down)",
                    )
                }
            GestureConfig.GESTURE_LONG_PRESS ->
                t("按住边缘 ${settings.longPressTimeoutMs}ms 触发", "Hold edge for ${settings.longPressTimeoutMs}ms")
            else -> null
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SettingsSection(t("边缘与分段", "Edge & Zones"), Icons.Rounded.AccountTree) {
            SlidingSegmentedControl(
                options = GestureConfig.allEdges.map { edge -> SegmentedOption(edge, edgeLabel(edge)) },
                selectedValue = selectedEdge,
                onSelect = {
                    selectedEdge = it
                    holdingZone = null
                    undoState = null
                    lastSyncedZones = emptySet()
                },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            )
            SettingsDivider()
            if (isBottomEdge) {
                SettingSwitch(
                    title = t("启用底部边缘三段", "Enable Bottom Edge (3 Zones)"),
                    description =
                        t(
                            "默认关闭。分为下左 / 下中 / 下右三段，默认仅「下左上滑」呼出单手指针。" +
                                "Android 10+ 全面屏底部手势由系统优先接管，无障碍模式在全面屏下易与系统上滑冲突，建议配合 LSPosed 或三键导航使用。",
                            "Off by default. Splits into Bottom Left / Center / Right with Bottom Left Swipe Up mapped " +
                                "to the one-hand pointer. Android 10+ prioritizes system bottom gestures over Accessibility " +
                                "overlays; LSPosed or 3-button nav is recommended.",
                        ),
                    checked = settings.bottomEdgeEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            if (!hasPulsedZoneHint) {
                                hasPulsedZoneHint = true
                                hintPulseActive = true
                            }
                        } else {
                            holdingZone = null
                            undoState = null
                        }
                        onSettingsChange(settings.withBottomEdgeEnabled(enabled))
                    },
                )
            } else {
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
                            if (!hasPulsedZoneHint) {
                                hasPulsedZoneHint = true
                                hintPulseActive = true
                            }
                        } else {
                            holdingZone = null
                            undoState = null
                        }
                        onSettingsChange(settings.withZoneActionsEnabled(enabled))
                    },
                )
            }
            AnimatedVisibility(
                visible = if (isBottomEdge) settings.bottomEdgeEnabled else settings.zoneActionsEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsDivider()
                    SlidingSegmentedControl(
                        options = edgeZones.map { zone -> SegmentedOption(zone, zoneLabel(selectedEdge, zone)) },
                        selectedValue = selectedZone,
                        onSelect = updateSelectedZone,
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
                            val targets = edgeZones.filter { it != sourceZone }
                            val nextActions = copyZonePresets(settings.actionByKey, selectedEdge, sourceZone, targets)
                            val targetLabels = targets.joinToString(t("、", ", ")) { zoneLabel(selectedEdge, it) }
                            updateSelectedZone(sourceZone)
                            applySync(
                                nextActions = nextActions,
                                targetZones = targets.toSet(),
                                message =
                                    t(
                                        "已将「${zoneLabel(selectedEdge, sourceZone)}」同步到$targetLabels",
                                        "Synced ${zoneLabel(selectedEdge, sourceZone)} to $targetLabels",
                                    ),
                            )
                        },
                        holdActionLabel = t("同步该分段预设到其余两段", "Sync this zone to the other zones"),
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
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
                            val others = edgeZones.filter { it != selectedZone }
                            val otherEdge = if (selectedEdge == "left") "right" else "left"
                            when (option) {
                                "all" -> {
                                    val nextActions =
                                        copyZonePresets(settings.actionByKey, selectedEdge, selectedZone, others)
                                    val targetLabels = others.joinToString(t("、", ", ")) { zoneLabel(selectedEdge, it) }
                                    applySync(
                                        nextActions = nextActions,
                                        targetZones = others.toSet(),
                                        message =
                                            t(
                                                "已将「${zoneLabel(selectedEdge, selectedZone)}」同步到$targetLabels",
                                                "Synced ${zoneLabel(selectedEdge, selectedZone)} to $targetLabels",
                                            ),
                                    )
                                }
                                "edge" -> {
                                    if (!isBottomEdge) {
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
                                                    "已复制到「${zoneLabel(selectedEdge, option)}」",
                                                    "Copied to ${zoneLabel(selectedEdge, option)}",
                                                ),
                                        )
                                    }
                                }
                            }
                        },
                    )

                    AnimatedVisibility(
                        visible = isBottomEdge && selectedBottomZone == "mid",
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    modifier =
                                        Modifier
                                            .padding(top = 1.dp)
                                            .size(16.dp),
                                )
                                Text(
                                    text =
                                        t(
                                            "「下中」与全面屏系统小白条重叠，建议保持「无动作」以免影响回桌面和最近任务。",
                                            "Bottom Center overlaps the system gesture bar. Keep it set to No Action " +
                                                "to avoid interfering with Home and Recents.",
                                        ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isBottomEdge) {
            AnimatedVisibility(
                visible = settings.bottomEdgeEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val activeZoneLabel = zoneLabel(selectedEdge, selectedBottomZone)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    SettingsSection(
                        title = t("$activeZoneLabel · 上滑", "$activeZoneLabel · Swipe Up"),
                        icon = Icons.Rounded.SwipeVertical,
                    ) {
                        val swipeUpKey = keyFor(GestureConfig.GESTURE_SWIPE_UP)
                        ActionDropdownRow(
                            title = gestureLabel(GestureConfig.GESTURE_SWIPE_UP),
                            subtitle = gestureSubtitle(GestureConfig.GESTURE_SWIPE_UP),
                            gesture = GestureConfig.GESTURE_SWIPE_UP,
                            selectedAction = selectedActionFor(GestureConfig.GESTURE_SWIPE_UP),
                            automationTasks = automationTasks,
                            shellCommands = settings.shellCommands,
                            onActionSelected = { action ->
                                onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (swipeUpKey to action)))
                            },
                        )
                        SettingsDivider()
                        SettingSwitch(
                            title = t("模拟底部上滑手势动画（LSPosed）", "Live Bottom-Swipe Animation (LSPosed)"),
                            description =
                                t(
                                    "触发「主屏幕」或「最近任务」时实时映射为底部上滑，获得系统原生跟手动画；" +
                                        "三键导航、横屏或无障碍模式自动回退。",
                                    "Live-remaps Home or Recents swipes into a bottom swipe-up for native follow-finger " +
                                        "animations; auto-falls back on 3-button nav, landscape, or Accessibility.",
                                ),
                            checked = settings.liveRecentsSwipe,
                            onCheckedChange = { onSettingsChange(settings.copy(liveRecentsSwipe = it)) },
                        )
                    }

                    SettingsSection(
                        title = t("$activeZoneLabel · 双击", "$activeZoneLabel · Double-Tap"),
                        icon = Icons.Rounded.DoubleArrow,
                    ) {
                        val doubleKey = keyFor(GestureConfig.GESTURE_DOUBLE_CLICK)
                        ActionDropdownRow(
                            title = gestureLabel(GestureConfig.GESTURE_DOUBLE_CLICK),
                            gesture = GestureConfig.GESTURE_DOUBLE_CLICK,
                            selectedAction = selectedActionFor(GestureConfig.GESTURE_DOUBLE_CLICK),
                            automationTasks = automationTasks,
                            shellCommands = settings.shellCommands,
                            onActionSelected = { action ->
                                onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (doubleKey to action)))
                            },
                        )
                    }

                    SettingsSection(
                        title = t("$activeZoneLabel · 长按", "$activeZoneLabel · Long-Press"),
                        icon = Icons.Rounded.TouchApp,
                    ) {
                        val longKey = keyFor(GestureConfig.GESTURE_LONG_PRESS)
                        ActionDropdownRow(
                            title = gestureLabel(GestureConfig.GESTURE_LONG_PRESS),
                            subtitle = gestureSubtitle(GestureConfig.GESTURE_LONG_PRESS),
                            gesture = GestureConfig.GESTURE_LONG_PRESS,
                            selectedAction = selectedActionFor(GestureConfig.GESTURE_LONG_PRESS),
                            automationTasks = automationTasks,
                            shellCommands = settings.shellCommands,
                            onActionSelected = { action ->
                                onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (longKey to action)))
                            },
                        )
                    }
                }
            }
        } else {
            val zoneSuffix =
                if (settings.zoneActionsEnabled) {
                    " · ${zoneLabel(selectedEdge, selectedZone)}"
                } else {
                    ""
                }
            SettingsSection(
                title = t("${edgeLabel(selectedEdge)}$zoneSuffix · 边缘滑动", "${edgeLabel(selectedEdge)}$zoneSuffix · Edge Swipes"),
                icon = Icons.Rounded.SwipeVertical,
            ) {
                val edgeSwipeEnabled = settings.isSwipeEnabledForEdge(selectedEdge)
                SettingSwitch(
                    title = t("启用${edgeLabel(selectedEdge)}滑动", "Enable ${edgeLabel(selectedEdge)} Swipes"),
                    description =
                        t(
                            "仅控制${edgeLabel(selectedEdge)}的上滑、下滑与内滑，左右独立开关。",
                            "Controls swipe up, down, and inward for this edge independently.",
                        ),
                    checked = edgeSwipeEnabled,
                    onCheckedChange = { onSettingsChange(settings.withEdgeSwipeEnabled(selectedEdge, it)) },
                )
                AnimatedVisibility(
                    visible = edgeSwipeEnabled,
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
                                shellCommands = settings.shellCommands,
                                onActionSelected = { action ->
                                    onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (targetKey to action)))
                                },
                            )
                            if (index < swipeGestures.lastIndex) {
                                SettingsDivider()
                            }
                        }
                        SettingsDivider()
                        SettingSwitch(
                            title = t("模拟底部上滑手势动画（LSPosed）", "Live Bottom-Swipe Animation (LSPosed)"),
                            description =
                                t(
                                    "侧边滑动触发「主屏幕」或「最近任务」时实时映射为底部上滑，获得系统原生回桌面/进后台跟手动画；" +
                                        "三键导航、横屏或无障碍模式自动回退。",
                                    "Live-remaps side swipes for Home or Recents into a bottom swipe-up for native follow-finger " +
                                        "animations; auto-falls back on 3-button nav, landscape, or Accessibility.",
                                ),
                            checked = settings.liveRecentsSwipe,
                            onCheckedChange = { onSettingsChange(settings.copy(liveRecentsSwipe = it)) },
                        )
                    }
                }
            }

            SettingsSection(
                title = t("${edgeLabel(selectedEdge)}$zoneSuffix · 边缘双击", "${edgeLabel(selectedEdge)}$zoneSuffix · Double-Tap"),
                icon = Icons.Rounded.DoubleArrow,
            ) {
                val edgeDoubleTapEnabled = settings.isDoubleTapEnabledForEdge(selectedEdge)
                SettingSwitch(
                    title = t("启用${edgeLabel(selectedEdge)}双击", "Enable ${edgeLabel(selectedEdge)} Double-Tap"),
                    description =
                        t(
                            "仅控制${edgeLabel(selectedEdge)}的边缘双击，默认关闭以避免单击干扰。",
                            "Controls double-tap for this edge independently; off by default.",
                        ),
                    checked = edgeDoubleTapEnabled,
                    onCheckedChange = { onSettingsChange(settings.withEdgeDoubleTapEnabled(selectedEdge, it)) },
                )
                AnimatedVisibility(
                    visible = edgeDoubleTapEnabled,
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
                            shellCommands = settings.shellCommands,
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
                    shellCommands = settings.shellCommands,
                    onActionSelected = { action ->
                        onSettingsChange(settings.copy(actionByKey = settings.actionByKey + (targetKey to action)))
                    },
                )
            }
        }

        SubGestureEditorSection(
            settings = settings,
            onSettingsChange = onSettingsChange,
            automationTasks = automationTasks,
        )

        ShellCommandLibrarySection(
            settings = settings,
            onSettingsChange = onSettingsChange,
        )

        PieMenuBannerCard(
            pieConfig = settings.pieMenuConfig,
            onClick = onOpenPieMenu,
        )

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
                range = EdgeGestureDetector.MIN_DOUBLE_TAP_TIMEOUT_MS..EdgeGestureDetector.MAX_DOUBLE_TAP_TIMEOUT_MS,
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
    val otherZones = GestureConfig.zonesForEdge(selectedEdge).filter { it != selectedZone }
    val otherEdge = if (selectedEdge == "left") "right" else "left"
    val isBottomEdge = selectedEdge == GestureConfig.EDGE_BOTTOM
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
                .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                        val targets = GestureConfig.zonesForEdge(selectedEdge).filter { it != source }
                        val targetText = targets.joinToString(t("、", ", ")) { zoneLabel(selectedEdge, it) }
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
                                        "继续按住，同步「${zoneLabel(selectedEdge, source)}」到$targetText…",
                                        "Keep holding to sync ${zoneLabel(selectedEdge, source)} to $targetText…",
                                    ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                        val otherLabels = otherZones.joinToString(t("、", ", ")) { zoneLabel(selectedEdge, it) }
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
                                    label =
                                        t(
                                            "仅复制到${zoneLabel(selectedEdge, target)}",
                                            "Copy to ${zoneLabel(selectedEdge, target)}",
                                        ),
                                ),
                            )
                        }
                        if (!isBottomEdge) {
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
    shellCommands: List<ShellCommandPreset>,
    onActionSelected: (String) -> Unit,
) {
    val actions = remember(gesture) { actionValuesForGesture(gesture) }
    val noneTag = t("关闭", "Off")
    val pointerTag = t("指针", "Pointer")
    val pieTag = t("扇形", "Pie")
    val subGestureTag = t("子手势", "Sub")
    val navTag = t("导航", "Nav")
    val systemTag = t("系统", "System")
    val autoTag = t("自动化", "Auto")
    val shellTag = "Shell"
    val suTag = "SU"
    val baseOptions =
        actions.map { action ->
            val tag =
                when (action) {
                    GestureConfig.ACTION_NONE -> noneTag
                    GestureConfig.ACTION_ONE_HAND_TAP -> pointerTag
                    GestureConfig.ACTION_PIE_MENU -> pieTag
                    GestureConfig.ACTION_SUB_GESTURE -> subGestureTag
                    GestureConfig.ACTION_BACK,
                    GestureConfig.ACTION_HOME,
                    GestureConfig.ACTION_RECENTS,
                    GestureConfig.ACTION_LAST_APP,
                    GestureConfig.ACTION_SCROLL_TO_TOP,
                    GestureConfig.ACTION_SCROLL_TO_BOTTOM,
                    -> navTag
                    GestureConfig.ACTION_NOTIFICATIONS,
                    GestureConfig.ACTION_QUICK_SETTINGS,
                    GestureConfig.ACTION_SCREENSHOT,
                    GestureConfig.ACTION_LOCK_SCREEN,
                    GestureConfig.ACTION_SPLIT_SCREEN,
                    GestureConfig.ACTION_FREEFORM,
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
    val shellOptions =
        shellCommands.map { cmd ->
            GlideOption(
                value = GestureConfig.shellCommandAction(cmd.id),
                label = t("Shell：${cmd.name}", "Shell: ${cmd.name}"),
                tag = if (cmd.useRoot) suTag else shellTag,
            )
        }
    val allOptions = baseOptions + taskOptions + shellOptions
    val hasSelectedOption = allOptions.any { it.value == selectedAction }
    val isDeletedAutomation = !hasSelectedOption && GestureConfig.isAutomationTaskAction(selectedAction)
    val isDeletedShell = !hasSelectedOption && GestureConfig.isShellCommandAction(selectedAction)
    val glideOptions =
        when {
            isDeletedAutomation ->
                allOptions +
                    GlideOption(
                        value = selectedAction,
                        label = t("自动化任务（已删除）", "Automation (Deleted)"),
                        tag = autoTag,
                    )
            isDeletedShell ->
                allOptions +
                    GlideOption(
                        value = selectedAction,
                        label = t("Shell 指令（已删除）", "Shell (Deleted)"),
                        tag = shellTag,
                    )
            else -> allOptions
        }
    val displayAction =
        if (hasSelectedOption || isDeletedAutomation || isDeletedShell) {
            selectedAction
        } else {
            GestureConfig.ACTION_NONE
        }
    val largeFont = isLargeFontLayout()
    if (largeFont) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                menuWidth = 264.dp,
                alignEnd = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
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
                modifier = Modifier.widthIn(max = 206.dp),
            )
        }
    }
}
