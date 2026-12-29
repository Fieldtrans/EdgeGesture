package com.example.edgegesture

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.WindowManager
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.logging.AppLogger
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicLong

/**
 * Plan A scroll-to-top / scroll-to-bottom engine.
 *
 * LSPosed path (system_server):
 * 1. Injects a brief burst of `ACTION_SCROLL` (`SOURCE_TOUCHSCREEN`, `AXIS_VSCROLL`) events at the
 *    screen center — works on RecyclerView, ScrollView, NestedScrollView, WebView/Chrome, Compose
 *    LazyColumn, and Telegram without showing a mouse cursor or triggering pull-to-refresh.
 * 2. Follows up with short, ultra-high-velocity linear flings so custom touch-only lists and very
 *    long feeds also reach the top/bottom quickly. For `TOP`, drag distance stays capped below the
 *    typical `SwipeRefreshLayout` pull-to-refresh threshold (~136dp) while preserving high release
 *    velocity.
 * 3. Cancels immediately on any new physical touch (`cancel()`), screen-off, or subsequent trigger.
 */
object ScrollActionEngine {
    enum class Direction {
        TOP,
        BOTTOM,
    }

    internal data class FlingSpec(
        val x: Float,
        val startY: Float,
        val endY: Float,
        val durationMs: Long,
        val steps: Int,
        val repeatCount: Int,
        val intervalMs: Long,
    )

    internal data class ScrollNodeCandidate(
        val id: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val supportsForward: Boolean,
        val supportsBackward: Boolean,
    ) {
        val area: Long
            get() = (right - left).coerceAtLeast(0).toLong() * (bottom - top).coerceAtLeast(0).toLong()

        fun contains(
            x: Float,
            y: Float,
        ): Boolean = x >= left && x <= right && y >= top && y <= bottom
    }

    internal sealed class ScrollNodeSelection {
        data class Scrollable(val candidateId: Int) : ScrollNodeSelection()

        data object AlreadyAtBoundary : ScrollNodeSelection()

        data object NoneFound : ScrollNodeSelection()
    }

    private data class ActiveStroke(
        val contextRef: WeakReference<Context>,
        val downTime: Long,
        @Volatile var lastX: Float,
        @Volatile var lastY: Float,
    )

    internal const val INITIAL_SETTLE_DELAY_MS = 50L
    internal const val WHEEL_BURST_COUNT = 10
    internal const val WHEEL_BURST_INTERVAL_MS = 6L
    internal const val WHEEL_VSCROLL_MAGNITUDE = 48f
    internal const val TOP_FLING_DISTANCE_DP = 96f
    internal const val BOTTOM_FLING_DISTANCE_DP = 185f
    internal const val TOP_FLING_DURATION_MS = 26L
    internal const val BOTTOM_FLING_DURATION_MS = 34L
    internal const val TOP_FLING_STEPS = 4
    internal const val BOTTOM_FLING_STEPS = 5
    internal const val FLING_REPEAT_COUNT = 1
    internal const val FLING_INTERVAL_MS = 125L
    internal const val ACCESSIBILITY_FLING_DURATION_MS = 34L
    internal const val ACCESSIBILITY_NODE_MAX_STEPS = 16
    internal const val ACCESSIBILITY_NODE_STEP_INTERVAL_MS = 55L

    private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0
    private const val UP_AFTER_LAST_MOVE_MS = 2L
    private const val WHEEL_TO_FLING_GAP_MS = 16L

    private val mainHandlerLock = Any()
    private val scheduleLock = Any()
    private val generation = AtomicLong(0L)
    private val pendingRunnables = mutableListOf<Runnable>()

    @Volatile private var mainHandler: Handler? = null

    @Volatile private var activeStroke: ActiveStroke? = null

    @Volatile private var cachedSetDisplayIdMethod: Method? = null

    @Volatile private var cachedImInjectMethod: Method? = null

    @Volatile private var cachedImgInject: Pair<Any, Method>? = null

    fun scrollToTop(context: Context) {
        startScroll(context, Direction.TOP)
    }

    fun scrollToBottom(context: Context) {
        startScroll(context, Direction.BOTTOM)
    }

    fun cancel() {
        generation.incrementAndGet()
        clearPendingAndAbortStroke()
    }

    internal fun computeFlingSpec(
        direction: Direction,
        screenWidth: Float,
        screenHeight: Float,
        density: Float,
        forAccessibilityGesture: Boolean = false,
    ): FlingSpec {
        val safeW = screenWidth.coerceAtLeast(100f)
        val safeH = screenHeight.coerceAtLeast(100f)
        val safeDensity = density.coerceAtLeast(1f)
        val centerX = safeW * 0.5f

        return when (direction) {
            Direction.TOP -> {
                // Keep drag distance below SwipeRefreshLayout's ~136dp pull-to-refresh threshold.
                val desiredPx = TOP_FLING_DISTANCE_DP * safeDensity
                val maxPx = (safeH * 0.16f).coerceAtLeast(56f * safeDensity)
                val dist = desiredPx.coerceAtMost(maxPx).coerceAtMost(safeH * 0.30f)
                val startY = (safeH * 0.44f).coerceIn(safeH * 0.25f, safeH * 0.60f)
                val endY = (startY + dist).coerceAtMost(safeH * 0.80f)
                FlingSpec(
                    x = centerX,
                    startY = startY,
                    endY = endY,
                    durationMs = if (forAccessibilityGesture) ACCESSIBILITY_FLING_DURATION_MS else TOP_FLING_DURATION_MS,
                    steps = TOP_FLING_STEPS,
                    repeatCount = FLING_REPEAT_COUNT,
                    intervalMs = FLING_INTERVAL_MS,
                )
            }

            Direction.BOTTOM -> {
                val desiredPx = BOTTOM_FLING_DISTANCE_DP * safeDensity
                val maxPx = (safeH * 0.34f).coerceAtLeast(80f * safeDensity)
                val dist = desiredPx.coerceAtMost(maxPx).coerceAtMost(safeH * 0.45f)
                val startY = (safeH * 0.64f).coerceIn(safeH * 0.45f, safeH * 0.78f)
                val endY = (startY - dist).coerceAtLeast(safeH * 0.20f)
                FlingSpec(
                    x = centerX,
                    startY = startY,
                    endY = endY,
                    durationMs = if (forAccessibilityGesture) ACCESSIBILITY_FLING_DURATION_MS else BOTTOM_FLING_DURATION_MS,
                    steps = BOTTOM_FLING_STEPS,
                    repeatCount = FLING_REPEAT_COUNT,
                    intervalMs = FLING_INTERVAL_MS,
                )
            }
        }
    }

    internal fun selectScrollCandidate(
        candidates: List<ScrollNodeCandidate>,
        direction: Direction,
        screenWidth: Float,
        screenHeight: Float,
    ): ScrollNodeSelection {
        val centerX = screenWidth * 0.5f
        val centerY = screenHeight * 0.5f
        val minW = screenWidth * 0.25f
        val minH = screenHeight * 0.18f

        val qualified =
            candidates.filter { node ->
                (node.right - node.left) >= minW &&
                    (node.bottom - node.top) >= minH &&
                    (node.supportsForward || node.supportsBackward)
            }
        if (qualified.isEmpty()) return ScrollNodeSelection.NoneFound

        val comparator =
            compareByDescending<ScrollNodeCandidate> { it.contains(centerX, centerY) }
                .thenByDescending { it.area }

        val actionable =
            qualified.filter { node ->
                when (direction) {
                    Direction.TOP -> node.supportsBackward
                    Direction.BOTTOM -> node.supportsForward
                }
            }
        val bestActionable = actionable.sortedWith(comparator).firstOrNull()
        if (bestActionable != null) {
            return ScrollNodeSelection.Scrollable(bestActionable.id)
        }

        // A prominent scrollable container exists on screen and explicitly only exposes the
        // opposite scroll direction, which means it is already resting at the requested edge.
        val oppositeOnly =
            qualified.any { node ->
                when (direction) {
                    Direction.TOP -> node.supportsForward && !node.supportsBackward
                    Direction.BOTTOM -> node.supportsBackward && !node.supportsForward
                }
            }
        return if (oppositeOnly) {
            ScrollNodeSelection.AlreadyAtBoundary
        } else {
            ScrollNodeSelection.NoneFound
        }
    }

    private fun startScroll(
        context: Context,
        direction: Direction,
    ) {
        val appContext = context.applicationContext ?: context
        val runGen = generation.incrementAndGet()
        clearPendingAndAbortStroke()

        val bounds = screenBounds(appContext)
        val density = appContext.resources.displayMetrics.density.coerceAtLeast(1f)
        val flingSpec = computeFlingSpec(direction, bounds.first, bounds.second, density)
        val centerX = bounds.first * 0.5f
        val centerY = bounds.second * 0.5f
        val vScroll = if (direction == Direction.TOP) WHEEL_VSCROLL_MAGNITUDE else -WHEEL_VSCROLL_MAGNITUDE

        AppLogger.i(
            "Action",
            "scrollTo${if (direction == Direction.TOP) "Top" else "Bottom"} " +
                "y=${flingSpec.startY.toInt()}->${flingSpec.endY.toInt()} flings=${flingSpec.repeatCount}",
        )

        // Stage 1: rapid generic vertical scroll burst (zero pull-to-refresh, zero mouse cursor).
        for (i in 0 until WHEEL_BURST_COUNT) {
            val delay = INITIAL_SETTLE_DELAY_MS + i * WHEEL_BURST_INTERVAL_MS
            schedule(delay, runGen) {
                if (!DeviceState.canRunGestures(appContext)) {
                    cancel()
                    return@schedule
                }
                injectWheelScroll(appContext, centerX, centerY, vScroll)
            }
        }

        // Stage 2: fast linear fling burst for touch-only views & deep scroll lists.
        val flingBaseDelay =
            INITIAL_SETTLE_DELAY_MS +
                WHEEL_BURST_COUNT * WHEEL_BURST_INTERVAL_MS +
                WHEEL_TO_FLING_GAP_MS
        for (flingIndex in 0 until flingSpec.repeatCount) {
            val startDelay = flingBaseDelay + flingIndex * flingSpec.intervalMs
            schedule(startDelay, runGen) {
                if (!DeviceState.canRunGestures(appContext)) {
                    cancel()
                    return@schedule
                }
                dispatchLinearFling(appContext, flingSpec, runGen)
            }
        }
    }

    private fun dispatchLinearFling(
        context: Context,
        spec: FlingSpec,
        runGen: Long,
    ) {
        if (generation.get() != runGen) return
        val downTime = SystemClock.uptimeMillis()
        val stroke = ActiveStroke(WeakReference(context), downTime, spec.x, spec.startY)
        synchronized(scheduleLock) {
            if (generation.get() != runGen) return
            activeStroke = stroke
        }
        InputInjectionGuard.registerTap(downTime)
        val downOk = injectTouch(context, downTime, downTime, MotionEvent.ACTION_DOWN, spec.x, spec.startY)
        if (!downOk) {
            synchronized(scheduleLock) {
                if (activeStroke === stroke) activeStroke = null
            }
            return
        }

        val steps = spec.steps.coerceAtLeast(2)
        for (i in 1..steps) {
            val fraction = i.toFloat() / steps.toFloat()
            val stepY = spec.startY + (spec.endY - spec.startY) * fraction
            val delayMs = ((spec.durationMs * i) / steps).coerceAtLeast(1L)
            schedule(delayMs, runGen) {
                if (!isStrokeActive(context, stroke, runGen)) return@schedule
                stroke.lastY = stepY
                injectTouch(
                    context = context,
                    downTime = downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_MOVE,
                    x = spec.x,
                    y = stepY,
                )
            }
        }

        schedule(spec.durationMs + UP_AFTER_LAST_MOVE_MS, runGen) {
            val shouldFinish =
                synchronized(scheduleLock) {
                    if (generation.get() == runGen && activeStroke === stroke) {
                        activeStroke = null
                        true
                    } else {
                        false
                    }
                }
            if (shouldFinish && DeviceState.canRunGestures(context)) {
                injectTouch(
                    context = context,
                    downTime = downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_UP,
                    x = spec.x,
                    y = spec.endY,
                )
            }
        }
    }

    private fun isStrokeActive(
        context: Context,
        stroke: ActiveStroke,
        runGen: Long,
    ): Boolean {
        if (generation.get() != runGen) return false
        if (!DeviceState.canRunGestures(context)) {
            cancel()
            return false
        }
        return synchronized(scheduleLock) { activeStroke === stroke }
    }

    private fun ensureMainHandler(): Handler {
        return mainHandler ?: synchronized(mainHandlerLock) {
            mainHandler ?: Handler(Looper.getMainLooper()).also { mainHandler = it }
        }
    }

    private fun schedule(
        delayMs: Long,
        runGen: Long,
        block: () -> Unit,
    ) {
        val handler = ensureMainHandler()
        lateinit var runnable: Runnable
        runnable =
            Runnable {
                synchronized(scheduleLock) {
                    pendingRunnables.remove(runnable)
                }
                if (generation.get() != runGen) return@Runnable
                block()
            }
        synchronized(scheduleLock) {
            if (generation.get() != runGen) return
            pendingRunnables.add(runnable)
        }
        handler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
    }

    private fun clearPendingAndAbortStroke() {
        val toRemove: List<Runnable>
        val strokeToCancel: ActiveStroke?
        synchronized(scheduleLock) {
            toRemove = pendingRunnables.toList()
            pendingRunnables.clear()
            strokeToCancel = activeStroke
            activeStroke = null
        }
        val handler = mainHandler
        toRemove.forEach { handler?.removeCallbacks(it) }
        if (strokeToCancel != null) {
            strokeToCancel.contextRef.get()?.let { ctx ->
                injectTouch(
                    context = ctx,
                    downTime = strokeToCancel.downTime,
                    eventTime = SystemClock.uptimeMillis(),
                    action = MotionEvent.ACTION_CANCEL,
                    x = strokeToCancel.lastX,
                    y = strokeToCancel.lastY,
                )
            }
        }
    }

    private fun injectWheelScroll(
        context: Context,
        x: Float,
        y: Float,
        vScroll: Float,
    ): Boolean {
        val now = SystemClock.uptimeMillis()
        val props =
            arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_UNKNOWN
                },
            )
        val coords =
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    this.x = x
                    this.y = y
                    setAxisValue(MotionEvent.AXIS_SCROLL, vScroll)
                    setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
                },
            )
        val event =
            MotionEvent.obtain(
                now,
                now,
                MotionEvent.ACTION_SCROLL,
                1,
                props,
                coords,
                0,
                0,
                1f,
                1f,
                InputInjectionGuard.INJECTED_DEVICE_ID,
                0,
                InputDevice.SOURCE_ROTARY_ENCODER,
                0,
            ) ?: return false
        applyDisplayId(event)
        InputInjectionGuard.registerTap(now)
        return try {
            InputInjectionGuard.runIgnoring {
                injectInputEvent(context, event)
            }
        } catch (t: Throwable) {
            AppLogger.w("Action", "injectWheelScroll failed: ${t.message}")
            false
        } finally {
            event.recycle()
        }
    }

    private fun injectTouch(
        context: Context,
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
    ): Boolean {
        val props =
            arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                },
            )
        val coords =
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    this.x = x
                    this.y = y
                    pressure = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 1f
                    size = 0.08f
                },
            )
        val event =
            MotionEvent.obtain(
                downTime,
                eventTime.coerceAtLeast(downTime),
                action,
                1,
                props,
                coords,
                0,
                0,
                1f,
                1f,
                InputInjectionGuard.INJECTED_DEVICE_ID,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0,
            ) ?: return false
        applyDisplayId(event)
        return try {
            InputInjectionGuard.runIgnoring {
                injectInputEvent(context, event)
            }
        } catch (t: Throwable) {
            AppLogger.w("Action", "injectScrollTouch failed action=$action: ${t.message}")
            false
        } finally {
            event.recycle()
        }
    }

    private fun applyDisplayId(event: MotionEvent) {
        runCatching {
            val method =
                cachedSetDisplayIdMethod ?: event.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType)
                    .also { cachedSetDisplayIdMethod = it }
            method.invoke(event, 0)
        }
    }

    private fun injectInputEvent(
        context: Context,
        event: InputEvent,
    ): Boolean {
        injectWithInputManager(context, event)?.let { return it }
        injectWithInputManagerGlobal(event)?.let { return it }
        return false
    }

    private fun injectWithInputManager(
        context: Context,
        event: InputEvent,
    ): Boolean? {
        return try {
            val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
            val injectMethod =
                cachedImInjectMethod ?: inputManager.javaClass.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                ).also { cachedImInjectMethod = it }
            (injectMethod.invoke(inputManager, event, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean)
                ?: true
        } catch (_: Throwable) {
            null
        }
    }

    private fun injectWithInputManagerGlobal(event: InputEvent): Boolean? {
        return try {
            val (instance, injectMethod) =
                cachedImgInject ?: run {
                    val globalClass = Class.forName("android.hardware.input.InputManagerGlobal")
                    val inst = globalClass.getMethod("getInstance").invoke(null) ?: return null
                    val method =
                        globalClass.getMethod(
                            "injectInputEvent",
                            InputEvent::class.java,
                            Int::class.javaPrimitiveType,
                        )
                    (inst to method).also { cachedImgInject = it }
                }
            (injectMethod.invoke(instance, event, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean)
                ?: true
        } catch (_: Throwable) {
            null
        }
    }

    private fun screenBounds(context: Context): Pair<Float, Float> {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = VersionCompat.getScreenBounds(windowManager)
        return bounds.width().toFloat() to bounds.height().toFloat()
    }
}
