package com.example.edgegesture.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import kotlin.math.abs

private val TRACK_WIDTH = 56.dp
private val TRACK_HEIGHT = 32.dp
private val TRACK_PADDING = 4.dp
private val THUMB_BASE_SIZE = 24.dp
private val TRACK_SHAPE = RoundedCornerShape(50)

/**
 * Material 3 Compose adaptation of React Bits `SquishSwitch`:
 * elastic spring travel, mid-flight thumb stretch & landing squish, track breathing,
 * and interactive press-elongation/drag support.
 *
 * When [onCheckedChange] is `null`, the switch is purely visual so a parent `toggleable` row can own clicks.
 */
@Composable
fun SquishSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalAppHaptics.current
    val density = LocalDensity.current
    val latestHaptics by rememberUpdatedState(haptics)
    val latestChecked by rememberUpdatedState(checked)
    val latestOnCheckedChange by rememberUpdatedState(onCheckedChange)

    var lastChecked by remember { mutableStateOf(checked) }
    var isPressed by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val squishPulse = remember { Animatable(0f) }

    LaunchedEffect(checked) {
        if (checked != lastChecked) {
            lastChecked = checked
            squishPulse.snapTo(0f)
            squishPulse.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 70, easing = FastOutSlowInEasing),
            )
            squishPulse.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.42f, stiffness = 420f),
            )
        }
    }

    val targetProgress = dragFraction ?: if (checked) 1f else 0f
    val progressState =
        animateFloatAsState(
            targetValue = targetProgress,
            animationSpec = spring(dampingRatio = 0.56f, stiffness = 460f),
            label = "squishSwitchProgress",
        )

    val trackColorState =
        animateColorAsState(
            targetValue =
                if (checked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            animationSpec = tween(durationMillis = 180),
            label = "squishSwitchTrackColor",
        )
    val thumbColorState =
        animateColorAsState(
            targetValue =
                if (checked) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.outline
                },
            animationSpec = tween(durationMillis = 180),
            label = "squishSwitchThumbColor",
        )
    val borderColorState =
        animateColorAsState(
            targetValue =
                if (checked) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.outline
                },
            animationSpec = tween(durationMillis = 180),
            label = "squishSwitchBorderColor",
        )

    val pressStretch by animateDpAsState(
        targetValue = if (isPressed) 6.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "squishSwitchPressStretch",
    )
    val pressScaleState =
        animateFloatAsState(
            targetValue = if (isPressed) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
            label = "squishSwitchPressScale",
        )

    val squish = squishPulse.value.coerceIn(0f, 1.25f)
    val thumbWidth = THUMB_BASE_SIZE + pressStretch + (7.dp * squish)
    val thumbHeight = (THUMB_BASE_SIZE - (2.dp * squish)).coerceAtLeast(20.dp)
    val travelRangePx = with(density) { (TRACK_WIDTH - TRACK_PADDING * 2 - thumbWidth).coerceAtLeast(0.dp).toPx() }
    val paddingPx = with(density) { TRACK_PADDING.toPx() }
    val maxTravelPx = with(density) { (TRACK_WIDTH - TRACK_PADDING * 2 - THUMB_BASE_SIZE).toPx() }
    val touchSlopPx = with(density) { 6.dp.toPx() }
    val borderStrokePx = with(density) { 1.5.dp.toPx() }

    val interactiveModifier =
        if (onCheckedChange != null && enabled) {
            Modifier
                .semantics {
                    role = Role.Switch
                    toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                }
                .pointerInput(maxTravelPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val downX = down.position.x
                        val initialChecked = latestChecked
                        val initialProgress = if (initialChecked) 1f else 0f
                        isPressed = true
                        latestHaptics?.press()
                        var dragged = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val dx = change.position.x - downX
                                if (abs(dx) > touchSlopPx) {
                                    dragged = true
                                }
                                if (dragged && maxTravelPx > 0f) {
                                    dragFraction = (initialProgress + dx / maxTravelPx).coerceIn(0f, 1f)
                                    change.consume()
                                }
                                if (!change.pressed) {
                                    change.consume()
                                    val next =
                                        if (dragged) {
                                            (dragFraction ?: initialProgress) >= 0.5f
                                        } else {
                                            !initialChecked
                                        }
                                    dragFraction = null
                                    isPressed = false
                                    if (next != initialChecked) {
                                        latestHaptics?.toggle(next)
                                        latestOnCheckedChange?.invoke(next)
                                    }
                                    break
                                }
                            }
                        } finally {
                            dragFraction = null
                            isPressed = false
                        }
                    }
                }
        } else {
            Modifier
        }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier =
            modifier
                .alpha(if (enabled) 1f else 0.38f)
                .then(interactiveModifier)
                .graphicsLayer {
                    val s = squishPulse.value.coerceIn(0f, 1.25f)
                    val p = pressScaleState.value
                    scaleX = 1f + 0.04f * s + 0.03f * p
                    scaleY = 1f - 0.05f * s - 0.04f * p
                }
                .width(TRACK_WIDTH)
                .height(TRACK_HEIGHT)
                .clip(TRACK_SHAPE)
                .drawBehind {
                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                    drawRoundRect(color = trackColorState.value, cornerRadius = corner)
                    val border = borderColorState.value
                    if (border.alpha > 0.004f) {
                        drawRoundRect(
                            color = border,
                            cornerRadius = corner,
                            style = Stroke(width = borderStrokePx),
                        )
                    }
                },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .offset {
                        val thumbOffsetXPx = paddingPx + travelRangePx * progressState.value.coerceIn(0f, 1f)
                        IntOffset(thumbOffsetXPx.toInt(), 0)
                    }
                    .width(thumbWidth)
                    .height(thumbHeight)
                    .clip(TRACK_SHAPE)
                    .drawBehind {
                        drawRect(color = thumbColorState.value)
                    },
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            val checkProgress = progressState.value.coerceIn(0f, 1f)
                            alpha = if (checkProgress > 0.05f) checkProgress else 0f
                            val scale = 0.5f + 0.5f * checkProgress
                            scaleX = scale
                            scaleY = scale
                        },
            )
        }
    }
}
