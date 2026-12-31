package com.example.edgegesture

import android.content.Intent
import android.content.SharedPreferences

object GestureConfig {
    const val PREFS_NAME = "gesture_settings"
    const val ACTION_CONFIG_CHANGED = "com.example.edgegesture.CONFIG_CHANGED"

    const val KEY_ENABLED = "enabled"
    const val KEY_EDGE_WIDTH_DP = "edge_width_dp"
    const val KEY_SWIPE_DISTANCE_DP = "swipe_distance_dp"
    const val KEY_TRIGGER_REGION_START_PERCENT = "trigger_region_start_percent"
    const val KEY_TRIGGER_REGION_END_PERCENT = "trigger_region_end_percent"
    const val KEY_SWIPE_ANGLE_DEGREES = "swipe_angle_degrees"
    const val KEY_DOUBLE_TAP_TIMEOUT_MS = "double_tap_timeout_ms"
    const val KEY_LONG_PRESS_TIMEOUT_MS = "long_press_timeout_ms"
    const val KEY_NOTIFICATION_SHADE_MODE = "notification_shade_mode"
    const val KEY_NOTIFICATION_TOP_EDGE_DP = "notification_top_edge_dp"
    const val KEY_NOTIFICATION_HOTSPOT_START_PERCENT = "notification_hotspot_start_percent"
    const val KEY_NOTIFICATION_HOTSPOT_END_PERCENT = "notification_hotspot_end_percent"
    const val KEY_POINTER_RADIUS_DP = "pointer_radius_dp"
    const val KEY_POINTER_CONTROL_ALPHA = "pointer_control_alpha"
    const val KEY_POINTER_SENSITIVITY = "pointer_sensitivity"
    const val KEY_POINTER_ARROW_DP = "pointer_arrow_dp"
    const val KEY_POINTER_TOUCH_AREA_DP = "pointer_touch_area_dp"
    const val KEY_POINTER_LINE_DP = "pointer_line_dp"
    const val KEY_POINTER_MARGIN_DP = "pointer_margin_dp"
    const val KEY_POINTER_CANCEL_DISTANCE_DP = "pointer_cancel_distance_dp"
    const val KEY_POINTER_TIMEOUT_MS = "pointer_timeout_ms"
    const val KEY_POINTER_SMOOTHING = "pointer_smoothing"
    const val KEY_POINTER_MAX_SPEED = "pointer_max_speed"
    const val KEY_POINTER_CURVE = "pointer_curve"
    const val KEY_POINTER_MAPPING_MODE = "pointer_mapping_mode"
    const val KEY_POINTER_CONTROL_STYLE = "pointer_control_style"
    const val KEY_TRACKER_BALL_DP = "tracker_ball_dp"
    const val KEY_TRACKER_CURSOR_DP = "tracker_cursor_dp"
    const val KEY_TRACKER_CANCEL_RADIUS_DP = "tracker_cancel_radius_dp"
    const val KEY_TRACKER_SENSITIVITY = "tracker_sensitivity"
    const val KEY_TRACKER_MAX_SPEED = "tracker_max_speed"
    const val KEY_TRACKER_SMOOTHING = "tracker_smoothing"
    const val KEY_POINTER_COLOR_RED = "pointer_color_red"
    const val KEY_POINTER_COLOR_GREEN = "pointer_color_green"
    const val KEY_POINTER_COLOR_BLUE = "pointer_color_blue"
    const val KEY_POINTER_DWELL_MODE = "pointer_dwell_mode"
    const val KEY_POINTER_DWELL_MS = "pointer_dwell_ms"
    const val KEY_PAUSE_IN_LANDSCAPE = "pause_in_landscape"
    const val KEY_PAUSE_ON_KEYBOARD = "pause_on_keyboard"
    const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    const val KEY_INDEPENDENT_EDGE_REGIONS = "independent_edge_regions"
    const val KEY_LEFT_TRIGGER_START_PERCENT = "left_trigger_start_percent"
    const val KEY_LEFT_TRIGGER_END_PERCENT = "left_trigger_end_percent"
    const val KEY_RIGHT_TRIGGER_START_PERCENT = "right_trigger_start_percent"
    const val KEY_RIGHT_TRIGGER_END_PERCENT = "right_trigger_end_percent"
    const val KEY_ZONE_ACTIONS_ENABLED = "zone_actions_enabled"
    const val KEY_SWIPE_GESTURES_ENABLED = "swipe_gestures_enabled"
    const val KEY_DOUBLE_TAP_ENABLED = "double_tap_enabled"
    const val KEY_LEFT_SWIPE_GESTURES_ENABLED = "left_swipe_gestures_enabled"
    const val KEY_RIGHT_SWIPE_GESTURES_ENABLED = "right_swipe_gestures_enabled"
    const val KEY_LEFT_DOUBLE_TAP_ENABLED = "left_double_tap_enabled"
    const val KEY_RIGHT_DOUBLE_TAP_ENABLED = "right_double_tap_enabled"
    const val KEY_CONFIG_SCHEMA_VERSION = "config_schema_version"
    const val CONFIG_SCHEMA_VERSION_FEATURE_SWITCHES = 3
    const val CONFIG_SCHEMA_VERSION_POINTER_DWELL_TUNING = 4
    const val CURRENT_CONFIG_SCHEMA_VERSION = CONFIG_SCHEMA_VERSION_POINTER_DWELL_TUNING
    const val KEY_VERBOSE_LOGGING = "verbose_logging"
    const val KEY_LIVE_RECENTS_SWIPE = "live_recents_swipe"
    const val KEY_BOTTOM_EDGE_ENABLED = "bottom_edge_enabled"
    const val KEY_EXCLUDE_FROM_RECENTS = "exclude_from_recents"
    const val KEY_PIE_MENU_JSON = "pie_menu_json"
    const val KEY_SUB_GESTURE_JSON = "sub_gesture_json"
    const val KEY_SHELL_COMMANDS_JSON = "shell_commands_json"
    const val KEY_SHELL_COMMAND_NAMES_JSON = "shell_command_names_json"
    const val KEY_CONFIG_UPDATED_AT = "config_updated_at"
    const val KEY_HAPTIC_FEEDBACK_ENABLED = "haptic_feedback_enabled"
    const val STATUS_PREFS_NAME = "hook_status"
    const val KEY_STATUS_LOADED_AT = "loaded_at"
    const val KEY_STATUS_STARTED_AT = "started_at"
    const val KEY_STATUS_BOOT_COUNT = "status_boot_count"
    const val KEY_STATUS_LAST_MESSAGE = "last_message"

    const val ACTION_NONE = "none"
    const val ACTION_BACK = "back"
    const val ACTION_HOME = "home"
    const val ACTION_RECENTS = "recents"
    const val ACTION_LAST_APP = "last_app"
    const val ACTION_NOTIFICATIONS = "notifications"
    const val ACTION_QUICK_SETTINGS = "quick_settings"
    const val ACTION_ONE_HAND_TAP = "one_hand_tap"
    const val ACTION_LAUNCH_APP = "launch_app"
    const val ACTION_SCREENSHOT = "screenshot"
    const val ACTION_LOCK_SCREEN = "lock_screen"
    const val ACTION_SPLIT_SCREEN = "split_screen"
    const val ACTION_FREEFORM = "freeform"
    const val ACTION_SCROLL_TO_TOP = "scroll_to_top"
    const val ACTION_SCROLL_TO_BOTTOM = "scroll_to_bottom"
    const val ACTION_OPEN_AUTOMATION = "open_automation"
    const val ACTION_POWER_MENU = "power_menu"
    const val ACTION_PIE_MENU = "pie_menu"
    const val ACTION_SUB_GESTURE = "sub_gesture"
    const val ACTION_AUTOMATION_PREFIX = "automation:"
    const val ACTION_SHELL_PREFIX = "shell:"
    const val ACTION_TRIGGER_AUTOMATION = "com.example.edgegesture.TRIGGER_AUTOMATION"
    const val EXTRA_AUTOMATION_TASK_ID = "automation_task_id"

    const val POINTER_DWELL_OFF = "off"
    const val POINTER_DWELL_LONG_PRESS = "long_press"
    const val POINTER_DWELL_LONG_PRESS_DRAG = "long_press_drag"

    const val POINTER_MAPPING_PRECISION = "precision"
    const val POINTER_STYLE_LINE_ARROW = "line_arrow"
    const val POINTER_STYLE_TRACKER_CURSOR = "tracker_cursor"
    const val NOTIFICATION_SHADE_TOUCH = "touch"
    const val NOTIFICATION_SHADE_RELEASE = "release"

    const val DEFAULT_ENABLED = false
    const val DEFAULT_EDGE_WIDTH_DP = 18
    const val DEFAULT_SWIPE_DISTANCE_DP = 72
    const val DEFAULT_TRIGGER_REGION_START_PERCENT = 0
    const val DEFAULT_TRIGGER_REGION_END_PERCENT = 100
    const val DEFAULT_SWIPE_ANGLE_DEGREES = 30
    const val DEFAULT_DOUBLE_TAP_TIMEOUT_MS = 220
    const val DEFAULT_LONG_PRESS_TIMEOUT_MS = 380
    const val MIN_LONG_PRESS_TIMEOUT_MS = 220
    const val MAX_LONG_PRESS_TIMEOUT_MS = 700
    const val DEFAULT_NOTIFICATION_SHADE_MODE = NOTIFICATION_SHADE_RELEASE
    const val DEFAULT_NOTIFICATION_TOP_EDGE_DP = 56
    const val DEFAULT_NOTIFICATION_HOTSPOT_START_PERCENT = 22
    const val DEFAULT_NOTIFICATION_HOTSPOT_END_PERCENT = 78
    const val DEFAULT_POINTER_RADIUS_DP = 72
    const val DEFAULT_POINTER_CONTROL_ALPHA = 48
    const val DEFAULT_POINTER_SENSITIVITY = 100
    const val DEFAULT_POINTER_ARROW_DP = 18
    const val DEFAULT_POINTER_TOUCH_AREA_DP = DEFAULT_POINTER_ARROW_DP
    const val DEFAULT_POINTER_LINE_DP = 3
    const val DEFAULT_POINTER_MARGIN_DP = 4
    const val DEFAULT_POINTER_CANCEL_DISTANCE_DP = 240
    const val DEFAULT_POINTER_TIMEOUT_MS = 6500
    const val DEFAULT_POINTER_SMOOTHING = 30
    const val DEFAULT_POINTER_MAX_SPEED = 200
    const val DEFAULT_POINTER_CURVE = 130
    const val DEFAULT_POINTER_MAPPING_MODE = POINTER_MAPPING_PRECISION
    const val DEFAULT_POINTER_CONTROL_STYLE = POINTER_STYLE_LINE_ARROW
    const val DEFAULT_TRACKER_BALL_DP = 10
    const val DEFAULT_TRACKER_CURSOR_DP = 20
    const val DEFAULT_TRACKER_CANCEL_RADIUS_DP = 120
    const val DEFAULT_TRACKER_SENSITIVITY = 100
    const val DEFAULT_TRACKER_MAX_SPEED = 200
    const val DEFAULT_TRACKER_SMOOTHING = 30
    const val DEFAULT_POINTER_COLOR_RED = 0
    const val DEFAULT_POINTER_COLOR_GREEN = 220
    const val DEFAULT_POINTER_COLOR_BLUE = 80
    const val DEFAULT_POINTER_DWELL_MODE = POINTER_DWELL_LONG_PRESS_DRAG
    const val LEGACY_DEFAULT_POINTER_DWELL_MS = 520
    const val DEFAULT_POINTER_DWELL_MS = 750
    const val POINTER_DWELL_MIN_MS = 350
    const val POINTER_DWELL_MAX_MS = 1500
    const val DEFAULT_PAUSE_IN_LANDSCAPE = false
    const val DEFAULT_PAUSE_ON_KEYBOARD = false
    const val DEFAULT_INDEPENDENT_EDGE_REGIONS = false
    const val DEFAULT_ZONE_ACTIONS_ENABLED = false
    const val DEFAULT_SWIPE_GESTURES_ENABLED = false
    const val DEFAULT_DOUBLE_TAP_ENABLED = false
    const val DEFAULT_VERBOSE_LOGGING = false
    const val DEFAULT_LIVE_RECENTS_SWIPE = true
    const val DEFAULT_BOTTOM_EDGE_ENABLED = false
    const val DEFAULT_EXCLUDE_FROM_RECENTS = false
    const val DEFAULT_HAPTIC_FEEDBACK_ENABLED = true

    const val ACCESSIBILITY_MIN_EDGE_WIDTH_DP = 8
    const val ACCESSIBILITY_MAX_EDGE_WIDTH_DP = 32
    const val ACCESSIBILITY_MAX_EDGE_WIDTH_SCREEN_PERCENT = 0.08f
    const val ACCESSIBILITY_SYSTEM_GESTURE_GAP_DP = 0
    const val ACCESSIBILITY_MAX_SYSTEM_GESTURE_GAP_SCREEN_PERCENT = 0.08f
    const val POINTER_TOUCH_AREA_MIN_DP = 1
    const val POINTER_TOUCH_AREA_MAX_DP = 48
    const val NOTIFICATION_TOP_EDGE_MIN_DP = 1
    const val NOTIFICATION_TOP_EDGE_MAX_DP = 96
    const val NOTIFICATION_HOTSPOT_MIN_PERCENT = 0
    const val NOTIFICATION_HOTSPOT_MAX_PERCENT = 100

    val pointerMappingValues =
        listOf(
            POINTER_MAPPING_PRECISION,
        )
    val pointerMappingLabels =
        listOf(
            "精准稳定",
        )

    val pointerStyleValues =
        listOf(
            POINTER_STYLE_LINE_ARROW,
            POINTER_STYLE_TRACKER_CURSOR,
        )
    val pointerStyleLabels =
        listOf(
            "直线箭头",
            "Tracker + Cursor",
        )

    val pointerDwellModes =
        listOf(
            POINTER_DWELL_OFF,
            POINTER_DWELL_LONG_PRESS,
            POINTER_DWELL_LONG_PRESS_DRAG,
        )

    val notificationShadeModes =
        listOf(
            NOTIFICATION_SHADE_RELEASE,
            NOTIFICATION_SHADE_TOUCH,
        )

    const val GESTURE_DOUBLE_CLICK = "double_click"
    const val GESTURE_LONG_PRESS = "long_press"
    const val GESTURE_SWIPE_UP = "swipe_up"
    const val GESTURE_SWIPE_DOWN = "swipe_down"
    const val GESTURE_SWIPE_IN = "swipe_in"

    const val EDGE_LEFT = "left"
    const val EDGE_RIGHT = "right"
    const val EDGE_BOTTOM = "bottom"

    val edges = listOf("left", "right")
    val allEdges = listOf(EDGE_LEFT, EDGE_RIGHT, EDGE_BOTTOM)
    val zones = listOf("top", "mid", "bottom")
    val bottomZones = listOf("left", "mid", "right")
    val gestures =
        listOf(
            GESTURE_SWIPE_UP,
            GESTURE_SWIPE_DOWN,
            GESTURE_SWIPE_IN,
            GESTURE_DOUBLE_CLICK,
            GESTURE_LONG_PRESS,
        )
    val bottomGestures =
        listOf(
            GESTURE_SWIPE_UP,
            GESTURE_DOUBLE_CLICK,
            GESTURE_LONG_PRESS,
        )

    fun zonesForEdge(edge: String): List<String> = if (edge == EDGE_BOTTOM) bottomZones else zones

    fun gesturesForEdge(edge: String): List<String> = if (edge == EDGE_BOTTOM) bottomGestures else gestures

    val actionValues =
        listOf(
            ACTION_NONE,
            ACTION_ONE_HAND_TAP,
            ACTION_PIE_MENU,
            ACTION_SUB_GESTURE,
            ACTION_BACK,
            ACTION_HOME,
            ACTION_RECENTS,
            ACTION_LAST_APP,
            ACTION_NOTIFICATIONS,
            ACTION_QUICK_SETTINGS,
            ACTION_SCREENSHOT,
            ACTION_LOCK_SCREEN,
            ACTION_SPLIT_SCREEN,
            ACTION_FREEFORM,
            ACTION_SCROLL_TO_TOP,
            ACTION_SCROLL_TO_BOTTOM,
            ACTION_OPEN_AUTOMATION,
        )
    val actionLabels =
        listOf(
            "无动作",
            "单手点击屏幕",
            "打开 Pie 菜单",
            "子手势（折线转向）",
            "返回",
            "主屏幕",
            "最近任务",
            "上一个应用",
            "通知栏",
            "快捷设置",
            "截屏",
            "锁屏",
            "分屏",
            "切换小窗",
            "滚动到顶部",
            "滚动到底部",
            "打开自动化",
        )

    fun isSwipeGesture(gesture: String): Boolean {
        return gesture == GESTURE_SWIPE_UP || gesture == GESTURE_SWIPE_DOWN || gesture == GESTURE_SWIPE_IN
    }

    fun actionValuesForGesture(gesture: String): List<String> {
        return when (gesture) {
            GESTURE_SWIPE_UP,
            GESTURE_SWIPE_DOWN,
            GESTURE_SWIPE_IN,
            GESTURE_LONG_PRESS,
            -> actionValues
            GESTURE_DOUBLE_CLICK ->
                actionValues.filter {
                    it != ACTION_ONE_HAND_TAP &&
                        it != ACTION_SUB_GESTURE
                }
            else -> listOf(ACTION_NONE)
        }
    }

    fun actionKey(
        edge: String,
        gesture: String,
    ): String {
        return "action_${edge}_$gesture"
    }

    fun zoneActionKey(
        edge: String,
        zone: String,
        gesture: String,
    ): String {
        return "action_${edge}_${zone}_$gesture"
    }

    fun allActionKeys(): List<String> {
        return buildList {
            edges.forEach { edge ->
                gestures.forEach { gesture ->
                    add(actionKey(edge, gesture))
                }
            }
            edges.forEach { edge ->
                zones.forEach { zone ->
                    gestures.forEach { gesture ->
                        add(zoneActionKey(edge, zone, gesture))
                    }
                }
            }
            bottomZones.forEach { zone ->
                bottomGestures.forEach { gesture ->
                    add(zoneActionKey(EDGE_BOTTOM, zone, gesture))
                }
            }
        }
    }

    fun defaultAction(
        edge: String,
        gesture: String,
    ): String {
        if (edge == EDGE_BOTTOM) return ACTION_NONE
        return when (gesture) {
            GESTURE_SWIPE_UP -> ACTION_ONE_HAND_TAP
            GESTURE_DOUBLE_CLICK -> ACTION_RECENTS
            else -> ACTION_NONE
        }
    }

    fun defaultZoneAction(
        edge: String,
        zone: String,
        gesture: String,
    ): String {
        if (edge == EDGE_BOTTOM) {
            return if (zone == "left" && gesture == GESTURE_SWIPE_UP) {
                ACTION_ONE_HAND_TAP
            } else {
                ACTION_NONE
            }
        }
        return defaultAction(edge, gesture)
    }

    fun automationTaskAction(taskId: String): String = "$ACTION_AUTOMATION_PREFIX$taskId"

    fun isAutomationTaskAction(action: String): Boolean {
        if (!action.startsWith(ACTION_AUTOMATION_PREFIX)) return false
        val id = action.removePrefix(ACTION_AUTOMATION_PREFIX)
        return id.length in 1..80 && id.none { it.isWhitespace() || it.isISOControl() }
    }

    fun shellCommandAction(commandId: String): String = "$ACTION_SHELL_PREFIX$commandId"

    fun isShellCommandAction(action: String): Boolean {
        if (!action.startsWith(ACTION_SHELL_PREFIX)) return false
        val id = action.removePrefix(ACTION_SHELL_PREFIX)
        return ShellCommandPreset.sanitizeId(id) != null
    }

    fun extractShellCommandId(action: String): String? {
        return if (isShellCommandAction(action)) action.removePrefix(ACTION_SHELL_PREFIX) else null
    }

    fun sanitizeAction(
        gesture: String,
        action: String,
    ): String {
        if (gesture in gestures && (isAutomationTaskAction(action) || isShellCommandAction(action))) {
            return action
        }
        return action.takeIf { it in actionValuesForGesture(gesture) } ?: ACTION_NONE
    }

    fun sanitizeActionKey(
        key: String,
        action: String,
    ): String {
        val gesture = gestures.firstOrNull { key.endsWith("_$it") } ?: return sanitizeAction("", action)
        return sanitizeAction(gesture, action)
    }

    fun sanitizeNotificationShadeMode(mode: String?): String {
        return mode?.takeIf { it in notificationShadeModes } ?: DEFAULT_NOTIFICATION_SHADE_MODE
    }

    fun sanitizePointerDwellMode(mode: String?): String {
        return mode?.takeIf { it in pointerDwellModes } ?: DEFAULT_POINTER_DWELL_MODE
    }

    fun putConfigExtras(
        intent: Intent,
        enabled: Boolean,
        edgeWidthDp: Int,
        swipeDistanceDp: Int,
        triggerRegionStartPercent: Int,
        triggerRegionEndPercent: Int,
        swipeAngleDegrees: Int,
        doubleTapTimeoutMs: Int,
        notificationShadeMode: String,
        notificationTopEdgeDp: Int,
        notificationHotspotStartPercent: Int,
        notificationHotspotEndPercent: Int,
        pointerRadiusDp: Int,
        pointerControlAlpha: Int,
        pointerSensitivity: Int,
        pointerArrowDp: Int,
        pointerTouchAreaDp: Int,
        pointerLineDp: Int,
        pointerMarginDp: Int,
        pointerCancelDistanceDp: Int,
        pointerTimeoutMs: Int,
        pointerSmoothing: Int,
        pointerMaxSpeed: Int,
        pointerCurve: Int,
        pointerMappingMode: String,
        pointerControlStyle: String,
        trackerBallDp: Int,
        trackerCursorDp: Int,
        trackerCancelRadiusDp: Int,
        trackerSensitivity: Int,
        trackerMaxSpeed: Int,
        trackerSmoothing: Int,
        pointerColorRed: Int,
        pointerColorGreen: Int,
        pointerColorBlue: Int,
        hapticFeedbackEnabled: Boolean = DEFAULT_HAPTIC_FEEDBACK_ENABLED,
        actionByKey: Map<String, String>,
    ): Intent {
        intent.putExtra(KEY_ENABLED, enabled)
        intent.putExtra(KEY_EDGE_WIDTH_DP, edgeWidthDp)
        intent.putExtra(KEY_SWIPE_DISTANCE_DP, swipeDistanceDp)
        intent.putExtra(KEY_TRIGGER_REGION_START_PERCENT, triggerRegionStartPercent)
        intent.putExtra(KEY_TRIGGER_REGION_END_PERCENT, triggerRegionEndPercent)
        intent.putExtra(KEY_SWIPE_ANGLE_DEGREES, swipeAngleDegrees)
        intent.putExtra(KEY_DOUBLE_TAP_TIMEOUT_MS, doubleTapTimeoutMs)
        intent.putExtra(KEY_NOTIFICATION_SHADE_MODE, sanitizeNotificationShadeMode(notificationShadeMode))
        intent.putExtra(
            KEY_NOTIFICATION_TOP_EDGE_DP,
            notificationTopEdgeDp.coerceIn(NOTIFICATION_TOP_EDGE_MIN_DP, NOTIFICATION_TOP_EDGE_MAX_DP),
        )
        intent.putExtra(
            KEY_NOTIFICATION_HOTSPOT_START_PERCENT,
            notificationHotspotStartPercent.coerceIn(NOTIFICATION_HOTSPOT_MIN_PERCENT, NOTIFICATION_HOTSPOT_MAX_PERCENT),
        )
        intent.putExtra(
            KEY_NOTIFICATION_HOTSPOT_END_PERCENT,
            notificationHotspotEndPercent.coerceIn(NOTIFICATION_HOTSPOT_MIN_PERCENT, NOTIFICATION_HOTSPOT_MAX_PERCENT),
        )
        intent.putExtra(KEY_POINTER_RADIUS_DP, pointerRadiusDp)
        intent.putExtra(KEY_POINTER_CONTROL_ALPHA, pointerControlAlpha)
        intent.putExtra(KEY_POINTER_SENSITIVITY, pointerSensitivity)
        intent.putExtra(KEY_POINTER_ARROW_DP, pointerArrowDp)
        intent.putExtra(
            KEY_POINTER_TOUCH_AREA_DP,
            pointerTouchAreaDp.coerceIn(POINTER_TOUCH_AREA_MIN_DP, POINTER_TOUCH_AREA_MAX_DP),
        )
        intent.putExtra(KEY_POINTER_LINE_DP, pointerLineDp)
        intent.putExtra(KEY_POINTER_MARGIN_DP, pointerMarginDp)
        intent.putExtra(KEY_POINTER_CANCEL_DISTANCE_DP, pointerCancelDistanceDp)
        intent.putExtra(KEY_POINTER_TIMEOUT_MS, pointerTimeoutMs)
        intent.putExtra(KEY_POINTER_SMOOTHING, pointerSmoothing)
        intent.putExtra(KEY_POINTER_MAX_SPEED, pointerMaxSpeed)
        intent.putExtra(KEY_POINTER_CURVE, pointerCurve)
        intent.putExtra(KEY_POINTER_MAPPING_MODE, pointerMappingMode)
        intent.putExtra(KEY_POINTER_CONTROL_STYLE, pointerControlStyle)
        intent.putExtra(KEY_TRACKER_BALL_DP, trackerBallDp)
        intent.putExtra(KEY_TRACKER_CURSOR_DP, trackerCursorDp)
        intent.putExtra(KEY_TRACKER_CANCEL_RADIUS_DP, trackerCancelRadiusDp)
        intent.putExtra(KEY_TRACKER_SENSITIVITY, trackerSensitivity)
        intent.putExtra(KEY_TRACKER_MAX_SPEED, trackerMaxSpeed)
        intent.putExtra(KEY_TRACKER_SMOOTHING, trackerSmoothing)
        intent.putExtra(KEY_POINTER_COLOR_RED, pointerColorRed)
        intent.putExtra(KEY_POINTER_COLOR_GREEN, pointerColorGreen)
        intent.putExtra(KEY_POINTER_COLOR_BLUE, pointerColorBlue)
        intent.putExtra(KEY_HAPTIC_FEEDBACK_ENABLED, hapticFeedbackEnabled)
        actionByKey.forEach { (key, value) ->
            intent.putExtra(key, sanitizeActionKey(key, value))
        }
        return intent
    }

    fun hasConfiguredSwipeAction(prefs: SharedPreferences): Boolean {
        val swipeGestures = listOf(GESTURE_SWIPE_UP, GESTURE_SWIPE_DOWN, GESTURE_SWIPE_IN)
        return edges.any { edge ->
            swipeGestures.any { gesture ->
                hasConfiguredAction(prefs, edge, gesture)
            }
        }
    }

    fun hasConfiguredDoubleTapAction(prefs: SharedPreferences): Boolean {
        return edges.any { edge ->
            hasConfiguredAction(prefs, edge, GESTURE_DOUBLE_CLICK)
        }
    }

    private fun hasConfiguredAction(
        prefs: SharedPreferences,
        edge: String,
        gesture: String,
    ): Boolean {
        val baseKey = actionKey(edge, gesture)
        val baseValue =
            if (prefs.contains(baseKey)) {
                prefs.getString(baseKey, defaultAction(edge, gesture)) ?: defaultAction(edge, gesture)
            } else {
                defaultAction(edge, gesture)
            }
        if (sanitizeAction(gesture, baseValue) != ACTION_NONE) return true
        return zones.any { zone ->
            val zoneKey = zoneActionKey(edge, zone, gesture)
            val zoneValue = if (prefs.contains(zoneKey)) prefs.getString(zoneKey, null) else null
            zoneValue != null && sanitizeAction(gesture, zoneValue) != ACTION_NONE
        }
    }

    fun resolveSwipeGesturesEnabled(prefs: SharedPreferences): Boolean {
        if (!prefs.contains(KEY_ENABLED)) {
            return if (prefs.contains(KEY_SWIPE_GESTURES_ENABLED)) {
                prefs.getBoolean(KEY_SWIPE_GESTURES_ENABLED, DEFAULT_SWIPE_GESTURES_ENABLED)
            } else {
                DEFAULT_SWIPE_GESTURES_ENABLED
            }
        }
        if (!prefs.contains(KEY_SWIPE_GESTURES_ENABLED)) {
            return hasConfiguredSwipeAction(prefs)
        }
        val explicit = prefs.getBoolean(KEY_SWIPE_GESTURES_ENABLED, DEFAULT_SWIPE_GESTURES_ENABLED)
        val schemaVersion = prefs.getInt(KEY_CONFIG_SCHEMA_VERSION, 0)
        if (explicit || schemaVersion >= CONFIG_SCHEMA_VERSION_FEATURE_SWITCHES) {
            return explicit
        }
        return if (!prefs.getBoolean(KEY_DOUBLE_TAP_ENABLED, DEFAULT_DOUBLE_TAP_ENABLED)) {
            hasConfiguredSwipeAction(prefs)
        } else {
            explicit
        }
    }

    fun resolveDoubleTapEnabled(prefs: SharedPreferences): Boolean {
        if (!prefs.contains(KEY_ENABLED)) {
            return if (prefs.contains(KEY_DOUBLE_TAP_ENABLED)) {
                prefs.getBoolean(KEY_DOUBLE_TAP_ENABLED, DEFAULT_DOUBLE_TAP_ENABLED)
            } else {
                DEFAULT_DOUBLE_TAP_ENABLED
            }
        }
        if (!prefs.contains(KEY_DOUBLE_TAP_ENABLED)) {
            return hasConfiguredDoubleTapAction(prefs)
        }
        val explicit = prefs.getBoolean(KEY_DOUBLE_TAP_ENABLED, DEFAULT_DOUBLE_TAP_ENABLED)
        val schemaVersion = prefs.getInt(KEY_CONFIG_SCHEMA_VERSION, 0)
        if (explicit || schemaVersion >= CONFIG_SCHEMA_VERSION_FEATURE_SWITCHES) {
            return explicit
        }
        return if (!prefs.getBoolean(KEY_SWIPE_GESTURES_ENABLED, DEFAULT_SWIPE_GESTURES_ENABLED)) {
            hasConfiguredDoubleTapAction(prefs)
        } else {
            explicit
        }
    }

    fun edgeSwipeEnabledKey(edge: String): String {
        return if (edge == "left") KEY_LEFT_SWIPE_GESTURES_ENABLED else KEY_RIGHT_SWIPE_GESTURES_ENABLED
    }

    fun edgeDoubleTapEnabledKey(edge: String): String {
        return if (edge == "left") KEY_LEFT_DOUBLE_TAP_ENABLED else KEY_RIGHT_DOUBLE_TAP_ENABLED
    }

    fun resolveEdgeSwipeEnabled(
        prefs: SharedPreferences,
        edge: String,
    ): Boolean {
        val key = edgeSwipeEnabledKey(edge)
        if (prefs.contains(key)) {
            return prefs.getBoolean(key, DEFAULT_SWIPE_GESTURES_ENABLED)
        }
        return resolveSwipeGesturesEnabled(prefs)
    }

    fun resolveEdgeDoubleTapEnabled(
        prefs: SharedPreferences,
        edge: String,
    ): Boolean {
        val key = edgeDoubleTapEnabledKey(edge)
        if (prefs.contains(key)) {
            return prefs.getBoolean(key, DEFAULT_DOUBLE_TAP_ENABLED)
        }
        return resolveDoubleTapEnabled(prefs)
    }

    fun resolvePointerDwellMs(
        prefs: SharedPreferences,
        fallbackMs: Int = DEFAULT_POINTER_DWELL_MS,
    ): Int {
        val raw = prefs.getInt(KEY_POINTER_DWELL_MS, fallbackMs)
        val schemaVersion = prefs.getInt(KEY_CONFIG_SCHEMA_VERSION, 0)
        val migrated =
            if (prefs.contains(KEY_POINTER_DWELL_MS) &&
                schemaVersion < CONFIG_SCHEMA_VERSION_POINTER_DWELL_TUNING &&
                raw == LEGACY_DEFAULT_POINTER_DWELL_MS
            ) {
                DEFAULT_POINTER_DWELL_MS
            } else {
                raw
            }
        return migrated.coerceIn(POINTER_DWELL_MIN_MS, POINTER_DWELL_MAX_MS)
    }

    fun putExtendedConfigExtras(
        intent: Intent,
        pointerDwellMode: String,
        pointerDwellMs: Int,
        pauseInLandscape: Boolean,
        blockedPackages: Set<String>,
        independentEdgeRegions: Boolean,
        leftTriggerStartPercent: Int,
        leftTriggerEndPercent: Int,
        rightTriggerStartPercent: Int,
        rightTriggerEndPercent: Int,
        zoneActionsEnabled: Boolean,
        actionByKey: Map<String, String>,
        longPressTimeoutMs: Int = DEFAULT_LONG_PRESS_TIMEOUT_MS,
        pauseOnKeyboard: Boolean = DEFAULT_PAUSE_ON_KEYBOARD,
        swipeGesturesEnabled: Boolean = DEFAULT_SWIPE_GESTURES_ENABLED,
        doubleTapEnabled: Boolean = DEFAULT_DOUBLE_TAP_ENABLED,
        configUpdatedAt: Long = 0L,
        verboseLogging: Boolean = DEFAULT_VERBOSE_LOGGING,
        liveRecentsSwipe: Boolean = DEFAULT_LIVE_RECENTS_SWIPE,
        leftSwipeGesturesEnabled: Boolean = swipeGesturesEnabled,
        rightSwipeGesturesEnabled: Boolean = swipeGesturesEnabled,
        leftDoubleTapEnabled: Boolean = doubleTapEnabled,
        rightDoubleTapEnabled: Boolean = doubleTapEnabled,
        bottomEdgeEnabled: Boolean = DEFAULT_BOTTOM_EDGE_ENABLED,
        pieMenuJson: String = PieMenuConfig().toJsonString(),
        subGestureJson: String = SubGestureConfig().toJsonString(),
        shellCommandNamesJson: String = "{}",
    ): Intent {
        val leftStart = leftTriggerStartPercent.coerceIn(0, 100)
        val leftEnd = leftTriggerEndPercent.coerceIn(0, 100)
        val rightStart = rightTriggerStartPercent.coerceIn(0, 100)
        val rightEnd = rightTriggerEndPercent.coerceIn(0, 100)
        if (configUpdatedAt > 0L) {
            intent.putExtra(KEY_CONFIG_UPDATED_AT, configUpdatedAt)
        }
        intent.putExtra(
            KEY_LONG_PRESS_TIMEOUT_MS,
            longPressTimeoutMs.coerceIn(MIN_LONG_PRESS_TIMEOUT_MS, MAX_LONG_PRESS_TIMEOUT_MS),
        )
        intent.putExtra(KEY_POINTER_DWELL_MODE, sanitizePointerDwellMode(pointerDwellMode))
        intent.putExtra(KEY_POINTER_DWELL_MS, pointerDwellMs.coerceIn(POINTER_DWELL_MIN_MS, POINTER_DWELL_MAX_MS))
        intent.putExtra(KEY_PAUSE_IN_LANDSCAPE, pauseInLandscape)
        intent.putExtra(KEY_PAUSE_ON_KEYBOARD, pauseOnKeyboard)
        intent.putExtra(KEY_SWIPE_GESTURES_ENABLED, leftSwipeGesturesEnabled || rightSwipeGesturesEnabled)
        intent.putExtra(KEY_DOUBLE_TAP_ENABLED, leftDoubleTapEnabled || rightDoubleTapEnabled)
        intent.putExtra(KEY_LEFT_SWIPE_GESTURES_ENABLED, leftSwipeGesturesEnabled)
        intent.putExtra(KEY_RIGHT_SWIPE_GESTURES_ENABLED, rightSwipeGesturesEnabled)
        intent.putExtra(KEY_LEFT_DOUBLE_TAP_ENABLED, leftDoubleTapEnabled)
        intent.putExtra(KEY_RIGHT_DOUBLE_TAP_ENABLED, rightDoubleTapEnabled)
        intent.putExtra(KEY_VERBOSE_LOGGING, verboseLogging)
        intent.putExtra(KEY_LIVE_RECENTS_SWIPE, liveRecentsSwipe)
        intent.putExtra(KEY_BOTTOM_EDGE_ENABLED, bottomEdgeEnabled)
        intent.putExtra(KEY_PIE_MENU_JSON, pieMenuJson)
        intent.putExtra(KEY_SUB_GESTURE_JSON, subGestureJson)
        intent.putExtra(KEY_SHELL_COMMAND_NAMES_JSON, shellCommandNamesJson)
        intent.putExtra(KEY_BLOCKED_PACKAGES, SceneGuard.serializeBlockedPackages(blockedPackages))
        intent.putExtra(KEY_INDEPENDENT_EDGE_REGIONS, independentEdgeRegions)
        intent.putExtra(KEY_LEFT_TRIGGER_START_PERCENT, minOf(leftStart, leftEnd))
        intent.putExtra(KEY_LEFT_TRIGGER_END_PERCENT, maxOf(leftStart, leftEnd))
        intent.putExtra(KEY_RIGHT_TRIGGER_START_PERCENT, minOf(rightStart, rightEnd))
        intent.putExtra(KEY_RIGHT_TRIGGER_END_PERCENT, maxOf(rightStart, rightEnd))
        intent.putExtra(KEY_ZONE_ACTIONS_ENABLED, zoneActionsEnabled)
        edges.forEach { edge ->
            zones.forEach { zone ->
                gestures.forEach { gesture ->
                    val key = zoneActionKey(edge, zone, gesture)
                    val value = actionByKey[key]
                    if (value != null) {
                        intent.putExtra(key, sanitizeAction(gesture, value))
                    }
                }
            }
        }
        bottomZones.forEach { zone ->
            bottomGestures.forEach { gesture ->
                val key = zoneActionKey(EDGE_BOTTOM, zone, gesture)
                val value = actionByKey[key]
                if (value != null) {
                    intent.putExtra(key, sanitizeAction(gesture, value))
                }
            }
        }
        return intent
    }
}
