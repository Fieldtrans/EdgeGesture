package com.example.edgegesture.automation

import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.edgegesture.AppLanguageManager
import com.example.edgegesture.DebugLog
import com.example.edgegesture.EdgeAccessibilityService
import com.example.edgegesture.HapticEngine
import com.example.edgegesture.OverlayMotion
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.ui.utils.t
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal sealed class RecordedMarker {
    abstract val id: Int

    data class TapMarker(
        override val id: Int,
        var x: Float,
        var y: Float,
        val delayMs: Long = 800L,
    ) : RecordedMarker()

    data class SwipeMarker(
        override val id: Int,
        var startX: Float,
        var startY: Float,
        var endX: Float,
        var endY: Float,
        val durationMs: Long = 340L,
        val delayMs: Long = 800L,
    ) : RecordedMarker()

    data class FindTextMarker(
        override val id: Int,
        var x: Float,
        var y: Float,
        val targetText: String,
        val delayMs: Long = 600L,
    ) : RecordedMarker()
}

internal fun buildStepsFromMarkers(
    markers: List<RecordedMarker>,
    screenW: Int,
    screenH: Int,
): List<AutomationStep> {
    if (screenW <= 0 || screenH <= 0) return emptyList()
    return markers.mapNotNull { marker ->
        when (marker) {
            is RecordedMarker.TapMarker -> {
                val nx = (marker.x / screenW).coerceIn(0f, 1f)
                val ny = (marker.y / screenH).coerceIn(0f, 1f)
                AutomationStep(
                    delayMs = marker.delayMs.coerceIn(0L, 60_000L),
                    points = listOf(TouchPoint(nx, ny, 0L), TouchPoint(nx, ny, 60L)),
                    kind = AutomationStep.KIND_TOUCH,
                )
            }

            is RecordedMarker.SwipeMarker -> {
                val duration = marker.durationMs.coerceIn(80L, 30_000L)
                val sx = marker.startX
                val sy = marker.startY
                val ex = marker.endX
                val ey = marker.endY
                val dx = ex - sx
                val dy = ey - sy
                val length = hypot(dx, dy).coerceAtLeast(1f)
                // Gentle perpendicular arc offset (~3% of distance, capped at 18px) for natural swipe path.
                val curveOffset = (length * 0.03f).coerceAtMost(18f)
                val cx = (sx + ex) * 0.5f - (dy / length) * curveOffset
                val cy = (sy + ey) * 0.5f + (dx / length) * curveOffset

                val segments = 9
                var prevTime = 0L
                val points =
                    (0..segments).map { i ->
                        val t = i.toFloat() / segments
                        val oneMinusT = 1f - t
                        val bx = oneMinusT * oneMinusT * sx + 2f * oneMinusT * t * cx + t * t * ex
                        val by = oneMinusT * oneMinusT * sy + 2f * oneMinusT * t * cy + t * t * ey
                        val rawTime = if (i == 0) 0L else (t * duration).toLong().coerceAtLeast(prevTime)
                        prevTime = rawTime
                        val nx = (bx / screenW).coerceIn(0f, 1f)
                        val ny = (by / screenH).coerceIn(0f, 1f)
                        TouchPoint(nx, ny, rawTime)
                    }
                AutomationStep(
                    delayMs = marker.delayMs.coerceIn(0L, 60_000L),
                    points = points,
                    kind = AutomationStep.KIND_TOUCH,
                )
            }

            is RecordedMarker.FindTextMarker -> {
                val clean = marker.targetText.trim().take(200)
                if (clean.isEmpty()) {
                    null
                } else {
                    AutomationStep(
                        delayMs = marker.delayMs.coerceIn(0L, 60_000L),
                        kind = AutomationStep.KIND_FIND_CLICK,
                        targetText = clean,
                        timeoutMs = 8_000L,
                    )
                }
            }
        }
    }
}

/**
 * Unified A + B floating recorder overlay running in the App process over [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY].
 * - Option A (Accessibility-only & LSPosed): draggable Tap badge, Swipe start→end pair with curved arrow canvas, and Pick-Text reticle.
 * - Option B (when LSPosed is active): manual Start / Pause / Resume / Save / Cancel controls wired to [AutomationEngine] with excluded bar bounds.
 */
object AutomationRecorderOverlay {
    private val COLOR_BG = Color.argb(235, 24, 30, 26)
    private val COLOR_STROKE = Color.argb(95, 125, 216, 164)
    private val COLOR_START = Color.rgb(125, 216, 164) // Sage green
    private val COLOR_END = Color.rgb(166, 204, 223) // Sky blue
    private val COLOR_TEXT_PICK = Color.rgb(244, 201, 122) // Amber
    private val COLOR_TEXT_PICK_RING = Color.argb(145, 244, 201, 122)
    private val COLOR_ERROR = Color.rgb(255, 180, 171) // Soft red
    private val COLOR_BTN_BG = Color.argb(46, 255, 255, 255)
    private val COLOR_BTN_PRIMARY_BG = Color.argb(72, 125, 216, 164)
    private val COLOR_MUTED = Color.argb(180, 223, 228, 223)

    private const val HANDLE_SIZE_DP = 44f
    private const val STATUS_POLL_MS = 400L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ipcThread by lazy { HandlerThread("RecorderOverlayIPC").apply { start() } }
    private val ipcHandler by lazy { Handler(ipcThread.looper) }
    private val sessionLock = Any()

    @Volatile var isActive: Boolean = false
        private set

    @Volatile var statusText: String = ""
        private set

    @Volatile private var activeSession: RecorderSession? = null

    fun start(
        service: EdgeAccessibilityService,
        task: AutomationTask,
        lsposedConnected: Boolean,
        onFinished: (() -> Unit)? = null,
    ): Boolean {
        val session =
            synchronized(sessionLock) {
                if (isActive || AccessibilityAutomationRunner.isRunning) return false
                AppLanguageManager.sync(service)
                RecorderSession(service, task, lsposedConnected, onFinished).also {
                    activeSession = it
                    isActive = true
                    statusText = t("标点准备中…", "Preparing overlay…")
                }
            }
        mainHandler.post { session.show() }
        return true
    }

    fun cancel(reason: String = t("已取消", "Cancelled")) {
        mainHandler.post {
            activeSession?.cancelSession(reason)
        }
    }

    fun onConfigurationChanged(service: EdgeAccessibilityService) {
        if (!isActive) return
        mainHandler.post {
            val session = activeSession ?: return@post
            session.cancelSession(t("屏幕方向改变", "Orientation changed"))
            runCatching {
                Toast.makeText(
                    service,
                    t("屏幕方向改变，已取消本次标点", "Orientation changed; overlay cancelled"),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun onSessionEnded(session: RecorderSession) {
        synchronized(sessionLock) {
            if (activeSession === session) {
                activeSession = null
                isActive = false
                statusText = ""
            }
        }
    }

    private class MarkerHandles(
        val views: List<View>,
    )

    private class RecorderSession(
        private val service: EdgeAccessibilityService,
        private val task: AutomationTask,
        private val lsposedConnected: Boolean,
        private val onFinished: (() -> Unit)?,
    ) {
        private val wm = service.getSystemService(WindowManager::class.java)
        private val density = service.resources.displayMetrics.density
        private val bounds = VersionCompat.getScreenBounds(wm)
        private val screenW = bounds.width().coerceAtLeast(360)
        private val screenH = bounds.height().coerceAtLeast(640)

        private val markers = mutableListOf<RecordedMarker>()
        private val markerHandles = mutableMapOf<Int, MarkerHandles>()
        private val arrowProgress = mutableMapOf<Int, Float>()
        private val arrowAnimators = mutableMapOf<Int, ValueAnimator>()

        private var nextMarkerId = 1
        private var closing = false
        private var collapsed = false
        private var liveMode = "idle"
        private var liveSteps = 0
        private var polling = false

        private var canvasView: MarkerCanvasView? = null
        private var barView: LinearLayout? = null
        private var barParams: WindowManager.LayoutParams? = null
        private var statusDot: View? = null
        private var statusLabel: TextView? = null
        private var collapseBtn: TextView? = null
        private var rowAMode: LinearLayout? = null
        private var rowBMode: LinearLayout? = null
        private var rowFooter: LinearLayout? = null
        private var livePrimaryBtn: TextView? = null
        private var pickTextBtn: TextView? = null
        private var pickReticleView: View? = null
        private var pickReticleParams: WindowManager.LayoutParams? = null

        private val pollRunnable =
            object : Runnable {
                override fun run() {
                    if (closing || !polling) return
                    ipcHandler.post {
                        val res = runCatching { AutomationBridge.command(service, "status") }.getOrNull()
                        mainHandler.post {
                            if (closing || !polling) return@post
                            if (res != null) {
                                val nextMode = res.optString("mode", "idle")
                                val nextStep = res.optInt("step", liveSteps)
                                liveMode = nextMode
                                liveSteps = nextStep
                                if (nextMode == "idle") {
                                    polling = false
                                    val msg = res.optString("message", "")
                                    if (msg.isNotBlank()) {
                                        updateStatus(msg)
                                    }
                                    dismissAll(confirmed = msg.contains("保存") || msg.contains("saved", ignoreCase = true))
                                    return@post
                                }
                                refreshBarUi()
                            }
                            if (polling && !closing) {
                                mainHandler.postDelayed(this, STATUS_POLL_MS)
                            }
                        }
                    }
                }
            }

        fun show() {
            if (closing || wm == null) {
                finishImmediately()
                return
            }
            service.setEdgeOverlaysSuspended(true)
            launchTargetApp()

            val canvas = MarkerCanvasView(service, markers, arrowProgress)
            val canvasParams =
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    VersionCompat.applyCutoutModeAlways(this)
                }
            runCatching {
                wm.addView(canvas, canvasParams)
                canvasView = canvas
            }.onFailure {
                DebugLog.info("recorder canvas add failed: ${it.message}")
            }

            addControlBar()
            refreshBarUi()
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
        }

        private fun launchTargetApp() {
            runCatching {
                val intent =
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(ComponentName(task.packageName, task.activityName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                service.startActivity(intent)
            }.onFailure {
                DebugLog.info("recorder launch target failed: ${it.message}")
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun addControlBar() {
            val container =
                LinearLayout(service).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    background =
                        GradientDrawable().apply {
                            setColor(COLOR_BG)
                            cornerRadius = dpF(24)
                            setStroke(dp(1).coerceAtLeast(1), COLOR_STROKE)
                        }
                    layoutTransition =
                        LayoutTransition().apply {
                            setDuration(OverlayMotion.APPEAR_DURATION_MS)
                            setInterpolator(LayoutTransition.CHANGE_APPEARING, OverlayMotion.EMPHASIZED_DECELERATE)
                            setInterpolator(LayoutTransition.CHANGE_DISAPPEARING, OverlayMotion.EMPHASIZED_DECELERATE)
                            setInterpolator(LayoutTransition.APPEARING, OverlayMotion.EMPHASIZED_DECELERATE)
                            setInterpolator(LayoutTransition.DISAPPEARING, OverlayMotion.STANDARD_ACCELERATE)
                            enableTransitionType(LayoutTransition.CHANGING)
                        }
                }

            val header =
                LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(2), dp(2), dp(2), dp(6))
                }

            val dot =
                View(service).apply {
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(COLOR_START)
                        }
                }
            statusDot = dot
            header.addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(8) })

            val label =
                TextView(service).apply {
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            statusLabel = label
            header.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

            val collapse =
                TextView(service).apply {
                    text = t("收起", "Hide")
                    setTextColor(COLOR_MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(dp(10), dp(3), dp(6), dp(3))
                    setOnClickListener {
                        collapsed = !collapsed
                        HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                        refreshBarUi()
                    }
                }
            collapseBtn = collapse
            header.addView(collapse)

            // Row 1: Option A markers (available in both Accessibility-only and LSPosed modes)
            val aRow =
                LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(4))
                }
            aRow.addView(makeChip(t("+点击", "+Tap"), Color.WHITE, COLOR_BTN_BG) { addTapMarker() }, chipParams(endMargin = 4))
            aRow.addView(makeChip(t("+滑动", "+Swipe"), COLOR_END, COLOR_BTN_BG) { addSwipeMarker() }, chipParams(endMargin = 4))
            val pickBtn = makeChip(t("+取字", "+Text"), COLOR_TEXT_PICK, COLOR_BTN_BG) { togglePickTextReticle() }
            pickTextBtn = pickBtn
            aRow.addView(pickBtn, chipParams(endMargin = 4))
            aRow.addView(makeChip(t("撤销", "Undo"), COLOR_MUTED, COLOR_BTN_BG) { undoLastMarker() }, chipParams(endMargin = 0))
            rowAMode = aRow

            // Row 2: Option B live recording controls (shown only when LSPosed is active)
            val bRow =
                LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(4))
                    visibility = if (lsposedConnected) View.VISIBLE else View.GONE
                }
            val liveBtn =
                makeChip(t("开始实录", "Start Live Record"), COLOR_START, COLOR_BTN_PRIMARY_BG) {
                    onLivePrimaryAction()
                }
            livePrimaryBtn = liveBtn
            bRow.addView(liveBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            rowBMode = bRow

            // Footer: Cancel / Save
            val footer =
                LinearLayout(service).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, 0)
                }
            footer.addView(
                makeChip(t("取消", "Cancel"), COLOR_ERROR, Color.argb(38, 255, 180, 171)) {
                    cancelSession(t("用户取消", "Cancelled by user"))
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) },
            )
            footer.addView(
                makeChip(t("保存", "Save"), Color.rgb(0, 57, 33), COLOR_START) {
                    saveAndFinish()
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            rowFooter = footer

            container.addView(header)
            container.addView(aRow)
            container.addView(bRow)
            container.addView(footer)

            val barWidth = (screenW - dp(32)).coerceIn(dp(260), dp(360))
            val params =
                WindowManager.LayoutParams(
                    barWidth,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (screenW - barWidth) / 2
                    y = dp(48)
                    VersionCompat.applyCutoutModeAlways(this)
                }

            var startRawX = 0f
            var startRawY = 0f
            var startX = 0
            var startY = 0
            var dragging = false
            header.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = event.rawX
                        startRawY = event.rawY
                        startX = params.x
                        startY = params.y
                        dragging = false
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - startRawX
                        val dy = event.rawY - startRawY
                        if (abs(dx) > 4f || abs(dy) > 4f) dragging = true
                        if (dragging) {
                            params.x = (startX + dx.toInt()).coerceIn(0, (screenW - barWidth).coerceAtLeast(0))
                            params.y = (startY + dy.toInt()).coerceIn(dp(20), (screenH - dp(80)).coerceAtLeast(dp(20)))
                            runCatching { wm?.updateViewLayout(container, params) }
                        }
                        true
                    }

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragging && liveMode != "idle") {
                            postBarExcludedRect()
                        }
                        dragging
                    }

                    else -> false
                }
            }

            runCatching {
                wm?.addView(container, params)
                barView = container
                barParams = params
                OverlayMotion.animateOverlayAppear(container, slideOffsetYPx = -16f * density)
            }.onFailure {
                DebugLog.info("recorder bar add failed: ${it.message}")
                finishImmediately()
            }
        }

        private fun makeChip(
            text: String,
            textColor: Int,
            bgColor: Int,
            onClick: () -> Unit,
        ): TextView =
            TextView(service).apply {
                this.text = text
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                minHeight = dp(34)
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(dp(5), dp(6), dp(5), dp(6))
                background =
                    GradientDrawable().apply {
                        setColor(bgColor)
                        cornerRadius = dpF(14)
                    }
                setOnClickListener { onClick() }
            }

        private fun chipParams(endMargin: Int): LinearLayout.LayoutParams =
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (endMargin > 0) marginEnd = dp(endMargin)
            }

        private fun refreshBarUi() {
            val dotBg = statusDot?.background as? GradientDrawable
            val inLive = liveMode != "idle"
            collapseBtn?.text = if (collapsed) t("展开", "Show") else t("收起", "Hide")
            rowAMode?.visibility = if (collapsed || inLive) View.GONE else View.VISIBLE
            rowBMode?.visibility = if (!collapsed && lsposedConnected) View.VISIBLE else View.GONE
            rowFooter?.visibility = if (collapsed) View.GONE else View.VISIBLE
            pickTextBtn?.text = if (pickReticleView != null) t("取消取字", "Cancel") else t("+取字", "+Text")

            when (liveMode) {
                "recording" -> {
                    dotBg?.setColor(COLOR_ERROR)
                    livePrimaryBtn?.text = t("暂停实录", "Pause Record")
                    updateStatus(t("实录中 · $liveSteps 步（可拖动此栏）", "Recording · $liveSteps steps (drag bar)"))
                }

                "recording_paused" -> {
                    dotBg?.setColor(COLOR_TEXT_PICK)
                    livePrimaryBtn?.text = t("继续实录", "Resume Record")
                    updateStatus(t("已暂停 · $liveSteps 步", "Paused · $liveSteps steps"))
                }

                "starting_record" -> {
                    dotBg?.setColor(COLOR_TEXT_PICK)
                    livePrimaryBtn?.text = t("准备中…", "Starting…")
                    updateStatus(t("正在等待目标应用就绪…", "Waiting for target app…"))
                }

                else -> {
                    dotBg?.setColor(COLOR_START)
                    livePrimaryBtn?.text =
                        if (markers.isEmpty()) {
                            t("开始实录（LSPosed）", "Start Live Record (LSPosed)")
                        } else {
                            t("清空标点并实录", "Clear Pins & Live Record")
                        }
                    val baseCount = task.steps.size
                    val msg =
                        if (markers.isEmpty()) {
                            t("标点 · 原 $baseCount 步（拖动此栏）", "Pins · $baseCount saved (drag bar)")
                        } else {
                            t("标点 · 原 $baseCount + 新增 ${markers.size} 步", "Pins · $baseCount + ${markers.size} new")
                        }
                    updateStatus(msg)
                }
            }
            if (inLive) {
                mainHandler.post { postBarExcludedRect() }
            }
        }

        private fun updateStatus(text: String) {
            statusText = text
            statusLabel?.text = text
        }

        private fun postBarExcludedRect() {
            val bar = barView ?: return
            if (!bar.isAttachedToWindow) return
            val loc = IntArray(2)
            bar.getLocationOnScreen(loc)
            val l = loc[0]
            val t = loc[1]
            val r = l + bar.width
            val b = t + bar.height
            if (r <= l || b <= t) return
            val rectSpec = "$l,$t,$r,$b"
            ipcHandler.post {
                runCatching { AutomationBridge.command(service, "record_bounds", rectSpec) }
            }
        }

        private fun addTapMarker() {
            if (closing || liveMode != "idle") return
            val id = nextMarkerId++
            val offset = ((id - 1) % 4) * dpF(18)
            val x = (screenW * 0.5f + offset).coerceIn(dpF(40), screenW - dpF(40))
            val y = (screenH * 0.5f + offset).coerceIn(dpF(120), screenH - dpF(100))
            val marker = RecordedMarker.TapMarker(id = id, x = x, y = y)
            markers.add(marker)

            val view =
                createAnchorView(
                    label = id.toString(),
                    color = COLOR_START,
                    initialX = x,
                    initialY = y,
                    onMoved = { nx, ny ->
                        marker.x = nx
                        marker.y = ny
                    },
                    onDropped = { nx, ny ->
                        OverlayMotion.showClickRipple(service, nx, ny, COLOR_START)
                        HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    },
                )
            markerHandles[id] = MarkerHandles(listOf(view))
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            canvasView?.postInvalidateOnAnimation()
            refreshBarUi()
        }

        private fun addSwipeMarker() {
            if (closing || liveMode != "idle") return
            val id = nextMarkerId++
            val offset = ((id - 1) % 3) * dpF(20)
            val sx = (screenW * 0.5f + offset).coerceIn(dpF(44), screenW - dpF(44))
            val sy = (screenH * 0.68f).coerceIn(dpF(180), screenH - dpF(90))
            val ex = sx
            val ey = (screenH * 0.34f).coerceIn(dpF(120), screenH - dpF(180))
            val marker = RecordedMarker.SwipeMarker(id = id, startX = sx, startY = sy, endX = ex, endY = ey)
            markers.add(marker)

            val startView =
                createAnchorView(
                    label = t("${id}起", "${id}S"),
                    color = COLOR_START,
                    initialX = sx,
                    initialY = sy,
                    onMoved = { nx, ny ->
                        marker.startX = nx
                        marker.startY = ny
                        canvasView?.postInvalidateOnAnimation()
                    },
                    onDropped = { _, _ ->
                        HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    },
                )
            val endView =
                createAnchorView(
                    label = t("${id}终", "${id}E"),
                    color = COLOR_END,
                    initialX = ex,
                    initialY = ey,
                    onMoved = { nx, ny ->
                        marker.endX = nx
                        marker.endY = ny
                        canvasView?.postInvalidateOnAnimation()
                    },
                    onDropped = { nx, ny ->
                        OverlayMotion.showClickRipple(service, nx, ny, COLOR_END)
                        HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    },
                )
            markerHandles[id] = MarkerHandles(listOf(startView, endView))
            animateSwipeArrow(id)
            HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
            refreshBarUi()
        }

        private fun animateSwipeArrow(id: Int) {
            arrowAnimators.remove(id)?.cancel()
            arrowProgress[id] = 0f
            val animator =
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = OverlayMotion.APPEAR_DURATION_MS
                    interpolator = OverlayMotion.EMPHASIZED_DECELERATE
                    addUpdateListener {
                        arrowProgress[id] = it.animatedValue as Float
                        canvasView?.postInvalidateOnAnimation()
                    }
                    start()
                }
            arrowAnimators[id] = animator
        }

        private fun togglePickTextReticle() {
            if (closing || liveMode != "idle") return
            if (pickReticleView != null) {
                removePickReticle(confirmed = false)
                refreshBarUi()
                return
            }
            val sizePx = dp(52)
            val initialX = screenW * 0.5f
            val initialY = screenH * 0.52f
            val reticle =
                TextView(service).apply {
                    text = t("取字", "Pick")
                    gravity = Gravity.CENTER
                    setTextColor(COLOR_BG)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.argb(215, 244, 201, 122))
                            setStroke(dp(2).coerceAtLeast(2), Color.WHITE)
                        }
                }
            val params =
                WindowManager.LayoutParams(
                    sizePx,
                    sizePx,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (initialX - sizePx / 2f).toInt()
                    y = (initialY - sizePx / 2f).toInt()
                    VersionCompat.applyCutoutModeAlways(this)
                }

            var startRawX = 0f
            var startRawY = 0f
            var startX = 0
            var startY = 0

            @SuppressLint("ClickableViewAccessibility")
            val touchListener =
                View.OnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            startRawX = event.rawX
                            startRawY = event.rawY
                            startX = params.x
                            startY = params.y
                            true
                        }

                        MotionEvent.ACTION_MOVE -> {
                            val nx = (startX + (event.rawX - startRawX).toInt()).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
                            val ny = (startY + (event.rawY - startRawY).toInt()).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
                            params.x = nx
                            params.y = ny
                            runCatching { wm?.updateViewLayout(reticle, params) }
                            true
                        }

                        MotionEvent.ACTION_UP -> {
                            val dropX = params.x + sizePx / 2f
                            val dropY = params.y + sizePx / 2f
                            pickTextAt(dropX, dropY)
                            true
                        }

                        else -> false
                    }
                }
            reticle.setOnTouchListener(touchListener)

            runCatching {
                wm?.addView(reticle, params)
                pickReticleView = reticle
                pickReticleParams = params
                OverlayMotion.animateOverlayAppear(reticle)
                HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
                updateStatus(t("拖动「取字」靶心到按钮松手", "Drag Pick target onto a button & release"))
                pickTextBtn?.text = t("取消取字", "Cancel")
            }.onFailure {
                DebugLog.info("pick reticle add failed: ${it.message}")
            }
        }

        private fun pickTextAt(
            x: Float,
            y: Float,
        ) {
            val match =
                runCatching {
                    val root = service.rootInActiveWindow ?: return@runCatching null
                    try {
                        AccessibilityNodeFinder.findNodeAtPoint(root, x, y)
                    } finally {
                        @Suppress("DEPRECATION")
                        runCatching { root.recycle() }
                    }
                }.getOrNull()

            if (match == null) {
                HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
                updateStatus(
                    t(
                        "此处未识别到文字，请拖到带字按钮或改用「+点击」",
                        "No text found here; drop on a labeled button or use +Tap",
                    ),
                )
                return
            }

            removePickReticle(confirmed = true)
            val id = nextMarkerId++
            val marker =
                RecordedMarker.FindTextMarker(
                    id = id,
                    x = match.centerX,
                    y = match.centerY,
                    targetText = match.matchedText,
                )
            markers.add(marker)
            val handle =
                createAnchorView(
                    label = t("${id}字", "${id}T"),
                    color = COLOR_TEXT_PICK,
                    initialX = match.centerX,
                    initialY = match.centerY,
                    onMoved = { nx, ny ->
                        marker.x = nx
                        marker.y = ny
                        canvasView?.postInvalidateOnAnimation()
                    },
                    onDropped = { nx, ny ->
                        OverlayMotion.showClickRipple(service, nx, ny, COLOR_TEXT_PICK)
                        HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    },
                )
            markerHandles[id] = MarkerHandles(listOf(handle))
            OverlayMotion.showClickRipple(service, match.centerX, match.centerY, COLOR_TEXT_PICK)
            HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
            canvasView?.postInvalidateOnAnimation()
            updateStatus(t("已取字：「${match.matchedText.take(10)}」", "Picked: \"${match.matchedText.take(10)}\""))
            pickTextBtn?.text = t("+取字", "+Text")
        }

        private fun removePickReticle(confirmed: Boolean) {
            val reticle = pickReticleView ?: return
            pickReticleView = null
            pickReticleParams = null
            if (!reticle.isAttachedToWindow) {
                reticle.animate().cancel()
                runCatching { wm?.removeView(reticle) }
                return
            }
            OverlayMotion.animateOverlayDismiss(reticle, confirmed = confirmed) {
                runCatching { wm?.removeView(reticle) }
            }
        }

        private fun undoLastMarker() {
            if (closing || liveMode != "idle") return
            if (pickReticleView != null) {
                removePickReticle(confirmed = false)
                refreshBarUi()
                return
            }
            val last = markers.removeLastOrNull() ?: return
            arrowAnimators.remove(last.id)?.cancel()
            arrowProgress.remove(last.id)
            markerHandles.remove(last.id)?.views?.forEach { view ->
                OverlayMotion.animateOverlayDismiss(view, confirmed = false) {
                    runCatching { wm?.removeView(view) }
                }
            }
            canvasView?.postInvalidateOnAnimation()
            HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
            refreshBarUi()
        }

        @SuppressLint("ClickableViewAccessibility")
        private fun createAnchorView(
            label: String,
            color: Int,
            initialX: Float,
            initialY: Float,
            onMoved: (Float, Float) -> Unit,
            onDropped: (Float, Float) -> Unit,
        ): View {
            val sizePx = dp(HANDLE_SIZE_DP.toInt())
            val view =
                TextView(service).apply {
                    text = label
                    gravity = Gravity.CENTER
                    setTextColor(COLOR_BG)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.length >= 2) 11f else 13f)
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.argb(230, Color.red(color), Color.green(color), Color.blue(color)))
                            setStroke(dp(2).coerceAtLeast(2), Color.WHITE)
                        }
                }
            val params =
                WindowManager.LayoutParams(
                    sizePx,
                    sizePx,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = (initialX - sizePx / 2f).toInt()
                    y = (initialY - sizePx / 2f).toInt()
                    VersionCompat.applyCutoutModeAlways(this)
                }

            var startRawX = 0f
            var startRawY = 0f
            var startX = 0
            var startY = 0
            view.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startRawX = event.rawX
                        startRawY = event.rawY
                        startX = params.x
                        startY = params.y
                        true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val nx = (startX + (event.rawX - startRawX).toInt()).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
                        val ny = (startY + (event.rawY - startRawY).toInt()).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
                        params.x = nx
                        params.y = ny
                        runCatching { wm?.updateViewLayout(view, params) }
                        onMoved(nx + sizePx / 2f, ny + sizePx / 2f)
                        true
                    }

                    MotionEvent.ACTION_UP -> {
                        onDropped(params.x + sizePx / 2f, params.y + sizePx / 2f)
                        true
                    }

                    else -> false
                }
            }

            runCatching {
                wm?.addView(view, params)
                OverlayMotion.animateOverlayAppear(view)
            }.onFailure {
                DebugLog.info("marker anchor add failed: ${it.message}")
            }
            return view
        }

        private fun onLivePrimaryAction() {
            if (closing || !lsposedConnected) return
            when (liveMode) {
                "idle" -> {
                    clearAllMarkersImmediate()
                    removePickReticle(confirmed = false)
                    liveMode = "starting_record"
                    liveSteps = 0
                    refreshBarUi()
                    postBarExcludedRect()
                    ipcHandler.post {
                        val res = runCatching { AutomationBridge.command(service, "record_start_manual", task.id) }
                        mainHandler.post {
                            if (closing) return@post
                            if (res.isFailure) {
                                liveMode = "idle"
                                HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
                                updateStatus(
                                    t(
                                        "实录启动失败：${res.exceptionOrNull()?.message ?: "未知错误"}",
                                        "Live record failed: ${res.exceptionOrNull()?.message ?: "Unknown error"}",
                                    ),
                                )
                                refreshBarUi()
                            } else {
                                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                                polling = true
                                mainHandler.postDelayed(pollRunnable, STATUS_POLL_MS)
                            }
                        }
                    }
                }

                "recording" -> {
                    ipcHandler.post { runCatching { AutomationBridge.command(service, "record_pause") } }
                    liveMode = "recording_paused"
                    HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    refreshBarUi()
                }

                "recording_paused" -> {
                    postBarExcludedRect()
                    ipcHandler.post { runCatching { AutomationBridge.command(service, "record_resume") } }
                    liveMode = "recording"
                    HapticEngine.perform(service, HapticEngine.HapticCue.GESTURE_START)
                    refreshBarUi()
                }
            }
        }

        private fun saveAndFinish() {
            if (closing) return
            if (liveMode != "idle") {
                polling = false
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                ipcHandler.post { runCatching { AutomationBridge.command(service, "stop") } }
                Toast.makeText(service, t("已保存实录步骤", "Live recording saved"), Toast.LENGTH_SHORT).show()
                dismissAll(confirmed = true)
                return
            }
            if (markers.isEmpty()) {
                HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                updateStatus(t("请先添加标点或开始实录", "Add a pin or start live recording first"))
                return
            }
            val newSteps = buildStepsFromMarkers(markers, screenW, screenH)
            if (newSteps.isEmpty()) {
                HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
                updateStatus(t("没有可保存的有效步骤", "No valid steps to save"))
                return
            }
            val hasTouch = newSteps.any { it.kind == AutomationStep.KIND_TOUCH }

            @Suppress("DEPRECATION")
            val rotation = runCatching { wm?.defaultDisplay?.rotation ?: 0 }.getOrDefault(0)
            closing = true
            HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
            ipcHandler.post {
                val saveResult =
                    runCatching {
                        val data = AutomationStore.read(service)
                        val latest = AutomationStore.tasks(data).firstOrNull { it.id == task.id } ?: task
                        val mergedSteps = (latest.steps + newSteps).take(100)
                        val updated =
                            latest.copy(
                                steps = mergedSteps,
                                width = if (hasTouch || latest.width <= 0) screenW else latest.width,
                                height = if (hasTouch || latest.height <= 0) screenH else latest.height,
                                rotation = if (hasTouch || latest.width <= 0) rotation else latest.rotation,
                            )
                        AutomationStore.save(service, updated)
                        runCatching { AutomationBridge.command(service, "sync") }
                        AccessibilityAutomationRunner.scheduleNextDailyAlarm(service)
                        newSteps.size
                    }
                mainHandler.post {
                    saveResult
                        .onSuccess { count ->
                            Toast.makeText(
                                service,
                                t("已保存 +$count 步到「${task.name}」", "Saved +$count step(s) to \"${task.name}\""),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        .onFailure { error ->
                            DebugLog.info("recorder save failed: ${error.message}")
                            Toast.makeText(
                                service,
                                t("保存失败：${error.message}", "Save failed: ${error.message}"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    dismissViewsAndFinalize(confirmed = saveResult.isSuccess)
                }
            }
        }

        fun cancelSession(reason: String) {
            if (closing) return
            polling = false
            if (liveMode != "idle") {
                ipcHandler.post { runCatching { AutomationBridge.command(service, "record_cancel") } }
            }
            DebugLog.info("recorder session cancelled: $reason")
            HapticEngine.perform(service, HapticEngine.HapticCue.CANCEL)
            dismissAll(confirmed = false)
        }

        private fun dismissAll(confirmed: Boolean) {
            if (closing) return
            closing = true
            polling = false
            dismissViewsAndFinalize(confirmed)
        }

        private fun dismissViewsAndFinalize(confirmed: Boolean) {
            mainHandler.removeCallbacks(pollRunnable)
            arrowAnimators.values.forEach { it.cancel() }
            arrowAnimators.clear()
            removePickReticle(confirmed = confirmed)

            markerHandles.values.flatMap { it.views }.forEach { view ->
                dismissOrRemoveView(view, confirmed = confirmed)
            }
            markerHandles.clear()

            val canvas = canvasView
            canvasView = null
            if (canvas != null) {
                dismissOrRemoveView(canvas, confirmed = confirmed)
            }

            val bar = barView
            barView = null
            if (bar != null && bar.isAttachedToWindow) {
                OverlayMotion.animateOverlayDismiss(bar, confirmed = confirmed, slideOffsetYPx = -16f * density) {
                    runCatching { wm?.removeView(bar) }
                    service.setEdgeOverlaysSuspended(false)
                    onSessionEnded(this)
                    onFinished?.invoke()
                }
            } else {
                if (bar != null) {
                    bar.animate().cancel()
                    runCatching { wm?.removeView(bar) }
                }
                service.setEdgeOverlaysSuspended(false)
                onSessionEnded(this)
                onFinished?.invoke()
            }
        }

        private fun dismissOrRemoveView(
            view: View,
            confirmed: Boolean,
        ) {
            if (!view.isAttachedToWindow) {
                view.animate().cancel()
                runCatching { wm?.removeView(view) }
                return
            }
            OverlayMotion.animateOverlayDismiss(view, confirmed = confirmed) {
                runCatching { wm?.removeView(view) }
            }
        }

        private fun finishImmediately() {
            closing = true
            polling = false
            mainHandler.removeCallbacks(pollRunnable)
            arrowAnimators.values.forEach { it.cancel() }
            arrowAnimators.clear()
            pickReticleView?.let {
                it.animate().cancel()
                runCatching { wm?.removeView(it) }
            }
            pickReticleView = null
            pickReticleParams = null
            clearAllMarkersImmediate()
            canvasView?.let {
                it.animate().cancel()
                runCatching { wm?.removeView(it) }
            }
            canvasView = null
            barView?.let {
                it.animate().cancel()
                runCatching { wm?.removeView(it) }
            }
            barView = null
            service.setEdgeOverlaysSuspended(false)
            onSessionEnded(this)
            onFinished?.invoke()
        }

        private fun clearAllMarkersImmediate() {
            arrowAnimators.values.forEach { it.cancel() }
            arrowAnimators.clear()
            arrowProgress.clear()
            markerHandles.values.flatMap { it.views }.forEach { view ->
                view.animate().cancel()
                runCatching { wm?.removeView(view) }
            }
            markerHandles.clear()
            markers.clear()
            canvasView?.postInvalidateOnAnimation()
        }

        private fun dp(value: Int): Int = (value * density).toInt()

        private fun dpF(value: Int): Float = value * density
    }

    private class MarkerCanvasView(
        context: Context,
        private val markers: List<RecordedMarker>,
        private val arrowProgress: Map<Int, Float>,
    ) : View(context) {
        private data class CachedGradient(
            val sx: Float,
            val sy: Float,
            val tx: Float,
            val ty: Float,
            val shader: LinearGradient,
        )

        private val gradientCache = mutableMapOf<Int, CachedGradient>()
        private val activeSwipeIds = mutableSetOf<Int>()

        private val linePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        private val ringPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
            }

        override fun onDraw(canvas: Canvas) {
            val density = resources.displayMetrics.density
            val strokeWidth = 3.2f * density
            val arrowSize = 14f * density
            activeSwipeIds.clear()

            for (marker in markers) {
                when (marker) {
                    is RecordedMarker.SwipeMarker -> {
                        activeSwipeIds.add(marker.id)
                        val p = (arrowProgress[marker.id] ?: 1f).coerceIn(0f, 1f)
                        if (p <= 0f) continue
                        val tipX = marker.startX + (marker.endX - marker.startX) * p
                        val tipY = marker.startY + (marker.endY - marker.startY) * p
                        val cached = gradientCache[marker.id]
                        val shader =
                            if (cached != null &&
                                cached.sx == marker.startX &&
                                cached.sy == marker.startY &&
                                cached.tx == tipX &&
                                cached.ty == tipY
                            ) {
                                cached.shader
                            } else {
                                LinearGradient(
                                    marker.startX,
                                    marker.startY,
                                    tipX,
                                    tipY,
                                    COLOR_START,
                                    COLOR_END,
                                    Shader.TileMode.CLAMP,
                                ).also {
                                    gradientCache[marker.id] = CachedGradient(marker.startX, marker.startY, tipX, tipY, it)
                                }
                            }
                        linePaint.strokeWidth = strokeWidth
                        linePaint.shader = shader
                        canvas.drawLine(marker.startX, marker.startY, tipX, tipY, linePaint)
                        linePaint.shader = null
                        linePaint.color = COLOR_END

                        val angle = atan2(tipY - marker.startY, tipX - marker.startX)
                        val wingA = angle + OverlayMotion.ARROW_WING_ANGLE_RADIANS
                        val wingB = angle - OverlayMotion.ARROW_WING_ANGLE_RADIANS
                        val scaledArrow = arrowSize * (0.65f + 0.35f * p)
                        canvas.drawLine(
                            tipX,
                            tipY,
                            tipX - cos(wingA) * scaledArrow,
                            tipY - sin(wingA) * scaledArrow,
                            linePaint,
                        )
                        canvas.drawLine(
                            tipX,
                            tipY,
                            tipX - cos(wingB) * scaledArrow,
                            tipY - sin(wingB) * scaledArrow,
                            linePaint,
                        )
                    }

                    is RecordedMarker.FindTextMarker -> {
                        ringPaint.strokeWidth = 2f * density
                        ringPaint.color = COLOR_TEXT_PICK_RING
                        canvas.drawCircle(marker.x, marker.y, 28f * density, ringPaint)
                    }

                    is RecordedMarker.TapMarker -> Unit
                }
            }

            if (gradientCache.size > activeSwipeIds.size) {
                gradientCache.keys.retainAll(activeSwipeIds)
            }
        }
    }
}
