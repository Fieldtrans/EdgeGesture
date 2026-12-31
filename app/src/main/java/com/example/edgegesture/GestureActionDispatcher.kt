package com.example.edgegesture

import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.example.edgegesture.logging.AppLogger
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.function.Consumer

object GestureActionDispatcher {
    private const val APP_PACKAGE = "com.example.edgegesture"
    private const val AUTOMATION_ACTIVITY = "com.example.edgegesture.automation.AutomationActivity"
    private const val LAST_APP_SECOND_PULSE_DELAY_MS = 185L
    private const val RECENTS_COOLDOWN_MS = 350L

    private class CachedMethod(val method: Method?)

    @Volatile private var systemClassLoader: ClassLoader? = null

    fun initSystemClassLoader(classLoader: ClassLoader?) {
        systemClassLoader = classLoader
    }

    private fun loadSystemClass(name: String): Class<*> {
        val loader = systemClassLoader ?: Thread.currentThread().contextClassLoader
        if (loader != null) {
            runCatching { return Class.forName(name, false, loader) }
        }
        return Class.forName(name)
    }

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val shellIpcExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "EdgeGesture-ShellIpc").apply {
                isDaemon = true
            }
        }
    }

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
        AppLogger.i("Action", "dispatch edge=$edge zone=$zone gesture=$gesture action=$action")
        performAction(
            context = context,
            action = action,
            edge = edge,
            gesture = gesture,
            startX = startX,
            startY = startY,
            x = x,
            y = y,
        )
    }

    fun performAction(
        context: Context,
        action: String,
        edge: EdgeGestureDetector.Edge,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
        showFeedbackPulse: Boolean = true,
    ) {
        if (!DeviceState.canRunGestures(context)) {
            AppLogger.d("Action", "gesture ignored because device is locked or screen is off")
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
                    AppLogger.d("Action", "recents ignored due to cooldown")
                    return
                }
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                toggleRecents(context)
            }
            action == GestureConfig.ACTION_LAST_APP -> {
                if (!tryAcquireRecentsSlot()) {
                    AppLogger.d("Action", "last app ignored due to cooldown")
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
                takeScreenshot(context)
            }
            action == GestureConfig.ACTION_LOCK_SCREEN -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                injectSystemKey(context, KeyEvent.KEYCODE_SLEEP, "lockScreen")
            }
            action == GestureConfig.ACTION_SPLIT_SCREEN -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                toggleSplitScreen()
            }
            action == GestureConfig.ACTION_FREEFORM -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                toggleFreeform()
            }
            action == GestureConfig.ACTION_SCROLL_TO_TOP -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                ScrollActionEngine.scrollToTop(context)
            }
            action == GestureConfig.ACTION_SCROLL_TO_BOTTOM -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                ScrollActionEngine.scrollToBottom(context)
            }
            action == GestureConfig.ACTION_OPEN_AUTOMATION -> {
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                openAutomation(context)
            }
            isAppAction(action) -> {
                val pkg = extractAppPackage(action) ?: return
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                launchApp(context, pkg)
            }
            GestureConfig.isAutomationTaskAction(action) -> {
                val taskId = action.removePrefix(GestureConfig.ACTION_AUTOMATION_PREFIX)
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerAutomationTask(context, taskId)
            }
            GestureConfig.isShellCommandAction(action) -> {
                val cmdId = GestureConfig.extractShellCommandId(action) ?: return
                HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerShellCommand(context, cmdId)
            }
            else -> {
                AppLogger.d("Action", "no action mapped")
                return
            }
        }
        val showPulse =
            showFeedbackPulse &&
                action != GestureConfig.ACTION_NONE &&
                action != GestureConfig.ACTION_ONE_HAND_TAP &&
                action != GestureConfig.ACTION_PIE_MENU &&
                action != GestureConfig.ACTION_SUB_GESTURE &&
                action != GestureConfig.ACTION_SCREENSHOT &&
                action != GestureConfig.ACTION_LOCK_SCREEN
        if (showPulse) {
            if (gesture == GestureConfig.GESTURE_DOUBLE_CLICK) {
                EdgeFeedbackOverlay.showDoubleTapPulse(context, edge, x, y, useAccessibilityLayer = false)
            } else if (gesture != GestureConfig.GESTURE_LONG_PRESS) {
                EdgeFeedbackOverlay.showEdgeActionPulse(context, edge, x, y, useAccessibilityLayer = false)
            }
        }
    }

    private fun launchApp(
        context: Context,
        packageName: String,
    ) {
        runCatching {
            val launchIntent =
                context.packageManager.getLaunchIntentForPackage(packageName)
                    ?: error("no launch intent for $packageName")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(launchIntent)
            AppLogger.i("Action", "action -> launchApp $packageName")
        }.onFailure {
            AppLogger.w("Action", "launchApp failed pkg=$packageName: ${it.message}", it)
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
            AppLogger.w("Action", "openAutomation failed: ${it.message}", it)
        }
    }

    private fun takeScreenshot(context: Context) {
        val triggeredByHelper =
            runCatching {
                val helperClass = Class.forName("com.android.internal.util.ScreenshotHelper")
                val helper = helperClass.getConstructor(Context::class.java).newInstance(context)
                val methods = helperClass.methods.filter { it.name == "takeScreenshot" }
                val api34 =
                    methods.firstOrNull {
                        it.parameterCount == 3 &&
                            it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                            Handler::class.java.isAssignableFrom(it.parameterTypes[1]) &&
                            Consumer::class.java.isAssignableFrom(it.parameterTypes[2])
                    }
                if (api34 != null) {
                    api34.invoke(helper, 1, mainHandler, null)
                    true
                } else {
                    val sixArg =
                        methods.firstOrNull {
                            it.parameterCount == 6 &&
                                it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                                it.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                                it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                                it.parameterTypes[3] == Int::class.javaPrimitiveType &&
                                Handler::class.java.isAssignableFrom(it.parameterTypes[4]) &&
                                Consumer::class.java.isAssignableFrom(it.parameterTypes[5])
                        }
                    if (sixArg != null) {
                        sixArg.invoke(helper, 1, true, true, 1, mainHandler, null)
                        true
                    } else {
                        val fiveArg =
                            methods.firstOrNull {
                                it.parameterCount == 5 &&
                                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                                    it.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                                    it.parameterTypes[2] == Boolean::class.javaPrimitiveType &&
                                    Handler::class.java.isAssignableFrom(it.parameterTypes[3]) &&
                                    Consumer::class.java.isAssignableFrom(it.parameterTypes[4])
                            }
                        if (fiveArg != null) {
                            fiveArg.invoke(helper, 1, true, true, mainHandler, null)
                            true
                        } else {
                            false
                        }
                    }
                }
            }.onFailure {
                AppLogger.w("Action", "ScreenshotHelper failed: ${it.message}")
            }.getOrDefault(false)
        if (triggeredByHelper) {
            AppLogger.i("Action", "action -> screenshot (ScreenshotHelper)")
            return
        }
        injectSystemKey(context, KeyEvent.KEYCODE_SYSRQ, "screenshot")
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
            AppLogger.w("Action", "triggerAutomationTask failed: ${it.message}", it)
        }
    }

    private fun triggerShellCommand(
        context: Context,
        commandId: String,
    ) {
        val appContext = context.applicationContext ?: context
        shellIpcExecutor.execute {
            runCatching {
                val uri = Uri.parse("content://${SavedConfigProvider.AUTHORITY}")
                val extras =
                    Bundle().apply {
                        putString(SavedConfigProvider.EXTRA_SHELL_COMMAND_ID, commandId)
                    }
                appContext.contentResolver.call(
                    uri,
                    SavedConfigProvider.METHOD_RUN_SHELL_COMMAND,
                    commandId,
                    extras,
                )
                AppLogger.i("Action", "action -> shellCommand id=$commandId")
            }.onFailure {
                AppLogger.w("Action", "triggerShellCommand failed id=$commandId: ${it.message}", it)
            }
        }
    }

    private fun toggleRecents(context: Context) {
        if (toggleRecentsByStatusBar()) {
            AppLogger.i("Action", "action -> recents")
            return
        }

        injectSystemKey(context, KeyEvent.KEYCODE_APP_SWITCH, "recents")
    }

    private fun toggleRecentsByStatusBar(): Boolean {
        return callStatusBarMethod("toggleRecentApps", "toggleRecents")
    }

    private fun toggleSplitScreen() {
        val token = Binder.clearCallingIdentity()
        try {
            val focused = queryFocusedRootTaskInfo()
            if (callMiuiTaskOrganizerToggleSplit(focused)) {
                AppLogger.i(
                    "Action",
                    "action -> splitScreen (TaskOrganizerController taskId=${focused?.taskId} mode=${focused?.windowingMode})",
                )
                return
            }
            if (callStatusBarInternalToggleSplitScreen()) {
                AppLogger.i("Action", "action -> splitScreen (StatusBarManagerInternal)")
                return
            }
            if (callMiuiSoScToggleSplit()) {
                AppLogger.i("Action", "action -> splitScreen (MiuiSoScManagerStub)")
                return
            }
            if (callStatusBarMethod("toggleSplitScreen", "splitScreen")) {
                AppLogger.i("Action", "action -> splitScreen (IStatusBarService)")
                return
            }
            AppLogger.w("Action", "splitScreen failed: no supported system_server split entry available")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun callMiuiTaskOrganizerToggleSplit(focused: FocusedTaskSnapshot?): Boolean {
        return runCatching {
            // If HyperOS SoSc split is already active, exit cleanly via MiuiSoScManagerStub.exitSoSc(0).
            val exitedActiveSplit =
                runCatching {
                    val stubClass = loadSystemClass("com.android.server.wm.MiuiSoScManagerStub")
                    val stub = stubClass.getMethod("get").invoke(null) ?: return@runCatching false
                    val isActive =
                        (stubClass.getMethod("isSoScModeActivated").invoke(stub) as? Boolean) == true
                    if (!isActive) return@runCatching false
                    InputInjectionGuard.runIgnoring {
                        stubClass.getMethod("exitSoSc", Int::class.javaPrimitiveType).invoke(stub, 0)
                    }
                    true
                }.getOrDefault(false)
            if (exitedActiveSplit) return true

            val implClass = loadSystemClass("com.android.server.wm.ActivityTaskManagerServiceImpl")
            val impl = implClass.getMethod("getInstance").invoke(null) ?: return false
            val atmService =
                findFieldInHierarchy(impl.javaClass, "mAtmService")?.get(impl)
                    ?: return false
            val organizerController =
                findFieldInHierarchy(atmService.javaClass, "mTaskOrganizerController")?.get(atmService)
                    ?: return false
            val updateMethod =
                organizerController.javaClass.getMethod(
                    "updateSplitSnapTarget",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                )
            val taskId = focused?.taskId ?: -1
            InputInjectionGuard.runIgnoring {
                // direction=0 (top/left primary stage), isExit=true (also dismisses split when already active)
                updateMethod.invoke(organizerController, 0, taskId, taskId, true)
            }
            true
        }.onFailure {
            AppLogger.d("Action", "TaskOrganizerController.updateSplitSnapTarget unavailable: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    private fun findFieldInHierarchy(
        startClass: Class<*>,
        fieldName: String,
    ): java.lang.reflect.Field? {
        var current: Class<*>? = startClass
        while (current != null) {
            val field =
                runCatching {
                    current.getDeclaredField(fieldName).apply { isAccessible = true }
                }.getOrNull()
            if (field != null) return field
            current = current.superclass
        }
        return null
    }

    private fun callStatusBarInternalToggleSplitScreen(): Boolean {
        return runCatching {
            val localServicesClass = loadSystemClass("com.android.server.LocalServices")
            val statusBarInternalClass = loadSystemClass("com.android.server.statusbar.StatusBarManagerInternal")
            val getService = localServicesClass.getMethod("getService", Class::class.java)
            val service = getService.invoke(null, statusBarInternalClass) ?: return false
            val toggleMethod = statusBarInternalClass.getMethod("toggleSplitScreen")
            InputInjectionGuard.runIgnoring {
                toggleMethod.invoke(service)
            }
            true
        }.onFailure {
            AppLogger.w("Action", "StatusBarManagerInternal.toggleSplitScreen failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    private fun callMiuiSoScToggleSplit(): Boolean {
        return runCatching {
            val stubClass = loadSystemClass("com.android.server.wm.MiuiSoScManagerStub")
            val stub = stubClass.getMethod("get").invoke(null) ?: return false
            val toggleMethod = stubClass.getMethod("toggleSplitByGesture", Boolean::class.javaPrimitiveType)
            val handled =
                InputInjectionGuard.runIgnoring {
                    (toggleMethod.invoke(stub, true) as? Boolean) ?: true
                }
            handled
        }.onFailure {
            AppLogger.w("Action", "MiuiSoScManagerStub.toggleSplitByGesture failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    private fun toggleFreeform() {
        val token = Binder.clearCallingIdentity()
        try {
            val focused = queryFocusedRootTaskInfo()
            val isCurrentlyFreeform = focused?.windowingMode == WINDOWING_MODE_FREEFORM
            if (callMiuiFreeformToggle(!isCurrentlyFreeform)) {
                AppLogger.i(
                    "Action",
                    "action -> freeform (HyperOS/MIUI startFreeform=${!isCurrentlyFreeform} prevMode=${focused?.windowingMode})",
                )
                return
            }
            if (focused != null && focused.taskId > 0) {
                val targetMode =
                    if (isCurrentlyFreeform) WINDOWING_MODE_FULLSCREEN else WINDOWING_MODE_FREEFORM
                if (callAospSetTaskWindowingMode(focused.taskId, targetMode)) {
                    AppLogger.i("Action", "action -> freeform (AOSP taskId=${focused.taskId} targetMode=$targetMode)")
                    return
                }
            }
            AppLogger.w("Action", "freeform toggle failed: no supported system_server freeform entry available")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private data class FocusedTaskSnapshot(
        val taskId: Int,
        val windowingMode: Int,
    )

    private fun queryFocusedRootTaskInfo(): FocusedTaskSnapshot? {
        return runCatching {
            val atmBinder = serviceManagerGetService?.invoke(null, "activity_task") ?: return null
            val stubClass = Class.forName("android.app.IActivityTaskManager\$Stub")
            val atm =
                stubClass.getMethod("asInterface", android.os.IBinder::class.java).invoke(null, atmBinder)
                    ?: return null
            val info = atm.javaClass.getMethod("getFocusedRootTaskInfo").invoke(atm) ?: return null
            val taskId =
                runCatching { info.javaClass.getField("taskId").getInt(info) }.getOrDefault(-1)
            val configuration = runCatching { info.javaClass.getField("configuration").get(info) }.getOrNull()
            val windowConfig =
                configuration?.let { cfg ->
                    runCatching { cfg.javaClass.getField("windowConfiguration").get(cfg) }.getOrNull()
                }
            val windowingMode =
                windowConfig?.let { wc ->
                    runCatching { wc.javaClass.getMethod("getWindowingMode").invoke(wc) as? Int }.getOrNull()
                } ?: WINDOWING_MODE_UNDEFINED
            FocusedTaskSnapshot(taskId = taskId, windowingMode = windowingMode)
        }.onFailure {
            AppLogger.d("Action", "queryFocusedRootTaskInfo unavailable: ${it.message}")
        }.getOrNull()
    }

    private fun callMiuiFreeformToggle(startFreeform: Boolean): Boolean {
        return runCatching {
            val implClass = loadSystemClass("com.android.server.wm.ActivityTaskManagerServiceImpl")
            val impl = implClass.getMethod("getInstance").invoke(null) ?: return false
            val toggleMethod =
                implClass.getMethod(
                    "freeFormAndFullScreenToggleByKeyCombination",
                    Boolean::class.javaPrimitiveType,
                )
            InputInjectionGuard.runIgnoring {
                toggleMethod.invoke(impl, startFreeform)
            }
            true
        }.onFailure {
            AppLogger.w("Action", "ActivityTaskManagerServiceImpl freeform toggle failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    private fun callAospSetTaskWindowingMode(
        taskId: Int,
        windowingMode: Int,
    ): Boolean {
        return runCatching {
            val atmBinder = serviceManagerGetService?.invoke(null, "activity_task") ?: return false
            val stubClass = Class.forName("android.app.IActivityTaskManager\$Stub")
            val atm =
                stubClass.getMethod("asInterface", android.os.IBinder::class.java).invoke(null, atmBinder)
                    ?: return false
            val method =
                atm.javaClass.methods.firstOrNull {
                    it.name == "setTaskWindowingMode" && it.parameterCount == 3
                } ?: return false
            InputInjectionGuard.runIgnoring {
                method.invoke(atm, taskId, windowingMode, false)
            }
            true
        }.onFailure {
            AppLogger.d("Action", "IActivityTaskManager.setTaskWindowingMode unavailable: ${it.message}")
        }.getOrDefault(false)
    }

    private const val WINDOWING_MODE_UNDEFINED = 0
    private const val WINDOWING_MODE_FULLSCREEN = 1
    private const val WINDOWING_MODE_FREEFORM = 5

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
            AppLogger.w("Action", "$logName failed: ${t.message}", t)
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
            AppLogger.i("Action", "action -> $actionName")
        } catch (t: Throwable) {
            AppLogger.w("Action", "injectSystemKey failed: ${t.message}", t)
        }
    }
}
