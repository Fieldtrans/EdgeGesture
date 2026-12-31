package com.example.edgegesture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.PathParser
import com.example.edgegesture.compat.VersionCompat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

private const val TYPE_MAGNIFICATION_OVERLAY = 2027
private const val ICON_CACHE_MAX_ENTRIES = 24
private const val LABEL_CACHE_MAX_ENTRIES = 48
private const val PIE_ICON_SIZE_DP = 32f
private const val PIE_EDGE_INSET_DP = 10f
private const val PIE_EXTRA_HIT_RADIUS_DP = 112f
private const val PIE_PIN_STAGGER_MS = 24L
private const val PIE_PIN_APPEAR_MS = 220L
private const val DAMPING_RATE = 20f
private const val PRESENCE_ENTER_RATE = 22f
private const val PRESENCE_EXIT_RATE = 18f
private const val MAX_FRAME_DT_SECONDS = 0.05f
private const val ANIMATION_SETTLE_EPSILON = 0.002f
private const val PIE_TAP_AUTO_DISMISS_MS = 10_000L
private const val GLASS_SPRING_STIFFNESS = 460f
private const val GLASS_SPRING_DAMPING = 15f
private const val GLASS_SPRING_IMPULSE = 4.6f

private val PIE_PIN_SPRING_INTERPOLATOR = OvershootInterpolator(1.35f)

private val sharedIconCache by lazy { LruCache<String, Bitmap>(ICON_CACHE_MAX_ENTRIES) }
private val sharedAppLabelCache by lazy { LruCache<String, String>(LABEL_CACHE_MAX_ENTRIES) }
private val iconLoaderExecutor by lazy {
    Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "EdgeGesture-PieIcon").apply {
            isDaemon = true
        }
    }
}

class PieMenuController(
    private val useAccessibilityLayer: Boolean,
) {
    private var mainHandler: Handler? = null
    private val stateLock = Any()
    private val pendingTouchSync = AtomicBoolean(false)

    @Volatile
    private var active = false

    @Volatile
    private var tapToSelectMode = false

    private var generation = 0L
    private var autoDismissRunnable: Runnable? = null
    private var sessionSide = PieGeometry.PieAnchorSide.LEFT
    private var sessionAnchorX = 0f
    private var sessionAnchorY = 0f
    private var sessionFingerX = 0f
    private var sessionFingerY = 0f
    private var sessionInnerRadiusPx = 0f
    private var sessionOuterRadiusPx = 0f
    private var sessionMaxHitRadiusPx = 0f
    private var sessionSelectedIndex = -1
    private var sessionConfig = PieMenuConfig()
    private var sessionCallback: ((PieSlot) -> Unit)? = null

    private var activeView: PieOverlayView? = null
    private var activeWindowManager: WindowManager? = null

    fun isActive(): Boolean = active

    fun isTapToSelectActive(): Boolean = active && tapToSelectMode

    fun show(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        anchorX: Float,
        anchorY: Float,
        config: PieMenuConfig,
        tapToSelect: Boolean = false,
        onActionSelected: (PieSlot) -> Unit,
    ) {
        val cleanConfig = config.sanitized()
        val side = edgeToPieAnchorSide(edge)
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val (screenWidth, screenHeight) = resolveScreenSize(context, windowManager)
        val outerRadiusPx = cleanConfig.outerRadiusDp * density
        val innerRadiusPx = cleanConfig.innerRadiusDp * density
        val edgeInsetPx = PIE_EDGE_INSET_DP * density
        val maxHitRadiusPx = outerRadiusPx + PIE_EXTRA_HIT_RADIUS_DP * density
        val (clampedX, clampedY) =
            PieGeometry.clampAnchor(
                side = side,
                rawX = anchorX,
                rawY = anchorY,
                screenWidth = screenWidth,
                screenHeight = screenHeight,
                outerRadiusPx = outerRadiusPx,
                edgeInsetPx = edgeInsetPx,
            )

        val currentGeneration: Long
        synchronized(stateLock) {
            generation += 1L
            currentGeneration = generation
            active = true
            tapToSelectMode = tapToSelect
            sessionSide = side
            sessionAnchorX = clampedX
            sessionAnchorY = clampedY
            sessionFingerX = clampedX
            sessionFingerY = clampedY
            sessionInnerRadiusPx = innerRadiusPx
            sessionOuterRadiusPx = outerRadiusPx
            sessionMaxHitRadiusPx = maxHitRadiusPx
            sessionSelectedIndex = -1
            sessionConfig = cleanConfig
            sessionCallback = onActionSelected
        }
        pendingTouchSync.set(false)

        val iconSizePx = (PIE_ICON_SIZE_DP * density).toInt().coerceAtLeast(24)
        prefetchAppResources(context, cleanConfig.slots, iconSizePx, currentGeneration)

        runOnMainThread {
            cancelAutoDismissOnMain()
            attachOverlayOnMain(
                context = context,
                windowManager = windowManager,
                screenWidth = screenWidth.toInt(),
                screenHeight = screenHeight.toInt(),
                targetGeneration = currentGeneration,
                tapToSelect = tapToSelect,
            )
            if (tapToSelect) {
                scheduleAutoDismissOnMain(currentGeneration)
            }
        }
    }

    fun updateTouch(
        context: Context,
        rawX: Float,
        rawY: Float,
    ) {
        if (!rawX.isFinite() || !rawY.isFinite()) return
        val shouldTickHaptic: Boolean
        synchronized(stateLock) {
            if (!active) return
            val newIndex =
                PieGeometry.hitTestSlot(
                    side = sessionSide,
                    anchorX = sessionAnchorX,
                    anchorY = sessionAnchorY,
                    touchX = rawX,
                    touchY = rawY,
                    innerRadiusPx = sessionInnerRadiusPx,
                    maxRadiusPx = sessionMaxHitRadiusPx,
                    slotCount = sessionConfig.slots.size,
                )
            sessionFingerX = rawX
            sessionFingerY = rawY
            val changed = newIndex != sessionSelectedIndex
            if (changed) {
                sessionSelectedIndex = newIndex
            }
            shouldTickHaptic = changed && newIndex >= 0
        }

        if (shouldTickHaptic) {
            HapticEngine.perform(context, HapticEngine.HapticCue.THRESHOLD_TICK)
        }

        if (pendingTouchSync.compareAndSet(false, true)) {
            runOnMainThread {
                pendingTouchSync.set(false)
                syncPointerOnMain()
            }
        }
    }

    fun finish(
        context: Context,
        rawX: Float,
        rawY: Float,
    ): PieSlot? {
        val selectedSlot: PieSlot?
        val callback: ((PieSlot) -> Unit)?
        val finalFingerX: Float
        val finalFingerY: Float
        val finalIndex: Int
        val closingGeneration: Long

        synchronized(stateLock) {
            if (!active) return null
            val safeX = if (rawX.isFinite()) rawX else sessionFingerX
            val safeY = if (rawY.isFinite()) rawY else sessionFingerY
            finalIndex =
                PieGeometry.hitTestSlot(
                    side = sessionSide,
                    anchorX = sessionAnchorX,
                    anchorY = sessionAnchorY,
                    touchX = safeX,
                    touchY = safeY,
                    innerRadiusPx = sessionInnerRadiusPx,
                    maxRadiusPx = sessionMaxHitRadiusPx,
                    slotCount = sessionConfig.slots.size,
                )
            sessionFingerX = safeX
            sessionFingerY = safeY
            sessionSelectedIndex = finalIndex
            finalFingerX = safeX
            finalFingerY = safeY

            val candidate = sessionConfig.slots.getOrNull(finalIndex)
            selectedSlot = candidate?.takeIf { it.action != GestureConfig.ACTION_NONE }
            callback = sessionCallback
            active = false
            tapToSelectMode = false
            sessionCallback = null
            closingGeneration = generation
        }

        val confirmed = selectedSlot != null
        runOnMainThread {
            cancelAutoDismissOnMain()
            dismissOverlayOnMain(
                targetGeneration = closingGeneration,
                confirmed = confirmed,
                immediate = false,
                finalFingerX = finalFingerX,
                finalFingerY = finalFingerY,
                finalSelectedIndex = finalIndex,
            )
        }

        if (selectedSlot != null) {
            callback?.invoke(selectedSlot)
            return selectedSlot
        }
        HapticEngine.perform(context, HapticEngine.HapticCue.CANCEL)
        return null
    }

    fun cancel(immediate: Boolean = false) {
        val wasActive: Boolean
        val cancelGeneration: Long
        synchronized(stateLock) {
            wasActive = active
            active = false
            tapToSelectMode = false
            sessionCallback = null
            generation += 1L
            cancelGeneration = generation
        }
        pendingTouchSync.set(false)

        runOnMainThread {
            cancelAutoDismissOnMain()
            val view = activeView ?: return@runOnMainThread
            val wm = activeWindowManager
            if (immediate || !wasActive) {
                view.cancelAnimations()
                removeOverlayViewSafe(wm, view)
                if (activeView === view) {
                    activeView = null
                    activeWindowManager = null
                }
            } else {
                activeView = null
                activeWindowManager = null
                view.animateDismiss(confirmed = false) {
                    removeOverlayViewSafe(wm, view)
                }
            }
            if (cancelGeneration != generation) {
                return@runOnMainThread
            }
        }
    }

    private fun attachOverlayOnMain(
        context: Context,
        windowManager: WindowManager,
        screenWidth: Int,
        screenHeight: Int,
        targetGeneration: Long,
        tapToSelect: Boolean,
    ) {
        val side: PieGeometry.PieAnchorSide
        val anchorX: Float
        val anchorY: Float
        val fingerX: Float
        val fingerY: Float
        val selectedIndex: Int
        val config: PieMenuConfig
        synchronized(stateLock) {
            if (!active || targetGeneration != generation) return
            side = sessionSide
            anchorX = sessionAnchorX
            anchorY = sessionAnchorY
            fingerX = sessionFingerX
            fingerY = sessionFingerY
            selectedIndex = sessionSelectedIndex
            config = sessionConfig
        }

        removeCurrentOverlayImmediateOnMain()

        val touchableOverlay = useAccessibilityLayer && tapToSelect
        val view =
            PieOverlayView(context).apply {
                bindState(
                    side = side,
                    anchorX = anchorX,
                    anchorY = anchorY,
                    config = config,
                    fingerX = fingerX,
                    fingerY = fingerY,
                    selectedIndex = selectedIndex,
                )
                if (touchableOverlay) {
                    setOnTouchListener { _, motionEvent ->
                        handleOverlayTouch(context, motionEvent)
                        true
                    }
                }
            }
        val params = createOverlayLayoutParams(useAccessibilityLayer, screenWidth, screenHeight, touchable = touchableOverlay)
        val added =
            runCatching {
                windowManager.addView(view, params)
                true
            }.getOrDefault(false)

        if (!added) {
            synchronized(stateLock) {
                if (targetGeneration == generation) {
                    active = false
                    tapToSelectMode = false
                    sessionCallback = null
                }
            }
            return
        }

        activeView = view
        activeWindowManager = windowManager
        view.animateAppear()
    }

    private fun handleOverlayTouch(
        context: Context,
        event: MotionEvent,
    ) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_MOVE,
            -> updateTouch(context, event.rawX, event.rawY)
            MotionEvent.ACTION_UP -> finish(context, event.rawX, event.rawY)
            MotionEvent.ACTION_CANCEL -> cancel(immediate = false)
        }
    }

    private fun scheduleAutoDismissOnMain(targetGeneration: Long) {
        val handler = ensureMainHandler() ?: return
        val runnable =
            Runnable {
                synchronized(stateLock) {
                    if (!active || targetGeneration != generation) return@Runnable
                }
                cancel(immediate = false)
            }
        autoDismissRunnable = runnable
        handler.postDelayed(runnable, PIE_TAP_AUTO_DISMISS_MS)
    }

    private fun cancelAutoDismissOnMain() {
        val runnable = autoDismissRunnable ?: return
        autoDismissRunnable = null
        ensureMainHandler()?.removeCallbacks(runnable)
    }

    private fun syncPointerOnMain() {
        val view = activeView ?: return
        val fingerX: Float
        val fingerY: Float
        val selectedIndex: Int
        synchronized(stateLock) {
            if (!active) return
            fingerX = sessionFingerX
            fingerY = sessionFingerY
            selectedIndex = sessionSelectedIndex
        }
        view.updatePointer(fingerX, fingerY, selectedIndex)
    }

    private fun dismissOverlayOnMain(
        targetGeneration: Long,
        confirmed: Boolean,
        immediate: Boolean,
        finalFingerX: Float,
        finalFingerY: Float,
        finalSelectedIndex: Int,
    ) {
        synchronized(stateLock) {
            if (targetGeneration != generation) return
        }
        val view = activeView ?: return
        val wm = activeWindowManager
        activeView = null
        activeWindowManager = null
        view.updatePointer(finalFingerX, finalFingerY, finalSelectedIndex)
        if (immediate) {
            view.cancelAnimations()
            removeOverlayViewSafe(wm, view)
        } else {
            view.animateDismiss(confirmed = confirmed) {
                removeOverlayViewSafe(wm, view)
            }
        }
    }

    private fun removeCurrentOverlayImmediateOnMain() {
        val oldView = activeView ?: return
        val oldWm = activeWindowManager
        activeView = null
        activeWindowManager = null
        oldView.cancelAnimations()
        removeOverlayViewSafe(oldWm, oldView)
    }

    private fun prefetchAppResources(
        context: Context,
        slots: List<PieSlot>,
        iconSizePx: Int,
        targetGeneration: Long,
    ) {
        val appPackages =
            slots.mapNotNull { slot ->
                if (isAppAction(slot.action)) extractAppPackage(slot.action) else null
            }.distinct()
        if (appPackages.isEmpty()) return

        val uncached =
            appPackages.filter { pkg ->
                val iconKey = iconCacheKey(pkg, iconSizePx)
                sharedIconCache.get(iconKey) == null || sharedAppLabelCache.get(pkg) == null
            }
        if (uncached.isEmpty()) return

        val appContext = context.applicationContext ?: context
        iconLoaderExecutor.execute {
            var loadedAny = false
            val packageManager = appContext.packageManager
            for (pkg in uncached) {
                if (targetGeneration != generation) return@execute
                val iconKey = iconCacheKey(pkg, iconSizePx)
                if (sharedIconCache.get(iconKey) == null) {
                    val bitmap =
                        runCatching {
                            val drawable = packageManager.getApplicationIcon(pkg)
                            val bmp = Bitmap.createBitmap(iconSizePx, iconSizePx, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bmp)
                            drawable.setBounds(0, 0, iconSizePx, iconSizePx)
                            drawable.draw(canvas)
                            bmp
                        }.getOrNull()
                    if (bitmap != null) {
                        sharedIconCache.put(iconKey, bitmap)
                        loadedAny = true
                    }
                }
                if (sharedAppLabelCache.get(pkg) == null) {
                    val label =
                        runCatching {
                            val appInfo = packageManager.getApplicationInfo(pkg, 0)
                            packageManager.getApplicationLabel(appInfo)?.toString()?.trim()
                        }.getOrNull()
                    if (!label.isNullOrEmpty()) {
                        sharedAppLabelCache.put(pkg, label)
                        loadedAny = true
                    }
                }
            }
            if (loadedAny) {
                ensureMainHandler()?.post {
                    synchronized(stateLock) {
                        if (!active || targetGeneration != generation) return@post
                    }
                    activeView?.invalidate()
                }
            }
        }
    }

    private fun ensureMainHandler(): Handler? {
        val looper = runCatching { Looper.getMainLooper() }.getOrNull() ?: return null
        return mainHandler ?: Handler(looper).also { mainHandler = it }
    }

    private fun runOnMainThread(block: () -> Unit) {
        val handler = ensureMainHandler() ?: return
        if (runCatching { Looper.myLooper() }.getOrNull() == handler.looper) {
            block()
        } else {
            handler.post(block)
        }
    }
}

/**
 * Google Material 3 tonal palette for floating overlays (flat tonal surfaces, zero drop shadow).
 */
internal data class M3OverlayPalette(
    val surface: Int,
    val onSurface: Int,
    val titleInk: Int,
    val outline: Int,
    val selectedSurface: Int,
    val onSelectedSurface: Int,
    val selectedRing: Int,
)

internal fun resolveM3OverlayPalette(
    context: Context,
    useDynamicM3: Boolean,
    customSurface: Int,
    customHighlight: Int,
): M3OverlayPalette {
    if (!useDynamicM3) {
        val surface = PieMenuConfig.normalizeOpaqueRgb(customSurface)
        val selected = PieMenuConfig.normalizeOpaqueRgb(customHighlight)
        val surfaceLight = isLightColor(surface)
        return M3OverlayPalette(
            surface = surface,
            onSurface = if (surfaceLight) 0xFF2B352F.toInt() else 0xFFE6ECE7.toInt(),
            titleInk = if (surfaceLight) 0xFF171D19.toInt() else 0xFFF5F9F5.toInt(),
            outline = if (surfaceLight) darkenColor(surface, 0.24f) else lightenColor(surface, 0.26f),
            selectedSurface = selected,
            onSelectedSurface = selected,
            selectedRing = blendRgb(selected, 0xFFFFFFFF.toInt(), 0.28f),
        )
    }

    val isDark =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    // Exact EdgeGesture M3 Sage palette (matches Theme.kt LightColorScheme / DarkColorScheme
    // so overlays inside system_server never drift to default ROM purple).
    return if (isDark) {
        M3OverlayPalette(
            surface = 0xFF1F2722.toInt(),
            onSurface = 0xFFDCE4DE.toInt(),
            titleInk = 0xFFEDF2EC.toInt(),
            outline = 0xFF7B8C80.toInt(),
            selectedSurface = 0xFF7DD8A4.toInt(),
            onSelectedSurface = 0xFF7DD8A4.toInt(),
            selectedRing = 0xFF99F5BF.toInt(),
        )
    } else {
        M3OverlayPalette(
            surface = 0xFFF2F7F3.toInt(),
            onSurface = 0xFF2B352F.toInt(),
            titleInk = 0xFF171D19.toInt(),
            outline = 0xFF8A998E.toInt(),
            selectedSurface = 0xFF146C43.toInt(),
            onSelectedSurface = 0xFF146C43.toInt(),
            selectedRing = 0xFF2E9E68.toInt(),
        )
    }
}

/**
 * PinCluster-inspired floating Radial Pie Menu using flat Google Material 3 tonal surfaces
 * and official Material Rounded 24dp vector icons (zero drop shadows).
 */
internal class PieOverlayView(
    context: Context,
) : View(context) {
    private val density = resources.displayMetrics.density.coerceAtLeast(1f)

    private var side = PieGeometry.PieAnchorSide.LEFT
    private var anchorX = 0f
    private var anchorY = 0f
    private var fingerX = 0f
    private var fingerY = 0f
    private var selectedIndex = -1
    private var lastNonEmptySlot: PieSlot? = null
    private var config = PieMenuConfig()
    private var palette =
        resolveM3OverlayPalette(
            context = context,
            useDynamicM3 = true,
            customSurface = PieMenuConfig.DEFAULT_BG_COLOR,
            customHighlight = PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR,
        )

    private var appearStartMs = 0L
    private var isAppearing = false
    private var dismissProgress = 0f
    private var isDismissing = false
    private var isConfirmDismiss = false
    private var lifecycleAnimator: ValueAnimator? = null

    private var slotHighlightProgress = FloatArray(0)
    private var slotGlassBouncePos = FloatArray(0)
    private var slotGlassBounceVel = FloatArray(0)
    private var highlightPresence = 0f
    private var lastFrameMs = 0L

    private val clipSquirclePath = Path()
    private val iconRect = RectF()
    private val pillRect = RectF()

    private val pinFillPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    private val pinRimPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
    private val vectorIconPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val vectorFillPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    private val bitmapPaint =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val badgeFillPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    private val badgeTextPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    private val pillFillPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    private val pillRimPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
        }
    private val pillTextPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            textSize = 13.5f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

    fun bindState(
        side: PieGeometry.PieAnchorSide,
        anchorX: Float,
        anchorY: Float,
        config: PieMenuConfig,
        fingerX: Float,
        fingerY: Float,
        selectedIndex: Int,
    ) {
        this.side = side
        this.anchorX = anchorX
        this.anchorY = anchorY
        this.config = config
        this.palette =
            resolveM3OverlayPalette(
                context = context,
                useDynamicM3 = config.useDynamicM3,
                customSurface = config.backgroundColor,
                customHighlight = config.highlightColor,
            )
        this.fingerX = fingerX
        this.fingerY = fingerY
        this.selectedIndex = selectedIndex
        this.lastNonEmptySlot = config.slots.getOrNull(selectedIndex)
        this.slotHighlightProgress =
            FloatArray(config.slots.size) { idx ->
                if (idx == selectedIndex) 1f else 0f
            }
        this.slotGlassBouncePos = FloatArray(config.slots.size)
        this.slotGlassBounceVel = FloatArray(config.slots.size)
        this.highlightPresence = if (selectedIndex >= 0) 1f else 0f
        this.appearStartMs = SystemClock.uptimeMillis()
        this.isAppearing = false
        this.lastFrameMs = appearStartMs
        invalidate()
    }

    fun updatePointer(
        rawX: Float,
        rawY: Float,
        newSelectedIndex: Int,
    ) {
        fingerX = rawX
        fingerY = rawY
        if (newSelectedIndex != selectedIndex && newSelectedIndex >= 0) {
            lastNonEmptySlot = config.slots.getOrNull(newSelectedIndex)
            if (newSelectedIndex in slotGlassBounceVel.indices) {
                slotGlassBounceVel[newSelectedIndex] = GLASS_SPRING_IMPULSE
            }
        }
        selectedIndex = newSelectedIndex
        postInvalidateOnAnimation()
    }

    fun animateAppear() {
        cancelAnimations()
        isDismissing = false
        isConfirmDismiss = false
        dismissProgress = 0f
        appearStartMs = SystemClock.uptimeMillis()
        isAppearing = true
        postInvalidateOnAnimation()
    }

    fun animateDismiss(
        confirmed: Boolean,
        onEnd: () -> Unit,
    ) {
        cancelAnimations()
        isAppearing = false
        isDismissing = true
        isConfirmDismiss = confirmed
        dismissProgress = 0f
        val finished = AtomicBoolean(false)
        val finishOnce = {
            if (finished.compareAndSet(false, true)) {
                onEnd()
            }
        }
        lifecycleAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration =
                    if (confirmed) {
                        OverlayMotion.CONFIRM_DISMISS_DURATION_MS
                    } else {
                        OverlayMotion.CANCEL_DISMISS_DURATION_MS
                    }
                interpolator =
                    if (confirmed) {
                        OverlayMotion.STANDARD_ACCELERATE
                    } else {
                        OverlayMotion.EMPHASIZED_ACCELERATE
                    }
                addUpdateListener { anim ->
                    dismissProgress = anim.animatedValue as Float
                    postInvalidateOnAnimation()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            finishOnce()
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            finishOnce()
                        }
                    },
                )
                start()
            }
    }

    fun cancelAnimations() {
        isAppearing = false
        lifecycleAnimator?.cancel()
        lifecycleAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val slots = config.slots
        if (slots.isEmpty()) return

        val now = SystemClock.uptimeMillis()
        val needsPhysics = stepFluidPhysics(now)

        val totalStaggerDurationMs = PIE_PIN_APPEAR_MS + (slots.size - 1).coerceAtLeast(0) * PIE_PIN_STAGGER_MS
        val elapsedAppearMs = (now - appearStartMs).coerceAtLeast(0L)
        val stillAppearing = isAppearing && elapsedAppearMs < totalStaggerDurationMs
        if (isAppearing && !stillAppearing) {
            isAppearing = false
        }

        val dismissAlpha = if (isDismissing) (1f - dismissProgress).coerceIn(0f, 1f) else 1f
        if (dismissAlpha <= 0.004f) {
            if (needsPhysics) postInvalidateOnAnimation()
            return
        }

        val innerRadiusPx = config.innerRadiusDp * density
        val outerRadiusPx = config.outerRadiusDp * density
        val orbitRadiusPx = innerRadiusPx + (outerRadiusPx - innerRadiusPx) * 0.58f
        val (startDeg, sweepDeg) = PieGeometry.sweepRangeFor(side)
        val slotSweepDeg = sweepDeg / slots.size
        val chordPx = (2f * orbitRadiusPx * sin(Math.toRadians((slotSweepDeg * 0.5f).toDouble()))).toFloat()
        val desiredPinRadiusPx = (config.pinSizeDp * 0.5f) * density
        val maxSafePinRadiusPx = (chordPx * 0.46f).coerceAtLeast(16f * density)
        val basePinRadiusPx = minOf(desiredPinRadiusPx, maxSafePinRadiusPx).coerceIn(16f * density, 38f * density)
        val iconSizePx = (PIE_ICON_SIZE_DP * density).toInt().coerceAtLeast(24)

        val drawOrder =
            slots.indices.sortedBy { idx ->
                slotHighlightProgress.getOrElse(idx) { 0f }
            }

        for (index in drawOrder) {
            val slot = slots[index]
            val highlight = slotHighlightProgress.getOrElse(index) { 0f }
            val pinProgress =
                if (isAppearing) {
                    val localElapsed = (elapsedAppearMs - index * PIE_PIN_STAGGER_MS).coerceAtLeast(0L)
                    val t = (localElapsed.toFloat() / PIE_PIN_APPEAR_MS.toFloat()).coerceIn(0f, 1f)
                    PIE_PIN_SPRING_INTERPOLATOR.getInterpolation(t)
                } else {
                    1f
                }
            val pinAlpha =
                if (isAppearing) {
                    val localElapsed = (elapsedAppearMs - index * PIE_PIN_STAGGER_MS).coerceAtLeast(0L)
                    (localElapsed.toFloat() / (PIE_PIN_APPEAR_MS * 0.55f)).coerceIn(0f, 1f) * dismissAlpha
                } else {
                    dismissAlpha
                }
            if (pinAlpha <= 0.004f) continue

            val retractFactor =
                if (isDismissing) {
                    if (isConfirmDismiss && index == selectedIndex) {
                        1f + 0.08f * dismissProgress
                    } else {
                        1f - 0.32f * dismissProgress
                    }
                } else {
                    1f
                }

            val centerDeg = startDeg + slotSweepDeg * (index + 0.5f)
            val rad = Math.toRadians(centerDeg.toDouble())
            val currentOrbit = orbitRadiusPx * pinProgress * retractFactor
            val cx = anchorX + (cos(rad) * currentOrbit).toFloat()
            val cy = anchorY + (sin(rad) * currentOrbit).toFloat()

            val pinScale = 0.72f + 0.28f * pinProgress.coerceIn(0f, 1.15f)
            val pinRadius = basePinRadiusPx * pinScale
            val glassBounce = slotGlassBouncePos.getOrElse(index) { 0f }

            drawPinNode(
                canvas = canvas,
                slot = slot,
                cx = cx,
                cy = cy,
                pinRadius = pinRadius,
                glassBounce = glassBounce,
                highlight = highlight,
                pinAlpha = pinAlpha,
                iconSizePx = iconSizePx,
            )
        }

        if (highlightPresence > 0.02f) {
            val activeSlot = config.slots.getOrNull(selectedIndex) ?: lastNonEmptySlot
            if (activeSlot != null) {
                drawFloatingTitleCapsule(
                    canvas = canvas,
                    slot = activeSlot,
                    outerRadiusPx = orbitRadiusPx + basePinRadiusPx,
                    presence = highlightPresence,
                    masterAlpha = dismissAlpha,
                )
            }
        }

        if (needsPhysics || stillAppearing) {
            postInvalidateOnAnimation()
        }
    }

    private fun stepFluidPhysics(now: Long): Boolean {
        val dt =
            if (lastFrameMs == 0L) {
                0.016f
            } else {
                ((now - lastFrameMs) / 1000f).coerceIn(0f, MAX_FRAME_DT_SECONDS)
            }
        lastFrameMs = now
        val factor = 1f - exp(-dt * DAMPING_RATE)
        var animating = false

        for (i in slotHighlightProgress.indices) {
            val target = if (i == selectedIndex) 1f else 0f
            val current = slotHighlightProgress[i]
            val next = current + (target - current) * factor
            if (abs(target - next) <= ANIMATION_SETTLE_EPSILON) {
                slotHighlightProgress[i] = target
            } else {
                slotHighlightProgress[i] = next
                animating = true
            }
        }

        // 2nd-order underdamped spring physics for the elastic glass base bounce
        val subSteps = 2
        val subDt = dt / subSteps
        for (i in slotGlassBouncePos.indices) {
            var pos = slotGlassBouncePos[i]
            var vel = slotGlassBounceVel[i]
            if (abs(pos) > 0.0005f || abs(vel) > 0.002f) {
                repeat(subSteps) {
                    val accel = -GLASS_SPRING_STIFFNESS * pos - GLASS_SPRING_DAMPING * vel
                    vel += accel * subDt
                    pos += vel * subDt
                }
                if (abs(pos) <= 0.0008f && abs(vel) <= 0.004f) {
                    slotGlassBouncePos[i] = 0f
                    slotGlassBounceVel[i] = 0f
                } else {
                    slotGlassBouncePos[i] = pos.coerceIn(-0.16f, 0.28f)
                    slotGlassBounceVel[i] = vel
                    animating = true
                }
            }
        }

        val presenceTarget = if (selectedIndex >= 0) 1f else 0f
        val presenceRate = if (presenceTarget > highlightPresence) PRESENCE_ENTER_RATE else PRESENCE_EXIT_RATE
        val presenceFactor = 1f - exp(-dt * presenceRate)
        val nextPresence = highlightPresence + (presenceTarget - highlightPresence) * presenceFactor
        if (abs(presenceTarget - nextPresence) <= ANIMATION_SETTLE_EPSILON) {
            highlightPresence = presenceTarget
        } else {
            highlightPresence = nextPresence
            animating = true
        }
        return animating
    }

    private fun drawPinNode(
        canvas: Canvas,
        slot: PieSlot,
        cx: Float,
        cy: Float,
        pinRadius: Float,
        glassBounce: Float,
        highlight: Float,
        pinAlpha: Float,
        iconSizePx: Int,
    ) {
        val isEmpty = slot.action == GestureConfig.ACTION_NONE
        val morph = (highlight * highlight * (3f - 2f * highlight)).coerceIn(0f, 1f)
        val effectiveAlpha = pinAlpha.coerceIn(0f, 1f)

        val baseAlphaFraction = (config.panelAlpha / 255f).coerceIn(0.25f, 1f)
        val glassScaleX = (1f + glassBounce * 1.06f).coerceIn(0.84f, 1.26f)
        val glassScaleY = (1f + glassBounce * 0.94f).coerceIn(0.84f, 1.24f)
        val bounceGlow = (abs(glassBounce) * 3.8f).coerceIn(0f, 1f)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(glassScaleX, glassScaleY)
        canvas.translate(-cx, -cy)
        drawLiquidGlassOrb(
            canvas = canvas,
            cx = cx,
            cy = cy,
            radius = pinRadius,
            tintRgb = palette.surface,
            accentRgb = palette.selectedSurface,
            rimNeutralRgb = palette.outline,
            focusMorph = morph,
            bounceShimmer = bounceGlow,
            alphaFraction = baseAlphaFraction * effectiveAlpha,
            density = density,
            fillPaint = pinFillPaint,
            rimPaint = pinRimPaint,
        )
        canvas.restore()

        val inkColor = blendRgb(palette.onSurface, palette.onSelectedSurface, morph)
        val iconAlphaMultiplier = if (isEmpty) 0.42f else 1f
        val iconAlpha = (255f * iconAlphaMultiplier * effectiveAlpha).toInt().coerceIn(0, 255)

        val pkg = extractAppPackage(slot.action)
        if (pkg != null) {
            val appRadius = pinRadius * 0.56f
            val cachedBitmap = sharedIconCache.get(iconCacheKey(pkg, iconSizePx))
            iconRect.set(cx - appRadius, cy - appRadius, cx + appRadius, cy + appRadius)
            val corner = appRadius * 0.54f
            if (cachedBitmap != null && !cachedBitmap.isRecycled) {
                clipSquirclePath.reset()
                clipSquirclePath.addRoundRect(iconRect, corner, corner, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(clipSquirclePath)
                bitmapPaint.alpha = (255 * effectiveAlpha).toInt().coerceIn(0, 255)
                canvas.drawBitmap(cachedBitmap, null, iconRect, bitmapPaint)
                canvas.restore()
            } else {
                val label = resolveSlotLabel(slot)
                val initial = label.firstOrNull()?.uppercaseChar()?.toString() ?: "A"
                badgeFillPaint.color = withAlpha(palette.selectedSurface, (235 * effectiveAlpha).toInt())
                canvas.drawRoundRect(iconRect, corner, corner, badgeFillPaint)
                badgeTextPaint.textSize = appRadius * 0.98f
                badgeTextPaint.color = withAlpha(0xFFFFFFFF.toInt(), (250 * effectiveAlpha).toInt())
                val baseline = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) * 0.5f
                canvas.drawText(initial, cx, baseline, badgeTextPaint)
            }
            return
        }

        drawSystemActionVectorIcon(
            canvas = canvas,
            action = slot.action,
            cx = cx,
            cy = cy,
            radius = pinRadius * 0.50f,
            color = withAlpha(inkColor, iconAlpha),
            strokePaint = vectorIconPaint,
            fillPaint = vectorFillPaint,
        )
    }

    private fun drawFloatingTitleCapsule(
        canvas: Canvas,
        slot: PieSlot,
        outerRadiusPx: Float,
        presence: Float,
        masterAlpha: Float,
    ) {
        val rawLabel = resolveSlotLabel(slot)
        val label = ellipsizeText(rawLabel, pillTextPaint, 168f * density, maxChars = 12)
        if (label.isEmpty()) return

        val dotRadius = 4f * density
        val padH = 14f * density
        val dotGap = 8f * density
        val textWidth = pillTextPaint.measureText(label)
        val pillWidth = padH * 2f + dotRadius * 2f + dotGap + textWidth
        val pillHeight = 36f * density
        val screenMargin = 18f * density

        val idealCx =
            when (side) {
                PieGeometry.PieAnchorSide.LEFT -> anchorX + outerRadiusPx * 0.54f
                PieGeometry.PieAnchorSide.RIGHT -> anchorX - outerRadiusPx * 0.54f
                PieGeometry.PieAnchorSide.BOTTOM -> anchorX
            }
        val idealCy =
            when (side) {
                PieGeometry.PieAnchorSide.BOTTOM -> anchorY - outerRadiusPx - 30f * density
                PieGeometry.PieAnchorSide.LEFT,
                PieGeometry.PieAnchorSide.RIGHT,
                -> anchorY - outerRadiusPx - 20f * density
            }

        val slideLift = (1f - presence) * 8f * density
        val halfW = pillWidth * 0.5f
        val halfH = pillHeight * 0.5f
        val safeCx = clampWithin(idealCx, screenMargin + halfW, width - screenMargin - halfW, width * 0.5f)
        val safeCy = clampWithin(idealCy + slideLift, screenMargin + halfH, height - screenMargin - halfH, idealCy)

        pillRect.set(safeCx - halfW, safeCy - halfH, safeCx + halfW, safeCy + halfH)
        val effAlpha = (presence * masterAlpha).coerceIn(0f, 1f)
        val baseAlphaFraction = (config.panelAlpha / 255f).coerceIn(0.25f, 1f)

        drawLiquidGlassPill(
            canvas = canvas,
            rect = pillRect,
            tintRgb = palette.surface,
            accentRgb = palette.selectedSurface,
            rimNeutralRgb = palette.outline,
            highlightFraction = 0.25f,
            alphaFraction = baseAlphaFraction * effAlpha,
            density = density,
            fillPaint = pillFillPaint,
            rimPaint = pillRimPaint,
        )

        val dotCx = pillRect.left + padH + dotRadius
        val dotColor =
            if (slot.action == GestureConfig.ACTION_NONE) {
                palette.onSurface
            } else {
                palette.selectedSurface
            }
        badgeFillPaint.color = withAlpha(dotColor, (255 * effAlpha).toInt())
        canvas.drawCircle(dotCx, safeCy, dotRadius, badgeFillPaint)

        val textX = dotCx + dotRadius + dotGap
        val baseline = safeCy - (pillTextPaint.descent() + pillTextPaint.ascent()) * 0.5f
        pillTextPaint.color = withAlpha(palette.titleInk, (255 * effAlpha).toInt())
        canvas.drawText(label, textX, baseline, pillTextPaint)
    }
}

class SubGestureHudOverlay(
    private val useAccessibilityLayer: Boolean,
) {
    private var mainHandler: Handler? = null
    private val stateLock = Any()
    private val pendingUpdateSync = AtomicBoolean(false)

    @Volatile
    private var active = false

    private var generation = 0L
    private var sessionSide = PieGeometry.PieAnchorSide.LEFT
    private var sessionAnchorX = 0f
    private var sessionAnchorY = 0f
    private var sessionFingerX = 0f
    private var sessionFingerY = 0f
    private var sessionSelectedDirection: SubGestureDirection? = null
    private var sessionConfig = SubGestureConfig()
    private var sessionHighlightColor = PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR
    private var sessionBackgroundColor = PieMenuConfig.DEFAULT_BG_COLOR
    private var sessionPanelAlpha = PieMenuConfig.DEFAULT_PANEL_ALPHA
    private var sessionUseDynamicM3 = PieMenuConfig.DEFAULT_USE_DYNAMIC_M3

    private var activeView: SubGestureHudView? = null
    private var activeWindowManager: WindowManager? = null

    fun isActive(): Boolean = active

    fun show(
        context: Context,
        edge: EdgeGestureDetector.Edge,
        anchorX: Float,
        anchorY: Float,
        config: SubGestureConfig,
        highlightColor: Int = PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR,
        backgroundColor: Int = PieMenuConfig.DEFAULT_BG_COLOR,
        panelAlpha: Int = PieMenuConfig.DEFAULT_PANEL_ALPHA,
        useDynamicM3: Boolean = PieMenuConfig.DEFAULT_USE_DYNAMIC_M3,
    ) {
        show(
            context = context,
            side = edgeToPieAnchorSide(edge),
            anchorX = anchorX,
            anchorY = anchorY,
            config = config,
            highlightColor = highlightColor,
            backgroundColor = backgroundColor,
            panelAlpha = panelAlpha,
            useDynamicM3 = useDynamicM3,
        )
    }

    fun show(
        context: Context,
        side: PieGeometry.PieAnchorSide,
        anchorX: Float,
        anchorY: Float,
        config: SubGestureConfig,
        highlightColor: Int = PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR,
        backgroundColor: Int = PieMenuConfig.DEFAULT_BG_COLOR,
        panelAlpha: Int = PieMenuConfig.DEFAULT_PANEL_ALPHA,
        useDynamicM3: Boolean = PieMenuConfig.DEFAULT_USE_DYNAMIC_M3,
    ) {
        val cleanConfig = config.sanitized()
        if (!cleanConfig.hasAnyAction()) {
            dismiss(confirmed = false, immediate = true)
            return
        }
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val (screenWidth, screenHeight) = resolveScreenSize(context, windowManager)
        val hudScale = cleanConfig.hudScalePercent / 100f
        val safeX = if (anchorX.isFinite()) anchorX else screenWidth * 0.5f
        val safeY = if (anchorY.isFinite()) anchorY else screenHeight * 0.5f
        val marginX = (114f * hudScale).coerceIn(88f, 176f) * density
        val marginY = (92f * hudScale).coerceIn(72f, 146f) * density
        val clampedX = clampWithin(safeX, marginX, screenWidth - marginX, screenWidth * 0.5f)
        val clampedY = clampWithin(safeY, marginY, screenHeight - marginY, screenHeight * 0.5f)

        val currentGeneration: Long
        synchronized(stateLock) {
            generation += 1L
            currentGeneration = generation
            active = true
            sessionSide = side
            sessionAnchorX = clampedX
            sessionAnchorY = clampedY
            sessionFingerX = clampedX
            sessionFingerY = clampedY
            sessionSelectedDirection = null
            sessionConfig = cleanConfig
            sessionHighlightColor = PieMenuConfig.normalizeOpaqueRgb(highlightColor)
            sessionBackgroundColor = PieMenuConfig.normalizeOpaqueRgb(backgroundColor)
            sessionPanelAlpha =
                panelAlpha.coerceIn(PieMenuConfig.MIN_PANEL_ALPHA, PieMenuConfig.MAX_PANEL_ALPHA)
            sessionUseDynamicM3 = useDynamicM3
        }
        pendingUpdateSync.set(false)

        prefetchSubGestureAppLabels(context, cleanConfig, currentGeneration)

        runOnMainThread {
            attachHudOnMain(
                context = context,
                windowManager = windowManager,
                screenWidth = screenWidth.toInt(),
                screenHeight = screenHeight.toInt(),
                targetGeneration = currentGeneration,
            )
        }
    }

    fun update(
        selectedDirection: SubGestureDirection?,
        fingerX: Float,
        fingerY: Float,
    ) {
        synchronized(stateLock) {
            if (!active) return
            sessionSelectedDirection = selectedDirection
            if (fingerX.isFinite()) sessionFingerX = fingerX
            if (fingerY.isFinite()) sessionFingerY = fingerY
        }
        if (pendingUpdateSync.compareAndSet(false, true)) {
            runOnMainThread {
                pendingUpdateSync.set(false)
                syncHudOnMain()
            }
        }
    }

    fun dismiss(
        confirmed: Boolean = false,
        immediate: Boolean = false,
    ) {
        val wasActive: Boolean
        synchronized(stateLock) {
            wasActive = active
            active = false
            generation += 1L
        }
        pendingUpdateSync.set(false)

        runOnMainThread {
            val view = activeView ?: return@runOnMainThread
            val wm = activeWindowManager
            activeView = null
            activeWindowManager = null
            if (immediate || !wasActive) {
                view.cancelAnimations()
                removeOverlayViewSafe(wm, view)
            } else {
                view.animateDismiss(confirmed = confirmed) {
                    removeOverlayViewSafe(wm, view)
                }
            }
        }
    }

    private fun attachHudOnMain(
        context: Context,
        windowManager: WindowManager,
        screenWidth: Int,
        screenHeight: Int,
        targetGeneration: Long,
    ) {
        val side: PieGeometry.PieAnchorSide
        val anchorX: Float
        val anchorY: Float
        val fingerX: Float
        val fingerY: Float
        val selectedDirection: SubGestureDirection?
        val config: SubGestureConfig
        val highlightColor: Int
        val backgroundColor: Int
        val panelAlpha: Int
        val useDynamicM3: Boolean
        synchronized(stateLock) {
            if (!active || targetGeneration != generation) return
            side = sessionSide
            anchorX = sessionAnchorX
            anchorY = sessionAnchorY
            fingerX = sessionFingerX
            fingerY = sessionFingerY
            selectedDirection = sessionSelectedDirection
            config = sessionConfig
            highlightColor = sessionHighlightColor
            backgroundColor = sessionBackgroundColor
            panelAlpha = sessionPanelAlpha
            useDynamicM3 = sessionUseDynamicM3
        }

        removeCurrentHudImmediateOnMain()

        val view =
            SubGestureHudView(context).apply {
                bindState(
                    side = side,
                    anchorX = anchorX,
                    anchorY = anchorY,
                    config = config,
                    selectedDirection = selectedDirection,
                    fingerX = fingerX,
                    fingerY = fingerY,
                    highlightColor = highlightColor,
                    backgroundColor = backgroundColor,
                    panelAlpha = panelAlpha,
                    useDynamicM3 = useDynamicM3,
                )
            }
        val params = createOverlayLayoutParams(useAccessibilityLayer, screenWidth, screenHeight)
        val added =
            runCatching {
                windowManager.addView(view, params)
                true
            }.getOrDefault(false)

        if (!added) {
            synchronized(stateLock) {
                if (targetGeneration == generation) {
                    active = false
                }
            }
            return
        }

        activeView = view
        activeWindowManager = windowManager
        view.animateAppear()
    }

    private fun syncHudOnMain() {
        val view = activeView ?: return
        val selectedDirection: SubGestureDirection?
        val fingerX: Float
        val fingerY: Float
        synchronized(stateLock) {
            if (!active) return
            selectedDirection = sessionSelectedDirection
            fingerX = sessionFingerX
            fingerY = sessionFingerY
        }
        view.updateState(selectedDirection, fingerX, fingerY)
    }

    private fun removeCurrentHudImmediateOnMain() {
        val oldView = activeView ?: return
        val oldWm = activeWindowManager
        activeView = null
        activeWindowManager = null
        oldView.cancelAnimations()
        removeOverlayViewSafe(oldWm, oldView)
    }

    private fun prefetchSubGestureAppLabels(
        context: Context,
        config: SubGestureConfig,
        targetGeneration: Long,
    ) {
        val uncached =
            SubGestureDirection.entries
                .mapNotNull { extractAppPackage(config.actionFor(it)) }
                .distinct()
                .filter { sharedAppLabelCache.get(it) == null }
        if (uncached.isEmpty()) return

        val appContext = context.applicationContext ?: context
        iconLoaderExecutor.execute {
            var loadedAny = false
            val pm = appContext.packageManager
            for (pkg in uncached) {
                if (targetGeneration != generation) return@execute
                val label =
                    runCatching {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(appInfo)?.toString()?.trim()
                    }.getOrNull()
                if (!label.isNullOrEmpty()) {
                    sharedAppLabelCache.put(pkg, label)
                    loadedAny = true
                }
            }
            if (loadedAny) {
                ensureMainHandler()?.post {
                    synchronized(stateLock) {
                        if (!active || targetGeneration != generation) return@post
                    }
                    activeView?.invalidate()
                }
            }
        }
    }

    private fun ensureMainHandler(): Handler? {
        val looper = runCatching { Looper.getMainLooper() }.getOrNull() ?: return null
        return mainHandler ?: Handler(looper).also { mainHandler = it }
    }

    private fun runOnMainThread(block: () -> Unit) {
        val handler = ensureMainHandler() ?: return
        if (runCatching { Looper.myLooper() }.getOrNull() == handler.looper) {
            block()
        } else {
            handler.post(block)
        }
    }
}

internal class SubGestureHudView(
    context: Context,
) : View(context) {
    private val density = resources.displayMetrics.density.coerceAtLeast(1f)

    private var side = PieGeometry.PieAnchorSide.LEFT
    private var anchorX = 0f
    private var anchorY = 0f
    private var fingerX = 0f
    private var fingerY = 0f
    private var selectedDirection: SubGestureDirection? = null
    private var config = SubGestureConfig()
    private var highlightColor = PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR
    private var backgroundColor = PieMenuConfig.DEFAULT_BG_COLOR
    private var panelAlpha = PieMenuConfig.DEFAULT_PANEL_ALPHA
    private var palette =
        resolveM3OverlayPalette(
            context = context,
            useDynamicM3 = true,
            customSurface = PieMenuConfig.DEFAULT_BG_COLOR,
            customHighlight = PieMenuConfig.DEFAULT_HIGHLIGHT_COLOR,
        )

    private var appearProgress = 0f
    private var dismissProgress = 0f
    private var isDismissing = false
    private var isConfirmDismiss = false
    private var lifecycleAnimator: ValueAnimator? = null

    private val directionProgress = FloatArray(SubGestureDirection.entries.size)
    private var lastFrameMs = 0L

    private val pillRect = RectF()
    private val fillPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    private val strokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val labelPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            textSize = 12f * density
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

    fun bindState(
        side: PieGeometry.PieAnchorSide,
        anchorX: Float,
        anchorY: Float,
        config: SubGestureConfig,
        selectedDirection: SubGestureDirection?,
        fingerX: Float,
        fingerY: Float,
        highlightColor: Int,
        backgroundColor: Int,
        panelAlpha: Int,
        useDynamicM3: Boolean,
    ) {
        this.side = side
        this.anchorX = anchorX
        this.anchorY = anchorY
        this.config = config
        this.selectedDirection = selectedDirection
        this.fingerX = fingerX
        this.fingerY = fingerY
        this.highlightColor = highlightColor
        this.backgroundColor = backgroundColor
        this.panelAlpha = panelAlpha
        this.palette =
            resolveM3OverlayPalette(
                context = context,
                useDynamicM3 = useDynamicM3,
                customSurface = backgroundColor,
                customHighlight = highlightColor,
            )
        SubGestureDirection.entries.forEachIndexed { idx, dir ->
            directionProgress[idx] = if (dir == selectedDirection) 1f else 0f
        }
        lastFrameMs = SystemClock.uptimeMillis()
        invalidate()
    }

    fun updateState(
        selectedDirection: SubGestureDirection?,
        fingerX: Float,
        fingerY: Float,
    ) {
        this.selectedDirection = selectedDirection
        this.fingerX = fingerX
        this.fingerY = fingerY
        postInvalidateOnAnimation()
    }

    fun animateAppear() {
        cancelAnimations()
        isDismissing = false
        isConfirmDismiss = false
        dismissProgress = 0f
        appearProgress = 0f
        lifecycleAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = PIE_PIN_APPEAR_MS
                interpolator = PIE_PIN_SPRING_INTERPOLATOR
                addUpdateListener { anim ->
                    appearProgress = anim.animatedValue as Float
                    postInvalidateOnAnimation()
                }
                start()
            }
    }

    fun animateDismiss(
        confirmed: Boolean,
        onEnd: () -> Unit,
    ) {
        cancelAnimations()
        isDismissing = true
        isConfirmDismiss = confirmed
        dismissProgress = 0f
        val finished = AtomicBoolean(false)
        val finishOnce = {
            if (finished.compareAndSet(false, true)) {
                onEnd()
            }
        }
        lifecycleAnimator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration =
                    if (confirmed) {
                        OverlayMotion.CONFIRM_DISMISS_DURATION_MS
                    } else {
                        OverlayMotion.CANCEL_DISMISS_DURATION_MS
                    }
                interpolator =
                    if (confirmed) {
                        OverlayMotion.STANDARD_ACCELERATE
                    } else {
                        OverlayMotion.EMPHASIZED_ACCELERATE
                    }
                addUpdateListener { anim ->
                    dismissProgress = anim.animatedValue as Float
                    postInvalidateOnAnimation()
                }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            finishOnce()
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            finishOnce()
                        }
                    },
                )
                start()
            }
    }

    fun cancelAnimations() {
        lifecycleAnimator?.cancel()
        lifecycleAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val needsMoreFrames = stepDirectionInterpolation()
        val rawAppear = appearProgress.coerceIn(0f, 1f)
        val masterAlpha =
            if (isDismissing) {
                (rawAppear * (1f - dismissProgress)).coerceIn(0f, 1f)
            } else {
                rawAppear
            }
        if (masterAlpha <= 0.004f) {
            if (needsMoreFrames) postInvalidateOnAnimation()
            return
        }

        val scale =
            if (isDismissing) {
                if (isConfirmDismiss) {
                    1f + 0.05f * dismissProgress
                } else {
                    1f - 0.16f * dismissProgress
                }
            } else {
                0.80f + 0.20f * appearProgress
            }

        val hudScale = (config.hudScalePercent / 100f).coerceIn(0.75f, 1.45f)
        val stepSpreadBoost = (config.stepDistanceDp.toFloat() / SubGestureConfig.DEFAULT_STEP_DISTANCE_DP.toFloat()).coerceIn(0.85f, 1.45f)
        val combinedSpread = hudScale * (0.72f + 0.28f * stepSpreadBoost)
        val offsetY = 56f * density * combinedSpread
        val offsetX = 68f * density * combinedSpread
        val inwardSign = if (side == PieGeometry.PieAnchorSide.RIGHT) -1f else 1f

        canvas.save()
        canvas.translate(anchorX, anchorY)
        canvas.scale(scale, scale)
        canvas.translate(-anchorX, -anchorY)

        drawPointerConnector(offsetX, offsetY, masterAlpha, canvas)
        drawCenterHub(canvas, hudScale, masterAlpha)

        SubGestureDirection.entries.forEachIndexed { idx, dir ->
            val action = config.actionFor(dir)
            val progress = directionProgress[idx]
            val (dx, dy) =
                when (dir) {
                    SubGestureDirection.UP -> 0f to -offsetY
                    SubGestureDirection.DOWN -> 0f to offsetY
                    SubGestureDirection.INWARD -> (inwardSign * offsetX) to 0f
                    SubGestureDirection.OUTWARD -> (-inwardSign * offsetX) to 0f
                }
            val cx = anchorX + dx
            val cy = anchorY + dy
            if (action == GestureConfig.ACTION_NONE) {
                fillPaint.color = withAlpha(resolveInkColor(backgroundColor), (42 * masterAlpha).toInt())
                canvas.drawCircle(cx, cy, 3f * density * hudScale, fillPaint)
            } else {
                drawDirectionCapsule(
                    canvas = canvas,
                    direction = dir,
                    inwardSign = inwardSign,
                    action = action,
                    cx = cx,
                    cy = cy,
                    hudScale = hudScale,
                    highlight = progress,
                    masterAlpha = masterAlpha,
                )
            }
        }

        canvas.restore()

        if (needsMoreFrames) {
            postInvalidateOnAnimation()
        }
    }

    private fun stepDirectionInterpolation(): Boolean {
        val now = SystemClock.uptimeMillis()
        val dt =
            if (lastFrameMs == 0L) {
                0.016f
            } else {
                ((now - lastFrameMs) / 1000f).coerceIn(0f, MAX_FRAME_DT_SECONDS)
            }
        lastFrameMs = now
        val factor = 1f - exp(-dt * DAMPING_RATE)
        var animating = false

        SubGestureDirection.entries.forEachIndexed { idx, dir ->
            val target = if (dir == selectedDirection) 1f else 0f
            val current = directionProgress[idx]
            val next = current + (target - current) * factor
            if (abs(target - next) <= ANIMATION_SETTLE_EPSILON) {
                directionProgress[idx] = target
            } else {
                directionProgress[idx] = next
                animating = true
            }
        }
        return animating
    }

    private fun drawPointerConnector(
        offsetX: Float,
        offsetY: Float,
        masterAlpha: Float,
        canvas: Canvas,
    ) {
        val dx = fingerX - anchorX
        val dy = fingerY - anchorY
        val dist = hypot(dx, dy)
        if (!dist.isFinite() || dist < 6f * density) return

        val maxLen = minOf(offsetX, offsetY) * 0.85f
        val clampedLen = dist.coerceAtMost(maxLen)
        val ux = dx / dist
        val uy = dy / dist
        val ex = anchorX + ux * clampedLen
        val ey = anchorY + uy * clampedLen
        val tint = if (selectedDirection != null) palette.selectedSurface else palette.outline

        strokePaint.strokeWidth = 2f * density
        strokePaint.color = withAlpha(tint, (180 * masterAlpha).toInt())
        canvas.drawLine(anchorX, anchorY, ex, ey, strokePaint)

        fillPaint.color = withAlpha(palette.selectedSurface, (240 * masterAlpha).toInt())
        canvas.drawCircle(ex, ey, 3f * density, fillPaint)
    }

    private fun drawCenterHub(
        canvas: Canvas,
        hudScale: Float,
        masterAlpha: Float,
    ) {
        val r = 9f * density * hudScale
        fillPaint.color = withAlpha(palette.surface, (panelAlpha * masterAlpha).toInt())
        canvas.drawCircle(anchorX, anchorY, r, fillPaint)

        strokePaint.strokeWidth = 1.1f * density
        val rimRgb = if (selectedDirection != null) palette.selectedSurface else palette.outline
        strokePaint.color = withAlpha(rimRgb, (195 * masterAlpha).toInt())
        canvas.drawCircle(anchorX, anchorY, r, strokePaint)

        fillPaint.color = withAlpha(palette.onSurface, (220 * masterAlpha).toInt())
        canvas.drawCircle(anchorX, anchorY, 2.5f * density * hudScale, fillPaint)
    }

    private fun drawDirectionCapsule(
        canvas: Canvas,
        direction: SubGestureDirection,
        inwardSign: Float,
        action: String,
        cx: Float,
        cy: Float,
        hudScale: Float,
        highlight: Float,
        masterAlpha: Float,
    ) {
        labelPaint.textSize = 12f * density * hudScale
        val rawLabel = resolveActionLabel(action, "")
        val label = ellipsizeText(rawLabel, labelPaint, 96f * density * hudScale, maxChars = 8)
        val textWidth = labelPaint.measureText(label)
        val padH = 11f * density * hudScale
        val arrowSpace = 11f * density * hudScale
        val pillWidth = (padH * 2f + arrowSpace + 4f * density * hudScale + textWidth).coerceAtLeast(56f * density * hudScale)
        val pillHeight = 32f * density * hudScale

        val inkColor = blendRgb(palette.titleInk, palette.onSelectedSurface, highlight)
        val pillScale = 1f + 0.04f * highlight
        val baseAlphaFraction = (panelAlpha / 255f).coerceIn(0.25f, 1f)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(pillScale, pillScale)

        pillRect.set(-pillWidth * 0.5f, -pillHeight * 0.5f, pillWidth * 0.5f, pillHeight * 0.5f)

        drawLiquidGlassPill(
            canvas = canvas,
            rect = pillRect,
            tintRgb = palette.surface,
            accentRgb = palette.selectedSurface,
            rimNeutralRgb = palette.outline,
            highlightFraction = highlight,
            alphaFraction = baseAlphaFraction * masterAlpha,
            density = density,
            fillPaint = fillPaint,
            rimPaint = strokePaint,
        )

        val contentStart = -pillWidth * 0.5f + padH
        val arrowCx = contentStart + arrowSpace * 0.42f
        val arrowAngleDeg =
            when (direction) {
                SubGestureDirection.UP -> -90f
                SubGestureDirection.DOWN -> 90f
                SubGestureDirection.INWARD -> if (inwardSign > 0f) 0f else 180f
                SubGestureDirection.OUTWARD -> if (inwardSign > 0f) 180f else 0f
            }
        drawDirectionChevron(
            canvas = canvas,
            cx = arrowCx,
            cy = 0f,
            size = 4.2f * density * hudScale,
            angleDeg = arrowAngleDeg,
            color = withAlpha(inkColor, (238 * masterAlpha).toInt()),
        )

        val textX = contentStart + arrowSpace + 3f * density * hudScale
        val baselineY = -(labelPaint.descent() + labelPaint.ascent()) * 0.5f
        labelPaint.color = withAlpha(inkColor, (245 * masterAlpha).toInt())
        canvas.drawText(label, textX, baselineY, labelPaint)

        canvas.restore()
    }

    private fun drawDirectionChevron(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        angleDeg: Float,
        color: Int,
    ) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        strokePaint.strokeWidth = 1.9f * density
        strokePaint.color = color
        canvas.drawLine(-size * 0.55f, -size * 0.85f, size * 0.55f, 0f, strokePaint)
        canvas.drawLine(size * 0.55f, 0f, -size * 0.55f, size * 0.85f, strokePaint)
        canvas.restore()
    }
}

private fun createOverlayLayoutParams(
    useAccessibilityLayer: Boolean,
    widthPx: Int,
    heightPx: Int,
    touchable: Boolean = false,
): WindowManager.LayoutParams {
    val windowType =
        if (useAccessibilityLayer) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            TYPE_MAGNIFICATION_OVERLAY
        }
    val resolvedWidth = if (widthPx > 0) widthPx else WindowManager.LayoutParams.MATCH_PARENT
    val resolvedHeight = if (heightPx > 0) heightPx else WindowManager.LayoutParams.MATCH_PARENT
    val baseFlags =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    val flags = if (touchable) baseFlags else baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    return WindowManager.LayoutParams(
        resolvedWidth,
        resolvedHeight,
        windowType,
        flags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = 0
        y = 0
        VersionCompat.applyCutoutModeAlways(this)
    }
}

private fun resolveScreenSize(
    context: Context,
    windowManager: WindowManager,
): Pair<Float, Float> {
    val bounds = runCatching { VersionCompat.getScreenBounds(windowManager) }.getOrNull()
    if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
        return bounds.width().toFloat() to bounds.height().toFloat()
    }
    val metrics = context.resources.displayMetrics
    return metrics.widthPixels.toFloat() to metrics.heightPixels.toFloat()
}

private fun removeOverlayViewSafe(
    windowManager: WindowManager?,
    view: View,
) {
    if (windowManager == null) return
    runCatching {
        if (view.isAttachedToWindow) {
            windowManager.removeView(view)
        }
    }
}

private fun iconCacheKey(
    packageName: String,
    sizePx: Int,
): String = "$packageName@$sizePx"

private fun clampWithin(
    value: Float,
    minValue: Float,
    maxValue: Float,
    fallback: Float,
): Float {
    if (minValue > maxValue) return fallback
    return value.coerceIn(minValue, maxValue)
}

private fun isChineseLocale(): Boolean = Locale.getDefault().language.startsWith("zh")

private fun resolveSlotLabel(slot: PieSlot): String = resolveActionLabel(slot.action, slot.label)

private fun resolveActionLabel(
    action: String,
    customLabel: String,
): String {
    val trimmed = customLabel.trim()
    val shellId = GestureConfig.extractShellCommandId(action)
    if (shellId != null) {
        val liveName = RuntimeGestureConfig.shellCommandNameFor(shellId)?.trim()
        if (!liveName.isNullOrEmpty()) return liveName
        if (trimmed.isNotEmpty()) return trimmed
        return if (isChineseLocale()) "Shell 指令" else "Shell"
    }
    if (trimmed.isNotEmpty()) return trimmed

    val pkg = extractAppPackage(action)
    if (pkg != null) {
        val cached = sharedAppLabelCache.get(pkg)
        if (!cached.isNullOrEmpty()) return cached
        val segment = pkg.substringAfterLast('.').ifEmpty { pkg }
        return segment.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }

    val zh = isChineseLocale()
    return when {
        action == GestureConfig.ACTION_BACK -> if (zh) "返回" else "Back"
        action == GestureConfig.ACTION_HOME -> if (zh) "主页" else "Home"
        action == GestureConfig.ACTION_RECENTS -> if (zh) "最近任务" else "Recents"
        action == GestureConfig.ACTION_LAST_APP -> if (zh) "上个应用" else "Last App"
        action == GestureConfig.ACTION_NOTIFICATIONS -> if (zh) "通知栏" else "Notifications"
        action == GestureConfig.ACTION_QUICK_SETTINGS -> if (zh) "快捷设置" else "Quick Settings"
        action == GestureConfig.ACTION_SCREENSHOT -> if (zh) "截屏" else "Screenshot"
        action == GestureConfig.ACTION_LOCK_SCREEN -> if (zh) "锁屏" else "Lock Screen"
        action == GestureConfig.ACTION_SPLIT_SCREEN -> if (zh) "分屏" else "Split Screen"
        action == GestureConfig.ACTION_FREEFORM -> if (zh) "切换小窗" else "Small Window"
        action == GestureConfig.ACTION_SCROLL_TO_TOP -> if (zh) "滚动到顶部" else "Scroll Top"
        action == GestureConfig.ACTION_SCROLL_TO_BOTTOM -> if (zh) "滚动到底部" else "Scroll Bottom"
        action == GestureConfig.ACTION_ONE_HAND_TAP -> if (zh) "单手指针" else "Pointer"
        action == GestureConfig.ACTION_OPEN_AUTOMATION -> if (zh) "自动化" else "Automation"
        action == ACTION_PIE_MENU -> if (zh) "Pie 菜单" else "Pie Menu"
        action == ACTION_SUB_GESTURE -> if (zh) "子手势" else "Sub-Gesture"
        action.startsWith(GestureConfig.ACTION_AUTOMATION_PREFIX) -> if (zh) "自动化任务" else "Task"
        action.startsWith(GestureConfig.ACTION_SHELL_PREFIX) -> if (zh) "Shell 指令" else "Shell"
        else -> if (zh) "空槽位" else "Empty"
    }
}

private fun ellipsizeText(
    text: String,
    paint: Paint,
    maxWidthPx: Float,
    maxChars: Int,
): String {
    if (text.isEmpty()) return ""
    val candidate =
        if (text.length > maxChars) {
            text.take(maxChars - 1) + "…"
        } else {
            text
        }
    if (paint.measureText(candidate) <= maxWidthPx) return candidate
    val ellipsis = "…"
    var end = candidate.length - 1
    while (end > 1) {
        val shortened = text.take(end) + ellipsis
        if (paint.measureText(shortened) <= maxWidthPx) {
            return shortened
        }
        end -= 1
    }
    return text.take(1)
}

/**
 * Official Google Material 3 Rounded (24x24 viewport) vector paths for Pie / Sub-Gesture actions.
 * Uses PathParser with no Android resource-id lookup so rendering works identically inside system_server.
 */
internal object M3ActionIcons {
    private val pathCache = ConcurrentHashMap<String, Path>()

    private const val PATH_ARROW_BACK =
        "M19,11 H7.83 l4.88,-4.88 c0.39,-0.39,0.39,-1.03,0,-1.42 " +
            "c-0.39,-0.39,-1.02,-0.39,-1.41,0 l-6.59,6.59 c-0.39,0.39,-0.39,1.02,0,1.41 " +
            "l6.59,6.59 c0.39,0.39,1.02,0.39,1.41,0 c0.39,-0.39,0.39,-1.02,0,-1.41 " +
            "L7.83,13 H19 c0.55,0,1,-0.45,1,-1 s-0.45,-1,-1,-1 Z"

    private const val PATH_HOME =
        "M10,19 v-5 h4 v5 c0,0.55,0.45,1,1,1 h3 c0.55,0,1,-0.45,1,-1 v-7 h1.7 " +
            "c0.46,0,0.68,-0.57,0.33,-0.87 L12.67,3.6 c-0.38,-0.34,-0.96,-0.34,-1.34,0 " +
            "l-8.36,7.53 c-0.34,0.3,-0.13,0.87,0.33,0.87 H5 v7 c0,0.55,0.45,1,1,1 h3 " +
            "c0.55,0,1,-0.45,1,-1 Z"

    private const val PATH_FILTER_NONE =
        "M2,5 c-0.55,0,-1,0.45,-1,1 v15 c0,1.1,0.9,2,2,2 h15 c0.55,0,1,-0.45,1,-1 " +
            "s-0.45,-1,-1,-1 L4,21 c-0.55,0,-1,-0.45,-1,-1 L3,6 c0,-0.55,-0.45,-1,-1,-1 Z " +
            "M21,1 L7,1 c-1.1,0,-2,0.9,-2,2 v14 c0,1.1,0.9,2,2,2 h14 c1.1,0,2,-0.9,2,-2 " +
            "L23,3 c0,-1.1,-0.9,-2,-2,-2 Z M20,17 L8,17 c-0.55,0,-1,-0.45,-1,-1 L7,4 " +
            "c0,-0.55,0.45,-1,1,-1 h12 c0.55,0,1,0.45,1,1 v12 c0,0.55,-0.45,1,-1,1 Z"

    private const val PATH_SWAP_HORIZ =
        "M6.14,11.86 l-2.78,2.79 c-0.19,0.2,-0.19,0.51,0,0.71 l2.78,2.79 " +
            "c0.31,0.32,0.85,0.09,0.85,-0.35 L6.99,16 L13,16 c0.55,0,1,-0.45,1,-1 " +
            "s-0.45,-1,-1,-1 L6.99,14 v-1.79 c0,-0.45,-0.54,-0.67,-0.85,-0.35 Z " +
            "M20.65,8.65 l-2.78,-2.79 c-0.31,-0.32,-0.85,-0.09,-0.85,0.35 L17.02,8 " +
            "L11,8 c-0.55,0,-1,0.45,-1,1 s0.45,1,1,1 h6.01 v1.79 " +
            "c0,0.45,0.54,0.67,0.85,0.35 l2.78,-2.79 c0.2,-0.19,0.2,-0.51,0.01,-0.7 Z"

    private const val PATH_NOTIFICATIONS =
        "M12,22 c1.1,0,2,-0.9,2,-2 h-4 c0,1.1,0.89,2,2,2 Z M18,16 v-5 " +
            "c0,-3.07,-1.64,-5.64,-4.5,-6.32 L13.5,4 c0,-0.83,-0.67,-1.5,-1.5,-1.5 " +
            "s-1.5,0.67,-1.5,1.5 v0.68 C7.63,5.36,6,7.92,6,11 v5 l-1.29,1.29 " +
            "c-0.63,0.63,-0.19,1.71,0.7,1.71 h13.17 c0.89,0,1.34,-1.08,0.71,-1.71 L18,16 Z"

    private const val PATH_TUNE =
        "M3,18 c0,0.55,0.45,1,1,1 h5 v-2 L4,17 c-0.55,0,-1,0.45,-1,1 Z " +
            "M3,6 c0,0.55,0.45,1,1,1 h9 L13,5 L4,5 c-0.55,0,-1,0.45,-1,1 Z " +
            "M13,20 v-1 h7 c0.55,0,1,-0.45,1,-1 s-0.45,-1,-1,-1 h-7 v-1 " +
            "c0,-0.55,-0.45,-1,-1,-1 s-1,0.45,-1,1 v4 c0,0.55,0.45,1,1,1 s1,-0.45,1,-1 Z " +
            "M7,10 v1 L4,11 c-0.55,0,-1,0.45,-1,1 s0.45,1,1,1 h3 v1 " +
            "c0,0.55,0.45,1,1,1 s1,-0.45,1,-1 v-4 c0,-0.55,-0.45,-1,-1,-1 s-1,0.45,-1,1 Z " +
            "M21,12 c0,-0.55,-0.45,-1,-1,-1 h-9 v2 h9 c0.55,0,1,-0.45,1,-1 Z " +
            "M16,9 c0.55,0,1,-0.45,1,-1 L17,7 h3 c0.55,0,1,-0.45,1,-1 s-0.45,-1,-1,-1 " +
            "h-3 L17,4 c0,-0.55,-0.45,-1,-1,-1 s-1,0.45,-1,1 v4 c0,0.55,0.45,1,1,1 Z"

    private const val PATH_SCREENSHOT =
        "M17,1.01 L7,1 C5.9,1,5,1.9,5,3 v18 c0,1.1,0.9,2,2,2 h10 c1.1,0,2,-0.9,2,-2 " +
            "V3 C19,1.9,18.1,1.01,17,1.01 Z M17,18 H7 V6 h10 V18 Z M9.5,8.5 h1.75 " +
            "C11.66,8.5,12,8.16,12,7.75 v0 C12,7.34,11.66,7,11.25,7 h-2.5 " +
            "C8.34,7,8,7.34,8,7.75 v2.5 C8,10.66,8.34,11,8.75,11 h0 " +
            "c0.41,0,0.75,-0.34,0.75,-0.75 V8.5 Z M12.75,17 h2.5 c0.41,0,0.75,-0.34,0.75,-0.75 " +
            "v-2.5 c0,-0.41,-0.34,-0.75,-0.75,-0.75 h0 c-0.41,0,-0.75,0.34,-0.75,0.75 " +
            "v1.75 h-1.75 c-0.41,0,-0.75,0.34,-0.75,0.75 l0,0 C12,16.66,12.34,17,12.75,17 Z"

    private const val PATH_LOCK =
        "M18,8 h-1 L17,6 c0,-2.76,-2.24,-5,-5,-5 S7,3.24,7,6 v2 L6,8 " +
            "c-1.1,0,-2,0.9,-2,2 v10 c0,1.1,0.9,2,2,2 h12 c1.1,0,2,-0.9,2,-2 " +
            "L20,10 c0,-1.1,-0.9,-2,-2,-2 Z M12,17 c-1.1,0,-2,-0.9,-2,-2 " +
            "s0.9,-2,2,-2 s2,0.9,2,2 s-0.9,2,-2,2 Z M9,8 L9,6 c0,-1.66,1.34,-3,3,-3 " +
            "s3,1.34,3,3 v2 L9,8 Z"

    private const val PATH_SPLITSCREEN =
        "M18,4 v5 H6 V4 H18 Z M18,2 H6 C4.9,2,4,2.9,4,4 v5 c0,1.1,0.9,2,2,2 " +
            "h12 c1.1,0,2,-0.9,2,-2 V4 C20,2.9,19.1,2,18,2 Z M18,15 v5 H6 v-5 H18 Z " +
            "M18,13 H6 c-1.1,0,-2,0.9,-2,2 v5 c0,1.1,0.9,2,2,2 h12 c1.1,0,2,-0.9,2,-2 " +
            "v-5 C20,13.9,19.1,13,18,13 Z"

    private const val PATH_FREEFORM =
        "M18,11 h-6 c-0.55,0,-1,0.45,-1,1 v4 c0,0.55,0.45,1,1,1 h6 c0.55,0,1,-0.45,1,-1 " +
            "v-4 C19,11.45,18.55,11,18,11 Z M21,3 H3 C1.9,3,1,3.9,1,5 v14 c0,1.1,0.9,2,2,2 " +
            "h18 c1.1,0,2,-0.9,2,-2 V5 C23,3.9,22.1,3,21,3 Z M20,19 H4 c-0.55,0,-1,-0.45,-1,-1 " +
            "V6 c0,-0.55,0.45,-1,1,-1 h16 c0.55,0,1,0.45,1,1 v12 C21,18.55,20.55,19,20,19 Z"

    private const val PATH_VERTICAL_ALIGN_TOP =
        "M5,4 h14 c0.55,0,1,0.45,1,1 s-0.45,1,-1,1 H5 c-0.55,0,-1,-0.45,-1,-1 s0.45,-1,1,-1 Z " +
            "M11,11.83 l-2.88,2.88 c-0.39,0.39,-1.02,0.39,-1.41,0 " +
            "c-0.39,-0.39,-0.39,-1.02,0,-1.41 l4.59,-4.59 c0.39,-0.39,1.02,-0.39,1.41,0 " +
            "l4.59,4.59 c0.39,0.39,0.39,1.02,0,1.41 c-0.39,0.39,-1.02,0.39,-1.41,0 " +
            "L13,11.83 V20 c0,0.55,-0.45,1,-1,1 s-1,-0.45,-1,-1 V11.83 Z"

    private const val PATH_VERTICAL_ALIGN_BOTTOM =
        "M5,18 h14 c0.55,0,1,0.45,1,1 s-0.45,1,-1,1 H5 c-0.55,0,-1,-0.45,-1,-1 s0.45,-1,1,-1 Z " +
            "M13,12.17 l2.88,-2.88 c0.39,-0.39,1.02,-0.39,1.41,0 " +
            "c0.39,0.39,0.39,1.02,0,1.41 l-4.59,4.59 c-0.39,0.39,-1.02,0.39,-1.41,0 " +
            "L6.71,10.7 c-0.39,-0.39,-0.39,-1.02,0,-1.41 c0.39,-0.39,1.02,-0.39,1.41,0 " +
            "L11,12.17 V4 c0,-0.55,0.45,-1,1,-1 s1,0.45,1,1 v8.17 Z"

    private const val PATH_TOUCH_APP =
        "M8.79,9.24 V5.5 c0,-1.38,1.12,-2.5,2.5,-2.5 s2.5,1.12,2.5,2.5 v3.74 " +
            "c1.21,-0.81,2,-2.18,2,-3.74 c0,-2.49,-2.01,-4.5,-4.5,-4.5 s-4.5,2.01,-4.5,4.5 " +
            "C6.79,7.06,7.58,8.43,8.79,9.24 Z M14.29,11.71 c-0.28,-0.14,-0.58,-0.21,-0.89,-0.21 " +
            "h-0.61 v-6 c0,-0.83,-0.67,-1.5,-1.5,-1.5 s-1.5,0.67,-1.5,1.5 v10.74 " +
            "l-3.44,-0.72 c-0.37,-0.08,-0.76,0.04,-1.03,0.31 c-0.43,0.44,-0.43,1.14,0,1.58 " +
            "l4.01,4.01 C9.71,21.79,10.22,22,10.75,22 h6.1 c1,0,1.84,-0.73,1.98,-1.72 " +
            "l0.63,-4.47 c0.12,-0.85,-0.32,-1.69,-1.09,-2.07 L14.29,11.71 Z"

    private const val PATH_AUTO_AWESOME =
        "M19.46,8 l0.79,-1.75 L22,5.46 c0.39,-0.18,0.39,-0.73,0,-0.91 " +
            "l-1.75,-0.79 L19.46,2 c-0.18,-0.39,-0.73,-0.39,-0.91,0 l-0.79,1.75 " +
            "L16,4.54 c-0.39,0.18,-0.39,0.73,0,0.91 l1.75,0.79 L18.54,8 " +
            "C18.72,8.39,19.28,8.39,19.46,8 Z M11.5,9.5 L9.91,6 C9.56,5.22,8.44,5.22,8.09,6 " +
            "L6.5,9.5 L3,11.09 c-0.78,0.36,-0.78,1.47,0,1.82 l3.5,1.59 L8.09,18 " +
            "c0.36,0.78,1.47,0.78,1.82,0 l1.59,-3.5 l3.5,-1.59 c0.78,-0.36,0.78,-1.47,0,-1.82 " +
            "L11.5,9.5 Z M18.54,16 l-0.79,1.75 L16,18.54 c-0.39,0.18,-0.39,0.73,0,0.91 " +
            "l1.75,0.79 L18.54,22 c0.18,0.39,0.73,0.39,0.91,0 l0.79,-1.75 L22,19.46 " +
            "c0.39,-0.18,0.39,-0.73,0,-0.91 l-1.75,-0.79 L19.46,16 C19.28,15.61,18.72,15.61,18.54,16 Z"

    private const val PATH_PIE_CHART =
        "M11,3.18 v17.64 c0,0.64,-0.59,1.12,-1.21,0.98 C5.32,20.8,2,16.79,2,12 " +
            "s3.32,-8.8,7.79,-9.8 c0.62,-0.14,1.21,0.34,1.21,0.98 Z M13.03,3.18 v6.81 " +
            "c0,0.55,0.45,1,1,1 h6.79 c0.64,0,1.12,-0.59,0.98,-1.22 " +
            "c-0.85,-3.76,-3.8,-6.72,-7.55,-7.57 c-0.63,-0.14,-1.22,0.34,-1.22,0.98 Z " +
            "M13.03,14.01 v6.81 c0,0.64,0.59,1.12,1.22,0.98 c3.76,-0.85,6.71,-3.82,7.56,-7.58 " +
            "c0.14,-0.62,-0.35,-1.22,-0.98,-1.22 h-6.79 c-0.56,0.01,-1.01,0.46,-1.01,1.01 Z"

    private const val PATH_TERMINAL =
        "M20,4 H4 C2.89,4,2,4.9,2,6 v12 c0,1.1,0.89,2,2,2 h16 c1.1,0,2,-0.9,2,-2 " +
            "V6 C22,4.9,21.1,4,20,4 Z M20,18 H4 V8 h16 V18 Z M18,16 c0,0.55,-0.45,1,-1,1 " +
            "h-4 c-0.55,0,-1,-0.45,-1,-1 s0.45,-1,1,-1 h4 C17.55,15,18,15.45,18,16 Z " +
            "M6.79,9.71 c0.39,-0.39,1.02,-0.39,1.41,0 l2.59,2.59 c0.39,0.39,0.39,1.02,0,1.41 " +
            "l-2.59,2.59 c-0.39,0.39,-1.02,0.39,-1.41,0 c-0.39,-0.39,-0.39,-1.02,0,-1.41 " +
            "L8.67,13 L6.79,11.12 C6.4,10.73,6.4,10.1,6.79,9.71 Z"

    private const val PATH_REMOVE =
        "M18,13 H6 c-0.55,0,-1,-0.45,-1,-1 s0.45,-1,1,-1 h12 c0.55,0,1,0.45,1,1 s-0.45,1,-1,1 Z"

    fun pathForAction(action: String): Path? {
        val key = normalizeKey(action)
        pathCache[key]?.let { return it }
        val data = pathDataForKey(key)
        val parsed = runCatching { PathParser.createPathFromPathData(data) }.getOrNull() ?: return null
        pathCache[key] = parsed
        return parsed
    }

    private fun normalizeKey(action: String): String {
        return when {
            action.startsWith(GestureConfig.ACTION_AUTOMATION_PREFIX) -> GestureConfig.ACTION_OPEN_AUTOMATION
            action.startsWith(GestureConfig.ACTION_SHELL_PREFIX) -> GestureConfig.ACTION_SHELL_PREFIX
            else -> action
        }
    }

    private fun pathDataForKey(key: String): String {
        return when (key) {
            GestureConfig.ACTION_BACK -> PATH_ARROW_BACK
            GestureConfig.ACTION_HOME -> PATH_HOME
            GestureConfig.ACTION_RECENTS -> PATH_FILTER_NONE
            GestureConfig.ACTION_LAST_APP -> PATH_SWAP_HORIZ
            GestureConfig.ACTION_NOTIFICATIONS -> PATH_NOTIFICATIONS
            GestureConfig.ACTION_QUICK_SETTINGS -> PATH_TUNE
            GestureConfig.ACTION_SCREENSHOT -> PATH_SCREENSHOT
            GestureConfig.ACTION_LOCK_SCREEN -> PATH_LOCK
            GestureConfig.ACTION_SPLIT_SCREEN -> PATH_SPLITSCREEN
            GestureConfig.ACTION_FREEFORM -> PATH_FREEFORM
            GestureConfig.ACTION_SCROLL_TO_TOP -> PATH_VERTICAL_ALIGN_TOP
            GestureConfig.ACTION_SCROLL_TO_BOTTOM -> PATH_VERTICAL_ALIGN_BOTTOM
            GestureConfig.ACTION_ONE_HAND_TAP -> PATH_TOUCH_APP
            GestureConfig.ACTION_OPEN_AUTOMATION -> PATH_AUTO_AWESOME
            GestureConfig.ACTION_SHELL_PREFIX -> PATH_TERMINAL
            ACTION_PIE_MENU -> PATH_PIE_CHART
            else -> PATH_REMOVE
        }
    }
}

internal fun drawSystemActionVectorIcon(
    canvas: Canvas,
    action: String,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Int,
    strokePaint: Paint,
    fillPaint: Paint,
) {
    val path = M3ActionIcons.pathForAction(action)
    if (path != null) {
        val size = radius * 2f
        val scale = size / 24f
        fillPaint.color = color
        canvas.save()
        canvas.translate(cx - radius, cy - radius)
        canvas.scale(scale, scale)
        canvas.drawPath(path, fillPaint)
        canvas.restore()
        return
    }
    strokePaint.color = color
    strokePaint.strokeWidth = (radius * 0.165f).coerceAtLeast(2f)
    canvas.drawLine(cx - radius * 0.5f, cy, cx + radius * 0.5f, cy, strokePaint)
}

/**
 * Frosted thick Liquid Glass circular orb (`GlassSurface` frost + curved refractive wall +
 * icy specular dome + caustic exit glow + crisp double bevel inside single circle; zero shadow).
 */
internal fun drawLiquidGlassOrb(
    canvas: Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    tintRgb: Int,
    accentRgb: Int,
    rimNeutralRgb: Int,
    focusMorph: Float,
    bounceShimmer: Float = 0f,
    alphaFraction: Float,
    density: Float,
    fillPaint: Paint,
    rimPaint: Paint,
) {
    val alpha = alphaFraction.coerceIn(0f, 1f)
    if (alpha <= 0.004f || radius <= 1f) return
    val morph = focusMorph.coerceIn(0f, 1f)
    val shimmer = bounceShimmer.coerceIn(0f, 1f)
    val lightSurface = isLightColor(tintRgb)
    val frostBase =
        if (lightSurface) {
            blendRgb(blendRgb(tintRgb, 0xFFF7FBF8.toInt(), 0.58f), accentRgb, 0.10f * morph)
        } else {
            blendRgb(blendRgb(tintRgb, 0xFF2B342F.toInt(), 0.45f), accentRgb, 0.14f * morph)
        }

    // 1. Milky frosted glass core (veils clutter underneath like frosted glass, scales smoothly 30%..100%)
    val topFrost = if (lightSurface) lightenColor(frostBase, 0.46f) else lightenColor(frostBase, 0.22f)
    val bottomFrost = if (lightSurface) darkenColor(frostBase, 0.07f) else darkenColor(frostBase, 0.10f)
    val frostAlphaTop = ((238f + 22f * shimmer) * alpha).toInt().coerceIn(24, 238)
    val frostAlphaMid = ((225f + 16f * morph) * alpha).toInt().coerceIn(18, 224)
    val frostAlphaBot = ((230f + 18f * morph) * alpha).toInt().coerceIn(22, 232)
    fillPaint.shader =
        LinearGradient(
            cx - radius * 0.4f,
            cy - radius,
            cx + radius * 0.4f,
            cy + radius,
            intArrayOf(
                withAlpha(topFrost, frostAlphaTop),
                withAlpha(frostBase, frostAlphaMid),
                withAlpha(bottomFrost, frostAlphaBot),
            ),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawCircle(cx, cy, radius, fillPaint)

    // 2. Thick curved glass edge refraction wall (depth ring inside perimeter)
    val wallEdgeColor =
        if (lightSurface) {
            blendRgb(0xFF8EA397.toInt(), accentRgb, 0.24f * morph)
        } else {
            blendRgb(0xFF9EB5A8.toInt(), accentRgb, 0.30f * morph)
        }
    val wallAlpha = ((if (lightSurface) 195f else 166f) + 26f * morph) * alpha
    fillPaint.shader =
        RadialGradient(
            cx,
            cy,
            radius,
            intArrayOf(
                0x00FFFFFF,
                0x00FFFFFF,
                withAlpha(wallEdgeColor, (wallAlpha * 0.48f).toInt().coerceIn(0, 255)),
                withAlpha(wallEdgeColor, wallAlpha.toInt().coerceIn(0, 255)),
            ),
            floatArrayOf(0f, 0.68f, 0.88f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawCircle(cx, cy, radius, fillPaint)

    // 3. Clipped glass dome specular sheen + internal caustic refraction arc
    val clipPath = Path().apply { addCircle(cx, cy, (radius - 1.0f * density).coerceAtLeast(1f), Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(clipPath)

    // Diagonal curved lens top sheen
    val sheenTopAlpha = ((if (lightSurface) 255f else 153f) + 22f * shimmer) * alpha
    fillPaint.shader =
        LinearGradient(
            cx - radius * 0.45f,
            cy - radius,
            cx + radius * 0.25f,
            cy + radius * 0.08f,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), sheenTopAlpha.toInt().coerceIn(0, 255)),
                withAlpha(0xFFFFFFFF.toInt(), (sheenTopAlpha * 0.42f).toInt().coerceIn(0, 255)),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.38f, 0.72f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawCircle(cx, cy, radius, fillPaint)

    // Crisp upper-left glass specular crescent
    val domeCx = cx - radius * 0.24f
    val domeCy = cy - radius * 0.50f
    val domeRx = radius * 0.68f
    val domeRy = radius * 0.26f
    val domeRect = RectF(domeCx - domeRx, domeCy - domeRy, domeCx + domeRx, domeCy + domeRy)
    fillPaint.shader =
        LinearGradient(
            domeRect.left,
            domeRect.top,
            domeRect.left,
            domeRect.bottom,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), (255f * alpha).toInt().coerceIn(0, 255)),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.save()
    canvas.rotate(-24f, domeCx, domeCy)
    canvas.drawOval(domeRect, fillPaint)
    canvas.restore()

    // Bottom-right caustic refraction bounce (tinted subtly with accent on focus/bounce)
    val causticCx = cx + radius * 0.28f
    val causticCy = cy + radius * 0.54f
    val causticRx = radius * 0.64f
    val causticRy = radius * 0.24f
    val causticRect = RectF(causticCx - causticRx, causticCy - causticRy, causticCx + causticRx, causticCy + causticRy)
    val causticRgb = blendRgb(0xFFE3F6EE.toInt(), accentRgb, 0.25f + 0.45f * morph)
    val causticAlpha = ((220f + 60f * morph + 55f * shimmer) * alpha).toInt().coerceIn(0, 255)
    fillPaint.shader =
        RadialGradient(
            causticCx,
            causticCy,
            causticRx,
            intArrayOf(withAlpha(causticRgb, causticAlpha), 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.save()
    canvas.rotate(-24f, causticCx, causticCy)
    canvas.drawOval(causticRect, fillPaint)
    canvas.restore()

    canvas.restore()
    fillPaint.shader = null

    // 4. Refined silky inner refractive glass lip (0.60dp delicate bevel)
    val innerBevelW = 0.60f * density
    rimPaint.strokeWidth = innerBevelW
    rimPaint.shader =
        LinearGradient(
            cx - radius,
            cy - radius,
            cx + radius,
            cy + radius,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), (74f * alpha).toInt().coerceIn(0, 255)),
                withAlpha(0xFFFFFFFF.toInt(), (54f * alpha).toInt().coerceIn(0, 255)),
                withAlpha(blendRgb(0xFFFFFFFF.toInt(), accentRgb, 0.35f * morph), (62f * alpha).toInt().coerceIn(0, 255)),
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawCircle(cx, cy, (radius - innerBevelW * 0.78f).coerceAtLeast(1f), rimPaint)

    // 5. Single outer crisp glass edge hairline (soft bevelScale 0.30x)
    val outerRimRgb = blendRgb(rimNeutralRgb, accentRgb, 0.38f * morph)
    rimPaint.strokeWidth = 1.0f * density
    rimPaint.shader =
        LinearGradient(
            cx - radius,
            cy - radius,
            cx + radius,
            cy + radius,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), (210f * alpha).toInt().coerceIn(0, 255)),
                withAlpha(outerRimRgb, ((if (lightSurface) 44f else 40f) * alpha).toInt().coerceIn(0, 255)),
                withAlpha(outerRimRgb, ((if (lightSurface) 52f else 47f) * alpha).toInt().coerceIn(0, 255)),
            ),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawCircle(cx, cy, (radius - 0.5f * density).coerceAtLeast(1f), rimPaint)
    rimPaint.shader = null
}

/**
 * Frosted thick Liquid Glass capsule pill (matches [drawLiquidGlassOrb], zero drop shadow).
 */
internal fun drawLiquidGlassPill(
    canvas: Canvas,
    rect: RectF,
    tintRgb: Int,
    accentRgb: Int,
    rimNeutralRgb: Int,
    highlightFraction: Float,
    alphaFraction: Float,
    density: Float,
    fillPaint: Paint,
    rimPaint: Paint,
) {
    val alpha = alphaFraction.coerceIn(0f, 1f)
    if (alpha <= 0.004f || rect.width() <= 2f || rect.height() <= 2f) return
    val corner = rect.height() * 0.5f
    val morph = highlightFraction.coerceIn(0f, 1f)
    val lightSurface = isLightColor(tintRgb)
    val frostBase =
        if (lightSurface) {
            blendRgb(blendRgb(tintRgb, 0xFFF7FBF8.toInt(), 0.58f), accentRgb, 0.10f * morph)
        } else {
            blendRgb(blendRgb(tintRgb, 0xFF2B342F.toInt(), 0.45f), accentRgb, 0.14f * morph)
        }

    // 1. Milky frosted glass capsule body
    val topFrost = if (lightSurface) lightenColor(frostBase, 0.42f) else lightenColor(frostBase, 0.20f)
    val bottomFrost = if (lightSurface) darkenColor(frostBase, 0.08f) else darkenColor(frostBase, 0.10f)
    val topAlpha = (240f * alpha).toInt().coerceIn(26, 240)
    val midAlpha = ((220f + 18f * morph) * alpha).toInt().coerceIn(20, 228)
    val botAlpha = ((232f + 16f * morph) * alpha).toInt().coerceIn(24, 236)
    fillPaint.shader =
        LinearGradient(
            rect.left,
            rect.top,
            rect.left,
            rect.bottom,
            intArrayOf(
                withAlpha(topFrost, topAlpha),
                withAlpha(frostBase, midAlpha),
                withAlpha(bottomFrost, botAlpha),
            ),
            floatArrayOf(0f, 0.54f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawRoundRect(rect, corner, corner, fillPaint)

    // 2. Clipped upper specular glass ribbon + lower caustic exit reflection
    val clipPath = Path().apply { addRoundRect(rect, corner, corner, Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(clipPath)

    val topRibbon =
        RectF(
            rect.left + corner * 0.22f,
            rect.top + 1.2f * density,
            rect.right - corner * 0.22f,
            rect.top + rect.height() * 0.44f,
        )
    val shineAlpha = ((if (lightSurface) 255f else 158f) * alpha).toInt().coerceIn(0, 255)
    fillPaint.shader =
        LinearGradient(
            topRibbon.left,
            topRibbon.top,
            topRibbon.left,
            topRibbon.bottom,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), shineAlpha),
                withAlpha(0xFFFFFFFF.toInt(), (shineAlpha * 0.26f).toInt()),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawRoundRect(topRibbon, topRibbon.height() * 0.5f, topRibbon.height() * 0.5f, fillPaint)

    val bottomCaustic =
        RectF(
            rect.left + corner * 0.32f,
            rect.bottom - rect.height() * 0.28f,
            rect.right - corner * 0.32f,
            rect.bottom - 1f * density,
        )
    val causticRgb = blendRgb(0xFFE3F6EE.toInt(), accentRgb, 0.35f * morph)
    fillPaint.shader =
        LinearGradient(
            bottomCaustic.left,
            bottomCaustic.bottom,
            bottomCaustic.left,
            bottomCaustic.top,
            intArrayOf(withAlpha(causticRgb, ((220f + 42f * morph) * alpha).toInt().coerceIn(0, 255)), 0x00FFFFFF),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawRoundRect(bottomCaustic, bottomCaustic.height() * 0.5f, bottomCaustic.height() * 0.5f, fillPaint)

    canvas.restore()
    fillPaint.shader = null

    // 3. Delicate inner glass bevel + single crisp outer hairline (matches 0.30x bevelScale)
    val inset = 1.25f * density
    rimPaint.strokeWidth = 0.50f * density
    rimPaint.shader =
        LinearGradient(
            rect.left,
            rect.top,
            rect.right,
            rect.bottom,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), (74f * alpha).toInt().coerceIn(0, 255)),
                withAlpha(0xFFFFFFFF.toInt(), (48f * alpha).toInt().coerceIn(0, 255)),
                withAlpha(blendRgb(0xFFFFFFFF.toInt(), accentRgb, 0.35f * morph), (59f * alpha).toInt().coerceIn(0, 255)),
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawRoundRect(
        rect.left + inset,
        rect.top + inset,
        rect.right - inset,
        rect.bottom - inset,
        (corner - inset).coerceAtLeast(1f),
        (corner - inset).coerceAtLeast(1f),
        rimPaint,
    )

    val outerRimRgb = blendRgb(rimNeutralRgb, accentRgb, 0.42f * morph)
    rimPaint.strokeWidth = 1.0f * density
    rimPaint.shader =
        LinearGradient(
            rect.left,
            rect.top,
            rect.right,
            rect.bottom,
            intArrayOf(
                withAlpha(0xFFFFFFFF.toInt(), (205f * alpha).toInt().coerceIn(0, 255)),
                withAlpha(outerRimRgb, ((if (lightSurface) 44f else 39f) * alpha).toInt().coerceIn(0, 255)),
                withAlpha(outerRimRgb, ((if (lightSurface) 50f else 46f) * alpha).toInt().coerceIn(0, 255)),
            ),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )
    canvas.drawRoundRect(rect, corner, corner, rimPaint)
    rimPaint.shader = null
}

private fun withAlpha(
    color: Int,
    alpha: Int,
): Int {
    val safeAlpha = alpha.coerceIn(0, 255)
    return Color.argb(safeAlpha, Color.red(color), Color.green(color), Color.blue(color))
}

private fun blendRgb(
    fromColor: Int,
    toColor: Int,
    fraction: Float,
): Int {
    val t = fraction.coerceIn(0f, 1f)
    val r = (Color.red(fromColor) + (Color.red(toColor) - Color.red(fromColor)) * t).toInt()
    val g = (Color.green(fromColor) + (Color.green(toColor) - Color.green(fromColor)) * t).toInt()
    val b = (Color.blue(fromColor) + (Color.blue(toColor) - Color.blue(fromColor)) * t).toInt()
    return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
}

private fun lightenColor(
    color: Int,
    amount: Float,
): Int = blendRgb(color, 0xFFFFFFFF.toInt(), amount)

private fun darkenColor(
    color: Int,
    amount: Float,
): Int = blendRgb(color, 0xFF000000.toInt(), amount)

private fun isLightColor(color: Int): Boolean {
    val luminance =
        (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f
    return luminance > 0.62f
}

private fun resolveInkColor(surfaceColor: Int): Int {
    return if (isLightColor(surfaceColor)) 0xFF141916.toInt() else 0xFFF7FAF8.toInt()
}
