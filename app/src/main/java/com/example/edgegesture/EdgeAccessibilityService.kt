package com.example.edgegesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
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
import android.view.KeyEvent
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
    private data class OverlaySlot(
        val edge: EdgeGestureDetector.Edge,
        val fixedZone: String? = null,
    )

    private val edgeViews = mutableMapOf<OverlaySlot, View>()
    private val edgeViewParams = mutableMapOf<OverlaySlot, WindowManager.LayoutParams>()
    private val touchControllers = mutableMapOf<OverlaySlot, EdgeTouchController>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false
    private var overlaySignature: OverlaySignature? = null
    private var edgeOverlaysSuspended = false
    private var passThroughGeneration = 0
    private var pendingPassThroughRunnable: Runnable? = null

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
                        AccessibilityActionDispatcher.cancelActiveScroll()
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
        runCatching {
            serviceInfo =
                serviceInfo?.apply {
                    flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                }
        }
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

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event != null && AutomationRecorderOverlay.handleKeyEvent(event)) {
            return true
        }
        return super.onKeyEvent(event)
    }

    override fun onInterrupt() {
        AccessibilityActionDispatcher.cancelActiveScroll()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AutomationRecorderOverlay.onConfigurationChanged(this)
        syncKeyboardVisibility()
        refreshEdgeOverlays()
    }

    override fun onDestroy() {
        AccessibilityActionDispatcher.cancelActiveScroll()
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
        val leftSwipeInMask = swipeInZoneMask(EdgeGestureDetector.Edge.LEFT)
        val rightSwipeInMask = swipeInZoneMask(EdgeGestureDetector.Edge.RIGHT)
        val bottomHeightPx = accessibilityBottomHeightPx(screenHeight)
        val bottomMask = bottomZoneMask()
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
                leftSwipeInMask = leftSwipeInMask,
                rightSwipeInMask = rightSwipeInMask,
                bottomHeightPx = bottomHeightPx,
                bottomZoneMask = bottomMask,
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
                leftSwipeInMask,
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
                rightSwipeInMask,
            )
        }
        if (bottomMask != 0) {
            listOf(
                BOTTOM_MASK_LEFT to "left",
                BOTTOM_MASK_MID to "mid",
                BOTTOM_MASK_RIGHT to "right",
            ).forEach { (bit, zone) ->
                if ((bottomMask and bit) != 0) {
                    val zoneBounds = computeBottomZoneBounds(screenWidth, zone)
                    val sliceWidth = (zoneBounds.last - zoneBounds.first).coerceAtLeast(1)
                    addBottomEdgeOverlay(
                        zone = zone,
                        leftX = zoneBounds.first,
                        topY = (screenHeight - bottomHeightPx).coerceAtLeast(0),
                        width = sliceWidth,
                        height = bottomHeightPx,
                        screenWidth = screenWidth,
                        screenHeight = screenHeight,
                    )
                }
            }
        }
        overlaySignature = nextSignature

        AppLogger.a11y(
            LogLevel.INFO,
            "Overlay",
            "accessibility overlays refreshed width=${edgeWidthPx}px " +
                "left=$leftTop..${leftTop + leftHeight} right=$rightTop..${rightTop + rightHeight} " +
                "bottomMask=$bottomMask bottomH=${bottomHeightPx}px",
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
        swipeInMask: Int,
    ) {
        val controller = EdgeTouchController(this, edge, screenWidth, screenHeight)
        val overlayWidth = width
        val overlayHeight = height
        val view =
            View(this).apply {
                setBackgroundColor(0x00000000)
                isHapticFeedbackEnabled = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val applyExclusion = {
                        val effectiveW = if (this.width > 0) this.width else overlayWidth
                        val effectiveH = if (this.height > 0) this.height else overlayHeight
                        val bounds =
                            computeSystemGestureExclusionBounds(
                                overlayHeightPx = effectiveH,
                                density = resources.displayMetrics.density,
                                swipeInMask = swipeInMask,
                            )
                        systemGestureExclusionRects =
                            if (bounds != null) {
                                listOf(Rect(0, bounds.first, effectiveW, bounds.last))
                            } else {
                                emptyList()
                            }
                    }
                    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyExclusion() }
                    post { applyExclusion() }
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

        val slot = OverlaySlot(edge)
        runCatching {
            windowManager.addView(view, params)
            edgeViews[slot] = view
            edgeViewParams[slot] = params
            touchControllers[slot] = controller
        }.onFailure {
            AppLogger.a11y(LogLevel.ERROR, "Overlay", "accessibility add overlay failed edge=$edge message=${it.message}", it)
        }
    }

    private fun addBottomEdgeOverlay(
        zone: String,
        leftX: Int,
        topY: Int,
        width: Int,
        height: Int,
        screenWidth: Int,
        screenHeight: Int,
    ) {
        val edge = EdgeGestureDetector.Edge.BOTTOM
        val controller = EdgeTouchController(this, edge, screenWidth, screenHeight, fixedZone = zone)
        val view =
            View(this).apply {
                setBackgroundColor(0x00000000)
                isHapticFeedbackEnabled = false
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
                x = leftX
                y = topY
                preferredRefreshRate = PREFERRED_REFRESH_RATE
                VersionCompat.applyCutoutModeAlways(this)
            }

        val slot = OverlaySlot(edge, fixedZone = zone)
        runCatching {
            windowManager.addView(view, params)
            edgeViews[slot] = view
            edgeViewParams[slot] = params
            touchControllers[slot] = controller
        }.onFailure {
            AppLogger.a11y(
                LogLevel.ERROR,
                "Overlay",
                "accessibility add bottom overlay failed zone=$zone message=${it.message}",
                it,
            )
        }
    }

    private fun removeEdgeOverlays() {
        cancelPendingPassThrough()
        passThroughGeneration++
        touchControllers.values.forEach { it.cleanup() }
        edgeViews.values.forEach { view ->
            runCatching { windowManager.removeView(view) }
        }
        edgeViews.clear()
        edgeViewParams.clear()
        touchControllers.clear()
    }

    private fun hasActiveTouchSession(): Boolean {
        return touchControllers.values.any { it.hasActiveSession() }
    }

    private fun setEdgeOverlaysPassThrough(passThrough: Boolean) {
        edgeViews.forEach { (slot, view) ->
            val params = edgeViewParams[slot] ?: return@forEach
            val nextFlags =
                if (passThrough) {
                    params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                } else {
                    params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                }
            if (params.flags != nextFlags) {
                params.flags = nextFlags
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
    }

    private fun cancelPendingPassThrough() {
        val runnable = pendingPassThroughRunnable ?: return
        pendingPassThroughRunnable = null
        mainHandler.removeCallbacks(runnable)
    }

    private fun performPassThroughTapNow(
        x: Float,
        y: Float,
        durationMs: Long = POINTER_TAP_DURATION_MS,
    ) {
        val gen = ++passThroughGeneration
        setEdgeOverlaysPassThrough(true)
        mainHandler.postDelayed({
            if (passThroughGeneration != gen || edgeOverlaysSuspended) return@postDelayed
            AccessibilityActionDispatcher.tap(this, x, y, durationMs = durationMs) {
                mainHandler.postDelayed({
                    if (passThroughGeneration == gen && !edgeOverlaysSuspended) {
                        setEdgeOverlaysPassThrough(false)
                    }
                }, PASS_THROUGH_RESTORE_DELAY_MS)
            }
        }, PASS_THROUGH_TAP_DELAY_MS)
    }

    internal fun dispatchPointerTap(
        x: Float,
        y: Float,
    ) {
        cancelPendingPassThrough()
        performPassThroughTapNow(x, y, durationMs = POINTER_TAP_DURATION_MS)
    }

    private fun schedulePassThroughTap(
        x: Float,
        y: Float,
        delayMs: Long,
    ): Runnable {
        cancelPendingPassThrough()
        lateinit var runnable: Runnable
        runnable =
            Runnable {
                if (pendingPassThroughRunnable === runnable) {
                    pendingPassThroughRunnable = null
                }
                if (hasActiveTouchSession() || edgeOverlaysSuspended || !RuntimeGestureConfig.enabled) {
                    return@Runnable
                }
                DebugLog.info("accessibility pass-through tap x=$x y=$y")
                performPassThroughTapNow(x, y, durationMs = PASS_THROUGH_TAP_DURATION_MS)
            }
        pendingPassThroughRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
        return runnable
    }

    private fun cancelPassThroughTap(runnable: Runnable?) {
        if (runnable != null) {
            mainHandler.removeCallbacks(runnable)
            if (pendingPassThroughRunnable === runnable) {
                pendingPassThroughRunnable = null
            }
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
        val leftSwipeInMask: Int,
        val rightSwipeInMask: Int,
        val bottomHeightPx: Int,
        val bottomZoneMask: Int,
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
                    leftSwipeInMask = 0,
                    rightSwipeInMask = 0,
                    bottomHeightPx = 0,
                    bottomZoneMask = 0,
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

    private fun accessibilityBottomHeightPx(screenHeight: Int): Int {
        val density = resources.displayMetrics.density
        val requestedPx =
            RuntimeGestureConfig.edgeWidthDp
                .coerceAtLeast(GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP) * density
        val hardLimitPx = GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_DP * density
        val percentLimitPx = screenHeight * ACCESSIBILITY_MAX_BOTTOM_HEIGHT_SCREEN_PERCENT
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
        private val fixedZone: String? = null,
    ) {
        private var session: TouchSession? = null
        private var pendingTap: PendingTap? = null
        private val longPressIndicator = EdgeFeedbackOverlay.EdgeLongPressIndicator(useAccessibilityLayer = true)
        private val pieMenuController = PieMenuController(useAccessibilityLayer = true)
        private val subGestureHud = SubGestureHudOverlay(useAccessibilityLayer = true)

        fun hasActiveSession(): Boolean = session != null

        fun cleanup() {
            cancelLongPress(session)
            longPressIndicator.dismissImmediate()
            session?.pointerController?.cancel(immediate = true)
            pieMenuController.cancel(immediate = true)
            subGestureHud.dismiss(confirmed = false, immediate = true)
            session = null
            pendingTap?.passThroughTap?.let { service.cancelPassThroughTap(it) }
            pendingTap = null
        }

        private fun startPieMenu(
            target: TouchSession,
            gesture: String,
            x: Float,
            y: Float,
            tapToSelect: Boolean = false,
        ) {
            val config = RuntimeGestureConfig.pieMenuConfig.sanitized()
            target.pieActive = !tapToSelect
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            pieMenuController.show(
                context = service,
                edge = edge,
                anchorX = x,
                anchorY = y,
                config = config,
                tapToSelect = tapToSelect,
            ) { selectedSlot ->
                AccessibilityActionDispatcher.performAction(
                    service = service,
                    action = selectedSlot.action,
                    edge = edge,
                    gesture = gesture,
                    startX = target.downX,
                    startY = target.downY,
                    x = x,
                    y = y,
                    showFeedbackPulse = false,
                )
            }
        }

        private fun startTapToSelectPieMenu(
            gesture: String,
            startX: Float,
            startY: Float,
            x: Float,
            y: Float,
        ) {
            val config = RuntimeGestureConfig.pieMenuConfig.sanitized()
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            pieMenuController.show(
                context = service,
                edge = edge,
                anchorX = x,
                anchorY = y,
                config = config,
                tapToSelect = true,
            ) { selectedSlot ->
                AccessibilityActionDispatcher.performAction(
                    service = service,
                    action = selectedSlot.action,
                    edge = edge,
                    gesture = gesture,
                    startX = startX,
                    startY = startY,
                    x = x,
                    y = y,
                    showFeedbackPulse = false,
                )
            }
        }

        private fun startSubGesture(
            target: TouchSession,
            x: Float,
            y: Float,
        ) {
            val subConfig = RuntimeGestureConfig.subGestureConfig.resolvedFor(edge, target.zone)
            if (!subConfig.hasAnyAction()) return
            val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
            target.subGestureTracker =
                SubGestureTracker(
                    side = edgeToPieAnchorSide(edge),
                    anchorX = x,
                    anchorY = y,
                    stepDistancePx = subConfig.stepDistanceDp * density,
                    initialSwipeDirection = initialSubGestureDirectionFor(target.claimedGesture),
                )
            target.subGestureConfig = subConfig
            target.subGestureLockedDirection = null
            target.subGestureLockedSinceMs = 0L
            val pieCfg = RuntimeGestureConfig.pieMenuConfig
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            subGestureHud.show(
                context = service,
                edge = edge,
                anchorX = x,
                anchorY = y,
                config = subConfig,
                highlightColor = pieCfg.highlightColor,
                backgroundColor = pieCfg.backgroundColor,
                panelAlpha = pieCfg.panelAlpha,
                useDynamicM3 = pieCfg.useDynamicM3,
            )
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
                    AccessibilityActionDispatcher.cancelActiveScroll()
                    session?.pointerController?.cancel(immediate = true)
                    pieMenuController.cancel(immediate = true)
                    subGestureHud.dismiss(confirmed = false, immediate = true)
                    service.cancelPendingPassThrough()
                    val zone =
                        fixedZone
                            ?: if (edge == EdgeGestureDetector.Edge.BOTTOM) {
                                EdgeGestureDetector.horizontalZone(event.rawX, screenWidth.toFloat())
                            } else {
                                verticalZone(event.rawY)
                            }
                    val density = service.resources.displayMetrics.density
                    val pending = pendingTap
                    val doubleAction = RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_DOUBLE_CLICK)
                    val isPotentialSecondTap =
                        pending != null &&
                            isPotentialSecondTapMatch(
                                pendingAction = pending.action,
                                currentAction = doubleAction,
                                deltaTimeMs = event.eventTime - pending.eventTime,
                                timeoutMs = doubleTapTimeoutMs(),
                                dx = event.rawX - pending.x,
                                dy = event.rawY - pending.y,
                                slopPx = DOUBLE_TAP_SLOP_DP * density,
                            )
                    if (isPotentialSecondTap) {
                        service.cancelPassThroughTap(pending?.passThroughTap)
                        pendingTap = pending?.copy(passThroughTap = null)
                    } else {
                        pending?.passThroughTap?.let { service.cancelPassThroughTap(it) }
                        pendingTap = null
                    }
                    val newSession =
                        TouchSession(
                            downX = event.rawX,
                            downY = event.rawY,
                            createdAt = event.eventTime,
                            zone = zone,
                        )
                    session = newSession
                    if (RuntimeGestureConfig.actionFor(edge, zone, GestureConfig.GESTURE_LONG_PRESS) !=
                        GestureConfig.ACTION_NONE
                    ) {
                        val delayMs = computeLongPressDelayMs(longPressTimeoutMs(), isPotentialSecondTap)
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
                                } else if (action == GestureConfig.ACTION_PIE_MENU) {
                                    newSession.actionDispatched = true
                                    startPieMenu(
                                        target = newSession,
                                        gesture = GestureConfig.GESTURE_LONG_PRESS,
                                        x = newSession.lastX,
                                        y = newSession.lastY,
                                    )
                                } else if (action == GestureConfig.ACTION_SUB_GESTURE) {
                                    newSession.actionDispatched = true
                                    startSubGesture(
                                        target = newSession,
                                        x = newSession.lastX,
                                        y = newSession.lastY,
                                    )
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
                    } else if (session?.pieActive == true || session?.subGestureTracker != null) {
                        pieMenuController.cancel(immediate = false)
                        subGestureHud.dismiss(confirmed = false, immediate = false)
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
                    DebugLog.info(
                        "accessibility touch cancelled edge=$edge zone=${session?.zone} claimed=${session?.claimedGesture}",
                    )
                    cancelLongPress(session)
                    session?.pointerController?.cancel()
                    pieMenuController.cancel(immediate = false)
                    subGestureHud.dismiss(confirmed = false, immediate = false)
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
            if (current.pieActive) {
                pieMenuController.updateTouch(service, event.rawX, event.rawY)
                return
            }
            val subTracker = current.subGestureTracker
            val subConfig = current.subGestureConfig
            if (subTracker != null && subConfig != null) {
                val previous = subTracker.selectedDirection
                val next = subTracker.onMove(event.rawX, event.rawY)
                if (subTracker.hasDirectionChanged(previous, next)) {
                    current.subGestureLockedDirection = next
                    current.subGestureLockedSinceMs = event.eventTime
                    if (next != null && subConfig.actionFor(next) != GestureConfig.ACTION_NONE) {
                        HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    }
                }
                subGestureHud.update(next, event.rawX, event.rawY)
                val heldEnough =
                    next != null &&
                        current.subGestureLockedDirection == next &&
                        event.eventTime - current.subGestureLockedSinceMs >= SubGestureTracker.ESCALATION_HOLD_MS
                if (heldEnough) {
                    val action = subConfig.actionFor(next!!)
                    if (action == GestureConfig.ACTION_PIE_MENU) {
                        current.subGestureTracker = null
                        current.subGestureConfig = null
                        subGestureHud.dismiss(confirmed = true, immediate = false)
                        startPieMenu(
                            target = current,
                            gesture = current.claimedGesture ?: GestureConfig.GESTURE_SWIPE_IN,
                            x = event.rawX,
                            y = event.rawY,
                            tapToSelect = false,
                        )
                    } else if (action == GestureConfig.ACTION_ONE_HAND_TAP) {
                        current.subGestureTracker = null
                        current.subGestureConfig = null
                        subGestureHud.dismiss(confirmed = true, immediate = false)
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
                    }
                }
                return
            }
            current.pointerController?.let {
                it.moveTo(event.rawX, event.rawY)
                return
            }
            if (current.claimedGesture != null || current.nativeBackFallbackArmed) return

            val density = service.resources.displayMetrics.density
            val dx = event.rawX - current.downX
            val dy = event.rawY - current.downY
            if (!isWithinAccessibilitySlop(dx, dy, LONG_PRESS_SLOP_DP * density)) {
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
                }
            if (matchedGesture == null) {
                if (!swipeInEnabled && isNativeBackFallbackMove(edge, dx, dy, density)) {
                    cancelLongPress(current)
                    current.nativeBackFallbackArmed = true
                    pendingTap?.let { service.cancelPassThroughTap(it.passThroughTap) }
                    pendingTap = null
                }
                return
            }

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
            } else if (action == GestureConfig.ACTION_PIE_MENU) {
                current.actionDispatched = true
                startPieMenu(
                    target = current,
                    gesture = matchedGesture,
                    x = event.rawX,
                    y = event.rawY,
                )
                DebugLog.info("accessibility pie menu started edge=$edge zone=${current.zone} gesture=$matchedGesture")
            } else if (action == GestureConfig.ACTION_SUB_GESTURE) {
                current.actionDispatched = true
                startSubGesture(
                    target = current,
                    x = event.rawX,
                    y = event.rawY,
                )
                DebugLog.info("accessibility sub-gesture started edge=$edge zone=${current.zone} gesture=$matchedGesture")
            } else {
                DebugLog.info("accessibility swipe confirmed edge=$edge zone=${current.zone} gesture=$matchedGesture")
            }
        }

        private fun handleUp(event: MotionEvent) {
            val current = session ?: return
            cancelLongPress(current)
            session = null

            if (current.pieActive) {
                pieMenuController.finish(service, event.rawX, event.rawY)
                return
            }

            val subTracker = current.subGestureTracker
            val subConfig = current.subGestureConfig
            if (subTracker != null && subConfig != null) {
                val finalDirection = subTracker.onMove(event.rawX, event.rawY)
                val action = finalDirection?.let { subConfig.actionFor(it) } ?: GestureConfig.ACTION_NONE
                val confirmed = action != GestureConfig.ACTION_NONE
                subGestureHud.dismiss(confirmed = confirmed, immediate = false)
                if (action == GestureConfig.ACTION_PIE_MENU) {
                    startTapToSelectPieMenu(
                        gesture = current.claimedGesture ?: GestureConfig.GESTURE_SWIPE_IN,
                        startX = current.downX,
                        startY = current.downY,
                        x = event.rawX,
                        y = event.rawY,
                    )
                } else if (confirmed && action != GestureConfig.ACTION_ONE_HAND_TAP) {
                    AccessibilityActionDispatcher.performAction(
                        service = service,
                        action = action,
                        edge = edge,
                        gesture = current.claimedGesture ?: GestureConfig.GESTURE_SWIPE_IN,
                        startX = current.downX,
                        startY = current.downY,
                        x = event.rawX,
                        y = event.rawY,
                        showFeedbackPulse = false,
                    )
                } else {
                    HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
                }
                return
            }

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

            val dx = event.rawX - current.downX
            val dy = event.rawY - current.downY
            val density = service.resources.displayMetrics.density
            val swipeInEnabled =
                RuntimeGestureConfig.actionFor(edge, current.zone, GestureConfig.GESTURE_SWIPE_IN) !=
                    GestureConfig.ACTION_NONE
            if (!swipeInEnabled &&
                (current.nativeBackFallbackArmed || isNativeBackFallbackMove(edge, dx, dy, density))
            ) {
                pendingTap = null
                if (isNativeBackFallbackCommit(edge, dx, dy, density)) {
                    AccessibilityActionDispatcher.performNativeBackFallback(service)
                    AppLogger.a11y(
                        LogLevel.INFO,
                        "Action",
                        "accessibility native back fallback edge=$edge zone=${current.zone}",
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
                if (currentAction == GestureConfig.ACTION_PIE_MENU) {
                    startTapToSelectPieMenu(
                        gesture = GestureConfig.GESTURE_DOUBLE_CLICK,
                        startX = pending.x,
                        startY = pending.y,
                        x = event.rawX,
                        y = event.rawY,
                    )
                } else {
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
                }
            } else {
                val doubleTapEnabled = currentAction != GestureConfig.ACTION_NONE
                val passThroughTap =
                    service.schedulePassThroughTap(
                        event.rawX,
                        event.rawY,
                        computePassThroughDelayMs(doubleTapEnabled, doubleTapTimeoutMs()),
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
                isWithinAccessibilitySlop(event.rawX - current.downX, event.rawY - current.downY, tapSlop)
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
            var nativeBackFallbackArmed: Boolean = false,
            var longPressRunnable: Runnable? = null,
            var pointerController: AccessibilityPointerController? = null,
            var pieActive: Boolean = false,
            var subGestureTracker: SubGestureTracker? = null,
            var subGestureConfig: SubGestureConfig? = null,
            var subGestureLockedDirection: SubGestureDirection? = null,
            var subGestureLockedSinceMs: Long = 0L,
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
        const val TAP_MAX_HOLD_MS = 300L
        const val MIN_DOUBLE_TAP_TIMEOUT_MS = 120
        const val MAX_DOUBLE_TAP_TIMEOUT_MS = 450
        const val TAP_SLOP_DP = 20f
        const val LONG_PRESS_SLOP_DP = 22f
        const val DOUBLE_TAP_SLOP_DP = 80f
        const val PASS_THROUGH_TAP_DELAY_MS = 8L
        const val PASS_THROUGH_RESTORE_DELAY_MS = 12L
        const val PASS_THROUGH_RACE_GRACE_MS = 28L
        const val PASS_THROUGH_TAP_DURATION_MS = 25L
        const val POINTER_TAP_DURATION_MS = 45L
        const val LONG_PRESS_SECOND_TAP_MARGIN_MS = 40L
        const val MAX_SYSTEM_GESTURE_EXCLUSION_DP = 200f
        const val ACCESSIBILITY_MAX_BOTTOM_HEIGHT_SCREEN_PERCENT = 0.06f
        const val NATIVE_BACK_FALLBACK_SLOP_DP = 20f
        const val NATIVE_BACK_FALLBACK_COMMIT_DP = 28f
        const val NATIVE_BACK_FALLBACK_RATIO = 1.2f

        internal fun isWithinAccessibilitySlop(
            dx: Float,
            dy: Float,
            slopPx: Float,
        ): Boolean {
            return slopPx >= 0f && dx * dx + dy * dy <= slopPx * slopPx
        }

        internal fun computePassThroughDelayMs(
            doubleTapEnabled: Boolean,
            doubleTapTimeoutMs: Long,
        ): Long {
            return if (doubleTapEnabled) {
                doubleTapTimeoutMs.coerceAtLeast(0L) + PASS_THROUGH_RACE_GRACE_MS
            } else {
                0L
            }
        }

        internal fun computeLongPressDelayMs(
            baseDelayMs: Long,
            isPotentialSecondTap: Boolean,
        ): Long {
            return if (isPotentialSecondTap) {
                maxOf(baseDelayMs, TAP_MAX_HOLD_MS + LONG_PRESS_SECOND_TAP_MARGIN_MS)
            } else {
                baseDelayMs
            }
        }

        internal fun isPotentialSecondTapMatch(
            pendingAction: String,
            currentAction: String,
            deltaTimeMs: Long,
            timeoutMs: Long,
            dx: Float,
            dy: Float,
            slopPx: Float,
        ): Boolean {
            return EdgeGestureDetector.isDoubleTapActionMatch(pendingAction, currentAction) &&
                deltaTimeMs in 0L..timeoutMs &&
                isWithinAccessibilitySlop(dx, dy, slopPx)
        }

        const val ZONE_MASK_TOP = 1
        const val ZONE_MASK_MID = 2
        const val ZONE_MASK_BOTTOM = 4
        const val ZONE_MASK_ALL = ZONE_MASK_TOP or ZONE_MASK_MID or ZONE_MASK_BOTTOM
        const val BOTTOM_MASK_LEFT = 1
        const val BOTTOM_MASK_MID = 2
        const val BOTTOM_MASK_RIGHT = 4

        internal fun bottomZoneMask(): Int {
            if (!RuntimeGestureConfig.bottomEdgeEnabled) return 0
            var mask = 0
            if (RuntimeGestureConfig.hasAnyActionForZone(EdgeGestureDetector.Edge.BOTTOM, "left")) {
                mask = mask or BOTTOM_MASK_LEFT
            }
            if (RuntimeGestureConfig.hasAnyActionForZone(EdgeGestureDetector.Edge.BOTTOM, "mid")) {
                mask = mask or BOTTOM_MASK_MID
            }
            if (RuntimeGestureConfig.hasAnyActionForZone(EdgeGestureDetector.Edge.BOTTOM, "right")) {
                mask = mask or BOTTOM_MASK_RIGHT
            }
            return mask
        }

        internal fun computeBottomZoneBounds(
            screenWidth: Int,
            zone: String,
        ): IntRange {
            val safeWidth = screenWidth.coerceAtLeast(3)
            val first = safeWidth / 3
            val second = (safeWidth * 2) / 3
            return when (zone) {
                "left" -> 0..first
                "mid" -> first..second
                else -> second..safeWidth
            }
        }

        internal fun swipeInZoneMask(edge: EdgeGestureDetector.Edge): Int {
            if (!RuntimeGestureConfig.zoneActionsEnabled) {
                return if (RuntimeGestureConfig.actionFor(edge, GestureConfig.GESTURE_SWIPE_IN) != GestureConfig.ACTION_NONE) {
                    ZONE_MASK_ALL
                } else {
                    0
                }
            }
            var mask = 0
            if (RuntimeGestureConfig.actionFor(edge, "top", GestureConfig.GESTURE_SWIPE_IN) != GestureConfig.ACTION_NONE) {
                mask = mask or ZONE_MASK_TOP
            }
            if (RuntimeGestureConfig.actionFor(edge, "mid", GestureConfig.GESTURE_SWIPE_IN) != GestureConfig.ACTION_NONE) {
                mask = mask or ZONE_MASK_MID
            }
            if (RuntimeGestureConfig.actionFor(edge, "bottom", GestureConfig.GESTURE_SWIPE_IN) != GestureConfig.ACTION_NONE) {
                mask = mask or ZONE_MASK_BOTTOM
            }
            return mask
        }

        internal fun computeSystemGestureExclusionBounds(
            overlayHeightPx: Int,
            density: Float,
            swipeInMask: Int,
        ): IntRange? {
            if (overlayHeightPx <= 0 || swipeInMask == 0) return null
            val maxPx = (MAX_SYSTEM_GESTURE_EXCLUSION_DP * density.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
            val third = overlayHeightPx / 3
            val rawStart =
                when {
                    (swipeInMask and ZONE_MASK_TOP) != 0 -> 0
                    (swipeInMask and ZONE_MASK_MID) != 0 -> third
                    else -> third * 2
                }
            val rawEnd =
                when {
                    (swipeInMask and ZONE_MASK_BOTTOM) != 0 -> overlayHeightPx
                    (swipeInMask and ZONE_MASK_MID) != 0 -> third * 2
                    else -> third
                }
            val height = (rawEnd - rawStart).coerceAtLeast(1)
            return if (height <= maxPx) {
                rawStart..rawEnd
            } else {
                val center = (rawStart + rawEnd) / 2
                val half = maxPx / 2
                val start = (center - half).coerceIn(0, (overlayHeightPx - maxPx).coerceAtLeast(0))
                start..(start + maxPx).coerceAtMost(overlayHeightPx)
            }
        }

        internal fun isNativeBackFallbackMove(
            edge: EdgeGestureDetector.Edge,
            dx: Float,
            dy: Float,
            density: Float,
        ): Boolean {
            val inward =
                when (edge) {
                    EdgeGestureDetector.Edge.LEFT -> dx > 0f
                    EdgeGestureDetector.Edge.RIGHT -> dx < 0f
                    else -> false
                }
            if (!inward) return false
            val slopPx = NATIVE_BACK_FALLBACK_SLOP_DP * density.coerceAtLeast(1f)
            return abs(dx) >= slopPx && abs(dx) > abs(dy) * NATIVE_BACK_FALLBACK_RATIO
        }

        internal fun isNativeBackFallbackCommit(
            edge: EdgeGestureDetector.Edge,
            dx: Float,
            dy: Float,
            density: Float,
        ): Boolean {
            val inward =
                when (edge) {
                    EdgeGestureDetector.Edge.LEFT -> dx > 0f
                    EdgeGestureDetector.Edge.RIGHT -> dx < 0f
                    else -> false
                }
            if (!inward) return false
            val commitPx = NATIVE_BACK_FALLBACK_COMMIT_DP * density.coerceAtLeast(1f)
            return abs(dx) >= commitPx && abs(dx) > abs(dy) * NATIVE_BACK_FALLBACK_RATIO
        }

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
