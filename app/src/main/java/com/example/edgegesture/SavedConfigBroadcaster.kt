package com.example.edgegesture

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.util.concurrent.Executors

object SavedConfigBroadcaster {
    private val mirrorExecutor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "EdgeGesturePrefsMirror").apply { isDaemon = true }
        }

    fun broadcast(
        context: Context,
        reason: String,
    ) {
        runCatching {
            val intent = buildIntent(context)
            context.sendBroadcast(intent)
            DebugLog.info("saved config broadcast by $reason")
        }.onFailure {
            DebugLog.info("saved config broadcast failed by $reason: ${it.message}")
        }
    }

    fun buildIntent(context: Context): Intent {
        val prefs = chooseConfigPrefs(context)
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

        val intent =
            GestureConfig.putConfigExtras(
                Intent(GestureConfig.ACTION_CONFIG_CHANGED),
                prefs.getBoolean(GestureConfig.KEY_ENABLED, GestureConfig.DEFAULT_ENABLED),
                prefs.getInt(GestureConfig.KEY_EDGE_WIDTH_DP, GestureConfig.DEFAULT_EDGE_WIDTH_DP),
                prefs.getInt(GestureConfig.KEY_SWIPE_DISTANCE_DP, GestureConfig.DEFAULT_SWIPE_DISTANCE_DP),
                prefs.getInt(
                    GestureConfig.KEY_TRIGGER_REGION_START_PERCENT,
                    GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
                ),
                prefs.getInt(
                    GestureConfig.KEY_TRIGGER_REGION_END_PERCENT,
                    GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
                ),
                prefs.getInt(GestureConfig.KEY_SWIPE_ANGLE_DEGREES, GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES),
                prefs.getInt(GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS, GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS),
                GestureConfig.sanitizeNotificationShadeMode(
                    prefs.getString(
                        GestureConfig.KEY_NOTIFICATION_SHADE_MODE,
                        GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE,
                    ),
                ),
                prefs.getInt(
                    GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP,
                    GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP,
                ).coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP),
                prefs.getInt(
                    GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT,
                    GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
                ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT),
                prefs.getInt(
                    GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT,
                    GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
                ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT),
                prefs.getInt(GestureConfig.KEY_POINTER_RADIUS_DP, GestureConfig.DEFAULT_POINTER_RADIUS_DP),
                prefs.getInt(GestureConfig.KEY_POINTER_CONTROL_ALPHA, GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA),
                prefs.getInt(GestureConfig.KEY_POINTER_SENSITIVITY, GestureConfig.DEFAULT_POINTER_SENSITIVITY),
                prefs.getInt(GestureConfig.KEY_POINTER_ARROW_DP, GestureConfig.DEFAULT_POINTER_ARROW_DP),
                prefs.getInt(
                    GestureConfig.KEY_POINTER_TOUCH_AREA_DP,
                    GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP,
                ).coerceIn(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, GestureConfig.POINTER_TOUCH_AREA_MAX_DP),
                prefs.getInt(GestureConfig.KEY_POINTER_LINE_DP, GestureConfig.DEFAULT_POINTER_LINE_DP),
                prefs.getInt(GestureConfig.KEY_POINTER_MARGIN_DP, GestureConfig.DEFAULT_POINTER_MARGIN_DP),
                prefs.getInt(GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP, GestureConfig.DEFAULT_POINTER_CANCEL_DISTANCE_DP),
                prefs.getInt(GestureConfig.KEY_POINTER_TIMEOUT_MS, GestureConfig.DEFAULT_POINTER_TIMEOUT_MS),
                prefs.getInt(GestureConfig.KEY_POINTER_SMOOTHING, GestureConfig.DEFAULT_POINTER_SMOOTHING),
                prefs.getInt(GestureConfig.KEY_POINTER_MAX_SPEED, GestureConfig.DEFAULT_POINTER_MAX_SPEED),
                prefs.getInt(GestureConfig.KEY_POINTER_CURVE, GestureConfig.DEFAULT_POINTER_CURVE),
                GestureConfig.DEFAULT_POINTER_MAPPING_MODE,
                prefs.getString(
                    GestureConfig.KEY_POINTER_CONTROL_STYLE,
                    GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
                ) ?: GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
                prefs.getInt(GestureConfig.KEY_TRACKER_BALL_DP, GestureConfig.DEFAULT_TRACKER_BALL_DP),
                prefs.getInt(GestureConfig.KEY_TRACKER_CURSOR_DP, GestureConfig.DEFAULT_TRACKER_CURSOR_DP),
                prefs.getInt(GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP, GestureConfig.DEFAULT_TRACKER_CANCEL_RADIUS_DP),
                prefs.getInt(GestureConfig.KEY_TRACKER_SENSITIVITY, GestureConfig.DEFAULT_TRACKER_SENSITIVITY),
                prefs.getInt(GestureConfig.KEY_TRACKER_MAX_SPEED, GestureConfig.DEFAULT_TRACKER_MAX_SPEED),
                prefs.getInt(GestureConfig.KEY_TRACKER_SMOOTHING, GestureConfig.DEFAULT_TRACKER_SMOOTHING),
                prefs.getInt(GestureConfig.KEY_POINTER_COLOR_RED, GestureConfig.DEFAULT_POINTER_COLOR_RED),
                prefs.getInt(GestureConfig.KEY_POINTER_COLOR_GREEN, GestureConfig.DEFAULT_POINTER_COLOR_GREEN),
                prefs.getInt(GestureConfig.KEY_POINTER_COLOR_BLUE, GestureConfig.DEFAULT_POINTER_COLOR_BLUE),
                prefs.getBoolean(GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED, GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED),
                actionByKey,
            )

        val leftSwipe = GestureConfig.resolveEdgeSwipeEnabled(prefs, "left")
        val rightSwipe = GestureConfig.resolveEdgeSwipeEnabled(prefs, "right")
        val leftDoubleTap = GestureConfig.resolveEdgeDoubleTapEnabled(prefs, "left")
        val rightDoubleTap = GestureConfig.resolveEdgeDoubleTapEnabled(prefs, "right")

        return GestureConfig.putExtendedConfigExtras(
            intent = intent,
            pointerDwellMode =
                prefs.getString(GestureConfig.KEY_POINTER_DWELL_MODE, GestureConfig.DEFAULT_POINTER_DWELL_MODE)
                    ?: GestureConfig.DEFAULT_POINTER_DWELL_MODE,
            pointerDwellMs = GestureConfig.resolvePointerDwellMs(prefs),
            pauseInLandscape =
                prefs.getBoolean(GestureConfig.KEY_PAUSE_IN_LANDSCAPE, GestureConfig.DEFAULT_PAUSE_IN_LANDSCAPE),
            blockedPackages = SceneGuard.parseBlockedPackages(prefs.getString(GestureConfig.KEY_BLOCKED_PACKAGES, "")),
            independentEdgeRegions =
                prefs.getBoolean(
                    GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS,
                    GestureConfig.DEFAULT_INDEPENDENT_EDGE_REGIONS,
                ),
            leftTriggerStartPercent =
                prefs.getInt(
                    GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT,
                    GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
                ),
            leftTriggerEndPercent =
                prefs.getInt(
                    GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT,
                    GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
                ),
            rightTriggerStartPercent =
                prefs.getInt(
                    GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT,
                    GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
                ),
            rightTriggerEndPercent =
                prefs.getInt(
                    GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT,
                    GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
                ),
            zoneActionsEnabled =
                prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, GestureConfig.DEFAULT_ZONE_ACTIONS_ENABLED),
            actionByKey = actionByKey,
            longPressTimeoutMs =
                prefs.getInt(
                    GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS,
                    GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS,
                ).coerceIn(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS),
            pauseOnKeyboard =
                prefs.getBoolean(GestureConfig.KEY_PAUSE_ON_KEYBOARD, GestureConfig.DEFAULT_PAUSE_ON_KEYBOARD),
            swipeGesturesEnabled = leftSwipe || rightSwipe,
            doubleTapEnabled = leftDoubleTap || rightDoubleTap,
            configUpdatedAt = prefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L),
            verboseLogging = prefs.getBoolean(GestureConfig.KEY_VERBOSE_LOGGING, GestureConfig.DEFAULT_VERBOSE_LOGGING),
            liveRecentsSwipe = prefs.getBoolean(GestureConfig.KEY_LIVE_RECENTS_SWIPE, GestureConfig.DEFAULT_LIVE_RECENTS_SWIPE),
            leftSwipeGesturesEnabled = leftSwipe,
            rightSwipeGesturesEnabled = rightSwipe,
            leftDoubleTapEnabled = leftDoubleTap,
            rightDoubleTapEnabled = rightDoubleTap,
            bottomEdgeEnabled =
                prefs.getBoolean(
                    GestureConfig.KEY_BOTTOM_EDGE_ENABLED,
                    GestureConfig.DEFAULT_BOTTOM_EDGE_ENABLED,
                ),
            pieMenuJson =
                PieMenuConfig.fromJsonString(prefs.getString(GestureConfig.KEY_PIE_MENU_JSON, null)).toJsonString(),
            subGestureJson =
                SubGestureConfig.fromJsonString(prefs.getString(GestureConfig.KEY_SUB_GESTURE_JSON, null)).toJsonString(),
            shellCommandNamesJson =
                ShellCommandPreset.toNameMapJson(
                    ShellCommandPreset.fromJsonString(prefs.getString(GestureConfig.KEY_SHELL_COMMANDS_JSON, null)),
                ),
        )
    }

    internal fun copyConfigToEditor(
        source: SharedPreferences,
        editor: SharedPreferences.Editor,
        fallbackUpdatedAt: Long = 0L,
    ): Long {
        val updatedAt = source.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L).takeIf { it > 0L } ?: fallbackUpdatedAt
        val rawTriggerStart =
            source.getInt(
                GestureConfig.KEY_TRIGGER_REGION_START_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
            ).coerceIn(0, 100)
        val rawTriggerEnd =
            source.getInt(
                GestureConfig.KEY_TRIGGER_REGION_END_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
            ).coerceIn(0, 100)
        val rawHotspotStart =
            source.getInt(
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT,
                GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        val rawHotspotEnd =
            source.getInt(
                GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT,
                GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
            ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        val rawLeftStart =
            source.getInt(
                GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
            ).coerceIn(0, 100)
        val rawLeftEnd =
            source.getInt(
                GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
            ).coerceIn(0, 100)
        val rawRightStart =
            source.getInt(
                GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
            ).coerceIn(0, 100)
        val rawRightEnd =
            source.getInt(
                GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT,
                GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
            ).coerceIn(0, 100)

        val leftSwipe = GestureConfig.resolveEdgeSwipeEnabled(source, "left")
        val rightSwipe = GestureConfig.resolveEdgeSwipeEnabled(source, "right")
        val leftDoubleTap = GestureConfig.resolveEdgeDoubleTapEnabled(source, "left")
        val rightDoubleTap = GestureConfig.resolveEdgeDoubleTapEnabled(source, "right")

        editor
            .putLong(GestureConfig.KEY_CONFIG_UPDATED_AT, updatedAt)
            .putBoolean(
                GestureConfig.KEY_ENABLED,
                source.getBoolean(GestureConfig.KEY_ENABLED, GestureConfig.DEFAULT_ENABLED),
            )
            .putInt(
                GestureConfig.KEY_EDGE_WIDTH_DP,
                source.getInt(GestureConfig.KEY_EDGE_WIDTH_DP, GestureConfig.DEFAULT_EDGE_WIDTH_DP),
            )
            .putInt(
                GestureConfig.KEY_SWIPE_DISTANCE_DP,
                source.getInt(GestureConfig.KEY_SWIPE_DISTANCE_DP, GestureConfig.DEFAULT_SWIPE_DISTANCE_DP),
            )
            .putInt(GestureConfig.KEY_TRIGGER_REGION_START_PERCENT, minOf(rawTriggerStart, rawTriggerEnd))
            .putInt(GestureConfig.KEY_TRIGGER_REGION_END_PERCENT, maxOf(rawTriggerStart, rawTriggerEnd))
            .putInt(
                GestureConfig.KEY_SWIPE_ANGLE_DEGREES,
                source.getInt(GestureConfig.KEY_SWIPE_ANGLE_DEGREES, GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES),
            )
            .putInt(
                GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS,
                source.getInt(GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS, GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS),
            )
            .putInt(
                GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS,
                source.getInt(GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS, GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS)
                    .coerceIn(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS),
            )
            .putString(
                GestureConfig.KEY_NOTIFICATION_SHADE_MODE,
                GestureConfig.sanitizeNotificationShadeMode(
                    source.getString(
                        GestureConfig.KEY_NOTIFICATION_SHADE_MODE,
                        GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE,
                    ),
                ),
            )
            .putInt(
                GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP,
                source.getInt(
                    GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP,
                    GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP,
                ).coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP),
            )
            .putInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT, minOf(rawHotspotStart, rawHotspotEnd))
            .putInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT, maxOf(rawHotspotStart, rawHotspotEnd))
            .putInt(
                GestureConfig.KEY_POINTER_RADIUS_DP,
                source.getInt(GestureConfig.KEY_POINTER_RADIUS_DP, GestureConfig.DEFAULT_POINTER_RADIUS_DP),
            )
            .putInt(
                GestureConfig.KEY_POINTER_CONTROL_ALPHA,
                source.getInt(GestureConfig.KEY_POINTER_CONTROL_ALPHA, GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA),
            )
            .putInt(
                GestureConfig.KEY_POINTER_SENSITIVITY,
                source.getInt(GestureConfig.KEY_POINTER_SENSITIVITY, GestureConfig.DEFAULT_POINTER_SENSITIVITY),
            )
            .putInt(
                GestureConfig.KEY_POINTER_ARROW_DP,
                source.getInt(GestureConfig.KEY_POINTER_ARROW_DP, GestureConfig.DEFAULT_POINTER_ARROW_DP),
            )
            .putInt(
                GestureConfig.KEY_POINTER_TOUCH_AREA_DP,
                source.getInt(
                    GestureConfig.KEY_POINTER_TOUCH_AREA_DP,
                    GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP,
                ).coerceIn(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, GestureConfig.POINTER_TOUCH_AREA_MAX_DP),
            )
            .putInt(
                GestureConfig.KEY_POINTER_LINE_DP,
                source.getInt(GestureConfig.KEY_POINTER_LINE_DP, GestureConfig.DEFAULT_POINTER_LINE_DP),
            )
            .putInt(
                GestureConfig.KEY_POINTER_MARGIN_DP,
                source.getInt(GestureConfig.KEY_POINTER_MARGIN_DP, GestureConfig.DEFAULT_POINTER_MARGIN_DP),
            )
            .putInt(
                GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP,
                source.getInt(
                    GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP,
                    GestureConfig.DEFAULT_POINTER_CANCEL_DISTANCE_DP,
                ),
            )
            .putInt(
                GestureConfig.KEY_POINTER_TIMEOUT_MS,
                source.getInt(GestureConfig.KEY_POINTER_TIMEOUT_MS, GestureConfig.DEFAULT_POINTER_TIMEOUT_MS),
            )
            .putInt(
                GestureConfig.KEY_POINTER_SMOOTHING,
                source.getInt(GestureConfig.KEY_POINTER_SMOOTHING, GestureConfig.DEFAULT_POINTER_SMOOTHING),
            )
            .putInt(
                GestureConfig.KEY_POINTER_MAX_SPEED,
                source.getInt(GestureConfig.KEY_POINTER_MAX_SPEED, GestureConfig.DEFAULT_POINTER_MAX_SPEED),
            )
            .putInt(
                GestureConfig.KEY_POINTER_CURVE,
                source.getInt(GestureConfig.KEY_POINTER_CURVE, GestureConfig.DEFAULT_POINTER_CURVE),
            )
            .putString(GestureConfig.KEY_POINTER_MAPPING_MODE, GestureConfig.DEFAULT_POINTER_MAPPING_MODE)
            .putString(
                GestureConfig.KEY_POINTER_CONTROL_STYLE,
                source.getString(
                    GestureConfig.KEY_POINTER_CONTROL_STYLE,
                    GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
                ) ?: GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
            )
            .putInt(
                GestureConfig.KEY_TRACKER_BALL_DP,
                source.getInt(GestureConfig.KEY_TRACKER_BALL_DP, GestureConfig.DEFAULT_TRACKER_BALL_DP),
            )
            .putInt(
                GestureConfig.KEY_TRACKER_CURSOR_DP,
                source.getInt(GestureConfig.KEY_TRACKER_CURSOR_DP, GestureConfig.DEFAULT_TRACKER_CURSOR_DP),
            )
            .putInt(
                GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP,
                source.getInt(
                    GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP,
                    GestureConfig.DEFAULT_TRACKER_CANCEL_RADIUS_DP,
                ),
            )
            .putInt(
                GestureConfig.KEY_TRACKER_SENSITIVITY,
                source.getInt(GestureConfig.KEY_TRACKER_SENSITIVITY, GestureConfig.DEFAULT_TRACKER_SENSITIVITY),
            )
            .putInt(
                GestureConfig.KEY_TRACKER_MAX_SPEED,
                source.getInt(GestureConfig.KEY_TRACKER_MAX_SPEED, GestureConfig.DEFAULT_TRACKER_MAX_SPEED),
            )
            .putInt(
                GestureConfig.KEY_TRACKER_SMOOTHING,
                source.getInt(GestureConfig.KEY_TRACKER_SMOOTHING, GestureConfig.DEFAULT_TRACKER_SMOOTHING),
            )
            .putInt(
                GestureConfig.KEY_POINTER_COLOR_RED,
                source.getInt(GestureConfig.KEY_POINTER_COLOR_RED, GestureConfig.DEFAULT_POINTER_COLOR_RED),
            )
            .putInt(
                GestureConfig.KEY_POINTER_COLOR_GREEN,
                source.getInt(GestureConfig.KEY_POINTER_COLOR_GREEN, GestureConfig.DEFAULT_POINTER_COLOR_GREEN),
            )
            .putInt(
                GestureConfig.KEY_POINTER_COLOR_BLUE,
                source.getInt(GestureConfig.KEY_POINTER_COLOR_BLUE, GestureConfig.DEFAULT_POINTER_COLOR_BLUE),
            )
            .putBoolean(
                GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED,
                source.getBoolean(
                    GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED,
                    GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED,
                ),
            )
            .putString(
                GestureConfig.KEY_POINTER_DWELL_MODE,
                GestureConfig.sanitizePointerDwellMode(
                    source.getString(GestureConfig.KEY_POINTER_DWELL_MODE, GestureConfig.DEFAULT_POINTER_DWELL_MODE),
                ),
            )
            .putInt(
                GestureConfig.KEY_POINTER_DWELL_MS,
                GestureConfig.resolvePointerDwellMs(source),
            )
            .putBoolean(
                GestureConfig.KEY_PAUSE_IN_LANDSCAPE,
                source.getBoolean(GestureConfig.KEY_PAUSE_IN_LANDSCAPE, GestureConfig.DEFAULT_PAUSE_IN_LANDSCAPE),
            )
            .putBoolean(
                GestureConfig.KEY_PAUSE_ON_KEYBOARD,
                source.getBoolean(GestureConfig.KEY_PAUSE_ON_KEYBOARD, GestureConfig.DEFAULT_PAUSE_ON_KEYBOARD),
            )
            .putBoolean(
                GestureConfig.KEY_SWIPE_GESTURES_ENABLED,
                leftSwipe || rightSwipe,
            )
            .putBoolean(
                GestureConfig.KEY_DOUBLE_TAP_ENABLED,
                leftDoubleTap || rightDoubleTap,
            )
            .putBoolean(GestureConfig.KEY_LEFT_SWIPE_GESTURES_ENABLED, leftSwipe)
            .putBoolean(GestureConfig.KEY_RIGHT_SWIPE_GESTURES_ENABLED, rightSwipe)
            .putBoolean(GestureConfig.KEY_LEFT_DOUBLE_TAP_ENABLED, leftDoubleTap)
            .putBoolean(GestureConfig.KEY_RIGHT_DOUBLE_TAP_ENABLED, rightDoubleTap)
            .putBoolean(
                GestureConfig.KEY_VERBOSE_LOGGING,
                source.getBoolean(GestureConfig.KEY_VERBOSE_LOGGING, GestureConfig.DEFAULT_VERBOSE_LOGGING),
            )
            .putBoolean(
                GestureConfig.KEY_LIVE_RECENTS_SWIPE,
                source.getBoolean(GestureConfig.KEY_LIVE_RECENTS_SWIPE, GestureConfig.DEFAULT_LIVE_RECENTS_SWIPE),
            )
            .putBoolean(
                GestureConfig.KEY_BOTTOM_EDGE_ENABLED,
                source.getBoolean(GestureConfig.KEY_BOTTOM_EDGE_ENABLED, GestureConfig.DEFAULT_BOTTOM_EDGE_ENABLED),
            )
            .putBoolean(
                GestureConfig.KEY_EXCLUDE_FROM_RECENTS,
                source.getBoolean(GestureConfig.KEY_EXCLUDE_FROM_RECENTS, GestureConfig.DEFAULT_EXCLUDE_FROM_RECENTS),
            )
            .putString(
                GestureConfig.KEY_PIE_MENU_JSON,
                PieMenuConfig.fromJsonString(source.getString(GestureConfig.KEY_PIE_MENU_JSON, null)).toJsonString(),
            )
            .putString(
                GestureConfig.KEY_SUB_GESTURE_JSON,
                SubGestureConfig.fromJsonString(source.getString(GestureConfig.KEY_SUB_GESTURE_JSON, null)).toJsonString(),
            )
            .putString(
                GestureConfig.KEY_SHELL_COMMANDS_JSON,
                ShellCommandPreset.toJsonString(
                    ShellCommandPreset.fromJsonString(source.getString(GestureConfig.KEY_SHELL_COMMANDS_JSON, null)),
                ),
            )
            .putString(
                GestureConfig.KEY_BLOCKED_PACKAGES,
                SceneGuard.serializeBlockedPackages(
                    SceneGuard.parseBlockedPackages(source.getString(GestureConfig.KEY_BLOCKED_PACKAGES, "")),
                ),
            )
            .putBoolean(
                GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS,
                source.getBoolean(
                    GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS,
                    GestureConfig.DEFAULT_INDEPENDENT_EDGE_REGIONS,
                ),
            )
            .putInt(GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT, minOf(rawLeftStart, rawLeftEnd))
            .putInt(GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT, maxOf(rawLeftStart, rawLeftEnd))
            .putInt(GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT, minOf(rawRightStart, rawRightEnd))
            .putInt(GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT, maxOf(rawRightStart, rawRightEnd))
            .putBoolean(
                GestureConfig.KEY_ZONE_ACTIONS_ENABLED,
                source.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, GestureConfig.DEFAULT_ZONE_ACTIONS_ENABLED),
            )

        if (source.contains(GestureConfig.KEY_CONFIG_SCHEMA_VERSION)) {
            editor.putInt(
                GestureConfig.KEY_CONFIG_SCHEMA_VERSION,
                source.getInt(GestureConfig.KEY_CONFIG_SCHEMA_VERSION, 0),
            )
        }

        GestureConfig.edges.forEach { edge ->
            GestureConfig.gestures.forEach { gesture ->
                val key = GestureConfig.actionKey(edge, gesture)
                val savedAction =
                    source.getString(key, GestureConfig.defaultAction(edge, gesture))
                        ?: GestureConfig.defaultAction(edge, gesture)
                val baseAction = GestureConfig.sanitizeAction(gesture, savedAction)
                editor.putString(key, baseAction)
                GestureConfig.zones.forEach { zone ->
                    val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                    val savedZone = if (source.contains(zoneKey)) source.getString(zoneKey, null) else null
                    editor.putString(zoneKey, GestureConfig.sanitizeAction(gesture, savedZone ?: baseAction))
                }
            }
        }
        GestureConfig.bottomZones.forEach { zone ->
            GestureConfig.bottomGestures.forEach { gesture ->
                val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                val defaultAction = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                val savedZone = if (source.contains(zoneKey)) source.getString(zoneKey, null) else null
                editor.putString(zoneKey, GestureConfig.sanitizeAction(gesture, savedZone ?: defaultAction))
            }
        }
        return updatedAt
    }

    fun syncDeviceProtectedPrefsAsync(context: Context) {
        val appContext = context.applicationContext ?: context
        mirrorExecutor.execute {
            runCatching {
                val devicePrefs =
                    appContext.createDeviceProtectedStorageContext()
                        .getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                val normalPrefs =
                    runCatching {
                        appContext.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                    }.getOrNull()
                if (normalPrefs != null && normalPrefs.contains(GestureConfig.KEY_ENABLED)) {
                    val normalUpdatedAt = normalPrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L)
                    val deviceUpdatedAt = devicePrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L)
                    if (!devicePrefs.contains(GestureConfig.KEY_ENABLED) || normalUpdatedAt >= deviceUpdatedAt) {
                        val editor = devicePrefs.edit()
                        copyConfigToEditor(normalPrefs, editor, fallbackUpdatedAt = System.currentTimeMillis())
                        editor.commit()
                    }
                }
            }
        }
    }

    internal fun chooseConfigPrefs(context: Context): SharedPreferences {
        val deviceContext = context.createDeviceProtectedStorageContext()
        val devicePrefs = deviceContext.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val normalPrefs: SharedPreferences? =
            runCatching {
                context.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
            }.getOrNull()

        val deviceHasConfig = devicePrefs.contains(GestureConfig.KEY_ENABLED)
        val normalHasConfig = normalPrefs?.contains(GestureConfig.KEY_ENABLED) == true

        if (!deviceHasConfig && normalHasConfig) return normalPrefs
        if (deviceHasConfig && !normalHasConfig) return devicePrefs
        if (normalPrefs == null) return devicePrefs

        val deviceUpdatedAt = devicePrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L)
        val normalUpdatedAt = normalPrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L)
        return if (normalUpdatedAt >= deviceUpdatedAt) normalPrefs else devicePrefs
    }
}
