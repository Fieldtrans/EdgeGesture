package com.example.edgegesture.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingSwitch
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.drawArrow
import com.example.edgegesture.ui.utils.edgeLabel
import com.example.edgegesture.ui.utils.notificationShadeModeLabel
import com.example.edgegesture.ui.utils.t

@Composable
fun TriggerPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    hookStatus: HookStatus,
    bottomSpacing: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    var selectedRangeEdge by remember { mutableStateOf("right") }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EdgeRangePreview(settings, hookStatus.enhancedActive)

        LazyColumn(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            contentPadding = PaddingValues(bottom = bottomSpacing),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "side_trigger") {
                SettingsSection(t("侧边触发", "Side Trigger"), Icons.Rounded.Tune) {
                    SettingSlider(
                        title = t("触发边缘宽度", "Trigger Edge Width"),
                        valueText = "${settings.edgeWidthDp}dp",
                        description =
                            t(
                                "越宽越容易触发，也越容易靠近系统侧滑区域。",
                                "Wider is easier to trigger, but closer to the system back gesture area.",
                            ),
                        value = settings.edgeWidthDp,
                        defaultValue = GestureConfig.DEFAULT_EDGE_WIDTH_DP,
                        range = GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP..GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_DP,
                        onValueChange = { onSettingsChange(settings.copy(edgeWidthDp = it)) },
                    )
                    SettingsDivider()
                    SettingSlider(
                        title = t("滑动触发距离", "Swipe Distance"),
                        valueText = "${settings.swipeDistanceDp}dp",
                        description = t("距离越大，越不容易误触。", "A longer distance reduces accidental triggers."),
                        value = settings.swipeDistanceDp,
                        defaultValue = GestureConfig.DEFAULT_SWIPE_DISTANCE_DP,
                        range = 40..180,
                        onValueChange = { onSettingsChange(settings.copy(swipeDistanceDp = it)) },
                    )
                    SettingsDivider()
                    SettingSlider(
                        title = t("方向允许偏角", "Allowed Angle"),
                        valueText = "±${settings.swipeAngleDegrees}°",
                        description = t("越小越严格，越不容易和横向侧滑混淆。", "Smaller values are stricter and reduce horizontal gesture conflicts."),
                        value = settings.swipeAngleDegrees,
                        defaultValue = GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES,
                        range = 5..85,
                        onValueChange = { onSettingsChange(settings.copy(swipeAngleDegrees = it)) },
                    )
                }
            }

            item(key = "trigger_range") {
                SettingsSection(t("触发范围（高度区间）", "Vertical Trigger Range"), Icons.Rounded.Tune) {
                    SettingSwitch(
                        title = t("左右边缘独立范围", "Independent Left / Right Ranges"),
                        description =
                            t(
                                "开启后可分别为左、右边缘设置不同的纵向触发区间。",
                                "Configure separate vertical trigger regions for the left and right edges.",
                            ),
                        checked = settings.independentEdgeRegions,
                        onCheckedChange = { enabled ->
                            if (enabled &&
                                settings.leftTriggerStartPercent == 0 &&
                                settings.leftTriggerEndPercent == 100 &&
                                settings.rightTriggerStartPercent == 0 &&
                                settings.rightTriggerEndPercent == 100
                            ) {
                                val start = minOf(settings.triggerRegionStartPercent, settings.triggerRegionEndPercent).coerceIn(0, 100)
                                val end = maxOf(settings.triggerRegionStartPercent, settings.triggerRegionEndPercent).coerceIn(0, 100)
                                onSettingsChange(
                                    settings.copy(
                                        independentEdgeRegions = true,
                                        leftTriggerStartPercent = start,
                                        leftTriggerEndPercent = end,
                                        rightTriggerStartPercent = start,
                                        rightTriggerEndPercent = end,
                                    ),
                                )
                            } else {
                                onSettingsChange(settings.copy(independentEdgeRegions = enabled))
                            }
                        },
                    )
                    SettingsDivider()
                    if (!settings.independentEdgeRegions) {
                        SettingSlider(
                            title = t("触发起点", "Range Start"),
                            valueText = "${settings.triggerRegionStartPercent}%",
                            description = t("从屏幕顶部开始计算的触发起始位置。", "Start of the active edge zone from the top."),
                            value = settings.triggerRegionStartPercent,
                            defaultValue = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
                            range = 0..100,
                            onValueChange = {
                                val nextStart = minOf(it, settings.triggerRegionEndPercent)
                                val nextEnd = maxOf(it, settings.triggerRegionEndPercent)
                                onSettingsChange(
                                    settings.copy(
                                        triggerRegionStartPercent = nextStart,
                                        triggerRegionEndPercent = nextEnd,
                                    ),
                                )
                            },
                        )
                        SettingsDivider()
                        SettingSlider(
                            title = t("触发终点", "Range End"),
                            valueText = "${settings.triggerRegionEndPercent}%",
                            description = t("从屏幕顶部开始计算的触发结束位置。", "End of the active edge zone from the top."),
                            value = settings.triggerRegionEndPercent,
                            defaultValue = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
                            range = 0..100,
                            onValueChange = {
                                val nextStart = minOf(settings.triggerRegionStartPercent, it)
                                val nextEnd = maxOf(settings.triggerRegionStartPercent, it)
                                onSettingsChange(
                                    settings.copy(
                                        triggerRegionStartPercent = nextStart,
                                        triggerRegionEndPercent = nextEnd,
                                    ),
                                )
                            },
                        )
                    } else {
                        SlidingSegmentedControl(
                            options = GestureConfig.edges.map { edge -> SegmentedOption(edge, edgeLabel(edge)) },
                            selectedValue = selectedRangeEdge,
                            onSelect = { selectedRangeEdge = it },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                        SettingsDivider()
                        val isLeft = selectedRangeEdge == "left"
                        val currentStart = if (isLeft) settings.leftTriggerStartPercent else settings.rightTriggerStartPercent
                        val currentEnd = if (isLeft) settings.leftTriggerEndPercent else settings.rightTriggerEndPercent
                        SettingSlider(
                            title = t("触发起点", "Range Start"),
                            valueText = "$currentStart%",
                            description =
                                t(
                                    "当前正在编辑${edgeLabel(selectedRangeEdge)}的起始位置。",
                                    "Start of the active region for ${edgeLabel(selectedRangeEdge)}.",
                                ),
                            value = currentStart,
                            defaultValue = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
                            range = 0..100,
                            onValueChange = {
                                val nextStart = minOf(it, currentEnd)
                                val nextEnd = maxOf(it, currentEnd)
                                onSettingsChange(
                                    if (isLeft) {
                                        settings.copy(leftTriggerStartPercent = nextStart, leftTriggerEndPercent = nextEnd)
                                    } else {
                                        settings.copy(rightTriggerStartPercent = nextStart, rightTriggerEndPercent = nextEnd)
                                    },
                                )
                            },
                        )
                        SettingsDivider()
                        SettingSlider(
                            title = t("触发终点", "Range End"),
                            valueText = "$currentEnd%",
                            description =
                                t(
                                    "当前正在编辑${edgeLabel(selectedRangeEdge)}的结束位置。",
                                    "End of the active region for ${edgeLabel(selectedRangeEdge)}.",
                                ),
                            value = currentEnd,
                            defaultValue = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
                            range = 0..100,
                            onValueChange = {
                                val nextStart = minOf(currentStart, it)
                                val nextEnd = maxOf(currentStart, it)
                                onSettingsChange(
                                    if (isLeft) {
                                        settings.copy(leftTriggerStartPercent = nextStart, leftTriggerEndPercent = nextEnd)
                                    } else {
                                        settings.copy(rightTriggerStartPercent = nextStart, rightTriggerEndPercent = nextEnd)
                                    },
                                )
                            },
                        )
                    }
                    SettingsDivider()
                    SettingSwitch(
                        title = t("按上/中/下三段分区", "Split into Top / Mid / Bottom"),
                        description =
                            t(
                                "开启后，侧边有效触发区间会等分为上、中、下三段雾气区域，可在手势动作中分别设置。",
                                "Splits active side ranges into three feathered mist zones with independent actions.",
                            ),
                        checked = settings.zoneActionsEnabled,
                        onCheckedChange = { onSettingsChange(settings.withZoneActionsEnabled(it)) },
                    )
                }
            }

            item(key = "top_hotspot") {
                SettingsSection(t("顶部热区", "Top Hotspot"), Icons.Rounded.TouchApp) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = t("通知栏触发方式", "Notification Trigger"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text =
                                t(
                                    "热区贴着屏幕最上边，横向起点和终点可自定义，用来避开左上角、右上角或挖孔区域。",
                                    "The hotspot stays on the top edge; adjust start and end to avoid corners or cutouts.",
                                ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            GestureConfig.notificationShadeModes.forEach { mode ->
                                FilterChip(
                                    selected = settings.notificationShadeMode == mode,
                                    onClick = {
                                        if (settings.notificationShadeMode != mode) {
                                            haptics?.click()
                                            onSettingsChange(settings.copy(notificationShadeMode = mode))
                                        }
                                    },
                                    label = { Text(notificationShadeModeLabel(mode)) },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "top_hotspot_bounds") {
                ExpandableSettingsSection(
                    title = t("顶部热区范围微调", "Top Hotspot Bounds"),
                    subtitle =
                        t(
                            "起点 ${settings.notificationHotspotStartPercent}% · 终点 ${settings.notificationHotspotEndPercent}% · " +
                                "高度 ${settings.notificationTopEdgeDp}dp",
                            "${settings.notificationHotspotStartPercent}%–${settings.notificationHotspotEndPercent}% · " +
                                "${settings.notificationTopEdgeDp}dp",
                        ),
                ) {
                    SettingSlider(
                        title = t("顶部热区起点", "Top Hotspot Start"),
                        valueText = "${settings.notificationHotspotStartPercent}%",
                        description =
                            t(
                                "从屏幕左侧开始计算，热区仍然贴着最上边。",
                                "Measured from the left edge; the hotspot remains attached to the top edge.",
                            ),
                        value = settings.notificationHotspotStartPercent,
                        defaultValue = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
                        range = GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT..GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
                        onValueChange = {
                            val nextStart = minOf(it, settings.notificationHotspotEndPercent)
                            val nextEnd = maxOf(it, settings.notificationHotspotEndPercent)
                            onSettingsChange(
                                settings.copy(
                                    notificationHotspotStartPercent = nextStart,
                                    notificationHotspotEndPercent = nextEnd,
                                ),
                            )
                        },
                    )
                    SettingsDivider()
                    SettingSlider(
                        title = t("顶部热区终点", "Top Hotspot End"),
                        valueText = "${settings.notificationHotspotEndPercent}%",
                        description = t("终点减去起点就是热区横向长度。", "The end minus the start is the hotspot width."),
                        value = settings.notificationHotspotEndPercent,
                        defaultValue = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
                        range = GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT..GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
                        onValueChange = {
                            val nextStart = minOf(settings.notificationHotspotStartPercent, it)
                            val nextEnd = maxOf(settings.notificationHotspotStartPercent, it)
                            onSettingsChange(
                                settings.copy(
                                    notificationHotspotStartPercent = nextStart,
                                    notificationHotspotEndPercent = nextEnd,
                                ),
                            )
                        },
                    )
                    SettingsDivider()
                    SettingSlider(
                        title = t("顶部热区高度", "Top Hotspot Height"),
                        valueText = "${settings.notificationTopEdgeDp}dp",
                        description =
                            t(
                                "从屏幕最上边向下计算，最低可调到 1dp，不再自动移动到摄像头下方。",
                                "Measured downward from the very top edge; it can be reduced to 1dp " +
                                    "and is no longer shifted below the camera area.",
                            ),
                        value = settings.notificationTopEdgeDp,
                        defaultValue = GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP,
                        range = GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP..GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP,
                        onValueChange = { onSettingsChange(settings.copy(notificationTopEdgeDp = it)) },
                    )
                }
            }

            item(key = "bottom_trigger") {
                SettingsSection(t("底部触发", "Bottom Trigger"), Icons.Rounded.TouchApp) {
                    SettingSwitch(
                        title = t("启用底部边缘三段", "Enable Bottom Edge (3 Zones)"),
                        description =
                            t(
                                "底部高度跟随触发边缘宽度（${settings.edgeWidthDp}dp），分为下左 / 下中 / 下右三段；" +
                                    "可在「手势动作 → 下边缘」中设置。无障碍模式在全面屏下受系统底部手势限制，建议配合 LSPosed 或三键导航使用。",
                                "Bottom depth follows Trigger Edge Width (${settings.edgeWidthDp}dp) and splits into " +
                                    "Bottom Left / Center / Right; edit in Actions → Bottom. Android 10+ full-screen nav " +
                                    "restricts Accessibility bottom swipes; LSPosed or 3-button nav is recommended.",
                            ),
                        checked = settings.bottomEdgeEnabled,
                        onCheckedChange = { onSettingsChange(settings.withBottomEdgeEnabled(it)) },
                    )
                }
            }
        }
    }
}

data class TriggerPreviewFocus(
    val edge: String? = null,
    val zone: String? = null,
)

private enum class MistEdge {
    LEFT,
    RIGHT,
    TOP,
    BOTTOM,
}

private fun DrawScope.drawEdgeMistLobe(
    edge: MistEdge,
    anchor: Float,
    segStart: Float,
    segEnd: Float,
    depth: Float,
    color: Color,
    peakAlpha: Float,
    spanFactor: Float = 0.94f,
    alphaMultiplier: Float = 1f,
) {
    val segLen = segEnd - segStart
    val effectivePeak = (peakAlpha * alphaMultiplier).coerceIn(0f, 1f)
    if (segLen < 2f || depth < 1f || effectivePeak <= 0.001f) return

    val halfSpan = (segLen * 0.5f * spanFactor).coerceAtLeast(1f)
    val center = (segStart + segEnd) * 0.5f
    val colorStops =
        arrayOf(
            0f to color.copy(alpha = effectivePeak),
            0.42f to color.copy(alpha = effectivePeak * 0.62f),
            0.74f to color.copy(alpha = effectivePeak * 0.22f),
            1f to Color.Transparent,
        )
    val brush =
        Brush.radialGradient(
            colorStops = colorStops,
            center = Offset.Zero,
            radius = halfSpan,
        )
    val depthScale = (depth / halfSpan).coerceAtLeast(0.01f)

    when (edge) {
        MistEdge.LEFT -> {
            clipRect(left = anchor, top = segStart, right = anchor + depth, bottom = segEnd) {
                withTransform({
                    translate(left = anchor, top = center)
                    scale(scaleX = depthScale, scaleY = 1f, pivot = Offset.Zero)
                }) {
                    drawCircle(brush = brush, radius = halfSpan, center = Offset.Zero)
                }
            }
        }
        MistEdge.RIGHT -> {
            clipRect(left = anchor - depth, top = segStart, right = anchor, bottom = segEnd) {
                withTransform({
                    translate(left = anchor, top = center)
                    scale(scaleX = depthScale, scaleY = 1f, pivot = Offset.Zero)
                }) {
                    drawCircle(brush = brush, radius = halfSpan, center = Offset.Zero)
                }
            }
        }
        MistEdge.TOP -> {
            clipRect(left = segStart, top = anchor, right = segEnd, bottom = anchor + depth) {
                withTransform({
                    translate(left = center, top = anchor)
                    scale(scaleX = 1f, scaleY = depthScale, pivot = Offset.Zero)
                }) {
                    drawCircle(brush = brush, radius = halfSpan, center = Offset.Zero)
                }
            }
        }
        MistEdge.BOTTOM -> {
            clipRect(left = segStart, top = anchor - depth, right = segEnd, bottom = anchor) {
                withTransform({
                    translate(left = center, top = anchor)
                    scale(scaleX = 1f, scaleY = depthScale, pivot = Offset.Zero)
                }) {
                    drawCircle(brush = brush, radius = halfSpan, center = Offset.Zero)
                }
            }
        }
    }
}

@Composable
fun LiveTriggerPreview(
    settings: SettingsState,
    enhancedPreview: Boolean,
    focus: TriggerPreviewFocus = TriggerPreviewFocus(),
) {
    val color = settings.pointerColor
    val showBottomMist = settings.bottomEdgeEnabled || focus.edge == GestureConfig.EDGE_BOTTOM
    val bottomVisibility by animateFloatAsState(
        targetValue = if (showBottomMist) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "bottomMistVisibility",
    )

    Canvas(
        modifier = Modifier.fillMaxSize(),
    ) {
        val (leftStartPercent, leftEndPercent) = edgeRangeRatios(settings, isLeft = true)
        val (rightStartPercent, rightEndPercent) = edgeRangeRatios(settings, isLeft = false)
        val leftTop = size.height * leftStartPercent
        val leftHeight = (size.height * (leftEndPercent - leftStartPercent)).coerceAtLeast(1f)
        val rightTop = size.height * rightStartPercent
        val rightHeight = (size.height * (rightEndPercent - rightStartPercent)).coerceAtLeast(1f)
        val edgeWidth =
            settings.edgeWidthDp.dp.toPx()
                .coerceAtLeast(GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP.dp.toPx())
                .coerceAtMost(GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_DP.dp.toPx())
                .coerceAtMost(size.width * GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_SCREEN_PERCENT)
        val systemGap =
            if (enhancedPreview) {
                0f
            } else {
                GestureConfig.ACCESSIBILITY_SYSTEM_GESTURE_GAP_DP.dp.toPx()
                    .coerceAtMost(size.width * GestureConfig.ACCESSIBILITY_MAX_SYSTEM_GESTURE_GAP_SCREEN_PERCENT)
            }
        val topEdgeHeight =
            settings.notificationTopEdgeDp.dp.toPx()
                .coerceIn(
                    GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP.dp.toPx(),
                    GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP.dp.toPx(),
                )
        val hotspotStartPercent =
            minOf(settings.notificationHotspotStartPercent, settings.notificationHotspotEndPercent)
                .coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
        val hotspotEndPercent =
            maxOf(settings.notificationHotspotStartPercent, settings.notificationHotspotEndPercent)
                .coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT) / 100f
        val topHotspotLeft = size.width * hotspotStartPercent
        val topHotspotWidth = (size.width * (hotspotEndPercent - hotspotStartPercent)).coerceAtLeast(1f)
        val mistEdgeWidth = (edgeWidth * 1.45f).coerceIn(22.dp.toPx(), size.width * 0.22f)

        // Left & Right feathered mist trigger zones
        listOf(
            Triple(GestureConfig.EDGE_LEFT, MistEdge.LEFT, Triple(systemGap, leftTop, leftHeight)),
            Triple(
                GestureConfig.EDGE_RIGHT,
                MistEdge.RIGHT,
                Triple(size.width - systemGap, rightTop, rightHeight),
            ),
        ).forEach { (edgeName, mistEdge, geom) ->
            val (anchor, edgeTop, edgeHeight) = geom
            if (settings.zoneActionsEnabled) {
                val zoneHeight = edgeHeight / 3f
                GestureConfig.zones.forEachIndexed { idx, zone ->
                    val isActive = settings.hasActiveActionForZone(edgeName, zone)
                    val isFocusedZone = focus.edge == edgeName && focus.zone == zone
                    val isFocusedEdge = focus.edge == null || focus.edge == edgeName
                    val peakAlpha =
                        when {
                            isFocusedZone -> if (isActive) 0.54f else 0.34f
                            !isFocusedEdge -> if (isActive) 0.18f else 0.09f
                            else -> if (isActive) 0.42f else 0.20f
                        }
                    drawEdgeMistLobe(
                        edge = mistEdge,
                        anchor = anchor,
                        segStart = edgeTop + idx * zoneHeight,
                        segEnd = edgeTop + (idx + 1) * zoneHeight,
                        depth = mistEdgeWidth,
                        color = color,
                        peakAlpha = peakAlpha,
                        spanFactor = 0.94f,
                    )
                }
            } else {
                val peakAlpha =
                    when {
                        focus.edge == null -> 0.36f
                        focus.edge == edgeName -> 0.44f
                        else -> 0.18f
                    }
                val colorStops =
                    if (mistEdge == MistEdge.LEFT) {
                        arrayOf(
                            0f to color.copy(alpha = peakAlpha),
                            0.42f to color.copy(alpha = peakAlpha * 0.62f),
                            0.74f to color.copy(alpha = peakAlpha * 0.22f),
                            1f to Color.Transparent,
                        )
                    } else {
                        arrayOf(
                            0f to Color.Transparent,
                            0.26f to color.copy(alpha = peakAlpha * 0.22f),
                            0.58f to color.copy(alpha = peakAlpha * 0.62f),
                            1f to color.copy(alpha = peakAlpha),
                        )
                    }
                val rectLeft = if (mistEdge == MistEdge.LEFT) anchor else anchor - mistEdgeWidth
                drawRect(
                    brush =
                        Brush.horizontalGradient(
                            colorStops = colorStops,
                            startX = rectLeft,
                            endX = rectLeft + mistEdgeWidth,
                        ),
                    topLeft = Offset(rectLeft, edgeTop),
                    size = Size(mistEdgeWidth, edgeHeight),
                )
            }
        }

        // Top borderless feathered mist hotspot
        val topPeakAlpha = if (focus.edge == null) 0.36f else 0.12f
        drawEdgeMistLobe(
            edge = MistEdge.TOP,
            anchor = 0f,
            segStart = topHotspotLeft,
            segEnd = topHotspotLeft + topHotspotWidth,
            depth = topEdgeHeight,
            color = color,
            peakAlpha = topPeakAlpha,
            spanFactor = 1.0f,
        )

        // Bottom 3-zone borderless feathered mist (no hard dividers)
        if (bottomVisibility > 0.01f) {
            val bottomMistDepth = (20.dp.toPx() + edgeWidth * 1.15f).coerceAtMost(size.height * 0.095f)
            val zoneWidth = size.width / 3f
            GestureConfig.bottomZones.forEachIndexed { idx, zone ->
                val isActive = settings.hasActiveActionForZone(GestureConfig.EDGE_BOTTOM, zone)
                val isFocusedZone = focus.edge == GestureConfig.EDGE_BOTTOM && focus.zone == zone
                val isFocusedEdge = focus.edge == null || focus.edge == GestureConfig.EDGE_BOTTOM
                val peakAlpha =
                    if (!settings.bottomEdgeEnabled) {
                        if (isFocusedZone) 0.28f else 0.14f
                    } else {
                        when {
                            isFocusedZone -> if (isActive) 0.56f else 0.34f
                            !isFocusedEdge -> if (isActive) 0.18f else 0.09f
                            else -> if (isActive) 0.44f else 0.20f
                        }
                    }
                drawEdgeMistLobe(
                    edge = MistEdge.BOTTOM,
                    anchor = size.height,
                    segStart = idx * zoneWidth,
                    segEnd = (idx + 1) * zoneWidth,
                    depth = bottomMistDepth,
                    color = color,
                    peakAlpha = peakAlpha,
                    spanFactor = 0.92f,
                    alphaMultiplier = bottomVisibility,
                )
            }
        }
    }
}

@Composable
fun EdgeRangePreview(
    settings: SettingsState,
    enhancedMode: Boolean,
) {
    SettingsSection(t("手势预览", "Gesture Preview"), Icons.Rounded.TouchApp) {
        val systemColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
        val edgeColor = settings.pointerColor
        val phoneColor = MaterialTheme.colorScheme.surface
        val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        val previewProgressState =
            rememberInfiniteTransition(label = "triggerPreviewLoop").animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec =
                    infiniteRepeatable(
                        animation = tween(durationMillis = 1800, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                label = "triggerPreviewProgress",
            )

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(20.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
            ) {
                Spacer(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .padding(8.dp)
                            .drawWithCache {
                                val phoneH = size.height * 0.82f
                                val phoneW = (phoneH * 0.50f).coerceAtMost(size.width / 3f * 0.68f)
                                val firstCenterX = size.width * (1f / 6f)
                                val secondCenterX = size.width * (3f / 6f)
                                val thirdCenterX = size.width * (5f / 6f)
                                val top = (size.height - phoneH) * 0.5f
                                val phoneCorner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                                val sideLeft = firstCenterX - phoneW / 2f
                                val sideRight = sideLeft + phoneW
                                val topLeft = secondCenterX - phoneW / 2f
                                val bottomLeft = thirdCenterX - phoneW / 2f
                                val borderStroke = Stroke(width = 1.4.dp.toPx())
                                val arrowStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                val arrowSizePx = 6.5.dp.toPx()

                                val widthRatio =
                                    (settings.edgeWidthDp - GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP)
                                        .coerceIn(0, 24) / 24f
                                val sideMistDepth = phoneW * (0.14f + widthRatio * 0.10f)
                                val bottomMistDepth = phoneH * (0.16f + widthRatio * 0.08f)
                                val systemGapPx =
                                    if (enhancedMode) {
                                        0f
                                    } else {
                                        GestureConfig.ACCESSIBILITY_SYSTEM_GESTURE_GAP_DP.dp.toPx()
                                            .coerceAtMost(phoneW * GestureConfig.ACCESSIBILITY_MAX_SYSTEM_GESTURE_GAP_SCREEN_PERCENT)
                                    }
                                val (leftStart, leftEnd) = edgeRangeRatios(settings, isLeft = true)
                                val (rightStart, rightEnd) = edgeRangeRatios(settings, isLeft = false)
                                val leftActiveTop = top + phoneH * leftStart
                                val leftActiveBottom = top + phoneH * leftEnd
                                val rightActiveTop = top + phoneH * rightStart
                                val rightActiveBottom = top + phoneH * rightEnd
                                val triggerY =
                                    rightActiveTop + (rightActiveBottom - rightActiveTop).coerceAtLeast(1f) * 0.72f
                                val triggerX = sideRight - systemGapPx - sideMistDepth * 0.45f
                                val distancePx = settings.swipeDistanceDp.dp.toPx().coerceAtMost(phoneW * 0.56f)
                                val endPoint =
                                    Offset(
                                        (triggerX - distancePx * 0.36f).coerceAtLeast(sideLeft + systemGapPx + sideMistDepth),
                                        (triggerY - distancePx).coerceAtLeast(top + 10.dp.toPx()),
                                    )
                                val leftMistBrush =
                                    Brush.horizontalGradient(
                                        colorStops =
                                            arrayOf(
                                                0f to edgeColor.copy(alpha = 0.10f),
                                                0.55f to edgeColor.copy(alpha = 0.04f),
                                                1f to Color.Transparent,
                                            ),
                                        startX = sideLeft + systemGapPx,
                                        endX = sideLeft + systemGapPx + sideMistDepth,
                                    )
                                val rightMistBrush =
                                    Brush.horizontalGradient(
                                        colorStops =
                                            arrayOf(
                                                0f to Color.Transparent,
                                                0.45f to edgeColor.copy(alpha = 0.04f),
                                                1f to edgeColor.copy(alpha = 0.10f),
                                            ),
                                        startX = sideRight - systemGapPx - sideMistDepth,
                                        endX = sideRight - systemGapPx,
                                    )
                                val leftActiveBrush =
                                    Brush.horizontalGradient(
                                        colorStops =
                                            arrayOf(
                                                0f to edgeColor.copy(alpha = 0.58f),
                                                0.42f to edgeColor.copy(alpha = 0.36f),
                                                0.74f to edgeColor.copy(alpha = 0.13f),
                                                1f to Color.Transparent,
                                            ),
                                        startX = sideLeft + systemGapPx,
                                        endX = sideLeft + systemGapPx + sideMistDepth,
                                    )
                                val rightActiveBrush =
                                    Brush.horizontalGradient(
                                        colorStops =
                                            arrayOf(
                                                0f to Color.Transparent,
                                                0.26f to edgeColor.copy(alpha = 0.13f),
                                                0.58f to edgeColor.copy(alpha = 0.36f),
                                                1f to edgeColor.copy(alpha = 0.58f),
                                            ),
                                        startX = sideRight - systemGapPx - sideMistDepth,
                                        endX = sideRight - systemGapPx,
                                    )

                                val hotspotHeight =
                                    settings.notificationTopEdgeDp.dp.toPx()
                                        .coerceIn(
                                            GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP.dp.toPx(),
                                            GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP.dp.toPx(),
                                        )
                                        .coerceAtMost(phoneH * 0.38f)
                                val hotspotStartPercent =
                                    minOf(settings.notificationHotspotStartPercent, settings.notificationHotspotEndPercent)
                                        .coerceIn(
                                            GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT,
                                            GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
                                        ) / 100f
                                val hotspotEndPercent =
                                    maxOf(settings.notificationHotspotStartPercent, settings.notificationHotspotEndPercent)
                                        .coerceIn(
                                            GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT,
                                            GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
                                        ) / 100f
                                val hotspotLeft = topLeft + phoneW * hotspotStartPercent
                                val hotspotWidth = (phoneW * (hotspotEndPercent - hotspotStartPercent)).coerceAtLeast(1f)
                                val thirdW = phoneW / 3f
                                val activeBottomZoneIdx =
                                    GestureConfig.bottomZones.indexOfFirst { zone ->
                                        settings.hasActiveActionForZone(GestureConfig.EDGE_BOTTOM, zone)
                                    }.takeIf { it >= 0 } ?: 0
                                val bottomArrowStartX = bottomLeft + (activeBottomZoneIdx + 0.5f) * thirdW
                                val bottomArrowStartY = top + phoneH - bottomMistDepth * 0.25f
                                val bottomArrowDistance = phoneH * 0.24f

                                val sidePath =
                                    Path().apply {
                                        addRoundRect(RoundRect(Rect(Offset(sideLeft, top), Size(phoneW, phoneH)), phoneCorner))
                                    }
                                val topPath =
                                    Path().apply {
                                        addRoundRect(RoundRect(Rect(Offset(topLeft, top), Size(phoneW, phoneH)), phoneCorner))
                                    }
                                val bottomPath =
                                    Path().apply {
                                        addRoundRect(RoundRect(Rect(Offset(bottomLeft, top), Size(phoneW, phoneH)), phoneCorner))
                                    }

                                onDrawBehind {
                                    val previewProgress = previewProgressState.value
                                    val sideProgress = (previewProgress * 1.35f).coerceIn(0f, 1f)
                                    val topProgress = ((previewProgress - 0.18f) * 1.35f).coerceIn(0f, 1f)
                                    val bottomProgress = ((previewProgress - 0.30f) * 1.35f).coerceIn(0f, 1f)
                                    val animatedEnd =
                                        Offset(
                                            triggerX + (endPoint.x - triggerX) * sideProgress,
                                            triggerY + (endPoint.y - triggerY) * sideProgress,
                                        )

                                    // Phone 1: Side (or Side 3-Zone)
                                    drawRoundRect(
                                        color = phoneColor,
                                        topLeft = Offset(sideLeft, top),
                                        size = Size(phoneW, phoneH),
                                        cornerRadius = phoneCorner,
                                    )
                                    clipPath(sidePath) {
                                        if (!enhancedMode && systemGapPx > 0f) {
                                            drawRect(systemColor, Offset(sideLeft, top), Size(systemGapPx, phoneH))
                                            drawRect(systemColor, Offset(sideRight - systemGapPx, top), Size(systemGapPx, phoneH))
                                        }
                                        drawRect(
                                            brush = leftMistBrush,
                                            topLeft = Offset(sideLeft + systemGapPx, top),
                                            size = Size(sideMistDepth, phoneH),
                                        )
                                        drawRect(
                                            brush = rightMistBrush,
                                            topLeft = Offset(sideRight - systemGapPx - sideMistDepth, top),
                                            size = Size(sideMistDepth, phoneH),
                                        )
                                        if (settings.zoneActionsEnabled) {
                                            val leftZoneH = (leftActiveBottom - leftActiveTop) / 3f
                                            val rightZoneH = (rightActiveBottom - rightActiveTop) / 3f
                                            GestureConfig.zones.forEachIndexed { idx, zone ->
                                                val leftActive = settings.hasActiveActionForZone(GestureConfig.EDGE_LEFT, zone)
                                                drawEdgeMistLobe(
                                                    edge = MistEdge.LEFT,
                                                    anchor = sideLeft + systemGapPx,
                                                    segStart = leftActiveTop + idx * leftZoneH,
                                                    segEnd = leftActiveTop + (idx + 1) * leftZoneH,
                                                    depth = sideMistDepth * 1.15f,
                                                    color = edgeColor,
                                                    peakAlpha = if (leftActive) 0.68f else 0.30f,
                                                    spanFactor = 0.88f,
                                                )
                                                val rightActive = settings.hasActiveActionForZone(GestureConfig.EDGE_RIGHT, zone)
                                                drawEdgeMistLobe(
                                                    edge = MistEdge.RIGHT,
                                                    anchor = sideRight - systemGapPx,
                                                    segStart = rightActiveTop + idx * rightZoneH,
                                                    segEnd = rightActiveTop + (idx + 1) * rightZoneH,
                                                    depth = sideMistDepth * 1.15f,
                                                    color = edgeColor,
                                                    peakAlpha = if (rightActive) 0.68f else 0.30f,
                                                    spanFactor = 0.88f,
                                                )
                                            }
                                        } else {
                                            drawRect(
                                                brush = leftActiveBrush,
                                                topLeft = Offset(sideLeft + systemGapPx, leftActiveTop),
                                                size = Size(sideMistDepth, (leftActiveBottom - leftActiveTop).coerceAtLeast(1f)),
                                            )
                                            drawRect(
                                                brush = rightActiveBrush,
                                                topLeft = Offset(sideRight - systemGapPx - sideMistDepth, rightActiveTop),
                                                size = Size(sideMistDepth, (rightActiveBottom - rightActiveTop).coerceAtLeast(1f)),
                                            )
                                        }
                                        drawArrow(
                                            start = Offset(triggerX, triggerY),
                                            end = animatedEnd,
                                            arrowSize = arrowSizePx,
                                            color = edgeColor,
                                            stroke = arrowStroke,
                                        )
                                    }
                                    drawRoundRect(
                                        color = borderColor,
                                        topLeft = Offset(sideLeft, top),
                                        size = Size(phoneW, phoneH),
                                        cornerRadius = phoneCorner,
                                        style = borderStroke,
                                    )

                                    // Phone 2: Top Hotspot
                                    drawRoundRect(
                                        color = phoneColor,
                                        topLeft = Offset(topLeft, top),
                                        size = Size(phoneW, phoneH),
                                        cornerRadius = phoneCorner,
                                    )
                                    clipPath(topPath) {
                                        drawEdgeMistLobe(
                                            edge = MistEdge.TOP,
                                            anchor = top,
                                            segStart = hotspotLeft,
                                            segEnd = hotspotLeft + hotspotWidth,
                                            depth = hotspotHeight,
                                            color = edgeColor,
                                            peakAlpha = 0.34f + 0.32f * topProgress,
                                            spanFactor = 1.0f,
                                        )
                                    }
                                    drawRoundRect(
                                        color = borderColor,
                                        topLeft = Offset(topLeft, top),
                                        size = Size(phoneW, phoneH),
                                        cornerRadius = phoneCorner,
                                        style = borderStroke,
                                    )

                                    // Phone 3: Bottom 3-Zone (always shown with soft ghost mist when off)
                                    drawRoundRect(
                                        color = phoneColor,
                                        topLeft = Offset(bottomLeft, top),
                                        size = Size(phoneW, phoneH),
                                        cornerRadius = phoneCorner,
                                    )
                                    clipPath(bottomPath) {
                                        GestureConfig.bottomZones.forEachIndexed { idx, zone ->
                                            val peakAlpha =
                                                if (!settings.bottomEdgeEnabled) {
                                                    0.22f
                                                } else if (settings.hasActiveActionForZone(GestureConfig.EDGE_BOTTOM, zone)) {
                                                    0.68f
                                                } else {
                                                    0.28f
                                                }
                                            drawEdgeMistLobe(
                                                edge = MistEdge.BOTTOM,
                                                anchor = top + phoneH,
                                                segStart = bottomLeft + idx * thirdW,
                                                segEnd = bottomLeft + (idx + 1) * thirdW,
                                                depth = bottomMistDepth,
                                                color = edgeColor,
                                                peakAlpha = peakAlpha,
                                                spanFactor = 0.88f,
                                            )
                                        }
                                        if (settings.bottomEdgeEnabled) {
                                            drawArrow(
                                                start = Offset(bottomArrowStartX, bottomArrowStartY),
                                                end =
                                                    Offset(
                                                        bottomArrowStartX,
                                                        bottomArrowStartY - bottomArrowDistance * bottomProgress,
                                                    ),
                                                arrowSize = arrowSizePx,
                                                color = edgeColor,
                                                stroke = arrowStroke,
                                            )
                                        }
                                    }
                                    drawRoundRect(
                                        color = borderColor,
                                        topLeft = Offset(bottomLeft, top),
                                        size = Size(phoneW, phoneH),
                                        cornerRadius = phoneCorner,
                                        style = borderStroke,
                                    )
                                }
                            },
                )

                Column(
                    modifier = Modifier.padding(start = 12.dp, top = 0.dp, end = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val activeBottomZones = settings.activeBottomZoneCount()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        PreviewModeLabel(
                            color = edgeColor.copy(alpha = 0.44f),
                            title = if (settings.zoneActionsEnabled) t("侧边三段", "Side 3-Zone") else t("侧边", "Side"),
                            subtitle = "±${settings.swipeAngleDegrees}° / ${settings.swipeDistanceDp}dp",
                            modifier = Modifier.weight(1f),
                        )
                        PreviewModeLabel(
                            color = edgeColor.copy(alpha = 0.52f),
                            title = t("顶部", "Top"),
                            subtitle =
                                "${settings.notificationHotspotStartPercent}-${settings.notificationHotspotEndPercent}% / " +
                                    "${settings.notificationTopEdgeDp}dp",
                            modifier = Modifier.weight(1f),
                        )
                        PreviewModeLabel(
                            color = edgeColor.copy(alpha = if (settings.bottomEdgeEnabled) 0.52f else 0.22f),
                            title = if (settings.bottomEdgeEnabled) t("底部三段", "Bottom 3-Zone") else t("底部", "Bottom"),
                            subtitle =
                                if (settings.bottomEdgeEnabled) {
                                    t("已启 $activeBottomZones/3 段", "$activeBottomZones/3 active")
                                } else {
                                    t("未启用", "Off")
                                },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewModeLabel(
    color: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(10.dp)
                        .background(color, RoundedCornerShape(3.dp)),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
    }
}

private fun edgeRangeRatios(
    settings: SettingsState,
    isLeft: Boolean,
): Pair<Float, Float> {
    val (rawStart, rawEnd) =
        if (settings.independentEdgeRegions) {
            if (isLeft) {
                settings.leftTriggerStartPercent to settings.leftTriggerEndPercent
            } else {
                settings.rightTriggerStartPercent to settings.rightTriggerEndPercent
            }
        } else {
            settings.triggerRegionStartPercent to settings.triggerRegionEndPercent
        }
    val start = minOf(rawStart, rawEnd).coerceIn(0, 100) / 100f
    val end = maxOf(rawStart, rawEnd).coerceIn(0, 100) / 100f
    return start to end
}
