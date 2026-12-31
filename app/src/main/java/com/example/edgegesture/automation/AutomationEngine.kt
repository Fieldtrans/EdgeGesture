package com.example.edgegesture.automation

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.Parcel
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import com.example.edgegesture.DebugLog
import com.example.edgegesture.DeviceState
import com.example.edgegesture.HapticEngine
import com.example.edgegesture.InputInjectionGuard
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.ui.utils.t
import org.json.JSONObject
import java.lang.reflect.Method
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** System-side input endpoint. Slow operations run on a dedicated thread, never the input/main thread. */
class AutomationEngine(
    private val context: Context,
    private val ensureInput: () -> Boolean,
) {
    private val handler = Handler(HandlerThread("EdgeAutomation").apply { start() }.looper)
    private val alarm get() = context.getSystemService(AlarmManager::class.java)
    private val alarmListener = AlarmManager.OnAlarmListener { tick() }
    private val alarmAction = "com.example.edgegesture.action.AUTOMATION_ALARM"
    private val alarmReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                receiverContext: Context,
                intent: Intent,
            ) {
                handler.post { tick() }
            }
        }
    private val alarmPendingIntent: PendingIntent? by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        runCatching {
            VersionCompat.registerReceiverCompat(
                context,
                alarmReceiver,
                IntentFilter(alarmAction),
                exported = false,
            )
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(alarmAction).setPackage(context.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }.getOrNull()
    }
    private val interrupted = AtomicBoolean(false)

    @Volatile private var cachedInjectMethod: Method? = null

    @Volatile private var mode = "idle"

    @Volatile private var message = t("就绪", "Ready")

    @Volatile private var taskName = ""

    @Volatile private var stepNumber = 0

    @Volatile private var lastPhysicalTouch = 0L

    @Volatile private var physicalTouchActive = false

    @Volatile private var appUid = -1
    private var volumeRelease = false
    private var volumeUpRelease = false
    private var crosshairTouchTarget = SystemCrosshairOverlay.HitTarget.NONE
    private var crosshairDragLastX = 0f
    private var crosshairDragLastY = 0f

    @Volatile private var useSystemCrosshairHud = false

    @Volatile private var initialShowCrosshair = true

    @Volatile private var lastInjectedBackMs = 0L

    private var lastRecordedBackMs = 0L
    private val touchGate = AutomationTouchGate()

    @Volatile private var generation = 0

    @Volatile private var finishMessageOverride: String? = null

    @Volatile private var excludedRect: IntArray? = null

    @Volatile private var ignoreCurrentStroke = false

    @Volatile private var managedByOverlay = false
    private var active: AutomationTask? = null

    @Volatile private var plans = emptyList<AutomationTask>()
    private val recorded = mutableListOf<AutomationStep>()
    private val points = mutableListOf<TouchPoint>()
    private var touchDown = 0L
    private var lastUp = 0L
    private var recordStart = 0L
    private var injectedDown = 0L
    private var injectedPoint: TouchPoint? = null
    private var pendingStep: AutomationStep? = null
    private var currentLoop = 1
    private var feedSwipeIndex = 0
    private var scheduled = false
    private var lastPageCheck = 0L
    private val reconnect = Runnable { connect() }
    private val indicator =
        AutomationIndicator(context) { token ->
            handler.post {
                if (token == generation) {
                    safely {
                        if (mode != "idle") {
                            finish(t("无法显示录制状态，任务停止", "Unable to show indicator; task stopped"))
                        }
                    }
                }
            }
        }
    private val systemCrosshair =
        SystemCrosshairOverlay(context) { token ->
            handler.post {
                if (token == generation) {
                    safely {
                        if (mode == "recording" || mode == "starting_record") {
                            finish(t("无法显示录制十字浮层，已停止", "Unable to show recorder crosshair overlay; stopped"))
                        }
                    }
                }
            }
        }

    fun needsInputFilter(): Boolean = mode != "idle" || plans.any { it.enabled && it.steps.isNotEmpty() && !it.requiresAccessibility }

    private val binder =
        object : Binder() {
            override fun onTransact(
                code: Int,
                data: Parcel,
                reply: Parcel?,
                flags: Int,
            ): Boolean {
                if (code != AutomationBridge.TRANSACTION) return super.onTransact(code, data, reply, flags)
                check(getCallingUid() == appUid && appUid >= 0) { "Automation caller denied" }
                data.enforceInterface(AutomationBridge.DESCRIPTOR)
                val command = data.readString().orEmpty()
                val id = data.readString().orEmpty()
                val result =
                    if (command == "status") {
                        JSONObject().put("mode", mode).put("message", message).put("task", taskName).put("step", stepNumber)
                    } else if (command == "record_bounds") {
                        excludedRect = parseExcludedRect(id)
                        JSONObject().put("accepted", true)
                    } else {
                        require(
                            command in
                                listOf(
                                    "sync",
                                    "record",
                                    "record_crosshair",
                                    "record_back",
                                    "record_start_manual",
                                    "record_pause",
                                    "record_resume",
                                    "record_cancel",
                                    "run",
                                    "stop",
                                ),
                        )
                        if (command == "stop" || command == "record_cancel") interrupted.set(true)
                        handler.post {
                            safely {
                                when (command) {
                                    "sync" -> {
                                        refresh()
                                        scheduleNext()
                                    }
                                    "record", "record_crosshair", "run" -> {
                                        if (mode != "idle") return@safely
                                        refresh()
                                        val task =
                                            plans.firstOrNull { it.id == id }
                                                ?: error(t("任务已删除", "Task deleted"))
                                        start(
                                            task = task,
                                            recording = command != "run",
                                            isScheduled = false,
                                            showCrosshair = command == "record_crosshair",
                                        )
                                    }
                                    "record_back" -> {
                                        if (mode == "recording") {
                                            recordGlobalActionStep("back", SystemClock.uptimeMillis())
                                        }
                                    }
                                    "record_start_manual" -> {
                                        if (mode != "idle") return@safely
                                        refresh()
                                        val task =
                                            plans.firstOrNull { it.id == id }
                                                ?: error(t("任务已删除", "Task deleted"))
                                        startManualRecording(task)
                                    }
                                    "record_pause" -> {
                                        if (mode == "recording") {
                                            mode = "recording_paused"
                                            points.clear()
                                            message =
                                                t(
                                                    "录制已暂停 · 已录 ${recorded.size} 步",
                                                    "Paused · ${recorded.size} steps recorded",
                                                )
                                        }
                                    }
                                    "record_resume" -> {
                                        if (mode == "recording_paused") {
                                            mode = "recording"
                                            lastUp = SystemClock.uptimeMillis()
                                            message =
                                                t(
                                                    "正在录制 · 已录 ${recorded.size} 步",
                                                    "Recording · ${recorded.size} steps recorded",
                                                )
                                        }
                                    }
                                    "record_cancel" -> {
                                        recorded.clear()
                                        points.clear()
                                        finish(t("已取消录制", "Recording cancelled"))
                                    }
                                    "stop" ->
                                        finish(
                                            if (mode == "recording" || mode == "recording_paused") {
                                                t("录制已保存", "Recording saved")
                                            } else {
                                                t("已停止", "Stopped")
                                            },
                                        )
                                }
                            }
                        }
                        JSONObject().put("accepted", true)
                    }
                reply?.writeNoException()
                reply?.writeString(result.toString())
                return true
            }
        }

    fun connect() {
        handler.post {
            handler.removeCallbacks(reconnect)
            try {
                appUid = context.packageManager.getApplicationInfo(AutomationBridge.APP, 0).uid
                val result = AutomationBridge.provider(context, "auto_connect", binder = binder)
                plans = AutomationStore.tasks(JSONObject(requireNotNull(result.getString("json"))))
                if (claimMissedTasks(Instant.now(), ZoneId.systemDefault())) {
                    refresh()
                }
                scheduleNext()
            } catch (failure: Throwable) {
                DebugLog.info("automation connect deferred: ${failure.message}")
                handler.postDelayed(reconnect, 30_000)
            }
        }
    }

    fun triggerById(taskId: String) {
        if (taskId.isBlank()) return
        handler.post {
            safely {
                if (mode != "idle") return@safely
                refresh()
                val task = plans.firstOrNull { it.id == taskId } ?: return@safely
                if (task.steps.isEmpty() || task.requiresAccessibility) return@safely
                start(task, recording = false, isScheduled = false)
            }
        }
    }

    fun onScreenOff() {
        interrupted.set(true)
        handler.post { safely { if (mode != "idle") finish(t("屏幕已锁定，任务停止", "Screen locked; task stopped")) } }
    }

    fun onInputUnavailable() {
        interrupted.set(true)
        physicalTouchActive = false
        lastPhysicalTouch = SystemClock.uptimeMillis()
        handler.post { safely { if (mode != "idle") finish(t("输入通道被其他服务接管", "Input filter claimed by another service")) } }
    }

    /** null: edge engine; false: pass through; true: consume. No Binder/disk work here. */
    fun filter(event: InputEvent): Boolean? {
        val currentMode = mode
        if (event is KeyEvent && event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (event.action == KeyEvent.ACTION_UP && volumeUpRelease) {
                volumeUpRelease = false
                return true
            }
            if (currentMode == "recording" && useSystemCrosshairHud && systemCrosshair.isShowing && systemCrosshair.crosshairVisible) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    volumeUpRelease = true
                    if (event.repeatCount == 0) {
                        val token = generation
                        handler.post { if (token == generation) safely { triggerCrosshairSimulatedTap(token) } }
                    }
                }
                return true
            }
        }
        if (event is KeyEvent && event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_UP && volumeRelease) {
                volumeRelease = false
                return true
            }
            if (currentMode != "idle") {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    volumeRelease = true
                    if (event.repeatCount == 0) {
                        interrupted.set(true)
                        handler.post {
                            safely {
                                finish(
                                    if (mode == "recording" || mode == "recording_paused") {
                                        t("录制已保存", "Recording saved")
                                    } else {
                                        t("已停止", "Stopped")
                                    },
                                )
                            }
                        }
                    }
                }
                return true
            }
        }
        if (event is KeyEvent && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (currentMode == "recording" && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val now = SystemClock.uptimeMillis()
                if (now - lastInjectedBackMs > 350L) {
                    val token = generation
                    val eventTime = event.eventTime
                    handler.post { if (token == generation) safely { recordGlobalActionStep("back", eventTime) } }
                }
            }
            return if (currentMode != "idle") false else null
        }
        if (event !is MotionEvent || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return null
        if (InputInjectionGuard.isInjected(event)) return false
        lastPhysicalTouch = SystemClock.uptimeMillis()
        if (event.actionMasked == MotionEvent.ACTION_DOWN) physicalTouchActive = true
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) physicalTouchActive = false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (currentMode == "playing" || currentMode == "starting_run") {
                interrupted.set(true)
                handler.post { safely { finish(t("检测到手动触摸，回放停止", "Manual touch detected; playback stopped")) } }
            }
        }
        if (currentMode == "recording") {
            if (useSystemCrosshairHud && systemCrosshair.isShowing) {
                if (handleCrosshairOverlayMotion(event)) {
                    return true
                }
            }
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                if (isPointInsideRect(excludedRect, event.rawX, event.rawY)) {
                    ignoreCurrentStroke = true
                    return false
                }
                ignoreCurrentStroke = false
            }
            if (ignoreCurrentStroke) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    ignoreCurrentStroke = false
                }
                return false
            }
            if (useSystemCrosshairHud && systemCrosshair.isShowing && systemCrosshair.crosshairVisible) {
                val touching = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL
                systemCrosshair.followLiveTouch(event.rawX, event.rawY, touching)
            }
            if (action == MotionEvent.ACTION_DOWN ||
                action == MotionEvent.ACTION_MOVE ||
                action == MotionEvent.ACTION_UP ||
                action == MotionEvent.ACTION_CANCEL ||
                action == MotionEvent.ACTION_POINTER_DOWN
            ) {
                val token = generation
                val count = event.pointerCount
                val time = event.eventTime
                val x = event.rawX
                val y = event.rawY
                handler.post { if (token == generation) safely { record(action, count, time, x, y) } }
            }
        }
        return if (touchGate.forward(event.actionMasked, currentMode != "idle")) false else null
    }

    private fun refresh() {
        plans = AutomationStore.tasks(JSONObject(requireNotNull(AutomationBridge.provider(context, "auto_read").getString("json"))))
    }

    private fun cancelAlarms() {
        alarm.cancel(alarmListener)
        alarmPendingIntent?.let { alarm.cancel(it) }
    }

    private fun scheduleExactAlarm(
        type: Int,
        at: Long,
        tag: String,
    ) {
        val pi = alarmPendingIntent
        if (pi != null && type == AlarmManager.RTC_WAKEUP) {
            runCatching {
                alarm.setExactAndAllowWhileIdle(type, at, pi)
            }.onFailure {
                alarm.setExact(type, at, tag, alarmListener, handler)
            }
        } else {
            alarm.setExact(type, at, tag, alarmListener, handler)
        }
    }

    private fun scheduleNext() {
        cancelAlarms()
        if (mode != "idle") return
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val at =
            plans.filter { it.enabled && it.steps.isNotEmpty() && !it.requiresAccessibility }
                .map { it.nextTrigger(now, zone) }
                .filter { it < Long.MAX_VALUE }
                .minOrNull() ?: return
        scheduleExactAlarm(AlarmManager.RTC_WAKEUP, at, "EdgeGesture automation")
    }

    private fun claimMissedTasks(
        now: Instant,
        zone: ZoneId,
    ): Boolean {
        val day = now.atZone(zone).toLocalDate().toString()
        var changed = false
        for (task in plans) {
            if (!task.requiresAccessibility && task.isMissedWithoutCatchUp(now, zone)) {
                val claimed =
                    AutomationBridge.provider(
                        context,
                        "auto_claim",
                        JSONObject().put("id", task.id).put("day", day),
                    ).getBoolean("claimed")
                if (claimed) {
                    changed = true
                    runCatching {
                        AutomationBridge.provider(
                            context,
                            "auto_log",
                            JSONObject()
                                .put("id", task.id)
                                .put("name", task.name)
                                .put(
                                    "message",
                                    t(
                                        "定时 · 锁屏错过定时（未开启解锁补跑）",
                                        "Scheduled · Missed while locked (catch-up off)",
                                    ),
                                ),
                        )
                    }.onFailure { DebugLog.info("automation missed log: ${it.message}") }
                }
            }
        }
        return changed
    }

    private fun tick() {
        safely {
            refresh()
            if (mode != "idle") return@safely
            val now = Instant.now()
            val zone = ZoneId.systemDefault()
            if (claimMissedTasks(now, zone)) {
                refresh()
            }
            val due = plans.firstOrNull { it.due(now, zone) && !it.requiresAccessibility }
            if (due == null) {
                scheduleNext()
                return@safely
            }
            if (!ownerActive() || !DeviceState.canRunGestures(context) ||
                physicalTouchActive || SystemClock.uptimeMillis() - lastPhysicalTouch < 30_000
            ) {
                message = t("计划等待解锁及 30 秒无触摸", "Waiting for unlock and 30s idle")
                // Pending checks should not wake a sleeping phone every minute. Unlock also reconnects.
                scheduleExactAlarm(AlarmManager.RTC, System.currentTimeMillis() + 60_000, "EdgeGesture pending")
                return@safely
            }
            val day = now.atZone(zone).toLocalDate().toString()
            val claimed =
                AutomationBridge.provider(
                    context,
                    "auto_claim",
                    JSONObject().put("id", due.id).put("day", day),
                ).getBoolean("claimed")
            if (claimed) {
                start(due, false, true)
            } else {
                refresh()
                scheduleNext()
            }
        }
    }

    private fun dimensions(): Triple<Int, Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        val bounds = VersionCompat.getScreenBounds(wm)
        @Suppress("DEPRECATION")
        return Triple(bounds.width(), bounds.height(), wm.defaultDisplay.rotation)
    }

    private fun foreground(): String? {
        val manager = context.getSystemService(ActivityManager::class.java)
        @Suppress("DEPRECATION")
        return manager.getRunningTasks(1).firstOrNull()?.topActivity?.packageName
    }

    // Tasks belong to the owner profile. Never replay into another user's session.
    private fun ownerActive(): Boolean =
        runCatching {
            ActivityManager::class.java.getMethod("getCurrentUser").invoke(null) == 0
        }.getOrDefault(false)

    private fun start(
        task: AutomationTask,
        recording: Boolean,
        isScheduled: Boolean,
        showCrosshair: Boolean = true,
    ) {
        active = task
        taskName = task.name
        scheduled = isScheduled
        check(ownerActive()) { t("自动化仅支持机主用户", "Automation requires owner profile") }
        check(DeviceState.canRunGestures(context)) { t("请解锁并点亮屏幕后操作", "Unlock and wake the screen first") }
        if (isScheduled) {
            check(!physicalTouchActive && SystemClock.uptimeMillis() - lastPhysicalTouch >= 30_000) {
                t("检测到手动操作，已取消本次计划", "Manual touch detected; schedule cancelled")
            }
        }
        if (task.hasTargetApp) {
            check(task.packageName != AutomationBridge.APP) { t("请选择其他应用作为目标", "Choose a different target app") }
        }
        check(ensureInput()) {
            t("输入通道不可用，请检查其他无障碍服务后重试", "Input filter unavailable; check other services")
        }
        if (!recording) {
            check(task.steps.isNotEmpty()) { t("请先录制操作", "Record steps first") }
            check(!task.requiresAccessibility) {
                t(
                    "此任务包含控件识别步骤，请使用无障碍 AutoX 引擎运行",
                    "Task uses UI lookup steps; enable Accessibility AutoX engine",
                )
            }
        }
        val component =
            if (task.hasTargetApp) {
                ComponentName(task.packageName, task.activityName).also {
                    val info = context.packageManager.getActivityInfo(it, 0)
                    check(info.exported && info.enabled) { t("目标应用入口不可用", "Target app entry is unavailable") }
                }
            } else {
                null
            }
        val (w, h, r) = dimensions()
        if (!recording && task.hasRecordedTouches) {
            check(w == task.width && h == task.height && r == task.rotation) {
                t("请恢复录制时的分辨率和屏幕方向", "Restore the recording resolution and orientation")
            }
        }
        generation++
        interrupted.set(false)
        managedByOverlay = false
        useSystemCrosshairHud = recording
        initialShowCrosshair = showCrosshair
        ignoreCurrentStroke = false
        crosshairTouchTarget = SystemCrosshairOverlay.HitTarget.NONE
        lastRecordedBackMs = 0L
        active = if (recording || !task.hasRecordedTouches) task.copy(width = w, height = h, rotation = r) else task
        currentLoop = 1
        feedSwipeIndex = 0
        taskName = task.name
        scheduled = isScheduled
        mode = if (recording) "starting_record" else "starting_run"
        message =
            if (component != null) {
                t("准备打开 ${task.name}，音量下键停止", "Launching ${task.name}, Vol- to stop")
            } else {
                t("准备在当前界面执行，音量下键停止", "Preparing on current screen, Vol- to stop")
            }
        val token = generation
        if (!recording || component != null) {
            indicator.show(token) { message }
        }
        stepNumber = 0
        recorded.clear()
        points.clear()
        cancelAlarms()
        if (component != null) {
            later(token, if (recording) 450L else 1_200L) {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
                )
                waitForApp(token, recording, SystemClock.uptimeMillis() + 15_000)
            }
        } else {
            leaveSelfIfForeground()
            later(token, if (recording) 350L else 700L) {
                if (recording) {
                    enterUnifiedRecordingMode(token)
                } else {
                    mode = "playing"
                    message = t("正在回放 · 触摸屏幕或音量下键停止", "Playing · Touch or Vol- to stop")
                    lastPageCheck = 0
                    playStep(token, 0)
                }
            }
        }
        later(token, 600_000) { finish(t("达到 10 分钟时限，任务停止", "Reached 10-minute limit; stopped")) }
    }

    private fun enterUnifiedRecordingMode(token: Int) {
        if (token != generation) return
        val task = active ?: return
        indicator.hide()
        mode = "recording"
        recordStart = SystemClock.uptimeMillis()
        lastUp = recordStart
        message =
            if (useSystemCrosshairHud) {
                t("手势实录中（已叠加十字）· 音量+点击 · 音量-保存", "Live Recording + Crosshair · Vol+ tap · Vol- save")
            } else {
                t("正在录制 · 音量下键保存", "Recording · Vol- to save")
            }
        if (useSystemCrosshairHud) {
            systemCrosshair.show(token, task.width, task.height, showCrosshair = initialShowCrosshair)
            HapticEngine.perform(context, HapticEngine.HapticCue.GESTURE_START)
        }
    }

    private fun leaveSelfIfForeground() {
        if (foreground() == AutomationBridge.APP) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }

    private fun handleCrosshairOverlayMotion(event: MotionEvent): Boolean {
        val x = event.rawX
        val y = event.rawY
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = systemCrosshair.hitTest(x, y)
                crosshairTouchTarget = hit
                crosshairDragLastX = x
                crosshairDragLastY = y
                when (hit) {
                    SystemCrosshairOverlay.HitTarget.NONE -> false
                    SystemCrosshairOverlay.HitTarget.RETICLE -> {
                        systemCrosshair.setDraggingReticle(true)
                        systemCrosshair.updateAimPoint(x, y)
                        true
                    }
                    SystemCrosshairOverlay.HitTarget.BAR_HEADER -> true
                    else -> {
                        systemCrosshair.setPressedTarget(hit)
                        true
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                when (crosshairTouchTarget) {
                    SystemCrosshairOverlay.HitTarget.NONE -> false
                    SystemCrosshairOverlay.HitTarget.RETICLE -> {
                        systemCrosshair.updateAimPoint(x, y)
                        true
                    }
                    SystemCrosshairOverlay.HitTarget.BAR_HEADER -> {
                        val dx = x - crosshairDragLastX
                        val dy = y - crosshairDragLastY
                        crosshairDragLastX = x
                        crosshairDragLastY = y
                        systemCrosshair.moveBarBy(dx, dy)
                        true
                    }
                    else -> {
                        val stillInside = systemCrosshair.hitTest(x, y) == crosshairTouchTarget
                        systemCrosshair.setPressedTarget(if (stillInside) crosshairTouchTarget else SystemCrosshairOverlay.HitTarget.NONE)
                        true
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val activeTarget = crosshairTouchTarget
                crosshairTouchTarget = SystemCrosshairOverlay.HitTarget.NONE
                if (activeTarget == SystemCrosshairOverlay.HitTarget.NONE) return false
                systemCrosshair.setPressedTarget(SystemCrosshairOverlay.HitTarget.NONE)
                if (activeTarget == SystemCrosshairOverlay.HitTarget.RETICLE) {
                    systemCrosshair.setDraggingReticle(false)
                    return true
                }
                if (event.actionMasked == MotionEvent.ACTION_UP && systemCrosshair.hitTest(x, y) == activeTarget) {
                    val token = generation
                    when (activeTarget) {
                        SystemCrosshairOverlay.HitTarget.BTN_SIM_TAP ->
                            handler.post { if (token == generation) safely { triggerCrosshairSimulatedTap(token) } }
                        SystemCrosshairOverlay.HitTarget.BTN_BACK ->
                            handler.post { if (token == generation) safely { triggerRecordedGlobalAction(token, "back") } }
                        SystemCrosshairOverlay.HitTarget.BTN_TOGGLE_CROSSHAIR -> {
                            val nextVisible = !systemCrosshair.crosshairVisible
                            systemCrosshair.setCrosshairVisible(nextVisible)
                            HapticEngine.perform(context, HapticEngine.HapticCue.THRESHOLD_TICK)
                        }
                        SystemCrosshairOverlay.HitTarget.BTN_UNDO ->
                            handler.post { if (token == generation) safely { undoLastRecordedStep() } }
                        SystemCrosshairOverlay.HitTarget.BTN_SAVE ->
                            handler.post { if (token == generation) safely { finish(t("录制已保存", "Recording saved")) } }
                        SystemCrosshairOverlay.HitTarget.BTN_CANCEL -> {
                            interrupted.set(true)
                            handler.post {
                                safely {
                                    recorded.clear()
                                    finish(t("已取消录制", "Recording cancelled"))
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                true
            }

            else -> crosshairTouchTarget != SystemCrosshairOverlay.HitTarget.NONE
        }
    }

    private fun undoLastRecordedStep() {
        if (mode != "recording") return
        if (recorded.isNotEmpty()) {
            recorded.removeAt(recorded.lastIndex)
            stepNumber = recorded.size
            if (useSystemCrosshairHud && systemCrosshair.isShowing) {
                systemCrosshair.updateRecordedCount(recorded.size, t("已撤销", "Undone"))
            }
            message = t("已录制 ${recorded.size} 步 · 音量下键保存", "Recorded ${recorded.size} steps · Vol- to save")
            HapticEngine.perform(context, HapticEngine.HapticCue.CANCEL)
        }
    }

    private fun recordGlobalActionStep(
        action: String,
        eventTimeMs: Long,
    ): Boolean {
        if (mode != "recording") return false
        val task = active ?: return false
        val now = SystemClock.uptimeMillis()
        if (action == "back" && now - lastRecordedBackMs < BACK_DEDUP_WINDOW_MS) {
            return false
        }
        val baseTime = if (eventTimeMs > 0L) eventTimeMs else now
        val delayMs = (baseTime - lastUp).coerceIn(0L, 60_000L)
        val step =
            AutomationStep(
                delayMs = delayMs,
                kind = AutomationStep.KIND_GLOBAL_ACTION,
                targetText = action,
            )
        val merged = task.steps + recorded + step
        if (merged.size > 100 || task.copy(steps = merged).toJson().toString().length > 60_000) {
            finish(t("步骤容量已满，已保存之前步骤", "Step capacity full; saved prior steps"))
            return false
        }
        recorded.add(step)
        stepNumber = recorded.size
        lastUp = now
        if (action == "back") lastRecordedBackMs = now
        message = t("已录制 ${recorded.size} 步（${step.label}）· 音量下键保存", "Recorded ${recorded.size} (${step.label}) · Vol- to save")
        if (useSystemCrosshairHud && systemCrosshair.isShowing) {
            systemCrosshair.updateRecordedCount(recorded.size, step.label)
        }
        HapticEngine.perform(context, HapticEngine.HapticCue.THRESHOLD_TICK)
        if (recorded.size >= 100) {
            finish(t("已达到 100 步，录制已保存", "Reached 100 steps; recording saved"))
        }
        return true
    }

    private fun triggerRecordedGlobalAction(
        token: Int,
        action: String,
    ) {
        if (mode != "recording" || token != generation) return
        val now = SystemClock.uptimeMillis()
        if (!recordGlobalActionStep(action, now)) return
        val keyCode =
            when (action) {
                "home" -> KeyEvent.KEYCODE_HOME
                "recents" -> KeyEvent.KEYCODE_APP_SWITCH
                else -> KeyEvent.KEYCODE_BACK
            }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            lastInjectedBackMs = now
        }
        HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)
        injectKey(keyCode)
    }

    private fun triggerCrosshairSimulatedTap(token: Int) {
        if (mode != "recording" || token != generation) return
        if (useSystemCrosshairHud && !systemCrosshair.crosshairVisible) {
            systemCrosshair.setCrosshairVisible(true)
            return
        }
        val task = active ?: return
        val (w, h, _) = dimensions()
        val x = systemCrosshair.aimX.coerceIn(1f, (w - 1).coerceAtLeast(1).toFloat())
        val y = systemCrosshair.aimY.coerceIn(1f, (h - 1).coerceAtLeast(1).toFloat())
        val nx = (x / w.coerceAtLeast(1)).coerceIn(0f, 1f)
        val ny = (y / h.coerceAtLeast(1)).coerceIn(0f, 1f)
        val now = SystemClock.uptimeMillis()
        val delayMs = if (recorded.isEmpty()) 800L else (now - lastUp).coerceIn(300L, 60_000L)
        val step =
            AutomationStep(
                delayMs = delayMs,
                points = listOf(TouchPoint(nx, ny, 0L), TouchPoint(nx, ny, 60L)),
                kind = AutomationStep.KIND_TOUCH,
            )
        val merged = task.steps + recorded + step
        if (merged.size > 100 || task.copy(steps = merged).toJson().toString().length > 60_000) {
            finish(t("步骤容量已满，已保存之前步骤", "Step capacity full; saved prior steps"))
            return
        }
        recorded.add(step)
        stepNumber = recorded.size
        lastUp = now
        message = t("已录制 ${recorded.size} 步（模拟点击）· 音量下键保存", "Recorded ${recorded.size} (Sim Tap) · Vol- to save")
        systemCrosshair.triggerClickPulse(x, y, recorded.size, t("模拟点击", "Sim Tap"))
        HapticEngine.perform(context, HapticEngine.HapticCue.ACTION_CONFIRM)

        // Dispatch a real simulated tap at the crosshair coordinate so the target app responds immediately.
        val tapPoint = TouchPoint(nx, ny, 0L)
        injectedDown = now
        InputInjectionGuard.registerTap(injectedDown)
        inject(task, tapPoint, MotionEvent.ACTION_DOWN, injectedDown)
        injectedPoint = tapPoint
        later(token, 52L) {
            if (mode == "recording") {
                inject(task, tapPoint, MotionEvent.ACTION_UP, SystemClock.uptimeMillis().coerceAtLeast(injectedDown))
                injectedPoint = null
            }
        }
    }

    private fun startManualRecording(task: AutomationTask) {
        active = task
        taskName = task.name
        scheduled = false
        check(ownerActive()) { t("自动化仅支持机主用户", "Automation requires owner profile") }
        check(DeviceState.canRunGestures(context)) { t("请解锁并点亮屏幕后操作", "Unlock and wake the screen first") }
        if (task.hasTargetApp) {
            check(task.packageName != AutomationBridge.APP) { t("请选择其他应用作为目标", "Choose a different target app") }
        }
        check(ensureInput()) {
            t("输入通道不可用，请检查其他无障碍服务后重试", "Input filter unavailable; check other services")
        }
        val component =
            if (task.hasTargetApp) {
                ComponentName(task.packageName, task.activityName).also {
                    val info = context.packageManager.getActivityInfo(it, 0)
                    check(info.exported && info.enabled) { t("目标应用入口不可用", "Target app entry is unavailable") }
                }
            } else {
                null
            }
        val (w, h, r) = dimensions()
        generation++
        interrupted.set(false)
        managedByOverlay = true
        useSystemCrosshairHud = false
        ignoreCurrentStroke = false
        lastRecordedBackMs = 0L
        active = task.copy(width = w, height = h, rotation = r)
        currentLoop = 1
        feedSwipeIndex = 0
        taskName = task.name
        stepNumber = 0
        recorded.clear()
        points.clear()
        cancelAlarms()
        val token = generation
        if (component == null || foreground() == task.packageName) {
            if (component == null) leaveSelfIfForeground()
            mode = "recording"
            recordStart = SystemClock.uptimeMillis()
            lastUp = recordStart
            message = t("正在录制 · 0 步", "Recording · 0 steps")
        } else {
            mode = "starting_record"
            message = t("正在打开 ${task.name}…", "Opening ${task.name}…")
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            )
            waitForApp(token, recording = true, SystemClock.uptimeMillis() + 15_000)
        }
        later(token, 600_000) { finish(t("达到 10 分钟时限，任务停止", "Reached 10-minute limit; stopped")) }
    }

    private fun waitForApp(
        token: Int,
        recording: Boolean,
        deadline: Long,
    ) {
        if (foreground() != active?.packageName) {
            check(SystemClock.uptimeMillis() < deadline) { t("无法打开目标应用", "Unable to open target app") }
            later(token, 300) { waitForApp(token, recording, deadline) }
            return
        }
        later(token, if (recording && useSystemCrosshairHud) 450L else 1_000L) {
            if (recording) {
                if (useSystemCrosshairHud) {
                    enterUnifiedRecordingMode(token)
                } else {
                    mode = "recording"
                    message = t("正在录制 · 音量下键保存", "Recording · Vol- to save")
                    recordStart = SystemClock.uptimeMillis()
                    lastUp = recordStart
                }
            } else {
                mode = "playing"
                message = t("正在回放 · 触摸屏幕或音量下键停止", "Playing · Touch or Vol- to stop")
                lastPageCheck = 0
                playStep(token, 0)
            }
        }
    }

    private fun record(
        action: Int,
        count: Int,
        time: Long,
        x: Float,
        y: Float,
    ) {
        if (mode != "recording") return
        val task = active ?: return
        if (count > 1) {
            finish(t("不支持多指录制，已保存之前的步骤", "Multi-touch not supported; saved prior steps"))
            return
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            points.clear()
            return
        }
        if (action == MotionEvent.ACTION_DOWN) {
            if (task.hasTargetApp && foreground() != task.packageName) {
                finish(t("已离开目标应用，录制结束", "Left target app; recording stopped"))
                return
            }
            check(dimensions() == Triple(task.width, task.height, task.rotation)) {
                t("屏幕方向改变，录制停止", "Orientation changed; recording stopped")
            }
            touchDown = time
            points.clear()
        }
        if (action != MotionEvent.ACTION_DOWN && points.isEmpty()) return
        val lastTimeMs = points.lastOrNull()?.timeMs ?: 0L
        val elapsedMs = if (action == MotionEvent.ACTION_DOWN) 0L else (time - touchDown).coerceAtLeast(lastTimeMs)
        val point = TouchPoint((x / task.width).coerceIn(0f, 1f), (y / task.height).coerceIn(0f, 1f), elapsedMs)
        if (point.timeMs > 30_000 || points.size >= 255) {
            points.clear()
            finish(t("单次触摸过长，已保存之前步骤", "Touch too long; saved prior steps"))
            return
        }
        if (action != MotionEvent.ACTION_MOVE || points.isEmpty() || point.timeMs - points.last().timeMs >= 24) points.add(point)
        if (action == MotionEvent.ACTION_UP) {
            val capturedPoints = points.toList()
            points.clear()
            val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
            if (isEdgeBackSwipe(capturedPoints, task.width, task.height, density)) {
                recordGlobalActionStep("back", touchDown)
                lastUp = time
                return
            }
            if (!task.hasTargetApp || foreground() == task.packageName) {
                val step = AutomationStep((touchDown - lastUp).coerceIn(0, 60_000), capturedPoints)
                val merged = task.steps + recorded + step
                // Bound the recording before crossing Binder, and preserve all prior complete steps.
                if (merged.size > 100 || task.copy(steps = merged).toJson().toString().length > 60_000) {
                    finish(t("轨迹容量已满，已保存之前步骤", "Recording full; saved prior steps"))
                    return
                }
                recorded.add(step)
                stepNumber = recorded.size
                message = t("已录制 ${recorded.size} 步（${step.label}）· 音量下键保存", "Recorded ${recorded.size} (${step.label}) · Vol- to save")
                if (useSystemCrosshairHud && systemCrosshair.isShowing) {
                    val isSwipe =
                        capturedPoints.any {
                            abs(it.x - capturedPoints.first().x) > 0.015f ||
                                abs(it.y - capturedPoints.first().y) > 0.015f
                        }
                    if (!isSwipe) {
                        systemCrosshair.triggerClickPulse(x, y, recorded.size, step.label)
                    } else {
                        systemCrosshair.updateRecordedCount(recorded.size, step.label)
                    }
                }
            }
            lastUp = time
            if (recorded.size >= 100) finish(t("已达到 100 步，录制已保存", "Reached 100 steps; recording saved"))
        }
    }

    private fun playStep(
        token: Int,
        index: Int,
    ) {
        val task = active ?: return
        if (index == task.steps.size) {
            val totalLoops = task.repeatCount.coerceIn(1, 200)
            if (currentLoop < totalLoops) {
                currentLoop++
                feedSwipeIndex = 0
                message =
                    t(
                        "正在回放第 $currentLoop/$totalLoops 轮 · 触摸或音量下键停止",
                        "Playing loop $currentLoop/$totalLoops · Touch or Vol- to stop",
                    )
                playStep(token, 0)
                return
            }
            finish(
                if (totalLoops > 1) {
                    t("回放完成（共 $totalLoops 轮）", "Playback completed ($totalLoops loops)")
                } else {
                    t("回放完成（未验证签到结果）", "Playback completed (unverified)")
                },
            )
            return
        }
        stepNumber = index + 1
        val step = task.steps[index]
        later(token, step.delayMs) {
            verifyPage(task)
            if (step.kind == AutomationStep.KIND_GLOBAL_ACTION) {
                val keyCode =
                    when (step.targetText) {
                        "home" -> KeyEvent.KEYCODE_HOME
                        "recents" -> KeyEvent.KEYCODE_APP_SWITCH
                        else -> KeyEvent.KEYCODE_BACK
                    }
                injectKey(keyCode)
                later(token, 350L) { playStep(token, index + 1) }
                return@later
            }
            if (step.kind == AutomationStep.KIND_SWIPE_FEED) {
                playFeedSwipe(token, index, step, 0)
                return@later
            }
            if (step.points.isEmpty()) {
                playStep(token, index + 1)
            } else {
                lastPageCheck = SystemClock.uptimeMillis()
                injectedDown = lastPageCheck
                InputInjectionGuard.registerTap(injectedDown)
                val jitterPx = task.jitterDp.coerceIn(0, 24) * context.resources.displayMetrics.density
                val jittered =
                    if (jitterPx > 0f && task.width > 0 && task.height > 0) {
                        HumanizedGestureGenerator.applyJitter(step.points, jitterPx, task.width, task.height)
                            .map { TouchPoint((it.x / task.width).coerceIn(0f, 1f), (it.y / task.height).coerceIn(0f, 1f), it.timeMs) }
                    } else {
                        step.points
                    }
                pendingStep = step.copy(points = jittered)
                playPoint(token, index, 0)
            }
        }
    }

    private fun playFeedSwipe(
        token: Int,
        stepIndex: Int,
        step: AutomationStep,
        swipeIndex: Int,
    ) {
        val task = active ?: return
        val total = step.repeatCount.coerceIn(1, 500)
        if (swipeIndex >= total) {
            playStep(token, stepIndex + 1)
            return
        }
        verifyPage(task)
        feedSwipeIndex = swipeIndex + 1
        message =
            t(
                "刷视频 $feedSwipeIndex/$total · 触摸或音量下键停止",
                "Feed swipe $feedSwipeIndex/$total · Touch or Vol- to stop",
            )
        val swipePoints =
            HumanizedGestureGenerator.generateFeedSwipe(task.width, task.height, step.swipeUp)
                .map { TouchPoint((it.x / task.width).coerceIn(0f, 1f), (it.y / task.height).coerceIn(0f, 1f), it.timeMs) }
        val syntheticStep = step.copy(points = swipePoints)
        lastPageCheck = SystemClock.uptimeMillis()
        injectedDown = lastPageCheck
        InputInjectionGuard.registerTap(injectedDown)
        pendingStep = syntheticStep
        playPoint(token, stepIndex, 0, nextOverride = {
            if (swipeIndex + 1 < total) {
                val waitMs = HumanizedGestureGenerator.nextWaitMs(step.minWaitMs, step.maxWaitMs)
                later(token, waitMs) { playFeedSwipe(token, stepIndex, step, swipeIndex + 1) }
            } else {
                playStep(token, stepIndex + 1)
            }
        })
    }

    private fun playPoint(
        token: Int,
        stepIndex: Int,
        index: Int,
        nextOverride: (() -> Unit)? = null,
    ) {
        val task = active ?: return
        val step = pendingStep ?: return
        if (index > 0 && SystemClock.uptimeMillis() - lastPageCheck >= 200) {
            verifyPage(task)
            lastPageCheck = SystemClock.uptimeMillis()
        }
        val point = step.points[index]
        val action =
            when (index) {
                0 -> MotionEvent.ACTION_DOWN
                step.points.lastIndex -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
        val eventTime = if (index == 0) injectedDown else SystemClock.uptimeMillis().coerceAtLeast(injectedDown)
        inject(task, point, action, eventTime)
        injectedPoint = if (action == MotionEvent.ACTION_UP) null else point
        if (index == step.points.lastIndex) {
            pendingStep = null
            if (nextOverride != null) nextOverride() else playStep(token, stepIndex + 1)
        } else {
            later(token, (injectedDown + step.points[index + 1].timeMs - SystemClock.uptimeMillis()).coerceAtLeast(1)) {
                playPoint(token, stepIndex, index + 1, nextOverride)
            }
        }
    }

    private fun verifyPage(task: AutomationTask) {
        check(!interrupted.get()) { t("回放已中止", "Playback stopped") }
        check(ownerActive()) { t("用户已切换", "User switched") }
        check(DeviceState.canRunGestures(context)) { t("屏幕已锁定", "Screen locked") }
        check(dimensions() == Triple(task.width, task.height, task.rotation)) {
            t("屏幕方向或分辨率改变", "Orientation or resolution changed")
        }
        if (task.hasTargetApp) {
            check(foreground() == task.packageName) { t("已离开目标应用，回放停止", "Left target app; playback stopped") }
        }
    }

    private fun inject(
        task: AutomationTask,
        point: TouchPoint,
        action: Int,
        eventTime: Long = SystemClock.uptimeMillis().coerceAtLeast(injectedDown),
    ) {
        val properties =
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        val coords =
            MotionEvent.PointerCoords().apply {
                x = point.x * task.width
                y = point.y * task.height
                pressure = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 1f
                size = 0.05f
            }
        val event =
            MotionEvent.obtain(
                injectedDown, eventTime, action, 1, arrayOf(properties), arrayOf(coords),
                0, 0, 1f, 1f, InputInjectionGuard.INJECTED_DEVICE_ID, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
        try {
            val manager = context.getSystemService(Context.INPUT_SERVICE)
            val method =
                cachedInjectMethod ?: manager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
                    .also { cachedInjectMethod = it }
            check(method.invoke(manager, event, 0) != false) { t("输入注入失败", "Input injection failed") }
        } finally {
            event.recycle()
        }
    }

    private fun injectKey(keyCode: Int) {
        val manager = context.getSystemService(Context.INPUT_SERVICE)
        val method =
            cachedInjectMethod ?: manager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
                .also { cachedInjectMethod = it }
        val now = SystemClock.uptimeMillis()
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            val keyEvent =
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
                check(method.invoke(manager, keyEvent, 0) != false) { t("按键注入失败", "Key injection failed") }
            }
        }
    }

    private fun finish(reason: String) {
        if (mode == "idle" && active == null) return
        val task = active
        val wasRecording = mode == "recording" || mode == "recording_paused"
        val wasScheduled = scheduled
        val wasOverlayManaged = managedByOverlay
        val hadSystemCrosshair = useSystemCrosshairHud
        generation++
        mode = "idle"
        message = reason
        finishMessageOverride = null
        taskName = ""
        stepNumber = 0
        scheduled = false
        excludedRect = null
        ignoreCurrentStroke = false
        crosshairTouchTarget = SystemCrosshairOverlay.HitTarget.NONE
        managedByOverlay = false
        useSystemCrosshairHud = false
        if (systemCrosshair.isShowing) {
            systemCrosshair.hide(confirmed = wasRecording && recorded.isNotEmpty())
        }
        if (!wasOverlayManaged) {
            indicator.hide()
        }
        active = null
        points.clear()
        if (task != null) {
            injectedPoint?.let { runCatching { inject(task, it, MotionEvent.ACTION_CANCEL) } }
            injectedPoint = null
            pendingStep = null
            if (wasRecording && recorded.isNotEmpty()) {
                val finalSteps =
                    if (hadSystemCrosshair || wasOverlayManaged) {
                        (task.steps + recorded).take(100)
                    } else {
                        recorded.toList()
                    }
                runCatching {
                    AutomationBridge.provider(context, "auto_record", task.copy(steps = finalSteps, enabled = false).toJson())
                }.onFailure {
                    message = t("录制保存失败：${it.message}", "Failed to save recording: ${it.message}")
                    finishMessageOverride = message
                }
            } else if (wasRecording) {
                message = t("没有完整步骤，原录制已保留", "No complete steps; previous recording kept")
                finishMessageOverride = message
            }
            recorded.clear()
            runCatching {
                AutomationBridge.provider(
                    context,
                    "auto_log",
                    JSONObject().put("id", task.id).put("name", task.name)
                        .put("message", (if (wasScheduled) t("定时 · ", "Scheduled · ") else "") + message),
                )
            }.onFailure { DebugLog.info("automation log: ${it.message}") }
        }
        refresh()
        scheduleNext()
    }

    private fun later(
        token: Int,
        delay: Long,
        block: () -> Unit,
    ) {
        handler.postDelayed({ if (token == generation && !interrupted.get()) safely(block) }, delay)
    }

    private fun safely(block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            val reason = error.message ?: t("执行失败", "Execution failed")
            DebugLog.info("automation: $reason")
            val wasIdle = mode == "idle" && active == null
            runCatching { finish(reason) }.onFailure {
                val preserved = finishMessageOverride ?: if (wasIdle) reason else message
                mode = "idle"
                active = null
                taskName = ""
                stepNumber = 0
                scheduled = false
                message = preserved
                // Provider restart or storage errors must not permanently lose the scheduler.
                handler.removeCallbacks(reconnect)
                handler.postDelayed(reconnect, 30_000)
            }
        }
    }

    companion object {
        private const val BACK_DEDUP_WINDOW_MS = 450L

        internal fun isEdgeBackSwipe(
            points: List<TouchPoint>,
            screenW: Int,
            screenH: Int,
            density: Float,
        ): Boolean {
            if (points.size < 2 || screenW <= 0 || screenH <= 0) return false
            val first = points.first()
            val last = points.last()
            val durationMs = last.timeMs - first.timeMs
            if (durationMs !in 10L..850L) return false
            val d = density.coerceAtLeast(1f)
            val edgeInsetPx = 20f * d
            val minHorizontalPx = 44f * d
            val startX = first.x * screenW
            val endX = last.x * screenW
            val dx = endX - startX
            val dy = (last.y - first.y) * screenH
            val fromLeftEdge = startX <= edgeInsetPx && dx >= minHorizontalPx
            val fromRightEdge = startX >= screenW - edgeInsetPx && dx <= -minHorizontalPx
            return (fromLeftEdge || fromRightEdge) && abs(dx) >= abs(dy) * 1.5f
        }

        internal fun parseExcludedRect(raw: String): IntArray? {
            if (raw.isBlank()) return null
            val parts = raw.split(',')
            if (parts.size != 4) return null
            val left = parts[0].trim().toIntOrNull() ?: return null
            val top = parts[1].trim().toIntOrNull() ?: return null
            val right = parts[2].trim().toIntOrNull() ?: return null
            val bottom = parts[3].trim().toIntOrNull() ?: return null
            if (right <= left || bottom <= top) return null
            return intArrayOf(left, top, right, bottom)
        }

        internal fun isPointInsideRect(
            rect: IntArray?,
            x: Float,
            y: Float,
        ): Boolean =
            rect != null &&
                rect.size == 4 &&
                x >= rect[0] && x <= rect[2] &&
                y >= rect[1] && y <= rect[3]
    }
}
