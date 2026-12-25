package com.example.edgegesture.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.rememberUpdatedState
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

private val PressSpring = spring<Float>(dampingRatio = 0.55f, stiffness = 420f)
private val DiscExpandEasing = FastOutSlowInEasing

/**
 * Tracks live pointer contact directly on `PointerEventPass.Initial` (0ms latency even inside `LazyColumn`)
 * and drives a single expanding circular disc + 3D spring press state purely in draw/layer phases.
 */
@Stable
class PhysicalPressState internal constructor() {
    var pressed by mutableStateOf(false)
        internal set

    var pressPosition by mutableStateOf(Offset.Zero)
        internal set

    var size by mutableStateOf(IntSize.Zero)
        internal set

    internal var hasDiscCenter by mutableStateOf(false)
    internal val discCenterOffset = mutableStateOf(Offset.Zero)
    internal val discFraction = Animatable(0f)
    internal val discAlpha = Animatable(0f)
    internal val scaleAnim = Animatable(1f)
    internal val rotXAnim = Animatable(0f)
    internal val rotYAnim = Animatable(0f)
    internal val rotZAnim = Animatable(0f)

    private var expandJob: Job? = null
    private var alphaJob: Job? = null
    private var fadeJob: Job? = null
    private var scaleJob: Job? = null
    private var tiltJob: Job? = null

    internal fun onDown(
        scope: CoroutineScope,
        downPos: Offset,
        maxTiltDegrees: Float,
        pressedScale: Float,
    ) {
        pressed = true
        pressPosition = downPos
        discCenterOffset.value = downPos
        hasDiscCenter = true

        fadeJob?.cancel()
        expandJob?.cancel()
        alphaJob?.cancel()
        expandJob =
            scope.launch {
                discFraction.snapTo(0f)
                discFraction.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 280, easing = DiscExpandEasing),
                )
            }
        alphaJob =
            scope.launch {
                discAlpha.animateTo(
                    targetValue = 0.22f,
                    animationSpec = tween(durationMillis = 90, easing = DiscExpandEasing),
                )
            }

        scaleJob?.cancel()
        scaleJob =
            scope.launch {
                scaleAnim.animateTo(pressedScale, PressSpring)
            }
        animateTilt(scope, downPos, maxTiltDegrees)
    }

    internal fun onMove(
        scope: CoroutineScope,
        pos: Offset,
        maxTiltDegrees: Float,
    ) {
        pressPosition = pos
        discCenterOffset.value = pos
        hasDiscCenter = true
        animateTilt(scope, pos, maxTiltDegrees)
    }

    internal fun onRelease(
        scope: CoroutineScope,
        cancelled: Boolean,
        downTime: Long,
    ) {
        pressed = false
        scaleJob?.cancel()
        scaleJob =
            scope.launch {
                scaleAnim.animateTo(1f, PressSpring)
            }
        tiltJob?.cancel()
        tiltJob =
            scope.launch {
                launch { rotXAnim.animateTo(0f, PressSpring) }
                launch { rotYAnim.animateTo(0f, PressSpring) }
                launch { rotZAnim.animateTo(0f, PressSpring) }
            }

        fadeJob?.cancel()
        if (cancelled) {
            expandJob?.cancel()
            alphaJob?.cancel()
            fadeJob =
                scope.launch {
                    discAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 160, easing = DiscExpandEasing),
                    )
                }
        } else {
            val activeAlphaJob = alphaJob
            fadeJob =
                scope.launch {
                    val elapsed = System.currentTimeMillis() - downTime
                    val remaining = (120L - elapsed).coerceAtLeast(0L)
                    if (remaining > 0L) delay(remaining)
                    activeAlphaJob?.join()
                    discAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 240, easing = DiscExpandEasing),
                    )
                }
        }
    }

    private fun animateTilt(
        scope: CoroutineScope,
        pos: Offset,
        maxTiltDegrees: Float,
    ) {
        val currentSize = size
        val normX =
            if (currentSize.width > 0) {
                ((pos.x / currentSize.width.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
            } else {
                0f
            }
        val normY =
            if (currentSize.height > 0) {
                ((pos.y / currentSize.height.toFloat()) * 2f - 1f).coerceIn(-1f, 1f)
            } else {
                0f
            }
        val targetRotX = -normY * maxTiltDegrees
        val targetRotY = normX * maxTiltDegrees
        val targetRotZ = normX * normY * 1.4f
        tiltJob?.cancel()
        tiltJob =
            scope.launch {
                launch { rotXAnim.animateTo(targetRotX, PressSpring) }
                launch { rotYAnim.animateTo(targetRotY, PressSpring) }
                launch { rotZAnim.animateTo(targetRotZ, PressSpring) }
            }
    }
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
    val latestMaxTilt by rememberUpdatedState(maxTiltDegrees)
    val latestPressedScale by rememberUpdatedState(pressedScale)
    val latestOnPressDown by rememberUpdatedState(onPressDown)
    val latestDiscColor by rememberUpdatedState(discColor)

    return this
        .onSizeChanged { state.size = it }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val downPos = down.position
                val downTime = System.currentTimeMillis()
                state.onDown(scope, downPos, latestMaxTilt, latestPressedScale)
                latestOnPressDown?.invoke()

                var cancelled = false
                try {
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
                        state.onMove(scope, pos, latestMaxTilt)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    cancelled = true
                    throw e
                } finally {
                    state.onRelease(scope, cancelled, downTime)
                }
            }
        }
        .graphicsLayer {
            scaleX = state.scaleAnim.value
            scaleY = state.scaleAnim.value
            rotationX = state.rotXAnim.value
            rotationY = state.rotYAnim.value
            rotationZ = state.rotZAnim.value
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
                    if (state.hasDiscCenter) {
                        state.discCenterOffset.value
                    } else {
                        Offset(size.width / 2f, size.height / 2f)
                    }
                drawCircle(
                    color = latestDiscColor.copy(alpha = alpha),
                    radius = maxRadius * state.discFraction.value,
                    center = center,
                )
            }
        }
}
