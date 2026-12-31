package com.example.edgegesture.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ACTION_PIE_MENU
import com.example.edgegesture.ACTION_SUB_GESTURE
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.PIE_SYSTEM_ACTIONS
import com.example.edgegesture.PieGeometry
import com.example.edgegesture.PieMenuConfig
import com.example.edgegesture.PieSlot
import com.example.edgegesture.SUB_GESTURE_SYSTEM_ACTIONS
import com.example.edgegesture.ShellCommandPreset
import com.example.edgegesture.SubGestureConfig
import com.example.edgegesture.SubGestureDirection
import com.example.edgegesture.appAction
import com.example.edgegesture.automation.AutomationStore
import com.example.edgegesture.automation.AutomationTask
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.drawLiquidGlassOrb
import com.example.edgegesture.drawLiquidGlassPill
import com.example.edgegesture.drawSystemActionVectorIcon
import com.example.edgegesture.extractAppPackage
import com.example.edgegesture.isAppAction
import com.example.edgegesture.ui.components.ExpandableSettingsSection
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.components.GlideSelect
import com.example.edgegesture.ui.components.HexColorInputRow
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingSlider
import com.example.edgegesture.ui.components.SettingSwitch
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SettingsSection
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.components.isLargeFontLayout
import com.example.edgegesture.ui.components.physicalPressSurface
import com.example.edgegesture.ui.components.rememberPhysicalPressState
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.actionLabel
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor

private const val PICK_APP_SENTINEL = "__edge_gesture_pick_app__"
private const val UNBOUND_TASK_SENTINEL = "__edge_gesture_unbound_task__"
private const val UNBOUND_SHELL_SENTINEL = "__edge_gesture_unbound_shell__"
private const val MIN_ALPHA_PERCENT = 25
private const val MAX_ALPHA_PERCENT = 100
private const val COLOR_RGB_MASK = 0x00FFFFFF

private enum class PieSlotCategory {
    SYSTEM,
    APP,
    AUTOMATION,
    SHELL,
}

private enum class RgbTarget {
    BACKGROUND,
    HIGHLIGHT,
}

private data class ColorPreset(
    val colorInt: Int,
    val nameZh: String,
    val nameEn: String,
)

private data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val iconBitmap: ImageBitmap?,
)

private data class ResolvedAppPreview(
    val label: String,
    val icon: Bitmap?,
)

private val PIE_BG_PRESETS =
    listOf(
        ColorPreset(0xFFE4E9E4.toInt(), "M3 浅雾绿", "M3 Sage Surface"),
        ColorPreset(0xFF262B27.toInt(), "M3 深墨绿", "M3 Dark Sage"),
        ColorPreset(0xFFD3E3FD.toInt(), "M3 云朵蓝", "M3 Blue Surface"),
        ColorPreset(0xFFEADDFF.toInt(), "M3 丁香紫", "M3 Violet Surface"),
        ColorPreset(0xFFFFD8E4.toInt(), "M3 蔷薇粉", "M3 Rose Surface"),
        ColorPreset(0xFF1F1F1F.toInt(), "M3 深炭灰", "M3 Dark Neutral"),
    )

private val PIE_HIGHLIGHT_PRESETS =
    listOf(
        ColorPreset(0xFF146C43.toInt(), "M3 鼠尾草", "M3 Sage"),
        ColorPreset(0xFF0B57D0.toInt(), "M3 谷歌蓝", "M3 Google Blue"),
        ColorPreset(0xFF006A6A.toInt(), "M3 青碧色", "M3 Teal"),
        ColorPreset(0xFF6750A4.toInt(), "M3 紫罗兰", "M3 Purple"),
        ColorPreset(0xFF984716.toInt(), "M3 陶土橙", "M3 Terracotta"),
        ColorPreset(0xFF984061.toInt(), "M3 玫瑰红", "M3 Rose"),
    )

@Composable
fun PieMenuBannerCard(
    pieConfig: PieMenuConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val clean = remember(pieConfig) { pieConfig.sanitized() }
    val alphaPercent = alphaToPercent(clean.panelAlpha)
    val pressState = rememberPhysicalPressState()
    val cardShape = RoundedCornerShape(24.dp)

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier =
            modifier
                .fillMaxWidth()
                .physicalPressSurface(
                    state = pressState,
                    shape = cardShape,
                    discColor = MaterialTheme.colorScheme.secondary,
                    onPressDown = { haptics?.press() },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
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
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.PieChart,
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
                    text = t("Pie 扇形菜单", "Pie Menu"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text =
                        t(
                            "${clean.slots.size} 槽位 · 不透明度 $alphaPercent%",
                            "${clean.slots.size} slots · $alphaPercent% opacity",
                        ),
                    style =
                        MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Live 2-dot swatch reflecting EdgeGesture M3 Sage or custom Pie colors
            val isDark = isSystemInDarkTheme()
            val dotSurfaceColor =
                if (clean.useDynamicM3) {
                    Color(if (isDark) 0xFF1B211D.toInt() else 0xFFF0F5F0.toInt())
                } else {
                    Color(clean.backgroundColor)
                }
            val dotHighlightColor =
                if (clean.useDynamicM3) {
                    Color(if (isDark) 0xFF7DD8A4.toInt() else 0xFF146C43.toInt())
                } else {
                    Color(clean.highlightColor)
                }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(dotSurfaceColor),
                    )
                    Box(
                        modifier =
                            Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(dotHighlightColor),
                    )
                }
            }

            Icon(
                imageVector = Icons.Rounded.ArrowOutward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun PieMenuPage(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val config = remember(settings.pieMenuConfig) { settings.pieMenuConfig.sanitized() }
    var selectedSlotIndex by remember { mutableIntStateOf(0) }
    val safeSelectedIndex = selectedSlotIndex.coerceIn(0, config.slots.lastIndex)
    val selectedSlot = config.slots[safeSelectedIndex]

    var automationTasks by remember { mutableStateOf<List<AutomationTask>>(emptyList()) }
    LaunchedEffect(context) {
        automationTasks =
            withContext(Dispatchers.IO) {
                runCatching { AutomationStore.tasks(AutomationStore.read(context)) }.getOrDefault(emptyList())
            }
    }

    val boundAppPackages =
        remember(config.slots) {
            config.slots.mapNotNull { extractAppPackage(it.action) }.distinct().sorted()
        }
    var resolvedApps by remember { mutableStateOf<Map<String, ResolvedAppPreview>>(emptyMap()) }
    LaunchedEffect(context, boundAppPackages) {
        resolvedApps =
            if (boundAppPackages.isEmpty()) {
                emptyMap()
            } else {
                withContext(Dispatchers.IO) {
                    resolveAppPreviews(context, boundAppPackages)
                }
            }
    }
    val resolvedAppLabels =
        remember(resolvedApps) {
            resolvedApps.mapValues { it.value.label }
        }

    var activeCategory by remember(safeSelectedIndex) {
        mutableStateOf(inferSlotCategory(selectedSlot.action))
    }
    LaunchedEffect(selectedSlot.action) {
        val inferred = inferSlotCategory(selectedSlot.action)
        if (inferred != PieSlotCategory.SYSTEM ||
            (
                activeCategory != PieSlotCategory.APP &&
                    activeCategory != PieSlotCategory.AUTOMATION &&
                    activeCategory != PieSlotCategory.SHELL
            )
        ) {
            activeCategory = inferred
        }
    }

    var showAppPicker by remember { mutableStateOf(false) }
    var rgbTarget by remember { mutableStateOf(RgbTarget.BACKGROUND) }

    fun updateConfig(transform: (PieMenuConfig) -> PieMenuConfig) {
        onSettingsChange(settings.copy(pieMenuConfig = transform(config).sanitized()))
    }

    val selectedDisplayLabel =
        resolveDisplayLabel(
            action = selectedSlot.action,
            slotLabel = selectedSlot.label,
            automationTasks = automationTasks,
            shellCommands = settings.shellCommands,
            resolvedAppLabels = resolvedAppLabels,
        )
    val alphaPercent = alphaToPercent(config.panelAlpha)
    val largeFont = isLargeFontLayout()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Unified PinCluster WYSIWYG Interactive Pie Stage + Spacious Slot Editor
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                val stageHeaderTitle: @Composable (Modifier) -> Unit = { titleMod ->
                    Column(
                        modifier = titleMod,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val isDark = isSystemInDarkTheme()
                            Box(
                                modifier =
                                    Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (config.useDynamicM3) {
                                                Color(if (isDark) 0xFF7DD8A4.toInt() else 0xFF146C43.toInt())
                                            } else {
                                                Color(config.highlightColor)
                                            },
                                        ),
                            )
                            Text(
                                text =
                                    t(
                                        "槽位 #${safeSelectedIndex + 1} · $selectedDisplayLabel",
                                        "Slot #${safeSelectedIndex + 1} · $selectedDisplayLabel",
                                    ),
                                style =
                                    MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = t("点选或滑动圆点切换编辑槽位", "Tap or slide across pins to edit"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val slotStepper: @Composable () -> Unit = {
                    CompactSlotStepper(
                        count = config.slots.size,
                        onDecrease = {
                            if (config.slots.size > PieMenuConfig.MIN_SLOTS) {
                                haptics?.click()
                                val nextSlots = config.slots.dropLast(1)
                                selectedSlotIndex = safeSelectedIndex.coerceAtMost(nextSlots.lastIndex)
                                updateConfig { it.copy(slots = nextSlots) }
                            }
                        },
                        onIncrease = {
                            if (config.slots.size < PieMenuConfig.MAX_SLOTS) {
                                haptics?.click()
                                val nextSlots = config.slots + PieSlot(GestureConfig.ACTION_NONE)
                                selectedSlotIndex = nextSlots.lastIndex
                                activeCategory = PieSlotCategory.SYSTEM
                                updateConfig { it.copy(slots = nextSlots) }
                            }
                        },
                    )
                }
                if (largeFont) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        stageHeaderTitle(Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            slotStepper()
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        stageHeaderTitle(Modifier.weight(1f))
                        slotStepper()
                    }
                }

                // 1:1 GlassSurface + GlassLens Interactive Stage (with matching floating title capsule)
                PieInteractiveFanStage(
                    config = config,
                    resolvedApps = resolvedApps,
                    selectedIndex = safeSelectedIndex,
                    selectedTitle = selectedDisplayLabel,
                    onSelectSlot = { index ->
                        if (index != selectedSlotIndex) {
                            selectedSlotIndex = index
                            activeCategory = inferSlotCategory(config.slots[index].action)
                        }
                    },
                )

                // Spacious Focused Slot Editor (no squeezed rows or ellipsized labels)
                FocusedSlotEditorBar(
                    slotIndex = safeSelectedIndex,
                    slotCount = config.slots.size,
                    slot = selectedSlot,
                    slotDisplayLabel = selectedDisplayLabel,
                    activeCategory = activeCategory,
                    onCategoryChange = { activeCategory = it },
                    automationTasks = automationTasks,
                    shellCommands = settings.shellCommands,
                    resolvedAppLabels = resolvedAppLabels,
                    onMoveLeft = {
                        if (safeSelectedIndex > 0) {
                            haptics?.click()
                            val nextSlots = config.slots.toMutableList()
                            val item = nextSlots.removeAt(safeSelectedIndex)
                            nextSlots.add(safeSelectedIndex - 1, item)
                            selectedSlotIndex = safeSelectedIndex - 1
                            updateConfig { it.copy(slots = nextSlots) }
                        }
                    },
                    onMoveRight = {
                        if (safeSelectedIndex < config.slots.lastIndex) {
                            haptics?.click()
                            val nextSlots = config.slots.toMutableList()
                            val item = nextSlots.removeAt(safeSelectedIndex)
                            nextSlots.add(safeSelectedIndex + 1, item)
                            selectedSlotIndex = safeSelectedIndex + 1
                            updateConfig { it.copy(slots = nextSlots) }
                        }
                    },
                    onUpdateSlot = { updated ->
                        val nextSlots =
                            config.slots.toMutableList().apply {
                                this[safeSelectedIndex] = updated
                            }
                        updateConfig { it.copy(slots = nextSlots) }
                    },
                    onOpenAppPicker = { showAppPicker = true },
                )
            }
        }

        // 2. Appearance, Size & Opacity Card
        val isDarkTheme = isSystemInDarkTheme()
        SettingsSection(
            title = t("液态玻璃与尺寸", "Liquid Glass & Size"),
            icon = Icons.Rounded.Palette,
        ) {
            SettingSwitch(
                title = t("对齐应用 Material 3 配色", "Match App Material 3 Palette"),
                description = t("与 EdgeGesture 鼠尾草绿主题及深浅模式保持完全一致", "Matches EdgeGesture Sage M3 theme & dark mode"),
                checked = config.useDynamicM3,
                onCheckedChange = { enabled ->
                    updateConfig { it.copy(useDynamicM3 = enabled) }
                },
            )

            SettingsDivider()

            val defaultAlphaPercent = alphaToPercent(PieMenuConfig.DEFAULT_PANEL_ALPHA)
            SettingSlider(
                title = t("玻璃总不透明度", "Glass opacity"),
                valueText = "$alphaPercent%",
                description = t("低值更清透轻盈，高值更偏向浓磨砂玉质感（默认 30%）", "Lower for airy glass, higher for dense frosted jade (default 30%)"),
                value = alphaPercent,
                range = MIN_ALPHA_PERCENT..MAX_ALPHA_PERCENT,
                defaultValue = defaultAlphaPercent,
                onValueChange = { nextPercent ->
                    updateConfig { it.copy(panelAlpha = percentToAlpha(nextPercent)) }
                },
            )

            SettingsDivider()

            SettingSlider(
                title = t("图标底座大小", "Glass base size"),
                valueText = "${config.pinSizeDp} dp",
                description = t("自定义液态玻璃圆形底座直径（默认 64dp）", "Customize circular glass base diameter (default 64dp)"),
                value = config.pinSizeDp,
                range = PieMenuConfig.MIN_PIN_SIZE_DP..PieMenuConfig.MAX_PIN_SIZE_DP,
                defaultValue = PieMenuConfig.DEFAULT_PIN_SIZE_DP,
                onValueChange = { nextSize ->
                    updateConfig { it.copy(pinSizeDp = nextSize) }
                },
            )

            SettingsDivider()

            SettingSlider(
                title = t("扇形展开大小", "Pie spread radius"),
                valueText = "${config.outerRadiusDp} dp",
                description = t("自定义扇形展开半径与各底座间距（默认 190dp）", "Customize overall Pie fan spread radius (default 190dp)"),
                value = config.outerRadiusDp,
                range = PieMenuConfig.MIN_OUTER_RADIUS_DP..PieMenuConfig.MAX_OUTER_RADIUS_DP,
                defaultValue = PieMenuConfig.DEFAULT_OUTER_RADIUS_DP,
                onValueChange = { nextOuter ->
                    updateConfig { it.copy(outerRadiusDp = nextOuter) }
                },
            )

            SettingsDivider()

            ColorPresetRow(
                title = t("玻璃底座着色", "Glass base tint"),
                selectedColorInt =
                    if (config.useDynamicM3) {
                        if (isDarkTheme) 0xFF1B211D.toInt() else 0xFFF0F5F0.toInt()
                    } else {
                        config.backgroundColor
                    },
                presets = PIE_BG_PRESETS,
                onSelectColor = { nextColor ->
                    updateConfig { it.copy(backgroundColor = nextColor, useDynamicM3 = false) }
                },
            )

            SettingsDivider()

            ColorPresetRow(
                title = t("选中透镜强调色", "Active lens accent"),
                selectedColorInt =
                    if (config.useDynamicM3) {
                        if (isDarkTheme) 0xFF7DD8A4.toInt() else 0xFF146C43.toInt()
                    } else {
                        config.highlightColor
                    },
                presets = PIE_HIGHLIGHT_PRESETS,
                onSelectColor = { nextColor ->
                    updateConfig { it.copy(highlightColor = nextColor, useDynamicM3 = false) }
                },
            )
        }

        // 3. Single Progressive Disclosure for Custom RGB & Center Cancel Zone
        val maxInnerRadius =
            minOf(
                PieMenuConfig.MAX_INNER_RADIUS_DP,
                config.outerRadiusDp - PieMenuConfig.MIN_RING_THICKNESS_DP,
            ).coerceAtLeast(PieMenuConfig.MIN_INNER_RADIUS_DP)

        ExpandableSettingsSection(
            title = t("高级配色与取消区", "Advanced RGB & Cancel Zone"),
            subtitle =
                t(
                    "中心取消区 ${config.innerRadiusDp}dp · 色号 & RGB",
                    "Cancel zone ${config.innerRadiusDp}dp · Hex & RGB",
                ),
        ) {
            val activeColor =
                if (rgbTarget == RgbTarget.BACKGROUND) config.backgroundColor else config.highlightColor
            val defaultColor =
                if (rgbTarget == RgbTarget.BACKGROUND) {
                    PieMenuConfig.DEFAULT_BG_COLOR
                } else {
                    PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR
                }
            val currentR = AndroidColor.red(activeColor)
            val currentG = AndroidColor.green(activeColor)
            val currentB = AndroidColor.blue(activeColor)

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SlidingSegmentedControl(
                    options =
                        listOf(
                            SegmentedOption(RgbTarget.BACKGROUND, t("面板背景色", "Background")),
                            SegmentedOption(RgbTarget.HIGHLIGHT, t("高亮强调色", "Highlight")),
                        ),
                    selectedValue = rgbTarget,
                    onSelect = { rgbTarget = it },
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                )

                fun updateRgb(
                    r: Int = currentR,
                    g: Int = currentG,
                    b: Int = currentB,
                ) {
                    val composed = PieMenuConfig.normalizeOpaqueRgb(AndroidColor.rgb(r, g, b))
                    updateConfig {
                        if (rgbTarget == RgbTarget.BACKGROUND) {
                            it.copy(backgroundColor = composed, useDynamicM3 = false)
                        } else {
                            it.copy(highlightColor = composed, useDynamicM3 = false)
                        }
                    }
                }

                HexColorInputRow(
                    red = currentR,
                    green = currentG,
                    blue = currentB,
                    onColorChange = { r, g, b -> updateRgb(r = r, g = g, b = b) },
                )

                SettingSlider(
                    title = t("红 (R)", "Red (R)"),
                    valueText = currentR.toString(),
                    description = null,
                    value = currentR,
                    range = 0..255,
                    defaultValue = AndroidColor.red(defaultColor),
                    onValueChange = { updateRgb(r = it) },
                )
                SettingSlider(
                    title = t("绿 (G)", "Green (G)"),
                    valueText = currentG.toString(),
                    description = null,
                    value = currentG,
                    range = 0..255,
                    defaultValue = AndroidColor.green(defaultColor),
                    onValueChange = { updateRgb(g = it) },
                )
                SettingSlider(
                    title = t("蓝 (B)", "Blue (B)"),
                    valueText = currentB.toString(),
                    description = null,
                    value = currentB,
                    range = 0..255,
                    defaultValue = AndroidColor.blue(defaultColor),
                    onValueChange = { updateRgb(b = it) },
                )

                SettingsDivider()

                SettingSlider(
                    title = t("中心取消区", "Center cancel zone"),
                    valueText = "${config.innerRadiusDp} dp",
                    description = t("手指退回中心圆内松手时不触发动作", "Release inside center to cancel"),
                    value = config.innerRadiusDp.coerceIn(PieMenuConfig.MIN_INNER_RADIUS_DP, maxInnerRadius),
                    range = PieMenuConfig.MIN_INNER_RADIUS_DP..maxInnerRadius,
                    defaultValue = PieMenuConfig.DEFAULT_INNER_RADIUS_DP.coerceAtMost(maxInnerRadius),
                    onValueChange = { nextInner ->
                        updateConfig { it.copy(innerRadiusDp = nextInner) }
                    },
                )
            }
        }
    }

    if (showAppPicker) {
        AppPickerSheet(
            selectedPackage = extractAppPackage(selectedSlot.action),
            onSelectApp = { pkg, label ->
                val nextSlots =
                    config.slots.toMutableList().apply {
                        this[safeSelectedIndex] = PieSlot(action = appAction(pkg), label = label)
                    }
                updateConfig { it.copy(slots = nextSlots) }
                activeCategory = PieSlotCategory.APP
                showAppPicker = false
            },
            onDismiss = { showAppPicker = false },
        )
    }
}

@Composable
fun SubGestureEditorSection(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    automationTasks: List<AutomationTask>,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val subConfig = remember(settings.subGestureConfig) { settings.subGestureConfig.sanitized() }
    var pickingDirection by remember { mutableStateOf<SubGestureDirection?>(null) }
    var selectedEdgeScope by remember { mutableStateOf(SubGestureConfig.SCOPE_GLOBAL) }
    var selectedSideZone by remember { mutableStateOf("all") }
    var selectedBottomZone by remember { mutableStateOf("left") }

    val effectiveEdgeScope =
        if (selectedEdgeScope == GestureConfig.EDGE_BOTTOM && !settings.bottomEdgeEnabled) {
            SubGestureConfig.SCOPE_GLOBAL
        } else {
            selectedEdgeScope
        }
    val activeScopeKey =
        when (effectiveEdgeScope) {
            SubGestureConfig.SCOPE_GLOBAL -> SubGestureConfig.SCOPE_GLOBAL
            GestureConfig.EDGE_BOTTOM -> SubGestureConfig.zoneScopeKey(GestureConfig.EDGE_BOTTOM, selectedBottomZone)
            else ->
                if (selectedSideZone == "all") {
                    effectiveEdgeScope
                } else {
                    SubGestureConfig.zoneScopeKey(effectiveEdgeScope, selectedSideZone)
                }
        }
    val activeDirections = remember(subConfig, activeScopeKey) { subConfig.directionsForScope(activeScopeKey) }
    val isCustomScope = activeScopeKey != SubGestureConfig.SCOPE_GLOBAL
    val hasActiveOverride = isCustomScope && subConfig.hasOverride(activeScopeKey)

    val isSubGestureBoundAnywhere =
        remember(settings.actionByKey) {
            settings.actionByKey.values.any { it == ACTION_SUB_GESTURE }
        }
    val activeDirectionCount =
        remember(activeDirections) {
            SubGestureDirection.entries.count { activeDirections.actionFor(it) != GestureConfig.ACTION_NONE }
        }
    val customScopeCount = subConfig.overrides.size

    val boundPackages =
        remember(subConfig) {
            buildList {
                SubGestureDirection.entries.forEach { add(subConfig.actionFor(it)) }
                subConfig.overrides.values.forEach { dirs ->
                    SubGestureDirection.entries.forEach { add(dirs.actionFor(it)) }
                }
            }.mapNotNull { extractAppPackage(it) }.distinct().sorted()
        }
    var resolvedAppLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(context, boundPackages) {
        resolvedAppLabels =
            if (boundPackages.isEmpty()) {
                emptyMap()
            } else {
                withContext(Dispatchers.IO) {
                    resolveAppLabels(context, boundPackages)
                }
            }
    }

    fun updateSubConfig(transform: (SubGestureConfig) -> SubGestureConfig) {
        onSettingsChange(settings.copy(subGestureConfig = transform(subConfig).sanitized()))
    }

    fun updateDirectionAction(
        direction: SubGestureDirection,
        action: String,
    ) {
        updateSubConfig { it.withScopeAction(activeScopeKey, direction, action) }
    }

    val upLabel =
        resolveDisplayLabel(
            activeDirections.upAction,
            "",
            automationTasks,
            settings.shellCommands,
            resolvedAppLabels,
        )
    val downLabel =
        resolveDisplayLabel(
            activeDirections.downAction,
            "",
            automationTasks,
            settings.shellCommands,
            resolvedAppLabels,
        )
    val inwardLabel =
        resolveDisplayLabel(
            activeDirections.inwardAction,
            "",
            automationTasks,
            settings.shellCommands,
            resolvedAppLabels,
        )
    val outwardLabel =
        resolveDisplayLabel(
            activeDirections.outwardAction,
            "",
            automationTasks,
            settings.shellCommands,
            resolvedAppLabels,
        )

    val baseSystemOptions =
        SUB_GESTURE_SYSTEM_ACTIONS.map { action ->
            GlideOption(
                value = action,
                label = actionLabel(action),
                tag =
                    when (action) {
                        ACTION_PIE_MENU -> "Pie"
                        GestureConfig.ACTION_ONE_HAND_TAP -> t("指针", "Ptr")
                        else -> null
                    },
            )
        }
    val taskOptions =
        automationTasks.map { task ->
            GlideOption(
                value = GestureConfig.automationTaskAction(task.id),
                label = task.name.ifBlank { t("自动化任务", "Automation task") },
                tag = t("任务", "Task"),
            )
        }
    val shellOptions =
        settings.shellCommands.map { cmd ->
            GlideOption(
                value = GestureConfig.shellCommandAction(cmd.id),
                label = cmd.name,
                tag = if (cmd.useRoot) "SU" else "Shell",
                icon = Icons.Rounded.Terminal,
            )
        }
    val pickAppOption =
        GlideOption(
            value = PICK_APP_SENTINEL,
            label = t("选择应用…", "Choose app…"),
            tag = "App",
            icon = Icons.Rounded.Apps,
        )

    @Composable
    fun buildDirectionOptions(currentAction: String): List<GlideOption<String>> {
        val currentAppPkg = extractAppPackage(currentAction)
        return buildList {
            if (currentAppPkg != null) {
                val appTitle =
                    resolvedAppLabels[currentAppPkg]
                        ?: currentAppPkg.substringAfterLast('.').ifEmpty { currentAppPkg }
                add(
                    GlideOption(
                        value = currentAction,
                        label = appTitle,
                        tag = "App",
                        icon = Icons.Rounded.Android,
                    ),
                )
            }
            addAll(baseSystemOptions)
            addAll(taskOptions)
            addAll(shellOptions)
            add(pickAppOption)
        }
    }

    val overrideSummaryZh = if (customScopeCount > 0) " · $customScopeCount 个独立分区" else ""
    val overrideSummaryEn = if (customScopeCount > 0) " · $customScopeCount custom" else ""
    val subtitle =
        t(
            "已配 $activeDirectionCount/4$overrideSummaryZh · 大小 ${subConfig.hudScalePercent}% · 距离 ${subConfig.stepDistanceDp}dp",
            "$activeDirectionCount/4 turns$overrideSummaryEn · ${subConfig.hudScalePercent}% · ${subConfig.stepDistanceDp}dp",
        )

    val edgeScopeOptions =
        buildList {
            add(SegmentedOption(SubGestureConfig.SCOPE_GLOBAL, t("默认", "Default")))
            add(SegmentedOption(SubGestureConfig.SCOPE_LEFT, t("左侧", "Left")))
            add(SegmentedOption(SubGestureConfig.SCOPE_RIGHT, t("右侧", "Right")))
            if (settings.bottomEdgeEnabled) {
                add(SegmentedOption(GestureConfig.EDGE_BOTTOM, t("底部", "Bottom")))
            }
        }
    val parentKey = SubGestureConfig.parentScopeKey(activeScopeKey)
    val inheritsFromParentEdge = parentKey != null && subConfig.hasOverride(parentKey)
    val inheritedFromLabel =
        when {
            inheritsFromParentEdge && parentKey == SubGestureConfig.SCOPE_LEFT -> t("左侧整边", "Left edge")
            inheritsFromParentEdge && parentKey == SubGestureConfig.SCOPE_RIGHT -> t("右侧整边", "Right edge")
            else -> t("通用默认", "Default")
        }

    ExpandableSettingsSection(
        title = t("子手势（二段转向）", "Sub-Gestures (2-Stage)"),
        subtitle = subtitle,
        initiallyExpanded = isSubGestureBoundAnywhere,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SlidingSegmentedControl(
                    options = edgeScopeOptions,
                    selectedValue = effectiveEdgeScope,
                    onSelect = { selectedEdgeScope = it },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (effectiveEdgeScope == SubGestureConfig.SCOPE_LEFT || effectiveEdgeScope == SubGestureConfig.SCOPE_RIGHT) {
                    SlidingSegmentedControl(
                        options =
                            listOf(
                                SegmentedOption("all", t("整边", "Full")),
                                SegmentedOption("top", t("上段", "Top")),
                                SegmentedOption("mid", t("中段", "Mid")),
                                SegmentedOption("bottom", t("下段", "Bottom")),
                            ),
                        selectedValue = selectedSideZone,
                        onSelect = { selectedSideZone = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (effectiveEdgeScope == GestureConfig.EDGE_BOTTOM) {
                    SlidingSegmentedControl(
                        options =
                            listOf(
                                SegmentedOption("left", t("下左", "B-Left")),
                                SegmentedOption("mid", t("下中", "B-Mid")),
                                SegmentedOption("right", t("下右", "B-Right")),
                            ),
                        selectedValue = selectedBottomZone,
                        onSelect = { selectedBottomZone = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (isCustomScope) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text =
                                if (hasActiveOverride) {
                                    t("当前分区已启用独立转向配置", "Custom turns active for this zone")
                                } else {
                                    t(
                                        "当前继承自「$inheritedFromLabel」，修改任意方向即独立生效",
                                        "Inherits $inheritedFromLabel · edit any turn to customize",
                                    )
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                if (hasActiveOverride) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            modifier = Modifier.weight(1f),
                        )
                        if (hasActiveOverride) {
                            TextButton(
                                onClick = {
                                    haptics?.click()
                                    updateSubConfig { it.clearOverride(activeScopeKey) }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    text = t("恢复继承", "Reset"),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }

            SettingsDivider()

            SubGestureCompassPreview(
                upLabel = upLabel,
                downLabel = downLabel,
                inwardLabel = inwardLabel,
                outwardLabel = outwardLabel,
                upActive = activeDirections.upAction != GestureConfig.ACTION_NONE,
                downActive = activeDirections.downAction != GestureConfig.ACTION_NONE,
                inwardActive = activeDirections.inwardAction != GestureConfig.ACTION_NONE,
                outwardActive = activeDirections.outwardAction != GestureConfig.ACTION_NONE,
            )

            SettingsDivider()

            SubGestureDirectionRow(
                title = t("上滑", "Swipe Up"),
                icon = Icons.Rounded.ArrowUpward,
                selectedAction = activeDirections.upAction,
                options = buildDirectionOptions(activeDirections.upAction),
                onSelect = { value ->
                    if (value == PICK_APP_SENTINEL) {
                        pickingDirection = SubGestureDirection.UP
                    } else {
                        updateDirectionAction(SubGestureDirection.UP, value)
                    }
                },
            )
            SettingsDivider()
            SubGestureDirectionRow(
                title = t("下滑", "Swipe Down"),
                icon = Icons.Rounded.ArrowDownward,
                selectedAction = activeDirections.downAction,
                options = buildDirectionOptions(activeDirections.downAction),
                onSelect = { value ->
                    if (value == PICK_APP_SENTINEL) {
                        pickingDirection = SubGestureDirection.DOWN
                    } else {
                        updateDirectionAction(SubGestureDirection.DOWN, value)
                    }
                },
            )
            SettingsDivider()
            SubGestureDirectionRow(
                title = t("内滑（向屏幕内）", "Swipe Inward"),
                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                selectedAction = activeDirections.inwardAction,
                options = buildDirectionOptions(activeDirections.inwardAction),
                onSelect = { value ->
                    if (value == PICK_APP_SENTINEL) {
                        pickingDirection = SubGestureDirection.INWARD
                    } else {
                        updateDirectionAction(SubGestureDirection.INWARD, value)
                    }
                },
            )
            SettingsDivider()
            SubGestureDirectionRow(
                title = t("外滑（回边缘方向）", "Swipe Outward"),
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                selectedAction = activeDirections.outwardAction,
                options = buildDirectionOptions(activeDirections.outwardAction),
                onSelect = { value ->
                    if (value == PICK_APP_SENTINEL) {
                        pickingDirection = SubGestureDirection.OUTWARD
                    } else {
                        updateDirectionAction(SubGestureDirection.OUTWARD, value)
                    }
                },
            )

            SettingsDivider()

            SettingSlider(
                title = t("子手势界面大小", "Sub-gesture HUD size"),
                valueText = "${subConfig.hudScalePercent}%",
                description = t("调节四向胶囊尺寸与展开间距，减少误触", "Scale pill size and directional spread to prevent mistouches"),
                value = subConfig.hudScalePercent,
                range = SubGestureConfig.MIN_HUD_SCALE_PERCENT..SubGestureConfig.MAX_HUD_SCALE_PERCENT,
                defaultValue = SubGestureConfig.DEFAULT_HUD_SCALE_PERCENT,
                onValueChange = { nextScale ->
                    updateSubConfig { it.copy(hudScalePercent = nextScale) }
                },
            )

            SettingsDivider()

            SettingSlider(
                title = t("转向触发距离", "Turn distance"),
                valueText = "${subConfig.stepDistanceDp} dp",
                description = t("进入子手势后，继续滑出该距离即可锁定方向（含斜向防误触死区）", "Distance to lock a turn (includes diagonal dead-zone)"),
                value = subConfig.stepDistanceDp,
                range = SubGestureConfig.MIN_STEP_DISTANCE_DP..SubGestureConfig.MAX_STEP_DISTANCE_DP,
                defaultValue = SubGestureConfig.DEFAULT_STEP_DISTANCE_DP,
                onValueChange = { nextDistance ->
                    updateSubConfig { it.copy(stepDistanceDp = nextDistance) }
                },
            )
        }
    }

    val activeDir = pickingDirection
    if (activeDir != null) {
        AppPickerSheet(
            selectedPackage = extractAppPackage(activeDirections.actionFor(activeDir)),
            onSelectApp = { pkg, _ ->
                updateDirectionAction(activeDir, appAction(pkg))
                pickingDirection = null
            },
            onDismiss = { pickingDirection = null },
        )
    }
}

@Composable
private fun CompactSlotStepper(
    count: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    val minusPress = rememberPhysicalPressState()
    val plusPress = rememberPhysicalPressState()
    val canDecrease = count > PieMenuConfig.MIN_SLOTS
    val canIncrease = count < PieMenuConfig.MAX_SLOTS

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .alpha(if (canDecrease) 1f else 0.36f)
                        .then(
                            if (canDecrease) {
                                Modifier.physicalPressSurface(
                                    state = minusPress,
                                    shape = CircleShape,
                                    discColor = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            enabled = canDecrease,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onDecrease,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = t("减少槽位", "Remove slot"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }

            Text(
                text = t("$count 格", "$count"),
                style =
                    MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .alpha(if (canIncrease) 1f else 0.36f)
                        .then(
                            if (canIncrease) {
                                Modifier.physicalPressSurface(
                                    state = plusPress,
                                    shape = CircleShape,
                                    discColor = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            enabled = canIncrease,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = onIncrease,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = t("增加槽位", "Add slot"),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * 1:1 GlassSurface + GlassLens WYSIWYG preview matching [com.example.edgegesture.PieOverlayView]:
 * translucent liquid-glass circular pin bases, active GlassLens refraction highlight,
 * matching floating liquid-glass title capsule above the arc, and zero drop shadows.
 */
@Composable
private fun PieInteractiveFanStage(
    config: PieMenuConfig,
    resolvedApps: Map<String, ResolvedAppPreview>,
    selectedIndex: Int,
    selectedTitle: String,
    onSelectSlot: (Int) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val density = LocalDensity.current.density
    val isDark = isSystemInDarkTheme()
    val latestSlots by rememberUpdatedState(config.slots)
    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestOnSelect by rememberUpdatedState(onSelectSlot)

    val pinHighlights =
        List(PieMenuConfig.MAX_SLOTS) { idx ->
            animateFloatAsState(
                targetValue = if (idx == selectedIndex) 1f else 0f,
                animationSpec =
                    spring(
                        dampingRatio = 0.72f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                label = "pinHighlight_$idx",
            ).value
        }

    val pinGlassBounces =
        remember {
            List(PieMenuConfig.MAX_SLOTS) { Animatable(0f) }
        }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex in pinGlassBounces.indices) {
            val anim = pinGlassBounces[selectedIndex]
            anim.snapTo(0.18f)
            anim.animateTo(
                targetValue = 0f,
                animationSpec =
                    spring(
                        dampingRatio = 0.34f,
                        stiffness = Spring.StiffnessMedium,
                    ),
            )
        }
    }

    val stageBg = MaterialTheme.colorScheme.surfaceContainerHighest.toArgb()
    val mistPrimary = MaterialTheme.colorScheme.primaryContainer.toArgb()
    val mistSecondary = MaterialTheme.colorScheme.tertiaryContainer.toArgb()
    val m3Surface = if (isDark) 0xFF1F2722.toInt() else 0xFFF2F7F3.toInt()
    val m3OnSurface = if (isDark) 0xFFDCE4DE.toInt() else 0xFF2B352F.toInt()
    val m3TitleInk = if (isDark) 0xFFEDF2EC.toInt() else 0xFF171D19.toInt()
    val m3Outline = if (isDark) 0xFF7B8C80.toInt() else 0xFF8A998E.toInt()
    val m3Primary = if (isDark) 0xFF7DD8A4.toInt() else 0xFF146C43.toInt()

    val clipSquircle = remember { Path() }
    val iconRect = remember { RectF() }
    val pillRect = remember { RectF() }
    val pinFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val pinRimPaint =
        remember(density) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.2f * density
            }
        }
    val vectorStrokePaint =
        remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        }
    val vectorFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val bitmapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val badgeTextPaint =
        remember {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }
    val pillTextPaint =
        remember(density) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.LEFT
                textSize = 12.5f * density
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }
    val mistPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(236.dp)
                .clip(RoundedCornerShape(20.dp)),
    ) {
        Canvas(
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(config.slots.size, config.outerRadiusDp, config.innerRadiusDp, config.pinSizeDp) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val metrics = computeFanPreviewMetrics(size.width.toFloat(), size.height.toFloat(), config)

                            fun hitAt(pos: Offset): Int =
                                PieGeometry.hitTestSlot(
                                    side = PieGeometry.PieAnchorSide.BOTTOM,
                                    anchorX = metrics.anchorX,
                                    anchorY = metrics.anchorY,
                                    touchX = pos.x,
                                    touchY = pos.y,
                                    innerRadiusPx = metrics.innerRadius * 0.60f,
                                    maxRadiusPx = metrics.outerRadius * 1.24f,
                                    slotCount = latestSlots.size,
                                )

                            val downHit = hitAt(down.position)
                            if (downHit >= 0 && downHit != latestSelected) {
                                haptics?.sliderTick()
                                latestOnSelect(downHit)
                            }
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) break
                                val moveHit = hitAt(change.position)
                                if (moveHit >= 0 && moveHit != latestSelected) {
                                    haptics?.sliderTick()
                                    latestOnSelect(moveHit)
                                }
                            }
                        }
                    },
        ) {
            val w = size.width
            val h = size.height
            val nc = drawContext.canvas.nativeCanvas
            val metrics = computeFanPreviewMetrics(w, h, config)
            val anchorX = metrics.anchorX
            val anchorY = metrics.anchorY
            val innerR = metrics.innerRadius
            val outerR = metrics.outerRadius

            nc.drawColor(stageBg)
            mistPaint.shader =
                RadialGradient(
                    w * 0.22f,
                    h * 0.24f,
                    w * 0.56f,
                    intArrayOf(applyColorAlpha(mistPrimary, 130), AndroidColor.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            nc.drawRect(0f, 0f, w, h, mistPaint)
            mistPaint.shader =
                RadialGradient(
                    w * 0.80f,
                    h * 0.36f,
                    w * 0.52f,
                    intArrayOf(applyColorAlpha(mistSecondary, 120), AndroidColor.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            nc.drawRect(0f, 0f, w, h, mistPaint)
            mistPaint.shader = null

            val (startDeg, sweepDeg) = PieGeometry.sweepRangeFor(PieGeometry.PieAnchorSide.BOTTOM)
            val slots = config.slots
            val slotSweepDeg = sweepDeg / slots.size
            val orbitR = innerR + (outerR - innerR) * 0.62f
            val chord = (2f * orbitR * sin(Math.toRadians((slotSweepDeg * 0.5f).toDouble()))).toFloat()
            val desiredR = (config.pinSizeDp * 0.44f) * density
            val basePinR = minOf(desiredR, chord * 0.46f).coerceIn(14f * density, 34f * density)

            val drawOrder =
                slots.indices.sortedBy { idx ->
                    pinHighlights.getOrElse(idx) { 0f }
                }

            val baseSurfaceRgb = if (config.useDynamicM3) m3Surface else config.backgroundColor
            val baseOnSurfaceRgb =
                if (config.useDynamicM3) {
                    m3OnSurface
                } else {
                    resolvePreviewInk(config.backgroundColor)
                }
            val titleInkRgb =
                if (config.useDynamicM3) {
                    m3TitleInk
                } else {
                    resolvePreviewInk(config.backgroundColor)
                }
            val baseOutlineRgb =
                if (config.useDynamicM3) {
                    m3Outline
                } else if (isLightRgb(config.backgroundColor)) {
                    shiftRgb(config.backgroundColor, -0.24f)
                } else {
                    shiftRgb(config.backgroundColor, 0.26f)
                }
            val selAccentRgb = if (config.useDynamicM3) m3Primary else config.highlightColor
            val baseAlphaFraction = (config.panelAlpha / 255f).coerceIn(0.25f, 1f)

            // Draw matching liquid-glass floating title capsule at top of stage
            val titleText = selectedTitle.trim().take(12)
            if (titleText.isNotEmpty()) {
                val dotR = 3.8f * density
                val padH = 12f * density
                val dotGap = 7f * density
                val textW = pillTextPaint.measureText(titleText)
                val pillW = (padH * 2f + dotR * 2f + dotGap + textW).coerceAtMost(w - 28f * density)
                val pillH = 32f * density
                val pillCx = w * 0.5f
                val pillCy = 26f * density
                pillRect.set(pillCx - pillW * 0.5f, pillCy - pillH * 0.5f, pillCx + pillW * 0.5f, pillCy + pillH * 0.5f)

                drawLiquidGlassPill(
                    canvas = nc,
                    rect = pillRect,
                    tintRgb = baseSurfaceRgb,
                    accentRgb = selAccentRgb,
                    rimNeutralRgb = baseOutlineRgb,
                    highlightFraction = 0.25f,
                    alphaFraction = baseAlphaFraction,
                    density = density,
                    fillPaint = pinFillPaint,
                    rimPaint = pinRimPaint,
                )

                val dotCx = pillRect.left + padH + dotR
                vectorFillPaint.color = selAccentRgb
                nc.drawCircle(dotCx, pillCy, dotR, vectorFillPaint)

                val textX = dotCx + dotR + dotGap
                val baseY = pillCy - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f
                pillTextPaint.color = titleInkRgb
                nc.drawText(titleText, textX, baseY, pillTextPaint)
            }

            for (idx in drawOrder) {
                val slot = slots[idx]
                val rawH = pinHighlights.getOrElse(idx) { 0f }
                val morph = rawH.coerceIn(0f, 1f)
                val centerDeg = startDeg + slotSweepDeg * (idx + 0.5f)
                val rad = Math.toRadians(centerDeg.toDouble())
                val cx = anchorX + (cos(rad) * orbitR).toFloat()
                val cy = anchorY + (sin(rad) * orbitR).toFloat()
                val pinR = basePinR
                val bounce = pinGlassBounces.getOrNull(idx)?.value ?: 0f
                val glassScaleX = (1f + bounce * 1.06f).coerceIn(0.84f, 1.26f)
                val glassScaleY = (1f + bounce * 0.94f).coerceIn(0.84f, 1.24f)
                val bounceGlow = (kotlin.math.abs(bounce) * 3.8f).coerceIn(0f, 1f)

                nc.save()
                nc.translate(cx, cy)
                nc.scale(glassScaleX, glassScaleY)
                nc.translate(-cx, -cy)
                drawLiquidGlassOrb(
                    canvas = nc,
                    cx = cx,
                    cy = cy,
                    radius = pinR,
                    tintRgb = baseSurfaceRgb,
                    accentRgb = selAccentRgb,
                    rimNeutralRgb = baseOutlineRgb,
                    focusMorph = morph,
                    bounceShimmer = bounceGlow,
                    alphaFraction = baseAlphaFraction,
                    density = density,
                    fillPaint = pinFillPaint,
                    rimPaint = pinRimPaint,
                )
                nc.restore()

                val ink = blendPreviewRgb(baseOnSurfaceRgb, selAccentRgb, morph)
                val isEmpty = slot.action == GestureConfig.ACTION_NONE
                val iconAlpha = if (isEmpty) 108 else 255

                val pkg = extractAppPackage(slot.action)
                if (pkg != null) {
                    val appR = pinR * 0.56f
                    val previewBmp = resolvedApps[pkg]?.icon
                    iconRect.set(cx - appR, cy - appR, cx + appR, cy + appR)
                    val corner = appR * 0.54f
                    if (previewBmp != null && !previewBmp.isRecycled) {
                        clipSquircle.reset()
                        clipSquircle.addRoundRect(iconRect, corner, corner, Path.Direction.CW)
                        nc.save()
                        nc.clipPath(clipSquircle)
                        nc.drawBitmap(previewBmp, null, iconRect, bitmapPaint)
                        nc.restore()
                    } else {
                        vectorFillPaint.color = applyColorAlpha(selAccentRgb, 235)
                        nc.drawRoundRect(iconRect, corner, corner, vectorFillPaint)
                        val labelText = resolvedApps[pkg]?.label ?: pkg.substringAfterLast('.')
                        val initial = labelText.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                        badgeTextPaint.textSize = appR * 0.96f
                        badgeTextPaint.color = 0xFFFFFFFF.toInt()
                        val base = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
                        nc.drawText(initial, cx, base, badgeTextPaint)
                    }
                } else {
                    drawSystemActionVectorIcon(
                        canvas = nc,
                        action = slot.action,
                        cx = cx,
                        cy = cy,
                        radius = pinR * 0.50f,
                        color = applyColorAlpha(ink, iconAlpha),
                        strokePaint = vectorStrokePaint,
                        fillPaint = vectorFillPaint,
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusedSlotEditorBar(
    slotIndex: Int,
    slotCount: Int,
    slot: PieSlot,
    slotDisplayLabel: String,
    activeCategory: PieSlotCategory,
    onCategoryChange: (PieSlotCategory) -> Unit,
    automationTasks: List<AutomationTask>,
    shellCommands: List<ShellCommandPreset>,
    resolvedAppLabels: Map<String, String>,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onUpdateSlot: (PieSlot) -> Unit,
    onOpenAppPicker: () -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val largeFont = isLargeFontLayout()
    val canMoveLeft = slotIndex > 0
    val canMoveRight = slotIndex < slotCount - 1
    val leftPress = rememberPhysicalPressState()
    val rightPress = rememberPhysicalPressState()

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Full-width segmented category control (no cramped neighbor buttons)
            SlidingSegmentedControl(
                options =
                    listOf(
                        SegmentedOption(PieSlotCategory.SYSTEM, t("系统功能", "System")),
                        SegmentedOption(PieSlotCategory.APP, t("常用应用", "Apps")),
                        SegmentedOption(PieSlotCategory.AUTOMATION, t("自动化", "Auto")),
                        SegmentedOption(PieSlotCategory.SHELL, "Shell"),
                    ),
                selectedValue = activeCategory,
                onSelect = onCategoryChange,
                modifier = Modifier.fillMaxWidth(),
            )

            when (activeCategory) {
                PieSlotCategory.SYSTEM -> {
                    val options =
                        PIE_SYSTEM_ACTIONS.map { action ->
                            GlideOption(
                                value = action,
                                label = actionLabel(action),
                            )
                        }
                    val currentSystemValue =
                        if (PIE_SYSTEM_ACTIONS.contains(slot.action)) {
                            slot.action
                        } else {
                            GestureConfig.ACTION_NONE
                        }
                    if (largeFont) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = t("绑定动作", "Action"),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            GlideSelect(
                                options = options,
                                selectedValue = currentSystemValue,
                                onSelect = { nextAction ->
                                    onUpdateSlot(PieSlot(action = nextAction, label = ""))
                                },
                                alignEnd = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = t("绑定动作", "Action"),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            GlideSelect(
                                options = options,
                                selectedValue = currentSystemValue,
                                onSelect = { nextAction ->
                                    onUpdateSlot(PieSlot(action = nextAction, label = ""))
                                },
                                modifier = Modifier.widthIn(min = 152.dp, max = 236.dp),
                            )
                        }
                    }
                }

                PieSlotCategory.APP -> {
                    val currentPkg = extractAppPackage(slot.action)
                    val appLabel =
                        currentPkg?.let { pkg ->
                            resolvedAppLabels[pkg] ?: slot.label.ifBlank { pkg.substringAfterLast('.') }
                        }
                    val pickPress = rememberPhysicalPressState()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .physicalPressSurface(
                                    state = pickPress,
                                    shape = RoundedCornerShape(16.dp),
                                    discColor = MaterialTheme.colorScheme.primary,
                                    onPressDown = { haptics?.press() },
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                ) {
                                    haptics?.click()
                                    onOpenAppPicker()
                                },
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Apps,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = appLabel ?: t("选择常用应用", "Choose an app"),
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (currentPkg != null) {
                                    Text(
                                        text = currentPkg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = if (currentPkg != null) t("更换", "Change") else t("选择", "Pick"),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                PieSlotCategory.AUTOMATION -> {
                    if (automationTasks.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = t("暂无自动化任务，请先在首页「自动化任务」创建", "No automation tasks yet"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val taskOptions =
                            buildList {
                                add(
                                    GlideOption(
                                        value = UNBOUND_TASK_SENTINEL,
                                        label = t("选择自动化任务", "Select task"),
                                    ),
                                )
                                automationTasks.forEach { task ->
                                    add(
                                        GlideOption(
                                            value = GestureConfig.automationTaskAction(task.id),
                                            label = task.name.ifBlank { t("未命名任务", "Untitled task") },
                                            tag = t("任务", "Task"),
                                        ),
                                    )
                                }
                            }
                        val selectedTaskAction =
                            if (taskOptions.any { it.value == slot.action }) {
                                slot.action
                            } else {
                                UNBOUND_TASK_SENTINEL
                            }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = slotDisplayLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            GlideSelect(
                                options = taskOptions,
                                selectedValue = selectedTaskAction,
                                onSelect = { value ->
                                    if (value != UNBOUND_TASK_SENTINEL) {
                                        val taskId = value.removePrefix(GestureConfig.ACTION_AUTOMATION_PREFIX)
                                        val taskName = automationTasks.firstOrNull { it.id == taskId }?.name.orEmpty()
                                        onUpdateSlot(PieSlot(action = value, label = taskName))
                                    }
                                },
                                modifier = Modifier.widthIn(min = 152.dp, max = 236.dp),
                            )
                        }
                    }
                }

                PieSlotCategory.SHELL -> {
                    if (shellCommands.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text =
                                    t(
                                        "暂无 Shell 指令，请先在「手势动作 → Shell 指令库」新建",
                                        "No Shell commands yet; create one under Actions → Shell Commands",
                                    ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        val shellOptions =
                            buildList {
                                add(
                                    GlideOption(
                                        value = UNBOUND_SHELL_SENTINEL,
                                        label = t("选择 Shell 指令", "Select Shell command"),
                                    ),
                                )
                                shellCommands.forEach { cmd ->
                                    add(
                                        GlideOption(
                                            value = GestureConfig.shellCommandAction(cmd.id),
                                            label = cmd.name,
                                            tag = if (cmd.useRoot) "SU" else "sh",
                                        ),
                                    )
                                }
                            }
                        val selectedShellAction =
                            if (shellOptions.any { it.value == slot.action }) {
                                slot.action
                            } else {
                                UNBOUND_SHELL_SENTINEL
                            }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = slotDisplayLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            GlideSelect(
                                options = shellOptions,
                                selectedValue = selectedShellAction,
                                onSelect = { value ->
                                    if (value != UNBOUND_SHELL_SENTINEL) {
                                        val cmdId = GestureConfig.extractShellCommandId(value)
                                        val cmdName = shellCommands.firstOrNull { it.id == cmdId }?.name.orEmpty()
                                        onUpdateSlot(PieSlot(action = value, label = cmdName))
                                    }
                                },
                                modifier = Modifier.widthIn(min = 152.dp, max = 236.dp),
                            )
                        }
                    }
                }
            }

            // Dedicated roomy reorder row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = t("调整槽位顺序（${slotIndex + 1} / $slotCount）", "Slot position (${slotIndex + 1} / $slotCount)"),
                    style =
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .alpha(if (canMoveLeft) 1f else 0.36f)
                                .then(
                                    if (canMoveLeft) {
                                        Modifier.physicalPressSurface(
                                            state = leftPress,
                                            shape = CircleShape,
                                            discColor = MaterialTheme.colorScheme.primary,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable(
                                    enabled = canMoveLeft,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = onMoveLeft,
                                ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = t("左移槽位", "Move left"),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .alpha(if (canMoveRight) 1f else 0.36f)
                                .then(
                                    if (canMoveRight) {
                                        Modifier.physicalPressSurface(
                                            state = rightPress,
                                            shape = CircleShape,
                                            discColor = MaterialTheme.colorScheme.primary,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable(
                                    enabled = canMoveRight,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                    onClick = onMoveRight,
                                ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = t("右移槽位", "Move right"),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorPresetRow(
    title: String,
    selectedColorInt: Int,
    presets: List<ColorPreset>,
    onSelectColor: (Int) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val normalizedSelected = selectedColorInt and COLOR_RGB_MASK

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = String.format(Locale.US, "#%06X", normalizedSelected),
                style =
                    MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            presets.forEach { preset ->
                val isSelected = (preset.colorInt and COLOR_RGB_MASK) == normalizedSelected
                val pressState = rememberPhysicalPressState()
                val swatchColor = Color(preset.colorInt)
                val checkTint = if (swatchColor.luminance() > 0.52f) Color(0xFF141916) else Color.White

                Surface(
                    shape = CircleShape,
                    color = swatchColor,
                    modifier =
                        Modifier
                            .size(40.dp)
                            .physicalPressSurface(
                                state = pressState,
                                shape = CircleShape,
                                discColor = checkTint,
                                onPressDown = { haptics?.press() },
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptics?.click()
                                onSelectColor(preset.colorInt)
                            },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = t(preset.nameZh, preset.nameEn),
                                tint = checkTint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubGestureCompassPreview(
    upLabel: String,
    downLabel: String,
    inwardLabel: String,
    outwardLabel: String,
    upActive: Boolean,
    downActive: Boolean,
    inwardActive: Boolean,
    outwardActive: Boolean,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CompassPill(label = upLabel, active = upActive, prefix = "↑")
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            CompassPill(label = outwardLabel, active = outwardActive, prefix = "←")
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            CompassPill(label = inwardLabel, active = inwardActive, prefix = "→")
        }
        CompassPill(label = downLabel, active = downActive, prefix = "↓")
    }
}

@Composable
private fun CompassPill(
    label: String,
    active: Boolean,
    prefix: String,
) {
    Surface(
        shape = CircleShape,
        color =
            if (active) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        contentColor =
            if (active) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    ) {
        Text(
            text = "$prefix $label",
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .widthIn(min = 72.dp, max = 116.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SubGestureDirectionRow(
    title: String,
    icon: ImageVector,
    selectedAction: String,
    options: List<GlideOption<String>>,
    onSelect: (String) -> Unit,
) {
    val largeFont = isLargeFontLayout()
    if (largeFont) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            GlideSelect(
                options = options,
                selectedValue = selectedAction,
                onSelect = onSelect,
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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            GlideSelect(
                options = options,
                selectedValue = selectedAction,
                onSelect = onSelect,
                modifier = Modifier.widthIn(min = 136.dp, max = 192.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPickerSheet(
    selectedPackage: String?,
    onSelectApp: (packageName: String, label: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<InstalledAppItem>?>(null) }

    LaunchedEffect(context) {
        apps =
            withContext(Dispatchers.IO) {
                loadLaunchableApps(context)
            }
    }

    val filteredApps =
        remember(apps, query) {
            val all = apps.orEmpty()
            val q = query.trim().lowercase(Locale.getDefault())
            if (q.isEmpty()) {
                all
            } else {
                all.filter {
                    it.label.lowercase(Locale.getDefault()).contains(q) ||
                        it.packageName.lowercase(Locale.getDefault()).contains(q)
                }
            }
        }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 380.dp, max = 560.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = t("选择应用", "Choose App"),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val closePress = rememberPhysicalPressState()
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier =
                        Modifier
                            .size(40.dp)
                            .physicalPressSurface(
                                state = closePress,
                                shape = CircleShape,
                                discColor = MaterialTheme.colorScheme.onSurface,
                                onPressDown = { haptics?.press() },
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                            ) {
                                haptics?.click()
                                onDismiss()
                            },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = t("关闭", "Close"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = t("搜索应用名称或包名", "Search app name or package"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        {
                            Box(
                                modifier =
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button) { query = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = t("清空", "Clear"),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedBorderColor = Color.Transparent,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
            )

            when {
                apps == null -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }

                filteredApps.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = t("未找到匹配的应用", "No matching apps found"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    LazyColumn(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = filteredApps,
                            key = { it.packageName },
                        ) { app ->
                            val isSelected = app.packageName == selectedPackage
                            val rowPress = rememberPhysicalPressState()
                            val rowShape = RoundedCornerShape(16.dp)
                            Surface(
                                shape = rowShape,
                                color =
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .physicalPressSurface(
                                            state = rowPress,
                                            shape = rowShape,
                                            discColor = MaterialTheme.colorScheme.primary,
                                            onPressDown = { haptics?.press() },
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                        ) {
                                            haptics?.click()
                                            onSelectApp(app.packageName, app.label)
                                        },
                            ) {
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (app.iconBitmap != null) {
                                        Image(
                                            bitmap = app.iconBitmap,
                                            contentDescription = null,
                                            modifier =
                                                Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(10.dp)),
                                        )
                                    } else {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Android,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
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
    }
}

private data class FanPreviewMetrics(
    val anchorX: Float,
    val anchorY: Float,
    val innerRadius: Float,
    val outerRadius: Float,
)

private fun computeFanPreviewMetrics(
    width: Float,
    height: Float,
    config: PieMenuConfig,
): FanPreviewMetrics {
    val maxOuter = minOf(width * 0.42f, height * 0.68f).coerceAtLeast(64f)
    val outerScale =
        (config.outerRadiusDp - PieMenuConfig.MIN_OUTER_RADIUS_DP).toFloat() /
            (PieMenuConfig.MAX_OUTER_RADIUS_DP - PieMenuConfig.MIN_OUTER_RADIUS_DP).toFloat()
    val outerRadius = maxOuter * (0.76f + 0.24f * outerScale.coerceIn(0f, 1f))
    val innerRatio = (config.innerRadiusDp.toFloat() / config.outerRadiusDp.toFloat()).coerceIn(0.24f, 0.54f)
    val innerRadius = outerRadius * innerRatio
    val anchorX = width * 0.5f
    val anchorY = (height * 0.92f).coerceAtLeast(outerRadius + 46f)
    return FanPreviewMetrics(
        anchorX = anchorX,
        anchorY = anchorY,
        innerRadius = innerRadius,
        outerRadius = outerRadius,
    )
}

private fun inferSlotCategory(action: String): PieSlotCategory {
    return when {
        isAppAction(action) -> PieSlotCategory.APP
        action.startsWith(GestureConfig.ACTION_AUTOMATION_PREFIX) -> PieSlotCategory.AUTOMATION
        action.startsWith(GestureConfig.ACTION_SHELL_PREFIX) -> PieSlotCategory.SHELL
        else -> PieSlotCategory.SYSTEM
    }
}

@Composable
private fun resolveDisplayLabel(
    action: String,
    slotLabel: String,
    automationTasks: List<AutomationTask>,
    shellCommands: List<ShellCommandPreset>,
    resolvedAppLabels: Map<String, String>,
): String {
    val pkg = extractAppPackage(action)
    if (pkg != null) {
        return resolvedAppLabels[pkg]
            ?: slotLabel.trim().ifEmpty { pkg.substringAfterLast('.').ifEmpty { pkg } }
    }
    if (action.startsWith(GestureConfig.ACTION_AUTOMATION_PREFIX)) {
        val taskId = action.removePrefix(GestureConfig.ACTION_AUTOMATION_PREFIX)
        val taskName = automationTasks.firstOrNull { it.id == taskId }?.name?.trim()
        if (!taskName.isNullOrEmpty()) return taskName
        return slotLabel.trim().ifEmpty { t("自动化任务", "Automation task") }
    }
    if (action.startsWith(GestureConfig.ACTION_SHELL_PREFIX)) {
        val cmdId = GestureConfig.extractShellCommandId(action)
        val cmdName = shellCommands.firstOrNull { it.id == cmdId }?.name?.trim()
        if (!cmdName.isNullOrEmpty()) return cmdName
        return slotLabel.trim().ifEmpty { t("Shell 指令", "Shell") }
    }
    return actionLabel(action)
}

private fun alphaToPercent(alpha: Int): Int {
    val clamped = alpha.coerceIn(PieMenuConfig.MIN_PANEL_ALPHA, PieMenuConfig.MAX_PANEL_ALPHA)
    return ((clamped * 100f) / 255f).roundToInt().coerceIn(MIN_ALPHA_PERCENT, MAX_ALPHA_PERCENT)
}

private fun percentToAlpha(percent: Int): Int {
    val clamped = percent.coerceIn(MIN_ALPHA_PERCENT, MAX_ALPHA_PERCENT)
    return ((clamped * 255f) / 100f).roundToInt().coerceIn(PieMenuConfig.MIN_PANEL_ALPHA, PieMenuConfig.MAX_PANEL_ALPHA)
}

private fun resolveAppPreviews(
    context: Context,
    packages: List<String>,
): Map<String, ResolvedAppPreview> {
    val pm = context.packageManager
    val result = LinkedHashMap<String, ResolvedAppPreview>(packages.size)
    for (pkg in packages) {
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        val label =
            info?.let { runCatching { pm.getApplicationLabel(it)?.toString()?.trim() }.getOrNull() }
                ?.takeIf { it.isNotEmpty() }
                ?: pkg.substringAfterLast('.').ifEmpty { pkg }
        val icon =
            runCatching { drawableToBitmap(pm.getApplicationIcon(pkg), 72) }.getOrNull()
        result[pkg] = ResolvedAppPreview(label = label, icon = icon)
    }
    return result
}

private fun resolveAppLabels(
    context: Context,
    packages: List<String>,
): Map<String, String> {
    val pm = context.packageManager
    val result = LinkedHashMap<String, String>(packages.size)
    for (pkg in packages) {
        val label =
            runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(info)?.toString()?.trim()
            }.getOrNull()
        if (!label.isNullOrEmpty()) {
            result[pkg] = label
        }
    }
    return result
}

private fun loadLaunchableApps(context: Context): List<InstalledAppItem> {
    val pm = context.packageManager
    val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = runCatching { pm.queryIntentActivities(launchIntent, 0) }.getOrDefault(emptyList())
    val seen = HashSet<String>(resolved.size)
    val items = ArrayList<InstalledAppItem>(resolved.size)
    for (info in resolved) {
        val pkg = info.activityInfo?.packageName ?: continue
        if (!seen.add(pkg)) continue
        val label =
            runCatching { info.loadLabel(pm)?.toString()?.trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: pkg
        val iconBitmap =
            runCatching {
                drawableToBitmap(info.loadIcon(pm), 72)?.asImageBitmap()
            }.getOrNull()
        items.add(InstalledAppItem(packageName = pkg, label = label, iconBitmap = iconBitmap))
    }
    items.sortBy { it.label.lowercase(Locale.getDefault()) }
    return items
}

private fun drawableToBitmap(
    drawable: Drawable,
    sizePx: Int,
): Bitmap? {
    val safeSize = sizePx.coerceAtLeast(24)
    val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    drawable.setBounds(0, 0, safeSize, safeSize)
    drawable.draw(canvas)
    return bitmap
}

private fun applyColorAlpha(
    color: Int,
    alpha: Int,
): Int {
    val a = alpha.coerceIn(0, 255)
    return AndroidColor.argb(a, AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color))
}

private fun shiftRgb(
    color: Int,
    delta: Float,
): Int {
    val target = if (delta >= 0f) 255 else 0
    val t = kotlin.math.abs(delta).coerceIn(0f, 1f)
    val r = (AndroidColor.red(color) + (target - AndroidColor.red(color)) * t).toInt()
    val g = (AndroidColor.green(color) + (target - AndroidColor.green(color)) * t).toInt()
    val b = (AndroidColor.blue(color) + (target - AndroidColor.blue(color)) * t).toInt()
    return AndroidColor.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

private fun isLightRgb(color: Int): Boolean {
    val lum =
        (0.299f * AndroidColor.red(color) + 0.587f * AndroidColor.green(color) + 0.114f * AndroidColor.blue(color)) / 255f
    return lum > 0.62f
}

private fun resolvePreviewInk(bg: Int): Int {
    return if (isLightRgb(bg)) 0xFF141916.toInt() else 0xFFF7FAF8.toInt()
}

private fun blendPreviewRgb(
    fromColor: Int,
    toColor: Int,
    fraction: Float,
): Int {
    val t = fraction.coerceIn(0f, 1f)
    val r = (AndroidColor.red(fromColor) + (AndroidColor.red(toColor) - AndroidColor.red(fromColor)) * t).toInt()
    val g = (AndroidColor.green(fromColor) + (AndroidColor.green(toColor) - AndroidColor.green(fromColor)) * t).toInt()
    val b = (AndroidColor.blue(fromColor) + (AndroidColor.blue(toColor) - AndroidColor.blue(fromColor)) * t).toInt()
    return AndroidColor.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}
