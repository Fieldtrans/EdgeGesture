package com.example.edgegesture.automation

import com.example.edgegesture.ui.utils.t
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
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
                KIND_FIND_CLICK -> t("找字点击", "Find & Tap")
                KIND_DISMISS_POPUP -> t("关闭弹窗", "Dismiss Popup")
                KIND_SWIPE_FEED -> t("刷视频循环", "Video Feed Loop")
                KIND_WAIT_TEXT -> t("校验文字", "Verify Text")
                KIND_GLOBAL_ACTION ->
                    when (targetText) {
                        "home" -> t("返回桌面", "Home")
                        "recents" -> t("最近任务", "Recents")
                        else -> t("系统返回", "Back")
                    }
                else ->
                    when {
                        points.isEmpty() -> t("等待", "Wait")
                        points.any { abs(it.x - points.first().x) > 0.015f || abs(it.y - points.first().y) > 0.015f } -> t("滑动", "Swipe")
                        durationMs >= 500 -> t("长按", "Long Press")
                        else -> t("点击", "Tap")
                    }
            }

    val summary: String
        get() =
            when (kind) {
                KIND_FIND_CLICK -> {
                    val optTag = if (optional) t(" · 可跳过", " · Optional") else ""
                    t("「$targetText」 · 最长 ${timeoutMs / 1000}s$optTag", "\"$targetText\" · max ${timeoutMs / 1000}s$optTag")
                }
                KIND_DISMISS_POPUP -> {
                    val kw = targetText.ifBlank { DEFAULT_POPUP_KEYWORDS }
                    t("检测「$kw」 · 最长 ${timeoutMs / 1000}s", "Match \"$kw\" · max ${timeoutMs / 1000}s")
                }
                KIND_SWIPE_FEED -> {
                    val dir = if (swipeUp) t("上滑", "Swipe up") else t("下滑", "Swipe down")
                    val popup = if (dismissPopups) t(" · 自动关弹窗", " · Auto-dismiss popups") else ""
                    t(
                        "$dir $repeatCount 次 · 间隔 ${minWaitMs / 1000}-${maxWaitMs / 1000}s$popup",
                        "$dir $repeatCount× · ${minWaitMs / 1000}–${maxWaitMs / 1000}s gap$popup",
                    )
                }
                KIND_WAIT_TEXT -> {
                    val optTag = if (optional) t(" · 仅记录", " · Log only") else t(" · 必检", " · Required")
                    t("检查「$targetText」 · 最长 ${timeoutMs / 1000}s$optTag", "Check \"$targetText\" · max ${timeoutMs / 1000}s$optTag")
                }
                KIND_GLOBAL_ACTION -> t("前置等待 $delayMs ms", "Wait $delayMs ms first")
                else ->
                    if (points.isEmpty()) {
                        t("等待 $delayMs ms", "Wait $delayMs ms")
                    } else {
                        t("前置等待 $delayMs ms · 操作 $durationMs ms", "Wait $delayMs ms · Gesture $durationMs ms")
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
            )

        fun fromJson(json: JSONObject): AutomationStep {
            val rawKind = json.optString("kind", KIND_TOUCH)
            val kind = if (rawKind.isBlank()) KIND_TOUCH else rawKind
            require(kind in VALID_KINDS) { t("不支持的步骤类型：$kind", "Unsupported step type: $kind") }

            val delay = json.getLong("delayMs")
            require(delay in 0..60_000) { t("等待时间需在 0–60 秒之间", "Delay must be between 0–60 seconds") }

            val raw = json.optJSONArray("points") ?: JSONArray()
            val points =
                if (kind == KIND_TOUCH) {
                    require(raw.length() <= 256) { t("单次触摸轨迹过长", "Touch path is too long") }
                    val parsed =
                        (0 until raw.length()).map {
                            val p = raw.getJSONArray(it)
                            TouchPoint(p.getDouble(0).toFloat(), p.getDouble(1).toFloat(), p.getLong(2))
                        }
                    require(parsed.isEmpty() || parsed.size >= 2) { t("触摸缺少抬起事件", "Touch gesture missing release event") }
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
            require(targetText.length <= 200) { t("关键词长度不能超过 200 字符", "Keywords cannot exceed 200 characters") }

            val timeoutMs = json.optLong("timeoutMs", 5_000L)
            require(timeoutMs in 500..60_000) { t("超时时间需在 0.5–60 秒之间", "Timeout must be between 0.5–60 seconds") }

            val optional = json.optBoolean("optional", false)
            val repeatCount = json.optInt("repeatCount", 1)
            require(repeatCount in 1..500) { t("循环次数需在 1–500 之间", "Repeat count must be between 1–500") }

            val minWaitMs = json.optLong("minWaitMs", 6_000L)
            val maxWaitMs = json.optLong("maxWaitMs", 14_000L)
            require(minWaitMs in 500..60_000) { t("最短停留需在 0.5–60 秒之间", "Min wait must be between 0.5–60 seconds") }
            require(maxWaitMs in minWaitMs..60_000) {
                t("最长停留需大于等于最短停留且不超过 60 秒", "Max wait must be >= min wait and <= 60 seconds")
            }

            val swipeUp = json.optBoolean("swipeUp", true)
            val dismissPopups = json.optBoolean("dismissPopups", true)

            when (kind) {
                KIND_FIND_CLICK, KIND_WAIT_TEXT ->
                    require(targetText.isNotBlank()) { t("请填写目标文字关键词", "Target text keywords are required") }
                KIND_GLOBAL_ACTION ->
                    require(targetText in VALID_GLOBAL_ACTIONS) { t("不支持的系统按键：$targetText", "Unsupported system key: $targetText") }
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
    val daysOfWeek: Int = ALL_DAYS_MASK,
    val catchUpOnUnlock: Boolean = true,
) {
    val hasTargetApp: Boolean
        get() = packageName.isNotBlank() && activityName.isNotBlank()

    val requiresAccessibility: Boolean
        get() = steps.any { it.requiresAccessibility }

    val hasRecordedTouches: Boolean
        get() = steps.any { it.kind == AutomationStep.KIND_TOUCH && it.points.isNotEmpty() }

    fun isScheduledOn(dayOfWeek: DayOfWeek): Boolean = (daysOfWeek and (1 shl (dayOfWeek.value - 1))) != 0

    fun scheduleSummary(): String {
        val time = "%02d:%02d".format(hour, minute)
        return when (daysOfWeek) {
            0 -> t("未选择日期 · $time", "No days · $time")
            ALL_DAYS_MASK -> t("每天 $time", "Daily $time")
            WEEKDAYS_MASK -> t("工作日 $time", "Weekdays $time")
            WEEKENDS_MASK -> t("周末 $time", "Weekends $time")
            else -> {
                val zhDays = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
                val enDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                val indices = (0..6).filter { (daysOfWeek and (1 shl it)) != 0 }
                t(
                    "${indices.joinToString("、") { zhDays[it] }} $time",
                    "${indices.joinToString(", ") { enDays[it] }} $time",
                )
            }
        }
    }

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
            .put("daysOfWeek", daysOfWeek)
            .put("catchUpOnUnlock", catchUpOnUnlock)

    fun toShareJsonString(): String =
        toJson().apply {
            remove("lastAttemptDay")
            put("schemaVersion", SHARE_SCHEMA_VERSION)
            put("app", SHARE_APP_TAG)
        }.toString(2)

    fun due(
        now: Instant,
        zone: ZoneId,
    ): Boolean {
        if (!enabled || steps.isEmpty() || daysOfWeek == 0) return false
        val local = now.atZone(zone)
        val today = local.toLocalDate()
        if (!isScheduledOn(today.dayOfWeek)) return false
        val scheduledToday = today.atTime(hour, minute).atZone(zone).toInstant()
        val scheduledMs = scheduledToday.toEpochMilli()
        val eligible =
            lastAttemptDay < today.toString() &&
                createdAt <= scheduledMs &&
                !now.isBefore(scheduledToday)
        if (!eligible) return false
        return catchUpOnUnlock || (now.toEpochMilli() - scheduledMs <= STRICT_WINDOW_MS)
    }

    fun isMissedWithoutCatchUp(
        now: Instant,
        zone: ZoneId,
    ): Boolean {
        if (!enabled || steps.isEmpty() || catchUpOnUnlock || daysOfWeek == 0) return false
        val today = now.atZone(zone).toLocalDate()
        if (!isScheduledOn(today.dayOfWeek)) return false
        val scheduledMs = today.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        return lastAttemptDay < today.toString() &&
            createdAt <= scheduledMs &&
            now.toEpochMilli() - scheduledMs > STRICT_WINDOW_MS
    }

    fun nextTrigger(
        now: Instant,
        zone: ZoneId,
    ): Long {
        if (daysOfWeek == 0) return Long.MAX_VALUE
        val local = now.atZone(zone)
        var day: LocalDate = maxOf(local.toLocalDate(), Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate())
        if (day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli() < createdAt) {
            day = day.plusDays(1)
        }
        if (lastAttemptDay.isNotEmpty() && lastAttemptDay >= day.toString()) {
            day = LocalDate.parse(lastAttemptDay).plusDays(1)
        }
        for (offset in 0..7) {
            val candidate = day.plusDays(offset.toLong())
            if (isScheduledOn(candidate.dayOfWeek)) {
                val at = candidate.atTime(hour, minute).atZone(zone).toInstant()
                return maxOf(now.toEpochMilli() + 1_000, at.toEpochMilli())
            }
        }
        return Long.MAX_VALUE
    }

    companion object {
        const val ALL_DAYS_MASK = 0b1111111
        const val WEEKDAYS_MASK = 0b0011111
        const val WEEKENDS_MASK = 0b1100000
        const val STRICT_WINDOW_MS = 15 * 60_000L
        const val ACTION_TRIGGER_AUTOMATION = "com.example.edgegesture.TRIGGER_AUTOMATION"
        const val EXTRA_AUTOMATION_TASK_ID = "automation_task_id"
        private const val SHARE_SCHEMA_VERSION = 1
        private const val SHARE_APP_TAG = "EdgeGestureTask"
        private const val MAX_SHARE_JSON_CHARS = 200_000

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
                            targetText = t("签到|立即签到|领金币|打卡", "Check in|Sign in|Claim|Reward"),
                            timeoutMs = 8_000,
                            optional = false,
                        ),
                        AutomationStep(
                            delayMs = 1_000,
                            kind = AutomationStep.KIND_WAIT_TEXT,
                            targetText = t("已签到|明日再来|签到成功|明天再来", "Checked in|Signed in|Come back tomorrow|Success"),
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

        fun fromShareJsonString(text: String): AutomationTask {
            val cleaned = text.removePrefix("\uFEFF").trim()
            require(cleaned.isNotEmpty()) { t("任务 JSON 内容为空", "Task JSON is empty") }
            require(cleaned.length <= MAX_SHARE_JSON_CHARS) {
                t("任务 JSON 内容过大", "Task JSON is too large")
            }
            val root =
                runCatching { JSONObject(cleaned) }.getOrElse {
                    throw IllegalArgumentException(t("JSON 格式无效：${it.message}", "Invalid JSON: ${it.message}"))
                }
            val taskJson =
                when {
                    root.optString("app") == SHARE_APP_TAG && root.has("steps") -> root
                    root.has("steps") -> root
                    root.optJSONArray("tasks")?.let { it.length() > 0 } == true ->
                        root.getJSONArray("tasks").optJSONObject(0)
                            ?: throw IllegalArgumentException(t("tasks 数组格式无效", "Invalid tasks array entry"))
                    else -> throw IllegalArgumentException(t("无法识别的任务 JSON 格式", "Unrecognized task JSON format"))
                }
            val candidate = JSONObject(taskJson.toString())
            if (!candidate.has("id")) candidate.put("id", UUID.randomUUID().toString())
            if (!candidate.has("createdAt")) candidate.put("createdAt", System.currentTimeMillis())
            val validated = fromJson(candidate)
            return validated.copy(
                id = UUID.randomUUID().toString(),
                enabled = false,
                lastAttemptDay = "",
                createdAt = System.currentTimeMillis(),
            )
        }

        fun fromJson(json: JSONObject): AutomationTask {
            require(json.toString().length <= 60_000) { t("单个任务轨迹过多，请缩短录制", "Task data too large; shorten the recording") }
            val raw = json.getJSONArray("steps")
            require(raw.length() <= 100) { t("最多保存 100 个步骤", "At most 100 steps allowed") }
            val repeatCount = json.optInt("repeatCount", 1)
            val jitterDp = json.optInt("jitterDp", 0)
            val daysOfWeek = json.optInt("daysOfWeek", ALL_DAYS_MASK)
            val catchUpOnUnlock = json.optBoolean("catchUpOnUnlock", true)
            require(repeatCount in 1..200) { t("任务循环次数需在 1–200 之间", "Task loop count must be between 1–200") }
            require(jitterDp in 0..24) { t("坐标抖动需在 0–24 dp 之间", "Coordinate jitter must be between 0–24 dp") }
            require(daysOfWeek in 0..ALL_DAYS_MASK) { t("星期设置无效", "Invalid weekday mask") }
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
                    daysOfWeek = daysOfWeek,
                    catchUpOnUnlock = catchUpOnUnlock,
                )
            require(task.id.length in 1..80 && task.name.isNotBlank() && task.name.length <= 80)
            require(
                (task.packageName.isEmpty() && task.activityName.isEmpty()) ||
                    (task.packageName.length in 3..200 && task.activityName.length in 1..300),
            )
            require(task.hour in 0..23 && task.minute in 0..59)
            require(task.lastAttemptDay.isEmpty() || runCatching { LocalDate.parse(task.lastAttemptDay) }.isSuccess)
            require(
                task.steps
                    .filter { it.kind == AutomationStep.KIND_TOUCH }
                    .sumOf { it.delayMs + it.durationMs } <= 600_000,
            ) { t("任务最长 10 分钟", "Task duration cannot exceed 10 minutes") }
            require(!task.hasRecordedTouches || (task.width > 0 && task.height > 0 && task.rotation in 0..3)) {
                t("录制步骤缺少屏幕尺寸信息", "Recorded steps missing screen size info")
            }
            return task
        }
    }
}
