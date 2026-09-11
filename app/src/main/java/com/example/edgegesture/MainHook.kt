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
import com.example.edgegesture.compat.VersionCompat
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.lang.reflect.Proxy

class MainHook : IXposedHookLoadPackage {
    companion object {
        private const val TAG = "EdgeGesture"
        private const val MAX_HELD_TOUCH_EVENTS = 32
        private const val GESTURE_SWIPE_UP = "swipe_up"
    }

    private val configHandler by lazy {
        Handler(HandlerThread("EdgeGestureConfig").apply { start() }.looper)
    }
    @Volatile private var configGeneration = 0
    @Volatile private var installedFilter: Any? = null
    private var configReceiverRegistered = false

    @Volatile private var inputFilterRegistered = false

    @Volatile private var registeringInputFilter = false

    @Volatile private var imsInstance: Any? = null

    @Volatile private var imsClassLoader: ClassLoader? = null

    @Volatile private var systemContext: Context? = null
    private val heldTouchEvents = ArrayDeque<MotionEvent>()

    private val detector =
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
            },
        )

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.example.edgegesture") {
            hookModuleHealth(lpparam.classLoader)
            XposedBridge.log("$TAG: app process loaded")
            return
        }

        if (lpparam.packageName == "android") {
            XposedBridge.log("$TAG: loaded")
            hookInputManager(lpparam.classLoader)
        }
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
            XposedBridge.log("$TAG: hookInputManager failed: ${t.message}")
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
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (
                            param.args[0] == null &&
                            RuntimeGestureConfig.enabled &&
                            !inputFilterRegistered &&
                            !registeringInputFilter
                        ) {
                            registerInputFilter(param.thisObject, classLoader)
                        }
                    }
                },
            )

            XposedBridge.log("$TAG: hooked setInputFilter")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: setInputFilter hook failed: ${t.message}")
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

                        DebugLog.markStatus(context, GestureConfig.KEY_STATUS_LOADED_AT, "system_server loaded")
                        registerConfigReceiver(context)
                        reloadSavedConfigAndApply(context, "system_server start")
                    }
                },
            )

            XposedBridge.log("$TAG: hooked InputManagerService.start")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: start hook failed: ${t.message}")
        }
    }

    private fun registerInputFilter(
        imsInstance: Any,
        classLoader: ClassLoader,
    ) {
        if (inputFilterRegistered || registeringInputFilter) return

        try {
            registeringInputFilter = true
            val filterClass = XposedHelpers.findClass("android.view.IInputFilter", classLoader)
            val hostClass = XposedHelpers.findClass("android.view.IInputFilterHost", classLoader)
            val sendInputEvent =
                hostClass.getMethod(
                    "sendInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                )

            var host: Any? = null
            val filter =
                Proxy.newProxyInstance(
                    classLoader,
                    arrayOf(filterClass),
                ) { _, method, args ->
                    when (method.name) {
                        "install" -> {
                            host = args?.getOrNull(0)
                            null
                        }

                        "uninstall" -> {
                            host = null
                            installedFilter = null
                            inputFilterRegistered = false
                            resetInputState()
                            null
                        }

                        "filterInputEvent" -> {
                            val event = args?.getOrNull(0) as? InputEvent
                            val policyFlags = args?.getOrNull(1) as? Int ?: 0
                            if (event != null) {
                                handleFilterEvent(host, sendInputEvent, event, policyFlags)
                            }

                            null
                        }

                        else -> null
                    }
                }

            XposedHelpers.callMethod(imsInstance, "setInputFilter", filter)
            installedFilter = filter
            inputFilterRegistered = true
            XposedBridge.log("$TAG: input filter registered")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: input filter failed: ${t.message}")
        } finally {
            registeringInputFilter = false
        }
    }

    private fun handleFilterEvent(
        host: Any?,
        sendInputEvent: Method,
        event: InputEvent,
        policyFlags: Int,
    ) {
        val decision = handleInputEvent(event)
        when (decision) {
            EdgeGestureDetector.Decision.FORWARD -> {
                forwardInputEvent(host, sendInputEvent, event, policyFlags)
            }

            EdgeGestureDetector.Decision.HOLD -> {
                holdTouchEvent(event)
            }

            EdgeGestureDetector.Decision.CONSUME -> Unit

            EdgeGestureDetector.Decision.REPLAY_HELD_THEN_FORWARD -> {
                replayHeldTouchEvents(host, sendInputEvent, policyFlags)
                forwardInputEvent(host, sendInputEvent, event, policyFlags)
            }

            EdgeGestureDetector.Decision.DROP_HELD_AND_CONSUME -> {
                recycleHeldTouchEvents()
            }
        }
    }

    private fun forwardInputEvent(
        host: Any?,
        sendInputEvent: Method,
        event: InputEvent,
        policyFlags: Int,
    ) {
        if (host == null) return

        try {
            sendInputEvent.invoke(host, event, policyFlags)
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: forward input failed: ${t.message}")
        }
    }

    private fun holdTouchEvent(event: InputEvent) {
        if (event !is MotionEvent) return
        if (heldTouchEvents.size >= MAX_HELD_TOUCH_EVENTS) {
            // Keep DOWN: replaying MOVE/UP without it breaks native gesture streams.
            val down = heldTouchEvents.removeFirst()
            heldTouchEvents.removeFirst().recycle()
            heldTouchEvents.addFirst(down)
        }
        heldTouchEvents.add(MotionEvent.obtain(event))
    }

    private fun replayHeldTouchEvents(
        host: Any?,
        sendInputEvent: Method,
        policyFlags: Int,
    ) {
        while (heldTouchEvents.isNotEmpty()) {
            val held = heldTouchEvents.removeFirst()
            forwardInputEvent(host, sendInputEvent, held, policyFlags)
            held.recycle()
        }
    }

    private fun recycleHeldTouchEvents() {
        while (heldTouchEvents.isNotEmpty()) {
            heldTouchEvents.removeFirst().recycle()
        }
    }

    private fun handleInputEvent(event: InputEvent): EdgeGestureDetector.Decision {
        if (event !is MotionEvent) return EdgeGestureDetector.Decision.FORWARD
        if (event.source and InputDevice.SOURCE_TOUCHSCREEN != InputDevice.SOURCE_TOUCHSCREEN) {
            return EdgeGestureDetector.Decision.FORWARD
        }

        if (InputInjectionGuard.isInjected(event)) return EdgeGestureDetector.Decision.FORWARD
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // A new physical stream must never inherit an old pointer/claimed gesture.
            OneHandPointer.onPhysicalDown()
            OneHandPointer.cancel()
            recycleHeldTouchEvents()
        }
        val context = systemContext ?: return EdgeGestureDetector.Decision.FORWARD
        if (!DeviceState.canRunGestures(context)) {
            resetInputState()
            return EdgeGestureDetector.Decision.FORWARD
        }

        return try {
            if (OneHandPointer.isActive() && OneHandPointer.handleMotion(context, event)) {
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    detector.reset()
                }
                EdgeGestureDetector.Decision.CONSUME
            } else if (RuntimeGestureConfig.enabled) {
                detector.handle(context, event)
            } else {
                resetInputState()
                EdgeGestureDetector.Decision.FORWARD
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: input handling failed: ${t.message}")
            resetInputState()
            EdgeGestureDetector.Decision.FORWARD
        }
    }

    private fun disableInputFilter() {
        val currentIms = imsInstance ?: return
        val ownFilter = installedFilter ?: return
        try {
            if (XposedHelpers.getObjectField(currentIms, "mInputFilter") === ownFilter) {
                XposedHelpers.callMethod(currentIms, "setInputFilter", null)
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
                        -> {
                            reloadSavedConfigAndApply(receiverContext, intent.action ?: "user active")
                        }

                        Intent.ACTION_SCREEN_OFF,
                        Intent.ACTION_USER_BACKGROUND,
                        -> {
                            resetInputState()
                            DebugLog.info("input state reset by ${intent.action}")
                        }

                        GestureConfig.ACTION_CONFIG_CHANGED -> {
                            reloadSavedConfigAndApply(receiverContext, "config changed")
                        }
                    }
                }
            }

        try {
            val filter =
                IntentFilter().apply {
                    addAction(GestureConfig.ACTION_CONFIG_CHANGED)
                    addAction(Intent.ACTION_BOOT_COMPLETED)
                    addAction(Intent.ACTION_LOCKED_BOOT_COMPLETED)
                    addAction(Intent.ACTION_USER_UNLOCKED)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_USER_BACKGROUND)
                }
            if (VersionCompat.supportsReceiverExported()) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            XposedBridge.log("$TAG: config receiver registered")
        } catch (t: Throwable) {
            configReceiverRegistered = false
            XposedBridge.log("$TAG: config receiver failed: ${t.message}")
        }
    }

    private fun applyRuntimeConfig(context: Context) {
        if (RuntimeGestureConfig.enabled) {
            val currentIms = imsInstance
            val currentLoader = imsClassLoader
            if (currentIms != null && currentLoader != null) {
                registerInputFilter(currentIms, currentLoader)
            }
        } else {
            resetInputState()
            disableInputFilter()
            DebugLog.markStatus(context, GestureConfig.KEY_STATUS_LOADED_AT, "gestures disabled")
        }
    }

    private fun resetInputState() {
        OneHandPointer.cancel()
        detector.reset()
        recycleHeldTouchEvents()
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
            val extras = context.contentResolver.call(
                Uri.parse("content://${SavedConfigProvider.AUTHORITY}"),
                SavedConfigProvider.METHOD_READ,
                null,
                null,
            ) ?: error("Saved config provider is not ready")
            Handler(Looper.getMainLooper()).post {
                if (generation != configGeneration) return@post
                RuntimeGestureConfig.updateFromIntent(Intent().putExtras(extras))
                applyRuntimeConfig(context)
                markRuntimeStatus(context, reason)
                DebugLog.info("runtime refreshed by $reason enabled=${RuntimeGestureConfig.enabled}")
            }
        } catch (t: Throwable) {
            // Keep the last valid configuration; an unavailable provider is not an empty config.
            XposedBridge.log("$TAG: config read deferred: ${t.message}")
            if (attempt < 5) {
                configHandler.postDelayed({ readSavedConfig(context, reason, generation, attempt + 1) }, 5_000L)
            }
        }
    }

    private fun markRuntimeStatus(
        context: Context,
        reason: String,
    ) {
        if (RuntimeGestureConfig.enabled) {
            DebugLog.markStatus(context, GestureConfig.KEY_STATUS_STARTED_AT, "$reason; ${runtimeSummary()}")
        } else {
            DebugLog.markStatus(context, GestureConfig.KEY_STATUS_LOADED_AT, "$reason; gestures disabled")
        }
    }

    private fun runtimeSummary(): String {
        return "input filter enabled; leftUp=${RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.LEFT, GESTURE_SWIPE_UP)} " +
            "rightUp=${RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, GESTURE_SWIPE_UP)} " +
            "edge=${RuntimeGestureConfig.edgeWidthDp} distance=${RuntimeGestureConfig.swipeDistanceDp} " +
            "angle=${RuntimeGestureConfig.swipeAngleDegrees} style=${RuntimeGestureConfig.pointerControlStyle}"
    }
}
