package com.example.edgegesture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import com.example.edgegesture.automation.AutomationEngine
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.logging.AppLogger
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class MainHook : IXposedHookLoadPackage {
    companion object {
        private const val TAG = "EdgeGesture"
        private const val MAX_HELD_TOUCH_EVENTS = 32
        private val PROVIDER_RETRY_DELAYS_MS = longArrayOf(2_000L, 3_000L, 5_000L, 8_000L, 10_000L, 15_000L, 20_000L)
    }

    private val configHandler by lazy {
        Handler(HandlerThread("EdgeGestureConfig").apply { start() }.looper)
    }
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    @Volatile private var configGeneration = 0

    @Volatile private var installedFilter: Any? = null

    @Volatile private var externalFilter: Any? = null

    @Volatile private var settingOwnFilter = false

    @Volatile private var automation: AutomationEngine? = null
    private var configReceiverRegistered = false

    @Volatile private var inputFilterRegistered = false

    @Volatile private var registeringInputFilter = false

    @Volatile private var imsInstance: Any? = null

    @Volatile private var imsClassLoader: ClassLoader? = null

    @Volatile private var systemContext: Context? = null
    private val forwardLock = Any()
    private val inputLock = Any()
    private val heldTouchEvents = ArrayDeque<MotionEvent>()

    private data class DeferredTap(
        val id: Long,
        val events: List<MotionEvent>,
        val policyFlags: Int,
        val forwarder: BottomSwipeRecentsBridge.EventForwarder,
        val flushRunnable: Runnable,
    )

    private var deferredTap: DeferredTap? = null
    private val physicalTouchActive = AtomicBoolean(false)
    private val longPressIndicator = EdgeFeedbackOverlay.EdgeLongPressIndicator(useAccessibilityLayer = false)
    private val pieMenuController by lazy { PieMenuController(useAccessibilityLayer = false) }
    private val subGestureHud by lazy { SubGestureHudOverlay(useAccessibilityLayer = false) }

    private data class SubGestureSession(
        val edge: EdgeGestureDetector.Edge,
        val zone: String,
        val gesture: String,
        val startX: Float,
        val startY: Float,
        val tracker: SubGestureTracker,
        val config: SubGestureConfig,
        var lockedDirection: SubGestureDirection? = null,
        var lockedSinceMs: Long = 0L,
    )

    @Volatile private var activeSubGesture: SubGestureSession? = null

    @Volatile private var pendingLongPressRunnable: Runnable? = null

    private data class PendingBridgeStart(
        val context: Context,
        val action: String,
        val edge: EdgeGestureDetector.Edge,
        val zone: String,
        val gesture: String,
        val startX: Float,
        val startY: Float,
        val x: Float,
        val y: Float,
    )

    private val pendingBridgeStart = AtomicReference<PendingBridgeStart?>(null)
    private val activeForwarderRef = AtomicReference<BottomSwipeRecentsBridge.EventForwarder?>(null)

    private fun cancelScheduledLongPress() {
        longPressIndicator.cancel()
        val pending = pendingLongPressRunnable ?: return
        pendingLongPressRunnable = null
        mainHandler.removeCallbacks(pending)
    }

    private fun cancelActiveSubGesture(immediate: Boolean = false) {
        val hadSession = activeSubGesture != null
        activeSubGesture = null
        if (hadSession || subGestureHud.isActive()) {
            subGestureHud.dismiss(confirmed = false, immediate = immediate)
        }
    }

    private fun startPieMenu(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
        tapToSelect: Boolean = (gesture == GestureConfig.GESTURE_DOUBLE_CLICK),
    ) {
        val config = RuntimeGestureConfig.pieMenuConfig.sanitized()
        HapticEngine.perform(context, HapticEngine.HapticCue.GESTURE_START)
        pieMenuController.show(
            context = context,
            edge = edge,
            anchorX = x,
            anchorY = y,
            config = config,
            tapToSelect = tapToSelect,
        ) { selectedSlot ->
            mainHandler.post {
                GestureActionDispatcher.performAction(
                    context = context,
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
        if (!tapToSelect && !physicalTouchActive.get()) {
            pieMenuController.cancel(immediate = true)
        }
    }

    private fun startSubGesture(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        zone: String,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
    ) {
        val subConfig = RuntimeGestureConfig.subGestureConfig.resolvedFor(edge, zone)
        if (!subConfig.hasAnyAction()) return
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val tracker =
            SubGestureTracker(
                side = edgeToPieAnchorSide(edge),
                anchorX = x,
                anchorY = y,
                stepDistancePx = subConfig.stepDistanceDp * density,
                initialSwipeDirection = initialSubGestureDirectionFor(gesture),
            )
        activeSubGesture =
            SubGestureSession(
                edge = edge,
                zone = zone,
                gesture = gesture,
                startX = startX,
                startY = startY,
                tracker = tracker,
                config = subConfig,
            )
        val pieCfg = RuntimeGestureConfig.pieMenuConfig
        HapticEngine.perform(context, HapticEngine.HapticCue.GESTURE_START)
        subGestureHud.show(
            context = context,
            edge = edge,
            anchorX = x,
            anchorY = y,
            config = subConfig,
            highlightColor = pieCfg.highlightColor,
            backgroundColor = pieCfg.backgroundColor,
            panelAlpha = pieCfg.panelAlpha,
            useDynamicM3 = pieCfg.useDynamicM3,
        )
        if (!physicalTouchActive.get()) {
            cancelActiveSubGesture(immediate = true)
        }
    }

    private fun handleSubGestureMotion(
        context: Context,
        event: MotionEvent,
    ) {
        val session = activeSubGesture ?: return
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val previous = session.tracker.selectedDirection
                val next = session.tracker.onMove(event.rawX, event.rawY)
                if (session.tracker.hasDirectionChanged(previous, next)) {
                    session.lockedDirection = next
                    session.lockedSinceMs = event.eventTime
                    if (next != null && session.config.actionFor(next) != GestureConfig.ACTION_NONE) {
                        HapticEngine.perform(context, HapticEngine.HapticCue.THRESHOLD_TICK)
                    }
                }
                subGestureHud.update(next, event.rawX, event.rawY)
                val heldEnough =
                    next != null &&
                        session.lockedDirection == next &&
                        event.eventTime - session.lockedSinceMs >= SubGestureTracker.ESCALATION_HOLD_MS
                if (heldEnough) {
                    val action = session.config.actionFor(next!!)
                    if (action == GestureConfig.ACTION_PIE_MENU) {
                        activeSubGesture = null
                        subGestureHud.dismiss(confirmed = true, immediate = false)
                        startPieMenu(
                            context = context,
                            edge = session.edge,
                            gesture = session.gesture,
                            startX = session.startX,
                            startY = session.startY,
                            x = event.rawX,
                            y = event.rawY,
                            tapToSelect = false,
                        )
                    } else if (action == GestureConfig.ACTION_ONE_HAND_TAP) {
                        activeSubGesture = null
                        subGestureHud.dismiss(confirmed = true, immediate = false)
                        HapticEngine.perform(context, HapticEngine.HapticCue.GESTURE_START)
                        OneHandPointer.start(context, event.rawX, event.rawY, event.rawX, event.rawY)
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                val finalDirection = session.tracker.onMove(event.rawX, event.rawY)
                activeSubGesture = null
                val action = finalDirection?.let { session.config.actionFor(it) } ?: GestureConfig.ACTION_NONE
                val confirmed = action != GestureConfig.ACTION_NONE
                subGestureHud.dismiss(confirmed = confirmed, immediate = false)
                if (action == GestureConfig.ACTION_PIE_MENU) {
                    startPieMenu(
                        context = context,
                        edge = session.edge,
                        gesture = session.gesture,
                        startX = session.startX,
                        startY = session.startY,
                        x = event.rawX,
                        y = event.rawY,
                        tapToSelect = true,
                    )
                } else if (confirmed && action != GestureConfig.ACTION_ONE_HAND_TAP) {
                    mainHandler.post {
                        GestureActionDispatcher.performAction(
                            context = context,
                            action = action,
                            edge = session.edge,
                            gesture = session.gesture,
                            startX = session.startX,
                            startY = session.startY,
                            x = event.rawX,
                            y = event.rawY,
                            showFeedbackPulse = false,
                        )
                    }
                } else {
                    HapticEngine.perform(context, HapticEngine.HapticCue.CANCEL)
                }
            }

            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_POINTER_DOWN,
            -> {
                cancelActiveSubGesture(immediate = false)
            }
        }
    }

    private val detector: EdgeGestureDetector =
        EdgeGestureDetector(
            object : EdgeGestureDetector.Callbacks {
                override fun onGesture(
                    context: Context,
                    edge: EdgeGestureDetector.Edge,
                    zone: String,
                    gesture: String,
                    startX: Float,
                    startY: Float,
                    x: Float,
                    y: Float,
                ) {
                    val action = RuntimeGestureConfig.actionFor(edge, zone, gesture)
                    if (BottomSwipeRecentsBridge.canStart(context, action, gesture)) {
                        pendingBridgeStart.set(
                            PendingBridgeStart(
                                context = context,
                                action = action,
                                edge = edge,
                                zone = zone,
                                gesture = gesture,
                                startX = startX,
                                startY = startY,
                                x = x,
                                y = y,
                            ),
                        )
                        return
                    }
                    if (action == GestureConfig.ACTION_PIE_MENU) {
                        startPieMenu(
                            context = context,
                            edge = edge,
                            gesture = gesture,
                            startX = startX,
                            startY = startY,
                            x = x,
                            y = y,
                        )
                    } else if (action == GestureConfig.ACTION_SUB_GESTURE) {
                        startSubGesture(
                            context = context,
                            edge = edge,
                            zone = zone,
                            gesture = gesture,
                            startX = startX,
                            startY = startY,
                            x = x,
                            y = y,
                        )
                    } else if (action == GestureConfig.ACTION_ONE_HAND_TAP) {
                        GestureActionDispatcher.perform(
                            context = context,
                            edge = edge,
                            zone = zone,
                            gesture = gesture,
                            startX = startX,
                            startY = startY,
                            x = x,
                            y = y,
                        )
                    } else {
                        mainHandler.post {
                            GestureActionDispatcher.perform(
                                context = context,
                                edge = edge,
                                zone = zone,
                                gesture = gesture,
                                startX = startX,
                                startY = startY,
                                x = x,
                                y = y,
                            )
                        }
                    }
                }

                override fun onScheduleLongPress(
                    edge: EdgeGestureDetector.Edge,
                    x: Float,
                    y: Float,
                    delayMs: Long,
                    sessionId: Long,
                ) {
                    cancelScheduledLongPress()
                    systemContext?.let { ctx ->
                        longPressIndicator.startCharging(ctx, edge, x, y, delayMs)
                    }
                    val runnable =
                        Runnable {
                            pendingLongPressRunnable = null
                            val ctx = systemContext ?: return@Runnable
                            val triggered =
                                synchronized(inputLock) {
                                    detector.triggerLongPress(ctx, sessionId)
                                } ?: return@Runnable
                            recycleHeldTouchEvents()
                            discardDeferredTap()
                            val action =
                                RuntimeGestureConfig.actionFor(
                                    triggered.edge,
                                    triggered.zone,
                                    triggered.gesture,
                                )
                            if (action == GestureConfig.ACTION_SCREENSHOT || action == GestureConfig.ACTION_LOCK_SCREEN) {
                                longPressIndicator.dismissImmediate()
                            } else {
                                longPressIndicator.complete()
                            }
                            if (action == GestureConfig.ACTION_PIE_MENU) {
                                startPieMenu(
                                    context = ctx,
                                    edge = triggered.edge,
                                    gesture = triggered.gesture,
                                    startX = triggered.startX,
                                    startY = triggered.startY,
                                    x = triggered.x,
                                    y = triggered.y,
                                )
                            } else if (action == GestureConfig.ACTION_SUB_GESTURE) {
                                startSubGesture(
                                    context = ctx,
                                    edge = triggered.edge,
                                    zone = triggered.zone,
                                    gesture = triggered.gesture,
                                    startX = triggered.startX,
                                    startY = triggered.startY,
                                    x = triggered.x,
                                    y = triggered.y,
                                )
                            } else {
                                GestureActionDispatcher.perform(
                                    context = ctx,
                                    edge = triggered.edge,
                                    zone = triggered.zone,
                                    gesture = triggered.gesture,
                                    startX = triggered.startX,
                                    startY = triggered.startY,
                                    x = triggered.x,
                                    y = triggered.y,
                                )
                                if (action == GestureConfig.ACTION_ONE_HAND_TAP && !physicalTouchActive.get()) {
                                    OneHandPointer.cancel()
                                }
                            }
                        }
                    pendingLongPressRunnable = runnable
                    mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
                }

                override fun onCancelLongPress() {
                    cancelScheduledLongPress()
                }
            },
            isLiveSwipeAction = { ctx, edge, zone, gesture ->
                val action = RuntimeGestureConfig.actionFor(edge, zone, gesture)
                BottomSwipeRecentsBridge.canStart(ctx, action, gesture)
            },
        )

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.example.edgegesture") {
            hookModuleHealth(lpparam.classLoader)
            XposedBridge.log("$TAG: app process loaded")
            return
        }

        if (lpparam.packageName == "android") {
            AppLogger.initHook()
            AppLogger.i("Hook", "loaded in system_server")
            GestureActionDispatcher.initSystemClassLoader(lpparam.classLoader)
            hookInputManager(lpparam.classLoader)
            hookSystemImeVisibility(lpparam.classLoader)
        }
    }

    private fun hookSystemImeVisibility(classLoader: ClassLoader) {
        val hook =
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val method = param.method as? Method ?: return
                    val args = param.args ?: return
                    val (displayId, vis) = SceneGuard.extractImeVisFromArgs(method.parameterTypes, args) ?: return
                    if (displayId == 0) {
                        SceneGuard.updateSystemImeWindowStatus(vis)
                    }
                }
            }
        val sbmsHooked =
            runCatching {
                val sbms = XposedHelpers.findClass("com.android.server.statusbar.StatusBarManagerService", classLoader)
                XposedBridge.hookAllMethods(sbms, "setImeWindowStatus", hook).size
            }.getOrDefault(0)
        if (sbmsHooked > 0) {
            AppLogger.i("Hook", "hooked StatusBarManagerService.setImeWindowStatus ($sbmsHooked)")
            return
        }
        val immsHooked =
            runCatching {
                val imms = XposedHelpers.findClass("com.android.server.inputmethod.InputMethodManagerService", classLoader)
                XposedBridge.hookAllMethods(imms, "setImeWindowStatus", hook).size
            }.getOrDefault(0)
        AppLogger.i("Hook", "hooked InputMethodManagerService.setImeWindowStatus ($immsHooked)")
    }

    private fun hookModuleHealth(classLoader: ClassLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                "com.example.edgegesture.HookHealth",
                classLoader,
                "isModuleLoaded",
                object : XC_MethodReplacement() {
                    override fun replaceHookedMethod(param: MethodHookParam): Any {
                        return true
                    }
                },
            )
            XposedBridge.log("$TAG: hooked module health")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: module health hook failed: ${t.message}")
        }
    }

    private fun hookInputManager(classLoader: ClassLoader) {
        try {
            val ims =
                XposedHelpers.findClass(
                    "com.android.server.input.InputManagerService",
                    classLoader,
                )

            hookSetInputFilter(ims, classLoader)
            hookInputManagerStart(ims, classLoader)
        } catch (t: Throwable) {
            AppLogger.e("Hook", "hookInputManager failed: ${t.message}", t)
        }
    }

    private fun hookSetInputFilter(
        ims: Class<*>,
        classLoader: ClassLoader,
    ) {
        try {
            XposedHelpers.findAndHookMethod(
                ims,
                "setInputFilter",
                "android.view.IInputFilter",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (settingOwnFilter) return
                        val incoming = param.args[0]
                        if (incoming === installedFilter) return
                        externalFilter = incoming
                        if (RuntimeGestureConfig.enabled || automation?.needsInputFilter() == true) {
                            val wrapper = createFilterProxy(classLoader, incoming)
                            installedFilter = wrapper
                            inputFilterRegistered = true
                            param.args[0] = wrapper
                            AppLogger.i("Hook", "wrapped external input filter (hasDelegate=${incoming != null})")
                            systemContext?.let { ctx ->
                                markRuntimeStatus(ctx, "setInputFilter wrapped")
                            }
                        }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (
                            param.args[0] == null &&
                            (RuntimeGestureConfig.enabled || automation?.needsInputFilter() == true) &&
                            !inputFilterRegistered &&
                            !registeringInputFilter &&
                            !settingOwnFilter
                        ) {
                            registerInputFilter(param.thisObject, classLoader)
                        }
                    }
                },
            )

            AppLogger.i("Hook", "hooked setInputFilter")
        } catch (t: Throwable) {
            AppLogger.e("Hook", "setInputFilter hook failed: ${t.message}", t)
        }
    }

    private fun hookInputManagerStart(
        ims: Class<*>,
        classLoader: ClassLoader,
    ) {
        try {
            XposedHelpers.findAndHookMethod(
                ims,
                "start",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        imsInstance = param.thisObject
                        imsClassLoader = classLoader

                        val context = XposedHelpers.getObjectField(param.thisObject, "mContext") as Context
                        systemContext = context
                        AppLogger.attachHookContext(context, configHandler)
                        automation =
                            AutomationEngine(context) {
                                registerInputFilter(param.thisObject, classLoader)
                                inputFilterRegistered
                            }

                        configHandler.post {
                            DebugLog.markStatus(context, GestureConfig.KEY_STATUS_LOADED_AT, "system_server loaded")
                        }
                        registerConfigReceiver(context)
                        reloadSavedConfigAndApply(context, "system_server start")
                    }
                },
            )

            AppLogger.i("Hook", "hooked InputManagerService.start")
        } catch (t: Throwable) {
            AppLogger.e("Hook", "start hook failed: ${t.message}", t)
        }
    }

    private fun registerInputFilter(
        imsInstance: Any,
        classLoader: ClassLoader,
    ) {
        try {
            // Use the same lock as IMS so a competing service cannot be replaced between check/install.
            val lock = XposedHelpers.getObjectField(imsInstance, "mInputFilterLock")
            synchronized(lock) { installInputFilter(imsInstance, classLoader) }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: input filter lock unavailable: ${t.message}")
        }
    }

    private fun createFilterProxy(
        classLoader: ClassLoader,
        delegate: Any?,
    ): Any {
        val filterClass = XposedHelpers.findClass("android.view.IInputFilter", classLoader)
        val hostClass = XposedHelpers.findClass("android.view.IInputFilterHost", classLoader)
        val sendInputEvent =
            hostClass.getMethod(
                "sendInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType,
            )
        val filterInstallMethod = filterClass.getMethod("install", hostClass)
        val filterUninstallMethod = filterClass.getMethod("uninstall")
        val filterInputEventMethod =
            filterClass.getMethod(
                "filterInputEvent",
                InputEvent::class.java,
                Int::class.javaPrimitiveType,
            )

        val hostRef = AtomicReference<Any?>(null)
        return Proxy.newProxyInstance(
            classLoader,
            arrayOf(filterClass),
        ) { proxy, method, args ->
            when (method.name) {
                "install" -> {
                    val host = args?.getOrNull(0)
                    hostRef.set(host)
                    if (delegate != null && host != null) {
                        runCatching { filterInstallMethod.invoke(delegate, host) }
                            .onFailure { XposedBridge.log("$TAG: delegate install failed: ${it.message}") }
                    }
                    null
                }

                "uninstall" -> {
                    hostRef.set(null)
                    if (delegate != null) {
                        runCatching { filterUninstallMethod.invoke(delegate) }
                            .onFailure { XposedBridge.log("$TAG: delegate uninstall failed: ${it.message}") }
                    }
                    if (installedFilter === proxy) {
                        BottomSwipeRecentsBridge.abort(activeForwarderRef.getAndSet(null))
                        installedFilter = null
                        inputFilterRegistered = false
                        automation?.onInputUnavailable()
                        resetInputState()
                        AppLogger.w("Hook", "input filter uninstalled")
                        systemContext?.let { ctx ->
                            configHandler.post {
                                DebugLog.clearStatus(ctx, GestureConfig.KEY_STATUS_STARTED_AT, "input filter uninstalled")
                            }
                        }
                    }
                    null
                }

                "filterInputEvent" -> {
                    val event = args?.getOrNull(0) as? InputEvent
                    val policyFlags = args?.getOrNull(1) as? Int ?: 0
                    if (event != null) {
                        handleFilterEvent(
                            host = hostRef.get(),
                            sendInputEvent = sendInputEvent,
                            delegate = delegate,
                            filterInputEventMethod = filterInputEventMethod,
                            event = event,
                            policyFlags = policyFlags,
                        )
                    }
                    null
                }

                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "EdgeGestureInputFilter"
                else -> null
            }
        }
    }

    private fun installInputFilter(
        imsInstance: Any,
        classLoader: ClassLoader,
    ) {
        try {
            if (registeringInputFilter) return
            val current = XposedHelpers.getObjectField(imsInstance, "mInputFilter")
            if (inputFilterRegistered && current === installedFilter) return
            registeringInputFilter = true
            if (current != null && current !== installedFilter) {
                externalFilter = current
            }
            val wrapper = createFilterProxy(classLoader, externalFilter)
            settingOwnFilter = true
            try {
                installedFilter = wrapper
                inputFilterRegistered = true
                XposedHelpers.callMethod(imsInstance, "setInputFilter", wrapper)
            } catch (t: Throwable) {
                installedFilter = null
                inputFilterRegistered = false
                throw t
            } finally {
                settingOwnFilter = false
            }
            AppLogger.i("Hook", "input filter registered (hasDelegate=${externalFilter != null})")
        } catch (t: Throwable) {
            AppLogger.e("Hook", "input filter failed: ${t.message}", t)
        } finally {
            registeringInputFilter = false
        }
    }

    private fun handleFilterEvent(
        host: Any?,
        sendInputEvent: Method,
        delegate: Any?,
        filterInputEventMethod: Method,
        event: InputEvent,
        policyFlags: Int,
    ) {
        val forwarder =
            BottomSwipeRecentsBridge.EventForwarder { ev, flags ->
                forwardInputEvent(host, sendInputEvent, delegate, filterInputEventMethod, ev, flags)
            }
        activeForwarderRef.set(forwarder)

        if (event is MotionEvent &&
            !InputInjectionGuard.isInjected(event) &&
            (event.source and InputDevice.SOURCE_TOUCHSCREEN == InputDevice.SOURCE_TOUCHSCREEN)
        ) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                BottomSwipeRecentsBridge.onPhysicalDownInterrupt(forwarder)
            } else if (BottomSwipeRecentsBridge.isDragging()) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        BottomSwipeRecentsBridge.onPhysicalMove(event, forwarder)
                        return
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL,
                    MotionEvent.ACTION_POINTER_DOWN,
                    -> {
                        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                            physicalTouchActive.set(false)
                        }
                        synchronized(inputLock) { detector.reset() }
                        BottomSwipeRecentsBridge.onPhysicalEnd(
                            event = event,
                            cancelled = event.actionMasked != MotionEvent.ACTION_UP,
                            forwarder = forwarder,
                        )
                        return
                    }
                }
            }
        }

        synchronized(forwardLock) {
            val (decision, tapDisposition) = handleInputEvent(event)
            when (tapDisposition) {
                EdgeGestureDetector.PendingTapDisposition.DROP -> discardDeferredTap()
                EdgeGestureDetector.PendingTapDisposition.FLUSH -> flushDeferredTapLocked()
                EdgeGestureDetector.PendingTapDisposition.NONE -> Unit
            }
            when (decision) {
                EdgeGestureDetector.Decision.FORWARD -> {
                    forwardInputEvent(host, sendInputEvent, delegate, filterInputEventMethod, event, policyFlags)
                }

                EdgeGestureDetector.Decision.HOLD -> {
                    holdTouchEvent(event)
                }

                EdgeGestureDetector.Decision.CONSUME -> Unit

                EdgeGestureDetector.Decision.REPLAY_HELD_THEN_FORWARD -> {
                    replayHeldTouchEvents(host, sendInputEvent, delegate, filterInputEventMethod, policyFlags)
                    forwardInputEvent(host, sendInputEvent, delegate, filterInputEventMethod, event, policyFlags)
                }

                EdgeGestureDetector.Decision.DROP_HELD_AND_CONSUME -> {
                    recycleHeldTouchEvents()
                    discardDeferredTap()
                    pendingBridgeStart.getAndSet(null)?.let { req ->
                        val started =
                            event is MotionEvent &&
                                BottomSwipeRecentsBridge.start(
                                    context = req.context,
                                    action = req.action,
                                    edge = req.edge,
                                    gesture = req.gesture,
                                    triggerEvent = event,
                                    policyFlags = policyFlags,
                                    forwarder = forwarder,
                                )
                        if (started) {
                            mainHandler.post {
                                HapticEngine.perform(req.context, HapticEngine.HapticCue.GESTURE_START)
                            }
                        } else {
                            mainHandler.post {
                                GestureActionDispatcher.perform(
                                    context = req.context,
                                    edge = req.edge,
                                    zone = req.zone,
                                    gesture = req.gesture,
                                    startX = req.startX,
                                    startY = req.startY,
                                    x = req.x,
                                    y = req.y,
                                )
                            }
                        }
                    }
                }

                EdgeGestureDetector.Decision.DEFER_FIRST_TAP -> {
                    deferFirstTap(event, policyFlags, forwarder)
                }
            }
        }
    }

    private fun forwardInputEvent(
        host: Any?,
        sendInputEvent: Method,
        delegate: Any?,
        filterInputEventMethod: Method,
        event: InputEvent,
        policyFlags: Int,
    ): Boolean {
        if (delegate != null) {
            val delegated =
                runCatching {
                    filterInputEventMethod.invoke(delegate, event, policyFlags)
                    true
                }.onFailure {
                    XposedBridge.log("$TAG: delegate filterInputEvent failed: ${it.message}")
                }.getOrDefault(false)
            if (delegated) return true
        }
        if (host == null) return false

        try {
            sendInputEvent.invoke(host, event, policyFlags)
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: forward input failed: ${t.message}")
        }
        return false
    }

    private fun holdTouchEvent(event: InputEvent) {
        if (event !is MotionEvent) return
        val copy = MotionEvent.obtain(event)
        var dropped: MotionEvent? = null
        synchronized(inputLock) {
            if (heldTouchEvents.size >= MAX_HELD_TOUCH_EVENTS) {
                // Keep DOWN: replaying MOVE/UP without it breaks native gesture streams.
                val down = heldTouchEvents.removeFirst()
                dropped = heldTouchEvents.removeFirst()
                heldTouchEvents.addFirst(down)
            }
            heldTouchEvents.add(copy)
        }
        dropped?.recycle()
    }

    private fun replayHeldTouchEvents(
        host: Any?,
        sendInputEvent: Method,
        delegate: Any?,
        filterInputEventMethod: Method,
        policyFlags: Int,
    ) {
        val snapshot =
            synchronized(inputLock) {
                if (heldTouchEvents.isEmpty()) return
                ArrayList(heldTouchEvents).also { heldTouchEvents.clear() }
            }
        for (held in snapshot) {
            val delegated = forwardInputEvent(host, sendInputEvent, delegate, filterInputEventMethod, held, policyFlags)
            // When delegated to an external IInputFilter, ownership transfers to it (it recycles asynchronously).
            if (!delegated) {
                held.recycle()
            }
        }
    }

    private fun recycleHeldTouchEvents() {
        val snapshot =
            synchronized(inputLock) {
                if (heldTouchEvents.isEmpty()) return
                ArrayList(heldTouchEvents).also { heldTouchEvents.clear() }
            }
        for (held in snapshot) {
            held.recycle()
        }
    }

    private fun deferFirstTap(
        upEvent: InputEvent,
        policyFlags: Int,
        forwarder: BottomSwipeRecentsBridge.EventForwarder,
    ) {
        val upCopy = (upEvent as? MotionEvent)?.let { MotionEvent.obtain(it) }
        var previous: DeferredTap? = null
        var scheduled: DeferredTap? = null
        var delayMs = 0L
        synchronized(inputLock) {
            val tapId = detector.currentPendingDoubleTapId()
            val events = ArrayList<MotionEvent>(heldTouchEvents.size + 1)
            events.addAll(heldTouchEvents)
            heldTouchEvents.clear()
            if (upCopy != null) {
                events.add(upCopy)
            }
            if (tapId == 0L || events.isEmpty()) {
                for (ev in events) {
                    ev.recycle()
                }
                return
            }
            delayMs = detector.deferredTapFlushDelayMs()
            val runnable = Runnable { flushExpiredDeferredTap(tapId) }
            previous = deferredTap
            scheduled =
                DeferredTap(
                    id = tapId,
                    events = events,
                    policyFlags = policyFlags,
                    forwarder = forwarder,
                    flushRunnable = runnable,
                )
            deferredTap = scheduled
        }
        previous?.let { old ->
            mainHandler.removeCallbacks(old.flushRunnable)
            for (ev in old.events) {
                ev.recycle()
            }
        }
        scheduled?.let { tap ->
            mainHandler.postDelayed(tap.flushRunnable, delayMs)
        }
    }

    private fun discardDeferredTap() {
        val pending =
            synchronized(inputLock) {
                deferredTap.also { deferredTap = null }
            } ?: return
        mainHandler.removeCallbacks(pending.flushRunnable)
        for (ev in pending.events) {
            ev.recycle()
        }
    }

    private fun flushDeferredTapLocked() {
        val pending =
            synchronized(inputLock) {
                deferredTap.also { deferredTap = null }
            } ?: return
        mainHandler.removeCallbacks(pending.flushRunnable)
        forwardBatchLocked(pending.forwarder, pending.events, pending.policyFlags)
    }

    private fun flushExpiredDeferredTap(tapId: Long) {
        var staleToRecycle: List<MotionEvent>? = null
        var toForward: DeferredTap? = null
        synchronized(forwardLock) {
            synchronized(inputLock) {
                val current = deferredTap ?: return
                if (current.id != tapId) return
                if (!inputFilterRegistered) {
                    deferredTap = null
                    staleToRecycle = current.events
                } else if (detector.expirePendingDoubleTap(tapId)) {
                    deferredTap = null
                    toForward = current
                }
            }
            staleToRecycle?.forEach { it.recycle() }
            toForward?.let { tap ->
                forwardBatchLocked(tap.forwarder, tap.events, tap.policyFlags)
            }
        }
    }

    private fun forwardBatchLocked(
        forwarder: BottomSwipeRecentsBridge.EventForwarder,
        events: List<MotionEvent>,
        policyFlags: Int,
    ) {
        for (ev in events) {
            val delegated = forwarder.forward(ev, policyFlags)
            if (!delegated) {
                ev.recycle()
            }
        }
    }

    private fun handleInputEvent(event: InputEvent): Pair<EdgeGestureDetector.Decision, EdgeGestureDetector.PendingTapDisposition> {
        val none = EdgeGestureDetector.PendingTapDisposition.NONE
        // Never let injected touches (e.g. OneHandPointer taps) reset active gesture/pointer state.
        if (event is MotionEvent && InputInjectionGuard.isInjected(event)) {
            return EdgeGestureDetector.Decision.FORWARD to none
        }
        automation?.filter(event)?.let { consumed ->
            if (event is MotionEvent && event.actionMasked == MotionEvent.ACTION_DOWN) resetInputState()
            val decision =
                if (consumed) EdgeGestureDetector.Decision.CONSUME else EdgeGestureDetector.Decision.FORWARD
            return decision to none
        }
        if (event !is MotionEvent) return EdgeGestureDetector.Decision.FORWARD to none
        if (event.source and InputDevice.SOURCE_TOUCHSCREEN != InputDevice.SOURCE_TOUCHSCREEN) {
            return EdgeGestureDetector.Decision.FORWARD to none
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                physicalTouchActive.set(true)
                // A new physical stream must never inherit an old pointer/claimed gesture.
                ScrollActionEngine.cancel()
                OneHandPointer.onPhysicalDown()
                OneHandPointer.cancel()
                if (!pieMenuController.isTapToSelectActive()) {
                    pieMenuController.cancel(immediate = true)
                }
                cancelActiveSubGesture(immediate = true)
                recycleHeldTouchEvents()
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            -> physicalTouchActive.set(false)
        }
        val context = systemContext ?: return EdgeGestureDetector.Decision.FORWARD to none
        val isDown = event.actionMasked == MotionEvent.ACTION_DOWN
        val pointerActive = OneHandPointer.isActive()
        val pieActive = pieMenuController.isActive()
        val subGestureActive = activeSubGesture != null
        val hasDetectorSession = synchronized(inputLock) { detector.hasActiveSession() }
        if (isDown || pointerActive || pieActive || subGestureActive || hasDetectorSession) {
            if (!DeviceState.canRunGestures(context)) {
                resetInputState()
                return EdgeGestureDetector.Decision.FORWARD to none
            }
        }

        val dropOnDown =
            if (isDown) EdgeGestureDetector.PendingTapDisposition.DROP else none

        return try {
            if (pieActive) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN,
                    MotionEvent.ACTION_MOVE,
                    -> pieMenuController.updateTouch(context, event.rawX, event.rawY)
                    MotionEvent.ACTION_UP -> {
                        pieMenuController.finish(context, event.rawX, event.rawY)
                        synchronized(inputLock) { detector.reset() }
                    }
                    MotionEvent.ACTION_CANCEL,
                    MotionEvent.ACTION_POINTER_DOWN,
                    -> {
                        pieMenuController.cancel(immediate = false)
                        synchronized(inputLock) { detector.reset() }
                    }
                }
                EdgeGestureDetector.Decision.CONSUME to dropOnDown
            } else if (subGestureActive) {
                handleSubGestureMotion(context, event)
                if (
                    event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL ||
                    event.actionMasked == MotionEvent.ACTION_POINTER_DOWN
                ) {
                    synchronized(inputLock) { detector.reset() }
                }
                EdgeGestureDetector.Decision.CONSUME to dropOnDown
            } else if (pointerActive && OneHandPointer.handleMotion(context, event)) {
                if (
                    event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL ||
                    event.actionMasked == MotionEvent.ACTION_POINTER_DOWN ||
                    !OneHandPointer.isActive()
                ) {
                    synchronized(inputLock) { detector.reset() }
                }
                EdgeGestureDetector.Decision.CONSUME to dropOnDown
            } else if (RuntimeGestureConfig.enabled) {
                synchronized(inputLock) {
                    val decision = detector.handle(context, event)
                    decision to detector.consumePendingTapDisposition()
                }
            } else {
                resetInputState()
                EdgeGestureDetector.Decision.FORWARD to none
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: input handling failed: ${t.message}")
            resetInputState()
            EdgeGestureDetector.Decision.FORWARD to none
        }
    }

    private fun disableInputFilter() {
        val currentIms = imsInstance ?: return
        val ownFilter = installedFilter ?: return
        try {
            val lock = XposedHelpers.getObjectField(currentIms, "mInputFilterLock")
            synchronized(lock) {
                if (XposedHelpers.getObjectField(currentIms, "mInputFilter") === ownFilter) {
                    settingOwnFilter = true
                    try {
                        XposedHelpers.callMethod(currentIms, "setInputFilter", externalFilter)
                    } finally {
                        settingOwnFilter = false
                    }
                }
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: remove input filter failed: ${t.message}")
        }
    }

    private fun registerConfigReceiver(context: Context) {
        if (configReceiverRegistered) return
        configReceiverRegistered = true

        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    receiverContext: Context,
                    intent: Intent,
                ) {
                    when (intent.action) {
                        Intent.ACTION_BOOT_COMPLETED,
                        Intent.ACTION_LOCKED_BOOT_COMPLETED,
                        Intent.ACTION_USER_UNLOCKED,
                        Intent.ACTION_USER_PRESENT,
                        Intent.ACTION_SCREEN_ON,
                        Intent.ACTION_TIME_CHANGED,
                        Intent.ACTION_TIMEZONE_CHANGED,
                        -> {
                            reloadSavedConfigAndApply(receiverContext, intent.action ?: "user active")
                        }

                        Intent.ACTION_SCREEN_OFF,
                        Intent.ACTION_USER_BACKGROUND,
                        "android.intent.action.USER_SWITCHED",
                        -> {
                            automation?.onScreenOff()
                            SceneGuard.resetSystemImeVisible()
                            resetInputState()
                            DebugLog.info("input state reset by ${intent.action}")
                        }

                        GestureConfig.ACTION_CONFIG_CHANGED -> {
                            reloadSavedConfigAndApply(receiverContext, "config changed")
                        }

                        GestureConfig.ACTION_TRIGGER_AUTOMATION -> {
                            val taskId = intent.getStringExtra(GestureConfig.EXTRA_AUTOMATION_TASK_ID)
                            if (!taskId.isNullOrBlank()) {
                                automation?.triggerById(taskId)
                            }
                        }
                    }
                }
            }

        try {
            val filter =
                IntentFilter().apply {
                    addAction(GestureConfig.ACTION_CONFIG_CHANGED)
                    addAction(GestureConfig.ACTION_TRIGGER_AUTOMATION)
                    addAction(Intent.ACTION_BOOT_COMPLETED)
                    addAction(Intent.ACTION_LOCKED_BOOT_COMPLETED)
                    addAction(Intent.ACTION_USER_UNLOCKED)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_USER_BACKGROUND)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                    addAction("android.intent.action.USER_SWITCHED")
                }
            VersionCompat.registerReceiverCompat(context, receiver, filter, exported = true)
            XposedBridge.log("$TAG: config receiver registered")
        } catch (t: Throwable) {
            configReceiverRegistered = false
            XposedBridge.log("$TAG: config receiver failed: ${t.message}")
        }
    }

    private fun applyRuntimeConfig(context: Context) {
        if (RuntimeGestureConfig.enabled || automation?.needsInputFilter() == true) {
            if (!RuntimeGestureConfig.enabled) {
                resetInputState()
                configHandler.post {
                    DebugLog.clearStatus(context, GestureConfig.KEY_STATUS_STARTED_AT, "gestures disabled")
                }
            }
            val currentIms = imsInstance
            val currentLoader = imsClassLoader
            if (currentIms != null && currentLoader != null) {
                registerInputFilter(currentIms, currentLoader)
            }
        } else {
            resetInputState()
            disableInputFilter()
            configHandler.post {
                DebugLog.clearStatus(context, GestureConfig.KEY_STATUS_STARTED_AT, "gestures disabled")
            }
        }
    }

    private fun resetInputState() {
        physicalTouchActive.set(false)
        pendingBridgeStart.set(null)
        BottomSwipeRecentsBridge.abort(activeForwarderRef.get())
        cancelScheduledLongPress()
        ScrollActionEngine.cancel()
        OneHandPointer.cancel()
        pieMenuController.cancel(immediate = true)
        cancelActiveSubGesture(immediate = true)
        synchronized(inputLock) { detector.reset() }
        recycleHeldTouchEvents()
        discardDeferredTap()
    }

    private fun reloadSavedConfigAndApply(
        context: Context,
        reason: String,
    ) {
        // Provider startup can block; never do it on system_server's main/input thread.
        configHandler.post {
            val generation = ++configGeneration
            readSavedConfig(context, reason, generation, 0)
        }
    }

    private fun readSavedConfig(
        context: Context,
        reason: String,
        generation: Int,
        attempt: Int,
    ) {
        if (generation != configGeneration) return
        try {
            val extras =
                context.contentResolver.call(
                    Uri.parse("content://${SavedConfigProvider.AUTHORITY}"),
                    SavedConfigProvider.METHOD_READ,
                    null,
                    null,
                ) ?: error("Saved config provider is not ready")
            mainHandler.post {
                if (generation != configGeneration) return@post
                RuntimeGestureConfig.updateFromIntent(Intent().putExtras(extras))
                applyRuntimeConfig(context)
                automation?.connect()
                markRuntimeStatus(context, reason)
                AppLogger.i(
                    "Config",
                    "runtime refreshed by $reason " +
                        "enabled=${RuntimeGestureConfig.enabled} " +
                        "swipe=L:${RuntimeGestureConfig.leftSwipeGesturesEnabled}/R:${RuntimeGestureConfig.rightSwipeGesturesEnabled} " +
                        "doubleTap=L:${RuntimeGestureConfig.leftDoubleTapEnabled}/R:${RuntimeGestureConfig.rightDoubleTapEnabled} " +
                        "verbose=${RuntimeGestureConfig.verboseLogging} " +
                        "liveRecents=${RuntimeGestureConfig.liveRecentsSwipe}",
                )
            }
        } catch (t: Throwable) {
            // Keep the last valid configuration; an unavailable provider is not an empty config.
            AppLogger.w("Config", "config read deferred (attempt=$attempt): ${t.message}")
            if (attempt < PROVIDER_RETRY_DELAYS_MS.size) {
                val delayMs = PROVIDER_RETRY_DELAYS_MS[attempt]
                configHandler.postDelayed({ readSavedConfig(context, reason, generation, attempt + 1) }, delayMs)
            }
        }
    }

    private fun markRuntimeStatus(
        context: Context,
        reason: String,
    ) {
        val enabled = RuntimeGestureConfig.enabled
        val active = enabled && inputFilterRegistered
        val summary =
            when {
                active -> "$reason; ${runtimeSummary()}"
                !enabled -> "$reason; gestures disabled"
                else -> "$reason; input filter not registered"
            }
        configHandler.post {
            if (active) {
                DebugLog.markStatus(context, GestureConfig.KEY_STATUS_STARTED_AT, summary)
            } else {
                DebugLog.clearStatus(context, GestureConfig.KEY_STATUS_STARTED_AT, summary)
                DebugLog.markStatus(context, GestureConfig.KEY_STATUS_LOADED_AT, summary)
            }
        }
    }

    private fun runtimeSummary(): String {
        return "input filter enabled; " +
            "leftUp=${RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GestureConfig.GESTURE_SWIPE_UP)} " +
            "rightUp=${RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, GestureConfig.GESTURE_SWIPE_UP)} " +
            "swipe=L:${RuntimeGestureConfig.leftSwipeGesturesEnabled}/R:${RuntimeGestureConfig.rightSwipeGesturesEnabled} " +
            "doubleTap=L:${RuntimeGestureConfig.leftDoubleTapEnabled}/R:${RuntimeGestureConfig.rightDoubleTapEnabled} " +
            "edge=${RuntimeGestureConfig.edgeWidthDp} distance=${RuntimeGestureConfig.swipeDistanceDp} " +
            "angle=${RuntimeGestureConfig.swipeAngleDegrees} style=${RuntimeGestureConfig.pointerControlStyle}"
    }
}
