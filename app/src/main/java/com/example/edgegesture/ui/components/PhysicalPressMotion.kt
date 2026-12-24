package com.example.edgegesture.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Tracks live pointer contact directly on `PointerEventPass.Initial` (0ms latency even inside `LazyColumn`)
 * and drives a single expanding circular disc + 3D spring press state.
 */
@Stable
class PhysicalPressState internal constructor() {
    var pressed by mutableStateOf(false)
        internal set

    var pressPosition by mutableStateOf(Offset.Zero)
        internal set

    var size by mutableStateOf(IntSize.Zero)
        internal set

    internal val discFraction = Animatable(0f)
    internal val discAlpha = Animatable(0f)
    internal val discCenter = Animatable(Offset.Zero, Offset.VectorConverter)
}

@Composable
fun rememberPhysicalPressState(): PhysicalPressState {
    return remember { PhysicalPressState() }
}

/**
 * Applies physical spring scale + directional 3D tilt + a single expanding circular disc overlay.
 * Observes `PointerEventPass.Initial` without consuming normal gestures, so `clickable`/`toggleable`
 * and `LazyColumn` scrolling remain unaffected. Pair with `indication = null` to avoid duplicate ripples.
 */
@Composable
fun Modifier.physicalPressSurface(
    state: PhysicalPressState,
    shape: Shape,
    discColor: Color,
    maxTiltDegrees: Float = 7.0f,
    pressedScale: Float = 0.945f,
    onPressDown: (() -> Unit)? = null,
): Modifier {
    val scope = rememberCoroutineScope()
    val normX =
        if (state.size.width > 0) {
            ((state.pressPosition.x / state.size.width.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
        } else {
            0f
        }
    val normY =
        if (state.size.height > 0) {
            ((state.pressPosition.y / state.size.height.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
        } else {
            0f
        }

    val scale by animateFloatAsState(
        targetValue = if (state.pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "physicalPressScale",
    )
    val rotX by animateFloatAsState(
        targetValue = if (state.pressed) -normY * maxTiltDegrees else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "physicalPressRotX",
    )
    val rotY by animateFloatAsState(
        targetValue = if (state.pressed) normX * maxTiltDegrees else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "physicalPressRotY",
    )
    val rotZ by animateFloatAsState(
        targetValue = if (state.pressed) normX * normY * 1.4f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "physicalPressRotZ",
    )

    return this
        .onSizeChanged { state.size = it }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val downPos = down.position
                val downTime = System.currentTimeMillis()
                state.pressPosition = downPos
                state.pressed = true
                onPressDown?.invoke()

                scope.launch {
                    state.discCenter.snapTo(downPos)
                }
                val expandJob =
                    scope.launch {
                        state.discFraction.snapTo(0f)
                        state.discFraction.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                        )
                    }
                val alphaJob =
                    scope.launch {
                        state.discAlpha.animateTo(
                            targetValue = 0.22f,
                            animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                        )
                    }

                var cancelled = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.type == PointerEventType.Exit) {
                        cancelled = true
                        break
                    }
                    if (!change.pressed) break
                    if (event.type == PointerEventType.Move && change.isConsumed) {
                        cancelled = true
                        break
                    }
                    val pos = change.position
                    if (pos.x < 0f || pos.x > size.width || pos.y < 0f || pos.y > size.height) {
                        cancelled = true
                        break
                    }
                    state.pressPosition = pos
                    scope.launch {
                        state.discCenter.snapTo(pos)
                    }
                }

                state.pressed = false
                if (cancelled) {
                    expandJob.cancel()
                    alphaJob.cancel()
                    scope.launch {
                        state.discAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                        )
                    }
                } else {
                    scope.launch {
                        val elapsed = System.currentTimeMillis() - downTime
                        val remaining = (120L - elapsed).coerceAtLeast(0L)
                        if (remaining > 0L) delay(remaining)
                        alphaJob.join()
                        state.discAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                        )
                    }
                }
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            rotationX = rotX
            rotationY = rotY
            rotationZ = rotZ
            cameraDistance = 9f * density
            clip = true
            this.shape = shape
        }
        .drawWithContent {
            drawContent()
            val alpha = state.discAlpha.value
            if (alpha > 0.002f) {
                val maxRadius = hypot(size.width, size.height) * 0.90f
                val center =
                    if (state.discCenter.value == Offset.Zero) {
                        Offset(size.width / 2f, size.height / 2f)
                    } else {
                        state.discCenter.value
                    }
                drawCircle(
                    color = discColor.copy(alpha = alpha),
                    radius = maxRadius * state.discFraction.value,
                    center = center,
                )
            }
        }
}
