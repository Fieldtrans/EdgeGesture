package com.example.edgegesture

import android.content.Intent
import android.content.SharedPreferences

object RuntimeGestureConfig {
    @Volatile var enabled: Boolean = GestureConfig.DEFAULT_ENABLED

    @Volatile var edgeWidthDp: Int = GestureConfig.DEFAULT_EDGE_WIDTH_DP

    @Volatile var swipeDistanceDp: Int = GestureConfig.DEFAULT_SWIPE_DISTANCE_DP

    @Volatile var triggerRegionStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT

    @Volatile var triggerRegionEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT

    @Volatile var swipeAngleDegrees: Int = GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES

    @Volatile var doubleTapTimeoutMs: Int = GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS

    @Volatile var longPressTimeoutMs: Int = GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS

    @Volatile var notificationShadeMode: String = GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE

    @Volatile var notificationTopEdgeDp: Int = GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP

    @Volatile var notificationHotspotStartPercent: Int = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT

    @Volatile var notificationHotspotEndPercent: Int = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT

    @Volatile var pointerRadiusDp: Int = GestureConfig.DEFAULT_POINTER_RADIUS_DP

    @Volatile var pointerControlAlpha: Int = GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA

    @Volatile var pointerSensitivity: Int = GestureConfig.DEFAULT_POINTER_SENSITIVITY

    @Volatile var pointerArrowDp: Int = GestureConfig.DEFAULT_POINTER_ARROW_DP

    @Volatile var pointerTouchAreaDp: Int = GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP

    @Volatile var pointerLineDp: Int = GestureConfig.DEFAULT_POINTER_LINE_DP

    @Volatile var pointerMarginDp: Int = GestureConfig.DEFAULT_POINTER_MARGIN_DP

    @Volatile var pointerCancelDistanceDp: Int = GestureConfig.DEFAULT_POINTER_CANCEL_DISTANCE_DP

    @Volatile var pointerTimeoutMs: Int = GestureConfig.DEFAULT_POINTER_TIMEOUT_MS

    @Volatile var pointerSmoothing: Int = GestureConfig.DEFAULT_POINTER_SMOOTHING

    @Volatile var pointerMaxSpeed: Int = GestureConfig.DEFAULT_POINTER_MAX_SPEED

    @Volatile var pointerCurve: Int = GestureConfig.DEFAULT_POINTER_CURVE

    @Volatile var pointerMappingMode: String = GestureConfig.DEFAULT_POINTER_MAPPING_MODE

    @Volatile var pointerControlStyle: String = GestureConfig.DEFAULT_POINTER_CONTROL_STYLE

    @Volatile var trackerBallDp: Int = GestureConfig.DEFAULT_TRACKER_BALL_DP

    @Volatile var trackerCursorDp: Int = GestureConfig.DEFAULT_TRACKER_CURSOR_DP

    @Volatile var trackerCancelRadiusDp: Int = GestureConfig.DEFAULT_TRACKER_CANCEL_RADIUS_DP

    @Volatile var trackerSensitivity: Int = GestureConfig.DEFAULT_TRACKER_SENSITIVITY

    @Volatile var trackerMaxSpeed: Int = GestureConfig.DEFAULT_TRACKER_MAX_SPEED

    @Volatile var trackerSmoothing: Int = GestureConfig.DEFAULT_TRACKER_SMOOTHING

    @Volatile var pointerColorRed: Int = GestureConfig.DEFAULT_POINTER_COLOR_RED

    @Volatile var pointerColorGreen: Int = GestureConfig.DEFAULT_POINTER_COLOR_GREEN

    @Volatile var pointerColorBlue: Int = GestureConfig.DEFAULT_POINTER_COLOR_BLUE

    @Volatile var pointerDwellMode: String = GestureConfig.DEFAULT_POINTER_DWELL_MODE

    @Volatile var pointerDwellMs: Int = GestureConfig.DEFAULT_POINTER_DWELL_MS

    @Volatile var pauseInLandscape: Boolean = GestureConfig.DEFAULT_PAUSE_IN_LANDSCAPE

    @Volatile var pauseOnKeyboard: Boolean = GestureConfig.DEFAULT_PAUSE_ON_KEYBOARD

    @Volatile var blockedPackages: Set<String> = emptySet()

    @Volatile var independentEdgeRegions: Boolean = GestureConfig.DEFAULT_INDEPENDENT_EDGE_REGIONS

    @Volatile var leftTriggerStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT

    @Volatile var leftTriggerEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT

    @Volatile var rightTriggerStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT

    @Volatile var rightTriggerEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT

    @Volatile var zoneActionsEnabled: Boolean = GestureConfig.DEFAULT_ZONE_ACTIONS_ENABLED

    @Volatile var swipeGesturesEnabled: Boolean = GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED

    @Volatile var doubleTapEnabled: Boolean = GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED

    @Volatile var verboseLogging: Boolean = GestureConfig.DEFAULT_VERBOSE_LOGGING

    @Volatile var hapticFeedbackEnabled: Boolean = GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED
    private val actionByKey =
        mutableMapOf<String, String>().apply {
            GestureConfig.edges.forEach { edge ->
                GestureConfig.gestures.forEach { gesture ->
                    val key = GestureConfig.actionKey(edge, gesture)
                    val default = GestureConfig.defaultAction(edge, gesture)
                    put(key, default)
                    GestureConfig.zones.forEach { zone ->
                        val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                        put(zoneKey, GestureConfig.defaultZoneAction(edge, zone, gesture))
                    }
                }
            }
        }

    fun triggerRangeFor(edge: EdgeGestureDetector.Edge): Pair<Int, Int> {
        val (rawStart, rawEnd) =
            if (independentEdgeRegions) {
                when (edge) {
                    EdgeGestureDetector.Edge.LEFT -> leftTriggerStartPercent to leftTriggerEndPercent
                    EdgeGestureDetector.Edge.RIGHT -> rightTriggerStartPercent to rightTriggerEndPercent
                    EdgeGestureDetector.Edge.TOP,
                    EdgeGestureDetector.Edge.BOTTOM,
                    -> triggerRegionStartPercent to triggerRegionEndPercent
                }
            } else {
                triggerRegionStartPercent to triggerRegionEndPercent
            }
        val start = rawStart.coerceIn(0, 100)
        val end = rawEnd.coerceIn(0, 100)
        return minOf(start, end) to maxOf(start, end)
    }

    private fun isGestureFeatureEnabled(gesture: String): Boolean {
        return when {
            GestureConfig.isSwipeGesture(gesture) -> swipeGesturesEnabled
            gesture == GestureConfig.GESTURE_DOUBLE_CLICK -> doubleTapEnabled
            else -> true
        }
    }

    @Synchronized
    internal fun rawActionFor(
        edge: EdgeGestureDetector.Edge,
        gesture: String,
    ): String {
        val key = GestureConfig.actionKey(edge.name.lowercase(), gesture)
        return actionByKey[key] ?: GestureConfig.ACTION_NONE
    }

    @Synchronized
    internal fun rawActionFor(
        edge: EdgeGestureDetector.Edge,
        zone: String,
        gesture: String,
    ): String {
        val normalizedZone = zone.takeIf { it in GestureConfig.zones } ?: return rawActionFor(edge, gesture)
        val zoneKey = GestureConfig.zoneActionKey(edge.name.lowercase(), normalizedZone, gesture)
        return actionByKey[zoneKey] ?: rawActionFor(edge, gesture)
    }

    @Synchronized
    fun actionFor(
        edge: EdgeGestureDetector.Edge,
        gesture: String,
    ): String {
        if (!isGestureFeatureEnabled(gesture)) return GestureConfig.ACTION_NONE
        return rawActionFor(edge, gesture)
    }

    @Synchronized
    fun actionFor(
        edge: EdgeGestureDetector.Edge,
        zone: String,
        gesture: String,
    ): String {
        if (!isGestureFeatureEnabled(gesture)) return GestureConfig.ACTION_NONE
        if (!zoneActionsEnabled) {
            return rawActionFor(edge, gesture)
        }
        return rawActionFor(edge, zone, gesture)
    }

    @Synchronized
    fun hasAnyActionFor(
        edge: EdgeGestureDetector.Edge,
        gesture: String,
    ): Boolean {
        if (!zoneActionsEnabled) {
            return actionFor(edge, gesture) != GestureConfig.ACTION_NONE
        }
        return GestureConfig.zones.any { zone ->
            actionFor(edge, zone, gesture) != GestureConfig.ACTION_NONE
        }
    }

    @Synchronized
    fun hasAnyActionForEdge(edge: EdgeGestureDetector.Edge): Boolean {
        return GestureConfig.gestures.any { gesture ->
            hasAnyActionFor(edge, gesture)
        }
    }

    @Synchronized
    fun updateFromIntent(intent: Intent) {
        enabled = intent.getBooleanExtra(GestureConfig.KEY_ENABLED, enabled)
        edgeWidthDp = intent.getIntExtra(GestureConfig.KEY_EDGE_WIDTH_DP, edgeWidthDp)
        swipeDistanceDp = intent.getIntExtra(GestureConfig.KEY_SWIPE_DISTANCE_DP, swipeDistanceDp)
        triggerRegionStartPercent = intent.getIntExtra(GestureConfig.KEY_TRIGGER_REGION_START_PERCENT, triggerRegionStartPercent)
        triggerRegionEndPercent = intent.getIntExtra(GestureConfig.KEY_TRIGGER_REGION_END_PERCENT, triggerRegionEndPercent)
        swipeAngleDegrees = intent.getIntExtra(GestureConfig.KEY_SWIPE_ANGLE_DEGREES, swipeAngleDegrees)
        doubleTapTimeoutMs = intent.getIntExtra(GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS, doubleTapTimeoutMs)
        longPressTimeoutMs =
            intent.getIntExtra(GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS, longPressTimeoutMs)
                .coerceIn(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS)
        notificationShadeMode =
            GestureConfig.sanitizeNotificationShadeMode(
                intent.getStringExtra(GestureConfig.KEY_NOTIFICATION_SHADE_MODE) ?: notificationShadeMode,
            )
        notificationTopEdgeDp =
            intent.getIntExtra(GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP, notificationTopEdgeDp)
                .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP)
        notificationHotspotStartPercent =
            intent.getIntExtra(GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT, notificationHotspotStartPercent)
                .coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        notificationHotspotEndPercent =
            intent.getIntExtra(GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT, notificationHotspotEndPercent)
                .coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        pointerRadiusDp = intent.getIntExtra(GestureConfig.KEY_POINTER_RADIUS_DP, pointerRadiusDp)
        pointerControlAlpha = intent.getIntExtra(GestureConfig.KEY_POINTER_CONTROL_ALPHA, pointerControlAlpha)
        pointerSensitivity = intent.getIntExtra(GestureConfig.KEY_POINTER_SENSITIVITY, pointerSensitivity)
        pointerArrowDp = intent.getIntExtra(GestureConfig.KEY_POINTER_ARROW_DP, pointerArrowDp)
        pointerTouchAreaDp =
            intent.getIntExtra(GestureConfig.KEY_POINTER_TOUCH_AREA_DP, pointerTouchAreaDp)
                .coerceIn(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, GestureConfig.POINTER_TOUCH_AREA_MAX_DP)
        pointerLineDp = intent.getIntExtra(GestureConfig.KEY_POINTER_LINE_DP, pointerLineDp)
        pointerMarginDp = intent.getIntExtra(GestureConfig.KEY_POINTER_MARGIN_DP, pointerMarginDp)
        pointerCancelDistanceDp = intent.getIntExtra(GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP, pointerCancelDistanceDp)
        pointerTimeoutMs = intent.getIntExtra(GestureConfig.KEY_POINTER_TIMEOUT_MS, pointerTimeoutMs)
        pointerSmoothing = intent.getIntExtra(GestureConfig.KEY_POINTER_SMOOTHING, pointerSmoothing)
        pointerMaxSpeed = intent.getIntExtra(GestureConfig.KEY_POINTER_MAX_SPEED, pointerMaxSpeed)
        pointerCurve = intent.getIntExtra(GestureConfig.KEY_POINTER_CURVE, pointerCurve)
        pointerMappingMode = intent.getStringExtra(GestureConfig.KEY_POINTER_MAPPING_MODE)
            ?.takeIf { it in GestureConfig.pointerMappingValues }
            ?: pointerMappingMode
        pointerControlStyle = intent.getStringExtra(GestureConfig.KEY_POINTER_CONTROL_STYLE)
            ?.takeIf { it in GestureConfig.pointerStyleValues }
            ?: pointerControlStyle
        trackerBallDp = intent.getIntExtra(GestureConfig.KEY_TRACKER_BALL_DP, trackerBallDp)
        trackerCursorDp = intent.getIntExtra(GestureConfig.KEY_TRACKER_CURSOR_DP, trackerCursorDp)
        trackerCancelRadiusDp = intent.getIntExtra(GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP, trackerCancelRadiusDp)
        trackerSensitivity = intent.getIntExtra(GestureConfig.KEY_TRACKER_SENSITIVITY, trackerSensitivity)
        trackerMaxSpeed = intent.getIntExtra(GestureConfig.KEY_TRACKER_MAX_SPEED, trackerMaxSpeed)
        trackerSmoothing = intent.getIntExtra(GestureConfig.KEY_TRACKER_SMOOTHING, trackerSmoothing)
        pointerColorRed = intent.getIntExtra(GestureConfig.KEY_POINTER_COLOR_RED, pointerColorRed)
        pointerColorGreen = intent.getIntExtra(GestureConfig.KEY_POINTER_COLOR_GREEN, pointerColorGreen)
        pointerColorBlue = intent.getIntExtra(GestureConfig.KEY_POINTER_COLOR_BLUE, pointerColorBlue)
        pointerDwellMode =
            GestureConfig.sanitizePointerDwellMode(
                intent.getStringExtra(GestureConfig.KEY_POINTER_DWELL_MODE) ?: pointerDwellMode,
            )
        pointerDwellMs =
            intent.getIntExtra(GestureConfig.KEY_POINTER_DWELL_MS, pointerDwellMs)
                .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
        pauseInLandscape = intent.getBooleanExtra(GestureConfig.KEY_PAUSE_IN_LANDSCAPE, pauseInLandscape)
        pauseOnKeyboard = intent.getBooleanExtra(GestureConfig.KEY_PAUSE_ON_KEYBOARD, pauseOnKeyboard)
        if (intent.hasExtra(GestureConfig.KEY_BLOCKED_PACKAGES)) {
            blockedPackages = SceneGuard.parseBlockedPackages(intent.getStringExtra(GestureConfig.KEY_BLOCKED_PACKAGES))
        }
        independentEdgeRegions =
            intent.getBooleanExtra(GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS, independentEdgeRegions)
        val rawLeftStart =
            intent.getIntExtra(GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT, leftTriggerStartPercent).coerceIn(0, 100)
        val rawLeftEnd =
            intent.getIntExtra(GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT, leftTriggerEndPercent).coerceIn(0, 100)
        leftTriggerStartPercent = minOf(rawLeftStart, rawLeftEnd)
        leftTriggerEndPercent = maxOf(rawLeftStart, rawLeftEnd)
        val rawRightStart =
            intent.getIntExtra(GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT, rightTriggerStartPercent).coerceIn(0, 100)
        val rawRightEnd =
            intent.getIntExtra(GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT, rightTriggerEndPercent).coerceIn(0, 100)
        rightTriggerStartPercent = minOf(rawRightStart, rawRightEnd)
        rightTriggerEndPercent = maxOf(rawRightStart, rawRightEnd)
        zoneActionsEnabled = intent.getBooleanExtra(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, zoneActionsEnabled)
        swipeGesturesEnabled = intent.getBooleanExtra(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, swipeGesturesEnabled)
        doubleTapEnabled = intent.getBooleanExtra(GestureConfig.KEY_DOUBLE_TAP_ENABLED, doubleTapEnabled)
        verboseLogging = intent.getBooleanExtra(GestureConfig.KEY_VERBOSE_LOGGING, verboseLogging)
        hapticFeedbackEnabled = intent.getBooleanExtra(GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED, hapticFeedbackEnabled)

        GestureConfig.edges.forEach { edge ->
            GestureConfig.gestures.forEach { gesture ->
                val key = GestureConfig.actionKey(edge, gesture)
                val action = intent.getStringExtra(key)
                val baseUpdated = action != null
                if (action != null) {
                    actionByKey[key] = GestureConfig.sanitizeAction(gesture, action)
                }
                val baseAction = actionByKey[key] ?: GestureConfig.defaultAction(edge, gesture)
                GestureConfig.zones.forEach { zone ->
                    val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                    val zoneAction = intent.getStringExtra(zoneKey)
                    if (zoneAction != null) {
                        actionByKey[zoneKey] = GestureConfig.sanitizeAction(gesture, zoneAction)
                    } else if (baseUpdated || !actionByKey.containsKey(zoneKey)) {
                        actionByKey[zoneKey] = baseAction
                    }
                }
            }
        }
    }

    @Synchronized
    fun updateFromPreferences(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(GestureConfig.KEY_ENABLED, enabled)
        edgeWidthDp = prefs.getInt(GestureConfig.KEY_EDGE_WIDTH_DP, edgeWidthDp)
        swipeDistanceDp = prefs.getInt(GestureConfig.KEY_SWIPE_DISTANCE_DP, swipeDistanceDp)
        triggerRegionStartPercent = prefs.getInt(GestureConfig.KEY_TRIGGER_REGION_START_PERCENT, triggerRegionStartPercent)
        triggerRegionEndPercent = prefs.getInt(GestureConfig.KEY_TRIGGER_REGION_END_PERCENT, triggerRegionEndPercent)
        swipeAngleDegrees = prefs.getInt(GestureConfig.KEY_SWIPE_ANGLE_DEGREES, swipeAngleDegrees)
        doubleTapTimeoutMs = prefs.getInt(GestureConfig.KEY_DOUBLE_TAP_TIMEOUT_MS, doubleTapTimeoutMs)
        longPressTimeoutMs =
            prefs.getInt(GestureConfig.KEY_LONG_PRESS_TIMEOUT_MS, longPressTimeoutMs)
                .coerceIn(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS)
        notificationShadeMode =
            GestureConfig.sanitizeNotificationShadeMode(
                prefs.getString(GestureConfig.KEY_NOTIFICATION_SHADE_MODE, notificationShadeMode),
            )
        notificationTopEdgeDp =
            prefs.getInt(GestureConfig.KEY_NOTIFICATION_TOP_EDGE_DP, notificationTopEdgeDp)
                .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP)
        notificationHotspotStartPercent =
            prefs.getInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_START_PERCENT, notificationHotspotStartPercent)
                .coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        notificationHotspotEndPercent =
            prefs.getInt(GestureConfig.KEY_NOTIFICATION_HOTSPOT_END_PERCENT, notificationHotspotEndPercent)
                .coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT)
        pointerRadiusDp = prefs.getInt(GestureConfig.KEY_POINTER_RADIUS_DP, pointerRadiusDp)
        pointerControlAlpha = prefs.getInt(GestureConfig.KEY_POINTER_CONTROL_ALPHA, pointerControlAlpha)
        pointerSensitivity = prefs.getInt(GestureConfig.KEY_POINTER_SENSITIVITY, pointerSensitivity)
        pointerArrowDp = prefs.getInt(GestureConfig.KEY_POINTER_ARROW_DP, pointerArrowDp)
        pointerTouchAreaDp =
            prefs.getInt(GestureConfig.KEY_POINTER_TOUCH_AREA_DP, pointerTouchAreaDp)
                .coerceIn(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, GestureConfig.POINTER_TOUCH_AREA_MAX_DP)
        pointerLineDp = prefs.getInt(GestureConfig.KEY_POINTER_LINE_DP, pointerLineDp)
        pointerMarginDp = prefs.getInt(GestureConfig.KEY_POINTER_MARGIN_DP, pointerMarginDp)
        pointerCancelDistanceDp = prefs.getInt(GestureConfig.KEY_POINTER_CANCEL_DISTANCE_DP, pointerCancelDistanceDp)
        pointerTimeoutMs = prefs.getInt(GestureConfig.KEY_POINTER_TIMEOUT_MS, pointerTimeoutMs)
        pointerSmoothing = prefs.getInt(GestureConfig.KEY_POINTER_SMOOTHING, pointerSmoothing)
        pointerMaxSpeed = prefs.getInt(GestureConfig.KEY_POINTER_MAX_SPEED, pointerMaxSpeed)
        pointerCurve = prefs.getInt(GestureConfig.KEY_POINTER_CURVE, pointerCurve)
        pointerMappingMode = prefs.getString(GestureConfig.KEY_POINTER_MAPPING_MODE, pointerMappingMode)
            ?.takeIf { it in GestureConfig.pointerMappingValues }
            ?: GestureConfig.DEFAULT_POINTER_MAPPING_MODE
        pointerControlStyle = prefs.getString(GestureConfig.KEY_POINTER_CONTROL_STYLE, pointerControlStyle)
            ?.takeIf { it in GestureConfig.pointerStyleValues }
            ?: GestureConfig.DEFAULT_POINTER_CONTROL_STYLE
        trackerBallDp = prefs.getInt(GestureConfig.KEY_TRACKER_BALL_DP, trackerBallDp)
        trackerCursorDp = prefs.getInt(GestureConfig.KEY_TRACKER_CURSOR_DP, trackerCursorDp)
        trackerCancelRadiusDp = prefs.getInt(GestureConfig.KEY_TRACKER_CANCEL_RADIUS_DP, trackerCancelRadiusDp)
        trackerSensitivity = prefs.getInt(GestureConfig.KEY_TRACKER_SENSITIVITY, trackerSensitivity)
        trackerMaxSpeed = prefs.getInt(GestureConfig.KEY_TRACKER_MAX_SPEED, trackerMaxSpeed)
        trackerSmoothing = prefs.getInt(GestureConfig.KEY_TRACKER_SMOOTHING, trackerSmoothing)
        pointerColorRed = prefs.getInt(GestureConfig.KEY_POINTER_COLOR_RED, pointerColorRed)
        pointerColorGreen = prefs.getInt(GestureConfig.KEY_POINTER_COLOR_GREEN, pointerColorGreen)
        pointerColorBlue = prefs.getInt(GestureConfig.KEY_POINTER_COLOR_BLUE, pointerColorBlue)
        pointerDwellMode =
            GestureConfig.sanitizePointerDwellMode(
                prefs.getString(GestureConfig.KEY_POINTER_DWELL_MODE, pointerDwellMode),
            )
        pointerDwellMs =
            prefs.getInt(GestureConfig.KEY_POINTER_DWELL_MS, pointerDwellMs)
                .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS)
        pauseInLandscape = prefs.getBoolean(GestureConfig.KEY_PAUSE_IN_LANDSCAPE, pauseInLandscape)
        pauseOnKeyboard = prefs.getBoolean(GestureConfig.KEY_PAUSE_ON_KEYBOARD, pauseOnKeyboard)
        if (prefs.contains(GestureConfig.KEY_BLOCKED_PACKAGES)) {
            blockedPackages = SceneGuard.parseBlockedPackages(prefs.getString(GestureConfig.KEY_BLOCKED_PACKAGES, ""))
        }
        independentEdgeRegions =
            prefs.getBoolean(GestureConfig.KEY_INDEPENDENT_EDGE_REGIONS, independentEdgeRegions)
        val rawLeftStart =
            prefs.getInt(GestureConfig.KEY_LEFT_TRIGGER_START_PERCENT, leftTriggerStartPercent).coerceIn(0, 100)
        val rawLeftEnd =
            prefs.getInt(GestureConfig.KEY_LEFT_TRIGGER_END_PERCENT, leftTriggerEndPercent).coerceIn(0, 100)
        leftTriggerStartPercent = minOf(rawLeftStart, rawLeftEnd)
        leftTriggerEndPercent = maxOf(rawLeftStart, rawLeftEnd)
        val rawRightStart =
            prefs.getInt(GestureConfig.KEY_RIGHT_TRIGGER_START_PERCENT, rightTriggerStartPercent).coerceIn(0, 100)
        val rawRightEnd =
            prefs.getInt(GestureConfig.KEY_RIGHT_TRIGGER_END_PERCENT, rightTriggerEndPercent).coerceIn(0, 100)
        rightTriggerStartPercent = minOf(rawRightStart, rawRightEnd)
        rightTriggerEndPercent = maxOf(rawRightStart, rawRightEnd)
        zoneActionsEnabled = prefs.getBoolean(GestureConfig.KEY_ZONE_ACTIONS_ENABLED, zoneActionsEnabled)
        swipeGesturesEnabled =
            if (prefs.contains(GestureConfig.KEY_ENABLED)) {
                GestureConfig.resolveSwipeGesturesEnabled(prefs)
            } else {
                prefs.getBoolean(GestureConfig.KEY_SWIPE_GESTURES_ENABLED, swipeGesturesEnabled)
            }
        doubleTapEnabled =
            if (prefs.contains(GestureConfig.KEY_ENABLED)) {
                GestureConfig.resolveDoubleTapEnabled(prefs)
            } else {
                prefs.getBoolean(GestureConfig.KEY_DOUBLE_TAP_ENABLED, doubleTapEnabled)
            }
        verboseLogging = prefs.getBoolean(GestureConfig.KEY_VERBOSE_LOGGING, verboseLogging)
        hapticFeedbackEnabled = prefs.getBoolean(GestureConfig.KEY_HAPTIC_FEEDBACK_ENABLED, hapticFeedbackEnabled)

        GestureConfig.edges.forEach { edge ->
            GestureConfig.gestures.forEach { gesture ->
                val key = GestureConfig.actionKey(edge, gesture)
                val savedAction =
                    prefs.getString(key, actionByKey[key])
                        ?: GestureConfig.defaultAction(edge, gesture)
                val sanitizedBase = GestureConfig.sanitizeAction(gesture, savedAction)
                actionByKey[key] = sanitizedBase
                GestureConfig.zones.forEach { zone ->
                    val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                    val savedZone = if (prefs.contains(zoneKey)) prefs.getString(zoneKey, null) else null
                    actionByKey[zoneKey] = GestureConfig.sanitizeAction(gesture, savedZone ?: sanitizedBase)
                }
            }
        }
    }
}
