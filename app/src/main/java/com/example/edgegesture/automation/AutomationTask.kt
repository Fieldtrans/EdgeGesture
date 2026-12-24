package com.example.edgegesture.automation

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs

data class TouchPoint(val x: Float, val y: Float, val timeMs: Long)

data class AutomationStep(
    val delayMs: Long = 800,
    val points: List<TouchPoint> = emptyList(),
    val kind: String = KIND_TOUCH,
    val targetText: String = "",
    val timeoutMs: Long = 5_000,
    val optional: Boolean = false,
    val repeatCount: Int = 1,
    val minWaitMs: Long = 6_000,
    val maxWaitMs: Long = 14_000,
    val swipeUp: Boolean = true,
    val dismissPopups: Boolean = true,
) {
    val durationMs: Long get() = points.lastOrNull()?.timeMs ?: 0

    val requiresAccessibility: Boolean
        get() =
            kind in ACCESSIBILITY_REQUIRED_KINDS ||
                (kind == KIND_SWIPE_FEED && dismissPopups)

    val label: String
        get() =
            when (kind) {
                KIND_FIND_CLICK -> "找字点击"
                KIND_DISMISS_POPUP -> "关闭弹窗"
                KIND_SWIPE_FEED -> "刷视频循环"
                KIND_WAIT_TEXT -> "校验文字"
                KIND_GLOBAL_ACTION ->
                    when (targetText) {
                        "home" -> "返回桌面"
                        "recents" -> "最近任务"
                        else -> "系统返回"
                    }
                else ->
                    when {
                        points.isEmpty() -> "等待"
                        points.any { abs(it.x - points.first().x) > 0.015f || abs(it.y - points.first().y) > 0.015f } -> "滑动"
                        durationMs >= 500 -> "长按"
                        else -> "点击"
                    }
            }

    val summary: String
        get() =
            when (kind) {
                KIND_FIND_CLICK -> {
                    val optTag = if (optional) " · 可跳过" else ""
                    "「$targetText」 · 最长 ${timeoutMs / 1000}s$optTag"
                }
                KIND_DISMISS_POPUP -> {
                    val kw = targetText.ifBlank { DEFAULT_POPUP_KEYWORDS }
                    "检测「$kw」 · 最长 ${timeoutMs / 1000}s"
                }
                KIND_SWIPE_FEED -> {
                    val dir = if (swipeUp) "上滑" else "下滑"
                    val popup = if (dismissPopups) " · 自动关弹窗" else ""
                    "$dir $repeatCount 次 · 间隔 ${minWaitMs / 1000}-${maxWaitMs / 1000}s$popup"
                }
                KIND_WAIT_TEXT -> {
                    val optTag = if (optional) " · 仅记录" else " · 必检"
                    "检查「$targetText」 · 最长 ${timeoutMs / 1000}s$optTag"
                }
                KIND_GLOBAL_ACTION -> "前置等待 $delayMs ms"
                else ->
                    if (points.isEmpty()) {
                        "等待 $delayMs ms"
                    } else {
                        "前置等待 $delayMs ms · 操作 $durationMs ms"
                    }
            }

    fun toJson(): JSONObject =
        JSONObject()
            .put("delayMs", delayMs)
            .put(
                "points",
                JSONArray().apply {
                    points.forEach { put(JSONArray().put(it.x).put(it.y).put(it.timeMs)) }
                },
            ).also { obj ->
                if (kind != KIND_TOUCH) {
                    obj.put("kind", kind)
                        .put("targetText", targetText)
                        .put("timeoutMs", timeoutMs)
                        .put("optional", optional)
                        .put("repeatCount", repeatCount)
                        .put("minWaitMs", minWaitMs)
                        .put("maxWaitMs", maxWaitMs)
                        .put("swipeUp", swipeUp)
                        .put("dismissPopups", dismissPopups)
                }
            }

    companion object {
        const val KIND_TOUCH = "touch"
        const val KIND_FIND_CLICK = "find_click"
        const val KIND_DISMISS_POPUP = "dismiss_popup"
        const val KIND_SWIPE_FEED = "swipe_feed"
        const val KIND_WAIT_TEXT = "wait_text"
        const val KIND_GLOBAL_ACTION = "global_action"
        const val DEFAULT_POPUP_KEYWORDS = "跳过|关闭|我知道了|暂不|以后再说|残忍离开"

        val VALID_KINDS =
            setOf(
                KIND_TOUCH,
                KIND_FIND_CLICK,
                KIND_DISMISS_POPUP,
                KIND_SWIPE_FEED,
                KIND_WAIT_TEXT,
                KIND_GLOBAL_ACTION,
            )

        val VALID_GLOBAL_ACTIONS = setOf("back", "home", "recents")

        private val ACCESSIBILITY_REQUIRED_KINDS =
            setOf(
                KIND_FIND_CLICK,
                KIND_DISMISS_POPUP,
                KIND_WAIT_TEXT,
                KIND_GLOBAL_ACTION,
            )

        fun fromJson(json: JSONObject): AutomationStep {
            val rawKind = json.optString("kind", KIND_TOUCH)
            val kind = if (rawKind.isBlank()) KIND_TOUCH else rawKind
            require(kind in VALID_KINDS) { "不支持的步骤类型：$kind" }

            val delay = json.getLong("delayMs")
            require(delay in 0..60_000) { "等待时间需在 0–60 秒之间" }

            val raw = json.optJSONArray("points") ?: JSONArray()
            val points =
                if (kind == KIND_TOUCH) {
                    require(raw.length() <= 256) { "单次触摸轨迹过长" }
                    val parsed =
                        (0 until raw.length()).map {
                            val p = raw.getJSONArray(it)
                            TouchPoint(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getLong(2))
                        }
                    require(parsed.isEmpty() || parsed.size >= 2) { "触摸缺少抬起事件" }
                    require(
                        parsed.all {
                            it.x.isFinite() && it.y.isFinite() &&
                                it.x in 0f..1f && it.y in 0f..1f &&
                                it.timeMs in 0..30_000
                        },
                    )
                    require(parsed.isEmpty() || parsed.first().timeMs == 0L)
                    require(parsed.zipWithNext().all { (a, b) -> b.timeMs >= a.timeMs })
                    parsed
                } else {
                    emptyList()
                }

            val targetText = json.optString("targetText", "")
            require(targetText.length <= 200) { "关键词长度不能超过 200 字符" }

            val timeoutMs = json.optLong("timeoutMs", 5_000L)
            require(timeoutMs in 500..60_000) { "超时时间需在 0.5–60 秒之间" }

            val optional = json.optBoolean("optional", false)
            val repeatCount = json.optInt("repeatCount", 1)
            require(repeatCount in 1..500) { "循环次数需在 1–500 之间" }

            val minWaitMs = json.optLong("minWaitMs", 6_000L)
            val maxWaitMs = json.optLong("maxWaitMs", 14_000L)
            require(minWaitMs in 500..60_000) { "最短停留需在 0.5–60 秒之间" }
            require(maxWaitMs in minWaitMs..60_000) { "最长停留需大于等于最短停留且不超过 60 秒" }

            val swipeUp = json.optBoolean("swipeUp", true)
            val dismissPopups = json.optBoolean("dismissPopups", true)

            when (kind) {
                KIND_FIND_CLICK, KIND_WAIT_TEXT ->
                    require(targetText.isNotBlank()) { "请填写目标文字关键词" }
                KIND_GLOBAL_ACTION ->
                    require(targetText in VALID_GLOBAL_ACTIONS) { "不支持的系统按键：$targetText" }
            }

            return AutomationStep(
                delayMs = delay,
                points = points,
                kind = kind,
                targetText = targetText,
                timeoutMs = timeoutMs,
                optional = optional,
                repeatCount = repeatCount,
                minWaitMs = minWaitMs,
                maxWaitMs = maxWaitMs,
                swipeUp = swipeUp,
                dismissPopups = dismissPopups,
            )
        }
    }
}

data class AutomationTask(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val packageName: String,
    val activityName: String,
    val enabled: Boolean = false,
    val hour: Int = 8,
    val minute: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val rotation: Int = 0,
    val steps: List<AutomationStep> = emptyList(),
    val lastAttemptDay: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val repeatCount: Int = 1,
    val jitterDp: Int = 0,
) {
    val requiresAccessibility: Boolean
        get() = steps.any { it.requiresAccessibility }

    val hasRecordedTouches: Boolean
        get() = steps.any { it.kind == AutomationStep.KIND_TOUCH && it.points.isNotEmpty() }

    fun toJson(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("package", packageName)
            .put("activity", activityName)
            .put("enabled", enabled)
            .put("hour", hour)
            .put("minute", minute)
            .put("width", width)
            .put("height", height)
            .put("rotation", rotation)
            .put("steps", JSONArray().apply { steps.forEach { put(it.toJson()) } })
            .put("lastAttemptDay", lastAttemptDay)
            .put("createdAt", createdAt)
            .put("repeatCount", repeatCount)
            .put("jitterDp", jitterDp)

    fun due(
        now: Instant,
        zone: ZoneId,
    ): Boolean {
        if (!enabled || steps.isEmpty()) return false
        val local = now.atZone(zone)
        val today = local.toLocalDate()
        val scheduledToday = today.atTime(hour, minute).atZone(zone).toInstant()
        return lastAttemptDay < today.toString() &&
            createdAt <= scheduledToday.toEpochMilli() &&
            !now.isBefore(scheduledToday)
    }

    fun nextTrigger(
        now: Instant,
        zone: ZoneId,
    ): Long {
        val local = now.atZone(zone)
        var day: LocalDate = maxOf(local.toLocalDate(), Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate())
        if (day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli() < createdAt) {
            day = day.plusDays(1)
        }
        if (lastAttemptDay.isNotEmpty() && lastAttemptDay >= day.toString()) {
            day = LocalDate.parse(lastAttemptDay).plusDays(1)
        }
        val at = day.atTime(hour, minute).atZone(zone).toInstant()
        return maxOf(now.toEpochMilli() + 1_000, at.toEpochMilli())
    }

    companion object {
        fun checkInTemplate(
            name: String,
            packageName: String,
            activityName: String,
        ): AutomationTask =
            AutomationTask(
                name = name,
                packageName = packageName,
                activityName = activityName,
                steps =
                    listOf(
                        AutomationStep(
                            delayMs = 1_200,
                            kind = AutomationStep.KIND_DISMISS_POPUP,
                            targetText = AutomationStep.DEFAULT_POPUP_KEYWORDS,
                            timeoutMs = 3_000,
                            optional = true,
                        ),
                        AutomationStep(
                            delayMs = 600,
                            kind = AutomationStep.KIND_FIND_CLICK,
                            targetText = "签到|立即签到|领金币|打卡",
                            timeoutMs = 8_000,
                            optional = false,
                        ),
                        AutomationStep(
                            delayMs = 1_000,
                            kind = AutomationStep.KIND_WAIT_TEXT,
                            targetText = "已签到|明日再来|签到成功|明天再来",
                            timeoutMs = 6_000,
                            optional = true,
                        ),
                    ),
            )

        fun videoFeedTemplate(
            name: String,
            packageName: String,
            activityName: String,
        ): AutomationTask =
            AutomationTask(
                name = name,
                packageName = packageName,
                activityName = activityName,
                steps =
                    listOf(
                        AutomationStep(
                            delayMs = 1_200,
                            kind = AutomationStep.KIND_DISMISS_POPUP,
                            targetText = AutomationStep.DEFAULT_POPUP_KEYWORDS,
                            timeoutMs = 3_000,
                            optional = true,
                        ),
                        AutomationStep(
                            delayMs = 500,
                            kind = AutomationStep.KIND_SWIPE_FEED,
                            repeatCount = 30,
                            minWaitMs = 6_000,
                            maxWaitMs = 14_000,
                            swipeUp = true,
                            dismissPopups = true,
                        ),
                        AutomationStep(
                            delayMs = 600,
                            kind = AutomationStep.KIND_GLOBAL_ACTION,
                            targetText = "home",
                        ),
                    ),
            )

        fun fromJson(json: JSONObject): AutomationTask {
            require(json.toString().length <= 60_000) { "单个任务轨迹过多，请缩短录制" }
            val raw = json.getJSONArray("steps")
            require(raw.length() <= 100) { "最多保存 100 个步骤" }
            val repeatCount = json.optInt("repeatCount", 1)
            val jitterDp = json.optInt("jitterDp", 0)
            require(repeatCount in 1..200) { "任务循环次数需在 1–200 之间" }
            require(jitterDp in 0..24) { "坐标抖动需在 0–24 dp 之间" }
            val task =
                AutomationTask(
                    id = json.getString("id"),
                    name = json.getString("name"),
                    packageName = json.getString("package"),
                    activityName = json.getString("activity"),
                    enabled = json.optBoolean("enabled"),
                    hour = json.optInt("hour", 8),
                    minute = json.optInt("minute", 0),
                    width = json.optInt("width"),
                    height = json.optInt("height"),
                    rotation = json.optInt("rotation"),
                    steps = (0 until raw.length()).map { AutomationStep.fromJson(raw.getJSONObject(it)) },
                    lastAttemptDay = json.optString("lastAttemptDay"),
                    createdAt = json.getLong("createdAt"),
                    repeatCount = repeatCount,
                    jitterDp = jitterDp,
                )
            require(task.id.length in 1..80 && task.name.isNotBlank() && task.name.length <= 80)
            require(task.packageName.length in 3..200 && task.activityName.length in 1..300)
            require(task.hour in 0..23 && task.minute in 0..59)
            require(task.lastAttemptDay.isEmpty() || runCatching { LocalDate.parse(task.lastAttemptDay) }.isSuccess)
            require(
                task.steps
                    .filter { it.kind == AutomationStep.KIND_TOUCH }
                    .sumOf { it.delayMs + it.durationMs } <= 600_000,
            ) { "任务最长 10 分钟" }
            require(!task.hasRecordedTouches || (task.width > 0 && task.height > 0 && task.rotation in 0..3)) {
                "录制步骤缺少屏幕尺寸信息"
            }
            return task
        }
    }
}
