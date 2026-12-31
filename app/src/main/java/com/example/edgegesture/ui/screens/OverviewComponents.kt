package com.example.edgegesture.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.ScreenLockLandscape
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.IconCueStyle
import com.example.edgegesture.ui.components.SquishSwitch
import com.example.edgegesture.ui.components.dampedIconCue
import com.example.edgegesture.ui.components.isLargeFontLayout
import com.example.edgegesture.ui.components.physicalPressSurface
import com.example.edgegesture.ui.components.rememberPhysicalPressState
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.drawArrow
import com.example.edgegesture.ui.utils.t

/**
 * Material 3 Expressive Bento hero card with live gesture phone silhouette preview.
 */
@Composable
fun HeroGestureCard(
    settings: SettingsState,
    hookStatus: HookStatus,
    onSettingsChange: (SettingsState) -> Unit,
    onOpenActions: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val isActiveAndEnabled = settings.enabled && hookStatus.active
    val isPausedReady = !settings.enabled && hookStatus.lsposedLoaded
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
    val hasAnyGestureEnabled =
        settings.swipeGesturesEnabled || settings.doubleTapEnabled || hasLongPressAction || hasBottomAction
    val needsGestureEnableCta =
        isActiveAndEnabled &&
            !settings.swipeGesturesEnabled &&
            !settings.doubleTapEnabled &&
            !hasBottomAction
    val containerColor by animateColorAsState(
        targetValue =
            when {
                isActiveAndEnabled && !hasAnyGestureEnabled -> MaterialTheme.colorScheme.secondaryContainer
                isActiveAndEnabled -> MaterialTheme.colorScheme.primaryContainer
                isPausedReady -> MaterialTheme.colorScheme.surfaceContainerHigh
                !hookStatus.active -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = tween(250),
        label = "heroContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue =
            when {
                isActiveAndEnabled && !hasAnyGestureEnabled -> MaterialTheme.colorScheme.onSecondaryContainer
                isActiveAndEnabled -> MaterialTheme.colorScheme.onPrimaryContainer
                isPausedReady -> MaterialTheme.colorScheme.onSurface
                !hookStatus.active -> MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.onSurface
            },
        animationSpec = tween(250),
        label = "heroContentColor",
    )
    val dotColor =
        when {
            isActiveAndEnabled && !hasAnyGestureEnabled -> MaterialTheme.colorScheme.secondary
            isActiveAndEnabled -> MaterialTheme.colorScheme.primary
            isPausedReady -> MaterialTheme.colorScheme.outline
            !hookStatus.active -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.outline
        }
    val statusBadgeText =
        when {
            hookStatus.enhancedActive -> t("LSPosed 已激活", "LSPosed Active")
            hookStatus.accessibilityActive -> t("无障碍运行中", "Accessibility Active")
            hookStatus.lsposedLoaded && !settings.enabled -> t("LSPosed 已就绪", "LSPosed Ready")
            hookStatus.lsposedLoaded -> t("LSPosed 待生效", "LSPosed Pending")
            else -> t("未激活引擎", "Engine Inactive")
        }
    val modeLabel =
        if (settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
            t("摇杆光标", "Tracker")
        } else {
            t("直线箭头", "Line Arrow")
        }
    val stateSubtitle =
        when {
            !hookStatus.active -> hookStatus.text
            settings.enabled && !hasAnyGestureEnabled ->
                t("已开启 · 请到「手势动作」开启滑动或双击", "On · Enable Swipe or Double-Tap in Actions")
            settings.enabled && !settings.swipeGesturesEnabled && !settings.doubleTapEnabled && hasLongPressAction ->
                t("仅长按生效 · 滑动与双击未开启", "Hold only · Swipe & Double-Tap off")
            settings.enabled -> t("已开启 · $modeLabel", "On · $modeLabel")
            else -> t("已暂停 · 轻点开关恢复", "Paused · Tap switch to resume")
        }

    val heroShape = RoundedCornerShape(28.dp)
    val heroInteractionSource = remember { MutableInteractionSource() }
    val heroPressState = rememberPhysicalPressState()

    Card(
        shape = heroShape,
        colors =
            CardDefaults.cardColors(
                containerColor = containerColor,
                contentColor = contentColor,
            ),
        modifier =
            modifier
                .fillMaxWidth()
                .physicalPressSurface(
                    state = heroPressState,
                    shape = heroShape,
                    discColor = contentColor,
                    maxTiltDegrees = 5.0f,
                    pressedScale = 0.96f,
                    onPressDown = { haptics?.press() },
                )
                .animateContentSize(animationSpec = spring(dampingRatio = 0.85f)),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = settings.enabled,
                        interactionSource = heroInteractionSource,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = { next ->
                            haptics?.toggle(next)
                            onSettingsChange(settings.copy(enabled = next))
                        },
                    )
                    .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.58f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(8.dp)
                                    .background(dotColor, CircleShape),
                        )
                        Text(
                            text = statusBadgeText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = t("边缘手势", "Edge Gestures"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stateSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.80f),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SquishSwitch(
                        checked = settings.enabled,
                        onCheckedChange = null,
                    )
                    if (needsGestureEnableCta) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier =
                                Modifier.clickable(role = Role.Button) {
                                    haptics?.click()
                                    onOpenActions()
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = t("去开启滑动/双击", "Enable Swipe / 2×Tap"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ArrowOutward,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            MiniPhoneGesturePreview(
                settings = settings,
                active = isActiveAndEnabled,
                swipeActive = isActiveAndEnabled && settings.swipeGesturesEnabled,
            )
        }
    }
}

@Composable
private fun MiniPhoneGesturePreview(
    settings: SettingsState,
    active: Boolean,
    swipeActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val screenColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    val frameColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (active) 0.28f else 0.16f)
    val accentColor =
        if (swipeActive) {
            settings.pointerColor
        } else {
            MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
        }

    val phonePath = remember { Path() }

    Canvas(
        modifier =
            modifier
                .width(74.dp)
                .height(116.dp),
    ) {
        val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
        phonePath.reset()
        phonePath.addRoundRect(RoundRect(Rect(Offset.Zero, size), corner))

        drawRoundRect(
            color = screenColor,
            size = size,
            cornerRadius = corner,
        )

        val edgeStripW =
            ((settings.edgeWidthDp.toFloat() / 60f) * size.width * 0.28f)
                .coerceIn(7.dp.toPx(), 18.dp.toPx())
        val start =
            minOf(settings.triggerRegionStartPercent, settings.triggerRegionEndPercent)
                .coerceIn(0, 100) / 100f
        val end =
            maxOf(settings.triggerRegionStartPercent, settings.triggerRegionEndPercent)
                .coerceIn(0, 100) / 100f
        val regionTop = size.height * start
        val regionH = (size.height * (end - start)).coerceAtLeast(8.dp.toPx())

        val topStart =
            minOf(settings.notificationHotspotStartPercent, settings.notificationHotspotEndPercent)
                .coerceIn(0, 100) / 100f
        val topEnd =
            maxOf(settings.notificationHotspotStartPercent, settings.notificationHotspotEndPercent)
                .coerceIn(0, 100) / 100f
        val hotspotH =
            ((settings.notificationTopEdgeDp.toFloat() / 48f) * 12.dp.toPx())
                .coerceIn(5.dp.toPx(), 14.dp.toPx())

        clipPath(phonePath) {
            // Left & right feathered mist trigger strips
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        colors =
                            listOf(
                                accentColor.copy(alpha = 0.42f),
                                accentColor.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                        startX = 0f,
                        endX = edgeStripW,
                    ),
                topLeft = Offset(0f, regionTop),
                size = Size(edgeStripW, regionH),
            )
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        colors =
                            listOf(
                                Color.Transparent,
                                accentColor.copy(alpha = 0.16f),
                                accentColor.copy(alpha = 0.42f),
                            ),
                        startX = size.width - edgeStripW,
                        endX = size.width,
                    ),
                topLeft = Offset(size.width - edgeStripW, regionTop),
                size = Size(edgeStripW, regionH),
            )

            // Top feathered mist hotspot bar
            drawRect(
                brush =
                    Brush.verticalGradient(
                        colors =
                            listOf(
                                accentColor.copy(alpha = 0.48f),
                                accentColor.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                        startY = 0f,
                        endY = hotspotH,
                    ),
                topLeft = Offset(size.width * topStart, 0f),
                size = Size((size.width * (topEnd - topStart)).coerceAtLeast(4.dp.toPx()), hotspotH),
            )

            // Live pointer arrow or tracker cursor
            if (swipeActive) {
                val anchor =
                    Offset(
                        size.width - edgeStripW * 0.45f,
                        (regionTop + regionH * 0.65f).coerceIn(size.height * 0.45f, size.height * 0.82f),
                    )
                if (settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                    val cursor = Offset(size.width * 0.34f, size.height * 0.34f)
                    drawLine(
                        color = accentColor.copy(alpha = 0.55f),
                        start = anchor,
                        end = cursor,
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 4.dp.toPx(),
                        center = anchor,
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.24f),
                        radius = 7.dp.toPx(),
                        center = cursor,
                    )
                    drawCircle(
                        color = accentColor,
                        radius = 7.dp.toPx(),
                        center = cursor,
                        style = Stroke(width = 1.8.dp.toPx()),
                    )
                } else {
                    val tip = Offset(size.width * 0.30f, size.height * 0.30f)
                    drawArrow(
                        start = anchor,
                        end = tip,
                        arrowSize = 7.dp.toPx(),
                        color = accentColor,
                        stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // Phone outer bezel
        drawRoundRect(
            color = frameColor,
            size = size,
            cornerRadius = corner,
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}

/**
 * Dual engine selector card showing LSPosed vs Accessibility runtime status and quick switch actions.
 */
@Composable
fun EngineModeCard(
    settings: SettingsState,
    hookStatus: HookStatus,
    onSelectLsposed: () -> Unit,
    onSelectAccessibility: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val lsposedSelected = hookStatus.enhancedActive
    val accessibilitySelected = !hookStatus.enhancedActive && hookStatus.accessibilityActive

    val lsposedSubtitle =
        when {
            hookStatus.enhancedActive -> t("已激活 · 当前使用", "Active now")
            hookStatus.lsposedLoaded && !settings.enabled -> t("已就绪 · 点击开启", "Ready · Tap to enable")
            hookStatus.lsposedLoaded -> t("待生效 · 查看步骤", "Pending · View steps")
            else -> t("未激活 · 查看步骤", "Inactive · View steps")
        }
    val accessibilitySubtitle =
        when {
            accessibilitySelected -> t("运行中 · 当前使用", "Active now")
            hookStatus.accessibilityActive -> t("已开启 · LSPosed 优先", "On · LSPosed priority")
            else -> t("未开启 · 去设置", "Off · Open settings")
        }

    val largeFont = isLargeFontLayout()
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = t("运行模式", "Engine Mode"),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        if (largeFont) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EngineOptionChip(
                    icon = Icons.Rounded.Bolt,
                    title = t("LSPosed 模式", "LSPosed Mode"),
                    subtitle = lsposedSubtitle,
                    selected = lsposedSelected,
                    onClick = {
                        haptics?.click()
                        onSelectLsposed()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                EngineOptionChip(
                    icon = Icons.Rounded.TouchApp,
                    title = t("无障碍模式", "Accessibility"),
                    subtitle = accessibilitySubtitle,
                    selected = accessibilitySelected,
                    onClick = {
                        haptics?.click()
                        onSelectAccessibility()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EngineOptionChip(
                    icon = Icons.Rounded.Bolt,
                    title = t("LSPosed 模式", "LSPosed Mode"),
                    subtitle = lsposedSubtitle,
                    selected = lsposedSelected,
                    onClick = {
                        haptics?.click()
                        onSelectLsposed()
                    },
                    modifier = Modifier.weight(1f),
                )
                EngineOptionChip(
                    icon = Icons.Rounded.TouchApp,
                    title = t("无障碍模式", "Accessibility"),
                    subtitle = accessibilitySubtitle,
                    selected = accessibilitySelected,
                    onClick = {
                        haptics?.click()
                        onSelectAccessibility()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EngineOptionChip(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        animationSpec = tween(180),
        label = "engineOptionBg",
    )
    val fgColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        animationSpec = tween(180),
        label = "engineOptionFg",
    )
    val subColor by animateColorAsState(
        targetValue =
            if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(180),
        label = "engineOptionSub",
    )

    val haptics = LocalAppHaptics.current
    val chipShape = RoundedCornerShape(20.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressState = rememberPhysicalPressState()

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
                    maxTiltDegrees = 7.5f,
                    pressedScale = 0.945f,
                    onPressDown = { haptics?.press() },
                )
                .semantics { this.selected = selected }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.Check else icon,
                contentDescription = null,
                modifier =
                    Modifier
                        .size(20.dp)
                        .dampedIconCue(active = selected, style = IconCueStyle.BoltPop),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subColor,
                )
            }
        }
    }
}

/**
 * Rounded 24dp Bento navigation tile showing a tonal icon badge and live metric.
 */
@Composable
fun BentoTile(
    icon: ImageVector,
    title: String,
    metric: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    iconContainerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    iconContentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val largeFont = isLargeFontLayout()
    val tileShape = RoundedCornerShape(24.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressState = rememberPhysicalPressState()
    Surface(
        shape = tileShape,
        color = containerColor,
        contentColor = contentColor,
        modifier =
            modifier
                .heightIn(min = if (largeFont) 92.dp else 132.dp)
                .physicalPressSurface(
                    state = pressState,
                    shape = tileShape,
                    discColor = contentColor,
                    maxTiltDegrees = if (largeFont) 4.5f else 7.0f,
                    pressedScale = if (largeFont) 0.965f else 0.945f,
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
        if (largeFont) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = iconContainerColor,
                    contentColor = iconContentColor,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = metric,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.76f),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ArrowOutward,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.50f),
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = iconContainerColor,
                        contentColor = iconContentColor,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowOutward,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = 0.50f),
                        modifier = Modifier.size(18.dp),
                    )
                }

                Column(
                    modifier = Modifier.padding(top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = metric,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}

internal fun countActiveSceneGuards(settings: SettingsState): Int {
    var count = 0
    if (settings.pauseInLandscape) count += 1
    if (settings.pauseOnKeyboard) count += 1
    if (settings.blockedPackages.isNotEmpty()) count += 1
    return count
}

/**
 * Expressive Bento Scene Guard section matching [HeroGestureCard], [EngineModeCard], and [BentoTile].
 */
@Composable
fun SceneGuardSection(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    onOpenAppBlacklist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeGuardCount = countActiveSceneGuards(settings)
    val badgeBg by animateColorAsState(
        targetValue =
            if (activeGuardCount > 0) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = tween(200),
        label = "sceneGuardBadgeBg",
    )
    val badgeFg by animateColorAsState(
        targetValue =
            if (activeGuardCount > 0) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(200),
        label = "sceneGuardBadgeFg",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics { heading() },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier
                            .size(16.dp)
                            .dampedIconCue(active = activeGuardCount > 0, style = IconCueStyle.BoltPop),
                )
                Text(
                    text = t("场景防误触", "Scene Guard"),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Surface(
                shape = RoundedCornerShape(50),
                color = badgeBg,
                contentColor = badgeFg,
            ) {
                Text(
                    text =
                        if (activeGuardCount > 0) {
                            t("已启 $activeGuardCount 项", "$activeGuardCount active")
                        } else {
                            t("未启用", "Off")
                        },
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        val largeFont = isLargeFontLayout()
        val landscapeTile: @Composable (Modifier) -> Unit = { mod ->
            SceneGuardToggleTile(
                icon =
                    if (settings.pauseInLandscape) {
                        Icons.Rounded.ScreenLockLandscape
                    } else {
                        Icons.Rounded.ScreenRotation
                    },
                title = t("横屏暂停", "Landscape"),
                subtitle =
                    if (settings.pauseInLandscape) {
                        t("横屏/游戏时已暂停", "Paused in landscape")
                    } else {
                        t("全屏游戏或视频防误触", "Avoid game & video mistouch")
                    },
                checked = settings.pauseInLandscape,
                onCheckedChange = { onSettingsChange(settings.copy(pauseInLandscape = it)) },
                modifier = mod,
            )
        }
        val keyboardTile: @Composable (Modifier) -> Unit = { mod ->
            SceneGuardToggleTile(
                icon = Icons.Rounded.KeyboardHide,
                title = t("键盘暂停", "Keyboard"),
                subtitle =
                    if (settings.pauseOnKeyboard) {
                        t("打字时自动暂停中", "Paused while typing")
                    } else {
                        t("弹出输入法时防误触", "Avoid mistouch while typing")
                    },
                checked = settings.pauseOnKeyboard,
                onCheckedChange = { onSettingsChange(settings.copy(pauseOnKeyboard = it)) },
                modifier = mod,
            )
        }
        if (largeFont) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                landscapeTile(Modifier.fillMaxWidth())
                keyboardTile(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                landscapeTile(Modifier.weight(1f))
                keyboardTile(Modifier.weight(1f))
            }
        }

        AppBlacklistTile(
            blockedCount = settings.blockedPackages.size,
            onClick = onOpenAppBlacklist,
        )
    }
}

@Composable
private fun SceneGuardToggleTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val tileShape = RoundedCornerShape(24.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressState = rememberPhysicalPressState()

    val containerColor by animateColorAsState(
        targetValue =
            if (checked) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        animationSpec = tween(200),
        label = "sceneGuardTileBg",
    )
    val contentColor by animateColorAsState(
        targetValue =
            if (checked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        animationSpec = tween(200),
        label = "sceneGuardTileFg",
    )
    val iconBg by animateColorAsState(
        targetValue =
            if (checked) {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        animationSpec = tween(200),
        label = "sceneGuardTileIconBg",
    )
    val iconFg by animateColorAsState(
        targetValue =
            if (checked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(200),
        label = "sceneGuardTileIconFg",
    )

    val largeFont = isLargeFontLayout()
    Surface(
        shape = tileShape,
        color = containerColor,
        contentColor = contentColor,
        modifier =
            modifier
                .heightIn(min = if (largeFont) 146.dp else 132.dp)
                .physicalPressSurface(
                    state = pressState,
                    shape = tileShape,
                    discColor = contentColor,
                    maxTiltDegrees = 7.0f,
                    pressedScale = 0.945f,
                    onPressDown = { haptics?.press() },
                )
                .toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Switch,
                    onValueChange = { next ->
                        haptics?.toggle(next)
                        onCheckedChange(next)
                    },
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = iconBg,
                    contentColor = iconFg,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier =
                                Modifier
                                    .size(20.dp)
                                    .dampedIconCue(active = checked, style = IconCueStyle.BoltPop),
                        )
                    }
                }
                SquishSwitch(
                    checked = checked,
                    onCheckedChange = null,
                )
            }

            Column(
                modifier = Modifier.padding(top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor.copy(alpha = 0.76f),
                )
            }
        }
    }
}

@Composable
private fun AppBlacklistTile(
    blockedCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val tileShape = RoundedCornerShape(24.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressState = rememberPhysicalPressState()
    val hasBlocked = blockedCount > 0

    val iconBg by animateColorAsState(
        targetValue =
            if (hasBlocked) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        animationSpec = tween(200),
        label = "blacklistIconBg",
    )
    val iconFg by animateColorAsState(
        targetValue =
            if (hasBlocked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(200),
        label = "blacklistIconFg",
    )
    val pillBg by animateColorAsState(
        targetValue =
            if (hasBlocked) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        animationSpec = tween(200),
        label = "blacklistPillBg",
    )
    val pillFg by animateColorAsState(
        targetValue =
            if (hasBlocked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        animationSpec = tween(200),
        label = "blacklistPillFg",
    )

    Surface(
        shape = tileShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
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
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = iconBg,
                contentColor = iconFg,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AppBlocking,
                        contentDescription = null,
                        modifier =
                            Modifier
                                .size(20.dp)
                                .dampedIconCue(active = hasBlocked, style = IconCueStyle.BoltPop),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = t("应用黑名单", "App Blacklist"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text =
                        if (hasBlocked) {
                            t("前台运行这些应用时自动暂停", "Gestures pause while these apps are open")
                        } else {
                            t("在指定应用中自动暂停手势", "Pause edge gestures in selected apps")
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = pillBg,
                    contentColor = pillFg,
                ) {
                    Text(
                        text =
                            if (hasBlocked) {
                                t("$blockedCount 个", "$blockedCount")
                            } else {
                                t("未设置", "None")
                            },
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ArrowOutward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
