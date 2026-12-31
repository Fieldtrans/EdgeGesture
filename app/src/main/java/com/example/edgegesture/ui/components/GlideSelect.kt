package com.example.edgegesture.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val GLIDE_ROW_HEIGHT = 48.dp
private val GLIDE_MENU_PADDING = 8.dp
private val GLIDE_MAX_MENU_HEIGHT = 380.dp
private const val GLIDE_SCROLL_THRESHOLD = 7
private const val GLIDE_POP_DURATION_MS = 180
private const val GLIDE_MOVE_DURATION_MS = 220
private val GlideEmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Option item for [GlideSelect] and [GlideActionMenu].
 */
data class GlideOption<T>(
    val value: T,
    val label: String,
    val tag: String? = null,
    val icon: ImageVector? = null,
)

/**
 * Material 3 Compose adaptation of React Bits `GlideSelect`:
 * corner-pop entrance (180ms), gliding row highlight capsule (220ms), optional inline tags,
 * and touch-drag-to-glide selection with haptic row ticks.
 */
@Composable
fun <T> GlideSelect(
    options: List<GlideOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    showTags: Boolean = true,
    menuWidth: Dp = 212.dp,
    alignEnd: Boolean = true,
) {
    val haptics = LocalAppHaptics.current
    var expanded by remember { mutableStateOf(false) }
    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val selectedLabel = options.getOrNull(selectedIndex)?.label.orEmpty()
    val chevronRotationState =
        animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = tween(GLIDE_POP_DURATION_MS, easing = GlideEmphasizedEasing),
            label = "glideSelectChevronRotation",
        )

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier =
                Modifier
                    .heightIn(min = 46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.DropdownList) {
                        haptics?.click()
                        expanded = !expanded
                    },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = selectedLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier =
                        Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotationState.value },
                )
            }
        }

        if (expanded && options.isNotEmpty()) {
            GlidePopupMenu(
                options = options,
                selectedIndex = selectedIndex,
                showCheckmark = true,
                showTags = showTags,
                menuWidth = menuWidth,
                alignEnd = alignEnd,
                anchorOffsetDp = 46.dp,
                onDismissRequest = { expanded = false },
                onSelect = { value ->
                    expanded = false
                    onSelect(value)
                },
            )
        }
    }
}

/**
 * Corner-popping action menu sharing the exact gliding highlight physics of [GlideSelect].
 */
@Composable
fun GlideActionMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    options: List<GlideOption<String>>,
    onSelect: (String) -> Unit,
    menuWidth: Dp = 204.dp,
    alignEnd: Boolean = true,
    showTags: Boolean = true,
    anchorOffsetDp: Dp = 46.dp,
) {
    if (!expanded || options.isEmpty()) return
    GlidePopupMenu(
        options = options,
        selectedIndex = -1,
        showCheckmark = false,
        showTags = showTags,
        menuWidth = menuWidth,
        alignEnd = alignEnd,
        anchorOffsetDp = anchorOffsetDp,
        onDismissRequest = onDismissRequest,
        onSelect = { value ->
            onDismissRequest()
            onSelect(value)
        },
    )
}

@Composable
private fun <T> GlidePopupMenu(
    options: List<GlideOption<T>>,
    selectedIndex: Int,
    showCheckmark: Boolean,
    showTags: Boolean,
    menuWidth: Dp,
    alignEnd: Boolean,
    anchorOffsetDp: Dp,
    onDismissRequest: () -> Unit,
    onSelect: (T) -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val latestHaptics by rememberUpdatedState(haptics)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val effectiveMenuWidth =
        if (density.fontScale >= 1.25f) {
            (menuWidth + 28.dp).coerceAtMost(310.dp)
        } else {
            menuWidth
        }
    val scope = rememberCoroutineScope()
    val anchorOffsetPx = with(density) { anchorOffsetDp.roundToPx() }
    val rowHeightPx = with(density) { GLIDE_ROW_HEIGHT.toPx() }
    val paddingPx = with(density) { GLIDE_MENU_PADDING.toPx() }

    val initialHighlight = if (selectedIndex in options.indices) selectedIndex else 0
    var activeIndex by remember(options, selectedIndex) { mutableIntStateOf(initialHighlight) }
    var highlightVisible by remember(options, selectedIndex) { mutableStateOf(selectedIndex in options.indices) }
    var isPicking by remember { mutableStateOf(false) }
    val isScrollable = options.size > GLIDE_SCROLL_THRESHOLD
    val scrollState = rememberScrollState()

    val popProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        popProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = GLIDE_POP_DURATION_MS, easing = GlideEmphasizedEasing),
        )
    }

    LaunchedEffect(isScrollable, selectedIndex) {
        if (isScrollable && selectedIndex > 2) {
            scrollState.scrollTo(((selectedIndex - 2) * rowHeightPx).toInt().coerceAtLeast(0))
        }
    }

    val highlightOffsetYState =
        animateDpAsState(
            targetValue = GLIDE_ROW_HEIGHT * activeIndex.coerceIn(0, options.lastIndex),
            animationSpec = tween(durationMillis = GLIDE_MOVE_DURATION_MS, easing = GlideEmphasizedEasing),
            label = "glideHighlightOffsetY",
        )
    val highlightAlphaState =
        animateFloatAsState(
            targetValue = if (highlightVisible) 1f else 0f,
            animationSpec = tween(durationMillis = 140),
            label = "glideHighlightAlpha",
        )

    Popup(
        alignment = if (alignEnd) Alignment.TopEnd else Alignment.TopStart,
        offset = IntOffset(0, anchorOffsetPx),
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier =
                Modifier
                    .width(effectiveMenuWidth)
                    .graphicsLayer {
                        val p = popProgress.value
                        val scale = 0.86f + 0.14f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = p
                        transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0f)
                    },
        ) {
            val dragGlideModifier =
                Modifier.pointerInput(options) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (isPicking) {
                                do {
                                    val ev = awaitPointerEvent()
                                } while (ev.changes.any { it.pressed })
                                continue
                            }
                            val resolveIndex = { y: Float ->
                                (y / rowHeightPx).toInt().coerceIn(0, options.lastIndex)
                            }
                            val downIndex = resolveIndex(down.position.y)
                            val movedOnDown = !highlightVisible || downIndex != activeIndex
                            highlightVisible = true
                            if (downIndex != activeIndex) {
                                activeIndex = downIndex
                                latestHaptics?.sliderTick()
                            } else {
                                latestHaptics?.press()
                            }

                            var lastInside = true
                            var releasedIndex = downIndex
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val pos = change.position
                                val inside =
                                    pos.x >= -paddingPx &&
                                        pos.x <= size.width + paddingPx &&
                                        pos.y >= -paddingPx &&
                                        pos.y <= size.height + paddingPx
                                lastInside = inside
                                if (inside) {
                                    val nextIndex = resolveIndex(pos.y)
                                    releasedIndex = nextIndex
                                    if (nextIndex != activeIndex) {
                                        activeIndex = nextIndex
                                        latestHaptics?.sliderTick()
                                    }
                                }
                                if (!change.pressed) break
                            }

                            if (lastInside && releasedIndex in options.indices) {
                                isPicking = true
                                latestHaptics?.confirm()
                                val chosen = options[releasedIndex].value
                                scope.launch {
                                    if (movedOnDown) {
                                        delay(90L)
                                    }
                                    latestOnSelect(chosen)
                                }
                                break
                            }
                        }
                    }
                }

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (isScrollable) {
                                Modifier
                                    .heightIn(max = GLIDE_MAX_MENU_HEIGHT)
                                    .verticalScroll(scrollState)
                            } else {
                                Modifier
                            },
                        ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(GLIDE_MENU_PADDING)
                            .then(if (!isScrollable) dragGlideModifier else Modifier),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(GLIDE_ROW_HEIGHT)
                                .offset { IntOffset(0, highlightOffsetYState.value.roundToPx()) }
                                .graphicsLayer { alpha = highlightAlphaState.value }
                                .background(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                                    shape = RoundedCornerShape(10.dp),
                                ),
                    )

                    Column(modifier = Modifier.fillMaxWidth()) {
                        options.forEachIndexed { index, option ->
                            val isHighlighted = highlightVisible && activeIndex == index
                            val isCurrent = showCheckmark && selectedIndex == index
                            val contentColor =
                                if (isHighlighted) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            val rowInteractionSource = remember { MutableInteractionSource() }
                            val rowInteractionModifier =
                                if (isScrollable) {
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(
                                            enabled = !isPicking,
                                            interactionSource = rowInteractionSource,
                                            indication = null,
                                            role = if (showCheckmark) Role.RadioButton else Role.Button,
                                        ) {
                                            if (isPicking) return@clickable
                                            val moved = !highlightVisible || index != activeIndex
                                            highlightVisible = true
                                            activeIndex = index
                                            isPicking = true
                                            latestHaptics?.confirm()
                                            scope.launch {
                                                if (moved) {
                                                    delay(110L)
                                                }
                                                latestOnSelect(option.value)
                                            }
                                        }
                                        .semantics(mergeDescendants = true) {
                                            if (showCheckmark) selected = isCurrent
                                        }
                                } else {
                                    Modifier.semantics(mergeDescendants = true) {
                                        role = if (showCheckmark) Role.RadioButton else Role.Button
                                        if (showCheckmark) selected = isCurrent
                                        onClick(label = option.label) {
                                            if (!isPicking) {
                                                isPicking = true
                                                latestHaptics?.confirm()
                                                latestOnSelect(option.value)
                                            }
                                            true
                                        }
                                    }
                                }
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(GLIDE_ROW_HEIGHT)
                                        .then(rowInteractionModifier)
                                        .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (option.icon != null) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = null,
                                        tint = contentColor,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isHighlighted || isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    color = contentColor,
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f),
                                )
                                if (showTags && !option.tag.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color =
                                            if (isHighlighted) {
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f)
                                            },
                                    ) {
                                        Text(
                                            text = option.tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color =
                                                if (isHighlighted) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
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
