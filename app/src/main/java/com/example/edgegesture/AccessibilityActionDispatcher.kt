package com.example.edgegesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.ui.utils.t
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicLong

object AccessibilityActionDispatcher {
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val scrollGeneration = AtomicLong(0L)
    private val scrollLock = Any()
    private val pendingScrollRunnables = mutableListOf<Runnable>()

    fun cancelActiveScroll() {
        scrollGeneration.incrementAndGet()
        clearPendingScrollRunnables()
    }

    private fun clearPendingScrollRunnables() {
        val toRemove =
            synchronized(scrollLock) {
                pendingScrollRunnables.toList().also { pendingScrollRunnables.clear() }
            }
        toRemove.forEach { mainHandler.removeCallbacks(it) }
    }

    private fun scheduleScroll(
        delayMs: Long,
        runGen: Long,
        block: () -> Unit,
    ) {
        lateinit var runnable: Runnable
        runnable =
            Runnable {
                synchronized(scrollLock) {
                    pendingScrollRunnables.remove(runnable)
                }
                if (scrollGeneration.get() != runGen) return@Runnable
                block()
            }
        synchronized(scrollLock) {
            if (scrollGeneration.get() != runGen) return
            pendingScrollRunnables.add(runnable)
        }
        mainHandler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
    }

    fun tap(
        service: AccessibilityService,
        x: Float,
        y: Float,
        durationMs: Long = TAP_DURATION_MS,
        onFinished: (() -> Unit)? = null,
    ) {
        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility tap ignored because device is locked or screen is off")
            onFinished?.invoke()
            return
        }

        val tapX = x.coerceAtLeast(1f)
        val tapY = y.coerceAtLeast(1f)
        val path =
            Path().apply {
                moveTo(tapX, tapY)
                lineTo(tapX + TAP_MOVE_EPSILON_PX, tapY + TAP_MOVE_EPSILON_PX)
            }
        val gesture =
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
                .build()
        val ok =
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        DebugLog.info("accessibility tap completed x=$tapX y=$tapY")
                        onFinished?.invoke()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        DebugLog.info("accessibility tap cancelled x=$tapX y=$tapY")
                        onFinished?.invoke()
                    }
                },
                null,
            )
        DebugLog.info("accessibility tap dispatched x=$tapX y=$tapY result=$ok")
        if (!ok) {
            onFinished?.invoke()
        }
    }

    fun perform(
        service: AccessibilityService,
        edge: EdgeGestureDetector.Edge,
        zone: String,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
    ) {
        val action = RuntimeGestureConfig.actionFor(edge, zone, gesture)
        DebugLog.info("accessibility dispatch edge=$edge zone=$zone gesture=$gesture action=$action")
        performAction(
            service = service,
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
        service: AccessibilityService,
        action: String,
        edge: EdgeGestureDetector.Edge,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
        showFeedbackPulse: Boolean = true,
    ) {
        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility gesture ignored because device is locked or screen is off")
            return
        }

        when {
            action == GestureConfig.ACTION_BACK -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_BACK,
                    "back",
                )
            }

            action == GestureConfig.ACTION_HOME -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_HOME,
                    "home",
                )
            }

            action == GestureConfig.ACTION_RECENTS -> {
                if (!tryAcquireRecentsSlot()) {
                    DebugLog.info("accessibility recents ignored due to cooldown")
                    return
                }
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_RECENTS,
                    "recents",
                )
            }

            action == GestureConfig.ACTION_LAST_APP -> {
                if (!tryAcquireRecentsSlot()) {
                    DebugLog.info("accessibility last app ignored due to cooldown")
                    return
                }
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerLastApp(service)
            }

            action == GestureConfig.ACTION_NOTIFICATIONS -> expandNotifications(service)

            action == GestureConfig.ACTION_QUICK_SETTINGS -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS,
                    "quickSettings",
                )
            }

            action == GestureConfig.ACTION_SCREENSHOT -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    runGlobalAction(
                        service,
                        AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT,
                        "screenshot",
                    )
                } else {
                    showUnsupportedToast(service, t("当前系统版本不支持截屏", "Screenshot requires Android 9+"))
                }
            }

            action == GestureConfig.ACTION_LOCK_SCREEN -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    runGlobalAction(
                        service,
                        AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN,
                        "lockScreen",
                    )
                } else {
                    showUnsupportedToast(service, t("当前系统版本不支持锁屏", "Lock screen requires Android 9+"))
                }
            }

            action == GestureConfig.ACTION_SPLIT_SCREEN -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN,
                    "splitScreen",
                )
            }

            action == GestureConfig.ACTION_FREEFORM -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                showUnsupportedToast(
                    service,
                    t(
                        "切换小窗需在 LSPosed 增强模式下使用",
                        "Small Window toggle requires LSPosed Enhanced mode",
                    ),
                )
            }

            action == GestureConfig.ACTION_SCROLL_TO_TOP -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerScroll(service, ScrollActionEngine.Direction.TOP)
            }

            action == GestureConfig.ACTION_SCROLL_TO_BOTTOM -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerScroll(service, ScrollActionEngine.Direction.BOTTOM)
            }

            action == GestureConfig.ACTION_OPEN_AUTOMATION -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                openAutomation(service)
            }

            isAppAction(action) -> {
                val pkg = extractAppPackage(action) ?: return
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                launchApp(service, pkg)
            }

            GestureConfig.isAutomationTaskAction(action) -> {
                val taskId = action.removePrefix(GestureConfig.ACTION_AUTOMATION_PREFIX)
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                triggerAutomationTask(service, taskId)
            }

            GestureConfig.isShellCommandAction(action) -> {
                val cmdId = GestureConfig.extractShellCommandId(action) ?: return
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                ShellCommandExecutor.executeByIdAsync(service, cmdId)
            }

            action == GestureConfig.ACTION_ONE_HAND_TAP ->
                DebugLog.info(
                    "accessibility one-hand tap deferred to pointer layer",
                )

            else -> {
                DebugLog.info("accessibility no action mapped")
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
                EdgeFeedbackOverlay.showDoubleTapPulse(service, edge, x, y, useAccessibilityLayer = true)
            } else if (gesture != GestureConfig.GESTURE_LONG_PRESS) {
                EdgeFeedbackOverlay.showEdgeActionPulse(service, edge, x, y, useAccessibilityLayer = true)
            }
        }
    }

    private fun launchApp(
        service: AccessibilityService,
        packageName: String,
    ) {
        runCatching {
            val launchIntent =
                service.packageManager.getLaunchIntentForPackage(packageName)
                    ?: error("no launch intent for $packageName")
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            service.startActivity(launchIntent)
            DebugLog.info("accessibility action -> launchApp $packageName")
        }.onFailure {
            DebugLog.info("accessibility launchApp failed pkg=$packageName: ${it.message}")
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

    private fun triggerLastApp(service: AccessibilityService) {
        runGlobalAction(service, AccessibilityService.GLOBAL_ACTION_RECENTS, "lastApp:pulse1")
        mainHandler.postDelayed({
            if (!DeviceState.canRunGestures(service)) return@postDelayed
            lastRecentsTriggerMs = SystemClock.uptimeMillis()
            runGlobalAction(service, AccessibilityService.GLOBAL_ACTION_RECENTS, "lastApp:pulse2")
        }, LAST_APP_SECOND_PULSE_DELAY_MS)
    }

    private fun openAutomation(service: AccessibilityService) {
        runCatching {
            val intent =
                Intent()
                    .setClassName(APP_PACKAGE, AUTOMATION_ACTIVITY)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            service.startActivity(intent)
        }.onFailure {
            DebugLog.info("accessibility openAutomation failed: ${it.message}")
        }
    }

    private fun triggerAutomationTask(
        service: AccessibilityService,
        taskId: String,
    ) {
        runCatching {
            val intent =
                Intent(GestureConfig.ACTION_TRIGGER_AUTOMATION)
                    .setPackage(APP_PACKAGE)
                    .putExtra(GestureConfig.EXTRA_AUTOMATION_TASK_ID, taskId)
            service.sendBroadcast(intent)
        }.onFailure {
            DebugLog.info("accessibility triggerAutomationTask failed: ${it.message}")
        }
    }

    private fun showUnsupportedToast(
        service: AccessibilityService,
        message: String,
    ) {
        runCatching {
            Toast.makeText(service, message, Toast.LENGTH_SHORT).show()
        }
    }

    fun performNativeBackFallback(service: AccessibilityService) {
        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility native back fallback ignored because device is locked or screen is off")
            return
        }
        HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
        runGlobalAction(
            service,
            AccessibilityService.GLOBAL_ACTION_BACK,
            "nativeBackFallback",
        )
    }

    fun expandNotifications(service: AccessibilityService) {
        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility notifications ignored because device is locked or screen is off")
            return
        }
        HapticEngine.perform(service, HapticEngine.HapticCue.HOTSPOT_ENTER)
        runGlobalAction(
            service,
            AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
            "notifications",
        )
    }

    private fun triggerScroll(
        service: AccessibilityService,
        direction: ScrollActionEngine.Direction,
    ) {
        val runGen = scrollGeneration.incrementAndGet()
        clearPendingScrollRunnables()

        val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val bounds = VersionCompat.getScreenBounds(windowManager)
        val screenW = bounds.width().toFloat().coerceAtLeast(100f)
        val screenH = bounds.height().toFloat().coerceAtLeast(100f)
        val density = service.resources.displayMetrics.density.coerceAtLeast(1f)

        scheduleScroll(ScrollActionEngine.INITIAL_SETTLE_DELAY_MS, runGen) {
            if (!DeviceState.canRunGestures(service)) return@scheduleScroll
            performAccessibilityScrollStep(
                service = service,
                direction = direction,
                screenW = screenW,
                screenH = screenH,
                density = density,
                runGen = runGen,
                stepIndex = 0,
            )
        }
    }

    private fun performAccessibilityScrollStep(
        service: AccessibilityService,
        direction: ScrollActionEngine.Direction,
        screenW: Float,
        screenH: Float,
        density: Float,
        runGen: Long,
        stepIndex: Int,
    ) {
        if (scrollGeneration.get() != runGen || !DeviceState.canRunGestures(service)) return

        val root = resolveActiveAppRoot(service)
        if (root == null) {
            if (stepIndex == 0) {
                dispatchAccessibilityFlings(service, direction, screenW, screenH, density, runGen)
            }
            return
        }

        val retainedNodes = mutableListOf<AccessibilityNodeInfo>()
        val candidates = mutableListOf<ScrollActionEngine.ScrollNodeCandidate>()
        val candidateNodes = HashMap<Int, AccessibilityNodeInfo>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        val rect = Rect()
        var visited = 0
        var nextId = 0

        try {
            queue.add(root to 0)
            while (queue.isNotEmpty() && visited < MAX_SCROLL_SCAN_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++

                val visible = runCatching { node.isVisibleToUser }.getOrDefault(false)
                val scrollable = visible && runCatching { node.isScrollable }.getOrDefault(false)
                if (scrollable && runCatching { node.getBoundsInScreen(rect) }.isSuccess && !rect.isEmpty) {
                    val actions = runCatching { node.actionList }.getOrNull().orEmpty()
                    val supportsBackward =
                        actions.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD }
                    val supportsForward =
                        actions.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }
                    if (supportsBackward || supportsForward) {
                        val id = nextId++
                        candidates.add(
                            ScrollActionEngine.ScrollNodeCandidate(
                                id = id,
                                left = rect.left,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom,
                                supportsForward = supportsForward,
                                supportsBackward = supportsBackward,
                            ),
                        )
                        candidateNodes[id] = node
                    }
                }

                if (depth < MAX_SCROLL_SCAN_DEPTH) {
                    val childCount = runCatching { node.childCount }.getOrDefault(0)
                    for (i in 0 until childCount) {
                        if (visited + queue.size >= MAX_SCROLL_SCAN_NODES) break
                        val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                        retainedNodes.add(child)
                        queue.add(child to (depth + 1))
                    }
                }
            }

            when (val selection = ScrollActionEngine.selectScrollCandidate(candidates, direction, screenW, screenH)) {
                ScrollActionEngine.ScrollNodeSelection.AlreadyAtBoundary -> {
                    DebugLog.info("accessibility scroll already at boundary dir=$direction step=$stepIndex")
                }

                ScrollActionEngine.ScrollNodeSelection.NoneFound -> {
                    if (stepIndex == 0) {
                        dispatchAccessibilityFlings(service, direction, screenW, screenH, density, runGen)
                    }
                }

                is ScrollActionEngine.ScrollNodeSelection.Scrollable -> {
                    val target = candidateNodes[selection.candidateId]
                    val actionId =
                        if (direction == ScrollActionEngine.Direction.TOP) {
                            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        } else {
                            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        }
                    val ok = target?.let { runCatching { it.performAction(actionId) }.getOrDefault(false) } == true
                    if (ok) {
                        if (stepIndex + 1 < ScrollActionEngine.ACCESSIBILITY_NODE_MAX_STEPS) {
                            scheduleScroll(ScrollActionEngine.ACCESSIBILITY_NODE_STEP_INTERVAL_MS, runGen) {
                                performAccessibilityScrollStep(
                                    service = service,
                                    direction = direction,
                                    screenW = screenW,
                                    screenH = screenH,
                                    density = density,
                                    runGen = runGen,
                                    stepIndex = stepIndex + 1,
                                )
                            }
                        }
                    } else if (stepIndex == 0) {
                        dispatchAccessibilityFlings(service, direction, screenW, screenH, density, runGen)
                    }
                }
            }
        } finally {
            @Suppress("DEPRECATION")
            retainedNodes.forEach { node -> runCatching { node.recycle() } }
            @Suppress("DEPRECATION")
            runCatching { root.recycle() }
        }
    }

    private fun resolveActiveAppRoot(service: AccessibilityService): AccessibilityNodeInfo? {
        val active = runCatching { service.rootInActiveWindow }.getOrNull()
        if (active != null) {
            return active
        }

        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        val appWindow =
            windows
                .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
                .sortedByDescending { it.layer }
                .firstOrNull { window ->
                    val root = runCatching { window.root }.getOrNull() ?: return@firstOrNull false
                    @Suppress("DEPRECATION")
                    runCatching { root.recycle() }
                    true
                }
        return runCatching { appWindow?.root }.getOrNull()
    }

    private fun dispatchAccessibilityFlings(
        service: AccessibilityService,
        direction: ScrollActionEngine.Direction,
        screenW: Float,
        screenH: Float,
        density: Float,
        runGen: Long,
    ) {
        val spec =
            ScrollActionEngine.computeFlingSpec(
                direction = direction,
                screenWidth = screenW,
                screenHeight = screenH,
                density = density,
                forAccessibilityGesture = true,
            )
        DebugLog.info(
            "accessibility scroll fling fallback dir=$direction y=${spec.startY.toInt()}->${spec.endY.toInt()}",
        )
        for (i in 0 until spec.repeatCount) {
            val delay = i * spec.intervalMs
            scheduleScroll(delay, runGen) {
                if (!DeviceState.canRunGestures(service)) return@scheduleScroll
                val path =
                    Path().apply {
                        moveTo(spec.x, spec.startY)
                        lineTo(spec.x, spec.endY)
                    }
                val gesture =
                    GestureDescription.Builder()
                        .addStroke(GestureDescription.StrokeDescription(path, 0L, spec.durationMs))
                        .build()
                runCatching {
                    service.dispatchGesture(gesture, null, null)
                }
            }
        }
    }

    private fun runGlobalAction(
        service: AccessibilityService,
        action: Int,
        actionName: String,
    ) {
        val ok = service.performGlobalAction(action)
        DebugLog.info("accessibility action -> $actionName result=$ok")
    }

    @Volatile private var lastRecentsTriggerMs: Long = -1L

    private const val APP_PACKAGE = "com.example.edgegesture"
    private const val AUTOMATION_ACTIVITY = "com.example.edgegesture.automation.AutomationActivity"
    private const val LAST_APP_SECOND_PULSE_DELAY_MS = 185L
    private const val RECENTS_COOLDOWN_MS = 350L
    private const val TAP_DURATION_MS = 45L
    private const val TAP_MOVE_EPSILON_PX = 0.1f
    private const val MAX_SCROLL_SCAN_NODES = 250
    private const val MAX_SCROLL_SCAN_DEPTH = 28
}
