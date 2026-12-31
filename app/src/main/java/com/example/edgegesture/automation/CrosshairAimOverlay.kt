package com.example.edgegesture.automation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.example.edgegesture.DebugLog
import com.example.edgegesture.EdgeAccessibilityService
import com.example.edgegesture.HapticEngine
import com.example.edgegesture.OverlayMotion
import com.example.edgegesture.compat.VersionCompat
import com.example.edgegesture.ui.utils.t
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Crosshair visual & motion parameters aligned with React Bits `Crosshair`:
 * solid full-screen lines (`gap = 0`, `fade = 0`, `thickness = 1dp`, `opacity = 0.85`),
 * exponential cursor smoothing (`0.35`), live edge coordinates, target-lock corner brackets,
 * expanding click pulse rings, and visible precision reticle (`hideCursor = false`).
 */
internal data class CrosshairSpec(
    val color: Int = Color.WHITE,
    val thicknessDp: Float = 1f,
    val opacity: Float = 0.85f,
    val smoothing: Float = 0.35f,
    val showCoordinates: Boolean = true,
    val targetLockEnabled: Boolean = true,
    val gapDp: Float = 0f,
    val fade: Float = 0f,
    val clickPulse: Boolean = true,
    val hideCursor: Boolean = false,
)

/**
 * Pure-Kotlin frame-synced animation state for [CrosshairAimController].
 * Keeps all smoothing, target-lock bracket interpolation, click pulse, and settle checks unit-testable.
 */
internal class CrosshairMotionState(
    initialX: Float,
    initialY: Float,
    val spec: CrosshairSpec = CrosshairSpec(),
) {
    data class Pulse(
        val x: Float,
        val y: Float,
        val startMs: Long,
        val stepNumber: Int,
    )

    var targetX: Float = initialX
        private set
    var targetY: Float = initialY
        private set
    var currentX: Float = initialX
        private set
    var currentY: Float = initialY
        private set

    var dragging: Boolean = false
        private set
    var cursorScale: Float = 1f
        private set

    var lockedTarget: AccessibilityNodeFinder.TargetNodeBox? = null
        private set
    var lockLeft: Float = initialX
        private set
    var lockTop: Float = initialY
        private set
    var lockRight: Float = initialX
        private set
    var lockBottom: Float = initialY
        private set
    var lockAlpha: Float = 0f
        private set
    var lockLabel: String = ""
        private set
    var lockWidthPx: Int = 0
        private set
    var lockHeightPx: Int = 0
        private set

    var lineFlashAlpha: Float = 0f
        private set
    private var lastFlashStartMs: Long = -1L

    private val activePulses = mutableListOf<Pulse>()
    val pulses: List<Pulse> get() = activePulses

    private var lastStepMs: Long = -1L

    fun setTarget(
        x: Float,
        y: Float,
        immediate: Boolean = false,
    ) {
        targetX = x
        targetY = y
        if (immediate) {
            currentX = x
            currentY = y
        }
    }

    fun setDragging(active: Boolean) {
        dragging = active
    }

    fun setLockedTarget(target: AccessibilityNodeFinder.TargetNodeBox?) {
        val hadTarget = lockedTarget != null
        lockedTarget = target
        if (target != null) {
            lockLabel = target.label
            lockWidthPx = target.width
            lockHeightPx = target.height
            if (!hadTarget && lockAlpha <= 0.02f) {
                // Seed brackets tightly around current reticle so they snap outward onto target corners.
                val seedHalf = 18f
                lockLeft = currentX - seedHalf
                lockTop = currentY - seedHalf
                lockRight = currentX + seedHalf
                lockBottom = currentY + seedHalf
            }
        }
    }

    fun triggerClickPulse(
        x: Float,
        y: Float,
        nowMs: Long,
        stepNumber: Int,
    ) {
        if (!spec.clickPulse) return
        activePulses.add(Pulse(x = x, y = y, startMs = nowMs, stepNumber = stepNumber))
        while (activePulses.size > MAX_CONCURRENT_PULSES) {
            activePulses.removeAt(0)
        }
        lastFlashStartMs = nowMs
        lineFlashAlpha = 1f
    }

    /** Advances interpolation to [nowMs] and returns true if another animation frame is needed. */
    fun step(nowMs: Long): Boolean {
        val dtSec =
            if (lastStepMs < 0L) {
                FRAME_MS / 1000f
            } else {
                ((nowMs - lastStepMs).toFloat() / 1000f).coerceIn(0.001f, 0.05f)
            }
        lastStepMs = nowMs

        val follow = frameFollowFactor(spec.smoothing, dtSec)
        val snap = expLerpFactor(dtSec, LOCK_BOX_TAU_SEC)
        var moving = false

        val dx = targetX - currentX
        val dy = targetY - currentY
        if (hypot(dx, dy) <= POSITION_EPSILON_PX) {
            currentX = targetX
            currentY = targetY
        } else {
            currentX += dx * follow
            currentY += dy * follow
            moving = true
        }

        val targetCursorScale = if (dragging) 1.24f else 1f
        val scaleDiff = targetCursorScale - cursorScale
        if (abs(scaleDiff) <= 0.005f) {
            cursorScale = targetCursorScale
        } else {
            cursorScale += scaleDiff * follow
            moving = true
        }

        val target = if (spec.targetLockEnabled) lockedTarget else null
        val goalL = target?.left?.toFloat() ?: (currentX - UNLOCKED_HALF_PX)
        val goalT = target?.top?.toFloat() ?: (currentY - UNLOCKED_HALF_PX)
        val goalR = target?.right?.toFloat() ?: (currentX + UNLOCKED_HALF_PX)
        val goalB = target?.bottom?.toFloat() ?: (currentY + UNLOCKED_HALF_PX)
        lockLeft = lerpSnap(lockLeft, goalL, snap, epsilon = 0.1f)
        lockTop = lerpSnap(lockTop, goalT, snap, epsilon = 0.1f)
        lockRight = lerpSnap(lockRight, goalR, snap, epsilon = 0.1f)
        lockBottom = lerpSnap(lockBottom, goalB, snap, epsilon = 0.1f)

        val shown = if (target != null) 1f else 0f
        val alphaStep = expLerpFactor(dtSec, if (target != null) LOCK_IN_TAU_SEC else LOCK_OUT_TAU_SEC)
        lockAlpha = lerpSnap(lockAlpha, shown, alphaStep, epsilon = 0.002f)
        if (lockAlpha != shown ||
            (target != null && (lockLeft != goalL || lockTop != goalT || lockRight != goalR || lockBottom != goalB))
        ) {
            moving = true
        }

        if (lastFlashStartMs >= 0L) {
            val flashElapsed = (nowMs - lastFlashStartMs).coerceAtLeast(0L)
            if (flashElapsed >= LINE_FLASH_DURATION_MS) {
                lineFlashAlpha = 0f
                lastFlashStartMs = -1L
            } else {
                val p = flashElapsed.toFloat() / LINE_FLASH_DURATION_MS
                lineFlashAlpha = (1f - p) * (1f - p)
                moving = true
            }
        }

        if (activePulses.isNotEmpty()) {
            activePulses.removeAll { (nowMs - it.startMs) >= PULSE_LIFETIME_MS }
            if (activePulses.isNotEmpty()) {
                moving = true
            }
        }

        return moving
    }

    private fun lerpSnap(
        current: Float,
        target: Float,
        factor: Float,
        epsilon: Float = POSITION_EPSILON_PX,
    ): Float = if (abs(target - current) <= epsilon) target else current + (target - current) * factor

    companion object {
        const val FRAME_MS = 16.6667f
        const val POSITION_EPSILON_PX = 0.08f
        const val PRIMARY_PULSE_DURATION_MS = 550L
        const val LINE_FLASH_DURATION_MS = 180L
        const val GHOST_TAG_DURATION_MS = 1_150L
        const val PULSE_LIFETIME_MS = GHOST_TAG_DURATION_MS
        private const val LOCK_BOX_TAU_SEC = 0.085f
        private const val LOCK_IN_TAU_SEC = 0.08f
        private const val LOCK_OUT_TAU_SEC = 0.14f
        private const val UNLOCKED_HALF_PX = 10f
        private const val MAX_CONCURRENT_PULSES = 4

        /** Matches React Bits `Crosshair.jsx`: `1 - Math.exp(-dt / (0.008 + smoothing * 0.16))`. */
        fun frameFollowFactor(
            smoothing: Float,
            dtSec: Float,
        ): Float {
            val s = smoothing.coerceIn(0f, 1f)
            if (s <= 0f) return 1f
            val clampedDt = dtSec.coerceIn(0.001f, 0.05f)
            val tau = 0.008f + s * 0.16f
            return (1f - exp((-clampedDt / tau).toDouble()).toFloat()).coerceIn(0f, 1f)
        }

        fun expLerpFactor(
            dtSec: Float,
            tauSec: Float,
        ): Float {
            val clampedDt = dtSec.coerceIn(0.001f, 0.05f)
            return (1f - exp((-clampedDt / tauSec).toDouble()).toFloat()).coerceIn(0f, 1f)
        }
    }
}

/**
 * Floating full-screen React Bits Crosshair overlay + draggable reticle handle for pre-gesture
 * coordinate aiming and simulated click recording.
 */
internal class CrosshairAimController(
    private val service: EdgeAccessibilityService,
    private val wm: WindowManager,
    private val workerHandler: Handler,
    private val screenW: Int,
    private val screenH: Int,
    private val spec: CrosshairSpec = CrosshairSpec(),
    private val onCoordinateChanged: (Float, Float, AccessibilityNodeFinder.TargetNodeBox?) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
    private val handleSizePx = (HANDLE_SIZE_DP * density).roundToInt()

    private val motionState =
        CrosshairMotionState(
            initialX = screenW * 0.5f,
            initialY = screenH * 0.52f,
            spec = spec,
        )

    private var canvasView: CrosshairCanvasView? = null
    private var handleView: View? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var active = false
    private var lookupGeneration = 0
    private var lastLookupScheduledMs = 0L
    private var pendingLookupRunnable: Runnable? = null

    val isActive: Boolean get() = active
    val aimX: Float get() = motionState.targetX
    val aimY: Float get() = motionState.targetY
    val lockedTarget: AccessibilityNodeFinder.TargetNodeBox? get() = motionState.lockedTarget

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (active) return
        active = true

        val canvas = CrosshairCanvasView(service, motionState, spec)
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

        val handle =
            View(service).apply {
                setBackgroundColor(Color.TRANSPARENT)
                isHapticFeedbackEnabled = false
            }
        val params =
            WindowManager.LayoutParams(
                handleSizePx,
                handleSizePx,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (motionState.targetX - handleSizePx / 2f).roundToInt()
                y = (motionState.targetY - handleSizePx / 2f).roundToInt()
                VersionCompat.applyCutoutModeAlways(this)
            }

        var startRawX = 0f
        var startRawY = 0f
        var startTargetX = 0f
        var startTargetY = 0f

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startTargetX = motionState.targetX
                    startTargetY = motionState.targetY
                    motionState.setDragging(true)
                    canvas.ensureAnimating()
                    HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val nx = (startTargetX + (event.rawX - startRawX)).coerceIn(2f, (screenW - 2).coerceAtLeast(2).toFloat())
                    val ny = (startTargetY + (event.rawY - startRawY)).coerceIn(2f, (screenH - 2).coerceAtLeast(2).toFloat())
                    updateAimPoint(nx, ny, immediate = false)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    motionState.setDragging(false)
                    canvas.ensureAnimating()
                    scheduleTargetLookup(motionState.targetX, motionState.targetY, immediate = true)
                    HapticEngine.perform(service, HapticEngine.HapticCue.THRESHOLD_TICK)
                    true
                }

                else -> false
            }
        }

        runCatching {
            wm.addView(canvas, canvasParams)
            canvasView = canvas
            OverlayMotion.animateOverlayAppear(canvas)
        }.onFailure {
            DebugLog.info("crosshair canvas add failed: ${it.message}")
            active = false
            return
        }

        runCatching {
            wm.addView(handle, params)
            handleView = handle
            handleParams = params
        }.onFailure {
            DebugLog.info("crosshair handle add failed: ${it.message}")
            dismiss(confirmed = false, immediate = true)
            return
        }

        onCoordinateChanged(motionState.targetX, motionState.targetY, null)
        scheduleTargetLookup(motionState.targetX, motionState.targetY, immediate = true)
    }

    fun updateAimPoint(
        x: Float,
        y: Float,
        immediate: Boolean = false,
    ) {
        if (!active) return
        val cx = x.coerceIn(2f, (screenW - 2).coerceAtLeast(2).toFloat())
        val cy = y.coerceIn(2f, (screenH - 2).coerceAtLeast(2).toFloat())
        motionState.setTarget(cx, cy, immediate = immediate)
        val handle = handleView
        val params = handleParams
        if (handle != null && params != null && handle.isAttachedToWindow) {
            params.x = (cx - handleSizePx / 2f).roundToInt()
            params.y = (cy - handleSizePx / 2f).roundToInt()
            runCatching { wm.updateViewLayout(handle, params) }
        }
        canvasView?.ensureAnimating()
        onCoordinateChanged(cx, cy, motionState.lockedTarget)
        scheduleTargetLookup(cx, cy, immediate = false)
    }

    fun setHandlePassThrough(passThrough: Boolean) {
        val handle = handleView ?: return
        val params = handleParams ?: return
        if (!handle.isAttachedToWindow) return
        val nextFlags =
            if (passThrough) {
                params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
        if (params.flags != nextFlags) {
            params.flags = nextFlags
            runCatching { wm.updateViewLayout(handle, params) }
        }
    }

    fun triggerClickPulse(
        x: Float,
        y: Float,
        stepNumber: Int,
    ) {
        if (!active) return
        motionState.triggerClickPulse(x, y, SystemClock.uptimeMillis(), stepNumber)
        canvasView?.ensureAnimating()
    }

    fun refreshTargetLock() {
        if (!active) return
        scheduleTargetLookup(motionState.targetX, motionState.targetY, immediate = true)
    }

    fun dismiss(
        confirmed: Boolean,
        immediate: Boolean = false,
    ) {
        if (!active && canvasView == null && handleView == null) return
        active = false
        lookupGeneration++
        pendingLookupRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingLookupRunnable = null

        val handle = handleView
        handleView = null
        handleParams = null
        if (handle != null) {
            runCatching { wm.removeView(handle) }
        }

        val canvas = canvasView
        canvasView = null
        if (canvas != null) {
            canvas.stopAnimating()
            if (immediate || !canvas.isAttachedToWindow) {
                canvas.animate().cancel()
                runCatching { wm.removeView(canvas) }
            } else {
                OverlayMotion.animateOverlayDismiss(canvas, confirmed = confirmed) {
                    runCatching { wm.removeView(canvas) }
                }
            }
        }
    }

    private fun scheduleTargetLookup(
        x: Float,
        y: Float,
        immediate: Boolean,
    ) {
        if (!spec.targetLockEnabled || !active) return
        val now = SystemClock.uptimeMillis()
        val delayMs =
            if (immediate) {
                0L
            } else {
                (TARGET_LOOKUP_INTERVAL_MS - (now - lastLookupScheduledMs)).coerceAtLeast(0L)
            }
        pendingLookupRunnable?.let { mainHandler.removeCallbacks(it) }
        val gen = ++lookupGeneration
        val runnable =
            Runnable {
                if (!active || gen != lookupGeneration) return@Runnable
                lastLookupScheduledMs = SystemClock.uptimeMillis()
                workerHandler.post {
                    val found = queryTargetAt(x, y)
                    mainHandler.post {
                        if (!active || gen != lookupGeneration) return@post
                        val prev = motionState.lockedTarget
                        motionState.setLockedTarget(found)
                        if (prev != found) {
                            canvasView?.ensureAnimating()
                            onCoordinateChanged(motionState.targetX, motionState.targetY, found)
                        }
                    }
                }
            }
        pendingLookupRunnable = runnable
        if (delayMs == 0L) {
            mainHandler.post(runnable)
        } else {
            mainHandler.postDelayed(runnable, delayMs)
        }
    }

    private fun queryTargetAt(
        x: Float,
        y: Float,
    ): AccessibilityNodeFinder.TargetNodeBox? {
        return runCatching {
            val root = service.rootInActiveWindow ?: return@runCatching null
            try {
                if (root.packageName?.toString() == service.packageName) return@runCatching null
                AccessibilityNodeFinder.findInteractiveTargetAtPoint(
                    root = root,
                    x = x,
                    y = y,
                    screenWidth = screenW,
                    screenHeight = screenH,
                    minSizePx = (8f * density).roundToInt().coerceAtLeast(10),
                )
            } finally {
                @Suppress("DEPRECATION")
                runCatching { root.recycle() }
            }
        }.getOrNull()
    }

    private class CrosshairCanvasView(
        context: Context,
        private val state: CrosshairMotionState,
        private val spec: CrosshairSpec,
    ) : View(context) {
        private val density = resources.displayMetrics.density.coerceAtLeast(1f)
        private var animating = false

        private val lineCasingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.BUTT
                strokeWidth = (spec.thicknessDp + 1.6f) * density
            }
        private val linePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.BUTT
                strokeWidth = spec.thicknessDp.coerceAtLeast(0.75f) * density
            }
        private val bracketCasingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.SQUARE
                strokeJoin = Paint.Join.MITER
                strokeWidth = 3.4f * density
            }
        private val bracketPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.SQUARE
                strokeJoin = Paint.Join.MITER
                strokeWidth = 1.75f * density
            }
        private val reticleRingCasingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.6f * density
            }
        private val reticleRingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.25f * density
            }
        private val reticleDotPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
        private val pulsePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
            }
        private val pillBgPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
        private val pillStrokePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (0.8f * density).coerceAtLeast(1f)
            }
        private val coordTextPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.MONOSPACE
                textSize =
                    TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_SP,
                        10.5f,
                        resources.displayMetrics,
                    ).coerceAtMost(15f * density)
                color = Color.WHITE
            }
        private val pillRect = RectF()

        private val frameRunnable =
            object : Runnable {
                override fun run() {
                    if (!animating) return
                    val keepGoing = state.step(SystemClock.uptimeMillis())
                    invalidate()
                    if (keepGoing && isAttachedToWindow) {
                        postOnAnimation(this)
                    } else {
                        animating = false
                    }
                }
            }

        fun ensureAnimating() {
            if (!animating) {
                animating = true
                postOnAnimation(frameRunnable)
            } else {
                postInvalidateOnAnimation()
            }
        }

        fun stopAnimating() {
            animating = false
            removeCallbacks(frameRunnable)
        }

        override fun onDetachedFromWindow() {
            stopAnimating()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val nowMs = SystemClock.uptimeMillis()
            val cx = state.currentX.coerceIn(0f, w)
            val cy = state.currentY.coerceIn(0f, h)
            val baseR = Color.red(spec.color)
            val baseG = Color.green(spec.color)
            val baseB = Color.blue(spec.color)

            val flash = state.lineFlashAlpha
            val lockDim = 1f - 0.6f * state.lockAlpha
            val effectiveLineOpacity = ((spec.opacity * lockDim) + 0.15f * flash).coerceIn(0f, 1f)
            val lineAlpha = (effectiveLineOpacity * 255f).roundToInt().coerceIn(0, 255)
            val casingAlpha = (effectiveLineOpacity * 88f).roundToInt().coerceIn(0, 105)

            // 1. Full-screen solid crosshair lines (gap = 0, fade = 0, thickness = 1dp, dimmed when locked)
            lineCasingPaint.color = Color.argb(casingAlpha, 12, 16, 14)
            canvas.drawLine(0f, cy, w, cy, lineCasingPaint)
            canvas.drawLine(cx, 0f, cx, h, lineCasingPaint)

            linePaint.color = Color.argb(lineAlpha, baseR, baseG, baseB)
            canvas.drawLine(0f, cy, w, cy, linePaint)
            canvas.drawLine(cx, 0f, cx, h, linePaint)

            // 2. Target-lock measuring corner brackets (targetEffect = "lock")
            if (spec.targetLockEnabled && state.lockAlpha > 0.001f) {
                drawTargetLockBrackets(canvas, w, h, baseR, baseG, baseB)
            }

            // 3. Precision reticle cursor (hideCursor = false)
            if (!spec.hideCursor) {
                drawReticleCursor(canvas, cx, cy, baseR, baseG, baseB, effectiveLineOpacity)
            }

            // 4. Live edge coordinates (showCoordinates = true; fades out while locked)
            if (spec.showCoordinates && state.lockAlpha < 0.999f) {
                drawEdgeCoordinates(canvas, w, h, cx, cy, (spec.opacity * (1f - state.lockAlpha)).coerceIn(0f, 1f))
            }

            // 5. Click pulse expanding ring (0.55s, 3 + 30*eased dp, (1-t)^2) + fading step badge
            if (spec.clickPulse && state.pulses.isNotEmpty()) {
                drawClickPulses(canvas, w, h, nowMs, baseR, baseG, baseB)
            }
        }

        private fun drawTargetLockBrackets(
            canvas: Canvas,
            w: Float,
            h: Float,
            baseR: Int,
            baseG: Int,
            baseB: Int,
        ) {
            val alpha = (state.lockAlpha * spec.opacity).coerceIn(0f, 1f)
            val pad = 6f * density
            val left = (state.lockLeft - pad).coerceIn(2f, w - 2f)
            val top = (state.lockTop - pad).coerceIn(2f, h - 2f)
            val right = (state.lockRight + pad).coerceIn(left + 6f, w - 2f)
            val bottom = (state.lockBottom + pad).coerceIn(top + 6f, h - 2f)
            val boxW = right - left
            val boxH = bottom - top

            val arm = minOf(14f * density, boxW / 3f, boxH / 3f).coerceAtLeast(5f * density)
            bracketCasingPaint.strokeWidth = (maxOf(1.5f, spec.thicknessDp) + 1.6f) * density
            bracketCasingPaint.color = Color.argb((110f * alpha).roundToInt().coerceIn(0, 128), 10, 14, 12)
            bracketPaint.strokeWidth = maxOf(1.5f, spec.thicknessDp) * density
            bracketPaint.color = Color.argb((255f * alpha).roundToInt().coerceIn(0, 255), baseR, baseG, baseB)

            drawCornerSet(canvas, left, top, right, bottom, arm, bracketCasingPaint)
            drawCornerSet(canvas, left, top, right, bottom, arm, bracketPaint)

            // React Bits white solid tag showing target dimensions (`W × H`)
            if (spec.showCoordinates && state.lockWidthPx > 0 && state.lockHeightPx > 0 && alpha > 0.1f) {
                val dimText = "${state.lockWidthPx} × ${state.lockHeightPx}"
                val preferBelow = bottom + 24f * density < h
                val tagY = if (preferBelow) bottom + 14f * density else (top - 14f * density).coerceAtLeast(14f * density)
                val tagX = ((left + right) * 0.5f).coerceIn(44f * density, (w - 44f * density).coerceAtLeast(44f * density))
                drawReactBitsTag(canvas, dimText, tagX, tagY, alpha = alpha)
            }
        }

        private fun drawCornerSet(
            canvas: Canvas,
            l: Float,
            t: Float,
            r: Float,
            b: Float,
            arm: Float,
            paint: Paint,
        ) {
            // Top-left
            canvas.drawLine(l, t, l + arm, t, paint)
            canvas.drawLine(l, t, l, t + arm, paint)
            // Top-right
            canvas.drawLine(r - arm, t, r, t, paint)
            canvas.drawLine(r, t, r, t + arm, paint)
            // Bottom-left
            canvas.drawLine(l, b - arm, l, b, paint)
            canvas.drawLine(l, b, l + arm, b, paint)
            // Bottom-right
            canvas.drawLine(r - arm, b, r, b, paint)
            canvas.drawLine(r, b - arm, r, b, paint)
        }

        private fun drawReticleCursor(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            baseR: Int,
            baseG: Int,
            baseB: Int,
            opacity: Float,
        ) {
            val radius = 15f * density * state.cursorScale
            val ringAlpha = (opacity * 220f).roundToInt().coerceIn(0, 235)
            val casingAlpha = (opacity * 105f).roundToInt().coerceIn(0, 120)

            reticleRingCasingPaint.color = Color.argb(casingAlpha, 12, 16, 14)
            canvas.drawCircle(cx, cy, radius, reticleRingCasingPaint)

            reticleRingPaint.color = Color.argb(ringAlpha, baseR, baseG, baseB)
            canvas.drawCircle(cx, cy, radius, reticleRingPaint)

            // 4 micro aiming ticks inward from ring perimeter
            val tickLen = 3.5f * density
            canvas.drawLine(cx - radius, cy, cx - radius + tickLen, cy, reticleRingPaint)
            canvas.drawLine(cx + radius - tickLen, cy, cx + radius, cy, reticleRingPaint)
            canvas.drawLine(cx, cy - radius, cx, cy - radius + tickLen, reticleRingPaint)
            canvas.drawLine(cx, cy + radius - tickLen, cx, cy + radius, reticleRingPaint)

            // Crisp 2dp center intersection pip
            reticleDotPaint.color = Color.argb(casingAlpha, 12, 16, 14)
            canvas.drawCircle(cx, cy, 3f * density, reticleDotPaint)
            reticleDotPaint.color = Color.argb(245, baseR, baseG, baseB)
            canvas.drawCircle(cx, cy, 1.9f * density, reticleDotPaint)
        }

        private fun drawEdgeCoordinates(
            canvas: Canvas,
            w: Float,
            h: Float,
            cx: Float,
            cy: Float,
            alpha: Float,
        ) {
            if (alpha <= 0.02f) return
            val xLabel = cx.roundToInt().toString()
            val yLabel = cy.roundToInt().toString()

            val xPillY = if (cy > h * 0.86f) 26f * density else (h - 18f * density).coerceAtLeast(26f * density)
            val xPillX = cx.coerceIn(28f * density, (w - 28f * density).coerceAtLeast(28f * density))
            drawReactBitsTag(canvas, xLabel, xPillX, xPillY, alpha = alpha)

            val yTextW = coordTextPaint.measureText(yLabel) + 10f * density
            val yPillX =
                if (cx < w * 0.22f) {
                    (w - yTextW * 0.5f - 8f * density).coerceAtLeast(yTextW * 0.5f)
                } else {
                    yTextW * 0.5f + 8f * density
                }
            val yPillY = cy.coerceIn(40f * density, (h - 40f * density).coerceAtLeast(40f * density))
            drawReactBitsTag(canvas, yLabel, yPillX, yPillY, alpha = alpha)
        }

        private fun drawClickPulses(
            canvas: Canvas,
            w: Float,
            h: Float,
            nowMs: Long,
            baseR: Int,
            baseG: Int,
            baseB: Int,
        ) {
            for (pulse in state.pulses) {
                val elapsed = (nowMs - pulse.startMs).coerceAtLeast(0L)

                // Exact React Bits Crosshair.jsx clickPulse: duration=0.55s, r = 3 + 30*(1-(1-t)^3), alpha = (1-t)^2 * opacity
                if (elapsed < CrosshairMotionState.PRIMARY_PULSE_DURATION_MS) {
                    val t = elapsed.toFloat() / CrosshairMotionState.PRIMARY_PULSE_DURATION_MS
                    val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                    val radius = (3f + 30f * eased) * density
                    val ringAlpha = ((1f - t) * (1f - t) * spec.opacity * 255f).roundToInt().coerceIn(0, 255)
                    val strokeW = maxOf(1f, spec.thicknessDp) * density

                    pulsePaint.strokeWidth = strokeW + 1.4f * density
                    pulsePaint.color = Color.argb((ringAlpha * 0.38f).roundToInt(), 10, 14, 12)
                    canvas.drawCircle(pulse.x, pulse.y, radius, pulsePaint)

                    pulsePaint.strokeWidth = strokeW
                    pulsePaint.color = Color.argb(ringAlpha, baseR, baseG, baseB)
                    canvas.drawCircle(pulse.x, pulse.y, radius, pulsePaint)
                }

                // Brief fading step badge
                if (elapsed < CrosshairMotionState.GHOST_TAG_DURATION_MS) {
                    val t = elapsed.toFloat() / CrosshairMotionState.GHOST_TAG_DURATION_MS
                    val tagAlpha =
                        when {
                            t < 0.12f -> t / 0.12f
                            t > 0.65f -> ((1f - t) / 0.35f).coerceIn(0f, 1f)
                            else -> 1f
                        }
                    val rise = 14f * density * t
                    val label = "#${pulse.stepNumber}"
                    val tagX = pulse.x.coerceIn(32f * density, (w - 32f * density).coerceAtLeast(32f * density))
                    val tagY = (pulse.y - 24f * density - rise).coerceIn(28f * density, (h - 28f * density).coerceAtLeast(28f * density))
                    drawReactBitsTag(canvas, label, tagX, tagY, alpha = tagAlpha * spec.opacity)
                }
            }
        }

        /** Matches React Bits `Crosshair.jsx` `tag()`: crisp solid white badge with `#0a0a0a` monospace ink. */
        private fun drawReactBitsTag(
            canvas: Canvas,
            text: String,
            centerX: Float,
            centerY: Float,
            alpha: Float,
        ) {
            val a = alpha.coerceIn(0f, 1f)
            if (a <= 0.02f) return
            val widthPx = coordTextPaint.measureText(text) + 10f * density
            val heightPx = 16f * density
            val halfW = widthPx * 0.5f
            val halfH = heightPx * 0.5f
            pillRect.set(centerX - halfW, centerY - halfH, centerX + halfW, centerY + halfH)
            val corner = 3f * density

            pillBgPaint.color = Color.argb((255f * a).roundToInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawRoundRect(pillRect, corner, corner, pillBgPaint)

            pillStrokePaint.color = Color.argb((58f * a).roundToInt().coerceIn(0, 72), 10, 10, 10)
            canvas.drawRoundRect(pillRect, corner, corner, pillStrokePaint)

            coordTextPaint.color = Color.argb((255f * a).roundToInt().coerceIn(0, 255), 10, 10, 10)
            val fm = coordTextPaint.fontMetrics
            val baseline = centerY - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(text, centerX - (widthPx - 10f * density) * 0.5f, baseline, coordTextPaint)
        }
    }

    companion object {
        private const val HANDLE_SIZE_DP = 64f
        private const val TARGET_LOOKUP_INTERVAL_MS = 110L
    }
}

/**
 * Trusted `system_server` (`TYPE_MAGNIFICATION_OVERLAY`) unified live-recording HUD +
 * React Bits Crosshair overlay for LSPosed-only mode (zero Accessibility required).
 * Touch hit-testing is non-blocking and lock-free so [AutomationEngine.filter] can route
 * reticle drags and HUD button taps directly while passing all other touches straight through
 * to BOTH the underlying app AND live gesture recording.
 */
internal class SystemCrosshairOverlay(
    private val context: Context,
    private val onFailure: (Int) -> Unit,
) {
    enum class HitTarget {
        NONE,
        RETICLE,
        BAR_HEADER,
        BTN_SIM_TAP,
        BTN_BACK,
        BTN_TOGGLE_CROSSHAIR,
        BTN_UNDO,
        BTN_SAVE,
        BTN_CANCEL,
    }

    private val main = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val reticleHitRadiusPx = 32f * density

    @Volatile private var view: SystemCrosshairView? = null

    @Volatile private var screenW: Int = 1080

    @Volatile private var screenH: Int = 2400

    @Volatile private var recordedCount: Int = 0

    @Volatile private var lastStepHint: String = ""

    @Volatile private var barLeft: Float = 0f

    @Volatile private var barTop: Float = 0f

    @Volatile private var barWidth: Float = 0f

    @Volatile private var barHeight: Float = 0f

    @Volatile private var headerBottom: Float = 0f

    @Volatile private var pressedTarget: HitTarget = HitTarget.NONE

    private val btnSimTapRect = RectF()
    private val btnBackRect = RectF()
    private val btnToggleCrosshairRect = RectF()
    private val btnUndoRect = RectF()
    private val btnSaveRect = RectF()
    private val btnCancelRect = RectF()
    private var motionState = CrosshairMotionState(540f, 1200f)

    @Volatile private var currentAimX: Float = 540f

    @Volatile private var currentAimY: Float = 1200f

    @Volatile var isShowing: Boolean = false
        private set

    @Volatile var crosshairVisible: Boolean = true
        private set

    val aimX: Float get() = currentAimX
    val aimY: Float get() = currentAimY

    fun show(
        sessionToken: Int,
        width: Int,
        height: Int,
        showCrosshair: Boolean = true,
    ) {
        val w = width.coerceAtLeast(360)
        val h = height.coerceAtLeast(640)
        screenW = w
        screenH = h
        recordedCount = 0
        lastStepHint = ""
        crosshairVisible = showCrosshair
        pressedTarget = HitTarget.NONE
        val initX = w * 0.5f
        val initY = h * 0.54f
        currentAimX = initX
        currentAimY = initY
        motionState = CrosshairMotionState(initialX = initX, initialY = initY)
        motionState.setLockedTarget(if (showCrosshair) syntheticLockBox(initX, initY) else null)
        initBarGeometry(w, h)
        isShowing = true

        main.post {
            removeImmediate()
            if (!isShowing) return@post
            try {
                val overlay = SystemCrosshairView(context)
                val params =
                    WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        // TYPE_MAGNIFICATION_OVERLAY (2027), same trusted system surface as OneHandPointer & AutomationIndicator.
                        2027,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                        PixelFormat.TRANSLUCENT,
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                        VersionCompat.applyCutoutModeAlways(this)
                        setTitle("EdgeGesture recorder crosshair")
                    }
                context.getSystemService(WindowManager::class.java).addView(overlay, params)
                view = overlay
                OverlayMotion.animateOverlayAppear(overlay)
                overlay.ensureAnimating()
            } catch (error: Throwable) {
                DebugLog.info("system crosshair add failed: ${error.message}")
                isShowing = false
                removeImmediate()
                onFailure(sessionToken)
            }
        }
    }

    fun hide(confirmed: Boolean = false) {
        isShowing = false
        pressedTarget = HitTarget.NONE
        main.post {
            val current = view ?: return@post
            view = null
            current.stopAnimating()
            if (!current.isAttachedToWindow) {
                current.animate().cancel()
                runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(current) }
                return@post
            }
            OverlayMotion.animateOverlayDismiss(current, confirmed = confirmed) {
                runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(current) }
            }
        }
    }

    private fun removeImmediate() {
        val current = view ?: return
        view = null
        current.stopAnimating()
        current.animate().cancel()
        runCatching { context.getSystemService(WindowManager::class.java).removeViewImmediate(current) }
    }

    fun setCrosshairVisible(visible: Boolean) {
        crosshairVisible = visible
        main.post {
            if (visible) {
                motionState.setLockedTarget(syntheticLockBox(currentAimX, currentAimY))
            } else {
                motionState.setDragging(false)
                motionState.setLockedTarget(null)
            }
            view?.ensureAnimating()
            view?.postInvalidateOnAnimation()
        }
    }

    fun hitTest(
        x: Float,
        y: Float,
    ): HitTarget {
        if (!isShowing) return HitTarget.NONE
        if (x >= barLeft && x <= barLeft + barWidth && y >= barTop && y <= barTop + barHeight) {
            return when {
                btnSimTapRect.contains(x, y) -> HitTarget.BTN_SIM_TAP
                btnBackRect.contains(x, y) -> HitTarget.BTN_BACK
                btnToggleCrosshairRect.contains(x, y) -> HitTarget.BTN_TOGGLE_CROSSHAIR
                btnUndoRect.contains(x, y) -> HitTarget.BTN_UNDO
                btnSaveRect.contains(x, y) -> HitTarget.BTN_SAVE
                btnCancelRect.contains(x, y) -> HitTarget.BTN_CANCEL
                y <= headerBottom -> HitTarget.BAR_HEADER
                else -> HitTarget.BAR_HEADER
            }
        }
        if (crosshairVisible && hypot(x - currentAimX, y - currentAimY) <= reticleHitRadiusPx) {
            return HitTarget.RETICLE
        }
        return HitTarget.NONE
    }

    fun setPressedTarget(target: HitTarget) {
        if (pressedTarget == target) return
        pressedTarget = target
        main.post { view?.postInvalidateOnAnimation() }
    }

    fun setDraggingReticle(dragging: Boolean) {
        main.post {
            motionState.setDragging(dragging)
            if (dragging) {
                motionState.setLockedTarget(null)
            } else if (crosshairVisible) {
                motionState.setLockedTarget(syntheticLockBox(currentAimX, currentAimY))
            }
            view?.ensureAnimating()
        }
    }

    fun updateAimPoint(
        x: Float,
        y: Float,
    ) {
        val cx = x.coerceIn(2f, (screenW - 2).coerceAtLeast(2).toFloat())
        val cy = y.coerceIn(2f, (screenH - 2).coerceAtLeast(2).toFloat())
        currentAimX = cx
        currentAimY = cy
        main.post {
            motionState.setTarget(cx, cy, immediate = false)
            view?.ensureAnimating()
        }
    }

    /** Smoothly glides the overlaid crosshair to follow real finger touches during live recording. */
    fun followLiveTouch(
        x: Float,
        y: Float,
        touching: Boolean,
    ) {
        if (!isShowing || !crosshairVisible) return
        val cx = x.coerceIn(2f, (screenW - 2).coerceAtLeast(2).toFloat())
        val cy = y.coerceIn(2f, (screenH - 2).coerceAtLeast(2).toFloat())
        currentAimX = cx
        currentAimY = cy
        main.post {
            motionState.setTarget(cx, cy, immediate = false)
            motionState.setDragging(touching)
            motionState.setLockedTarget(if (touching) null else syntheticLockBox(cx, cy))
            view?.ensureAnimating()
        }
    }

    fun moveBarBy(
        dx: Float,
        dy: Float,
    ) {
        val nextLeft = (barLeft + dx).coerceIn(8f * density, (screenW - barWidth - 8f * density).coerceAtLeast(8f * density))
        val nextTop = (barTop + dy).coerceIn(28f * density, (screenH - barHeight - 28f * density).coerceAtLeast(28f * density))
        barLeft = nextLeft
        barTop = nextTop
        updateButtonRects()
        main.post { view?.postInvalidateOnAnimation() }
    }

    fun updateRecordedCount(
        count: Int,
        hint: String = "",
    ) {
        recordedCount = count
        lastStepHint = hint
        main.post { view?.postInvalidateOnAnimation() }
    }

    fun triggerClickPulse(
        x: Float,
        y: Float,
        stepNumber: Int,
        hint: String = "",
    ) {
        recordedCount = stepNumber
        if (hint.isNotEmpty()) lastStepHint = hint
        main.post {
            if (crosshairVisible) {
                motionState.setLockedTarget(syntheticLockBox(x, y))
            }
            motionState.triggerClickPulse(x, y, SystemClock.uptimeMillis(), stepNumber)
            view?.ensureAnimating()
        }
    }

    private fun syntheticLockBox(
        x: Float,
        y: Float,
    ): AccessibilityNodeFinder.TargetNodeBox {
        val half = (22f * density).roundToInt()
        val l = (x.roundToInt() - half).coerceIn(0, screenW)
        val t = (y.roundToInt() - half).coerceIn(0, screenH)
        val r = (x.roundToInt() + half).coerceIn(l + 4, screenW)
        val b = (y.roundToInt() + half).coerceIn(t + 4, screenH)
        return AccessibilityNodeFinder.TargetNodeBox(left = l, top = t, right = r, bottom = b, label = "LOCK")
    }

    private fun initBarGeometry(
        w: Int,
        h: Int,
    ) {
        val bw = (w - 24f * density).coerceIn(272f * density, 360f * density)
        val bh = 122f * density
        barWidth = bw
        barHeight = bh
        barLeft = (w - bw) * 0.5f
        barTop = (44f * density).coerceAtMost((h - bh - 32f * density).coerceAtLeast(24f * density))
        updateButtonRects()
    }

    private fun updateButtonRects() {
        val padH = 10f * density
        val headerH = 32f * density
        headerBottom = barTop + headerH
        val rowGap = 6f * density
        val colGap = 6f * density
        val btnH = 34f * density
        val row1Top = headerBottom + 4f * density
        val row1Bottom = row1Top + btnH
        val row2Top = row1Bottom + rowGap
        val row2Bottom = row2Top + btnH
        val innerW = (barWidth - padH * 2f - colGap * 2f).coerceAtLeast(150f * density)

        // Row 1: Sim Tap (42%) | Back (31%) | Crosshair Toggle (27%)
        val wSim = innerW * 0.42f
        val wBack = innerW * 0.31f
        val wToggle = innerW - wSim - wBack
        var x1 = barLeft + padH
        btnSimTapRect.set(x1, row1Top, x1 + wSim, row1Bottom)
        x1 += wSim + colGap
        btnBackRect.set(x1, row1Top, x1 + wBack, row1Bottom)
        x1 += wBack + colGap
        btnToggleCrosshairRect.set(x1, row1Top, x1 + wToggle, row1Bottom)

        // Row 2: Undo (28%) | Save (44%) | Cancel (28%)
        val wUndo = innerW * 0.28f
        val wSave = innerW * 0.44f
        val wCancel = innerW - wUndo - wSave
        var x2 = barLeft + padH
        btnUndoRect.set(x2, row2Top, x2 + wUndo, row2Bottom)
        x2 += wUndo + colGap
        btnSaveRect.set(x2, row2Top, x2 + wSave, row2Bottom)
        x2 += wSave + colGap
        btnCancelRect.set(x2, row2Top, x2 + wCancel, row2Bottom)
    }

    private inner class SystemCrosshairView(context: Context) : View(context) {
        private var animating = false
        private val spec = CrosshairSpec()

        private val lineCasingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.BUTT
                strokeWidth = (spec.thicknessDp + 1.6f) * density
            }
        private val linePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.BUTT
                strokeWidth = spec.thicknessDp * density
            }
        private val bracketCasingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.SQUARE
                strokeJoin = Paint.Join.MITER
                strokeWidth = 3.4f * density
            }
        private val bracketPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.SQUARE
                strokeJoin = Paint.Join.MITER
                strokeWidth = 1.75f * density
            }
        private val reticleRingCasingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.6f * density
            }
        private val reticleRingPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.25f * density
            }
        private val reticleDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val pillStrokePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (0.9f * density).coerceAtLeast(1f)
            }
        private val coordTextPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.MONOSPACE
                textSize = 11f * density
                color = Color.WHITE
            }
        private val hudHeaderPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 11.5f * density
                color = Color.WHITE
                isFakeBoldText = true
            }
        private val hudBtnPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 11.5f * density
                isFakeBoldText = true
            }
        private val tempRect = RectF()

        private val frameRunnable =
            object : Runnable {
                override fun run() {
                    if (!animating) return
                    val keepGoing = motionState.step(SystemClock.uptimeMillis())
                    invalidate()
                    if (keepGoing && isAttachedToWindow) {
                        postOnAnimation(this)
                    } else {
                        animating = false
                    }
                }
            }

        fun ensureAnimating() {
            if (!animating) {
                animating = true
                postOnAnimation(frameRunnable)
            } else {
                postInvalidateOnAnimation()
            }
        }

        fun stopAnimating() {
            animating = false
            removeCallbacks(frameRunnable)
        }

        override fun onDetachedFromWindow() {
            stopAnimating()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val nowMs = SystemClock.uptimeMillis()
            val cx = motionState.currentX.coerceIn(0f, w)
            val cy = motionState.currentY.coerceIn(0f, h)
            val flash = motionState.lineFlashAlpha
            val lockDim = 1f - 0.6f * motionState.lockAlpha
            val effectiveOpacity = ((spec.opacity * lockDim) + 0.15f * flash).coerceIn(0f, 1f)
            val lineAlpha = (effectiveOpacity * 255f).roundToInt().coerceIn(0, 255)
            val casingAlpha = (effectiveOpacity * 88f).roundToInt().coerceIn(0, 105)

            if (crosshairVisible) {
                // 1. Solid full-screen crosshair lines (thickness=1dp, opacity=0.85, gap=0, fade=0, dimmed on lock)
                lineCasingPaint.color = Color.argb(casingAlpha, 12, 16, 14)
                canvas.drawLine(0f, cy, w, cy, lineCasingPaint)
                canvas.drawLine(cx, 0f, cx, h, lineCasingPaint)

                linePaint.color = Color.argb(lineAlpha, 255, 255, 255)
                canvas.drawLine(0f, cy, w, cy, linePaint)
                canvas.drawLine(cx, 0f, cx, h, linePaint)

                // 2. Target-lock corner brackets (matches Crosshair.jsx: 6dp pad, arm=min(14, w/3, h/3), stroke>=1.5dp)
                if (motionState.lockAlpha > 0.001f) {
                    val a = (motionState.lockAlpha * spec.opacity).coerceIn(0f, 1f)
                    val pad = 6f * density
                    val l = (motionState.lockLeft - pad).coerceIn(2f, w - 2f)
                    val t = (motionState.lockTop - pad).coerceIn(2f, h - 2f)
                    val r = (motionState.lockRight + pad).coerceIn(l + 6f, w - 2f)
                    val b = (motionState.lockBottom + pad).coerceIn(t + 6f, h - 2f)
                    val arm = minOf(14f * density, (r - l) / 3f, (b - t) / 3f).coerceAtLeast(5f * density)
                    bracketCasingPaint.strokeWidth = (maxOf(1.5f, spec.thicknessDp) + 1.6f) * density
                    bracketCasingPaint.color = Color.argb((110f * a).roundToInt(), 10, 14, 12)
                    bracketPaint.strokeWidth = maxOf(1.5f, spec.thicknessDp) * density
                    bracketPaint.color = Color.argb((255f * a).roundToInt(), 255, 255, 255)
                    drawCorners(canvas, l, t, r, b, arm, bracketCasingPaint)
                    drawCorners(canvas, l, t, r, b, arm, bracketPaint)
                    if (a > 0.12f) {
                        val coordTag = "${cx.roundToInt()} , ${cy.roundToInt()}"
                        val preferBelow = b + 24f * density < h
                        val tagY = if (preferBelow) b + 14f * density else (t - 14f * density).coerceAtLeast(14f * density)
                        val tagX = ((l + r) * 0.5f).coerceIn(44f * density, (w - 44f * density).coerceAtLeast(44f * density))
                        drawReactBitsTag(canvas, coordTag, tagX, tagY, a)
                    }
                }

                // 3. Precision reticle cursor (hideCursor=false)
                val radius = 15f * density * motionState.cursorScale
                reticleRingCasingPaint.color = Color.argb((effectiveOpacity * 105f).roundToInt(), 12, 16, 14)
                canvas.drawCircle(cx, cy, radius, reticleRingCasingPaint)
                reticleRingPaint.color = Color.argb((effectiveOpacity * 225f).roundToInt(), 255, 255, 255)
                canvas.drawCircle(cx, cy, radius, reticleRingPaint)
                val tickLen = 3.5f * density
                canvas.drawLine(cx - radius, cy, cx - radius + tickLen, cy, reticleRingPaint)
                canvas.drawLine(cx + radius - tickLen, cy, cx + radius, cy, reticleRingPaint)
                canvas.drawLine(cx, cy - radius, cx, cy - radius + tickLen, reticleRingPaint)
                canvas.drawLine(cx, cy + radius - tickLen, cx, cy + radius, reticleRingPaint)
                reticleDotPaint.color = Color.argb(115, 12, 16, 14)
                canvas.drawCircle(cx, cy, 3f * density, reticleDotPaint)
                reticleDotPaint.color = Color.argb(245, 255, 255, 255)
                canvas.drawCircle(cx, cy, 1.9f * density, reticleDotPaint)

                // 4. Live edge coordinates (React Bits solid white tags, fades out on lock)
                if (motionState.lockAlpha < 0.999f) {
                    val coordAlpha = (spec.opacity * (1f - motionState.lockAlpha)).coerceIn(0f, 1f)
                    val xLabel = cx.roundToInt().toString()
                    val yLabel = cy.roundToInt().toString()
                    val xPillY = if (cy > h * 0.86f) 26f * density else (h - 18f * density).coerceAtLeast(26f * density)
                    val xPillX = cx.coerceIn(28f * density, (w - 28f * density).coerceAtLeast(28f * density))
                    drawReactBitsTag(canvas, xLabel, xPillX, xPillY, coordAlpha)
                    val yTextW = coordTextPaint.measureText(yLabel) + 10f * density
                    val yPillX =
                        if (cx < w * 0.22f) {
                            (w - yTextW * 0.5f - 8f * density).coerceAtLeast(yTextW * 0.5f)
                        } else {
                            yTextW * 0.5f + 8f * density
                        }
                    val yPillY = cy.coerceIn(40f * density, (h - 40f * density).coerceAtLeast(40f * density))
                    drawReactBitsTag(canvas, yLabel, yPillX, yPillY, coordAlpha)
                }
            }

            // 5. Exact React Bits clickPulse (0.55s, 3 + 30*(1-(1-t)^3) dp, (1-t)^2 * opacity) + step badge
            for (pulse in motionState.pulses) {
                val elapsed = (nowMs - pulse.startMs).coerceAtLeast(0L)
                if (elapsed < CrosshairMotionState.PRIMARY_PULSE_DURATION_MS) {
                    val t = elapsed.toFloat() / CrosshairMotionState.PRIMARY_PULSE_DURATION_MS
                    val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                    val rPulse = (3f + 30f * eased) * density
                    val aPulse = ((1f - t) * (1f - t) * spec.opacity * 255f).roundToInt().coerceIn(0, 255)
                    val sw = maxOf(1f, spec.thicknessDp) * density
                    pulsePaint.strokeWidth = sw + 1.4f * density
                    pulsePaint.color = Color.argb((aPulse * 0.38f).roundToInt(), 10, 14, 12)
                    canvas.drawCircle(pulse.x, pulse.y, rPulse, pulsePaint)
                    pulsePaint.strokeWidth = sw
                    pulsePaint.color = Color.argb(aPulse, 255, 255, 255)
                    canvas.drawCircle(pulse.x, pulse.y, rPulse, pulsePaint)
                }
                if (elapsed < CrosshairMotionState.GHOST_TAG_DURATION_MS) {
                    val t = elapsed.toFloat() / CrosshairMotionState.GHOST_TAG_DURATION_MS
                    val tagAlpha =
                        when {
                            t < 0.12f -> t / 0.12f
                            t > 0.65f -> ((1f - t) / 0.35f).coerceIn(0f, 1f)
                            else -> 1f
                        }
                    val rise = 14f * density * t
                    val label = "#${pulse.stepNumber}"
                    val tagX = pulse.x.coerceIn(32f * density, (w - 32f * density).coerceAtLeast(32f * density))
                    val tagY = (pulse.y - 24f * density - rise).coerceIn(28f * density, (h - 28f * density).coerceAtLeast(28f * density))
                    drawReactBitsTag(canvas, label, tagX, tagY, tagAlpha * spec.opacity)
                }
            }

            // 6. Floating compact HUD bar
            drawHudBar(canvas, cx, cy)
        }

        private fun drawHudBar(
            canvas: Canvas,
            cx: Float,
            cy: Float,
        ) {
            tempRect.set(barLeft, barTop, barLeft + barWidth, barTop + barHeight)
            val corner = 20f * density
            pillBgPaint.color = Color.argb(238, 22, 28, 24)
            canvas.drawRoundRect(tempRect, corner, corner, pillBgPaint)
            pillStrokePaint.color = Color.argb(110, 125, 216, 164)
            canvas.drawRoundRect(tempRect, corner, corner, pillStrokePaint)

            // Recording red pulse dot + status header
            val headerCy = barTop + 17f * density
            reticleDotPaint.color = Color.rgb(255, 118, 108)
            canvas.drawCircle(barLeft + 17f * density, headerCy, 4f * density, reticleDotPaint)

            val hintSuffix = if (lastStepHint.isNotBlank()) " · $lastStepHint" else ""
            val coordPart = if (crosshairVisible) " (${cx.roundToInt()},${cy.roundToInt()})" else ""
            val headerText =
                t(
                    "手势实录 · ${recordedCount}步$coordPart$hintSuffix",
                    "Live Rec · $recordedCount$coordPart$hintSuffix",
                )
            val fm = hudHeaderPaint.fontMetrics
            val baseline = headerCy - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(headerText, barLeft + 27f * density, baseline, hudHeaderPaint)

            // Row 1: Sim Tap | Back | Crosshair Toggle
            drawHudButton(
                canvas,
                btnSimTapRect,
                t("模拟点击(音量+)", "Sim Tap (Vol+)"),
                bg =
                    if (!crosshairVisible) {
                        Color.argb(26, 255, 255, 255)
                    } else if (pressedTarget == HitTarget.BTN_SIM_TAP) {
                        Color.rgb(156, 232, 188)
                    } else {
                        Color.rgb(125, 216, 164)
                    },
                fg = if (!crosshairVisible) Color.argb(120, 220, 226, 222) else Color.rgb(0, 52, 30),
            )
            drawHudButton(
                canvas,
                btnBackRect,
                t("系统返回", "Back"),
                bg = if (pressedTarget == HitTarget.BTN_BACK) Color.argb(105, 166, 204, 223) else Color.argb(54, 166, 204, 223),
                fg = Color.rgb(206, 234, 248),
            )
            drawHudButton(
                canvas,
                btnToggleCrosshairRect,
                if (crosshairVisible) t("十字:开", "Aim:On") else t("十字:关", "Aim:Off"),
                bg =
                    if (pressedTarget == HitTarget.BTN_TOGGLE_CROSSHAIR) {
                        Color.argb(105, 255, 255, 255)
                    } else if (crosshairVisible) {
                        Color.argb(60, 255, 255, 255)
                    } else {
                        Color.argb(30, 255, 255, 255)
                    },
                fg = if (crosshairVisible) Color.WHITE else Color.argb(180, 220, 226, 222),
            )

            // Row 2: Undo | Save (Vol-) | Cancel
            drawHudButton(
                canvas,
                btnUndoRect,
                t("撤销", "Undo"),
                bg = if (pressedTarget == HitTarget.BTN_UNDO) Color.argb(95, 255, 255, 255) else Color.argb(42, 255, 255, 255),
                fg = Color.rgb(228, 234, 229),
            )
            drawHudButton(
                canvas,
                btnSaveRect,
                t("保存 (音量-)", "Save (Vol-)"),
                bg = if (pressedTarget == HitTarget.BTN_SAVE) Color.argb(120, 125, 216, 164) else Color.argb(72, 125, 216, 164),
                fg = Color.rgb(204, 248, 222),
            )
            drawHudButton(
                canvas,
                btnCancelRect,
                t("取消", "Cancel"),
                bg = if (pressedTarget == HitTarget.BTN_CANCEL) Color.argb(90, 255, 180, 171) else Color.argb(40, 255, 180, 171),
                fg = Color.rgb(255, 180, 171),
            )
        }

        private fun drawHudButton(
            canvas: Canvas,
            rect: RectF,
            label: String,
            bg: Int,
            fg: Int,
        ) {
            val r = 12f * density
            pillBgPaint.color = bg
            canvas.drawRoundRect(rect, r, r, pillBgPaint)
            hudBtnPaint.color = fg
            val tw = hudBtnPaint.measureText(label)
            val fm = hudBtnPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(label, rect.centerX() - tw * 0.5f, baseline, hudBtnPaint)
        }

        private fun drawCorners(
            canvas: Canvas,
            l: Float,
            t: Float,
            r: Float,
            b: Float,
            arm: Float,
            paint: Paint,
        ) {
            canvas.drawLine(l, t, l + arm, t, paint)
            canvas.drawLine(l, t, l, t + arm, paint)
            canvas.drawLine(r - arm, t, r, t, paint)
            canvas.drawLine(r, t, r, t + arm, paint)
            canvas.drawLine(l, b - arm, l, b, paint)
            canvas.drawLine(l, b, l + arm, b, paint)
            canvas.drawLine(r - arm, b, r, b, paint)
            canvas.drawLine(r, b - arm, r, b, paint)
        }

        private fun drawReactBitsTag(
            canvas: Canvas,
            text: String,
            centerX: Float,
            centerY: Float,
            alpha: Float,
        ) {
            val a = alpha.coerceIn(0f, 1f)
            if (a <= 0.02f) return
            val widthPx = coordTextPaint.measureText(text) + 10f * density
            val heightPx = 16f * density
            val halfW = widthPx * 0.5f
            val halfH = heightPx * 0.5f
            tempRect.set(centerX - halfW, centerY - halfH, centerX + halfW, centerY + halfH)
            val corner = 3f * density
            pillBgPaint.color = Color.argb((255f * a).roundToInt().coerceIn(0, 255), 255, 255, 255)
            canvas.drawRoundRect(tempRect, corner, corner, pillBgPaint)
            pillStrokePaint.color = Color.argb((58f * a).roundToInt().coerceIn(0, 72), 10, 10, 10)
            canvas.drawRoundRect(tempRect, corner, corner, pillStrokePaint)
            coordTextPaint.color = Color.argb((255f * a).roundToInt().coerceIn(0, 255), 10, 10, 10)
            val fm = coordTextPaint.fontMetrics
            val baseline = centerY - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(text, centerX - (widthPx - 10f * density) * 0.5f, baseline, coordTextPaint)
        }
    }
}
