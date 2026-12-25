package com.example.edgegesture

import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

object GestureActionDispatcher {
    private const val APP_PACKAGE = "com.example.edgegesture"
    private const val AUTOMATION_ACTIVITY = "com.example.edgegesture.automation.AutomationActivity"
    private const val LAST_APP_SECOND_PULSE_DELAY_MS = 140L
    private const val RECENTS_COOLDOWN_MS = 350L

    private class CachedMethod(val method: Method?)

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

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

    private val cachedStatusBarMethods = ConcurrentHashMap<Pair<Class<*>, String>, CachedMethod>()

    @Volatile private var cachedInjectMethod: Method? = null

    @Volatile private var lastRecentsTriggerMs: Long = -1L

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
        val action = RuntimeGestureConfig.actionFor(edge, zone, gesture)
        DebugLog.info("dispatch edge=$edge zone=$zone gesture=$gesture action=$action")

        if (!DeviceState.canRunGestures(context)) {
            DebugLog.info("gesture ignored because device is locked or screen is off")
            return
        }

        when {
            action == GestureConfig.ACTION_ONE_HAND_TAP -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.GESTURE_START)
                OneHandPointer.start(context, x, y, x, y)
            }
            action == GestureConfig.ACTION_BACK -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                injectSystemKey(context, KeyEvent.KEYCODE_BACK, "back")
            }
            action == GestureConfig.ACTION_HOME -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                injectSystemKey(context, KeyEvent.KEYCODE_HOME, "home")
            }
            action == GestureConfig.ACTION_RECENTS -> {
                if (!tryAcquireRecentsSlot()) {
                    DebugLog.info("recents ignored due to cooldown")
                    return
                }
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                toggleRecents(context)
            }
            action == GestureConfig.ACTION_LAST_APP -> {
                if (!tryAcquireRecentsSlot()) {
                    DebugLog.info("last app ignored due to cooldown")
                    return
                }
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerLastApp(context)
            }
            action == GestureConfig.ACTION_NOTIFICATIONS -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.HOTSPOT_ENTER)
                callStatusBarMethod("expandNotificationsPanel", "notifications")
            }
            action == GestureConfig.ACTION_QUICK_SETTINGS -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                callStatusBarMethod("expandSettingsPanel", "quickSettings")
            }
            action == GestureConfig.ACTION_SCREENSHOT -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                injectSystemKey(context, KeyEvent.KEYCODE_SYSRQ, "screenshot")
            }
            action == GestureConfig.ACTION_LOCK_SCREEN -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                injectSystemKey(context, KeyEvent.KEYCODE_SLEEP, "lockScreen")
            }
            action == GestureConfig.ACTION_SPLIT_SCREEN -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                callStatusBarMethod("toggleSplitScreen", "splitScreen")
            }
            action == GestureConfig.ACTION_OPEN_AUTOMATION -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                openAutomation(context)
            }
            GestureConfig.isAutomationTaskAction(action) -> {
                val taskId = action.removePrefix(GestureConfig.ACTION_AUTOMATION_PREFIX)
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerAutomationTask(context, taskId)
            }
            else -> DebugLog.info("no action mapped")
        }
    }

    private fun tryAcquireRecentsSlot(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (lastRecentsTriggerMs >= 0L && now - lastRecentsTriggerMs in 0L until RECENTS_COOLDOWN_MS) {
            return false
        }
        lastRecentsTriggerMs = now
        return true
    }

    private fun triggerLastApp(context: Context) {
        toggleRecents(context)
        mainHandler.postDelayed({
            if (!DeviceState.canRunGestures(context)) return@postDelayed
            lastRecentsTriggerMs = SystemClock.uptimeMillis()
            toggleRecents(context)
        }, LAST_APP_SECOND_PULSE_DELAY_MS)
    }

    private fun openAutomation(context: Context) {
        runCatching {
            val intent =
                Intent()
                    .setClassName(APP_PACKAGE, AUTOMATION_ACTIVITY)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.onFailure {
            XposedBridge.log("EdgeGesture: openAutomation failed: ${it.message}")
        }
    }

    private fun triggerAutomationTask(
        context: Context,
        taskId: String,
    ) {
        runCatching {
            val intent =
                Intent(GestureConfig.ACTION_TRIGGER_AUTOMATION)
                    .setPackage(APP_PACKAGE)
                    .putExtra(GestureConfig.EXTRA_AUTOMATION_TASK_ID, taskId)
            context.sendBroadcast(intent)
        }.onFailure {
            XposedBridge.log("EdgeGesture: triggerAutomationTask failed: ${it.message}")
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
            val cacheKey = serviceInterface.javaClass to methodName
            val cached =
                cachedStatusBarMethods.getOrPut(cacheKey) {
                    CachedMethod(resolveStatusBarMethod(serviceInterface.javaClass, methodName))
                }
            val method = cached.method ?: return false

            InputInjectionGuard.runIgnoring {
                if (method.parameterCount == 1) {
                    method.invoke(serviceInterface, *arrayOf<Any?>(null))
                } else {
                    method.invoke(serviceInterface)
                }
            }
            true
        } catch (t: Throwable) {
            XposedBridge.log("EdgeGesture: $logName failed: ${t.message}")
            false
        }
    }

    private fun resolveStatusBarMethod(
        targetClass: Class<*>,
        methodName: String,
    ): Method? {
        val methods = targetClass.methods
        val zeroArg = methods.firstOrNull { it.name == methodName && it.parameterCount == 0 }
        if (zeroArg != null) return zeroArg
        if (methodName == "expandSettingsPanel") {
            return methods.firstOrNull {
                it.name == methodName &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == String::class.java
            }
        }
        return null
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
