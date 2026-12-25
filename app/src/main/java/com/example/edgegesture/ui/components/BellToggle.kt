package com.example.edgegesture.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import kotlinx.coroutines.launch

private val BellEmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Semantic damped micro-animation styles inspired by React Bits `Bell Toggle`.
 */
enum class IconCueStyle {
    BellSwing,
    VibrationShake,
    BoltPop,
}

/**
 * Triggers a one-shot damped physical micro-animation on an icon when [active] transitions to `true`.
 * Does not fire on initial composition.
 */
@Composable
fun Modifier.dampedIconCue(
    active: Boolean,
    style: IconCueStyle = IconCueStyle.BellSwing,
): Modifier {
    var previous by remember { mutableStateOf(active) }
    val rotation = remember { Animatable(0f) }
    val translationX = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val density = LocalDensity.current

    LaunchedEffect(active, style) {
        if (active && !previous) {
            when (style) {
                IconCueStyle.BellSwing -> {
                    rotation.snapTo(0f)
                    rotation.animateTo(
                        targetValue = 0f,
                        animationSpec =
                            keyframes {
                                durationMillis = 500
                                22f at 70
                                -18f at 160
                                12f at 250
                                -7f at 335
                                3f at 420
                                0f at 500
                            },
                    )
                }

                IconCueStyle.VibrationShake -> {
                    val unitPx = with(density) { 1.dp.toPx() }
                    launch {
                        translationX.snapTo(0f)
                        translationX.animateTo(
                            targetValue = 0f,
                            animationSpec =
                                keyframes {
                                    durationMillis = 320
                                    (4f * unitPx) at 45
                                    (-4f * unitPx) at 105
                                    (2.5f * unitPx) at 170
                                    (-1.5f * unitPx) at 240
                                    0f at 320
                                },
                        )
                    }
                    rotation.snapTo(0f)
                    rotation.animateTo(
                        targetValue = 0f,
                        animationSpec =
                            keyframes {
                                durationMillis = 320
                                6f at 50
                                -6f at 120
                                3f at 200
                                0f at 320
                            },
                    )
                }

                IconCueStyle.BoltPop -> {
                    launch {
                        scale.snapTo(1f)
                        scale.animateTo(
                            targetValue = 1f,
                            animationSpec =
                                keyframes {
                                    durationMillis = 320
                                    1.24f at 85
                                    0.94f at 195
                                    1f at 320
                                },
                        )
                    }
                    rotation.snapTo(0f)
                    rotation.animateTo(
                        targetValue = 0f,
                        animationSpec =
                            keyframes {
                                durationMillis = 320
                                -10f at 80
                                5f at 190
                                0f at 320
                            },
                    )
                }
            }
        }
        previous = active
    }

    val pivot =
        if (style == IconCueStyle.BellSwing) {
            TransformOrigin(0.5f, 0.18f)
        } else {
            TransformOrigin.Center
        }

    return this.graphicsLayer {
        transformOrigin = pivot
        rotationZ = rotation.value
        this.translationX = translationX.value
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Material 3 Compose adaptation of React Bits `Bell Toggle`:
 * pill-shaped binary reminder/notification toggle with damped pendulum bell swing,
 * label crossfade, and reserved width so surrounding layout never shifts.
 */
@Composable
fun BellToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    inactiveLabel: String,
    activeLabel: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    activeIcon: ImageVector = Icons.Rounded.NotificationsActive,
    inactiveIcon: ImageVector = Icons.Rounded.NotificationsNone,
) {
    val haptics = LocalAppHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val containerColorState =
        animateColorAsState(
            targetValue =
                if (checked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            animationSpec = tween(durationMillis = 200, easing = BellEmphasizedEasing),
            label = "bellToggleContainer",
        )
    val contentColor by animateColorAsState(
        targetValue =
            if (checked) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        animationSpec = tween(durationMillis = 200, easing = BellEmphasizedEasing),
        label = "bellToggleContent",
    )
    val pressScaleState =
        animateFloatAsState(
            targetValue = if (pressed && enabled) 0.95f else 1f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = 480f),
            label = "bellTogglePressScale",
        )

    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Transparent,
        contentColor = contentColor,
        modifier =
            modifier
                .alpha(if (enabled) 1f else 0.38f)
                .graphicsLayer {
                    val scale = pressScaleState.value
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(50))
                .drawBehind {
                    drawRect(color = containerColorState.value)
                }
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Switch,
                    onValueChange = { next ->
                        haptics?.toggle(next)
                        onCheckedChange(next)
                    },
                ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (checked) activeIcon else inactiveIcon,
                contentDescription = null,
                modifier =
                    Modifier
                        .size(18.dp)
                        .dampedIconCue(active = checked, style = IconCueStyle.BellSwing),
            )
            Box(contentAlignment = Alignment.CenterStart) {
                // Reserve width for the longer label so toggling never shifts adjacent UI.
                Text(
                    text = inactiveLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                )
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                )
                AnimatedContent(
                    targetState = checked,
                    transitionSpec = {
                        (
                            fadeIn(animationSpec = tween(180)) +
                                slideInVertically(animationSpec = tween(180, easing = BellEmphasizedEasing)) { h ->
                                    if (targetState) h / 3 else -h / 3
                                }
                        ) togetherWith (
                            fadeOut(animationSpec = tween(140)) +
                                slideOutVertically(animationSpec = tween(140, easing = BellEmphasizedEasing)) { h ->
                                    if (targetState) -h / 3 else h / 3
                                }
                        )
                    },
                    label = "bellToggleLabel",
                ) { isActive ->
                    Text(
                        text = if (isActive) activeLabel else inactiveLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
