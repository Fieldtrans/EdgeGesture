package com.example.edgegesture

import android.content.Context
import android.view.MotionEvent
import android.view.WindowManager
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.logging.AppLogger
import kotlin.math.abs

class EdgeGestureDetector(
    private val callbacks: Callbacks,
    private val isLiveSwipeAction: (Context, Edge, String, String) -> Boolean = { _, _, _, _ -> false },
) {
    // Cached screen metrics to avoid repeated WindowManager calls
    private var cachedScreenWidth: Float = 0f
    private var cachedScreenHeight: Float = 0f
    private var cachedDensity: Float = 0f
    private var lastConfigurationHash: Int = 0

    data class TriggeredGesture(
        val edge: Edge,
        val zone: String,
        val gesture: String,
        val startX: Float,
        val startY: Float,
        val x: Float,
        val y: Float,
    )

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

        fun onScheduleLongPress(
            edge: Edge,
            x: Float,
            y: Float,
            delayMs: Long,
            sessionId: Long,
        ) {}

        fun onCancelLongPress() {}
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
        DEFER_FIRST_TAP,
    }

    enum class PendingTapDisposition {
        NONE,
        DROP,
        FLUSH,
    }

    private data class Session(
        val id: Long,
        val edge: Edge,
        val zone: String,
        val downX: Float,
        val downY: Float,
        val thresholdPx: Float,
        val createdAt: Long,
        var lastX: Float = downX,
        var lastY: Float = downY,
        var claimed: Boolean = false,
        var claimedGesture: String? = null,
        var yielded: Boolean = false,
        var yieldedBySwipe: Boolean = false,
        var actionDispatched: Boolean = false,
        var canceled: Boolean = false,
        var longPressArmed: Boolean = false,
    )

    private data class PendingDoubleTap(
        val id: Long,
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
    private var nextPendingDoubleTapId: Long = 0L
    private var lastPendingTapDisposition: PendingTapDisposition = PendingTapDisposition.NONE
    private var lastDoubleTapTriggeredAt: Long = -1L
    private var nextSessionId: Long = 0L
    private var lastDiagnosticDropLogMs: Long = 0L

    private fun shouldLogDiagnosticDrop(nowMs: Long): Boolean {
        if (lastDiagnosticDropLogMs > 0L && nowMs - lastDiagnosticDropLogMs in 0L until DIAGNOSTIC_DROP_COOLDOWN_MS) {
            return false
        }
        lastDiagnosticDropLogMs = nowMs
        return true
    }

    fun handle(
        context: Context,
        event: MotionEvent,
    ): Decision {
        lastPendingTapDisposition = PendingTapDisposition.NONE
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> handleDown(context, event)
            MotionEvent.ACTION_POINTER_DOWN -> {
                callbacks.onCancelLongPress()
                if (session?.claimed == true) {
                    session?.canceled = true
                    Decision.CONSUME
                } else {
                    dropPendingDoubleTap()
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

    fun consumePendingTapDisposition(): PendingTapDisposition {
        val result = lastPendingTapDisposition
        lastPendingTapDisposition = PendingTapDisposition.NONE
        return result
    }

    fun currentPendingDoubleTapId(): Long = pendingDoubleTap?.id ?: 0L

    fun deferredTapFlushDelayMs(): Long = computeDeferredTapFlushDelayMs(doubleTapTimeoutMs())

    fun expirePendingDoubleTap(tapId: Long): Boolean {
        val pending = pendingDoubleTap ?: return false
        if (pending.id != tapId || session != null) return false
        pendingDoubleTap = null
        AppLogger.d("Input", "pending first tap expired id=$tapId; flushing pass-through")
        return true
    }

    fun triggerLongPress(
        context: Context,
        sessionId: Long,
    ): TriggeredGesture? {
        val current = session ?: return null
        if (current.id != sessionId) return null
        if (current.claimed || current.yielded || current.canceled || !current.longPressArmed) return null
        if (!RuntimeGestureConfig.enabled || !DeviceState.canRunGestures(context)) return null
        if (!hasLongPressActionForZone(current.edge, current.zone)) return null

        current.longPressArmed = false
        current.claimed = true
        current.claimedGesture = GestureConfig.GESTURE_LONG_PRESS
        current.actionDispatched = true
        pendingDoubleTap = null
        AppLogger.i("Input", "long press triggered edge=${current.edge} zone=${current.zone}")
        return TriggeredGesture(
            edge = current.edge,
            zone = current.zone,
            gesture = GestureConfig.GESTURE_LONG_PRESS,
            startX = current.downX,
            startY = current.downY,
            x = current.lastX,
            y = current.lastY,
        )
    }

    fun reset() {
        callbacks.onCancelLongPress()
        session = null
        pendingDoubleTap = null
    }

    private fun handleDown(
        context: Context,
        event: MotionEvent,
    ): Decision {
        if (!RuntimeGestureConfig.enabled) {
            dropPendingDoubleTap()
            reset()
            return Decision.FORWARD
        }

        if (!DeviceState.canRunGestures(context)) {
            dropPendingDoubleTap()
            reset()
            return Decision.FORWARD
        }

        val bounds = screenBounds(context)
        if (bounds.first <= 0f || bounds.second <= 0f) {
            session = null
            flushPendingDoubleTap()
            return Decision.FORWARD
        }
        val density = density(context)
        val edgeWidth = RuntimeGestureConfig.edgeWidthDp * density
        val selection =
            resolveEdgeCandidate(
                width = bounds.first,
                height = bounds.second,
                edgeWidth = edgeWidth,
                x = event.rawX,
                y = event.rawY,
                bottomEdgeEnabled = RuntimeGestureConfig.bottomEdgeEnabled,
                isSideInTriggerRegion = { side -> isInsideTriggerRegion(bounds.first, bounds.second, side, event.rawX, event.rawY) },
                resolveZone = { e -> resolveZone(bounds.first, bounds.second, e, event.rawX, event.rawY) },
                hasAction = { e, z -> hasAnyGestureActionForZone(e, z) },
            )
        val edge = selection?.first
        val zone = selection?.second
        if (edge == null || zone == null) {
            session = null
            flushPendingDoubleTap()
            return Decision.FORWARD
        }

        if (SceneGuard.isBlockedInSystemServer(context)) {
            if (shouldLogDiagnosticDrop(event.eventTime)) {
                AppLogger.i(
                    "Scene",
                    "edge touch blocked by SceneGuard edge=$edge " +
                        "landscape=${RuntimeGestureConfig.pauseInLandscape} " +
                        "keyboard=${RuntimeGestureConfig.pauseOnKeyboard}",
                )
            }
            val hadPending = pendingDoubleTap != null
            reset()
            if (hadPending) {
                lastPendingTapDisposition = PendingTapDisposition.FLUSH
            }
            return Decision.FORWARD
        }

        if (!hasAnyGestureActionForZone(edge, zone)) {
            if (shouldLogDiagnosticDrop(event.eventTime)) {
                AppLogger.w(
                    "Input",
                    "edge touch ignored: no active action edge=$edge zone=$zone " +
                        "swipe=${RuntimeGestureConfig.isSwipeEnabledFor(edge)} " +
                        "doubleTap=${RuntimeGestureConfig.isDoubleTapEnabledFor(edge)}",
                )
            }
            callbacks.onCancelLongPress()
            session = null
            flushPendingDoubleTap()
            return Decision.FORWARD
        }

        val hasPendingDouble = hasMatchingPendingDoubleTap(edge, zone, event.rawX, event.rawY, event.eventTime, density)
        if (hasPendingDouble) {
            lastPendingTapDisposition = PendingTapDisposition.DROP
        } else {
            flushPendingDoubleTap()
        }
        val longPressEnabled = !hasPendingDouble && hasLongPressActionForZone(edge, zone)
        val newSession =
            Session(
                id = ++nextSessionId,
                edge = edge,
                zone = zone,
                downX = event.rawX,
                downY = event.rawY,
                thresholdPx = RuntimeGestureConfig.swipeDistanceDp * density,
                createdAt = event.eventTime,
                longPressArmed = longPressEnabled,
            )
        session = newSession
        if (longPressEnabled) {
            callbacks.onScheduleLongPress(edge, event.rawX, event.rawY, longPressTimeoutMs(), newSession.id)
        } else {
            callbacks.onCancelLongPress()
        }

        AppLogger.d("Input", "hold down edge=$edge zone=$zone x=${event.rawX} y=${event.rawY}")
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
        current.lastX = event.rawX
        current.lastY = event.rawY

        val tapSlop = TAP_SLOP_DP * density
        if (current.longPressArmed && (abs(dx) > tapSlop || abs(dy) > tapSlop)) {
            current.longPressArmed = false
            callbacks.onCancelLongPress()
        }

        val swipeUpEnabled = hasSwipeUpActionForZone(current.edge, current.zone)
        val swipeDownEnabled = hasSwipeDownActionForZone(current.edge, current.zone)
        val swipeInEnabled = hasSwipeInActionForZone(current.edge, current.zone)
        val angleDeg = RuntimeGestureConfig.swipeAngleDegrees

        if (isHorizontalFromBottomEdge(current.edge, dx, dy, density)) {
            current.longPressArmed = false
            callbacks.onCancelLongPress()
            current.yielded = true
            current.yieldedBySwipe = true
            pendingDoubleTap = null
            AppLogger.d("Input", "yield horizontal from bottom edge dx=$dx dy=$dy")
            return Decision.REPLAY_HELD_THEN_FORWARD
        }

        if (!swipeInEnabled) {
            if (isNativeBackIntent(current.edge, dx, dy, density) ||
                isClearlyHorizontalFromSideEdge(current.edge, dx, dy, density)
            ) {
                current.longPressArmed = false
                callbacks.onCancelLongPress()
                current.yielded = true
                current.yieldedBySwipe = true
                pendingDoubleTap = null
                AppLogger.d("Input", "yield to system edge=${current.edge} dx=$dx dy=$dy")
                return Decision.REPLAY_HELD_THEN_FORWARD
            }
        } else {
            val outwardHorizontal = isOutwardHorizontalFromSideEdge(current.edge, dx, dy, density)
            if (outwardHorizontal) {
                current.longPressArmed = false
                callbacks.onCancelLongPress()
                current.yielded = true
                current.yieldedBySwipe = true
                pendingDoubleTap = null
                AppLogger.d("Input", "yield outward edge=${current.edge} dx=$dx dy=$dy")
                return Decision.REPLAY_HELD_THEN_FORWARD
            }
            if (isSwipeInMatch(current.edge, dx, dy, current.thresholdPx, angleDeg)) {
                return claimSwipe(context, current, GestureConfig.GESTURE_SWIPE_IN, event, dx, dy)
            }
        }

        if (swipeUpEnabled &&
            isSwipeUpMatch(dx, dy, current.thresholdPx, angleDeg, requireVerticalDominance = swipeInEnabled)
        ) {
            return claimSwipe(context, current, GestureConfig.GESTURE_SWIPE_UP, event, dx, dy)
        }

        if (swipeDownEnabled &&
            isSwipeDownMatch(dx, dy, current.thresholdPx, angleDeg, requireVerticalDominance = swipeInEnabled)
        ) {
            return claimSwipe(context, current, GestureConfig.GESTURE_SWIPE_DOWN, event, dx, dy)
        }

        if ((!swipeUpEnabled && isPossibleSwipeUp(dx, dy, density)) ||
            (!swipeDownEnabled && isPossibleSwipeDown(dx, dy, density))
        ) {
            current.longPressArmed = false
            callbacks.onCancelLongPress()
            current.yielded = true
            current.yieldedBySwipe = true
            pendingDoubleTap = null
            AppLogger.d("Input", "yield unmapped vertical edge=${current.edge} dx=$dx dy=$dy")
            return Decision.REPLAY_HELD_THEN_FORWARD
        }

        if (shouldStopHolding(current, event, dx, dy, density, swipeUpEnabled, swipeDownEnabled, swipeInEnabled)) {
            current.longPressArmed = false
            callbacks.onCancelLongPress()
            current.yielded = true
            pendingDoubleTap = null
            AppLogger.d("Input", "hold timeout yield edge=${current.edge}")
            return Decision.REPLAY_HELD_THEN_FORWARD
        }

        return Decision.HOLD
    }

    private fun claimSwipe(
        context: Context,
        current: Session,
        gesture: String,
        event: MotionEvent,
        dx: Float,
        dy: Float,
    ): Decision {
        current.longPressArmed = false
        callbacks.onCancelLongPress()
        current.claimed = true
        current.claimedGesture = gesture
        pendingDoubleTap = null
        AppLogger.d("Input", "claim gesture=$gesture edge=${current.edge} dx=$dx dy=$dy")

        if (shouldDispatchImmediately(context, current.edge, current.zone, gesture)) {
            current.actionDispatched = true
            callbacks.onGesture(
                context = context,
                edge = current.edge,
                zone = current.zone,
                gesture = gesture,
                startX = current.downX,
                startY = current.downY,
                x = event.rawX,
                y = event.rawY,
            )
        } else {
            AppLogger.d("Input", "defer gesture=$gesture action until touch up edge=${current.edge}")
        }
        return Decision.DROP_HELD_AND_CONSUME
    }

    private fun handleUp(
        context: Context,
        event: MotionEvent,
    ): Decision {
        callbacks.onCancelLongPress()
        val current = session ?: return Decision.FORWARD
        session = null
        current.longPressArmed = false
        val claimedGesture = current.claimedGesture
        if (current.claimed && !current.canceled && !current.actionDispatched && claimedGesture != null) {
            callbacks.onGesture(
                context = context,
                edge = current.edge,
                zone = current.zone,
                gesture = claimedGesture,
                startX = current.downX,
                startY = current.downY,
                x = event.rawX,
                y = event.rawY,
            )
        }
        if (current.claimed) return Decision.CONSUME
        if (current.yielded) {
            return Decision.FORWARD
        }

        return when (handleDoubleTap(context, current, event)) {
            DoubleTapOutcome.MATCHED -> Decision.DROP_HELD_AND_CONSUME
            DoubleTapOutcome.DEFERRED -> Decision.DEFER_FIRST_TAP
            DoubleTapOutcome.NONE -> Decision.REPLAY_HELD_THEN_FORWARD
        }
    }

    private fun handleCancel(): Decision {
        callbacks.onCancelLongPress()
        pendingDoubleTap = null
        val current = session ?: return Decision.FORWARD
        session = null
        current.longPressArmed = false
        return if (current.claimed) Decision.CONSUME else Decision.REPLAY_HELD_THEN_FORWARD
    }

    private fun shouldStopHolding(
        current: Session,
        event: MotionEvent,
        dx: Float,
        dy: Float,
        density: Float,
        swipeUpEnabled: Boolean,
        swipeDownEnabled: Boolean,
        swipeInEnabled: Boolean,
    ): Boolean {
        val holdTime = event.eventTime - current.createdAt
        val possibleMappedSwipe =
            (swipeUpEnabled && isPossibleSwipeUp(dx, dy, density)) ||
                (swipeDownEnabled && isPossibleSwipeDown(dx, dy, density)) ||
                (swipeInEnabled && isPossibleSwipeIn(current.edge, dx, dy, density))
        if (possibleMappedSwipe && holdTime < MAX_UP_HOLD_MS) {
            return false
        }
        val tapSlop = TAP_SLOP_DP * density
        if (shouldKeepHoldingForTap(
                longPressArmed = current.longPressArmed,
                longPressTimeoutMs = longPressTimeoutMs(),
                doubleTapEnabled = hasDoubleTapActionForZone(current.edge, current.zone),
                dx = dx,
                dy = dy,
                tapSlopPx = tapSlop,
                holdTimeMs = holdTime,
            )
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

    private fun hasAnyGestureActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return GestureConfig.gesturesForEdge(edge.name.lowercase()).any { gesture ->
            RuntimeGestureConfig.actionFor(edge, zone, gesture) != GestureConfig.ACTION_NONE
        }
    }

    private fun hasSwipeUpActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_SWIPE_UP) != GestureConfig.ACTION_NONE
    }

    private fun hasSwipeDownActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_SWIPE_DOWN) != GestureConfig.ACTION_NONE
    }

    private fun hasSwipeInActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_SWIPE_IN) != GestureConfig.ACTION_NONE
    }

    private fun hasDoubleTapActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_DOUBLE_CLICK) != GestureConfig.ACTION_NONE
    }

    private fun hasLongPressActionForZone(
        edge: Edge,
        zone: String,
    ): Boolean {
        return RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_LONG_PRESS) != GestureConfig.ACTION_NONE
    }

    private fun shouldDispatchImmediately(
        context: Context,
        edge: Edge,
        zone: String,
        gesture: String,
    ): Boolean {
        val action = RuntimeGestureConfig.actionFor(edge, zone, gesture)
        if (action == GestureConfig.ACTION_ONE_HAND_TAP ||
            action == GestureConfig.ACTION_PIE_MENU ||
            action == GestureConfig.ACTION_SUB_GESTURE
        ) {
            return true
        }
        return isLiveSwipeAction(context, edge, zone, gesture)
    }

    private enum class DoubleTapOutcome {
        NONE,
        DEFERRED,
        MATCHED,
    }

    private fun flushPendingDoubleTap() {
        if (pendingDoubleTap != null) {
            pendingDoubleTap = null
            lastPendingTapDisposition = PendingTapDisposition.FLUSH
        }
    }

    private fun dropPendingDoubleTap() {
        if (pendingDoubleTap != null) {
            pendingDoubleTap = null
            lastPendingTapDisposition = PendingTapDisposition.DROP
        }
    }

    private fun handleDoubleTap(
        context: Context,
        current: Session,
        event: MotionEvent,
    ): DoubleTapOutcome {
        if (!hasDoubleTapActionForZone(current.edge, current.zone)) {
            clearExpiredDoubleTap(event.eventTime)
            return DoubleTapOutcome.NONE
        }

        if (!isTap(current, event, density(context))) {
            pendingDoubleTap = null
            return DoubleTapOutcome.NONE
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
            AppLogger.i("Input", "double tap edge=${current.edge} zone=${current.zone} action=$action")
            return DoubleTapOutcome.MATCHED
        } else {
            recordPendingDoubleTap(current, event)
            return DoubleTapOutcome.DEFERRED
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
        val tapId = ++nextPendingDoubleTapId
        pendingDoubleTap =
            PendingDoubleTap(
                id = tapId,
                edge = current.edge,
                zone = current.zone,
                downX = current.downX,
                downY = current.downY,
                x = event.rawX,
                y = event.rawY,
                eventTime = event.eventTime,
            )
        AppLogger.d("Input", "double tap pending id=$tapId edge=${current.edge}; first tap deferred")
    }

    private fun hasMatchingPendingDoubleTap(
        edge: Edge,
        zone: String,
        x: Float,
        y: Float,
        eventTime: Long,
        density: Float,
    ): Boolean {
        val pending = pendingDoubleTap ?: return false
        val pendingAction = RuntimeGestureConfig.actionFor(pending.edge, pending.zone, "double_click")
        val currentAction = RuntimeGestureConfig.actionFor(edge, zone, "double_click")
        if (!isDoubleTapActionMatch(pendingAction, currentAction)) return false
        return isPotentialSecondTapMatch(
            pendingEdge = pending.edge,
            currentEdge = edge,
            deltaTimeMs = eventTime - pending.eventTime,
            timeoutMs = doubleTapTimeoutMs(),
            dx = x - pending.x,
            dy = y - pending.y,
            slopPx = DOUBLE_TAP_SLOP_DP * density,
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
            deltaTimeMs = current.createdAt - pending.eventTime,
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

    private fun longPressTimeoutMs(): Long {
        return RuntimeGestureConfig.longPressTimeoutMs.coerceIn(
            GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS,
            GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS,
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

    private fun isHorizontalFromBottomEdge(
        edge: Edge,
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        if (edge != Edge.BOTTOM) return false
        return abs(dx) >= HORIZONTAL_YIELD_DISTANCE_DP * density && abs(dx) > abs(dy) * 0.75f
    }

    private fun isOutwardHorizontalFromSideEdge(
        edge: Edge,
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        val outward =
            when (edge) {
                Edge.LEFT -> dx < 0f
                Edge.RIGHT -> dx > 0f
                else -> false
            }
        if (!outward) return false
        return abs(dx) >= HORIZONTAL_YIELD_DISTANCE_DP * density && abs(dx) > abs(dy) * 0.75f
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

    private fun isPossibleSwipeDown(
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        if (dy <= 0f) return false
        val vertical = abs(dy)
        val horizontal = abs(dx)
        return vertical >= POSSIBLE_UP_DISTANCE_DP * density && vertical > horizontal * 0.9f
    }

    private fun isPossibleSwipeIn(
        edge: Edge,
        dx: Float,
        dy: Float,
        density: Float,
    ): Boolean {
        val inward =
            when (edge) {
                Edge.LEFT -> dx > 0f
                Edge.RIGHT -> dx < 0f
                else -> false
            }
        if (!inward) return false
        return abs(dx) >= POSSIBLE_UP_DISTANCE_DP * density && abs(dx) > abs(dy) * 0.9f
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
        const val LONG_PRESS_HOLD_GRACE_MS = 120L
        const val DOUBLE_TAP_FLUSH_GRACE_MS = 28L
        const val RECENTS_COOLDOWN_MS = 350L
        private const val DIAGNOSTIC_DROP_COOLDOWN_MS = 4_000L
        const val MIN_DOUBLE_TAP_TIMEOUT_MS = 120
        const val MAX_DOUBLE_TAP_TIMEOUT_MS = 450
        const val NATIVE_BACK_YIELD_SLOP_DP = 8f
        const val HORIZONTAL_YIELD_DISTANCE_DP = 6f
        const val POSSIBLE_UP_DISTANCE_DP = 10f
        const val TAP_SLOP_DP = 14f
        const val DOUBLE_TAP_SLOP_DP = 64f

        internal fun directionalRatio(swipeAngleDegrees: Int): Float {
            val tolerance = swipeAngleDegrees.coerceIn(5, 85)
            return (1.65f - (tolerance - 5f) / 80f * 0.75f).coerceIn(0.9f, 1.65f)
        }

        internal fun isSwipeUpMatch(
            dx: Float,
            dy: Float,
            thresholdPx: Float,
            swipeAngleDegrees: Int,
            requireVerticalDominance: Boolean = false,
        ): Boolean {
            if (dy >= 0f) return false
            val vertical = abs(dy)
            val horizontal = abs(dx)
            val ratio = directionalRatio(swipeAngleDegrees)
            if (requireVerticalDominance && vertical <= horizontal) return false
            return vertical >= thresholdPx && vertical > horizontal * ratio
        }

        internal fun isSwipeDownMatch(
            dx: Float,
            dy: Float,
            thresholdPx: Float,
            swipeAngleDegrees: Int,
            requireVerticalDominance: Boolean = false,
        ): Boolean {
            if (dy <= 0f) return false
            val vertical = abs(dy)
            val horizontal = abs(dx)
            val ratio = directionalRatio(swipeAngleDegrees)
            if (requireVerticalDominance && vertical <= horizontal) return false
            return vertical >= thresholdPx && vertical > horizontal * ratio
        }

        internal fun isSwipeInMatch(
            edge: Edge,
            dx: Float,
            dy: Float,
            thresholdPx: Float,
            swipeAngleDegrees: Int,
        ): Boolean {
            val inward =
                when (edge) {
                    Edge.LEFT -> dx > 0f
                    Edge.RIGHT -> dx < 0f
                    else -> false
                }
            if (!inward) return false
            val horizontal = abs(dx)
            val vertical = abs(dy)
            val ratio = directionalRatio(swipeAngleDegrees).coerceAtLeast(1.05f)
            return horizontal >= thresholdPx && horizontal > vertical * ratio
        }

        internal fun horizontalZone(
            x: Float,
            width: Float,
        ): String {
            if (width <= 0f) return "mid"
            return when {
                x < width * (1f / 3f) -> "left"
                x < width * (2f / 3f) -> "mid"
                else -> "right"
            }
        }

        internal fun resolveEdgeCandidate(
            width: Float,
            height: Float,
            edgeWidth: Float,
            x: Float,
            y: Float,
            bottomEdgeEnabled: Boolean,
            isSideInTriggerRegion: (Edge) -> Boolean,
            resolveZone: (Edge) -> String,
            hasAction: (Edge, String) -> Boolean,
        ): Pair<Edge, String>? {
            val sideEdge =
                when {
                    x <= edgeWidth -> Edge.LEFT
                    x >= width - edgeWidth -> Edge.RIGHT
                    else -> null
                }
            val sideInRegion = sideEdge != null && isSideInTriggerRegion(sideEdge)
            val sideZone = if (sideInRegion) resolveZone(sideEdge!!) else null
            val sideValid = sideEdge != null && sideZone != null && hasAction(sideEdge, sideZone)

            val bottomInEdge = bottomEdgeEnabled && y >= height - edgeWidth
            val bottomZone = if (bottomInEdge) resolveZone(Edge.BOTTOM) else null
            val bottomValid = bottomInEdge && bottomZone != null && hasAction(Edge.BOTTOM, bottomZone)

            if (sideValid && bottomValid) {
                val bottomDist = (height - y).coerceAtLeast(0f)
                val sideDist =
                    if (sideEdge == Edge.LEFT) {
                        x.coerceAtLeast(0f)
                    } else {
                        (width - x).coerceAtLeast(0f)
                    }
                return if (bottomDist <= sideDist) {
                    Edge.BOTTOM to bottomZone!!
                } else {
                    sideEdge!! to sideZone!!
                }
            }
            if (bottomValid) return Edge.BOTTOM to bottomZone!!
            if (sideValid) return sideEdge!! to sideZone!!
            if (bottomInEdge && bottomZone != null) return Edge.BOTTOM to bottomZone
            if (sideInRegion && sideZone != null) return sideEdge!! to sideZone
            return null
        }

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

        internal fun isPotentialSecondTapMatch(
            pendingEdge: Edge,
            currentEdge: Edge,
            deltaTimeMs: Long,
            timeoutMs: Long,
            dx: Float,
            dy: Float,
            slopPx: Float,
        ): Boolean {
            return isPendingDoubleTapValid(pendingEdge, currentEdge, deltaTimeMs, timeoutMs) &&
                dx * dx + dy * dy <= slopPx * slopPx
        }

        internal fun computeDeferredTapFlushDelayMs(timeoutMs: Long): Long {
            return timeoutMs.coerceAtLeast(0L) + DOUBLE_TAP_FLUSH_GRACE_MS
        }

        internal fun shouldKeepHoldingForTap(
            longPressArmed: Boolean,
            longPressTimeoutMs: Long,
            doubleTapEnabled: Boolean,
            dx: Float,
            dy: Float,
            tapSlopPx: Float,
            holdTimeMs: Long,
        ): Boolean {
            if (abs(dx) > tapSlopPx || abs(dy) > tapSlopPx) return false
            if (longPressArmed && holdTimeMs < longPressTimeoutMs + LONG_PRESS_HOLD_GRACE_MS) {
                return true
            }
            if (doubleTapEnabled && holdTimeMs < TAP_MAX_HOLD_MS) {
                return true
            }
            return false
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
