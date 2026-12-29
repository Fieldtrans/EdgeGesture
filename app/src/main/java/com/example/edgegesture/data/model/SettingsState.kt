package com.example.edgegesture.data.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.PieMenuConfig
import com.example.edgegesture.SceneGuard
import com.example.edgegesture.ShellCommandPreset
import com.example.edgegesture.SubGestureConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Data class representing the complete gesture settings state
 *
 * This is an immutable data class that holds all configuration values
 * for the gesture system. Use copy() to create modified versions.
 */
@Immutable
data class SettingsState(
    val enabled: Boolean,
    val edgeWidthDp: Int,
    val swipeDistanceDp: Int,
    val triggerRegionStartPercent: Int,
    val triggerRegionEndPercent: Int,
    val swipeAngleDegrees: Int,
    val doubleTapTimeoutMs: Int,
    val notificationShadeMode: String,
    val notificationTopEdgeDp: Int,
    val notificationHotspotStartPercent: Int,
    val notificationHotspotEndPercent: Int,
    val pointerRadiusDp: Int,
    val pointerControlAlpha: Int,
    val pointerSensitivity: Int,
    val pointerArrowDp: Int,
    val pointerTouchAreaDp: Int,
    val pointerLineDp: Int,
    val pointerMarginDp: Int,
    val pointerCancelDistanceDp: Int,
    val pointerTimeoutMs: Int,
    val pointerSmoothing: Int,
    val pointerMaxSpeed: Int,
    val pointerCurve: Int,
    val pointerControlStyle: String,
    val trackerBallDp: Int,
    val trackerCursorDp: Int,
    val trackerCancelRadiusDp: Int,
    val trackerSensitivity: Int,
    val trackerMaxSpeed: Int,
    val trackerSmoothing: Int,
    val pointerColorRed: Int,
    val pointerColorGreen: Int,
    val pointerColorBlue: Int,
    val hapticFeedbackEnabled: Boolean,
    val actionByKey: Map<String, String>,
    val pointerDwellMode: String = GestureConfig.DEFAULT_POINTER_DWELL_MODE,
    val pointerDwellMs: Int = GestureConfig.DEFAULT_POINTER_DWELL_MS,
    val pauseInLandscape: Boolean = GestureConfig.DEFAULT_PAUSE_IN_LANDSCAPE,
    val blockedPackages: Set<String> = emptySet(),
    val independentEdgeRegions: Boolean = GestureConfig.DEFAULT_INDEPENDENT_EDGE_REGIONS,
    val leftTriggerStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
    val leftTriggerEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
    val rightTriggerStartPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
    val rightTriggerEndPercent: Int = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
    val zoneActionsEnabled: Boolean = GestureConfig.DEFAULT_ZONE_ACTIONS_ENABLED,
    val longPressTimeoutMs: Int = GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS,
    val pauseOnKeyboard: Boolean = GestureConfig.DEFAULT_PAUSE_ON_KEYBOARD,
    val leftSwipeGesturesEnabled: Boolean = GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED,
    val rightSwipeGesturesEnabled: Boolean = GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED,
    val leftDoubleTapEnabled: Boolean = GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED,
    val rightDoubleTapEnabled: Boolean = GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED,
    val verboseLogging: Boolean = GestureConfig.DEFAULT_VERBOSE_LOGGING,
    val liveRecentsSwipe: Boolean = GestureConfig.DEFAULT_LIVE_RECENTS_SWIPE,
    val bottomEdgeEnabled: Boolean = GestureConfig.DEFAULT_BOTTOM_EDGE_ENABLED,
    val excludeFromRecents: Boolean = GestureConfig.DEFAULT_EXCLUDE_FROM_RECENTS,
    val pieMenuConfig: PieMenuConfig = PieMenuConfig(),
    val subGestureConfig: SubGestureConfig = SubGestureConfig(),
    val shellCommands: List<ShellCommandPreset> = emptyList(),
) {
    val swipeGesturesEnabled: Boolean
        get() = leftSwipeGesturesEnabled || rightSwipeGesturesEnabled

    val doubleTapEnabled: Boolean
        get() = leftDoubleTapEnabled || rightDoubleTapEnabled

    fun isSwipeEnabledForEdge(edge: String): Boolean =
        when (edge) {
            "left" -> leftSwipeGesturesEnabled
            "right" -> rightSwipeGesturesEnabled
            else -> swipeGesturesEnabled
        }

    fun isDoubleTapEnabledForEdge(edge: String): Boolean =
        when (edge) {
            "left" -> leftDoubleTapEnabled
            "right" -> rightDoubleTapEnabled
            else -> doubleTapEnabled
        }

    fun withEdgeSwipeEnabled(
        edge: String,
        enabled: Boolean,
    ): SettingsState =
        if (edge == "left") {
            copy(leftSwipeGesturesEnabled = enabled)
        } else {
            copy(rightSwipeGesturesEnabled = enabled)
        }

    fun withEdgeDoubleTapEnabled(
        edge: String,
        enabled: Boolean,
    ): SettingsState =
        if (edge == "left") {
            copy(leftDoubleTapEnabled = enabled)
        } else {
            copy(rightDoubleTapEnabled = enabled)
        }

    fun withZoneActionsEnabled(enabled: Boolean): SettingsState {
        if (!enabled) return copy(zoneActionsEnabled = false)
        val nextActions = actionByKey.toMutableMap()
        GestureConfig.edges.forEach { edge ->
            GestureConfig.gestures.forEach { gesture ->
                val baseKey = GestureConfig.actionKey(edge, gesture)
                val baseAction = nextActions[baseKey] ?: GestureConfig.defaultAction(edge, gesture)
                GestureConfig.zones.forEach { zone ->
                    val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                    if (nextActions[zoneKey].isNullOrBlank()) {
                        nextActions[zoneKey] = baseAction
                    }
                }
            }
        }
        return copy(zoneActionsEnabled = true, actionByKey = nextActions)
    }

    fun withBottomEdgeEnabled(enabled: Boolean): SettingsState {
        if (!enabled) return copy(bottomEdgeEnabled = false)
        val nextActions = actionByKey.toMutableMap()
        GestureConfig.bottomZones.forEach { zone ->
            GestureConfig.bottomGestures.forEach { gesture ->
                val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                if (nextActions[zoneKey].isNullOrBlank()) {
                    nextActions[zoneKey] = GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                }
            }
        }
        return copy(bottomEdgeEnabled = true, actionByKey = nextActions)
    }

    fun hasActiveActionForZone(
        edge: String,
        zone: String,
    ): Boolean {
        if (edge == GestureConfig.EDGE_BOTTOM) {
            if (!bottomEdgeEnabled) return false
            return GestureConfig.bottomGestures.any { gesture ->
                val key = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                val value = actionByKey[key] ?: GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                value != GestureConfig.ACTION_NONE
            }
        }
        return GestureConfig.gestures.any { gesture ->
            if (GestureConfig.isSwipeGesture(gesture) && !isSwipeEnabledForEdge(edge)) return@any false
            if (gesture == GestureConfig.GESTURE_DOUBLE_CLICK && !isDoubleTapEnabledForEdge(edge)) return@any false
            val baseFallback = actionByKey[GestureConfig.actionKey(edge, gesture)] ?: GestureConfig.defaultAction(edge, gesture)
            val resolved =
                if (zoneActionsEnabled) {
                    actionByKey[GestureConfig.zoneActionKey(edge, zone, gesture)] ?: baseFallback
                } else {
                    baseFallback
                }
            resolved != GestureConfig.ACTION_NONE
        }
    }

    fun activeBottomZoneCount(): Int =
        if (!bottomEdgeEnabled) {
            0
        } else {
            GestureConfig.bottomZones.count { hasActiveActionForZone(GestureConfig.EDGE_BOTTOM, it) }
        }

    /**
     * Get pointer color as Compose Color
     */
    val pointerColor: Color
        get() =
            Color(
                red = pointerColorRed.coerceIn(0, 255) / 255f,
                green = pointerColorGreen.coerceIn(0, 255) / 255f,
                blue = pointerColorBlue.coerceIn(0, 255) / 255f,
            )

    /**
     * Get timeout in seconds
     */
    val timeoutSeconds: Int
        get() = pointerTimeoutMs / 1000

    /** Restore the recommended baseline values used by a fresh configuration. */
    fun withRecommendedValues(): SettingsState = default()

    /**
     * Export settings to JSON string
     */
    fun toJsonString(): String {
        val actions = JSONObject()
        actionByKey.toSortedMap().forEach { (key, value) ->
            actions.put(key, value)
        }
        val blockedArray = JSONArray()
        blockedPackages.sorted().forEach { pkg ->
            blockedArray.put(pkg)
        }

        return JSONObject()
            .put("schemaVersion", 1)
            .put("app", "EdgeGesture")
            .put("enabled", enabled)
            .put("edgeWidthDp", edgeWidthDp)
            .put("swipeDistanceDp", swipeDistanceDp)
            .put("triggerRegionStartPercent", triggerRegionStartPercent)
            .put("triggerRegionEndPercent", triggerRegionEndPercent)
            .put("swipeAngleDegrees", swipeAngleDegrees)
            .put("doubleTapTimeoutMs", doubleTapTimeoutMs)
            .put("longPressTimeoutMs", longPressTimeoutMs)
            .put("notificationShadeMode", notificationShadeMode)
            .put("notificationTopEdgeDp", notificationTopEdgeDp)
            .put("notificationHotspotStartPercent", notificationHotspotStartPercent)
            .put("notificationHotspotEndPercent", notificationHotspotEndPercent)
            .put("pointerRadiusDp", pointerRadiusDp)
            .put("pointerControlAlpha", pointerControlAlpha)
            .put("pointerSensitivity", pointerSensitivity)
            .put("pointerArrowDp", pointerArrowDp)
            .put("pointerTouchAreaDp", pointerTouchAreaDp)
            .put("pointerLineDp", pointerLineDp)
            .put("pointerMarginDp", pointerMarginDp)
            .put("pointerCancelDistanceDp", pointerCancelDistanceDp)
            .put("pointerTimeoutMs", pointerTimeoutMs)
            .put("pointerSmoothing", pointerSmoothing)
            .put("pointerMaxSpeed", pointerMaxSpeed)
            .put("pointerCurve", pointerCurve)
            .put("pointerControlStyle", pointerControlStyle)
            .put("trackerBallDp", trackerBallDp)
            .put("trackerCursorDp", trackerCursorDp)
            .put("trackerCancelRadiusDp", trackerCancelRadiusDp)
            .put("trackerSensitivity", trackerSensitivity)
            .put("trackerMaxSpeed", trackerMaxSpeed)
            .put("trackerSmoothing", trackerSmoothing)
            .put("pointerColorRed", pointerColorRed)
            .put("pointerColorGreen", pointerColorGreen)
            .put("pointerColorBlue", pointerColorBlue)
            .put("hapticFeedbackEnabled", hapticFeedbackEnabled)
            .put("pointerDwellMode", pointerDwellMode)
            .put("pointerDwellMs", pointerDwellMs)
            .put("pauseInLandscape", pauseInLandscape)
            .put("pauseOnKeyboard", pauseOnKeyboard)
            .put("blockedPackages", blockedArray)
            .put("independentEdgeRegions", independentEdgeRegions)
            .put("leftTriggerStartPercent", leftTriggerStartPercent)
            .put("leftTriggerEndPercent", leftTriggerEndPercent)
            .put("rightTriggerStartPercent", rightTriggerStartPercent)
            .put("rightTriggerEndPercent", rightTriggerEndPercent)
            .put("zoneActionsEnabled", zoneActionsEnabled)
            .put("swipeGesturesEnabled", swipeGesturesEnabled)
            .put("doubleTapEnabled", doubleTapEnabled)
            .put("leftSwipeGesturesEnabled", leftSwipeGesturesEnabled)
            .put("rightSwipeGesturesEnabled", rightSwipeGesturesEnabled)
            .put("leftDoubleTapEnabled", leftDoubleTapEnabled)
            .put("rightDoubleTapEnabled", rightDoubleTapEnabled)
            .put("verboseLogging", verboseLogging)
            .put("liveRecentsSwipe", liveRecentsSwipe)
            .put("bottomEdgeEnabled", bottomEdgeEnabled)
            .put("excludeFromRecents", excludeFromRecents)
            .put("pieMenuConfig", pieMenuConfig.toJson())
            .put("subGestureConfig", subGestureConfig.toJson())
            .put("shellCommands", ShellCommandPreset.toJsonArray(shellCommands))
            .put("actionByKey", actions)
            .toString(2)
    }

    companion object {
        /**
         * Create default settings state
         */
        fun default(): SettingsState {
            val actionByKey =
                buildMap {
                    GestureConfig.edges.forEach { edge ->
                        GestureConfig.gestures.forEach { gesture ->
                            val key = GestureConfig.actionKey(edge, gesture)
                            put(key, GestureConfig.defaultAction(edge, gesture))
                            GestureConfig.zones.forEach { zone ->
                                val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                                put(zoneKey, GestureConfig.defaultZoneAction(edge, zone, gesture))
                            }
                        }
                    }
                    GestureConfig.bottomZones.forEach { zone ->
                        GestureConfig.bottomGestures.forEach { gesture ->
                            val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                            put(zoneKey, GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture))
                        }
                    }
                }

            return SettingsState(
                enabled = GestureConfig.DEFAULT_ENABLED,
                edgeWidthDp = GestureConfig.DEFAULT_EDGE_WIDTH_DP,
                swipeDistanceDp = GestureConfig.DEFAULT_SWIPE_DISTANCE_DP,
                triggerRegionStartPercent = GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT,
                triggerRegionEndPercent = GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT,
                swipeAngleDegrees = GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES,
                doubleTapTimeoutMs = GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS,
                notificationShadeMode = GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE,
                notificationTopEdgeDp = GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP,
                notificationHotspotStartPercent = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
                notificationHotspotEndPercent = GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
                pointerRadiusDp = GestureConfig.DEFAULT_POINTER_RADIUS_DP,
                pointerControlAlpha = GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA,
                pointerSensitivity = GestureConfig.DEFAULT_POINTER_SENSITIVITY,
                pointerArrowDp = GestureConfig.DEFAULT_POINTER_ARROW_DP,
                pointerTouchAreaDp = GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP,
                pointerLineDp = GestureConfig.DEFAULT_POINTER_LINE_DP,
                pointerMarginDp = GestureConfig.DEFAULT_POINTER_MARGIN_DP,
                pointerCancelDistanceDp = GestureConfig.DEFAULT_POINTER_CANCEL_DISTANCE_DP,
                pointerTimeoutMs = GestureConfig.DEFAULT_POINTER_TIMEOUT_MS,
                pointerSmoothing = GestureConfig.DEFAULT_POINTER_SMOOTHING,
                pointerMaxSpeed = GestureConfig.DEFAULT_POINTER_MAX_SPEED,
                pointerCurve = GestureConfig.DEFAULT_POINTER_CURVE,
                pointerControlStyle = GestureConfig.DEFAULT_POINTER_CONTROL_STYLE,
                trackerBallDp = GestureConfig.DEFAULT_TRACKER_BALL_DP,
                trackerCursorDp = GestureConfig.DEFAULT_TRACKER_CURSOR_DP,
                trackerCancelRadiusDp = GestureConfig.DEFAULT_TRACKER_CANCEL_RADIUS_DP,
                trackerSensitivity = GestureConfig.DEFAULT_TRACKER_SENSITIVITY,
                trackerMaxSpeed = GestureConfig.DEFAULT_TRACKER_MAX_SPEED,
                trackerSmoothing = GestureConfig.DEFAULT_TRACKER_SMOOTHING,
                pointerColorRed = GestureConfig.DEFAULT_POINTER_COLOR_RED,
                pointerColorGreen = GestureConfig.DEFAULT_POINTER_COLOR_GREEN,
                pointerColorBlue = GestureConfig.DEFAULT_POINTER_COLOR_BLUE,
                hapticFeedbackEnabled = GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED,
                actionByKey = actionByKey,
            )
        }

        /**
         * Import settings from JSON string with strict validation
         */
        fun fromJsonString(text: String): SettingsState {
            val normalized = text.removePrefix("\uFEFF").trim()
            if (normalized.isEmpty()) {
                throw IllegalArgumentException("Empty JSON content")
            }
            val json =
                try {
                    JSONObject(normalized)
                } catch (e: Exception) {
                    throw IllegalArgumentException("Invalid JSON format: ${e.message}")
                }

            // Validate schema version
            val schemaVersion = json.optInt("schemaVersion", -1)
            if (schemaVersion != 1) {
                throw IllegalArgumentException(
                    "Unsupported schema version: $schemaVersion (supported: 1)",
                )
            }

            // Validate app identifier
            val app = if (!json.isNull("app")) json.optString("app", "") else ""
            if (app.isNotEmpty() && app != "EdgeGesture") {
                throw IllegalArgumentException("Invalid app identifier: $app")
            }

            val actionsJson = json.optJSONObject("actionByKey") ?: json.optJSONObject("actions")
            val explicitSwipeKeys = mutableSetOf<String>()
            val explicitDoubleTapKeys = mutableSetOf<String>()
            val actionByKey =
                buildMap {
                    GestureConfig.edges.forEach { edge ->
                        GestureConfig.gestures.forEach { gesture ->
                            val key = GestureConfig.actionKey(edge, gesture)
                            val imported =
                                if (actionsJson != null && !actionsJson.isNull(key)) {
                                    actionsJson.optString(key, "")
                                } else {
                                    ""
                                }
                            val baseAction =
                                if (imported.isNotEmpty() &&
                                    (
                                        imported in GestureConfig.actionValues ||
                                            GestureConfig.isAutomationTaskAction(imported) ||
                                            GestureConfig.isShellCommandAction(imported)
                                    )
                                ) {
                                    GestureConfig.sanitizeAction(gesture, imported)
                                } else {
                                    GestureConfig.defaultAction(edge, gesture)
                                }
                            if (imported.isNotEmpty()) {
                                when {
                                    GestureConfig.isSwipeGesture(gesture) -> explicitSwipeKeys.add(key)
                                    gesture == GestureConfig.GESTURE_DOUBLE_CLICK -> explicitDoubleTapKeys.add(key)
                                }
                            }
                            put(key, baseAction)
                            GestureConfig.zones.forEach { zone ->
                                val zoneKey = GestureConfig.zoneActionKey(edge, zone, gesture)
                                val importedZone =
                                    if (actionsJson != null && !actionsJson.isNull(zoneKey)) {
                                        actionsJson.optString(zoneKey, "")
                                    } else {
                                        ""
                                    }
                                val zoneAction =
                                    if (importedZone.isNotEmpty() &&
                                        (
                                            importedZone in GestureConfig.actionValues ||
                                                GestureConfig.isAutomationTaskAction(importedZone) ||
                                                GestureConfig.isShellCommandAction(importedZone)
                                        )
                                    ) {
                                        GestureConfig.sanitizeAction(gesture, importedZone)
                                    } else {
                                        baseAction
                                    }
                                if (importedZone.isNotEmpty()) {
                                    when {
                                        GestureConfig.isSwipeGesture(gesture) -> explicitSwipeKeys.add(zoneKey)
                                        gesture == GestureConfig.GESTURE_DOUBLE_CLICK -> explicitDoubleTapKeys.add(zoneKey)
                                    }
                                }
                                put(zoneKey, zoneAction)
                            }
                        }
                    }
                    GestureConfig.bottomZones.forEach { zone ->
                        GestureConfig.bottomGestures.forEach { gesture ->
                            val zoneKey = GestureConfig.zoneActionKey(GestureConfig.EDGE_BOTTOM, zone, gesture)
                            val importedZone =
                                if (actionsJson != null && !actionsJson.isNull(zoneKey)) {
                                    actionsJson.optString(zoneKey, "")
                                } else {
                                    ""
                                }
                            val zoneAction =
                                if (importedZone.isNotEmpty() &&
                                    (
                                        importedZone in GestureConfig.actionValues ||
                                            GestureConfig.isAutomationTaskAction(importedZone) ||
                                            GestureConfig.isShellCommandAction(importedZone)
                                    )
                                ) {
                                    GestureConfig.sanitizeAction(gesture, importedZone)
                                } else {
                                    GestureConfig.defaultZoneAction(GestureConfig.EDGE_BOTTOM, zone, gesture)
                                }
                            put(zoneKey, zoneAction)
                        }
                    }
                }
            val legacySwipeEnabled =
                if (json.has("swipeGesturesEnabled") && !json.isNull("swipeGesturesEnabled")) {
                    json.optBoolean("swipeGesturesEnabled", GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED)
                } else {
                    null
                }
            val legacyDoubleTapEnabled =
                if (json.has("doubleTapEnabled") && !json.isNull("doubleTapEnabled")) {
                    json.optBoolean("doubleTapEnabled", GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED)
                } else {
                    null
                }
            val inferredLeftSwipe =
                when {
                    json.has("leftSwipeGesturesEnabled") && !json.isNull("leftSwipeGesturesEnabled") ->
                        json.optBoolean("leftSwipeGesturesEnabled", GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED)
                    legacySwipeEnabled != null -> legacySwipeEnabled
                    actionsJson != null ->
                        explicitSwipeKeys.any { key ->
                            key.startsWith("action_left_") && actionByKey[key] != GestureConfig.ACTION_NONE
                        }
                    else -> GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED
                }
            val inferredRightSwipe =
                when {
                    json.has("rightSwipeGesturesEnabled") && !json.isNull("rightSwipeGesturesEnabled") ->
                        json.optBoolean("rightSwipeGesturesEnabled", GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED)
                    legacySwipeEnabled != null -> legacySwipeEnabled
                    actionsJson != null ->
                        explicitSwipeKeys.any { key ->
                            key.startsWith("action_right_") && actionByKey[key] != GestureConfig.ACTION_NONE
                        }
                    else -> GestureConfig.DEFAULT_SWIPE_GESTURES_ENABLED
                }
            val inferredLeftDoubleTap =
                when {
                    json.has("leftDoubleTapEnabled") && !json.isNull("leftDoubleTapEnabled") ->
                        json.optBoolean("leftDoubleTapEnabled", GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED)
                    legacyDoubleTapEnabled != null -> legacyDoubleTapEnabled
                    actionsJson != null ->
                        explicitDoubleTapKeys.any { key ->
                            key.startsWith("action_left_") && actionByKey[key] != GestureConfig.ACTION_NONE
                        }
                    else -> GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED
                }
            val inferredRightDoubleTap =
                when {
                    json.has("rightDoubleTapEnabled") && !json.isNull("rightDoubleTapEnabled") ->
                        json.optBoolean("rightDoubleTapEnabled", GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED)
                    legacyDoubleTapEnabled != null -> legacyDoubleTapEnabled
                    actionsJson != null ->
                        explicitDoubleTapKeys.any { key ->
                            key.startsWith("action_right_") && actionByKey[key] != GestureConfig.ACTION_NONE
                        }
                    else -> GestureConfig.DEFAULT_DOUBLE_TAP_ENABLED
                }
            val rawPointerDwellMode =
                if (!json.isNull("pointerDwellMode")) {
                    json.optString("pointerDwellMode", GestureConfig.DEFAULT_POINTER_DWELL_MODE)
                } else {
                    GestureConfig.DEFAULT_POINTER_DWELL_MODE
                }
            val blockedPackages =
                when {
                    json.isNull("blockedPackages") -> emptySet()
                    json.optJSONArray("blockedPackages") != null -> {
                        val arr = json.optJSONArray("blockedPackages")
                        val tokens =
                            buildList {
                                if (arr != null) {
                                    for (i in 0 until arr.length()) {
                                        if (!arr.isNull(i)) {
                                            add(arr.optString(i, ""))
                                        }
                                    }
                                }
                            }
                        SceneGuard.parseBlockedPackages(tokens.joinToString(","))
                    }
                    else -> SceneGuard.parseBlockedPackages(json.optString("blockedPackages", ""))
                }
            val rawLeftTriggerStart =
                json.optInt("leftTriggerStartPercent", GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT)
                    .coerceIn(0, 100)
            val rawLeftTriggerEnd =
                json.optInt("leftTriggerEndPercent", GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT)
                    .coerceIn(0, 100)
            val rawRightTriggerStart =
                json.optInt("rightTriggerStartPercent", GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT)
                    .coerceIn(0, 100)
            val rawRightTriggerEnd =
                json.optInt("rightTriggerEndPercent", GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT)
                    .coerceIn(0, 100)
            val rawPointerStyle =
                if (!json.isNull("pointerControlStyle")) {
                    json.optString("pointerControlStyle", GestureConfig.DEFAULT_POINTER_CONTROL_STYLE)
                } else {
                    GestureConfig.DEFAULT_POINTER_CONTROL_STYLE
                }
            val pointerStyle =
                rawPointerStyle.takeIf { it in GestureConfig.pointerStyleValues }
                    ?: GestureConfig.DEFAULT_POINTER_CONTROL_STYLE
            val rawNotificationMode =
                if (!json.isNull("notificationShadeMode")) {
                    json.optString("notificationShadeMode", GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE)
                } else {
                    GestureConfig.DEFAULT_NOTIFICATION_SHADE_MODE
                }

            return SettingsState(
                enabled = json.optBoolean("enabled", GestureConfig.DEFAULT_ENABLED),
                edgeWidthDp =
                    json.optInt("edgeWidthDp", GestureConfig.DEFAULT_EDGE_WIDTH_DP)
                        .coerceIn(GestureConfig.ACCESSIBILITY_MIN_EDGE_WIDTH_DP, GestureConfig.ACCESSIBILITY_MAX_EDGE_WIDTH_DP),
                swipeDistanceDp =
                    json.optInt("swipeDistanceDp", GestureConfig.DEFAULT_SWIPE_DISTANCE_DP)
                        .coerceIn(20, 200),
                triggerRegionStartPercent =
                    minOf(
                        json.optInt("triggerRegionStartPercent", GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT).coerceIn(0, 100),
                        json.optInt("triggerRegionEndPercent", GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT).coerceIn(0, 100),
                    ),
                triggerRegionEndPercent =
                    maxOf(
                        json.optInt("triggerRegionStartPercent", GestureConfig.DEFAULT_TRIGGER_REGION_START_PERCENT).coerceIn(0, 100),
                        json.optInt("triggerRegionEndPercent", GestureConfig.DEFAULT_TRIGGER_REGION_END_PERCENT).coerceIn(0, 100),
                    ),
                swipeAngleDegrees =
                    json.optInt("swipeAngleDegrees", GestureConfig.DEFAULT_SWIPE_ANGLE_DEGREES)
                        .coerceIn(5, 85),
                doubleTapTimeoutMs =
                    json.optInt(
                        "doubleTapTimeoutMs",
                        GestureConfig.DEFAULT_DOUBLE_TAP_TIMEOUT_MS,
                    ).coerceIn(100, 500),
                notificationShadeMode = GestureConfig.sanitizeNotificationShadeMode(rawNotificationMode),
                notificationTopEdgeDp =
                    json.optInt("notificationTopEdgeDp", GestureConfig.DEFAULT_NOTIFICATION_TOP_EDGE_DP)
                        .coerceIn(GestureConfig.NOTIFICATION_TOP_EDGE_MIN_DP, GestureConfig.NOTIFICATION_TOP_EDGE_MAX_DP),
                notificationHotspotStartPercent =
                    minOf(
                        json.optInt(
                            "notificationHotspotStartPercent",
                            GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
                        ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT),
                        json.optInt(
                            "notificationHotspotEndPercent",
                            GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
                        ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT),
                    ),
                notificationHotspotEndPercent =
                    maxOf(
                        json.optInt(
                            "notificationHotspotStartPercent",
                            GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT,
                        ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT),
                        json.optInt(
                            "notificationHotspotEndPercent",
                            GestureConfig.DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT,
                        ).coerceIn(GestureConfig.NOTIFICATION_HOTSPOT_MIN_PERCENT, GestureConfig.NOTIFICATION_HOTSPOT_MAX_PERCENT),
                    ),
                pointerRadiusDp =
                    json.optInt("pointerRadiusDp", GestureConfig.DEFAULT_POINTER_RADIUS_DP)
                        .coerceIn(48, 320),
                pointerControlAlpha =
                    json.optInt(
                        "pointerControlAlpha",
                        GestureConfig.DEFAULT_POINTER_CONTROL_ALPHA,
                    ).coerceIn(0, 255),
                pointerSensitivity =
                    json.optInt("pointerSensitivity", GestureConfig.DEFAULT_POINTER_SENSITIVITY)
                        .coerceIn(10, 500),
                pointerArrowDp =
                    json.optInt("pointerArrowDp", GestureConfig.DEFAULT_POINTER_ARROW_DP)
                        .coerceIn(8, 48),
                pointerTouchAreaDp =
                    json.optInt(
                        "pointerTouchAreaDp",
                        GestureConfig.DEFAULT_POINTER_TOUCH_AREA_DP,
                    )
                        .coerceIn(GestureConfig.POINTER_TOUCH_AREA_MIN_DP, GestureConfig.POINTER_TOUCH_AREA_MAX_DP),
                pointerLineDp =
                    json.optInt("pointerLineDp", GestureConfig.DEFAULT_POINTER_LINE_DP)
                        .coerceIn(1, 10),
                pointerMarginDp =
                    json.optInt(
                        "pointerMarginDp",
                        GestureConfig.DEFAULT_POINTER_MARGIN_DP,
                    )
                        .coerceIn(0, 48),
                pointerCancelDistanceDp =
                    json.optInt(
                        "pointerCancelDistanceDp",
                        GestureConfig.DEFAULT_POINTER_CANCEL_DISTANCE_DP,
                    ).coerceIn(50, 500),
                pointerTimeoutMs =
                    json.optInt(
                        "pointerTimeoutMs",
                        GestureConfig.DEFAULT_POINTER_TIMEOUT_MS,
                    )
                        .coerceIn(1000, 30000),
                pointerSmoothing =
                    json.optInt(
                        "pointerSmoothing",
                        GestureConfig.DEFAULT_POINTER_SMOOTHING,
                    )
                        .coerceIn(0, 100),
                pointerMaxSpeed =
                    json.optInt(
                        "pointerMaxSpeed",
                        GestureConfig.DEFAULT_POINTER_MAX_SPEED,
                    )
                        .coerceIn(50, 1000),
                pointerCurve =
                    json.optInt(
                        "pointerCurve",
                        GestureConfig.DEFAULT_POINTER_CURVE,
                    )
                        .coerceIn(50, 300),
                pointerControlStyle = pointerStyle,
                trackerBallDp =
                    json.optInt("trackerBallDp", GestureConfig.DEFAULT_TRACKER_BALL_DP)
                        .coerceIn(4, 40),
                trackerCursorDp =
                    json.optInt("trackerCursorDp", GestureConfig.DEFAULT_TRACKER_CURSOR_DP)
                        .coerceIn(8, 60),
                trackerCancelRadiusDp =
                    json.optInt(
                        "trackerCancelRadiusDp",
                        GestureConfig.DEFAULT_TRACKER_CANCEL_RADIUS_DP,
                    ).coerceIn(30, 300),
                trackerSensitivity =
                    json.optInt("trackerSensitivity", GestureConfig.DEFAULT_TRACKER_SENSITIVITY)
                        .coerceIn(10, 500),
                trackerMaxSpeed =
                    json.optInt("trackerMaxSpeed", GestureConfig.DEFAULT_TRACKER_MAX_SPEED)
                        .coerceIn(50, 1000),
                trackerSmoothing =
                    json.optInt("trackerSmoothing", GestureConfig.DEFAULT_TRACKER_SMOOTHING)
                        .coerceIn(0, 100),
                pointerColorRed =
                    json.optInt("pointerColorRed", GestureConfig.DEFAULT_POINTER_COLOR_RED)
                        .coerceIn(0, 255),
                pointerColorGreen =
                    json.optInt("pointerColorGreen", GestureConfig.DEFAULT_POINTER_COLOR_GREEN)
                        .coerceIn(0, 255),
                pointerColorBlue =
                    json.optInt("pointerColorBlue", GestureConfig.DEFAULT_POINTER_COLOR_BLUE)
                        .coerceIn(0, 255),
                hapticFeedbackEnabled =
                    json.optBoolean(
                        "hapticFeedbackEnabled",
                        GestureConfig.DEFAULT_HAPTIC_FEEDBACK_ENABLED,
                    ),
                actionByKey = actionByKey,
                pointerDwellMode = GestureConfig.sanitizePointerDwellMode(rawPointerDwellMode),
                pointerDwellMs =
                    json.optInt("pointerDwellMs", GestureConfig.DEFAULT_POINTER_DWELL_MS)
                        .coerceIn(GestureConfig.POINTER_DWELL_MIN_MS, GestureConfig.POINTER_DWELL_MAX_MS),
                pauseInLandscape = json.optBoolean("pauseInLandscape", GestureConfig.DEFAULT_PAUSE_IN_LANDSCAPE),
                blockedPackages = blockedPackages,
                independentEdgeRegions =
                    json.optBoolean("independentEdgeRegions", GestureConfig.DEFAULT_INDEPENDENT_EDGE_REGIONS),
                leftTriggerStartPercent = minOf(rawLeftTriggerStart, rawLeftTriggerEnd),
                leftTriggerEndPercent = maxOf(rawLeftTriggerStart, rawLeftTriggerEnd),
                rightTriggerStartPercent = minOf(rawRightTriggerStart, rawRightTriggerEnd),
                rightTriggerEndPercent = maxOf(rawRightTriggerStart, rawRightTriggerEnd),
                zoneActionsEnabled =
                    json.optBoolean("zoneActionsEnabled", GestureConfig.DEFAULT_ZONE_ACTIONS_ENABLED),
                longPressTimeoutMs =
                    json.optInt(
                        "longPressTimeoutMs",
                        GestureConfig.DEFAULT_LONG_PRESS_TIMEOUT_MS,
                    ).coerceIn(GestureConfig.MIN_LONG_PRESS_TIMEOUT_MS, GestureConfig.MAX_LONG_PRESS_TIMEOUT_MS),
                pauseOnKeyboard = json.optBoolean("pauseOnKeyboard", GestureConfig.DEFAULT_PAUSE_ON_KEYBOARD),
                leftSwipeGesturesEnabled = inferredLeftSwipe,
                rightSwipeGesturesEnabled = inferredRightSwipe,
                leftDoubleTapEnabled = inferredLeftDoubleTap,
                rightDoubleTapEnabled = inferredRightDoubleTap,
                verboseLogging = json.optBoolean("verboseLogging", GestureConfig.DEFAULT_VERBOSE_LOGGING),
                liveRecentsSwipe = json.optBoolean("liveRecentsSwipe", GestureConfig.DEFAULT_LIVE_RECENTS_SWIPE),
                bottomEdgeEnabled = json.optBoolean("bottomEdgeEnabled", GestureConfig.DEFAULT_BOTTOM_EDGE_ENABLED),
                excludeFromRecents = json.optBoolean("excludeFromRecents", GestureConfig.DEFAULT_EXCLUDE_FROM_RECENTS),
                pieMenuConfig = PieMenuConfig.fromJson(json.optJSONObject("pieMenuConfig")),
                subGestureConfig = SubGestureConfig.fromJson(json.optJSONObject("subGestureConfig")),
                // Security: strip useRoot on imported JSON so untrusted backups cannot silently enable su.
                shellCommands = ShellCommandPreset.fromJsonArray(json.optJSONArray("shellCommands"), stripRoot = true),
            )
        }
    }
}
