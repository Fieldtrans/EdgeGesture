package com.example.edgegesture

import android.content.Context
import android.hardware.input.InputManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method

object GestureActionDispatcher {
    private val serviceManagerGetService: Method? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
        }.getOrNull()
    }

    private val statusBarStubAsInterface: Method? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            Class.forName("com.android.internal.statusbar.IStatusBarService\$Stub")
                .getMethod("asInterface", android.os.IBinder::class.java)
        }.getOrNull()
    }

    @Volatile private var cachedStatusBarMethod: Pair<Class<*>, Method?>? = null

    @Volatile private var cachedInjectMethod: Method? = null

    @Volatile private var lastRecentsTriggerMs: Long = -1L

    private const val RECENTS_COOLDOWN_MS = 350L

    fun perform(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        zone: String,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
    ) {
        val action = RuntimeGestureConfig.actionFor(edge, gesture)
        DebugLog.info("dispatch edge=$edge zone=$zone gesture=$gesture action=$action")

        if (!DeviceState.canRunGestures(context)) {
            DebugLog.info("gesture ignored because device is locked or screen is off")
            return
        }

        when (action) {
            GestureConfig.ACTION_RECENTS -> {
                val now = SystemClock.uptimeMillis()
                if (lastRecentsTriggerMs >= 0L && now - lastRecentsTriggerMs in 0L until RECENTS_COOLDOWN_MS) {
                    DebugLog.info("recents ignored due to cooldown")
                    return
                }
                lastRecentsTriggerMs = now
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                toggleRecents(context)
            }
            GestureConfig.ACTION_ONE_HAND_TAP -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.GESTURE_START)
                OneHandPointer.start(context, x, y, x, y)
            }
            else -> DebugLog.info("no action mapped")
        }
    }

    private fun toggleRecents(context: Context) {
        if (toggleRecentsByStatusBar()) {
            XposedBridge.log("EdgeGesture: action -> recents")
            return
        }

        injectSystemKey(context, KeyEvent.KEYCODE_APP_SWITCH, "recents")
    }

    private fun toggleRecentsByStatusBar(): Boolean {
        return callStatusBarMethod("toggleRecentApps", "toggleRecents")
    }

    private fun callStatusBarMethod(
        methodName: String,
        logName: String,
    ): Boolean {
        return try {
            val service =
                serviceManagerGetService?.invoke(null, "statusbar")
                    ?: return false
            val serviceInterface =
                statusBarStubAsInterface?.invoke(null, service)
                    ?: return false
            val cached = cachedStatusBarMethod
            val method =
                if (cached != null && cached.first === serviceInterface.javaClass && cached.second?.name == methodName) {
                    cached.second
                } else {
                    serviceInterface.javaClass.methods.firstOrNull { it.name == methodName }.also {
                        cachedStatusBarMethod = serviceInterface.javaClass to it
                    }
                } ?: return false

            InputInjectionGuard.runIgnoring {
                method.invoke(serviceInterface)
            }
            true
        } catch (t: Throwable) {
            XposedBridge.log("EdgeGesture: $logName failed: ${t.message}")
            false
        }
    }

    private fun injectSystemKey(
        context: Context,
        keyCode: Int,
        actionName: String,
    ) {
        try {
            val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
            val injectMethod =
                cachedInjectMethod ?: inputManager.javaClass.getMethod(
                    "injectInputEvent",
                    InputEvent::class.java,
                    Int::class.javaPrimitiveType,
                ).also { cachedInjectMethod = it }
            val now = SystemClock.uptimeMillis()

            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
                val event =
                    KeyEvent(
                        now,
                        now,
                        action,
                        keyCode,
                        0,
                        0,
                        KeyCharacterMap.VIRTUAL_KEYBOARD,
                        0,
                        KeyEvent.FLAG_FROM_SYSTEM,
                        InputDevice.SOURCE_KEYBOARD,
                    )
                InputInjectionGuard.runIgnoring {
                    injectMethod.invoke(inputManager, event, 0)
                }
            }
            XposedBridge.log("EdgeGesture: action -> $actionName")
        } catch (t: Throwable) {
            XposedBridge.log("EdgeGesture: injectSystemKey failed: ${t.message}")
        }
    }
}
