package com.example.edgegesture

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

const val ACTION_APP_PREFIX = "app:"
const val ACTION_PIE_MENU = "pie_menu"
const val ACTION_SUB_GESTURE = "sub_gesture"

private const val MAX_APP_PACKAGE_LENGTH = 128
private const val OPAQUE_ALPHA_MASK = 0xFF000000.toInt()
private const val RGB_MASK = 0x00FFFFFF

private val BASE_SLOT_ACTIONS =
    setOf(
        GestureConfig.ACTION_NONE,
        GestureConfig.ACTION_BACK,
        GestureConfig.ACTION_HOME,
        GestureConfig.ACTION_RECENTS,
        GestureConfig.ACTION_LAST_APP,
        GestureConfig.ACTION_NOTIFICATIONS,
        GestureConfig.ACTION_QUICK_SETTINGS,
        GestureConfig.ACTION_SCREENSHOT,
        GestureConfig.ACTION_LOCK_SCREEN,
        GestureConfig.ACTION_SPLIT_SCREEN,
        GestureConfig.ACTION_FREEFORM,
        GestureConfig.ACTION_SCROLL_TO_TOP,
        GestureConfig.ACTION_SCROLL_TO_BOTTOM,
        GestureConfig.ACTION_OPEN_AUTOMATION,
        GestureConfig.ACTION_ONE_HAND_TAP,
    )

val PIE_SYSTEM_ACTIONS =
    listOf(
        GestureConfig.ACTION_BACK,
        GestureConfig.ACTION_HOME,
        GestureConfig.ACTION_RECENTS,
        GestureConfig.ACTION_LAST_APP,
        GestureConfig.ACTION_NOTIFICATIONS,
        GestureConfig.ACTION_QUICK_SETTINGS,
        GestureConfig.ACTION_SCREENSHOT,
        GestureConfig.ACTION_LOCK_SCREEN,
        GestureConfig.ACTION_SPLIT_SCREEN,
        GestureConfig.ACTION_FREEFORM,
        GestureConfig.ACTION_SCROLL_TO_TOP,
        GestureConfig.ACTION_SCROLL_TO_BOTTOM,
        GestureConfig.ACTION_OPEN_AUTOMATION,
        GestureConfig.ACTION_NONE,
    )

val SUB_GESTURE_SYSTEM_ACTIONS =
    listOf(
        GestureConfig.ACTION_NONE,
        GestureConfig.ACTION_BACK,
        GestureConfig.ACTION_HOME,
        GestureConfig.ACTION_RECENTS,
        GestureConfig.ACTION_LAST_APP,
        GestureConfig.ACTION_NOTIFICATIONS,
        GestureConfig.ACTION_QUICK_SETTINGS,
        GestureConfig.ACTION_SCREENSHOT,
        GestureConfig.ACTION_LOCK_SCREEN,
        GestureConfig.ACTION_SPLIT_SCREEN,
        GestureConfig.ACTION_FREEFORM,
        GestureConfig.ACTION_SCROLL_TO_TOP,
        GestureConfig.ACTION_SCROLL_TO_BOTTOM,
        GestureConfig.ACTION_ONE_HAND_TAP,
        ACTION_PIE_MENU,
        GestureConfig.ACTION_OPEN_AUTOMATION,
    )

fun edgeToPieAnchorSide(edge: EdgeGestureDetector.Edge): PieGeometry.PieAnchorSide {
    return when (edge) {
        EdgeGestureDetector.Edge.LEFT -> PieGeometry.PieAnchorSide.LEFT
        EdgeGestureDetector.Edge.RIGHT -> PieGeometry.PieAnchorSide.RIGHT
        EdgeGestureDetector.Edge.BOTTOM,
        EdgeGestureDetector.Edge.TOP,
        -> PieGeometry.PieAnchorSide.BOTTOM
    }
}

fun appAction(packageName: String): String = "$ACTION_APP_PREFIX${packageName.trim()}"

fun isAppAction(action: String): Boolean {
    if (!action.startsWith(ACTION_APP_PREFIX)) return false
    val packageName = action.removePrefix(ACTION_APP_PREFIX)
    if (packageName.length !in 1..MAX_APP_PACKAGE_LENGTH) return false
    if (!packageName.contains('.')) return false
    if (packageName.startsWith('.') || packageName.endsWith('.') || packageName.contains("..")) {
        return false
    }
    return packageName.all { ch ->
        ch in 'a'..'z' ||
            ch in 'A'..'Z' ||
            ch in '0'..'9' ||
            ch == '.' ||
            ch == '_'
    }
}

fun extractAppPackage(action: String): String? {
    return if (isAppAction(action)) action.removePrefix(ACTION_APP_PREFIX) else null
}

fun sanitizeSlotAction(
    action: String,
    allowNested: Boolean = false,
    allowPie: Boolean = allowNested,
    allowSubGesture: Boolean = allowNested,
): String {
    if (action == ACTION_PIE_MENU) {
        return if (allowPie) action else GestureConfig.ACTION_NONE
    }
    if (action == ACTION_SUB_GESTURE) {
        return if (allowSubGesture) action else GestureConfig.ACTION_NONE
    }
    if (action in BASE_SLOT_ACTIONS) return action
    if (isAppAction(action)) return action
    if (GestureConfig.isAutomationTaskAction(action)) return action
    if (GestureConfig.isShellCommandAction(action)) return action
    return GestureConfig.ACTION_NONE
}

data class PieSlot(
    val action: String,
    val label: String = "",
) {
    fun sanitized(): PieSlot {
        return PieSlot(
            action =
                sanitizeSlotAction(
                    action = action,
                    allowPie = false,
                    allowSubGesture = false,
                ),
            label = label.trim().take(PieMenuConfig.MAX_LABEL_LENGTH),
        )
    }
}

data class PieMenuConfig(
    val slots: List<PieSlot> = defaultSlots(),
    val backgroundColor: Int = DEFAULT_BG_COLOR,
    val highlightColor: Int = DEFAULT_HIGHLIGHT_COLOR,
    val panelAlpha: Int = DEFAULT_PANEL_ALPHA,
    val outerRadiusDp: Int = DEFAULT_OUTER_RADIUS_DP,
    val innerRadiusDp: Int = DEFAULT_INNER_RADIUS_DP,
    val useDynamicM3: Boolean = DEFAULT_USE_DYNAMIC_M3,
    val pinSizeDp: Int = DEFAULT_PIN_SIZE_DP,
) {
    fun sanitized(): PieMenuConfig {
        val sanitizedSlots =
            if (slots.isEmpty()) {
                defaultSlots()
            } else {
                val normalized = slots.take(MAX_SLOTS).map { it.sanitized() }
                if (normalized.size >= MIN_SLOTS) {
                    normalized
                } else {
                    normalized + List(MIN_SLOTS - normalized.size) { PieSlot(GestureConfig.ACTION_NONE) }
                }
            }
        val clampedOuter = outerRadiusDp.coerceIn(MIN_OUTER_RADIUS_DP, MAX_OUTER_RADIUS_DP)
        val maxInner = minOf(MAX_INNER_RADIUS_DP, clampedOuter - MIN_RING_THICKNESS_DP)
        val clampedInner = innerRadiusDp.coerceIn(MIN_INNER_RADIUS_DP, maxInner)
        return PieMenuConfig(
            slots = sanitizedSlots,
            backgroundColor = normalizeOpaqueRgb(backgroundColor),
            highlightColor = normalizeOpaqueRgb(highlightColor),
            panelAlpha = panelAlpha.coerceIn(MIN_PANEL_ALPHA, MAX_PANEL_ALPHA),
            outerRadiusDp = clampedOuter,
            innerRadiusDp = clampedInner,
            useDynamicM3 = useDynamicM3,
            pinSizeDp = pinSizeDp.coerceIn(MIN_PIN_SIZE_DP, MAX_PIN_SIZE_DP),
        )
    }

    fun toJson(): JSONObject {
        val clean = sanitized()
        val slotsArray = JSONArray()
        clean.slots.forEach { slot ->
            slotsArray.put(
                JSONObject()
                    .put(KEY_SLOT_ACTION, slot.action)
                    .put(KEY_SLOT_LABEL, slot.label),
            )
        }
        return JSONObject()
            .put(KEY_SLOTS, slotsArray)
            .put(KEY_BACKGROUND_COLOR, clean.backgroundColor)
            .put(KEY_HIGHLIGHT_COLOR, clean.highlightColor)
            .put(KEY_PANEL_ALPHA, clean.panelAlpha)
            .put(KEY_OUTER_RADIUS_DP, clean.outerRadiusDp)
            .put(KEY_INNER_RADIUS_DP, clean.innerRadiusDp)
            .put(KEY_USE_DYNAMIC_M3, clean.useDynamicM3)
            .put(KEY_PIN_SIZE_DP, clean.pinSizeDp)
    }

    fun toJsonString(): String = toJson().toString()

    companion object {
        const val MIN_SLOTS = 3
        const val MAX_SLOTS = 8
        const val MAX_LABEL_LENGTH = 24

        const val DEFAULT_BG_COLOR = 0xFFE4E9E4.toInt()
        const val DEFAULT_HIGHLIGHT_COLOR = 0xFF146C43.toInt()
        const val DEFAULT_USE_DYNAMIC_M3 = true

        const val MIN_PANEL_ALPHA = 64
        const val MAX_PANEL_ALPHA = 255
        const val DEFAULT_PANEL_ALPHA = 77

        const val MIN_OUTER_RADIUS_DP = 110
        const val MAX_OUTER_RADIUS_DP = 230
        const val DEFAULT_OUTER_RADIUS_DP = 190

        const val MIN_INNER_RADIUS_DP = 34
        const val MAX_INNER_RADIUS_DP = 84
        const val MIN_RING_THICKNESS_DP = 44
        const val DEFAULT_INNER_RADIUS_DP = 48

        const val MIN_PIN_SIZE_DP = 36
        const val MAX_PIN_SIZE_DP = 76
        const val DEFAULT_PIN_SIZE_DP = 64

        private const val KEY_SLOTS = "slots"
        private const val KEY_SLOT_ACTION = "action"
        private const val KEY_SLOT_LABEL = "label"
        private const val KEY_BACKGROUND_COLOR = "backgroundColor"
        private const val KEY_HIGHLIGHT_COLOR = "highlightColor"
        private const val KEY_PANEL_ALPHA = "panelAlpha"
        private const val KEY_OUTER_RADIUS_DP = "outerRadiusDp"
        private const val KEY_INNER_RADIUS_DP = "innerRadiusDp"
        private const val KEY_USE_DYNAMIC_M3 = "useDynamicM3"
        private const val KEY_PIN_SIZE_DP = "pinSizeDp"

        fun defaultSlots(): List<PieSlot> {
            return listOf(
                PieSlot(GestureConfig.ACTION_BACK),
                PieSlot(GestureConfig.ACTION_HOME),
                PieSlot(GestureConfig.ACTION_RECENTS),
                PieSlot(GestureConfig.ACTION_LAST_APP),
                PieSlot(GestureConfig.ACTION_NOTIFICATIONS),
                PieSlot(GestureConfig.ACTION_SCREENSHOT),
            )
        }

        fun normalizeOpaqueRgb(color: Int): Int = OPAQUE_ALPHA_MASK or (color and RGB_MASK)

        fun fromJson(json: JSONObject?): PieMenuConfig {
            if (json == null) return PieMenuConfig()
            return try {
                val parsedSlots = parseSlots(json.optJSONArray(KEY_SLOTS))
                PieMenuConfig(
                    slots = parsedSlots ?: defaultSlots(),
                    backgroundColor = json.optSafeInt(KEY_BACKGROUND_COLOR, DEFAULT_BG_COLOR),
                    highlightColor = json.optSafeInt(KEY_HIGHLIGHT_COLOR, DEFAULT_HIGHLIGHT_COLOR),
                    panelAlpha = json.optSafeInt(KEY_PANEL_ALPHA, DEFAULT_PANEL_ALPHA),
                    outerRadiusDp = json.optSafeInt(KEY_OUTER_RADIUS_DP, DEFAULT_OUTER_RADIUS_DP),
                    innerRadiusDp = json.optSafeInt(KEY_INNER_RADIUS_DP, DEFAULT_INNER_RADIUS_DP),
                    useDynamicM3 = json.optSafeBoolean(KEY_USE_DYNAMIC_M3, DEFAULT_USE_DYNAMIC_M3),
                    pinSizeDp = json.optSafeInt(KEY_PIN_SIZE_DP, DEFAULT_PIN_SIZE_DP),
                ).sanitized()
            } catch (_: Throwable) {
                PieMenuConfig()
            }
        }

        fun fromJsonString(raw: String?): PieMenuConfig {
            if (raw.isNullOrBlank()) return PieMenuConfig()
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Throwable) {
                PieMenuConfig()
            }
        }

        private fun parseSlots(array: JSONArray?): List<PieSlot>? {
            if (array == null) return null
            val result = ArrayList<PieSlot>(array.length().coerceAtMost(MAX_SLOTS))
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val action = item.optSafeString(KEY_SLOT_ACTION, GestureConfig.ACTION_NONE)
                val label = item.optSafeString(KEY_SLOT_LABEL, "")
                result.add(PieSlot(action = action, label = label))
            }
            return result
        }
    }
}

enum class SubGestureDirection(
    val id: String,
) {
    UP("up"),
    DOWN("down"),
    INWARD("inward"),
    OUTWARD("outward"),
    ;

    companion object {
        fun fromId(id: String?): SubGestureDirection? = entries.firstOrNull { it.id == id }
    }
}

private fun sanitizeSubGestureSlotAction(action: String): String {
    return sanitizeSlotAction(
        action = action,
        allowPie = true,
        allowSubGesture = false,
    )
}

data class SubGestureDirections(
    val upAction: String = GestureConfig.ACTION_RECENTS,
    val downAction: String = GestureConfig.ACTION_NOTIFICATIONS,
    val inwardAction: String = GestureConfig.ACTION_HOME,
    val outwardAction: String = GestureConfig.ACTION_BACK,
) {
    fun actionFor(direction: SubGestureDirection): String {
        return when (direction) {
            SubGestureDirection.UP -> upAction
            SubGestureDirection.DOWN -> downAction
            SubGestureDirection.INWARD -> inwardAction
            SubGestureDirection.OUTWARD -> outwardAction
        }
    }

    fun withAction(
        direction: SubGestureDirection,
        action: String,
    ): SubGestureDirections {
        val cleanAction = sanitizeSubGestureSlotAction(action)
        return when (direction) {
            SubGestureDirection.UP -> copy(upAction = cleanAction)
            SubGestureDirection.DOWN -> copy(downAction = cleanAction)
            SubGestureDirection.INWARD -> copy(inwardAction = cleanAction)
            SubGestureDirection.OUTWARD -> copy(outwardAction = cleanAction)
        }
    }

    fun hasAnyAction(): Boolean {
        val clean = sanitized()
        return SubGestureDirection.entries.any { clean.actionFor(it) != GestureConfig.ACTION_NONE }
    }

    fun sanitized(): SubGestureDirections {
        return SubGestureDirections(
            upAction = sanitizeSubGestureSlotAction(upAction),
            downAction = sanitizeSubGestureSlotAction(downAction),
            inwardAction = sanitizeSubGestureSlotAction(inwardAction),
            outwardAction = sanitizeSubGestureSlotAction(outwardAction),
        )
    }

    fun toJson(): JSONObject {
        val clean = sanitized()
        return JSONObject()
            .put(KEY_UP_ACTION, clean.upAction)
            .put(KEY_DOWN_ACTION, clean.downAction)
            .put(KEY_INWARD_ACTION, clean.inwardAction)
            .put(KEY_OUTWARD_ACTION, clean.outwardAction)
    }

    companion object {
        private const val KEY_UP_ACTION = "upAction"
        private const val KEY_DOWN_ACTION = "downAction"
        private const val KEY_INWARD_ACTION = "inwardAction"
        private const val KEY_OUTWARD_ACTION = "outwardAction"

        fun fromJson(json: JSONObject?): SubGestureDirections {
            if (json == null) return SubGestureDirections()
            return SubGestureDirections(
                upAction = json.optSafeString(KEY_UP_ACTION, GestureConfig.ACTION_RECENTS),
                downAction = json.optSafeString(KEY_DOWN_ACTION, GestureConfig.ACTION_NOTIFICATIONS),
                inwardAction = json.optSafeString(KEY_INWARD_ACTION, GestureConfig.ACTION_HOME),
                outwardAction = json.optSafeString(KEY_OUTWARD_ACTION, GestureConfig.ACTION_BACK),
            ).sanitized()
        }
    }
}

data class SubGestureConfig(
    val upAction: String = GestureConfig.ACTION_RECENTS,
    val downAction: String = GestureConfig.ACTION_NOTIFICATIONS,
    val inwardAction: String = GestureConfig.ACTION_HOME,
    val outwardAction: String = GestureConfig.ACTION_BACK,
    val stepDistanceDp: Int = DEFAULT_STEP_DISTANCE_DP,
    val hudScalePercent: Int = DEFAULT_HUD_SCALE_PERCENT,
    val overrides: Map<String, SubGestureDirections> = emptyMap(),
) {
    fun actionFor(direction: SubGestureDirection): String {
        return when (direction) {
            SubGestureDirection.UP -> upAction
            SubGestureDirection.DOWN -> downAction
            SubGestureDirection.INWARD -> inwardAction
            SubGestureDirection.OUTWARD -> outwardAction
        }
    }

    fun defaultDirections(): SubGestureDirections {
        return SubGestureDirections(
            upAction = upAction,
            downAction = downAction,
            inwardAction = inwardAction,
            outwardAction = outwardAction,
        ).sanitized()
    }

    fun hasOverride(scopeKey: String): Boolean = overrides.containsKey(scopeKey)

    fun directionsForScope(scopeKey: String?): SubGestureDirections {
        if (scopeKey.isNullOrBlank() || scopeKey == SCOPE_GLOBAL) {
            return defaultDirections()
        }
        overrides[scopeKey]?.let { return it.sanitized() }
        val parentKey = parentScopeKey(scopeKey)
        if (parentKey != null) {
            overrides[parentKey]?.let { return it.sanitized() }
        }
        return defaultDirections()
    }

    fun withAction(
        direction: SubGestureDirection,
        action: String,
    ): SubGestureConfig {
        val cleanAction = sanitizeSubGestureSlotAction(action)
        return when (direction) {
            SubGestureDirection.UP -> copy(upAction = cleanAction)
            SubGestureDirection.DOWN -> copy(downAction = cleanAction)
            SubGestureDirection.INWARD -> copy(inwardAction = cleanAction)
            SubGestureDirection.OUTWARD -> copy(outwardAction = cleanAction)
        }
    }

    fun withScopeAction(
        scopeKey: String?,
        direction: SubGestureDirection,
        action: String,
    ): SubGestureConfig {
        if (scopeKey.isNullOrBlank() || scopeKey == SCOPE_GLOBAL) {
            return withAction(direction, action).sanitized()
        }
        if (scopeKey !in VALID_OVERRIDE_KEYS) return sanitized()
        val updated = directionsForScope(scopeKey).withAction(direction, action)
        return copy(overrides = overrides + (scopeKey to updated)).sanitized()
    }

    fun clearOverride(scopeKey: String): SubGestureConfig {
        if (!overrides.containsKey(scopeKey)) return this
        return copy(overrides = overrides - scopeKey).sanitized()
    }

    fun resolvedFor(
        edge: EdgeGestureDetector.Edge,
        zone: String,
    ): SubGestureConfig {
        val edgeName = edge.name.lowercase()
        val zoneKey = "${edgeName}_${zone.lowercase()}"
        val resolved =
            overrides[zoneKey]
                ?: if (edge == EdgeGestureDetector.Edge.LEFT || edge == EdgeGestureDetector.Edge.RIGHT) {
                    overrides[edgeName]
                } else {
                    null
                }
                ?: defaultDirections()
        val cleanDirs = resolved.sanitized()
        return SubGestureConfig(
            upAction = cleanDirs.upAction,
            downAction = cleanDirs.downAction,
            inwardAction = cleanDirs.inwardAction,
            outwardAction = cleanDirs.outwardAction,
            stepDistanceDp = stepDistanceDp,
            hudScalePercent = hudScalePercent,
            overrides = emptyMap(),
        ).sanitized()
    }

    fun hasAnyAction(): Boolean {
        val clean = sanitized()
        return SubGestureDirection.entries.any { clean.actionFor(it) != GestureConfig.ACTION_NONE }
    }

    fun sanitized(): SubGestureConfig {
        val cleanOverrides =
            LinkedHashMap<String, SubGestureDirections>().apply {
                overrides.forEach { (key, dirs) ->
                    if (key in VALID_OVERRIDE_KEYS) {
                        put(key, dirs.sanitized())
                    }
                }
            }
        return SubGestureConfig(
            upAction = sanitizeSubGestureSlotAction(upAction),
            downAction = sanitizeSubGestureSlotAction(downAction),
            inwardAction = sanitizeSubGestureSlotAction(inwardAction),
            outwardAction = sanitizeSubGestureSlotAction(outwardAction),
            stepDistanceDp = stepDistanceDp.coerceIn(MIN_STEP_DISTANCE_DP, MAX_STEP_DISTANCE_DP),
            hudScalePercent = hudScalePercent.coerceIn(MIN_HUD_SCALE_PERCENT, MAX_HUD_SCALE_PERCENT),
            overrides = cleanOverrides,
        )
    }

    fun toJson(): JSONObject {
        val clean = sanitized()
        val json =
            JSONObject()
                .put(KEY_UP_ACTION, clean.upAction)
                .put(KEY_DOWN_ACTION, clean.downAction)
                .put(KEY_INWARD_ACTION, clean.inwardAction)
                .put(KEY_OUTWARD_ACTION, clean.outwardAction)
                .put(KEY_STEP_DISTANCE_DP, clean.stepDistanceDp)
                .put(KEY_HUD_SCALE_PERCENT, clean.hudScalePercent)
        if (clean.overrides.isNotEmpty()) {
            val overridesJson = JSONObject()
            clean.overrides.forEach { (key, dirs) ->
                overridesJson.put(key, dirs.toJson())
            }
            json.put(KEY_OVERRIDES, overridesJson)
        }
        return json
    }

    fun toJsonString(): String = toJson().toString()

    companion object {
        const val MIN_STEP_DISTANCE_DP = 28
        const val MAX_STEP_DISTANCE_DP = 120
        const val DEFAULT_STEP_DISTANCE_DP = 44

        const val MIN_HUD_SCALE_PERCENT = 75
        const val MAX_HUD_SCALE_PERCENT = 145
        const val DEFAULT_HUD_SCALE_PERCENT = 100

        const val SCOPE_GLOBAL = "global"
        const val SCOPE_LEFT = "left"
        const val SCOPE_RIGHT = "right"

        val VALID_OVERRIDE_KEYS: Set<String> =
            setOf(
                SCOPE_LEFT,
                SCOPE_RIGHT,
                "left_top",
                "left_mid",
                "left_bottom",
                "right_top",
                "right_mid",
                "right_bottom",
                "bottom_left",
                "bottom_mid",
                "bottom_right",
            )

        private const val KEY_UP_ACTION = "upAction"
        private const val KEY_DOWN_ACTION = "downAction"
        private const val KEY_INWARD_ACTION = "inwardAction"
        private const val KEY_OUTWARD_ACTION = "outwardAction"
        private const val KEY_STEP_DISTANCE_DP = "stepDistanceDp"
        private const val KEY_HUD_SCALE_PERCENT = "hudScalePercent"
        private const val KEY_OVERRIDES = "overrides"

        fun zoneScopeKey(
            edge: String,
            zone: String,
        ): String = "${edge.lowercase()}_${zone.lowercase()}"

        fun parentScopeKey(scopeKey: String): String? {
            return when {
                scopeKey.startsWith("${SCOPE_LEFT}_") -> SCOPE_LEFT
                scopeKey.startsWith("${SCOPE_RIGHT}_") -> SCOPE_RIGHT
                else -> null
            }
        }

        fun fromJson(json: JSONObject?): SubGestureConfig {
            if (json == null) return SubGestureConfig()
            return try {
                val parsedOverrides = LinkedHashMap<String, SubGestureDirections>()
                val rawOverrides = json.optJSONObject(KEY_OVERRIDES)
                if (rawOverrides != null) {
                    val keys = rawOverrides.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key !in VALID_OVERRIDE_KEYS) continue
                        val item = rawOverrides.optJSONObject(key) ?: continue
                        parsedOverrides[key] = SubGestureDirections.fromJson(item)
                    }
                }
                SubGestureConfig(
                    upAction = json.optSafeString(KEY_UP_ACTION, GestureConfig.ACTION_RECENTS),
                    downAction =
                        json.optSafeString(KEY_DOWN_ACTION, GestureConfig.ACTION_NOTIFICATIONS),
                    inwardAction = json.optSafeString(KEY_INWARD_ACTION, GestureConfig.ACTION_HOME),
                    outwardAction = json.optSafeString(KEY_OUTWARD_ACTION, GestureConfig.ACTION_BACK),
                    stepDistanceDp = json.optSafeInt(KEY_STEP_DISTANCE_DP, DEFAULT_STEP_DISTANCE_DP),
                    hudScalePercent = json.optSafeInt(KEY_HUD_SCALE_PERCENT, DEFAULT_HUD_SCALE_PERCENT),
                    overrides = parsedOverrides,
                ).sanitized()
            } catch (_: Throwable) {
                SubGestureConfig()
            }
        }

        fun fromJsonString(raw: String?): SubGestureConfig {
            if (raw.isNullOrBlank()) return SubGestureConfig()
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Throwable) {
                SubGestureConfig()
            }
        }
    }
}

object PieGeometry {
    private const val SECTOR_SWEEP_DEG = 160f
    private const val ANGLE_TOLERANCE_DEG = 12f
    private const val FULL_CIRCLE_DEG = 360f
    private const val HALF_CIRCLE_DEG = 180f

    enum class PieAnchorSide {
        LEFT,
        RIGHT,
        BOTTOM,
    }

    fun sweepRangeFor(side: PieAnchorSide): Pair<Float, Float> {
        return when (side) {
            PieAnchorSide.LEFT -> -80f to SECTOR_SWEEP_DEG
            PieAnchorSide.RIGHT -> 100f to SECTOR_SWEEP_DEG
            PieAnchorSide.BOTTOM -> 190f to SECTOR_SWEEP_DEG
        }
    }

    fun clampAnchor(
        side: PieAnchorSide,
        rawX: Float,
        rawY: Float,
        screenWidth: Float,
        screenHeight: Float,
        outerRadiusPx: Float,
        edgeInsetPx: Float,
    ): Pair<Float, Float> {
        val safeWidth = if (screenWidth.isFinite() && screenWidth > 0f) screenWidth else 0f
        val safeHeight = if (screenHeight.isFinite() && screenHeight > 0f) screenHeight else 0f
        val safeOuter = if (outerRadiusPx.isFinite() && outerRadiusPx > 0f) outerRadiusPx else 0f
        val safeInset = if (edgeInsetPx.isFinite() && edgeInsetPx >= 0f) edgeInsetPx else 0f
        val safeRawX = if (rawX.isFinite()) rawX else safeWidth / 2f
        val safeRawY = if (rawY.isFinite()) rawY else safeHeight / 2f
        val safeMargin = safeOuter + safeInset

        return when (side) {
            PieAnchorSide.LEFT -> {
                val clampedX =
                    clampRange(
                        value = safeInset,
                        minValue = 0f,
                        maxValue = (safeWidth - safeOuter).coerceAtLeast(0f),
                        fallback = safeWidth / 2f,
                    )
                val clampedY =
                    clampRange(
                        value = safeRawY,
                        minValue = safeMargin,
                        maxValue = safeHeight - safeMargin,
                        fallback = safeHeight / 2f,
                    )
                clampedX to clampedY
            }

            PieAnchorSide.RIGHT -> {
                val clampedX =
                    clampRange(
                        value = safeWidth - safeInset,
                        minValue = safeOuter.coerceAtMost(safeWidth),
                        maxValue = safeWidth,
                        fallback = safeWidth / 2f,
                    )
                val clampedY =
                    clampRange(
                        value = safeRawY,
                        minValue = safeMargin,
                        maxValue = safeHeight - safeMargin,
                        fallback = safeHeight / 2f,
                    )
                clampedX to clampedY
            }

            PieAnchorSide.BOTTOM -> {
                val clampedX =
                    clampRange(
                        value = safeRawX,
                        minValue = safeMargin,
                        maxValue = safeWidth - safeMargin,
                        fallback = safeWidth / 2f,
                    )
                val clampedY =
                    clampRange(
                        value = safeHeight - safeInset,
                        minValue = safeOuter.coerceAtMost(safeHeight),
                        maxValue = safeHeight,
                        fallback = safeHeight / 2f,
                    )
                clampedX to clampedY
            }
        }
    }

    fun hitTestSlot(
        side: PieAnchorSide,
        anchorX: Float,
        anchorY: Float,
        touchX: Float,
        touchY: Float,
        innerRadiusPx: Float,
        maxRadiusPx: Float,
        slotCount: Int,
    ): Int {
        if (slotCount <= 0) return -1
        if (!anchorX.isFinite() || !anchorY.isFinite()) return -1
        if (!touchX.isFinite() || !touchY.isFinite()) return -1
        if (!innerRadiusPx.isFinite() || !maxRadiusPx.isFinite()) return -1

        val safeInner = innerRadiusPx.coerceAtLeast(0f)
        if (maxRadiusPx <= 0f || maxRadiusPx < safeInner) return -1

        val dx = touchX - anchorX
        val dy = touchY - anchorY
        val distance = hypot(dx, dy)
        if (!distance.isFinite() || distance == 0f) return -1
        if (distance < safeInner || distance > maxRadiusPx) return -1

        val (startDeg, sweepDeg) = sweepRangeFor(side)
        val halfSweep = sweepDeg / 2f
        val midDeg = startDeg + halfSweep
        val touchAngleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val signedFromMid = normalizeSignedAngleDeg(touchAngleDeg - midDeg)
        if (abs(signedFromMid) > halfSweep + ANGLE_TOLERANCE_DEG) return -1

        val offsetFromStart = (signedFromMid + halfSweep).coerceIn(0f, sweepDeg)
        val slotStep = sweepDeg / slotCount
        return (offsetFromStart / slotStep).toInt().coerceIn(0, slotCount - 1)
    }

    fun slotCenterAngleDeg(
        side: PieAnchorSide,
        index: Int,
        slotCount: Int,
    ): Float {
        val (startDeg, sweepDeg) = sweepRangeFor(side)
        if (slotCount <= 0) return startDeg + sweepDeg / 2f
        val safeIndex = index.coerceIn(0, slotCount - 1)
        val slotStep = sweepDeg / slotCount
        return startDeg + slotStep * (safeIndex + 0.5f)
    }

    private fun clampRange(
        value: Float,
        minValue: Float,
        maxValue: Float,
        fallback: Float,
    ): Float {
        if (minValue > maxValue) return fallback
        return value.coerceIn(minValue, maxValue)
    }

    private fun normalizeSignedAngleDeg(angleDeg: Float): Float {
        var normalized = angleDeg % FULL_CIRCLE_DEG
        if (normalized <= -HALF_CIRCLE_DEG) normalized += FULL_CIRCLE_DEG
        if (normalized > HALF_CIRCLE_DEG) normalized -= FULL_CIRCLE_DEG
        return normalized
    }
}

fun initialSubGestureDirectionFor(gesture: String?): SubGestureDirection? {
    return when (gesture) {
        GestureConfig.GESTURE_SWIPE_UP -> SubGestureDirection.UP
        GestureConfig.GESTURE_SWIPE_DOWN -> SubGestureDirection.DOWN
        GestureConfig.GESTURE_SWIPE_IN -> SubGestureDirection.INWARD
        else -> null
    }
}

class SubGestureTracker(
    val side: PieGeometry.PieAnchorSide,
    anchorX: Float,
    anchorY: Float,
    stepDistancePx: Float,
    val initialSwipeDirection: SubGestureDirection? = null,
) {
    val anchorX: Float = if (anchorX.isFinite()) anchorX else 0f
    val anchorY: Float = if (anchorY.isFinite()) anchorY else 0f
    val stepDistancePx: Float =
        if (stepDistancePx.isFinite() && stepDistancePx > 0f) stepDistancePx else MIN_STEP_PX

    var currentX: Float = this.anchorX
        private set

    var currentY: Float = this.anchorY
        private set

    var selectedDirection: SubGestureDirection? = null
        private set

    fun onMove(
        x: Float,
        y: Float,
    ): SubGestureDirection? {
        if (!x.isFinite() || !y.isFinite()) return selectedDirection
        currentX = x
        currentY = y

        val dx = x - anchorX
        val dy = y - anchorY
        val distance = hypot(dx, dy)
        if (!distance.isFinite()) return selectedDirection

        val releaseThreshold = stepDistancePx * HYSTERESIS_RELEASE_RATIO
        if (distance < releaseThreshold) {
            selectedDirection = null
            return null
        }
        if (distance < stepDistancePx) {
            return selectedDirection
        }

        val candidate = resolveDirectionWithDeadZone(dx, dy, selectedDirection) ?: return selectedDirection
        val requiredDistance =
            if (candidate == initialSwipeDirection && selectedDirection != candidate) {
                stepDistancePx * INITIAL_AXIS_DISTANCE_MULTIPLIER
            } else {
                stepDistancePx
            }
        if (distance >= requiredDistance) {
            selectedDirection = candidate
        }
        return selectedDirection
    }

    fun hasDirectionChanged(
        previous: SubGestureDirection?,
        next: SubGestureDirection?,
    ): Boolean = previous != next

    fun distanceFromAnchor(): Float = hypot(currentX - anchorX, currentY - anchorY)

    private fun resolveDirectionWithDeadZone(
        dx: Float,
        dy: Float,
        current: SubGestureDirection?,
    ): SubGestureDirection? {
        val absX = abs(dx)
        val absY = abs(dy)
        val ratio = if (current == null) ENTER_AXIS_RATIO else SWITCH_AXIS_RATIO
        val primaryCandidate =
            when {
                absY >= absX * ratio -> if (dy < 0f) SubGestureDirection.UP else SubGestureDirection.DOWN
                absX >= absY * ratio -> resolveHorizontal(dx)
                else -> null
            }
        if (primaryCandidate != null) return primaryCandidate
        if (current != null) {
            val keepsCurrentAxis =
                when (current) {
                    SubGestureDirection.UP -> dy < 0f && absY * SWITCH_AXIS_RATIO >= absX
                    SubGestureDirection.DOWN -> dy > 0f && absY * SWITCH_AXIS_RATIO >= absX
                    SubGestureDirection.INWARD -> resolveHorizontal(dx) == SubGestureDirection.INWARD && absX * SWITCH_AXIS_RATIO >= absY
                    SubGestureDirection.OUTWARD -> resolveHorizontal(dx) == SubGestureDirection.OUTWARD && absX * SWITCH_AXIS_RATIO >= absY
                }
            if (keepsCurrentAxis) return current
        }
        return null
    }

    private fun resolveHorizontal(dx: Float): SubGestureDirection {
        return when (side) {
            PieGeometry.PieAnchorSide.LEFT -> {
                if (dx > 0f) SubGestureDirection.INWARD else SubGestureDirection.OUTWARD
            }

            PieGeometry.PieAnchorSide.RIGHT -> {
                if (dx < 0f) SubGestureDirection.INWARD else SubGestureDirection.OUTWARD
            }

            PieGeometry.PieAnchorSide.BOTTOM -> {
                if (dx > 0f) SubGestureDirection.INWARD else SubGestureDirection.OUTWARD
            }
        }
    }

    companion object {
        const val HYSTERESIS_RELEASE_RATIO = 0.68f
        const val ENTER_AXIS_RATIO = 1.22f
        const val SWITCH_AXIS_RATIO = 1.45f
        const val INITIAL_AXIS_DISTANCE_MULTIPLIER = 1.28f
        const val ESCALATION_HOLD_MS = 110L
        private const val MIN_STEP_PX = 1f
    }
}

private fun JSONObject.optSafeString(
    key: String,
    default: String = "",
): String {
    if (!has(key) || isNull(key)) return default
    return opt(key) as? String ?: default
}

private fun JSONObject.optSafeInt(
    key: String,
    default: Int,
): Int {
    if (!has(key) || isNull(key)) return default
    return when (val value = opt(key)) {
        is Number -> value.toInt()
        else -> default
    }
}

private fun JSONObject.optSafeBoolean(
    key: String,
    default: Boolean,
): Boolean {
    if (!has(key) || isNull(key)) return default
    return when (val value = opt(key)) {
        is Boolean -> value
        else -> default
    }
}
