package com.example.edgegesture.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

private const val HOLD_GRACE_MS = 110L
private const val HOLD_FILL_MS = 460
private const val SYNC_STAGGER_MS = 80L
private const val SYNC_CHECK_VISIBLE_MS = 850L
private val PILL_SHAPE = RoundedCornerShape(50)

/**
 * Option descriptor for [SlidingSegmentedControl].
 */
data class SegmentedOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
)

/**
 * Pill-shaped mutually-exclusive switcher with a spring-gliding indicator capsule
 * (`Rubber Segment`) plus optional press-and-hold liquid fill (`Hold Button`) and
 * staggered sync confirmation checkmark sweep (`Status Mark`).
 */
@Composable
fun <T> SlidingSegmentedControl(
    options: List<SegmentedOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    diffValues: Set<T> = emptySet(),
    syncedValues: Set<T> = emptySet(),
    syncPulseId: Int = 0,
    onHoldConfirm: ((T) -> Unit)? = null,
    onHoldStateChange: ((T, Boolean) -> Unit)? = null,
    holdActionLabel: String? = null,
) {
    if (options.isEmpty()) return
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val latestHaptics by rememberUpdatedState(haptics)
    val latestSelected by rememberUpdatedState(selectedValue)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnHoldConfirm by rememberUpdatedState(onHoldConfirm)
    val latestOnHoldStateChange by rememberUpdatedState(onHoldStateChange)
    val latestSyncedValues by rememberUpdatedState(syncedValues)
    val primaryColor = MaterialTheme.colorScheme.primary
    val largeFont = isLargeFontLayout()
    val pillHeight = if (largeFont) 54.dp else 50.dp
    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val animatedIndexState =
        animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
            label = "slidingSegmentIndex",
        )

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(pillHeight)
                .clip(PILL_SHAPE)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
    ) {
        val segmentWidth = maxWidth / options.size

        Box(
            modifier =
                Modifier
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val animIdx = animatedIndexState.value
                        val stretch = abs(animIdx - selectedIndex.toFloat()).coerceIn(0f, 1f)
                        val stretchXPx = 4.dp.toPx() * stretch
                        val squishYPx = 1.5.dp.toPx() * stretch
                        val targetScaleX =
                            if (size.width > 0f) {
                                ((size.width + stretchXPx) / size.width).coerceAtMost(options.size.toFloat())
                            } else {
                                1f
                            }
                        val targetScaleY =
                            if (size.height > 0f) {
                                ((size.height - squishYPx * 2f) / size.height).coerceIn(0.8f, 1f)
                            } else {
                                1f
                            }
                        val maxTx = (size.width * (options.size - 1)).coerceAtLeast(0f)
                        translationX = (size.width * animIdx).coerceIn(0f, maxTx)
                        scaleX = targetScaleX
                        scaleY = targetScaleY
                    }
                    .clip(PILL_SHAPE)
                    .background(MaterialTheme.colorScheme.primaryContainer),
        )

        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val isSelected = option.value == selectedValue
                val hasDiff = !isSelected && option.value in diffValues
                val contentColor by animateColorAsState(
                    targetValue =
                        if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    animationSpec = tween(180),
                    label = "slidingSegmentContentColor",
                )
                val fillAnim = remember(option.value) { Animatable(0f) }
                val syncFlash = remember(option.value) { Animatable(0f) }
                val wavePath = remember { Path() }
                var showSyncedCheck by remember(option.value) { mutableStateOf(false) }

                LaunchedEffect(syncPulseId) {
                    if (syncPulseId <= 0 || option.value !in latestSyncedValues) return@LaunchedEffect
                    val orderIdx =
                        options.filter { it.value in latestSyncedValues }
                            .indexOfFirst { it.value == option.value }
                            .coerceAtLeast(0)
                    delay(orderIdx * SYNC_STAGGER_MS)
                    showSyncedCheck = true
                    launch {
                        syncFlash.snapTo(0f)
                        syncFlash.animateTo(1f, tween(150, easing = FastOutSlowInEasing))
                        syncFlash.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
                    }
                    delay(SYNC_CHECK_VISIBLE_MS)
                    showSyncedCheck = false
                }

                val interactionModifier =
                    if (onHoldConfirm != null) {
                        Modifier
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                onClick {
                                    if (latestSelected != option.value) {
                                        latestHaptics?.click()
                                        latestOnSelect(option.value)
                                    }
                                    true
                                }
                                onLongClick(label = holdActionLabel) {
                                    latestHaptics?.confirm()
                                    latestOnHoldConfirm?.invoke(option.value)
                                    true
                                }
                            }
                            .pointerInput(option.value) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val downPos = down.position
                                    var holdConfirmed = false
                                    var holdNotified = false
                                    var cancelled = false
                                    val holdJob: Job =
                                        scope.launch {
                                            delay(HOLD_GRACE_MS)
                                            holdNotified = true
                                            latestOnHoldStateChange?.invoke(option.value, true)
                                            latestHaptics?.press()
                                            fillAnim.snapTo(0f)
                                            fillAnim.animateTo(
                                                targetValue = 1f,
                                                animationSpec =
                                                    tween(
                                                        durationMillis = HOLD_FILL_MS,
                                                        easing = LinearEasing,
                                                    ),
                                            )
                                            holdConfirmed = true
                                            latestHaptics?.confirm()
                                            latestOnHoldConfirm?.invoke(option.value)
                                            fillAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = tween(220, easing = FastOutSlowInEasing),
                                            )
                                        }

                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (holdConfirmed) {
                                                change.consume()
                                                if (!change.pressed) break
                                                continue
                                            }
                                            if (!change.pressed) break
                                            if (change.isConsumed) {
                                                cancelled = true
                                                break
                                            }
                                            val pos = change.position
                                            val dx = pos.x - downPos.x
                                            val dy = pos.y - downPos.y
                                            if (hypot(dx, dy) > touchSlop ||
                                                pos.x < 0f ||
                                                pos.x > size.width ||
                                                pos.y < 0f ||
                                                pos.y > size.height
                                            ) {
                                                cancelled = true
                                                break
                                            }
                                        }
                                    } finally {
                                        holdJob.cancel()
                                        if (holdNotified) {
                                            latestOnHoldStateChange?.invoke(option.value, false)
                                        }
                                        if (!holdConfirmed) {
                                            scope.launch {
                                                if (fillAnim.value > 0f) {
                                                    fillAnim.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
                                                    )
                                                }
                                            }
                                            if (!cancelled && latestSelected != option.value) {
                                                latestHaptics?.click()
                                                latestOnSelect(option.value)
                                            }
                                        }
                                    }
                                }
                            }
                    } else {
                        val interactionSource = remember { MutableInteractionSource() }
                        Modifier
                            .semantics { selected = isSelected }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                            ) {
                                if (!isSelected) {
                                    haptics?.click()
                                    onSelect(option.value)
                                }
                            }
                    }

                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                val pressScale = 1f - 0.03f * fillAnim.value
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .clip(PILL_SHAPE)
                            .then(interactionModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    if (onHoldConfirm != null || syncPulseId > 0) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val flash = syncFlash.value
                            if (flash > 0.01f) {
                                drawRect(color = primaryColor.copy(alpha = 0.24f * flash))
                            }
                            val fill = fillAnim.value
                            if (fill > 0.005f) {
                                val topY = size.height * (1f - fill)
                                val amp = (1f - abs(fill * 2f - 1f)) * 3.dp.toPx()
                                val phase = fill * 2.5f * PI.toFloat()
                                wavePath.reset()
                                wavePath.moveTo(0f, size.height)
                                wavePath.lineTo(0f, topY)
                                val steps = 16
                                for (i in 0..steps) {
                                    val t = i.toFloat() / steps
                                    val x = size.width * t
                                    val y = topY + sin(t * 2f * PI.toFloat() + phase) * amp
                                    wavePath.lineTo(x, y)
                                }
                                wavePath.lineTo(size.width, size.height)
                                wavePath.close()
                                drawPath(
                                    path = wavePath,
                                    color = primaryColor.copy(alpha = 0.26f + 0.14f * fill),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.padding(horizontal = if (largeFont && options.size >= 4) 4.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    ) {
                        if (option.icon != null && !(largeFont && options.size >= 3)) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier =
                                    Modifier
                                        .size(16.dp)
                                        .dampedIconCue(active = isSelected, style = IconCueStyle.BoltPop),
                            )
                        }
                        AnimatedVisibility(
                            visible = showSyncedCheck,
                            enter = scaleIn(spring(dampingRatio = 0.55f, stiffness = 480f)) + fadeIn(tween(120)),
                            exit = scaleOut(tween(160)) + fadeOut(tween(140)),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = option.label,
                            color = contentColor,
                            style =
                                if (largeFont && options.size >= 4) {
                                    MaterialTheme.typography.labelMedium
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                        if (hasDiff && !showSyncedCheck) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(5.dp)
                                        .background(primaryColor.copy(alpha = 0.85f), CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}
