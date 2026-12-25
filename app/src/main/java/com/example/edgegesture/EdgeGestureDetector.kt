package com.example.edgegesture

import android.content.Context
import android.view.MotionEvent
import android.view.WindowManager
import com.example.edgegesture.compat.VersionCompat
import kotlin.math.abs

class EdgeGestureDetector(
    private val callbacks: Callbacks,
) {
    // Cached screen metrics to avoid repeated WindowManager calls
    private var cachedScreenWidth: Float = 0f
    private var cachedScreenHeight: Float = 0f
    private var cachedDensity: Float = 0f
    private var lastConfigurationHash: Int = 0

    interface Callbacks {
        fun onGesture(
            context: Context,
            edge: Edge,
            zone: String,
            gesture: String,
            startX: Float,
            startY: Float,
            x: Float,
            y: Float,
        )
    }

    enum class Edge {
        LEFT,
        RIGHT,
        TOP,
        BOTTOM,
    }

    enum class Decision {
        FORWARD,
        HOLD,
        CONSUME,
        REPLAY_HELD_THEN_FORWARD,
        DROP_HELD_AND_CONSUME,
    }

    private data class Session(
        val edge: Edge,
        val zone: String,
        val downX: Float,
        val downY: Float,
        val thresholdPx: Float,
        val createdAt: Long,
        var claimed: Boolean = false,
        var yielded: Boolean = false,
        var yieldedBySwipe: Boolean = false,
        var actionDispatched: Boolean = false,
        var canceled: Boolean = false,
    )

    private data class PendingDoubleTap(
        val edge: Edge,
        val zone: String,
        val downX: Float,
        val downY: Float,
        val x: Float,
        val y: Float,
        val eventTime: Long,
    )

    private var session: Session? = null
    private var pendingDoubleTap: PendingDoubleTap? = null
    private var lastDoubleTapTriggeredAt: Long = -1L

    fun handle(
        context: Context,
        event: MotionEvent,
    ): Decision {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleDown(context, event)
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (session?.claimed == true) {
                    session?.canceled = true
                    Decision.CONSUME
                } else {
                    reset()
                    Decision.REPLAY_HELD_THEN_FORWARD
                }
            }
            MotionEvent.ACTION_MOVE -> handleMove(context, event)
            MotionEvent.ACTION_UP -> handleUp(context, event)
            MotionEvent.ACTION_CANCEL -> handleCancel()
            else -> if (session?.claimed == true) Decision.CONSUME else Decision.FORWARD
        }
    }

    fun hasActiveSession(): Boolean = session != null

    fun reset() {
        session = null
        pendingDoubleTap = null
    }

    private fun handleDown(
        context: Context,
        event: MotionEvent,
    ): Decision {
        if (!RuntimeGestureConfig.enabled) {
            reset()
            return Decision.FORWARD
        }

        if (!DeviceState.canRunGestures(context)) {
            reset()
            return Decision.FORWARD
        }

        val bounds = screenBounds(context)
        if (bounds.first <= 0f || bounds.second <= 0f) {
            session = null
            clearExpiredDoubleTap(event.eventTime)
            return Decision.FORWARD
        }
        val density = density(context)
        val edgeWidth = RuntimeGestureConfig.edgeWidthDp * density
        val edge = resolveEdge(bounds.first, bounds.second, edgeWidth, event.rawX, event.rawY)
        if (edge == null || !isInsideTriggerRegion(bounds.first, bounds.second, edge, event.rawX, event.rawY)) {
            session = null
            clearExpiredDoubleTap(event.eventTime)
            return Decision.FORWARD
        }

        if (SceneGuard.isBlockedInSystemServer(context)) {
            reset()
            return Decision.FORWARD
        }

        val zone = resolveZone(bounds.first, bounds.second, edge, event.rawX, event.rawY)

        if (!hasSwipeUpActionForZone(edge, zone) && !hasDoubleTapActionForZone(edge, zone)) {
            session = null
            clearExpiredDoubleTap(event.eventTime)
            return Decision.FORWARD
        }

        session =
            Session(
                edge = edge,
                zone = zone,
                downX = event.rawX,
                downY = event.rawY,
                thresholdPx = RuntimeGestureConfig.swipeDistanceDp * density,
                createdAt = event.eventTime,
            )

        DebugLog.info("hold down edge=$edge x=${event.rawX} y=${event.rawY}")
        return Decision.HOLD
    }

    private fun handleMove(
        context: Context,
        event: MotionEvent,
    ): Decision {
        val current = session ?: return Decision.FORWARD
        if (current.claimed) return Decision.CONSUME
        if (current.yielded) return Decision.FORWARD

        val density = density(context)
        val dx = event.rawX - current.downX
        val dy = event.rawY - current.downY

        if (isNativeBackIntent(current.edge, dx, dy, density) ||
            isClearlyHorizontalFromSideEdge(current.edge, dx, dy, density)
        ) {
            current.yielded = true
            current.yieldedBySwipe = true
            DebugLog.info("yield to system edge=${current.edge} dx=$dx dy=$dy")
            return Decision.REPLAY_HELD_THEN_FORWARD
        }

        if (isConfirmedSwipeUp(dx, dy, current.thresholdPx)) {
            current.claimed = true
            pendingDoubleTap = null
            DebugLog.info("claim pointer swipe edge=${current.edge} dx=$dx dy=$dy")

            if (shouldDispatchImmediately(current.edge, current.zone)) {
                current.actionDispatched = true
                callbacks.onGesture(
                    context = context,
                    edge = current.edge,
                    zone = current.zone,
                    gesture = "swipe_up",
                    startX = current.downX,
                    startY = current.downY,
                    x = event.rawX,
                    y = event.rawY,
                )
            } else {
                DebugLog.info("defer swipe action until touch up edge=${current.edge}")
            }
            return Decision.DROP_HELD_AND_CONSUME
        }

        if (shouldStopHolding(current, event, dx, dy, density)) {
            current.yielded = true
            DebugLog.info("hold timeout yield edge=${current.edge}")
            return Decision.REPLAY_HELD_THEN_FORWARD
        }

        return Decision.HOLD
    }

    private fun handleUp(
        context: Context,
        event: MotionEvent,
    ): Decision {
        val current = session ?: return Decision.FORWARD
        session = null
        if (current.claimed && !current.canceled && !current.actionDispatched) {
            callbacks.onGesture(
                context = context,
                edge = current.edge,
                zone = current.zone,
                gesture = "swipe_up",
                startX = current.downX,
                startY = current.downY,
                x = event.rawX,
                y = event.rawY,
            )
        }
        if (current.claimed) return Decision.CONSUME
        if (current.yielded) {
            if (!current.yieldedBySwipe &&
                hasDoubleTapActionForZone(current.edge, current.zone) &&
                isTap(current, event, density(context))
            ) {
                recordPendingDoubleTap(current, event)
            }
            return Decision.FORWARD
        }

        return if (handleDoubleTap(context, current, event)) {
            Decision.DROP_HELD_AND_CONSUME
        } else {
            Decision.REPLAY_HELD_THEN_FORWARD
        }
    }

    private fun handleCancel(): Decision {
        val current = session ?: return Decision.FORWARD
        session = null
        return if (current.claimed) Decision.CONSUME else Decision.REPLAY_HELD_THEN_FORWARD
    }

    private fun shouldStopHolding(
        current: Session,
        event: MotionEvent,
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        val holdTime = event.eventTime - current.createdAt
        if (isPossibleSwipeUp(dx, dy, density) && holdTime < MAX_UP_HOLD_MS) {
            return false
        }
        val tapSlop = TAP_SLOP_DP * density
        if (hasMatchingPendingDoubleTap(current.edge, current.zone, event.eventTime) &&
            abs(dx) <= tapSlop &&
            abs(dy) <= tapSlop &&
            holdTime < TAP_MAX_HOLD_MS
        ) {
            return false
        }

        return holdTime >= MAX_HOLD_MS
    }

    private fun resolveEdge(
        width: Float,
        height: Float,
        edgeWidth: Float,
        x: Float,
        y: Float,
    ): Edge? {
        return when {
            x <= edgeWidth -> Edge.LEFT
            x >= width - edgeWidth -> Edge.RIGHT
            y <= edgeWidth -> Edge.TOP
            y >= height - edgeWidth -> Edge.BOTTOM
            else -> null
        }
    }

    private fun resolveZone(
        width: Float,
        height: Float,
        edge: Edge,
        x: Float,
        y: Float,
    ): String {
        return when (edge) {
            Edge.LEFT,
            Edge.RIGHT,
            -> verticalZone(y, height, edge)
            Edge.TOP,
            Edge.BOTTOM,
            -> horizontalZone(x, width)
        }
    }

    private fun verticalZone(
        y: Float,
        height: Float,
        edge: Edge,
    ): String {
        val (startPercent, endPercent) = RuntimeGestureConfig.triggerRangeFor(edge)
        return verticalZoneForRange(y, height, startPercent, endPercent)
    }

    private fun horizontalZone(
        x: Float,
        width: Float,
    ): String {
        return when {
            x < width * 0.33f -> "left"
            x < width * 0.66f -> "mid"
            else -> "right"
        }
    }

    private fun hasSwipeUpActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, "swipe_up") != GestureConfig.ACTION_NONE
    }

    private fun hasDoubleTapActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, "double_click") != GestureConfig.ACTION_NONE
    }

    private fun shouldDispatchImmediately(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, "swipe_up") == GestureConfig.ACTION_ONE_HAND_TAP
    }

    private fun handleDoubleTap(
        context: Context,
        current: Session,
        event: MotionEvent,
    ): Boolean {
        if (!hasDoubleTapActionForZone(current.edge, current.zone)) {
            clearExpiredDoubleTap(event.eventTime)
            return false
        }

        if (!isTap(current, event, density(context))) {
            pendingDoubleTap = null
            return false
        }

        val pending = pendingDoubleTap
        if (pending != null && isMatchingDoubleTap(context, pending, current, event)) {
            val action = RuntimeGestureConfig.actionFor(current.edge, current.zone, "double_click")
            pendingDoubleTap = null
            lastDoubleTapTriggeredAt = event.eventTime
            callbacks.onGesture(
                context = context,
                edge = current.edge,
                zone = current.zone,
                gesture = "double_click",
                startX = pending.downX,
                startY = pending.downY,
                x = event.rawX,
                y = event.rawY,
            )
            DebugLog.info("double tap edge=${current.edge} zone=${current.zone} action=$action")
            return true
        } else {
            recordPendingDoubleTap(current, event)
            return false
        }
    }

    private fun isTap(
        current: Session,
        event: MotionEvent,
        density: Float,
    ): Boolean {
        val dx = event.rawX - current.downX
        val dy = event.rawY - current.downY
        val duration = event.eventTime - current.createdAt
        val tapSlop = TAP_SLOP_DP * density
        return duration <= TAP_MAX_HOLD_MS && abs(dx) <= tapSlop && abs(dy) <= tapSlop
    }

    private fun recordPendingDoubleTap(
        current: Session,
        event: MotionEvent,
    ) {
        pendingDoubleTap =
            PendingDoubleTap(
                edge = current.edge,
                zone = current.zone,
                downX = current.downX,
                downY = current.downY,
                x = event.rawX,
                y = event.rawY,
                eventTime = event.eventTime,
            )
        DebugLog.info("double tap pending edge=${current.edge}; first tap passed through")
    }

    private fun hasMatchingPendingDoubleTap(
        edge: Edge,
        zone: String,
        eventTime: Long,
    ): Boolean {
        val pending = pendingDoubleTap ?: return false
        val pendingAction = RuntimeGestureConfig.actionFor(pending.edge, pending.zone, "double_click")
        val currentAction = RuntimeGestureConfig.actionFor(edge, zone, "double_click")
        if (!isDoubleTapActionMatch(pendingAction, currentAction)) return false
        return isPendingDoubleTapValid(
            pendingEdge = pending.edge,
            currentEdge = edge,
            deltaTimeMs = eventTime - pending.eventTime,
            timeoutMs = doubleTapTimeoutMs(),
        )
    }

    private fun isMatchingDoubleTap(
        context: Context,
        pending: PendingDoubleTap,
        current: Session,
        event: MotionEvent,
    ): Boolean {
        val pendingAction = RuntimeGestureConfig.actionFor(pending.edge, pending.zone, "double_click")
        val currentAction = RuntimeGestureConfig.actionFor(current.edge, current.zone, "double_click")
        if (!isDoubleTapActionMatch(pendingAction, currentAction)) return false
        val sinceLastTriggerMs =
            if (lastDoubleTapTriggeredAt < 0L || event.eventTime < lastDoubleTapTriggeredAt) {
                Long.MAX_VALUE
            } else {
                event.eventTime - lastDoubleTapTriggeredAt
            }
        return isDoubleTapMatch(
            pendingEdge = pending.edge,
            currentEdge = current.edge,
            deltaTimeMs = event.eventTime - pending.eventTime,
            timeoutMs = doubleTapTimeoutMs(),
            dx = event.rawX - pending.x,
            dy = event.rawY - pending.y,
            slopPx = DOUBLE_TAP_SLOP_DP * density(context),
            sinceLastTriggerMs = sinceLastTriggerMs,
        )
    }

    private fun clearExpiredDoubleTap(eventTime: Long) {
        val pending = pendingDoubleTap ?: return
        val delta = eventTime - pending.eventTime
        if (delta < 0L || delta > doubleTapTimeoutMs()) {
            pendingDoubleTap = null
        }
    }

    private fun doubleTapTimeoutMs(): Long {
        return RuntimeGestureConfig.doubleTapTimeoutMs.coerceIn(
            MIN_DOUBLE_TAP_TIMEOUT_MS,
            MAX_DOUBLE_TAP_TIMEOUT_MS,
        ).toLong()
    }

    private fun isInsideTriggerRegion(
        width: Float,
        height: Float,
        edge: Edge,
        x: Float,
        y: Float,
    ): Boolean {
        val (startPercent, endPercent) = RuntimeGestureConfig.triggerRangeFor(edge)
        val start = startPercent / 100f
        val end = endPercent / 100f

        val position =
            when (edge) {
                Edge.LEFT,
                Edge.RIGHT,
                -> y / height
                Edge.TOP,
                Edge.BOTTOM,
                -> x / width
            }

        return position in start..end
    }

    private fun isNativeBackIntent(
        edge: Edge,
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        if (edge != Edge.LEFT && edge != Edge.RIGHT) return false

        val inward =
            when (edge) {
                Edge.LEFT -> dx > 0f
                Edge.RIGHT -> dx < 0f
                else -> false
            }
        if (!inward) return false

        val horizontal = abs(dx)
        val vertical = abs(dy)
        val slop = NATIVE_BACK_YIELD_SLOP_DP * density

        return horizontal >= slop && horizontal > vertical * 0.55f
    }

    private fun isClearlyHorizontalFromSideEdge(
        edge: Edge,
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        if (edge != Edge.LEFT && edge != Edge.RIGHT) return false
        return abs(dx) >= HORIZONTAL_YIELD_DISTANCE_DP * density && abs(dx) > abs(dy) * 0.75f
    }

    private fun isConfirmedSwipeUp(
        dx: Float,
        dy: Float,
        thresholdPx: Float,
    ): Boolean {
        if (dy >= 0f) return false
        val vertical = abs(dy)
        val horizontal = abs(dx)
        val tolerance = RuntimeGestureConfig.swipeAngleDegrees.coerceIn(5, 85)
        val verticalRatio = (1.65f - (tolerance - 5f) / 80f * 0.75f).coerceIn(0.9f, 1.65f)
        return vertical >= thresholdPx && vertical > horizontal * verticalRatio
    }

    private fun isPossibleSwipeUp(
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        if (dy >= 0f) return false
        val vertical = abs(dy)
        val horizontal = abs(dx)
        return vertical >= POSSIBLE_UP_DISTANCE_DP * density && vertical > horizontal * 0.9f
    }

    private fun ensureMetrics(context: Context) {
        val configHash = context.resources.configuration.hashCode()
        if (cachedScreenWidth > 0f && cachedScreenHeight > 0f && cachedDensity > 0f && configHash == lastConfigurationHash) {
            return
        }
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = VersionCompat.getScreenBounds(windowManager)
        cachedScreenWidth = bounds.width().toFloat()
        cachedScreenHeight = bounds.height().toFloat()
        cachedDensity = context.resources.displayMetrics.density
        lastConfigurationHash = configHash
    }

    private fun screenBounds(context: Context): Pair<Float, Float> {
        ensureMetrics(context)
        return cachedScreenWidth to cachedScreenHeight
    }

    private fun density(context: Context): Float {
        ensureMetrics(context)
        return cachedDensity
    }

    internal companion object {
        const val MAX_HOLD_MS = 110L
        const val MAX_UP_HOLD_MS = 260L
        const val TAP_MAX_HOLD_MS = 260L
        const val RECENTS_COOLDOWN_MS = 350L
        const val MIN_DOUBLE_TAP_TIMEOUT_MS = 120
        const val MAX_DOUBLE_TAP_TIMEOUT_MS = 320
        const val NATIVE_BACK_YIELD_SLOP_DP = 8f
        const val HORIZONTAL_YIELD_DISTANCE_DP = 6f
        const val POSSIBLE_UP_DISTANCE_DP = 10f
        const val TAP_SLOP_DP = 14f
        const val DOUBLE_TAP_SLOP_DP = 64f

        internal fun verticalZoneForRange(
            y: Float,
            height: Float,
            startPercent: Int,
            endPercent: Int,
        ): String {
            if (height <= 0f) return "mid"
            val lo = minOf(startPercent, endPercent).coerceIn(0, 100) / 100f
            val hi = maxOf(startPercent, endPercent).coerceIn(0, 100) / 100f
            val bandStart = height * lo
            val bandHeight = (height * (hi - lo)).coerceAtLeast(1f)
            val ratio = ((y - bandStart) / bandHeight).coerceIn(0f, 1f)
            return when {
                ratio < 1f / 3f -> "top"
                ratio < 2f / 3f -> "mid"
                else -> "bottom"
            }
        }

        internal fun isDoubleTapActionMatch(
            pendingAction: String,
            currentAction: String,
        ): Boolean {
            return pendingAction != GestureConfig.ACTION_NONE && pendingAction == currentAction
        }

        internal fun isPendingDoubleTapValid(
            pendingEdge: Edge,
            currentEdge: Edge,
            deltaTimeMs: Long,
            timeoutMs: Long,
        ): Boolean {
            return pendingEdge == currentEdge && deltaTimeMs in 0L..timeoutMs
        }

        internal fun isDoubleTapMatch(
            pendingEdge: Edge,
            currentEdge: Edge,
            deltaTimeMs: Long,
            timeoutMs: Long,
            dx: Float,
            dy: Float,
            slopPx: Float,
            sinceLastTriggerMs: Long,
        ): Boolean {
            if (pendingEdge != currentEdge) return false
            if (deltaTimeMs < 0L || deltaTimeMs > timeoutMs) return false
            if (sinceLastTriggerMs in 0L until RECENTS_COOLDOWN_MS) return false
            return dx * dx + dy * dy <= slopPx * slopPx
        }
    }
}
