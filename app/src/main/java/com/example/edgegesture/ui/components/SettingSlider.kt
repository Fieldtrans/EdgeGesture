package com.example.edgegesture.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Material 3 Expressive thick pill slider row with tabular numeric readout, tactile ticks,
 * directional value transitions, and long-press spring reset to [defaultValue] on both header and track.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingSlider(
    title: String,
    valueText: String,
    description: String?,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    defaultValue: Int? = null,
) {
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val clampedValue = value.coerceIn(range.first, range.last)
    val clampedDefault = defaultValue?.coerceIn(range.first, range.last)
    val isModified = clampedDefault != null && clampedValue != clampedDefault
    val latestHaptics by rememberUpdatedState(haptics)
    val latestValue by rememberUpdatedState(clampedValue)
    val latestDefault by rememberUpdatedState(clampedDefault)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    val displayValue = remember { Animatable(clampedValue.toFloat()) }
    var sliderValue by remember { mutableFloatStateOf(clampedValue.toFloat()) }
    var isResetting by remember { mutableStateOf(false) }
    var resetJob by remember { mutableStateOf<Job?>(null) }
    var shakeJob by remember { mutableStateOf<Job?>(null) }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(clampedValue) {
        if (!isResetting) {
            sliderValue = clampedValue.toFloat()
        }
    }

    fun triggerReset(fromValue: Float) {
        val targetDefault = latestDefault ?: return
        if (latestValue == targetDefault) {
            latestHaptics?.reject()
            shakeJob?.cancel()
            shakeJob =
                scope.launch {
                    shakeOffset.snapTo(0f)
                    shakeOffset.animateTo(7f, tween(45))
                    shakeOffset.animateTo(-6f, tween(55))
                    shakeOffset.animateTo(4f, tween(45))
                    shakeOffset.animateTo(0f, tween(45))
                }
            return
        }
        latestHaptics?.longPress()
        resetJob?.cancel()
        isResetting = true
        resetJob =
            scope.launch {
                try {
                    displayValue.snapTo(fromValue)
                    sliderValue = targetDefault.toFloat()
                    latestOnValueChange(targetDefault)
                    displayValue.animateTo(
                        targetValue = targetDefault.toFloat(),
                        animationSpec =
                            spring(
                                dampingRatio = 0.58f,
                                stiffness = 210f,
                            ),
                    )
                    latestHaptics?.confirm()
                } finally {
                    isResetting = false
                    resetJob = null
                }
            }
    }

    fun stepBy(delta: Int) {
        val next = (latestValue + delta).coerceIn(range.first, range.last)
        if (next == latestValue) return
        resetJob?.cancel()
        resetJob = null
        isResetting = false
        sliderValue = next.toFloat()
        latestHaptics?.sliderTick()
        latestOnValueChange(next)
    }

    val sliderColors =
        SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.primary,
            activeTrackColor = MaterialTheme.colorScheme.primary,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClickLabel = if (clampedDefault != null) t("重置为默认值", "Reset to default") else null,
                        onLongClick =
                            if (clampedDefault != null) {
                                { triggerReset(if (isResetting) displayValue.value else sliderValue) }
                            } else {
                                null
                            },
                    ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier.graphicsLayer {
                            translationX = shakeOffset.value
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (isModified) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(5.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                            )
                        }
                        AnimatedContent(
                            targetState = clampedValue to valueText,
                            transitionSpec = {
                                when {
                                    targetState.first > initialState.first -> {
                                        (
                                            slideInVertically(animationSpec = tween(220)) { it } +
                                                fadeIn(animationSpec = tween(180))
                                        ) togetherWith (
                                            slideOutVertically(animationSpec = tween(220)) { -it } +
                                                fadeOut(animationSpec = tween(150))
                                        )
                                    }

                                    targetState.first < initialState.first -> {
                                        (
                                            slideInVertically(animationSpec = tween(220)) { -it } +
                                                fadeIn(animationSpec = tween(180))
                                        ) togetherWith (
                                            slideOutVertically(animationSpec = tween(220)) { it } +
                                                fadeOut(animationSpec = tween(150))
                                        )
                                    }

                                    else -> {
                                        fadeIn(animationSpec = tween(120)) togetherWith fadeOut(animationSpec = tween(100))
                                    }
                                }
                            },
                            label = "sliderValueReadoutTransition",
                        ) { (_, text) ->
                            Text(
                                text = text,
                                style =
                                    MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SliderStepButton(
                icon = Icons.Rounded.Remove,
                enabled = clampedValue > range.first,
                description = t("减 1", "Decrease by 1"),
                onStep = { stepBy(-1) },
            )
            Slider(
                value = (if (isResetting) displayValue.value else sliderValue).coerceIn(range.first.toFloat(), range.last.toFloat()),
                onValueChange = { next ->
                    resetJob?.cancel()
                    resetJob = null
                    isResetting = false
                    val clamped = next.coerceIn(range.first.toFloat(), range.last.toFloat())
                    sliderValue = clamped
                    val rounded = clamped.roundToInt().coerceIn(range.first, range.last)
                    if (rounded != latestValue) {
                        latestHaptics?.sliderTick()
                        latestOnValueChange(rounded)
                    }
                },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                interactionSource = interactionSource,
                colors = sliderColors,
                thumb = {
                    SliderDefaults.Thumb(
                        interactionSource = interactionSource,
                        colors = sliderColors,
                        thumbSize = DpSize(4.dp, 26.dp),
                    )
                },
                track = { sliderState ->
                    SliderDefaults.Track(
                        sliderState = sliderState,
                        colors = sliderColors,
                        drawStopIndicator = null,
                        thumbTrackGapSize = 6.dp,
                        trackInsideCornerSize = 2.dp,
                        modifier = Modifier.height(14.dp),
                    )
                },
                modifier =
                    Modifier
                        .weight(1f)
                        .pointerInput(clampedDefault) {
                            if (clampedDefault == null) return@pointerInput
                            val touchSlop = viewConfiguration.touchSlop
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                val downPos = down.position
                                val startValue = if (isResetting) displayValue.value else sliderValue
                                var longPressTriggered = false
                                val holdJob =
                                    scope.launch {
                                        delay(LONG_PRESS_RESET_MS)
                                        longPressTriggered = true
                                        triggerReset(startValue)
                                    }

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (longPressTriggered) {
                                            change.consume()
                                            if (!change.pressed) break
                                            continue
                                        }
                                        if (!change.pressed) break
                                        val dx = change.position.x - downPos.x
                                        val dy = change.position.y - downPos.y
                                        if (hypot(dx, dy) > touchSlop) {
                                            holdJob.cancel()
                                        }
                                    }
                                } finally {
                                    holdJob.cancel()
                                }
                            }
                        },
            )
            SliderStepButton(
                icon = Icons.Rounded.Add,
                enabled = clampedValue < range.last,
                description = t("加 1", "Increase by 1"),
                onStep = { stepBy(1) },
            )
        }
    }
}

@Composable
private fun SliderStepButton(
    icon: ImageVector,
    enabled: Boolean,
    description: String,
    onStep: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnStep by rememberUpdatedState(onStep)
    val pressState = rememberPhysicalPressState()

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .size(32.dp)
                .alpha(if (enabled) 1f else 0.34f)
                .semantics {
                    role = Role.Button
                    contentDescription = description
                }
                .then(
                    if (enabled) {
                        Modifier.physicalPressSurface(
                            state = pressState,
                            shape = CircleShape,
                            discColor = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        Modifier
                    },
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (!latestEnabled) return@awaitEachGesture
                        down.consume()
                        latestOnStep()
                        val repeatJob =
                            scope.launch {
                                delay(STEP_HOLD_INITIAL_DELAY_MS)
                                while (latestEnabled) {
                                    latestOnStep()
                                    delay(STEP_HOLD_REPEAT_INTERVAL_MS)
                                }
                            }
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                            }
                        } finally {
                            repeatJob.cancel()
                        }
                    }
                },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private const val LONG_PRESS_RESET_MS = 450L
private const val STEP_HOLD_INITIAL_DELAY_MS = 380L
private const val STEP_HOLD_REPEAT_INTERVAL_MS = 65L
