package com.example.edgegesture

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.example.edgegesture.automation.AccessibilityAutomationRunner
import com.example.edgegesture.automation.AutomationRecorderOverlay
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.logging.AppLogger
import com.example.edgegesture.logging.LogLevel
import com.example.edgegesture.ui.utils.t
import kotlin.math.abs

class EdgeAccessibilityService : AccessibilityService() {
    private val edgeViews = mutableMapOf<EdgeGestureDetector.Edge, View>()
    private val touchControllers = mutableMapOf<EdgeGestureDetector.Edge, EdgeTouchController>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private var overlaySignature: OverlaySignature? = null
    private var edgeOverlaysSuspended = false

    private val configReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (intent.action) {
                    GestureConfig.ACTION_CONFIG_CHANGED -> {
                        RuntimeGestureConfig.updateFromIntent(intent)
                        refreshEdgeOverlays()
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        cancelActiveSessions()
                        if (SceneGuard.updateAccessibilityKeyboardVisible(false)) {
                            refreshEdgeOverlays()
                        }
                        DebugLog.info("accessibility input state reset by screen off")
                    }
                }
            }
        }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppLanguageManager.sync(this)
        loadRuntimeConfig()
        registerConfigReceiver()
        syncKeyboardVisibility()
        refreshEdgeOverlays()
        AccessibilityAutomationRunner.registerService(this)
        AppLogger.a11y(LogLevel.INFO, "Service", "accessibility service connected")
    }

    private fun syncKeyboardVisibility(): Boolean {
        val visible = SceneGuard.detectAccessibilityImeVisible(runCatching { windows }.getOrNull())
        return SceneGuard.updateAccessibilityKeyboardVisible(visible)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val pkgChanged = SceneGuard.updateAccessibilityForegroundPackage(this, event.packageName?.toString())
                val imeChanged = syncKeyboardVisibility()
                if (pkgChanged || imeChanged) {
                    refreshEdgeOverlays()
                }
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> {
                if (syncKeyboardVisibility()) {
                    refreshEdgeOverlays()
                }
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AutomationRecorderOverlay.onConfigurationChanged(this)
        syncKeyboardVisibility()
        refreshEdgeOverlays()
    }

    override fun onDestroy() {
        AutomationRecorderOverlay.cancel(t("无障碍服务已断开", "Accessibility service disconnected"))
        AccessibilityAutomationRunner.unregisterService(this)
        if (instance === this) {
            instance = null
        }
        mainHandler.removeCallbacksAndMessages(null)
        removeEdgeOverlays()
        unregisterConfigReceiver()
        super.onDestroy()
    }

    private fun loadRuntimeConfig() {
        val prefs = SavedConfigBroadcaster.chooseConfigPrefs(this)
        RuntimeGestureConfig.updateFromPreferences(prefs)
    }

    private fun registerConfigReceiver() {
        if (receiverRegistered) return
        val filter =
            IntentFilter().apply {
                addAction(GestureConfig.ACTION_CONFIG_CHANGED)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
        VersionCompat.registerReceiverCompat(
            this,
            configReceiver,
            filter,
            exported = false,
        )
        receiverRegistered = true
    }

    private fun cancelActiveSessions() {
        touchControllers.values.forEach { it.cleanup() }
    }

    private fun unregisterConfigReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(configReceiver) }
        receiverRegistered = false
    }

    internal fun applyConfig(intent: Intent) {
        val copy = Intent(intent)
        mainHandler.post {
            AppLanguageManager.sync(this)
            RuntimeGestureConfig.updateFromIntent(copy)
            refreshEdgeOverlays()
        }
    }

    internal fun setEdgeOverlaysSuspended(suspended: Boolean) {
        mainHandler.post {
            if (edgeOverlaysSuspended == suspended) return@post
            edgeOverlaysSuspended = suspended
            if (suspended) {
                removeEdgeOverlays()
                overlaySignature = null
            } else {
                refreshEdgeOverlays()
            }
        }
    }

    private fun refreshEdgeOverlays() {
        if (edgeOverlaysSuspended) {
            removeEdgeOverlays()
            overlaySignature = OverlaySignature.disabled()
            return
        }

        if (!RuntimeGestureConfig.enabled) {
            removeEdgeOverlays()
            overlaySignature = OverlaySignature.disabled()
            AppLogger.a11y(LogLevel.INFO, "Overlay", "accessibility overlay disabled by config")
            return
        }

        if (isEnhancedEngineActive()) {
            removeEdgeOverlays()
            overlaySignature = OverlaySignature.disabled()
            AppLogger.a11y(LogLevel.INFO, "Overlay", "accessibility overlay paused because LSPosed engine is active")
            return
        }

        if (SceneGuard.isBlockedInAccessibility(this)) {
            removeEdgeOverlays()
            overlaySignature = OverlaySignature.disabled()
            AppLogger.a11y(LogLevel.INFO, "Overlay", "accessibility overlay paused by scene guard")
            return
        }

        val bounds = VersionCompat.getScreenBounds(windowManager)
        val screenWidth = bounds.width()
        val screenHeight = bounds.height()
        val edgeWidthPx = accessibilityEdgeWidthPx(screenWidth)
        val systemGestureGapPx = systemGestureGapPx(screenWidth)
        val leftRange = RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.LEFT)
        val rightRange = RuntimeGestureConfig.triggerRangeFor(EdgeGestureDetector.Edge.RIGHT)
        val leftTop = (screenHeight * leftRange.first / 100f).toInt()
        val leftBottom = (screenHeight * leftRange.second / 100f).toInt()
        val leftHeight = (leftBottom - leftTop).coerceAtLeast(1)
        val rightTop = (screenHeight * rightRange.first / 100f).toInt()
        val rightBottom = (screenHeight * rightRange.second / 100f).toInt()
        val rightHeight = (rightBottom - rightTop).coerceAtLeast(1)
        val leftSupported = hasSupportedAccessibilityAction(EdgeGestureDetector.Edge.LEFT)
        val rightSupported = hasSupportedAccessibilityAction(EdgeGestureDetector.Edge.RIGHT)
        val leftSwipeIn = RuntimeGestureConfig.hasAnyActionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_IN)
        val rightSwipeIn = RuntimeGestureConfig.hasAnyActionFor(EdgeGestureDetector.Edge.RIGHT, GestureConfig.GESTURE_SWIPE_IN)
        val nextSignature =
            OverlaySignature(
                enabled = true,
                edgeWidthPx = edgeWidthPx,
                systemGestureGapPx = systemGestureGapPx,
                leftTop = leftTop,
                leftHeight = leftHeight,
                rightTop = rightTop,
                rightHeight = rightHeight,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                leftSupported = leftSupported,
                rightSupported = rightSupported,
                leftSwipeIn = leftSwipeIn,
                rightSwipeIn = rightSwipeIn,
            )
        if (overlaySignature == nextSignature) {
            return
        }

        removeEdgeOverlays()

        if (leftSupported) {
            addEdgeOverlay(
                EdgeGestureDetector.Edge.LEFT,
                edgeWidthPx,
                leftHeight,
                leftTop,
                screenWidth,
                screenHeight,
                systemGestureGapPx,
            )
        }
        if (rightSupported) {
            addEdgeOverlay(
                EdgeGestureDetector.Edge.RIGHT,
                edgeWidthPx,
                rightHeight,
                rightTop,
                screenWidth,
                screenHeight,
                systemGestureGapPx,
            )
        }
        overlaySignature = nextSignature

        AppLogger.a11y(
            LogLevel.INFO,
            "Overlay",
            "accessibility overlays refreshed width=${edgeWidthPx}px " +
                "left=$leftTop..${leftTop + leftHeight} right=$rightTop..${rightTop + rightHeight}",
        )
    }

    private fun addEdgeOverlay(
        edge: EdgeGestureDetector.Edge,
        width: Int,
        height: Int,
        top: Int,
        screenWidth: Int,
        screenHeight: Int,
        systemGestureGapPx: Int,
    ) {
        val controller = EdgeTouchController(this, edge, screenWidth, screenHeight)
        val overlayWidth = width
        val overlayHeight = height
        val view =
            View(this).apply {
                setBackgroundColor(0x00000000)
                isHapticFeedbackEnabled = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    systemGestureExclusionRects =
                        if (RuntimeGestureConfig.hasAnyActionFor(edge, GestureConfig.GESTURE_SWIPE_IN)) {
                            listOf(Rect(0, 0, overlayWidth, overlayHeight))
                        } else {
                            emptyList()
                        }
                }
                setOnTouchListener { _, event -> controller.onTouch(event) }
            }

        val params =
            WindowManager.LayoutParams(
                width,
                height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x =
                    if (edge == EdgeGestureDetector.Edge.LEFT) {
                        systemGestureGapPx
                    } else {
                        screenWidth - width - systemGestureGapPx
                    }
                y = top
                preferredRefreshRate = PREFERRED_REFRESH_RATE
                VersionCompat.applyCutoutModeAlways(this)
            }

        runCatching {
            windowManager.addView(view, params)
            edgeViews[edge] = view
            touchControllers[edge] = controller
        }.onFailure {
            AppLogger.a11y(LogLevel.ERROR, "Overlay", "accessibility add overlay failed edge=$edge message=${it.message}", it)
        }
    }

    private fun removeEdgeOverlays() {
        touchControllers.values.forEach { it.cleanup() }
        edgeViews.values.forEach { view ->
            runCatching { windowManager.removeView(view) }
        }
        edgeViews.clear()
        touchControllers.clear()
    }

    internal fun dispatchPointerTap(
        x: Float,
        y: Float,
    ) {
        removeEdgeOverlays()
        overlaySignature = null
        mainHandler.postDelayed({
            AccessibilityActionDispatcher.tap(this, x, y) {
                mainHandler.postDelayed({ refreshEdgeOverlays() }, PASS_THROUGH_RESTORE_DELAY_MS)
            }
        }, PASS_THROUGH_TAP_DELAY_MS)
    }

    private fun schedulePassThroughTap(
        x: Float,
        y: Float,
        delayMs: Long,
    ): Runnable {
        val runnable =
            Runnable {
                DebugLog.info("accessibility pass-through tap x=$x y=$y")
                removeEdgeOverlays()
                overlaySignature = null
                mainHandler.postDelayed({
                    AccessibilityActionDispatcher.tap(this, x, y) {
                        mainHandler.postDelayed({ refreshEdgeOverlays() }, PASS_THROUGH_RESTORE_DELAY_MS)
                    }
                }, PASS_THROUGH_TAP_DELAY_MS)
            }
        mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
        return runnable
    }

    private fun cancelPassThroughTap(runnable: Runnable?) {
        if (runnable != null) {
            mainHandler.removeCallbacks(runnable)
        }
    }

    private data class OverlaySignature(
        val enabled: Boolean,
        val edgeWidthPx: Int,
        val systemGestureGapPx: Int,
        val leftTop: Int,
        val leftHeight: Int,
        val rightTop: Int,
        val rightHeight: Int,
        val screenWidth: Int,
        val screenHeight: Int,
        val leftSupported: Boolean,
        val rightSupported: Boolean,
        val leftSwipeIn: Boolean,
        val rightSwipeIn: Boolean,
    ) {
        companion object {
            fun disabled() =
                OverlaySignature(
                    enabled = false,
                    edgeWidthPx = 0,
                    systemGestureGapPx = 0,
                    leftTop = 0,
                    leftHeight = 0,
                    rightTop = 0,
                    rightHeight = 0,
                    screenWidth = 0,
                    screenHeight = 0,
                    leftSupported = false,
                    rightSupported = false,
                    leftSwipeIn = false,
                    rightSwipeIn = false,
                )
        }
    }

    private fun hasSupportedAccessibilityAction(edge: EdgeGestureDetector.Edge): Boolean {
        return RuntimeGestureConfig.hasAnyActionForEdge(edge)
    }

    internal fun isEnhancedEngineActive(): Boolean {
        return runCatching {
            val now = SystemClock.elapsedRealtime()
            val currentBootCount = DebugLog.currentBootCount(this)
            val cached = SavedConfigProvider.readCachedStatus()
            val (startedAt, savedBootCount) =
                if (cached.hasData &&
                    (
                        (cached.bootCount >= 0 && currentBootCount >= 0 && cached.bootCount == currentBootCount) ||
                            ((cached.bootCount < 0 || currentBootCount < 0) && cached.startedAt > 0L)
                    )
                ) {
                    cached.startedAt to cached.bootCount
                } else {
                    val prefs =
                        createDeviceProtectedStorageContext()
                            .getSharedPreferences(GestureConfig.STATUS_PREFS_NAME, MODE_PRIVATE)
                    prefs.getLong(GestureConfig.KEY_STATUS_STARTED_AT, 0L) to
                        prefs.getInt(GestureConfig.KEY_STATUS_BOOT_COUNT, -1)
                }
            DebugLog.isStatusFresh(
                timestamp = startedAt,
                nowElapsedMs = now,
                savedBootCount = savedBootCount,
                currentBootCount = currentBootCount,
            )
        }.getOrDefault(false)
    }

    private fun accessibilityEdgeWidthPx(screenWidth: Int): Int {
        val density = resources.displayMetrics.density
        val requestedPx =
            RuntimeGestureConfig.edgeWidthDp
                .coerceAtLeast(GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP) * density
        val hardLimitPx = GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_DP * density
        val percentLimitPx = screenWidth * GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_SCREEN_PERCENT
        return requestedPx
            .coerceAtMost(hardLimitPx)
            .coerceAtMost(percentLimitPx)
            .toInt()
            .coerceAtLeast((GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP * density).toInt())
    }

    private fun systemGestureGapPx(screenWidth: Int): Int {
        val density = resources.displayMetrics.density
        return (GestureConfig.ACCESSIBILITY_SYSTEM_GESTURE_GAP_DP * density)
            .coerceAtMost(screenWidth * GestureConfig.ACCESSIBILITY_MAX_SYSTEM_GESTURE_GAP_SCREEN_PERCENT)
            .toInt()
            .coerceAtLeast(0)
    }

    private val windowManager: WindowManager
        get() = getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private class EdgeTouchController(
        private val service: EdgeAccessibilityService,
        private val edge: EdgeGestureDetector.Edge,
        private val screenWidth: Int,
        private val screenHeight: Int,
    ) {
        private var session: TouchSession? = null
        private var pendingTap: PendingTap? = null
        private val longPressIndicator = EdgeFeedbackOverlay.EdgeLongPressIndicator(useAccessibilityLayer = true)

        fun cleanup() {
            cancelLongPress(session)
            longPressIndicator.dismissImmediate()
            session?.pointerController?.cancel(immediate = true)
            session = null
            pendingTap?.passThroughTap?.let { service.cancelPassThroughTap(it) }
            pendingTap = null
        }

        private fun cancelLongPress(target: TouchSession?) {
            longPressIndicator.cancel()
            val runnable = target?.longPressRunnable ?: return
            target.longPressRunnable = null
            service.mainHandler.removeCallbacks(runnable)
        }

        fun onTouch(event: MotionEvent): Boolean {
            if (!RuntimeGestureConfig.enabled || !DeviceState.canRunGestures(service)) {
                cleanup()
                return false
            }

            return when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (SceneGuard.isBlockedInAccessibility(service)) {
                        cleanup()
                        return false
                    }
                    cancelLongPress(session)
                    session?.pointerController?.cancel(immediate = true)
                    val zone = verticalZone(event.rawY)
                    val pending = pendingTap
                    val doubleAction = RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_DOUBLE_CLICK)
                    val isPotentialSecondTap =
                        pending != null &&
                            EdgeGestureDetector.isDoubleTapActionMatch(pending.action, doubleAction) &&
                            event.eventTime - pending.eventTime in 0L..doubleTapTimeoutMs()
                    if (isPotentialSecondTap) {
                        service.cancelPassThroughTap(pending.passThroughTap)
                        pendingTap = pending.copy(passThroughTap = null)
                    }
                    val newSession =
                        TouchSession(
                            downX = event.rawX,
                            downY = event.rawY,
                            createdAt = event.eventTime,
                            zone = zone,
                        )
                    session = newSession
                    if (!isPotentialSecondTap &&
                        RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_LONG_PRESS) !=
                        GestureConfig.ACTION_NONE
                    ) {
                        val delayMs = longPressTimeoutMs()
                        longPressIndicator.startCharging(service, edge, event.rawX, event.rawY, delayMs)
                        val runnable =
                            Runnable {
                                newSession.longPressRunnable = null
                                if (session !== newSession || newSession.claimedGesture != null) return@Runnable
                                val action =
                                    RuntimeGestureConfig.actionFor(
                                        edge,
                                        newSession.zone,
                                        GestureConfig.GESTURE_LONG_PRESS,
                                    )
                                if (action == GestureConfig.ACTION_NONE) {
                                    longPressIndicator.cancel()
                                    return@Runnable
                                }
                                if (action == GestureConfig.ACTION_SCREENSHOT || action == GestureConfig.ACTION_LOCK_SCREEN) {
                                    longPressIndicator.dismissImmediate()
                                } else {
                                    longPressIndicator.complete()
                                }
                                newSession.claimedGesture = GestureConfig.GESTURE_LONG_PRESS
                                pendingTap?.let { service.cancelPassThroughTap(it.passThroughTap) }
                                pendingTap = null
                                if (action == GestureConfig.ACTION_ONE_HAND_TAP) {
                                    newSession.actionDispatched = true
                                    newSession.pointerController =
                                        AccessibilityPointerController(
                                            service = service,
                                            edge = edge,
                                            screenWidth = screenWidth,
                                            screenHeight = screenHeight,
                                            downX = newSession.downX,
                                            downY = newSession.downY,
                                            notificationOnly = false,
                                        ).also {
                                            it.start(newSession.lastX, newSession.lastY)
                                        }
                                } else {
                                    newSession.actionDispatched = true
                                    AccessibilityActionDispatcher.perform(
                                        service = service,
                                        edge = edge,
                                        zone = newSession.zone,
                                        gesture = GestureConfig.GESTURE_LONG_PRESS,
                                        startX = newSession.downX,
                                        startY = newSession.downY,
                                        x = newSession.lastX,
                                        y = newSession.lastY,
                                    )
                                }
                            }
                        newSession.longPressRunnable = runnable
                        service.mainHandler.postDelayed(runnable, delayMs)
                    }
                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    cancelLongPress(session)
                    val activePointer = session?.pointerController
                    if (activePointer != null) {
                        activePointer.cancel()
                        session = null
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    handleMove(event)
                    true
                }

                MotionEvent.ACTION_UP -> {
                    handleUp(event)
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    cancelLongPress(session)
                    session?.pointerController?.cancel()
                    session = null
                    true
                }

                else -> true
            }
        }

        private fun handleMove(event: MotionEvent) {
            val current = session ?: return
            current.lastX = event.rawX
            current.lastY = event.rawY
            current.pointerController?.let {
                it.moveTo(event.rawX, event.rawY)
                return
            }
            if (current.claimedGesture != null) return

            val density = service.resources.displayMetrics.density
            val dx = event.rawX - current.downX
            val dy = event.rawY - current.downY
            val tapSlop = TAP_SLOP_DP * density
            if (abs(dx) > tapSlop || abs(dy) > tapSlop) {
                cancelLongPress(current)
            }

            val thresholdPx = RuntimeGestureConfig.swipeDistanceDp * density
            val angleDeg = RuntimeGestureConfig.swipeAngleDegrees
            val swipeUpEnabled =
                RuntimeGestureConfig.actionFor(edge, current.zone, GestureConfig.GESTURE_SWIPE_UP) !=
                    GestureConfig.ACTION_NONE
            val swipeDownEnabled =
                RuntimeGestureConfig.actionFor(edge, current.zone, GestureConfig.GESTURE_SWIPE_DOWN) !=
                    GestureConfig.ACTION_NONE
            val swipeInEnabled =
                RuntimeGestureConfig.actionFor(edge, current.zone, GestureConfig.GESTURE_SWIPE_IN) !=
                    GestureConfig.ACTION_NONE

            val matchedGesture =
                when {
                    swipeInEnabled && EdgeGestureDetector.isSwipeInMatch(edge, dx, dy, thresholdPx, angleDeg) ->
                        GestureConfig.GESTURE_SWIPE_IN
                    swipeUpEnabled &&
                        EdgeGestureDetector.isSwipeUpMatch(
                            dx,
                            dy,
                            thresholdPx,
                            angleDeg,
                            requireVerticalDominance = swipeInEnabled,
                        ) ->
                        GestureConfig.GESTURE_SWIPE_UP
                    swipeDownEnabled &&
                        EdgeGestureDetector.isSwipeDownMatch(
                            dx,
                            dy,
                            thresholdPx,
                            angleDeg,
                            requireVerticalDominance = swipeInEnabled,
                        ) ->
                        GestureConfig.GESTURE_SWIPE_DOWN
                    else -> null
                } ?: return

            cancelLongPress(current)
            current.claimedGesture = matchedGesture
            pendingTap?.let { service.cancelPassThroughTap(it.passThroughTap) }
            pendingTap = null
            val action = RuntimeGestureConfig.actionFor(edge, current.zone, matchedGesture)
            if (action == GestureConfig.ACTION_ONE_HAND_TAP) {
                current.actionDispatched = true
                current.pointerController =
                    AccessibilityPointerController(
                        service = service,
                        edge = edge,
                        screenWidth = screenWidth,
                        screenHeight = screenHeight,
                        downX = current.downX,
                        downY = current.downY,
                        notificationOnly = false,
                    ).also {
                        it.start(event.rawX, event.rawY)
                    }
                DebugLog.info("accessibility pointer started edge=$edge zone=${current.zone} gesture=$matchedGesture")
            } else {
                DebugLog.info("accessibility swipe confirmed edge=$edge zone=${current.zone} gesture=$matchedGesture")
            }
        }

        private fun handleUp(event: MotionEvent) {
            val current = session ?: return
            cancelLongPress(current)
            session = null

            current.pointerController?.let {
                it.moveTo(event.rawX, event.rawY)
                it.finish()
                return
            }

            val claimedGesture = current.claimedGesture
            if (claimedGesture != null) {
                if (!current.actionDispatched) {
                    AccessibilityActionDispatcher.perform(
                        service = service,
                        edge = edge,
                        zone = current.zone,
                        gesture = claimedGesture,
                        startX = current.downX,
                        startY = current.downY,
                        x = event.rawX,
                        y = event.rawY,
                    )
                }
                return
            }

            if (isTap(current, event)) {
                handleTap(current, event)
            } else {
                pendingTap = null
            }
        }

        private fun handleTap(
            current: TouchSession,
            event: MotionEvent,
        ) {
            val pending = pendingTap
            val currentAction = RuntimeGestureConfig.actionFor(edge, current.zone, "double_click")
            if (pending != null && isMatchingDoubleTap(pending, current, currentAction, event)) {
                service.cancelPassThroughTap(pending.passThroughTap)
                pendingTap = null
                AccessibilityActionDispatcher.perform(
                    service = service,
                    edge = edge,
                    zone = current.zone,
                    gesture = "double_click",
                    startX = pending.x,
                    startY = pending.y,
                    x = event.rawX,
                    y = event.rawY,
                )
            } else {
                val doubleTapEnabled = currentAction != GestureConfig.ACTION_NONE
                val passThroughTap =
                    service.schedulePassThroughTap(
                        event.rawX,
                        event.rawY,
                        if (doubleTapEnabled) doubleTapTimeoutMs() else 0L,
                    )
                pendingTap =
                    if (doubleTapEnabled) {
                        PendingTap(
                            x = event.rawX,
                            y = event.rawY,
                            eventTime = event.eventTime,
                            action = currentAction,
                            passThroughTap = passThroughTap,
                        )
                    } else {
                        null
                    }
            }
        }

        private fun isTap(
            current: TouchSession,
            event: MotionEvent,
        ): Boolean {
            val density = service.resources.displayMetrics.density
            val tapSlop = TAP_SLOP_DP * density
            return event.eventTime - current.createdAt <= TAP_MAX_HOLD_MS &&
                abs(event.rawX - current.downX) <= tapSlop &&
                abs(event.rawY - current.downY) <= tapSlop
        }

        private fun isMatchingDoubleTap(
            pending: PendingTap,
            current: TouchSession,
            currentAction: String,
            event: MotionEvent,
        ): Boolean {
            val density = service.resources.displayMetrics.density
            return EdgeGestureDetector.isDoubleTapActionMatch(pending.action, currentAction) &&
                EdgeGestureDetector.isDoubleTapMatch(
                    pendingEdge = edge,
                    currentEdge = edge,
                    deltaTimeMs = current.createdAt - pending.eventTime,
                    timeoutMs = doubleTapTimeoutMs(),
                    dx = event.rawX - pending.x,
                    dy = event.rawY - pending.y,
                    slopPx = DOUBLE_TAP_SLOP_DP * density,
                    sinceLastTriggerMs = Long.MAX_VALUE,
                )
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

        private fun verticalZone(rawY: Float): String {
            val (startPercent, endPercent) = RuntimeGestureConfig.triggerRangeFor(edge)
            return EdgeGestureDetector.verticalZoneForRange(rawY, screenHeight.toFloat(), startPercent, endPercent)
        }

        private data class TouchSession(
            val downX: Float,
            val downY: Float,
            val createdAt: Long,
            val zone: String,
            var lastX: Float = downX,
            var lastY: Float = downY,
            var claimedGesture: String? = null,
            var actionDispatched: Boolean = false,
            var longPressRunnable: Runnable? = null,
            var pointerController: AccessibilityPointerController? = null,
        )

        private data class PendingTap(
            val x: Float,
            val y: Float,
            val eventTime: Long,
            val action: String,
            val passThroughTap: Runnable?,
        )
    }

    companion object {
        @Volatile private var instance: EdgeAccessibilityService? = null

        fun activeInstance(): EdgeAccessibilityService? = instance

        private const val PREFERRED_REFRESH_RATE = 120f
        const val TAP_MAX_HOLD_MS = 260L
        const val MIN_DOUBLE_TAP_TIMEOUT_MS = 120
        const val MAX_DOUBLE_TAP_TIMEOUT_MS = 320
        const val TAP_SLOP_DP = 14f
        const val DOUBLE_TAP_SLOP_DP = 64f
        const val PASS_THROUGH_TAP_DELAY_MS = 8L
        const val PASS_THROUGH_RESTORE_DELAY_MS = 12L
        val ACCESSIBILITY_SUPPORTED_SWIPE_ACTIONS =
            setOf(
                GestureConfig.ACTION_BACK,
                GestureConfig.ACTION_HOME,
                GestureConfig.ACTION_RECENTS,
                GestureConfig.ACTION_NOTIFICATIONS,
                GestureConfig.ACTION_ONE_HAND_TAP,
            )
        val ACCESSIBILITY_SUPPORTED_DOUBLE_ACTIONS =
            setOf(
                GestureConfig.ACTION_BACK,
                GestureConfig.ACTION_HOME,
                GestureConfig.ACTION_RECENTS,
                GestureConfig.ACTION_NOTIFICATIONS,
            )
    }
}
