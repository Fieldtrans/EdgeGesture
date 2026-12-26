package com.example.edgegesture

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.WindowManager
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.logging.AppLogger
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Remaps a live side-edge swipe stream into a synthetic bottom-edge swipe-up
 * stream inside system_server's IInputFilter so Quickstep / system Launcher
 * renders its native 1:1 follow-finger Recents and Home transitions.
 */
object BottomSwipeRecentsBridge {
    internal enum class TargetMode {
        RECENTS,
        HOME,
    }

    fun interface EventForwarder {
        /** Returns true if ownership transferred to a delegate filter (caller must not recycle). */
        fun forward(
            event: MotionEvent,
            policyFlags: Int,
        ): Boolean
    }

    internal data class VirtualPoint(
        val x: Float,
        val y: Float,
        val liftPx: Float,
    )

    internal data class PrimerFrame(
        val action: Int,
        val eventTimeMs: Long,
        val x: Float,
        val y: Float,
    )

    internal sealed class ReleasePlan {
        object Cancel : ReleasePlan()

        object ImmediateUp : ReleasePlan()

        data class GlideAndHold(
            val targetLiftPx: Float,
            val glideMs: Long,
            val holdMs: Long,
        ) : ReleasePlan()

        data class FlingUp(
            val targetLiftPx: Float,
            val durationMs: Long,
        ) : ReleasePlan()
    }

    private enum class Phase {
        LIVE_DRAGGING,
        SETTLING,
    }

    private data class Session(
        val id: Long,
        val contextRef: WeakReference<Context>,
        val targetMode: TargetMode,
        val edge: EdgeGestureDetector.Edge,
        val gesture: String,
        val claimX: Float,
        val claimY: Float,
        val screenW: Float,
        val screenH: Float,
        val density: Float,
        val anchorX: Float,
        val anchorY: Float,
        val virtualDownTime: Long,
        val sourceDeviceId: Int,
        val sourceInputSource: Int,
        val sourceDisplayId: Int,
        val policyFlags: Int,
        val touchMajor: Float,
        var phase: Phase = Phase.LIVE_DRAGGING,
        var lastEventTime: Long = virtualDownTime,
        var currentX: Float = anchorX,
        var currentY: Float = anchorY,
        var stillAnchorX: Float = anchorX,
        var stillAnchorY: Float = anchorY,
        var stillSinceMs: Long = virtualDownTime,
        var upwardVelocityPxPerMs: Float = 0f,
        var lateralVelocityPxPerMs: Float = 0f,
        var settleRunnable: Runnable? = null,
    )

    private val stateLock = Any()
    private val navModeLock = Any()
    private val nextSessionId = AtomicLong(1L)
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile private var activeSession: Session? = null

    @Volatile private var lastEndedAtMs: Long = -1L

    @Volatile private var navModeCachedGesture: Boolean = false

    @Volatile private var navModeUpdatedAtMs: Long = 0L

    @Volatile private var cachedGetDisplayIdMethod: Method? = null

    @Volatile private var cachedSetDisplayIdMethod: Method? = null

    fun isSupportedAction(action: String): Boolean {
        return action == GestureConfig.ACTION_RECENTS || action == GestureConfig.ACTION_HOME
    }

    internal fun targetModeForAction(action: String): TargetMode? {
        return when (action) {
            GestureConfig.ACTION_RECENTS -> TargetMode.RECENTS
            GestureConfig.ACTION_HOME -> TargetMode.HOME
            else -> null
        }
    }

    fun canStart(
        context: Context,
        action: String,
        gesture: String,
    ): Boolean {
        if (!RuntimeGestureConfig.liveRecentsSwipe) return false
        if (!isSupportedAction(action)) return false
        if (!GestureConfig.isSwipeGesture(gesture)) return false
        if (SceneGuard.isLandscape(context)) return false
        if (!isGestureNavigationEnabled(context)) return false
        val now = SystemClock.uptimeMillis()
        val lastEnd = lastEndedAtMs
        if (lastEnd >= 0L && now - lastEnd in 0L until RECENTS_BRIDGE_COOLDOWN_MS) {
            return false
        }
        return synchronized(stateLock) { activeSession == null }
    }

    fun isDragging(): Boolean {
        return activeSession?.phase == Phase.LIVE_DRAGGING
    }

    fun start(
        context: Context,
        action: String,
        edge: EdgeGestureDetector.Edge,
        gesture: String,
        triggerEvent: MotionEvent,
        policyFlags: Int,
        forwarder: EventForwarder,
    ): Boolean {
        val targetMode = targetModeForAction(action) ?: return false
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
        val bounds = runCatching { VersionCompat.getScreenBounds(windowManager) }.getOrNull() ?: return false
        val screenW = bounds.width().toFloat()
        val screenH = bounds.height().toFloat()
        val density = context.resources?.displayMetrics?.density?.takeIf { it > 0f } ?: return false
        if (screenW <= 0f || screenH <= 0f) return false

        val (anchorX, anchorY) = bottomAnchor(screenW, screenH, density)
        val primerFrames = computePrimerFrames(triggerEvent.eventTime, anchorX, anchorY, density)
        val lastPrimer = primerFrames.last()
        val downTime = primerFrames.first().eventTimeMs
        val deviceId = triggerEvent.deviceId
        val inputSource = triggerEvent.source
        val displayId = readDisplayId(triggerEvent)
        val touchMajor = triggerEvent.touchMajor.takeIf { it > 0f }?.coerceIn(12f, 64f) ?: 28f

        val created =
            Session(
                id = nextSessionId.getAndIncrement(),
                contextRef = WeakReference(context.applicationContext ?: context),
                targetMode = targetMode,
                edge = edge,
                gesture = gesture,
                claimX = triggerEvent.rawX,
                claimY = triggerEvent.rawY,
                screenW = screenW,
                screenH = screenH,
                density = density,
                anchorX = anchorX,
                anchorY = anchorY,
                virtualDownTime = downTime,
                sourceDeviceId = deviceId,
                sourceInputSource = inputSource,
                sourceDisplayId = displayId,
                policyFlags = policyFlags,
                touchMajor = touchMajor,
                phase = Phase.LIVE_DRAGGING,
                lastEventTime = lastPrimer.eventTimeMs,
                currentX = lastPrimer.x,
                currentY = lastPrimer.y,
                stillAnchorX = lastPrimer.x,
                stillAnchorY = lastPrimer.y,
                stillSinceMs = lastPrimer.eventTimeMs,
                upwardVelocityPxPerMs = PRIMER_EXIT_VEL_DP_PER_MS * density,
            )

        val replaced =
            synchronized(stateLock) {
                val prev = activeSession
                activeSession = created
                prev
            }
        if (replaced != null) {
            cancelRunnableOf(replaced)
            emitTerminal(replaced, MotionEvent.ACTION_CANCEL, replaced.lastEventTime + 1L, forwarder)
        }

        for (frame in primerFrames) {
            val ev =
                obtainTouchEvent(
                    downTime = downTime,
                    eventTime = frame.eventTimeMs,
                    action = frame.action,
                    x = frame.x,
                    y = frame.y,
                    touchMajor = touchMajor,
                    deviceId = deviceId,
                    source = inputSource,
                    displayId = displayId,
                )
            forwardEvent(forwarder, ev, policyFlags)
        }
        AppLogger.i(
            "Action",
            "live bottom-swipe started mode=$targetMode edge=$edge gesture=$gesture devId=$deviceId src=$inputSource",
        )
        return true
    }

    fun onPhysicalMove(
        event: MotionEvent,
        forwarder: EventForwarder,
    ): Boolean {
        val snapshot =
            synchronized(stateLock) {
                val current = activeSession ?: return false
                if (current.phase != Phase.LIVE_DRAGGING) return false
                val point =
                    computeVirtualPoint(
                        gesture = current.gesture,
                        edge = current.edge,
                        claimX = current.claimX,
                        claimY = current.claimY,
                        rawX = event.rawX,
                        rawY = event.rawY,
                        screenWidth = current.screenW,
                        screenHeight = current.screenH,
                        density = current.density,
                    )
                val eventTime = maxOf(event.eventTime, current.lastEventTime + 1L)
                val dtMs = (eventTime - current.lastEventTime).coerceAtLeast(1L)
                val instUpVel = (current.currentY - point.y) / dtMs.toFloat()
                val instLatVel = (point.x - current.currentX) / dtMs.toFloat()
                if (dtMs > VELOCITY_RESET_GAP_MS) {
                    current.upwardVelocityPxPerMs = instUpVel
                    current.lateralVelocityPxPerMs = instLatVel
                } else {
                    current.upwardVelocityPxPerMs = current.upwardVelocityPxPerMs * 0.35f + instUpVel * 0.65f
                    current.lateralVelocityPxPerMs = current.lateralVelocityPxPerMs * 0.35f + instLatVel * 0.65f
                }
                val stillSlopPx = STILL_SLOP_DP * current.density
                if (hypot(point.x - current.stillAnchorX, point.y - current.stillAnchorY) > stillSlopPx) {
                    current.stillAnchorX = point.x
                    current.stillAnchorY = point.y
                    current.stillSinceMs = eventTime
                }
                current.currentX = point.x
                current.currentY = point.y
                current.lastEventTime = eventTime
                MoveSnapshot(
                    downTime = current.virtualDownTime,
                    eventTime = eventTime,
                    x = point.x,
                    y = point.y,
                    touchMajor = current.touchMajor,
                    deviceId = current.sourceDeviceId,
                    source = current.sourceInputSource,
                    displayId = current.sourceDisplayId,
                    policyFlags = current.policyFlags,
                )
            }

        val ev =
            obtainTouchEvent(
                downTime = snapshot.downTime,
                eventTime = snapshot.eventTime,
                action = MotionEvent.ACTION_MOVE,
                x = snapshot.x,
                y = snapshot.y,
                touchMajor = snapshot.touchMajor,
                deviceId = snapshot.deviceId,
                source = snapshot.source,
                displayId = snapshot.displayId,
            )
        forwardEvent(forwarder, ev, snapshot.policyFlags)
        return true
    }

    fun onPhysicalEnd(
        event: MotionEvent,
        cancelled: Boolean,
        forwarder: EventForwarder,
    ): Boolean {
        val current: Session
        val plan: ReleasePlan
        val startX: Float
        val startY: Float
        val endTime: Long
        synchronized(stateLock) {
            current = activeSession ?: return false
            if (current.phase != Phase.LIVE_DRAGGING) return false
            endTime = maxOf(event.eventTime, current.lastEventTime + 1L)
            val pauseBeforeUpMs = (endTime - current.lastEventTime).coerceAtLeast(0L)
            current.lastEventTime = endTime
            startX = current.currentX
            startY = current.currentY
            val liftPx = (current.anchorY - startY).coerceAtLeast(0f)
            val stillDurationMs = (endTime - current.stillSinceMs).coerceAtLeast(0L)
            plan =
                if (cancelled) {
                    ReleasePlan.Cancel
                } else if (current.targetMode == TargetMode.HOME) {
                    evaluateHomeReleasePlan(
                        liftPx = liftPx,
                        upwardVelocityPxPerMs = current.upwardVelocityPxPerMs,
                        lateralVelocityPxPerMs = current.lateralVelocityPxPerMs,
                        stillDurationMs = stillDurationMs,
                        pauseBeforeUpMs = pauseBeforeUpMs,
                        density = current.density,
                    )
                } else {
                    evaluateReleasePlan(liftPx, stillDurationMs, current.density)
                }
            when (plan) {
                ReleasePlan.Cancel,
                ReleasePlan.ImmediateUp,
                -> {
                    activeSession = null
                    lastEndedAtMs = SystemClock.uptimeMillis()
                }
                is ReleasePlan.GlideAndHold,
                is ReleasePlan.FlingUp,
                -> {
                    current.phase = Phase.SETTLING
                }
            }
        }

        return when (plan) {
            ReleasePlan.Cancel -> {
                emitTerminal(current, MotionEvent.ACTION_CANCEL, endTime, forwarder)
                AppLogger.i("Action", "live bottom-swipe cancelled mode=${current.targetMode}")
                true
            }
            ReleasePlan.ImmediateUp -> {
                emitTerminal(current, MotionEvent.ACTION_UP, endTime, forwarder)
                AppLogger.i("Action", "live bottom-swipe immediate up mode=${current.targetMode}")
                true
            }
            is ReleasePlan.GlideAndHold -> {
                scheduleGlideAndHold(current, startX, startY, plan, forwarder)
                true
            }
            is ReleasePlan.FlingUp -> {
                scheduleFlingUp(current, startX, startY, plan, forwarder)
                true
            }
        }
    }

    fun onPhysicalDownInterrupt(forwarder: EventForwarder?) {
        abort(forwarder)
    }

    fun abort(forwarder: EventForwarder?) {
        val current: Session
        val terminalAction: Int
        val eventTime: Long
        synchronized(stateLock) {
            current = activeSession ?: return
            activeSession = null
            lastEndedAtMs = SystemClock.uptimeMillis()
            val liftPx = (current.anchorY - current.currentY).coerceAtLeast(0f)
            val minUpLiftDp = if (current.targetMode == TargetMode.HOME) HOME_IMMEDIATE_LIFT_DP else MIN_ALREADY_LOCKED_LIFT_DP
            terminalAction =
                if (current.phase == Phase.SETTLING && liftPx >= minUpLiftDp * current.density) {
                    MotionEvent.ACTION_UP
                } else {
                    MotionEvent.ACTION_CANCEL
                }
            eventTime = maxOf(SystemClock.uptimeMillis(), current.lastEventTime + 1L)
            current.lastEventTime = eventTime
        }
        cancelRunnableOf(current)
        if (forwarder != null) {
            emitTerminal(current, terminalAction, eventTime, forwarder)
            AppLogger.d("Action", "live bottom-swipe recents aborted action=$terminalAction")
        }
    }

    private fun scheduleGlideAndHold(
        target: Session,
        startX: Float,
        startY: Float,
        plan: ReleasePlan.GlideAndHold,
        forwarder: EventForwarder,
    ) {
        val targetY = (target.anchorY - plan.targetLiftPx).coerceIn(target.screenH * MIN_VIRTUAL_Y_RATIO, target.anchorY)
        val totalMs = plan.glideMs + plan.holdMs
        val creepPx =
            if (plan.glideMs > 0L) {
                SETTLE_CREEP_DP * target.density
            } else {
                SETTLE_HIGH_CREEP_DP * target.density
            }
        val startedUptimeMs = SystemClock.uptimeMillis()

        lateinit var tick: Runnable
        tick =
            Runnable {
                val ctx = target.contextRef.get()
                if (ctx == null || !DeviceState.canRunGestures(ctx)) {
                    abortIfCurrent(target, MotionEvent.ACTION_CANCEL, forwarder)
                    return@Runnable
                }
                val elapsed = (SystemClock.uptimeMillis() - startedUptimeMs).coerceAtLeast(0L)
                val step: StepOutcome =
                    synchronized(stateLock) {
                        if (activeSession !== target) return@Runnable
                        val eventTime = maxOf(SystemClock.uptimeMillis(), target.lastEventTime + 1L)
                        if (elapsed >= totalMs) {
                            activeSession = null
                            target.settleRunnable = null
                            lastEndedAtMs = SystemClock.uptimeMillis()
                            target.currentX = startX
                            target.currentY = targetY
                            target.lastEventTime = eventTime
                            StepOutcome(
                                action = MotionEvent.ACTION_UP,
                                eventTime = eventTime,
                                x = startX,
                                y = targetY,
                                finished = true,
                            )
                        } else {
                            val nextY =
                                computeSettleY(
                                    startY = startY,
                                    targetY = targetY,
                                    creepPx = creepPx,
                                    elapsedMs = elapsed,
                                    glideMs = plan.glideMs,
                                    holdMs = plan.holdMs,
                                )
                            target.currentX = startX
                            target.currentY = nextY
                            target.lastEventTime = eventTime
                            StepOutcome(
                                action = MotionEvent.ACTION_MOVE,
                                eventTime = eventTime,
                                x = startX,
                                y = nextY,
                                finished = false,
                            )
                        }
                    }

                val ev =
                    obtainTouchEvent(
                        downTime = target.virtualDownTime,
                        eventTime = step.eventTime,
                        action = step.action,
                        x = step.x,
                        y = step.y,
                        touchMajor = target.touchMajor,
                        deviceId = target.sourceDeviceId,
                        source = target.sourceInputSource,
                        displayId = target.sourceDisplayId,
                    )
                forwardEvent(forwarder, ev, target.policyFlags)
                if (step.finished) {
                    AppLogger.i(
                        "Action",
                        "live bottom-swipe recents settled glide=${plan.glideMs}ms hold=${plan.holdMs}ms",
                    )
                } else {
                    mainHandler.postDelayed(tick, SETTLE_FRAME_MS)
                }
            }

        synchronized(stateLock) {
            if (activeSession !== target) return
            target.settleRunnable = tick
        }
        mainHandler.postDelayed(tick, SETTLE_FRAME_MS)
    }

    private fun scheduleFlingUp(
        target: Session,
        startX: Float,
        startY: Float,
        plan: ReleasePlan.FlingUp,
        forwarder: EventForwarder,
    ) {
        val targetY = (target.anchorY - plan.targetLiftPx).coerceIn(target.screenH * HOME_FLING_MIN_Y_RATIO, target.anchorY)
        val startedUptimeMs = SystemClock.uptimeMillis()

        lateinit var tick: Runnable
        tick =
            Runnable {
                val ctx = target.contextRef.get()
                if (ctx == null || !DeviceState.canRunGestures(ctx)) {
                    abortIfCurrent(target, MotionEvent.ACTION_CANCEL, forwarder)
                    return@Runnable
                }
                val elapsed = (SystemClock.uptimeMillis() - startedUptimeMs).coerceAtLeast(0L)
                if (elapsed >= plan.durationMs) {
                    val moveTime: Long
                    val upTime: Long
                    synchronized(stateLock) {
                        if (activeSession !== target) return@Runnable
                        activeSession = null
                        target.settleRunnable = null
                        lastEndedAtMs = SystemClock.uptimeMillis()
                        target.currentX = startX
                        target.currentY = targetY
                        moveTime = maxOf(SystemClock.uptimeMillis(), target.lastEventTime + 1L)
                        upTime = moveTime + 1L
                        target.lastEventTime = upTime
                    }
                    val moveEv =
                        obtainTouchEvent(
                            downTime = target.virtualDownTime,
                            eventTime = moveTime,
                            action = MotionEvent.ACTION_MOVE,
                            x = startX,
                            y = targetY,
                            touchMajor = target.touchMajor,
                            deviceId = target.sourceDeviceId,
                            source = target.sourceInputSource,
                            displayId = target.sourceDisplayId,
                        )
                    forwardEvent(forwarder, moveEv, target.policyFlags)
                    val upEv =
                        obtainTouchEvent(
                            downTime = target.virtualDownTime,
                            eventTime = upTime,
                            action = MotionEvent.ACTION_UP,
                            x = startX,
                            y = targetY,
                            touchMajor = target.touchMajor,
                            deviceId = target.sourceDeviceId,
                            source = target.sourceInputSource,
                            displayId = target.sourceDisplayId,
                        )
                    forwardEvent(forwarder, upEv, target.policyFlags)
                    AppLogger.i("Action", "live bottom-swipe home fling duration=${plan.durationMs}ms")
                } else {
                    val step =
                        synchronized(stateLock) {
                            if (activeSession !== target) return@Runnable
                            val eventTime = maxOf(SystemClock.uptimeMillis(), target.lastEventTime + 1L)
                            val nextY = computeFlingUpY(startY, targetY, elapsed, plan.durationMs)
                            target.currentX = startX
                            target.currentY = nextY
                            target.lastEventTime = eventTime
                            StepOutcome(
                                action = MotionEvent.ACTION_MOVE,
                                eventTime = eventTime,
                                x = startX,
                                y = nextY,
                                finished = false,
                            )
                        }
                    val ev =
                        obtainTouchEvent(
                            downTime = target.virtualDownTime,
                            eventTime = step.eventTime,
                            action = step.action,
                            x = step.x,
                            y = step.y,
                            touchMajor = target.touchMajor,
                            deviceId = target.sourceDeviceId,
                            source = target.sourceInputSource,
                            displayId = target.sourceDisplayId,
                        )
                    forwardEvent(forwarder, ev, target.policyFlags)
                    mainHandler.postDelayed(tick, SETTLE_FRAME_MS)
                }
            }

        synchronized(stateLock) {
            if (activeSession !== target) return
            target.settleRunnable = tick
        }
        mainHandler.postDelayed(tick, SETTLE_FRAME_MS)
    }

    private fun abortIfCurrent(
        target: Session,
        action: Int,
        forwarder: EventForwarder,
    ) {
        val eventTime: Long
        synchronized(stateLock) {
            if (activeSession !== target) return
            activeSession = null
            target.settleRunnable = null
            lastEndedAtMs = SystemClock.uptimeMillis()
            eventTime = maxOf(SystemClock.uptimeMillis(), target.lastEventTime + 1L)
            target.lastEventTime = eventTime
        }
        emitTerminal(target, action, eventTime, forwarder)
    }

    private fun cancelRunnableOf(session: Session) {
        val runnable =
            synchronized(stateLock) {
                session.settleRunnable.also { session.settleRunnable = null }
            } ?: return
        runCatching { mainHandler.removeCallbacks(runnable) }
    }

    private fun emitTerminal(
        session: Session,
        action: Int,
        eventTime: Long,
        forwarder: EventForwarder,
    ) {
        val ev =
            obtainTouchEvent(
                downTime = session.virtualDownTime,
                eventTime = eventTime,
                action = action,
                x = session.currentX,
                y = session.currentY,
                touchMajor = session.touchMajor,
                deviceId = session.sourceDeviceId,
                source = session.sourceInputSource,
                displayId = session.sourceDisplayId,
            )
        forwardEvent(forwarder, ev, session.policyFlags)
    }

    private fun forwardEvent(
        forwarder: EventForwarder,
        event: MotionEvent,
        policyFlags: Int,
    ) {
        val delegated =
            runCatching {
                InputInjectionGuard.runIgnoring {
                    forwarder.forward(event, policyFlags)
                }
            }.onFailure {
                AppLogger.w("Action", "live bottom-swipe forward failed: ${it.message}")
            }.getOrDefault(false)
        if (!delegated) {
            event.recycle()
        }
    }

    private fun obtainTouchEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        touchMajor: Float,
        deviceId: Int,
        source: Int,
        displayId: Int,
    ): MotionEvent {
        val props =
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        val coords =
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 0.7f
                size = (touchMajor / 100f).coerceIn(0.05f, 1f)
                this.touchMajor = touchMajor
                touchMinor = touchMajor
                toolMajor = touchMajor
                toolMinor = touchMajor
            }
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            arrayOf(props),
            arrayOf(coords),
            0,
            0,
            1f,
            1f,
            deviceId,
            0,
            source,
            0,
        ).also { ev ->
            ev.setLocation(x, y)
            runCatching {
                val method =
                    cachedSetDisplayIdMethod
                        ?: ev.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType)
                            .also { cachedSetDisplayIdMethod = it }
                method.invoke(ev, displayId)
            }
        }
    }

    private fun readDisplayId(event: MotionEvent): Int {
        return runCatching {
            val method =
                cachedGetDisplayIdMethod
                    ?: event.javaClass.getMethod("getDisplayId").also { cachedGetDisplayIdMethod = it }
            method.invoke(event) as? Int ?: 0
        }.getOrDefault(0)
    }

    private fun isGestureNavigationEnabled(context: Context): Boolean {
        val now = SystemClock.uptimeMillis()
        if (navModeUpdatedAtMs > 0L && now - navModeUpdatedAtMs in 0L until NAV_MODE_CACHE_TTL_MS) {
            return navModeCachedGesture
        }
        synchronized(navModeLock) {
            val current = SystemClock.uptimeMillis()
            if (navModeUpdatedAtMs > 0L && current - navModeUpdatedAtMs in 0L until NAV_MODE_CACHE_TTL_MS) {
                return navModeCachedGesture
            }
            val enabled =
                runCatching {
                    Settings.Secure.getInt(context.contentResolver, "navigation_mode", 0) == GESTURE_NAV_MODE
                }.getOrDefault(false)
            navModeCachedGesture = enabled
            navModeUpdatedAtMs = current
            return enabled
        }
    }

    internal fun bottomAnchor(
        screenWidth: Float,
        screenHeight: Float,
        density: Float,
    ): Pair<Float, Float> {
        val safeMin = (screenHeight - 10f).coerceAtLeast(1f)
        val safeMax = (screenHeight - 1f).coerceAtLeast(1f)
        val anchorY = (screenHeight - BOTTOM_EDGE_INSET_DP * density).coerceIn(safeMin, safeMax)
        return (screenWidth * 0.5f) to anchorY
    }

    internal fun computeVirtualPoint(
        gesture: String,
        edge: EdgeGestureDetector.Edge,
        claimX: Float,
        claimY: Float,
        rawX: Float,
        rawY: Float,
        screenWidth: Float,
        screenHeight: Float,
        density: Float,
    ): VirtualPoint {
        val (anchorX, anchorY) = bottomAnchor(screenWidth, screenHeight, density)
        val forwardDeltaPx =
            when (gesture) {
                GestureConfig.GESTURE_SWIPE_DOWN -> rawY - claimY
                GestureConfig.GESTURE_SWIPE_UP -> claimY - rawY
                GestureConfig.GESTURE_SWIPE_IN ->
                    if (edge == EdgeGestureDetector.Edge.LEFT) rawX - claimX else claimX - rawX
                else -> 0f
            }
        val lateralDeltaPx =
            when (gesture) {
                GestureConfig.GESTURE_SWIPE_DOWN,
                GestureConfig.GESTURE_SWIPE_UP,
                -> (rawX - claimX) * LATERAL_GAIN
                else -> 0f
            }
        val virtualX = (anchorX + lateralDeltaPx).coerceIn(screenWidth * 0.12f, screenWidth * 0.88f)
        val primerLiftPx = PRIMER_STEP_DP.last() * density
        val virtualY =
            (anchorY - primerLiftPx - forwardDeltaPx * VERTICAL_GAIN)
                .coerceIn(screenHeight * MIN_VIRTUAL_Y_RATIO, anchorY)
        val liftPx = (anchorY - virtualY).coerceAtLeast(0f)
        return VirtualPoint(x = virtualX, y = virtualY, liftPx = liftPx)
    }

    internal fun computePrimerFrames(
        claimTimeMs: Long,
        anchorX: Float,
        anchorY: Float,
        density: Float,
    ): List<PrimerFrame> {
        val stepIntervalMs = PRIMER_DOWN_OFFSET_MS / (PRIMER_STEP_DP.size - 1)
        return PRIMER_STEP_DP.mapIndexed { idx, liftDp ->
            val offsetMs = (PRIMER_STEP_DP.lastIndex - idx) * stepIntervalMs
            val action = if (idx == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE
            PrimerFrame(
                action = action,
                eventTimeMs = claimTimeMs - offsetMs,
                x = anchorX,
                y = (anchorY - liftDp * density).coerceAtLeast(1f),
            )
        }
    }

    internal fun evaluateHomeReleasePlan(
        liftPx: Float,
        upwardVelocityPxPerMs: Float,
        lateralVelocityPxPerMs: Float,
        stillDurationMs: Long,
        pauseBeforeUpMs: Long,
        density: Float,
    ): ReleasePlan {
        if (liftPx < CANCEL_LIFT_THRESHOLD_DP * density) {
            return ReleasePlan.Cancel
        }
        val fresh = pauseBeforeUpMs <= HOME_VEL_FRESH_MS && stillDurationMs < HOME_STILL_CUTOFF_MS
        val freshUpVel = if (fresh) upwardVelocityPxPerMs else 0f
        val freshLatVel = if (fresh) abs(lateralVelocityPxPerMs) else 0f
        if (liftPx >= HOME_IMMEDIATE_LIFT_DP * density &&
            freshUpVel >= HOME_IMMEDIATE_VEL_DP_PER_MS * density &&
            freshUpVel >= freshLatVel * HOME_LATERAL_DOMINANCE_RATIO
        ) {
            return ReleasePlan.ImmediateUp
        }
        return ReleasePlan.FlingUp(
            targetLiftPx = maxOf(liftPx + HOME_FLING_BOOST_DP * density, HOME_MIN_TARGET_LIFT_DP * density),
            durationMs = HOME_FLING_DURATION_MS,
        )
    }

    internal fun computeFlingUpY(
        startY: Float,
        targetY: Float,
        elapsedMs: Long,
        durationMs: Long,
    ): Float {
        if (targetY >= startY || durationMs <= 0L) return targetY
        val u = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        val eased = 0.7f * u + 0.3f * u * u
        return startY + (targetY - startY) * eased
    }

    internal fun evaluateReleasePlan(
        liftPx: Float,
        stillDurationMs: Long,
        density: Float,
    ): ReleasePlan {
        if (liftPx < CANCEL_LIFT_THRESHOLD_DP * density) {
            return ReleasePlan.Cancel
        }
        if (liftPx >= MIN_ALREADY_LOCKED_LIFT_DP * density && stillDurationMs >= MIN_ALREADY_LOCKED_STILL_MS) {
            return ReleasePlan.ImmediateUp
        }
        val minTarget = TARGET_RECENTS_LIFT_DP * density
        val needsGlide = liftPx < minTarget - 4f * density
        val targetLiftPx = if (needsGlide) minTarget else liftPx + SETTLE_HIGH_CREEP_DP * density
        val glideMs = if (needsGlide) SETTLE_GLIDE_MS else 0L
        val holdMs =
            if (needsGlide) {
                SETTLE_HOLD_MS
            } else {
                (SETTLE_HOLD_MS - stillDurationMs).coerceIn(SETTLE_MIN_HOLD_MS, SETTLE_HOLD_MS)
            }
        return ReleasePlan.GlideAndHold(
            targetLiftPx = targetLiftPx,
            glideMs = glideMs,
            holdMs = holdMs,
        )
    }

    internal fun computeSettleY(
        startY: Float,
        targetY: Float,
        creepPx: Float,
        elapsedMs: Long,
        glideMs: Long,
        holdMs: Long,
    ): Float {
        if (targetY >= startY) return targetY
        val totalRise = startY - targetY
        val effectiveCreep = if (glideMs > 0L) minOf(creepPx, totalRise * 0.4f) else totalRise
        val glideEndY = targetY + effectiveCreep
        return if (glideMs > 0L && elapsedMs < glideMs) {
            val u = (elapsedMs.toFloat() / glideMs.toFloat()).coerceIn(0f, 1f)
            val rem = 1f - u
            val eased = 1f - (0.85f * rem * rem + 0.15f * rem)
            startY + (glideEndY - startY) * eased
        } else {
            val holdElapsed = (elapsedMs - glideMs).coerceAtLeast(0L)
            val creepDuration = (holdMs - FINAL_ZERO_VEL_MS).coerceAtLeast(16L)
            val v = (holdElapsed.toFloat() / creepDuration.toFloat()).coerceIn(0f, 1f)
            val creepEased = 1f - (1f - v) * (1f - v)
            glideEndY + (targetY - glideEndY) * creepEased
        }
    }

    private data class MoveSnapshot(
        val downTime: Long,
        val eventTime: Long,
        val x: Float,
        val y: Float,
        val touchMajor: Float,
        val deviceId: Int,
        val source: Int,
        val displayId: Int,
        val policyFlags: Int,
    )

    private data class StepOutcome(
        val action: Int,
        val eventTime: Long,
        val x: Float,
        val y: Float,
        val finished: Boolean,
    )

    private const val GESTURE_NAV_MODE = 2
    private const val NAV_MODE_CACHE_TTL_MS = 2_000L
    internal const val RECENTS_BRIDGE_COOLDOWN_MS = 280L
    internal const val BOTTOM_EDGE_INSET_DP = 2f
    internal const val PRIMER_DOWN_OFFSET_MS = 24L
    internal val PRIMER_STEP_DP = floatArrayOf(0f, 12f, 26f, 42f)
    internal const val VERTICAL_GAIN = 1.35f
    internal const val LATERAL_GAIN = 0.85f
    internal const val MIN_VIRTUAL_Y_RATIO = 0.25f
    internal const val CANCEL_LIFT_THRESHOLD_DP = 24f
    internal const val MIN_ALREADY_LOCKED_LIFT_DP = 120f
    internal const val MIN_ALREADY_LOCKED_STILL_MS = 160L
    internal const val STILL_SLOP_DP = 6f
    internal const val TARGET_RECENTS_LIFT_DP = 152f
    internal const val SETTLE_CREEP_DP = 10f
    internal const val SETTLE_HIGH_CREEP_DP = 4f
    internal const val SETTLE_GLIDE_MS = 96L
    internal const val SETTLE_HOLD_MS = 152L
    internal const val SETTLE_MIN_HOLD_MS = 72L
    internal const val FINAL_ZERO_VEL_MS = 24L
    internal const val SETTLE_FRAME_MS = 8L
    internal const val PRIMER_EXIT_VEL_DP_PER_MS = 2.0f
    internal const val VELOCITY_RESET_GAP_MS = 48L
    internal const val HOME_VEL_FRESH_MS = 40L
    internal const val HOME_STILL_CUTOFF_MS = 80L
    internal const val HOME_IMMEDIATE_LIFT_DP = 96f
    internal const val HOME_IMMEDIATE_VEL_DP_PER_MS = 1.0f
    internal const val HOME_LATERAL_DOMINANCE_RATIO = 1.25f
    internal const val HOME_FLING_BOOST_DP = 56f
    internal const val HOME_MIN_TARGET_LIFT_DP = 128f
    internal const val HOME_FLING_DURATION_MS = 32L
    internal const val HOME_FLING_MIN_Y_RATIO = 0.06f
}
