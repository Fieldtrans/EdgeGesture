package com.example.edgegesture

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.logging.AppLogger
import com.example.edgegesture.ui.screens.NewUserGuideDialog
import com.example.edgegesture.ui.screens.SettingsScreen
import com.example.edgegesture.ui.theme.EdgeGestureTheme
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val KEY_NEW_USER_GUIDE_SHOWN = "new_user_guide_shown"
private const val SAVE_DEBOUNCE_MS = 150L
private const val MAX_IMPORT_BYTES = 512 * 1024

class MainActivity : ComponentActivity() {
    private var latestState: SettingsState? = null
    private var settingsState by mutableStateOf(SettingsState.default())
    private var hookStatusState by mutableStateOf(HookStatus.default())
    private var appLanguageState by mutableStateOf(AppLanguage.SYSTEM)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingSaveRunnable: Runnable? = null
    private var pendingSaveState: SettingsState? = null
    private var statusRefreshRunnable: Runnable? = null
    private var configReceiverRegistered: Boolean = false

    private val configChangedReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                if (intent?.action != GestureConfig.ACTION_CONFIG_CHANGED) return
                syncExternalConfigState()
                hookStatusState = readHookStatus()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLogger.initApp(this)
        CrashReporter.install(this)
        AppLogger.i("App", "MainActivity started")
        enableEdgeToEdge()
        requestHighRefreshRate()

        appLanguageState = AppLanguageManager.sync(this)
        val initialState = loadState()
        latestState = initialState
        settingsState = initialState
        applyExcludeFromRecents(initialState.excludeFromRecents)
        hookStatusState = readHookStatus()
        syncDeviceProtectedConfig(initialState)
        val initialIntent = buildConfigIntent(initialState)
        EdgeAccessibilityService.activeInstance()?.applyConfig(initialIntent)
        sendBroadcast(initialIntent)

        setContent {
            val prefs = remember { getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE) }
            var showGuide by remember {
                mutableStateOf(!prefs.getBoolean(KEY_NEW_USER_GUIDE_SHOWN, false))
            }

            key(appLanguageState) {
                EdgeGestureTheme {
                    SettingsScreen(
                        settings = settingsState,
                        onSettingsChange = { next ->
                            settingsState = next
                            latestState = next
                            scheduleSaveConfig(next)
                        },
                        onExport = { uri ->
                            exportConfig(uri, settingsState)
                        },
                        onImport = { uri ->
                            importConfigAsync(uri) { imported ->
                                settingsState = imported
                                latestState = imported
                                flushSaveConfig(imported)
                                Toast.makeText(this, t("配置已导入", "Config imported"), Toast.LENGTH_SHORT).show()
                            }
                        },
                        hookStatus = hookStatusState,
                        onShowGuide = { showGuide = true },
                        appLanguage = appLanguageState,
                        onLanguageChange = { next ->
                            AppLanguageManager.apply(this, next)
                            appLanguageState = next
                            hookStatusState = readHookStatus()
                        },
                    )

                    if (showGuide) {
                        NewUserGuideDialog(
                            onDismiss = {
                                prefs.edit().putBoolean(KEY_NEW_USER_GUIDE_SHOWN, true).apply()
                                showGuide = false
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        registerConfigReceiver()
    }

    override fun onStop() {
        unregisterConfigReceiver()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        appLanguageState = AppLanguageManager.sync(this)
        syncExternalConfigState()
        latestState?.let { applyExcludeFromRecents(it.excludeFromRecents) }
        hookStatusState = readHookStatus()
        val current = latestState
        if (current != null && current.enabled && !hookStatusState.enhancedActive && hookStatusState.lsposedLoaded) {
            sendBroadcast(buildConfigIntent(current))
            statusRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
            val refreshRunnable =
                Runnable {
                    statusRefreshRunnable = null
                    hookStatusState = readHookStatus()
                }
            statusRefreshRunnable = refreshRunnable
            mainHandler.postDelayed(refreshRunnable, 450L)
        }
    }

    override fun onPause() {
        pendingSaveState?.let { flushSaveConfig(it) }
        super.onPause()
    }

    override fun onDestroy() {
        pendingSaveRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSaveRunnable = null
        statusRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
        statusRefreshRunnable = null
        super.onDestroy()
    }

    private fun requestHighRefreshRate() {
        runCatching {
            val attrs = window.attributes
            attrs.preferredRefreshRate = 120f
            window.attributes = attrs
        }
    }

    private fun registerConfigReceiver() {
        if (configReceiverRegistered) return
        val filter = IntentFilter(GestureConfig.ACTION_CONFIG_CHANGED)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(configChangedReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(configChangedReceiver, filter)
            }
            configReceiverRegistered = true
        }
    }

    private fun unregisterConfigReceiver() {
        if (!configReceiverRegistered) return
        runCatching { unregisterReceiver(configChangedReceiver) }
        configReceiverRegistered = false
    }

    private fun syncExternalConfigState() {
        if (pendingSaveState != null) return
        val fresh = loadState()
        if (fresh != latestState) {
            settingsState = fresh
            latestState = fresh
        }
    }

    private fun loadState(): SettingsState {
        val prefs = SavedConfigBroadcaster.chooseConfigPrefs(this)

        val resolvedLeftSwipe = GestureConfig.resolveEdgeSwipeEnabled(prefs, "left")
        val resolvedRightSwipe = GestureConfig.resolveEdgeSwipeEnabled(prefs, "right")
        val resolvedLeftDoubleTap = GestureConfig.resolveEdgeDoubleTapEnabled(prefs, "left")
        val resolvedRightDoubleTap = GestureConfig.resolveEdgeDoubleTapEnabled(prefs, "right")
        val resolvedSwipeEnabled = resolvedLeftSwipe || resolvedRightSwipe
        val resolvedDoubleTapEnabled = resolvedLeftDoubleTap || resolvedRightDoubleTap
        val resolvedVerboseLogging = prefs.getBoolean(GestureConfig.KEY_VERBOSE_LOGGING, GestureConfig.DEFAULT_VERBOSE_LOGGING)
        val resolvedPointerDwellMs = GestureConfig.resolvePointerDwellMs(prefs)
        RuntimeGestureConfig.verboseLogging = resolvedVerboseLogging

        // 配置版本迁移：v3 恢复 v1.4.2 升级开关；v4 将未改动的旧默认指针蓄力时间 520ms 迁至 750ms（仅执行一次）
        val configVersion = prefs.getInt(GestureConfig.KEY_CONFIG_SCHEMA_VERSION, 0)
        if (configVersion < GestureConfig.CURRENT_CONFIG_SCHEMA_VERSION) {
            val migratedAt = System.currentTimeMillis()
            val normalPrefs = getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
            val devicePrefs =
                createDeviceProtectedStorageContext()
                    .getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
            val shouldPersistSwitches = prefs.contains(GestureConfig.KEY_ENABLED)
            listOf(normalPrefs, devicePrefs).forEach { target ->
                runCatching {
                    val editor =
                        target.edit().putInt(
                            GestureConfig.KEY_CONFIG_SCHEMA_VERSION,
                            GestureConfig.CURRENT_CONFIG_SCHEMA_VERSION,
                        )
                    if (shouldPersistSwitches) {
                        editor
                            .putBoolean(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, resolvedSwipeEnabled)
                            .putBoolean(GestureConfig.KEY_DOUBLE_TAP_ENABLED, resolvedDoubleTapEnabled)
                            .putBoolean(GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED, resolvedLeftSwipe)
                            .putBoolean(GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED, resolvedRightSwipe)
                            .putBoolean(GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED, resolvedLeftDoubleTap)
                            .putBoolean(GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED, resolvedRightDoubleTap)
                            .putInt(GestureConfig.KEY_POINTER_DWELL_MS, resolvedPointerDwellMs)
                            .putLong(GestureConfig.KEY_CONFIG_UPDATED_AT, migratedAt)
                    }
                    editor.apply()
                }
            }
            if (shouldPersistSwitches) {
                AppLogger.i(
                    "Config",
                    "migrated config schema v$configVersion->v${GestureConfig.CURRENT_CONFIG_SCHEMA_VERSION} " +
                        "swipe=$resolvedSwipeEnabled doubleTap=$resolvedDoubleTapEnabled dwellMs=$resolvedPointerDwellMs",
                )
            }
        }

        val actionByKey =
            buildMap {
                GestureConfig.edges.forEach { edge ->
                    GestureConfig.gestures.forEach { gesture ->
                        val key = GestureConfig.actionKey(edge, gesture)
                        val savedAction =
                            prefs.getString(key, GestureConfig.defaultAction(edge, gesture))
                                ?: GestureConfig.defaultAction(edge, gesture)
                        val baseAction = GestureConfig.sanitizeAction(gesture, savedAction)
                        put(key, baseAction)
                        GestureConfig.zones.forEach { zone ->
                            val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                            val savedZone = if (prefs.contains(zoneKey)) prefs.getString(zoneKey, null) else null
                            put(zoneKey, GestureConfig.sanitizeAction(gesture, savedZone ?: baseAction))
                        }
                    }
                }
                GestureConfig.bottomZones.forEach { zone ->
                    GestureConfig.bottomGestures.forEach { gesture ->
                        val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                        val defaultAction = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                        val savedZone = if (prefs.contains(zoneKey)) prefs.getString(zoneKey, null) else null
                        put(zoneKey, GestureConfig.sanitizeAction(gesture, savedZone ?: defaultAction))
                    }
                }
            }

        val rawTriggerStart =
            prefs.getInt(
                GestureConfig.KEY_TRIGGER_REGION_START_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
            ).coerceIn(0, 100)
        val rawTriggerEnd =
            prefs.getInt(
                GestureConfig.KEY_TRIGGER_REGION_END_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
            ).coerceIn(0, 100)
        val rawLeftStart =
            prefs.getInt(
                GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
            ).coerceIn(0, 100)
        val rawLeftEnd =
            prefs.getInt(
                GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
            ).coerceIn(0, 100)
        val rawRightStart =
            prefs.getInt(
                GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
            ).coerceIn(0, 100)
        val rawRightEnd =
            prefs.getInt(
                GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
            ).coerceIn(0, 100)
        val rawHotspotStart =
            prefs.getInt(
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT,
                GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        val rawHotspotEnd =
            prefs.getInt(
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT,
                GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)

        return SettingsState(
            enabled = prefs.getBoolean(GestureConfig.KEY_ENABLED, GestureConfig.DEFAULT_ENABLED),
            edgeWidthDp = prefs.getInt(GestureConfig.KEY_EDGE_WIDTH_DP, GestureConfig.DEFAULT_EDGE_WIDTH_DP),
            swipeDistanceDp = prefs.getInt(GestureConfig.KEY_SWIPE_DISTANCE_DP, GestureConfig.DEFAULT_SWIPE_DISTANCE_DP),
            triggerRegionStartPercent = minOf(rawTriggerStart, rawTriggerEnd),
            triggerRegionEndPercent = maxOf(rawTriggerStart, rawTriggerEnd),
            swipeAngleDegrees = prefs.getInt(GestureConfig.KEY_SWIPE_ANGLE_DEGREES, GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES),
            doubleTapTimeoutMs =
                prefs.getInt(
                    GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS,
                    GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS,
                ),
            notificationShadeMode =
                GestureConfig.sanitizeNotificationShadeMode(
                    prefs.getString(
                        GestureConfig.KEY_NOTIFICATION_SHADE_MODE,
                        GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE,
                    ),
                ),
            notificationTopEdgeDp =
                prefs.getInt(
                    GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP,
                    GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP,
                ).coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP),
            notificationHotspotStartPercent = minOf(rawHotspotStart, rawHotspotEnd),
            notificationHotspotEndPercent = maxOf(rawHotspotStart, rawHotspotEnd),
            pointerRadiusDp = prefs.getInt(GestureConfig.KEY_POINTER_RADIUS_DP, GestureConfig.DEFAULT_POINTER_RADIUS_DP),
            pointerControlAlpha =
                prefs.getInt(
                    GestureConfig.KEY_POINTER_CONTROL_ALPHA,
                    GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA,
                ),
            pointerSensitivity = prefs.getInt(GestureConfig.KEY_POINTER_SENSITIVITY, GestureConfig.DEFAULT_POINTER_SENSITIVITY),
            pointerArrowDp = prefs.getInt(GestureConfig.KEY_POINTER_ARROW_DP, GestureConfig.DEFAULT_POINTER_ARROW_DP),
            pointerTouchAreaDp =
                prefs.getInt(
                    GestureConfig.KEY_POINTER_TOUCH_AREA_DP,
                    GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP,
                ).coerceIn(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, GestureConfig.POINTER_TOUCH_AREA_MAX_DP),
            pointerLineDp = prefs.getInt(GestureConfig.KEY_POINTER_LINE_DP, GestureConfig.DEFAULT_POINTER_LINE_DP),
            pointerMarginDp = prefs.getInt(GestureConfig.KEY_POINTER_MARGIN_DP, GestureConfig.DEFAULT_POINTER_MARGIN_DP),
            pointerCancelDistanceDp =
                prefs.getInt(
                    GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP,
                    GestureConfig.DEFAULT_POINTER_CANCEL_DISTANCE_DP,
                ),
            pointerTimeoutMs = prefs.getInt(GestureConfig.KEY_POINTER_TIMEOUT_MS, GestureConfig.DEFAULT_POINTER_TIMEOUT_MS),
            pointerSmoothing = prefs.getInt(GestureConfig.KEY_POINTER_SMOOTHING, GestureConfig.DEFAULT_POINTER_SMOOTHING),
            pointerMaxSpeed = prefs.getInt(GestureConfig.KEY_POINTER_MAX_SPEED, GestureConfig.DEFAULT_POINTER_MAX_SPEED),
            pointerCurve = prefs.getInt(GestureConfig.KEY_POINTER_CURVE, GestureConfig.DEFAULT_POINTER_CURVE),
            pointerControlStyle =
                prefs.getString(
                    GestureConfig.KEY_POINTER_CONTROL_STYLE,
                    GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
                ) ?: GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
            trackerBallDp = prefs.getInt(GestureConfig.KEY_TRACKER_BALL_DP, GestureConfig.DEFAULT_TRACKER_BALL_DP),
            trackerCursorDp = prefs.getInt(GestureConfig.KEY_TRACKER_CURSOR_DP, GestureConfig.DEFAULT_TRACKER_CURSOR_DP),
            trackerCancelRadiusDp =
                prefs.getInt(
                    GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP,
                    GestureConfig.DEFAULT_TRACKER_CANCEL_RADIUS_DP,
                ),
            trackerSensitivity = prefs.getInt(GestureConfig.KEY_TRACKER_SENSITIVITY, GestureConfig.DEFAULT_TRACKER_SENSITIVITY),
            trackerMaxSpeed = prefs.getInt(GestureConfig.KEY_TRACKER_MAX_SPEED, GestureConfig.DEFAULT_TRACKER_MAX_SPEED),
            trackerSmoothing = prefs.getInt(GestureConfig.KEY_TRACKER_SMOOTHING, GestureConfig.DEFAULT_TRACKER_SMOOTHING),
            pointerColorRed = prefs.getInt(GestureConfig.KEY_POINTER_COLOR_RED, GestureConfig.DEFAULT_POINTER_COLOR_RED),
            pointerColorGreen = prefs.getInt(GestureConfig.KEY_POINTER_COLOR_GREEN, GestureConfig.DEFAULT_POINTER_COLOR_GREEN),
            pointerColorBlue = prefs.getInt(GestureConfig.KEY_POINTER_COLOR_BLUE, GestureConfig.DEFAULT_POINTER_COLOR_BLUE),
            hapticFeedbackEnabled =
                prefs.getBoolean(
                    GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED,
                    GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED,
                ),
            actionByKey = actionByKey,
            pointerDwellMode =
                GestureConfig.sanitizePointerDwellMode(
                    prefs.getString(GestureConfig.KEY_POINTER_DWELL_MODE, GestureConfig.DEFAULT_POINTER_DWELL_MODE),
                ),
            pointerDwellMs = resolvedPointerDwellMs,
            pauseInLandscape =
                prefs.getBoolean(GestureConfig.KEY_PAUSE_IN_LANDSCAPE, GestureConfig.DEFAULT_PAUSE_IN_LANDSCAPE),
            blockedPackages = SceneGuard.parseBlockedPackages(prefs.getString(GestureConfig.KEY_BLOCKED_PACKAGES, "")),
            independentEdgeRegions =
                prefs.getBoolean(
                    GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS,
                    GestureConfig.DEFAULT_INDEPENDENT_EDGE_REGIONS,
                ),
            leftTriggerStartPercent = minOf(rawLeftStart, rawLeftEnd),
            leftTriggerEndPercent = maxOf(rawLeftStart, rawLeftEnd),
            rightTriggerStartPercent = minOf(rawRightStart, rawRightEnd),
            rightTriggerEndPercent = maxOf(rawRightStart, rawRightEnd),
            zoneActionsEnabled =
                prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, GestureConfig.DEFAULT_ZONE_ACTIONS_ENABLED),
            longPressTimeoutMs =
                prefs.getInt(
                    GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS,
                    GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS,
                ).coerceIn(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS),
            pauseOnKeyboard =
                prefs.getBoolean(GestureConfig.KEY_PAUSE_ON_KEYBOARD, GestureConfig.DEFAULT_PAUSE_ON_KEYBOARD),
            leftSwipeGesturesEnabled = resolvedLeftSwipe,
            rightSwipeGesturesEnabled = resolvedRightSwipe,
            leftDoubleTapEnabled = resolvedLeftDoubleTap,
            rightDoubleTapEnabled = resolvedRightDoubleTap,
            verboseLogging = resolvedVerboseLogging,
            liveRecentsSwipe =
                prefs.getBoolean(
                    GestureConfig.KEY_LIVE_RECENTS_SWIPE,
                    GestureConfig.DEFAULT_LIVE_RECENTS_SWIPE,
                ),
            bottomEdgeEnabled =
                prefs.getBoolean(
                    GestureConfig.KEY_BOTTOM_EDGE_ENABLED,
                    GestureConfig.DEFAULT_BOTTOM_EDGE_ENABLED,
                ),
            excludeFromRecents =
                prefs.getBoolean(
                    GestureConfig.KEY_EXCLUDE_FROM_RECENTS,
                    GestureConfig.DEFAULT_EXCLUDE_FROM_RECENTS,
                ),
            pieMenuConfig = PieMenuConfig.fromJsonString(prefs.getString(GestureConfig.KEY_PIE_MENU_JSON, null)),
            subGestureConfig = SubGestureConfig.fromJsonString(prefs.getString(GestureConfig.KEY_SUB_GESTURE_JSON, null)),
            shellCommands = ShellCommandPreset.fromJsonString(prefs.getString(GestureConfig.KEY_SHELL_COMMANDS_JSON, null)),
        )
    }

    private fun syncDeviceProtectedConfig(state: SettingsState) {
        runCatching {
            val normalPrefs = getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
            val devicePrefs =
                createDeviceProtectedStorageContext()
                    .getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
            val normalUpdatedAt = normalPrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L)
            val deviceUpdatedAt = devicePrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L)

            if (!devicePrefs.contains(GestureConfig.KEY_ENABLED) || normalUpdatedAt > deviceUpdatedAt) {
                val savedAt = normalUpdatedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
                val editor = devicePrefs.edit()
                putCurrentConfig(editor, state, savedAt)
                if (editor.commit()) {
                    DebugLog.info("device protected config synced on app start")
                } else {
                    DebugLog.info("device protected config sync returned false")
                }
            }
        }.onFailure {
            DebugLog.info("device protected config sync failed: ${it.message}")
        }
    }

    private fun scheduleSaveConfig(state: SettingsState) {
        pendingSaveState = state
        pendingSaveRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable =
            Runnable {
                val target = pendingSaveState ?: return@Runnable
                pendingSaveRunnable = null
                pendingSaveState = null
                saveConfig(target)
            }
        pendingSaveRunnable = runnable
        mainHandler.postDelayed(runnable, SAVE_DEBOUNCE_MS)
    }

    private fun flushSaveConfig(state: SettingsState) {
        pendingSaveRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingSaveRunnable = null
        pendingSaveState = null
        saveConfig(state)
    }

    private fun saveConfig(state: SettingsState) {
        latestState = state
        applyExcludeFromRecents(state.excludeFromRecents)

        val savedAt = System.currentTimeMillis()
        val editor = getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE).edit()
        putCurrentConfig(editor, state, savedAt)
        editor.apply()

        val deviceEditor =
            createDeviceProtectedStorageContext()
                .getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
                .edit()
        putCurrentConfig(deviceEditor, state, savedAt)
        deviceEditor.apply()
        SavedConfigBroadcaster.syncDeviceProtectedPrefsAsync(applicationContext)

        val configIntent = buildConfigIntent(state)
        EdgeAccessibilityService.activeInstance()?.applyConfig(configIntent)
        sendBroadcast(configIntent)
        hookStatusState = readHookStatus()
        statusRefreshRunnable?.let { mainHandler.removeCallbacks(it) }
        val refreshRunnable =
            Runnable {
                statusRefreshRunnable = null
                hookStatusState = readHookStatus()
            }
        statusRefreshRunnable = refreshRunnable
        mainHandler.postDelayed(refreshRunnable, 450L)
    }

    private fun buildConfigIntent(state: SettingsState): Intent {
        val intent =
            GestureConfig.putConfigExtras(
                Intent(GestureConfig.ACTION_CONFIG_CHANGED),
                state.enabled,
                state.edgeWidthDp,
                state.swipeDistanceDp,
                state.triggerRegionStartPercent,
                state.triggerRegionEndPercent,
                state.swipeAngleDegrees,
                state.doubleTapTimeoutMs,
                state.notificationShadeMode,
                state.notificationTopEdgeDp,
                state.notificationHotspotStartPercent,
                state.notificationHotspotEndPercent,
                state.pointerRadiusDp,
                state.pointerControlAlpha,
                state.pointerSensitivity,
                state.pointerArrowDp,
                state.pointerTouchAreaDp,
                state.pointerLineDp,
                state.pointerMarginDp,
                state.pointerCancelDistanceDp,
                state.pointerTimeoutMs,
                state.pointerSmoothing,
                state.pointerMaxSpeed,
                state.pointerCurve,
                GestureConfig.DEFAULT_POINTER_MAPPING_MODE,
                state.pointerControlStyle,
                state.trackerBallDp,
                state.trackerCursorDp,
                state.trackerCancelRadiusDp,
                state.trackerSensitivity,
                state.trackerMaxSpeed,
                state.trackerSmoothing,
                state.pointerColorRed,
                state.pointerColorGreen,
                state.pointerColorBlue,
                state.hapticFeedbackEnabled,
                state.actionByKey,
            )
        return GestureConfig.putExtendedConfigExtras(
            intent = intent,
            pointerDwellMode = state.pointerDwellMode,
            pointerDwellMs = state.pointerDwellMs,
            pauseInLandscape = state.pauseInLandscape,
            blockedPackages = state.blockedPackages,
            independentEdgeRegions = state.independentEdgeRegions,
            leftTriggerStartPercent = state.leftTriggerStartPercent,
            leftTriggerEndPercent = state.leftTriggerEndPercent,
            rightTriggerStartPercent = state.rightTriggerStartPercent,
            rightTriggerEndPercent = state.rightTriggerEndPercent,
            zoneActionsEnabled = state.zoneActionsEnabled,
            actionByKey = state.actionByKey,
            longPressTimeoutMs = state.longPressTimeoutMs,
            pauseOnKeyboard = state.pauseOnKeyboard,
            swipeGesturesEnabled = state.swipeGesturesEnabled,
            doubleTapEnabled = state.doubleTapEnabled,
            verboseLogging = state.verboseLogging,
            liveRecentsSwipe = state.liveRecentsSwipe,
            leftSwipeGesturesEnabled = state.leftSwipeGesturesEnabled,
            rightSwipeGesturesEnabled = state.rightSwipeGesturesEnabled,
            leftDoubleTapEnabled = state.leftDoubleTapEnabled,
            rightDoubleTapEnabled = state.rightDoubleTapEnabled,
            bottomEdgeEnabled = state.bottomEdgeEnabled,
            pieMenuJson = state.pieMenuConfig.toJsonString(),
            subGestureJson = state.subGestureConfig.toJsonString(),
            shellCommandNamesJson = ShellCommandPreset.toNameMapJson(state.shellCommands),
        )
    }

    private fun applyExcludeFromRecents(exclude: Boolean) {
        runCatching {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            activityManager.appTasks.forEach { task ->
                task.setExcludeFromRecents(exclude)
            }
        }
    }

    private fun performUiHaptic(confirm: Boolean) {
        if (latestState?.hapticFeedbackEnabled != true) return
        val constant =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (confirm) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
            } else {
                if (confirm) HapticFeedbackConstants.CONTEXT_CLICK else HapticFeedbackConstants.LONG_PRESS
            }
        window.decorView.performHapticFeedback(constant)
    }

    private fun exportConfig(
        uri: Uri,
        state: SettingsState,
    ) {
        val payload = state.toJsonString().toByteArray(Charsets.UTF_8)
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { output ->
                            output.write(payload)
                        } ?: error("openOutputStream returned null")
                    }
                }
            result.onSuccess {
                performUiHaptic(confirm = true)
                Toast.makeText(this@MainActivity, t("配置已导出", "Config exported"), Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                performUiHaptic(confirm = false)
                Toast.makeText(this@MainActivity, t("导出失败: ${e.message}", "Export failed: ${e.message}"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun importConfigAsync(
        uri: Uri,
        onImported: (SettingsState) -> Unit,
    ) {
        lifecycleScope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes =
                            contentResolver.openInputStream(uri)?.use { input ->
                                val buffer = ByteArray(MAX_IMPORT_BYTES + 1)
                                var total = 0
                                while (total < buffer.size) {
                                    val read = input.read(buffer, total, buffer.size - total)
                                    if (read <= 0) break
                                    total += read
                                }
                                require(total <= MAX_IMPORT_BYTES) { "Config file exceeds 512 KB limit" }
                                buffer.copyOf(total)
                            } ?: error("openInputStream returned null")
                        SettingsState.fromJsonString(bytes.toString(Charsets.UTF_8))
                    }
                }
            result.onSuccess {
                performUiHaptic(confirm = true)
                onImported(it)
            }.onFailure { e ->
                performUiHaptic(confirm = false)
                Toast.makeText(this@MainActivity, t("导入失败: ${e.message}", "Import failed: ${e.message}"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun putCurrentConfig(
        editor: SharedPreferences.Editor,
        state: SettingsState,
        savedAt: Long,
    ) {
        val triggerStart = state.triggerRegionStartPercent.coerceIn(0, 100)
        val triggerEnd = state.triggerRegionEndPercent.coerceIn(0, 100)
        val hotspotStart =
            state.notificationHotspotStartPercent.coerceIn(
                GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT,
                GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
            )
        val hotspotEnd =
            state.notificationHotspotEndPercent.coerceIn(
                GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT,
                GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT,
            )
        editor
            .putInt(GestureConfig.KEY_CONFIG_SCHEMA_VERSION, GestureConfig.CURRENT_CONFIG_SCHEMA_VERSION)
            .putLong(GestureConfig.KEY_CONFIG_UPDATED_AT, savedAt)
            .putBoolean(GestureConfig.KEY_ENABLED, state.enabled)
            .putInt(GestureConfig.KEY_EDGE_WIDTH_DP, state.edgeWidthDp)
            .putInt(GestureConfig.KEY_SWIPE_DISTANCE_DP, state.swipeDistanceDp)
            .putInt(GestureConfig.KEY_TRIGGER_REGION_START_PERCENT, minOf(triggerStart, triggerEnd))
            .putInt(GestureConfig.KEY_TRIGGER_REGION_END_PERCENT, maxOf(triggerStart, triggerEnd))
            .putInt(GestureConfig.KEY_SWIPE_ANGLE_DEGREES, state.swipeAngleDegrees)
            .putInt(GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS, state.doubleTapTimeoutMs)
            .putString(
                GestureConfig.KEY_NOTIFICATION_SHADE_MODE,
                GestureConfig.sanitizeNotificationShadeMode(state.notificationShadeMode),
            )
            .putInt(
                GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP,
                state.notificationTopEdgeDp.coerceIn(
                    GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP,
                    GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP,
                ),
            )
            .putInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT, minOf(hotspotStart, hotspotEnd))
            .putInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT, maxOf(hotspotStart, hotspotEnd))
            .putInt(GestureConfig.KEY_POINTER_RADIUS_DP, state.pointerRadiusDp)
            .putInt(GestureConfig.KEY_POINTER_CONTROL_ALPHA, state.pointerControlAlpha)
            .putInt(GestureConfig.KEY_POINTER_SENSITIVITY, state.pointerSensitivity)
            .putInt(GestureConfig.KEY_POINTER_ARROW_DP, state.pointerArrowDp)
            .putInt(
                GestureConfig.KEY_POINTER_TOUCH_AREA_DP,
                state.pointerTouchAreaDp.coerceIn(
                    GestureConfig.POINTER_TOUCH_AREA_MIN_DP,
                    GestureConfig.POINTER_TOUCH_AREA_MAX_DP,
                ),
            )
            .putInt(GestureConfig.KEY_POINTER_LINE_DP, state.pointerLineDp)
            .putInt(GestureConfig.KEY_POINTER_MARGIN_DP, state.pointerMarginDp)
            .putInt(GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP, state.pointerCancelDistanceDp)
            .putInt(GestureConfig.KEY_POINTER_TIMEOUT_MS, state.pointerTimeoutMs)
            .putInt(GestureConfig.KEY_POINTER_SMOOTHING, state.pointerSmoothing)
            .putInt(GestureConfig.KEY_POINTER_MAX_SPEED, state.pointerMaxSpeed)
            .putInt(GestureConfig.KEY_POINTER_CURVE, state.pointerCurve)
            .putString(GestureConfig.KEY_POINTER_MAPPING_MODE, GestureConfig.DEFAULT_POINTER_MAPPING_MODE)
            .putString(GestureConfig.KEY_POINTER_CONTROL_STYLE, state.pointerControlStyle)
            .putInt(GestureConfig.KEY_TRACKER_BALL_DP, state.trackerBallDp)
            .putInt(GestureConfig.KEY_TRACKER_CURSOR_DP, state.trackerCursorDp)
            .putInt(GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP, state.trackerCancelRadiusDp)
            .putInt(GestureConfig.KEY_TRACKER_SENSITIVITY, state.trackerSensitivity)
            .putInt(GestureConfig.KEY_TRACKER_MAX_SPEED, state.trackerMaxSpeed)
            .putInt(GestureConfig.KEY_TRACKER_SMOOTHING, state.trackerSmoothing)
            .putInt(GestureConfig.KEY_POINTER_COLOR_RED, state.pointerColorRed)
            .putInt(GestureConfig.KEY_POINTER_COLOR_GREEN, state.pointerColorGreen)
            .putInt(GestureConfig.KEY_POINTER_COLOR_BLUE, state.pointerColorBlue)
            .putBoolean(GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED, state.hapticFeedbackEnabled)
            .putString(GestureConfig.KEY_POINTER_DWELL_MODE, GestureConfig.sanitizePointerDwellMode(state.pointerDwellMode))
            .putInt(
                GestureConfig.KEY_POINTER_DWELL_MS,
                state.pointerDwellMs.coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS),
            )
            .putBoolean(GestureConfig.KEY_PAUSE_IN_LANDSCAPE, state.pauseInLandscape)
            .putBoolean(GestureConfig.KEY_PAUSE_ON_KEYBOARD, state.pauseOnKeyboard)
            .putBoolean(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, state.swipeGesturesEnabled)
            .putBoolean(GestureConfig.KEY_DOUBLE_TAP_ENABLED, state.doubleTapEnabled)
            .putBoolean(GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED, state.leftSwipeGesturesEnabled)
            .putBoolean(GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED, state.rightSwipeGesturesEnabled)
            .putBoolean(GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED, state.leftDoubleTapEnabled)
            .putBoolean(GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED, state.rightDoubleTapEnabled)
            .putBoolean(GestureConfig.KEY_VERBOSE_LOGGING, state.verboseLogging)
            .putBoolean(GestureConfig.KEY_LIVE_RECENTS_SWIPE, state.liveRecentsSwipe)
            .putBoolean(GestureConfig.KEY_BOTTOM_EDGE_ENABLED, state.bottomEdgeEnabled)
            .putBoolean(GestureConfig.KEY_EXCLUDE_FROM_RECENTS, state.excludeFromRecents)
            .putString(GestureConfig.KEY_PIE_MENU_JSON, state.pieMenuConfig.toJsonString())
            .putString(GestureConfig.KEY_SUB_GESTURE_JSON, state.subGestureConfig.toJsonString())
            .putString(GestureConfig.KEY_SHELL_COMMANDS_JSON, ShellCommandPreset.toJsonString(state.shellCommands))
            .putString(GestureConfig.KEY_BLOCKED_PACKAGES, SceneGuard.serializeBlockedPackages(state.blockedPackages))
            .putBoolean(GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS, state.independentEdgeRegions)
            .putInt(
                GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT,
                minOf(state.leftTriggerStartPercent.coerceIn(0, 100), state.leftTriggerEndPercent.coerceIn(0, 100)),
            )
            .putInt(
                GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT,
                maxOf(state.leftTriggerStartPercent.coerceIn(0, 100), state.leftTriggerEndPercent.coerceIn(0, 100)),
            )
            .putInt(
                GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT,
                minOf(state.rightTriggerStartPercent.coerceIn(0, 100), state.rightTriggerEndPercent.coerceIn(0, 100)),
            )
            .putInt(
                GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT,
                maxOf(state.rightTriggerStartPercent.coerceIn(0, 100), state.rightTriggerEndPercent.coerceIn(0, 100)),
            )
            .putBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, state.zoneActionsEnabled)
            .putInt(
                GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS,
                state.longPressTimeoutMs.coerceIn(
                    GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS,
                    GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS,
                ),
            )

        state.actionByKey.forEach { (key, value) ->
            editor.putString(key, GestureConfig.sanitizeActionKey(key, value))
        }
    }

    private fun readHookStatus(): HookStatus {
        val moduleLoadedInApp = HookHealth.isModuleLoaded()
        val normalPrefs = getSharedPreferences(GestureConfig.STATUS_PREFS_NAME, MODE_PRIVATE)
        val devicePrefs =
            createDeviceProtectedStorageContext()
                .getSharedPreferences(GestureConfig.STATUS_PREFS_NAME, MODE_PRIVATE)
        val prefs =
            if (devicePrefs.contains(GestureConfig.KEY_STATUS_LOADED_AT) ||
                devicePrefs.contains(GestureConfig.KEY_STATUS_STARTED_AT)
            ) {
                devicePrefs
            } else {
                normalPrefs
            }
        val currentBootCount = DebugLog.currentBootCount(this)
        val cached = SavedConfigProvider.readCachedStatus()
        val useCached =
            cached.hasData &&
                (
                    (cached.bootCount >= 0 && currentBootCount >= 0 && cached.bootCount == currentBootCount) ||
                        ((cached.bootCount < 0 || currentBootCount < 0) && (cached.loadedAt > 0L || cached.startedAt > 0L))
                )
        val prefsLoadedAt = prefs.getLong(GestureConfig.KEY_STATUS_LOADED_AT, 0L)
        val loadedAt = if (useCached) maxOf(cached.loadedAt, prefsLoadedAt) else prefsLoadedAt
        val startedAt = if (useCached) cached.startedAt else prefs.getLong(GestureConfig.KEY_STATUS_STARTED_AT, 0L)
        val savedBootCount =
            if (useCached && cached.bootCount >= 0) {
                cached.bootCount
            } else {
                prefs.getInt(GestureConfig.KEY_STATUS_BOOT_COUNT, -1)
            }
        val message =
            if (useCached && cached.message.isNotBlank()) {
                cached.message
            } else {
                prefs.getString(GestureConfig.KEY_STATUS_LAST_MESSAGE, "") ?: ""
            }
        val accessibilityActive = EdgeAccessibilityService.activeInstance() != null
        val gesturesEnabled =
            latestState?.enabled
                ?: getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
                    .getBoolean(GestureConfig.KEY_ENABLED, GestureConfig.DEFAULT_ENABLED)
        val now = SystemClock.elapsedRealtime()

        fun isFreshBootStatus(value: Long): Boolean {
            return DebugLog.isStatusFresh(
                timestamp = value,
                nowElapsedMs = now,
                savedBootCount = savedBootCount,
                currentBootCount = currentBootCount,
            )
        }

        val inputFilterStarted = gesturesEnabled && isFreshBootStatus(startedAt)
        val systemServerLoaded = isFreshBootStatus(loadedAt)
        val lsposedLoaded = inputFilterStarted || systemServerLoaded || moduleLoadedInApp

        return when {
            inputFilterStarted ->
                HookStatus(
                    text = t("LSPosed 输入过滤器已启动 / $message", "LSPosed input filter started / $message"),
                    active = true,
                    enhancedActive = true,
                    accessibilityActive = accessibilityActive,
                    lsposedLoaded = true,
                )
            accessibilityActive ->
                HookStatus(
                    text = t("无障碍模式运行中", "Accessibility mode active"),
                    active = true,
                    enhancedActive = false,
                    accessibilityActive = true,
                    lsposedLoaded = lsposedLoaded,
                )
            systemServerLoaded ->
                HookStatus(
                    text =
                        if (!gesturesEnabled) {
                            t("LSPosed 已就绪，打开上方总开关即可启用", "LSPosed ready; turn on the switch above")
                        } else {
                            t("system_server 已加载，等待输入过滤器", "system_server loaded, waiting for input filter")
                        },
                    active = false,
                    enhancedActive = false,
                    accessibilityActive = false,
                    lsposedLoaded = true,
                )
            moduleLoadedInApp ->
                HookStatus(
                    text =
                        t(
                            "LSPosed 已加载，请在管理器勾选「系统框架」并重启",
                            "LSPosed loaded; enable System Framework scope and reboot",
                        ),
                    active = false,
                    enhancedActive = false,
                    accessibilityActive = false,
                    lsposedLoaded = true,
                )
            else ->
                HookStatus(
                    text =
                        t(
                            "请启用 LSPosed 模块（推荐）或开启无障碍服务",
                            "Enable LSPosed module (recommended) or Accessibility service",
                        ),
                    active = false,
                    enhancedActive = false,
                    accessibilityActive = false,
                    lsposedLoaded = false,
                )
        }
    }
}
