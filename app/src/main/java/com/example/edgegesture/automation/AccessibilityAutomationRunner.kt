package com.example.edgegesture.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.example.edgegesture.AppLanguageManager
import com.example.edgegesture.DebugLog
import com.example.edgegesture.DeviceState
import com.example.edgegesture.EdgeAccessibilityService
import com.example.edgegesture.OverlayMotion
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.ui.utils.t
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * App-process AutoX automation runner backed by [EdgeAccessibilityService].
 * Handles control-tree lookup, popup dismissal, humanized video-feed swipes,
 * check-in text verification, jittered recorded touch playback, and daily alarms.
 */
object AccessibilityAutomationRunner {
    private const val ALARM_ACTION = "com.example.edgegesture.action.AUTOX_ALARM"
    private const val POLL_INTERVAL_MS = 350L
    private const val SLEEP_SLICE_MS = 200L
    private const val APP_LAUNCH_TIMEOUT_MS = 15_000L
    private const val CATCH_UP_COUNTDOWN_SECONDS = 5
    private const val DELAYED_CATCH_UP_THRESHOLD_MS = 60_000L

    private val workerThread by lazy { HandlerThread("AutoXRunner").apply { start() } }
    private val workerHandler by lazy { Handler(workerThread.looper) }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private val interrupted = AtomicBoolean(false)
    private val receiverRegistered = AtomicBoolean(false)
    private val unlockReceiverRegistered = AtomicBoolean(false)
    private val catchUpCountdownActive = AtomicBoolean(false)
    private val catchUpCancelled = AtomicBoolean(false)
    private val pillGeneration = AtomicInteger(0)

    @Volatile var mode: String = "idle"
        private set

    @Volatile var message: String = t("就绪", "Ready")
        private set

    @Volatile var taskName: String = ""
        private set

    val isRunning: Boolean
        get() = running.get()

    @Volatile private var pillView: View? = null

    @Volatile private var pillText: TextView? = null

    @Volatile private var activeService: EdgeAccessibilityService? = null

    private val alarmReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                val service = EdgeAccessibilityService.activeInstance() ?: return
                when (intent.action) {
                    ALARM_ACTION -> workerHandler.post { checkDueScheduledTasks(service) }
                    AutomationTask.ACTION_TRIGGER_AUTOMATION -> {
                        val taskId = intent.getStringExtra(AutomationTask.EXTRA_AUTOMATION_TASK_ID).orEmpty()
                        if (taskId.isBlank()) return
                        workerHandler.post {
                            runCatching {
                                val data = AutomationStore.read(service)
                                val task = AutomationStore.tasks(data).firstOrNull { it.id == taskId } ?: return@post
                                if (!service.isEnhancedEngineActive() || task.requiresAccessibility) {
                                    start(service, task, scheduled = false)
                                }
                            }.onFailure {
                                DebugLog.info("autox trigger failed: ${it.message}")
                            }
                        }
                    }
                }
            }
        }

    private val unlockReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                if (intent.action != Intent.ACTION_USER_PRESENT) return
                val service = EdgeAccessibilityService.activeInstance() ?: return
                workerHandler.post { checkDueScheduledTasks(service, fromUnlock = true) }
            }
        }

    fun registerService(service: EdgeAccessibilityService) {
        if (receiverRegistered.compareAndSet(false, true)) {
            runCatching {
                val filter =
                    IntentFilter().apply {
                        addAction(ALARM_ACTION)
                        addAction(AutomationTask.ACTION_TRIGGER_AUTOMATION)
                    }
                VersionCompat.registerReceiverCompat(
                    service,
                    alarmReceiver,
                    filter,
                    exported = false,
                )
            }.onFailure {
                receiverRegistered.set(false)
                DebugLog.info("autox alarm receiver register failed: ${it.message}")
            }
        }
        if (unlockReceiverRegistered.compareAndSet(false, true)) {
            runCatching {
                VersionCompat.registerReceiverCompat(
                    service,
                    unlockReceiver,
                    IntentFilter(Intent.ACTION_USER_PRESENT),
                    exported = true,
                )
            }.onFailure {
                unlockReceiverRegistered.set(false)
                DebugLog.info("autox unlock receiver register failed: ${it.message}")
            }
        }
        scheduleNextDailyAlarm(service)
    }

    fun unregisterService(service: EdgeAccessibilityService) {
        cancelCatchUpCountdown()
        stop(t("无障碍服务已断开", "Accessibility service disconnected"))
        pillGeneration.incrementAndGet()
        mainHandler.post { hidePillInternal(service, immediate = true) }
        if (activeService === service) {
            activeService = null
        }
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { service.unregisterReceiver(alarmReceiver) }
        }
        if (unlockReceiverRegistered.compareAndSet(true, false)) {
            runCatching { service.unregisterReceiver(unlockReceiver) }
        }
        runCatching {
            val am = service.getSystemService(AlarmManager::class.java)
            am?.cancel(alarmPendingIntent(service))
        }
    }

    private fun cancelCatchUpCountdown() {
        catchUpCancelled.set(true)
        catchUpCountdownActive.set(false)
    }

    private fun alarmPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            1002,
            Intent(ALARM_ACTION).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun scheduleNextDailyAlarm(service: EdgeAccessibilityService) {
        workerHandler.post {
            runCatching {
                val am = service.getSystemService(AlarmManager::class.java) ?: return@post
                val pi = alarmPendingIntent(service)
                am.cancel(pi)
                if (running.get()) return@post
                val data = AutomationStore.read(service)
                val lsposedActive = service.isEnhancedEngineActive()
                val candidates =
                    AutomationStore.tasks(data).filter {
                        it.enabled && it.steps.isNotEmpty() && (!lsposedActive || it.requiresAccessibility)
                    }
                val now = Instant.now()
                val zone = ZoneId.systemDefault()
                val nextAt =
                    candidates
                        .map { it.nextTrigger(now, zone) }
                        .filter { it < Long.MAX_VALUE }
                        .minOrNull() ?: return@post
                runCatching {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pi)
                }.onFailure {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pi)
                }
            }.onFailure {
                DebugLog.info("autox alarm schedule failed: ${it.message}")
            }
        }
    }

    fun checkDueScheduledTasks(
        service: EdgeAccessibilityService,
        fromUnlock: Boolean = false,
    ) {
        if (running.get() || catchUpCountdownActive.get()) return
        runCatching {
            var data = AutomationStore.read(service)
            val lsposedActive = service.isEnhancedEngineActive()
            val now = Instant.now()
            val zone = ZoneId.systemDefault()
            val today = now.atZone(zone).toLocalDate().toString()
            var claimedAnyMissed = false
            for (task in AutomationStore.tasks(data)) {
                if ((!lsposedActive || task.requiresAccessibility) && task.isMissedWithoutCatchUp(now, zone)) {
                    if (AutomationStore.claimDay(service, task.id, today)) {
                        claimedAnyMissed = true
                        AutomationStore.log(
                            service,
                            task.id,
                            task.name,
                            t(
                                "定时 · 锁屏错过定时（未开启解锁补跑）",
                                "Scheduled · Missed while locked (catch-up off)",
                            ),
                        )
                    }
                }
            }
            if (claimedAnyMissed) {
                data = AutomationStore.read(service)
            }
            val due =
                AutomationStore.tasks(data).firstOrNull {
                    it.due(now, zone) && (!lsposedActive || it.requiresAccessibility)
                }
            if (due == null) {
                scheduleNextDailyAlarm(service)
                return
            }
            if (!DeviceState.canRunGestures(service)) {
                val am = service.getSystemService(AlarmManager::class.java)
                am?.setAndAllowWhileIdle(AlarmManager.RTC, System.currentTimeMillis() + 60_000L, alarmPendingIntent(service))
                return
            }
            val scheduledTodayMs =
                now.atZone(zone).toLocalDate()
                    .atTime(due.hour, due.minute)
                    .atZone(zone)
                    .toInstant()
                    .toEpochMilli()
            val isDelayedCatchUp =
                due.catchUpOnUnlock &&
                    (fromUnlock || now.toEpochMilli() - scheduledTodayMs >= DELAYED_CATCH_UP_THRESHOLD_MS)
            if (isDelayedCatchUp) {
                startCatchUpCountdown(service, due, today)
            } else if (AutomationStore.claimDay(service, due.id, today)) {
                start(service, due, scheduled = true)
            } else {
                scheduleNextDailyAlarm(service)
            }
        }.onFailure {
            DebugLog.info("autox due check failed: ${it.message}")
        }
    }

    private fun startCatchUpCountdown(
        service: EdgeAccessibilityService,
        task: AutomationTask,
        day: String,
    ) {
        if (!catchUpCountdownActive.compareAndSet(false, true)) return
        AppLanguageManager.sync(service)
        catchUpCancelled.set(false)
        val countdownToken = pillGeneration.incrementAndGet()
        val initialText =
            t(
                "解锁补跑：${task.name}（${CATCH_UP_COUNTDOWN_SECONDS}s）",
                "Catch-up: ${task.name} (${CATCH_UP_COUNTDOWN_SECONDS}s)",
            )
        showPill(
            service = service,
            token = countdownToken,
            initialText = initialText,
            actionText = t("跳过今天", "Skip"),
            onAction = {
                catchUpCancelled.set(true)
                workerHandler.post {
                    finishCatchUpSkip(service, task, day, countdownToken)
                }
            },
        )
        workerHandler.postDelayed({ tickCatchUpCountdown(service, task, day, countdownToken, CATCH_UP_COUNTDOWN_SECONDS - 1) }, 1_000L)
    }

    private fun finishCatchUpSkip(
        service: EdgeAccessibilityService,
        task: AutomationTask,
        day: String,
        countdownToken: Int,
    ) {
        if (!catchUpCountdownActive.compareAndSet(true, false)) return
        hidePill(service, countdownToken, confirmed = false)
        if (AutomationStore.claimDay(service, task.id, day)) {
            AutomationStore.log(
                service,
                task.id,
                task.name,
                t("定时 · 已跳过今日解锁补跑", "Scheduled · Skipped today's unlock catch-up"),
            )
        }
        scheduleNextDailyAlarm(service)
    }

    private fun tickCatchUpCountdown(
        service: EdgeAccessibilityService,
        task: AutomationTask,
        day: String,
        countdownToken: Int,
        remainingSec: Int,
    ) {
        if (!catchUpCountdownActive.get()) return
        if (catchUpCancelled.get()) {
            finishCatchUpSkip(service, task, day, countdownToken)
            return
        }
        if (running.get() || EdgeAccessibilityService.activeInstance() !== service || countdownToken != pillGeneration.get()) {
            catchUpCountdownActive.set(false)
            return
        }
        if (!DeviceState.canRunGestures(service)) {
            catchUpCountdownActive.set(false)
            hidePill(service, countdownToken, confirmed = false)
            scheduleNextDailyAlarm(service)
            return
        }
        if (remainingSec <= 0) {
            if (!catchUpCountdownActive.compareAndSet(true, false)) return
            hidePill(service, countdownToken, confirmed = false)
            if (AutomationStore.claimDay(service, task.id, day)) {
                start(service, task, scheduled = true)
            } else {
                scheduleNextDailyAlarm(service)
            }
            return
        }
        updateStatus(
            countdownToken,
            t(
                "解锁补跑：${task.name}（${remainingSec}s）",
                "Catch-up: ${task.name} (${remainingSec}s)",
            ),
        )
        workerHandler.postDelayed({ tickCatchUpCountdown(service, task, day, countdownToken, remainingSec - 1) }, 1_000L)
    }

    fun stop(reason: String = t("已停止", "Stopped")) {
        if (!running.get()) return
        interrupted.set(true)
        message = reason
    }

    fun start(
        service: EdgeAccessibilityService,
        task: AutomationTask,
        scheduled: Boolean = false,
    ): Boolean {
        AppLanguageManager.sync(service)
        if (task.steps.isEmpty()) {
            message = t("任务没有可执行步骤", "Task has no steps to run")
            return false
        }
        if (!DeviceState.canRunGestures(service)) {
            message = t("请先解锁并点亮屏幕", "Unlock and wake the screen first")
            return false
        }
        if (!running.compareAndSet(false, true)) {
            return false
        }

        cancelCatchUpCountdown()
        interrupted.set(false)
        val runToken = pillGeneration.incrementAndGet()
        activeService = service
        mode = "running"
        taskName = task.name
        message = t("正在启动 ${task.name}…", "Launching ${task.name}…")
        service.setEdgeOverlaysSuspended(true)
        showPill(service, runToken, message)

        workerHandler.post {
            var verifiedText: String? = null
            var resultMessage = t("执行完成", "Completed")
            var failed = false
            try {
                val bounds = VersionCompat.getScreenBounds(service.getSystemService(WindowManager::class.java))
                val screenW = bounds.width().coerceAtLeast(100)
                val screenH = bounds.height().coerceAtLeast(100)
                val density = service.resources.displayMetrics.density
                val jitterPx = task.jitterDp.coerceIn(0, 24) * density

                if (task.hasTargetApp) {
                    val launchIntent =
                        Intent(Intent.ACTION_MAIN)
                            .addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(ComponentName(task.packageName, task.activityName))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    service.startActivity(launchIntent)

                    if (!waitForPackage(service, task.packageName, APP_LAUNCH_TIMEOUT_MS)) {
                        throw IllegalStateException(t("等待目标应用打开超时", "Timed out waiting for target app"))
                    }
                    sleepInterruptible(service, 900L)
                } else {
                    val currentPkg =
                        runCatching {
                            val root = service.rootInActiveWindow
                            try {
                                root?.packageName?.toString()
                            } finally {
                                @Suppress("DEPRECATION")
                                runCatching { root?.recycle() }
                            }
                        }.getOrNull()
                    if (currentPkg == service.packageName) {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    }
                    sleepInterruptible(service, 650L)
                }

                val totalLoops = task.repeatCount.coerceIn(1, 200)
                for (loop in 1..totalLoops) {
                    if (interrupted.get()) break
                    val loopPrefix = if (totalLoops > 1) t("第 $loop/$totalLoops 轮 · ", "Loop $loop/$totalLoops · ") else ""
                    for ((index, step) in task.steps.withIndex()) {
                        checkAbort(service)
                        val stepLabel =
                            t(
                                "${loopPrefix}步骤 ${index + 1}/${task.steps.size}：${step.label}",
                                "${loopPrefix}Step ${index + 1}/${task.steps.size}: ${step.label}",
                            )
                        updateStatus(runToken, stepLabel)

                        if (step.delayMs > 0) {
                            sleepInterruptible(service, step.delayMs)
                        }

                        when (step.kind) {
                            AutomationStep.KIND_TOUCH -> {
                                if (step.points.isNotEmpty()) {
                                    ensureForeground(service, task.packageName)
                                    val screenPoints = HumanizedGestureGenerator.applyJitter(step.points, jitterPx, screenW, screenH)
                                    dispatchPath(service, screenPoints)
                                }
                            }

                            AutomationStep.KIND_FIND_CLICK -> {
                                ensureForeground(service, task.packageName)
                                val match = pollForNode(service, step.targetText, screenW, screenH, step.timeoutMs)
                                if (match != null) {
                                    val dx = (Random.nextFloat() * 2f - 1f) * 4f
                                    val dy = (Random.nextFloat() * 2f - 1f) * 4f
                                    dispatchTap(
                                        service,
                                        (match.centerX + dx).coerceIn(1f, screenW - 1f),
                                        (match.centerY + dy).coerceIn(1f, screenH - 1f),
                                    )
                                    updateStatus(
                                        runToken,
                                        t(
                                            "$stepLabel（已点「${match.matchedText.take(12)}」）",
                                            "$stepLabel (tapped \"${match.matchedText.take(12)}\")",
                                        ),
                                    )
                                } else if (!step.optional) {
                                    throw IllegalStateException(
                                        t("未找到控件：${step.targetText}", "Control not found: ${step.targetText}"),
                                    )
                                }
                            }

                            AutomationStep.KIND_DISMISS_POPUP -> {
                                val keywords = step.targetText.ifBlank { AutomationStep.DEFAULT_POPUP_KEYWORDS }
                                val match = pollForNode(service, keywords, screenW, screenH, step.timeoutMs.coerceAtMost(6_000L))
                                if (match != null) {
                                    dispatchTap(service, match.centerX, match.centerY)
                                    sleepInterruptible(service, 400L)
                                }
                            }

                            AutomationStep.KIND_SWIPE_FEED -> {
                                val totalSwipes = step.repeatCount.coerceIn(1, 500)
                                for (i in 1..totalSwipes) {
                                    checkAbort(service)
                                    ensureForeground(service, task.packageName)
                                    updateStatus(runToken, t("${loopPrefix}刷视频 $i/$totalSwipes", "${loopPrefix}Feed swipe $i/$totalSwipes"))
                                    if (step.dismissPopups) {
                                        val popup = findNodeOnce(service, AutomationStep.DEFAULT_POPUP_KEYWORDS, screenW, screenH)
                                        if (popup != null) {
                                            dispatchTap(service, popup.centerX, popup.centerY)
                                            sleepInterruptible(service, 350L)
                                        }
                                    }
                                    val pathPoints = HumanizedGestureGenerator.generateFeedSwipe(screenW, screenH, step.swipeUp)
                                    dispatchPath(service, pathPoints)
                                    if (i < totalSwipes) {
                                        val waitMs = HumanizedGestureGenerator.nextWaitMs(step.minWaitMs, step.maxWaitMs)
                                        sleepInterruptible(
                                            service,
                                            waitMs,
                                            checkPackage = task.packageName.takeIf { it.isNotBlank() },
                                        )
                                    }
                                }
                            }

                            AutomationStep.KIND_WAIT_TEXT -> {
                                val match = pollForNode(service, step.targetText, screenW, screenH, step.timeoutMs)
                                if (match != null) {
                                    verifiedText = match.matchedText
                                    updateStatus(
                                        runToken,
                                        t("已验证：${match.matchedText.take(18)}", "Verified: ${match.matchedText.take(18)}"),
                                    )
                                } else if (!step.optional) {
                                    throw IllegalStateException(
                                        t("校验失败：未出现 ${step.targetText}", "Verification failed: missing ${step.targetText}"),
                                    )
                                }
                            }

                            AutomationStep.KIND_GLOBAL_ACTION -> {
                                val action =
                                    when (step.targetText) {
                                        "home" -> AccessibilityService.GLOBAL_ACTION_HOME
                                        "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                                        else -> AccessibilityService.GLOBAL_ACTION_BACK
                                    }
                                service.performGlobalAction(action)
                                sleepInterruptible(service, 400L)
                            }
                        }
                    }
                }

                resultMessage =
                    when {
                        interrupted.get() -> message.ifBlank { t("已停止", "Stopped") }
                        verifiedText != null -> t("执行完成 · 已验证：$verifiedText", "Completed · Verified: $verifiedText")
                        totalLoops > 1 -> t("执行完成（共 $totalLoops 轮）", "Completed ($totalLoops loops)")
                        else -> t("执行完成", "Completed")
                    }
            } catch (error: Throwable) {
                failed = true
                resultMessage = error.message ?: t("执行失败", "Execution failed")
                DebugLog.info("autox run error: $resultMessage")
            } finally {
                val prefix = if (scheduled) t("定时 · ", "Scheduled · ") else ""
                runCatching {
                    AutomationStore.log(service, task.id, task.name, prefix + resultMessage)
                }
                message = resultMessage
                mode = "idle"
                taskName = ""
                hidePill(service, runToken, confirmed = !failed && !interrupted.get())
                service.setEdgeOverlaysSuspended(false)
                if (activeService === service) {
                    activeService = null
                }
                running.set(false)
                if (failed) {
                    DebugLog.info("autox finished with failure: $resultMessage")
                }
                scheduleNextDailyAlarm(service)
            }
        }
        return true
    }

    private fun checkAbort(service: EdgeAccessibilityService) {
        if (interrupted.get()) throw IllegalStateException(message.ifBlank { t("已停止", "Stopped") })
        if (!DeviceState.canRunGestures(service)) {
            throw IllegalStateException(t("屏幕已锁定，任务停止", "Screen locked; task stopped"))
        }
    }

    private fun ensureForeground(
        service: EdgeAccessibilityService,
        expectedPackage: String,
    ) {
        if (expectedPackage.isBlank()) return
        val pkg =
            runCatching {
                val root = service.rootInActiveWindow
                try {
                    root?.packageName?.toString()
                } finally {
                    @Suppress("DEPRECATION")
                    runCatching { root?.recycle() }
                }
            }.getOrNull()
        if (pkg != null && pkg != expectedPackage && pkg != service.packageName) {
            throw IllegalStateException(
                t("已离开目标应用（当前：$pkg）", "Left target app (current: $pkg)"),
            )
        }
    }

    private fun waitForPackage(
        service: EdgeAccessibilityService,
        expectedPackage: String,
        timeoutMs: Long,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            checkAbort(service)
            val pkg =
                runCatching {
                    val root = service.rootInActiveWindow
                    try {
                        root?.packageName?.toString()
                    } finally {
                        @Suppress("DEPRECATION")
                        runCatching { root?.recycle() }
                    }
                }.getOrNull()
            if (pkg == expectedPackage) return true
            Thread.sleep(250L)
        }
        return false
    }

    private fun findNodeOnce(
        service: EdgeAccessibilityService,
        keywords: String,
        screenW: Int,
        screenH: Int,
    ): AccessibilityNodeFinder.NodeMatch? {
        return runCatching {
            val root = service.rootInActiveWindow ?: return null
            try {
                AccessibilityNodeFinder.findMatchingNode(root, keywords, screenW, screenH)
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }.getOrNull()
    }

    private fun pollForNode(
        service: EdgeAccessibilityService,
        keywords: String,
        screenW: Int,
        screenH: Int,
        timeoutMs: Long,
    ): AccessibilityNodeFinder.NodeMatch? {
        val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(300L)
        do {
            checkAbort(service)
            findNodeOnce(service, keywords, screenW, screenH)?.let { return it }
            val remaining = deadline - System.currentTimeMillis()
            if (remaining > 0) {
                Thread.sleep(remaining.coerceAtMost(POLL_INTERVAL_MS))
            }
        } while (System.currentTimeMillis() < deadline)
        return null
    }

    private fun sleepInterruptible(
        service: EdgeAccessibilityService,
        durationMs: Long,
        checkPackage: String? = null,
    ) {
        var remaining = durationMs.coerceAtLeast(0L)
        while (remaining > 0L) {
            checkAbort(service)
            if (checkPackage != null) {
                ensureForeground(service, checkPackage)
            }
            val slice = remaining.coerceAtMost(SLEEP_SLICE_MS)
            Thread.sleep(slice)
            remaining -= slice
        }
    }

    private fun dispatchTap(
        service: EdgeAccessibilityService,
        x: Float,
        y: Float,
    ) {
        val tapX = x.coerceAtLeast(1f)
        val tapY = y.coerceAtLeast(1f)
        dispatchPath(
            service,
            listOf(
                HumanizedGestureGenerator.ScreenPoint(tapX, tapY, 0L),
                HumanizedGestureGenerator.ScreenPoint(tapX + 0.2f, tapY + 0.2f, 55L),
            ),
        )
    }

    private fun dispatchPath(
        service: EdgeAccessibilityService,
        points: List<HumanizedGestureGenerator.ScreenPoint>,
    ) {
        if (points.size < 2) return
        val path =
            Path().apply {
                moveTo(points.first().x.coerceAtLeast(1f), points.first().y.coerceAtLeast(1f))
                for (i in 1 until points.size) {
                    lineTo(points[i].x.coerceAtLeast(1f), points[i].y.coerceAtLeast(1f))
                }
            }
        val duration = points.last().timeMs.coerceIn(20L, 30_000L)
        val gesture =
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, duration))
                .build()
        val latch = CountDownLatch(1)
        val dispatched =
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        latch.countDown()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        latch.countDown()
                    }
                },
                null,
            )
        if (!dispatched) {
            throw IllegalStateException(
                t("手势派发失败，请确认无障碍服务正常运行", "Gesture dispatch failed; check Accessibility service"),
            )
        }
        latch.await(duration + 1_500L, TimeUnit.MILLISECONDS)
    }

    private fun updateStatus(
        token: Int,
        text: String,
    ) {
        message = text
        mainHandler.post {
            if (token != pillGeneration.get()) return@post
            pillText?.text = text
        }
    }

    private fun showPill(
        service: EdgeAccessibilityService,
        token: Int,
        initialText: String,
        actionText: String = t("停止", "Stop"),
        onAction: () -> Unit = { stop(t("用户点击停止", "Stopped by user")) },
    ) {
        mainHandler.post {
            if (token != pillGeneration.get()) return@post
            hidePillInternal(service, immediate = true)
            val density = service.resources.displayMetrics.density
            val wm = service.getSystemService(WindowManager::class.java) ?: return@post
            val screenW = VersionCompat.getScreenBounds(wm).width().coerceAtLeast((240 * density).toInt())

            val container =
                LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((14 * density).toInt(), (8 * density).toInt(), (10 * density).toInt(), (8 * density).toInt())
                    background =
                        GradientDrawable().apply {
                            setColor(Color.argb(230, 24, 30, 26))
                            cornerRadius = 24f * density
                            setStroke((1 * density).toInt(), Color.argb(80, 125, 216, 164))
                        }
                }

            val label =
                TextView(service).apply {
                    text = initialText
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = (screenW - (116 * density).toInt()).coerceAtLeast((120 * density).toInt())
                }

            val actionBtn =
                TextView(service).apply {
                    text = actionText
                    setTextColor(Color.rgb(255, 180, 171))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 1
                    setPadding((12 * density).toInt(), (2 * density).toInt(), (4 * density).toInt(), (2 * density).toInt())
                    setOnClickListener {
                        onAction()
                    }
                }

            container.addView(label)
            container.addView(actionBtn)

            val params =
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = (44 * density).toInt()
                    VersionCompat.applyCutoutModeAlways(this)
                }

            runCatching {
                wm.addView(container, params)
                pillView = container
                pillText = label
                OverlayMotion.animateOverlayAppear(container, slideOffsetYPx = -12f * density)
            }.onFailure {
                pillView = null
                pillText = null
                DebugLog.info("autox indicator show failed: ${it.message}")
            }
        }
    }

    private fun hidePill(
        service: EdgeAccessibilityService,
        token: Int,
        confirmed: Boolean = false,
    ) {
        mainHandler.post {
            if (token != pillGeneration.get()) return@post
            hidePillInternal(service, confirmed = confirmed)
        }
    }

    private fun hidePillInternal(
        service: EdgeAccessibilityService,
        confirmed: Boolean = false,
        immediate: Boolean = false,
    ) {
        val v = pillView ?: return
        pillView = null
        pillText = null
        val wm = service.getSystemService(WindowManager::class.java) ?: return
        if (immediate || !v.isAttachedToWindow) {
            v.animate().cancel()
            runCatching { wm.removeView(v) }
            return
        }
        val slideOffset = -12f * service.resources.displayMetrics.density
        OverlayMotion.animateOverlayDismiss(v, confirmed = confirmed, slideOffsetYPx = slideOffset) {
            runCatching { wm.removeView(v) }
        }
    }
}
