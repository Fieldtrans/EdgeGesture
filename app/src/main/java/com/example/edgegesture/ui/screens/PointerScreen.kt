package com.example.edgegesture.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.GlideSelect
import com.example.edgegesture.ui.components.HexColorInputRow
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.components.formatHexRgb
import com.example.edgegesture.ui.components.isLargeFontLayout
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.drawArrow
import com.example.edgegesture.ui.utils.pointerDwellModeLabel
import com.example.edgegesture.ui.utils.t
import java.util.Locale

private enum class PointerSubPage {
    Line,
    Tracker,
    Appearance,
}

@Composable
fun PointerPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    bottomSpacing: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    var subPage by remember {
        mutableStateOf(
            if (settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                PointerSubPage.Tracker
            } else {
                PointerSubPage.Line
            },
        )
    }

    LaunchedEffect(settings.pointerControlStyle) {
        if (subPage != PointerSubPage.Appearance) {
            subPage =
                if (settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                    PointerSubPage.Tracker
                } else {
                    PointerSubPage.Line
                }
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PointerPreview(settings)

        LazyColumn(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            contentPadding = PaddingValues(bottom = bottomSpacing),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "style_selector") {
                val options =
                    listOf(
                        SegmentedOption(PointerSubPage.Line, t("直线", "Line"), Icons.Rounded.NorthWest),
                        SegmentedOption(PointerSubPage.Tracker, t("摇杆", "Tracker"), Icons.Rounded.RadioButtonChecked),
                        SegmentedOption(PointerSubPage.Appearance, t("外观", "Style"), Icons.Rounded.Palette),
                    )
                SlidingSegmentedControl(
                    options = options,
                    selectedValue = subPage,
                    onSelect = { page ->
                        subPage = page
                        when (page) {
                            PointerSubPage.Line ->
                                onSettingsChange(settings.copy(pointerControlStyle = GestureConfig.POINTER_STYLE_LINE_ARROW))
                            PointerSubPage.Tracker ->
                                onSettingsChange(settings.copy(pointerControlStyle = GestureConfig.POINTER_STYLE_TRACKER_CURSOR))
                            PointerSubPage.Appearance -> Unit
                        }
                    },
                )
            }

            item(key = "style_settings") {
                Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    when (subPage) {
                        PointerSubPage.Line -> LinePointerPage(settings, onSettingsChange)
                        PointerSubPage.Tracker -> TrackerPointerPage(settings, onSettingsChange)
                        PointerSubPage.Appearance -> AppearancePage(settings, onSettingsChange)
                    }
                }
            }
        }
    }
}

@Composable
private fun LinePointerPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    SettingsSection(t("直线箭头", "Line Arrow"), Icons.Rounded.NorthWest) {
        SettingSlider(
            title = t("速度 / 灵敏度", "Speed / Sensitivity"),
            valueText = "${settings.pointerSensitivity}%",
            description = t("线性移动倍率，不随快速滑动额外放大。", "Linear movement multiplier without fast-swipe acceleration."),
            value = settings.pointerSensitivity,
            defaultValue = GestureConfig.DEFAULT_POINTER_SENSITIVITY,
            range = 40..180,
            onValueChange = { onSettingsChange(settings.copy(pointerSensitivity = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("最大速度", "Max Speed"),
            valueText = t("${settings.pointerMaxSpeed}%屏高/秒", "${settings.pointerMaxSpeed}% screen/s"),
            description = t("线性映射倍率上限，越高同样拇指位移会走得越远。", "Linear mapping scale; higher values move farther for the same thumb travel."),
            value = settings.pointerMaxSpeed,
            defaultValue = GestureConfig.DEFAULT_POINTER_MAX_SPEED,
            range = 40..500,
            onValueChange = { onSettingsChange(settings.copy(pointerMaxSpeed = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("取消圆半径", "Cancel Circle Radius"),
            valueText = "${settings.pointerRadiusDp}dp",
            description = t("指针在这个圆内松手会取消点击。", "Release inside this circle cancels the tap."),
            value = settings.pointerRadiusDp,
            defaultValue = GestureConfig.DEFAULT_POINTER_RADIUS_DP,
            range = 48..320,
            onValueChange = { onSettingsChange(settings.copy(pointerRadiusDp = it)) },
        )
    }

    ExpandableSettingsSection(
        title = t("高级微调", "Advanced Fine-Tuning"),
        subtitle = t("点击面积、自动取消、平滑度与边界留白", "Touch area, auto-cancel, smoothing & margin"),
    ) {
        SettingSlider(
            title = t("点击区域", "Touch Area"),
            valueText = "${settings.pointerTouchAreaDp}dp",
            description = t("箭头松手点击时的模拟接触面积，最低可调到 1dp。", "Simulated contact area used when releasing the arrow, down to 1dp."),
            value = settings.pointerTouchAreaDp,
            defaultValue = GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP,
            range = GestureConfig.POINTER_TOUCH_AREA_MIN_DP..GestureConfig.POINTER_TOUCH_AREA_MAX_DP,
            onValueChange = { onSettingsChange(settings.copy(pointerTouchAreaDp = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("自动取消时间", "Auto Cancel Time"),
            valueText = t("${settings.timeoutSeconds}秒", "${settings.timeoutSeconds}s"),
            description = t("定位太久会自动取消，避免指针一直停留。", "Cancels after a long hold so the pointer does not stay on screen."),
            value = settings.timeoutSeconds,
            defaultValue = GestureConfig.DEFAULT_POINTER_TIMEOUT_MS / 1000,
            range = 2..10,
            onValueChange = { onSettingsChange(settings.copy(pointerTimeoutMs = it * 1000)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("平滑度", "Smoothing"),
            valueText = "${settings.pointerSmoothing}%",
            description = t("越高越稳，越低越跟手。", "Higher is steadier; lower follows faster."),
            value = settings.pointerSmoothing,
            defaultValue = GestureConfig.DEFAULT_POINTER_SMOOTHING,
            range = 5..90,
            onValueChange = { onSettingsChange(settings.copy(pointerSmoothing = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("边界留白", "Edge Margin"),
            valueText = "${settings.pointerMarginDp}dp",
            description = t("指针离屏幕边缘的最小距离。", "Minimum distance between the pointer and screen edges."),
            value = settings.pointerMarginDp,
            defaultValue = GestureConfig.DEFAULT_POINTER_MARGIN_DP,
            range = 0..48,
            onValueChange = { onSettingsChange(settings.copy(pointerMarginDp = it)) },
        )
    }

    AdvancedPointerActionsSection(settings, onSettingsChange)
}

@Composable
private fun TrackerPointerPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    SettingsSection(t("摇杆光标", "Tracker Cursor"), Icons.Rounded.RadioButtonChecked) {
        SettingSlider(
            title = t("摇杆灵敏度", "Tracker Sensitivity"),
            valueText = "${settings.trackerSensitivity}%",
            description = t("摇杆移动到光标移动的比例。", "Ratio between tracker movement and cursor movement."),
            value = settings.trackerSensitivity,
            defaultValue = GestureConfig.DEFAULT_TRACKER_SENSITIVITY,
            range = 40..220,
            onValueChange = { onSettingsChange(settings.copy(trackerSensitivity = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("摇杆最大速度", "Tracker Max Speed"),
            valueText = t("${settings.trackerMaxSpeed}%屏高/秒", "${settings.trackerMaxSpeed}% screen/s"),
            description = t("限制摇杆模式的光标速度。", "Limits cursor speed in tracker mode."),
            value = settings.trackerMaxSpeed,
            defaultValue = GestureConfig.DEFAULT_TRACKER_MAX_SPEED,
            range = 40..500,
            onValueChange = { onSettingsChange(settings.copy(trackerMaxSpeed = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("取消圆半径", "Cancel Circle Radius"),
            valueText = "${settings.pointerRadiusDp}dp",
            description = t("光标在这个圆内松手会取消点击。", "Release inside this circle cancels the tap."),
            value = settings.pointerRadiusDp,
            defaultValue = GestureConfig.DEFAULT_POINTER_RADIUS_DP,
            range = 48..320,
            onValueChange = { onSettingsChange(settings.copy(pointerRadiusDp = it)) },
        )
    }

    ExpandableSettingsSection(
        title = t("高级微调", "Advanced Fine-Tuning"),
        subtitle = t("光标尺寸、圆球大小、自动取消与平滑度", "Cursor size, ball size, auto-cancel & smoothing"),
    ) {
        SettingSlider(
            title = t("光标圆大小", "Cursor Size"),
            valueText = "${settings.trackerCursorDp}dp",
            description = t("松手点击光标圆中心。", "Release taps the center of the cursor circle."),
            value = settings.trackerCursorDp,
            defaultValue = GestureConfig.DEFAULT_TRACKER_CURSOR_DP,
            range = 8..56,
            onValueChange = { onSettingsChange(settings.copy(trackerCursorDp = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("摇杆圆球大小", "Tracker Ball Size"),
            valueText = "${settings.trackerBallDp}dp",
            description = t("手指附近显示的摇杆中心点。", "Size of the tracker center shown near your finger."),
            value = settings.trackerBallDp,
            defaultValue = GestureConfig.DEFAULT_TRACKER_BALL_DP,
            range = 4..32,
            onValueChange = { onSettingsChange(settings.copy(trackerBallDp = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("自动取消时间", "Auto Cancel Time"),
            valueText = t("${settings.timeoutSeconds}秒", "${settings.timeoutSeconds}s"),
            description = t("定位太久会自动取消，避免指针一直停留。", "Cancels after a long hold so the pointer does not stay on screen."),
            value = settings.timeoutSeconds,
            defaultValue = GestureConfig.DEFAULT_POINTER_TIMEOUT_MS / 1000,
            range = 2..10,
            onValueChange = { onSettingsChange(settings.copy(pointerTimeoutMs = it * 1000)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("摇杆平滑度", "Tracker Smoothing"),
            valueText = "${settings.trackerSmoothing}%",
            description = t("越高越稳，越低越跟手。", "Higher is steadier; lower follows faster."),
            value = settings.trackerSmoothing,
            defaultValue = GestureConfig.DEFAULT_TRACKER_SMOOTHING,
            range = 5..90,
            onValueChange = { onSettingsChange(settings.copy(trackerSmoothing = it)) },
        )
    }

    AdvancedPointerActionsSection(settings, onSettingsChange)
}

@Composable
private fun AdvancedPointerActionsSection(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val dwellOptions =
        GestureConfig.pointerDwellModes.map { mode ->
            GlideOption(
                value = mode,
                label = pointerDwellModeLabel(mode),
            )
        }

    val largeFont = isLargeFontLayout()
    SettingsSection(t("单手进阶操作", "Advanced Pointer Actions"), Icons.Rounded.TouchApp) {
        if (largeFont) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = t("悬停触发模式", "Dwell Action"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            t(
                                "指针停顿蓄力后松手可触发长按或拖拽。",
                                "Pause to charge, then release to long press or drag.",
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                GlideSelect(
                    options = dwellOptions,
                    selectedValue = settings.pointerDwellMode,
                    onSelect = { mode -> onSettingsChange(settings.copy(pointerDwellMode = mode)) },
                    showTags = false,
                    menuWidth = 240.dp,
                    alignEnd = false,
                    modifier = Modifier.fillMaxWidth(),
                )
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = t("悬停触发模式", "Dwell Action"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            t(
                                "指针停顿蓄力后松手可触发长按或拖拽。",
                                "Pause to charge, then release to long press or drag.",
                            ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                GlideSelect(
                    options = dwellOptions,
                    selectedValue = settings.pointerDwellMode,
                    onSelect = { mode -> onSettingsChange(settings.copy(pointerDwellMode = mode)) },
                    showTags = false,
                    menuWidth = 220.dp,
                    alignEnd = true,
                )
            }
        }

        if (settings.pointerDwellMode != GestureConfig.POINTER_DWELL_OFF) {
            SettingsDivider()
            SettingSlider(
                title = t("悬停蓄力时间", "Dwell Hold Time"),
                valueText = "${settings.pointerDwellMs}ms",
                description = t("停顿多久后蓄满并进入长按状态。", "How long to hold still before arming long press."),
                value = settings.pointerDwellMs,
                defaultValue = GestureConfig.DEFAULT_POINTER_DWELL_MS,
                range = GestureConfig.POINTER_DWELL_MIN_MS..GestureConfig.POINTER_DWELL_MAX_MS,
                onValueChange = { onSettingsChange(settings.copy(pointerDwellMs = it)) },
            )
        }
    }
}

@Composable
private fun AppearancePage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val presetColors =
        remember {
            listOf(
                Triple(46, 125, 50) to ("绿色" to "Green"),
                Triple(0, 172, 193) to ("青色" to "Cyan"),
                Triple(30, 136, 229) to ("蓝色" to "Blue"),
                Triple(251, 140, 0) to ("橙色" to "Orange"),
                Triple(229, 57, 53) to ("红色" to "Red"),
                Triple(142, 36, 170) to ("紫色" to "Purple"),
            )
        }

    SettingsSection(t("尺寸与透明度", "Size & Opacity"), Icons.Rounded.Palette) {
        SettingSlider(
            title = t("取消圆透明度", "Cancel Circle Opacity"),
            valueText = settings.pointerControlAlpha.toString(),
            description = t("调到 0 就隐藏取消圆。", "Set to 0 to hide the cancel circle."),
            value = settings.pointerControlAlpha,
            defaultValue = GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA,
            range = 0..255,
            onValueChange = { onSettingsChange(settings.copy(pointerControlAlpha = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("箭头大小", "Arrow Size"),
            valueText = "${settings.pointerArrowDp}dp",
            description = t("只影响直线箭头模式。", "Only affects line arrow mode."),
            value = settings.pointerArrowDp,
            defaultValue = GestureConfig.DEFAULT_POINTER_ARROW_DP,
            range = 8..36,
            onValueChange = { onSettingsChange(settings.copy(pointerArrowDp = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("线条粗细", "Line Width"),
            valueText = "${settings.pointerLineDp}dp",
            description = t("只影响直线箭头和摇杆中心点描边。", "Only affects the line arrow and tracker center outline."),
            value = settings.pointerLineDp,
            defaultValue = GestureConfig.DEFAULT_POINTER_LINE_DP,
            range = 1..8,
            onValueChange = { onSettingsChange(settings.copy(pointerLineDp = it)) },
        )
    }

    SettingsSection(t("颜色", "Color"), Icons.Rounded.Palette) {
        ColorSwatch(
            color = settings.pointerColor,
            red = settings.pointerColorRed,
            green = settings.pointerColorGreen,
            blue = settings.pointerColorBlue,
        )
        SettingsDivider()
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            presetColors.forEach { (rgb, labelPair) ->
                val (r, g, b) = rgb
                val isSelected =
                    settings.pointerColorRed == r &&
                        settings.pointerColorGreen == g &&
                        settings.pointerColorBlue == b
                val swatchColor = Color(r, g, b)
                val label = t(labelPair.first, labelPair.second)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = label
                                selected = isSelected
                            }
                            .clickable(role = Role.RadioButton) {
                                if (!isSelected) {
                                    haptics?.click()
                                    onSettingsChange(
                                        settings.copy(
                                            pointerColorRed = r,
                                            pointerColorGreen = g,
                                            pointerColorBlue = b,
                                        ),
                                    )
                                }
                            },
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(34.dp)
                                .border(
                                    width = if (isSelected) 2.5.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .padding(if (isSelected) 3.dp else 0.dp)
                                .background(swatchColor, CircleShape),
                    )
                }
            }
        }
    }

    val hexSubtitle =
        formatHexRgb(
            settings.pointerColorRed,
            settings.pointerColorGreen,
            settings.pointerColorBlue,
        )
    ExpandableSettingsSection(
        title = t("自定义 RGB 调色", "Custom RGB"),
        subtitle = "$hexSubtitle · R ${settings.pointerColorRed} · G ${settings.pointerColorGreen} · B ${settings.pointerColorBlue}",
    ) {
        HexColorInputRow(
            red = settings.pointerColorRed,
            green = settings.pointerColorGreen,
            blue = settings.pointerColorBlue,
            onColorChange = { r, g, b ->
                onSettingsChange(
                    settings.copy(
                        pointerColorRed = r,
                        pointerColorGreen = g,
                        pointerColorBlue = b,
                    ),
                )
            },
        )
        SettingsDivider()
        SettingSlider(
            title = t("红色", "Red"),
            valueText = settings.pointerColorRed.toString(),
            description = null,
            value = settings.pointerColorRed,
            defaultValue = GestureConfig.DEFAULT_POINTER_COLOR_RED,
            range = 0..255,
            onValueChange = { onSettingsChange(settings.copy(pointerColorRed = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("绿色", "Green"),
            valueText = settings.pointerColorGreen.toString(),
            description = null,
            value = settings.pointerColorGreen,
            defaultValue = GestureConfig.DEFAULT_POINTER_COLOR_GREEN,
            range = 0..255,
            onValueChange = { onSettingsChange(settings.copy(pointerColorGreen = it)) },
        )
        SettingsDivider()
        SettingSlider(
            title = t("蓝色", "Blue"),
            valueText = settings.pointerColorBlue.toString(),
            description = null,
            value = settings.pointerColorBlue,
            defaultValue = GestureConfig.DEFAULT_POINTER_COLOR_BLUE,
            range = 0..255,
            onValueChange = { onSettingsChange(settings.copy(pointerColorBlue = it)) },
        )
    }
}

@Composable
fun PointerPreview(settings: SettingsState) {
    SettingsSection(t("动态预览", "Live Preview"), Icons.Rounded.Palette) {
        val color = settings.pointerColor
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(20.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
        ) {
            Canvas(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .padding(10.dp),
            ) {
                val stroke = Stroke(width = settings.pointerLineDp.dp.toPx(), cap = StrokeCap.Round)
                val anchor = Offset(size.width * 0.72f, size.height * 0.62f)
                val cancelRadius =
                    settings.pointerRadiusDp.dp.toPx()
                        .coerceAtMost(size.height * 0.32f)
                        .coerceAtMost(size.width * 0.22f)
                val cancelAlpha = settings.pointerControlAlpha.coerceIn(0, 255) / 255f

                if (cancelAlpha > 0f) {
                    drawCircle(
                        color = color.copy(alpha = cancelAlpha),
                        radius = cancelRadius,
                        center = anchor,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawCircle(
                        color = color.copy(alpha = cancelAlpha * 0.24f),
                        radius = cancelRadius,
                        center = anchor,
                    )
                }

                if (settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                    val cursor = Offset(size.width * 0.32f, size.height * 0.30f)
                    drawCircle(
                        color = color,
                        radius = (settings.trackerBallDp.dp.toPx() / 2f).coerceAtLeast(3.dp.toPx()),
                        center = anchor,
                    )
                    drawLine(
                        color = color.copy(alpha = 0.45f),
                        start = anchor,
                        end = cursor,
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(
                        color = color.copy(alpha = 0.20f),
                        radius = settings.trackerCursorDp.dp.toPx() / 2f,
                        center = cursor,
                    )
                    drawCircle(
                        color = color,
                        radius = settings.trackerCursorDp.dp.toPx() / 2f,
                        center = cursor,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                } else {
                    val end = Offset(size.width * 0.28f, size.height * 0.24f)
                    drawCircle(
                        color = color,
                        radius = 3.dp.toPx(),
                        center = anchor,
                    )
                    drawArrow(anchor, end, settings.pointerArrowDp.dp.toPx(), color, stroke)
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(
    color: Color,
    red: Int,
    green: Int,
    blue: Int,
) {
    val hex =
        String.format(
            Locale.ROOT,
            "#%02X%02X%02X",
            red.coerceIn(0, 255),
            green.coerceIn(0, 255),
            blue.coerceIn(0, 255),
        )
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(34.dp)
                    .background(color, CircleShape),
        )
        Text(
            text = t("当前指针颜色", "Current Pointer Color"),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = hex,
            style =
                MaterialTheme.typography.labelLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
