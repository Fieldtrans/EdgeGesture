package com.example.edgegesture

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * User-defined Shell command preset executable via `sh -c` or `su -c` inside the EdgeGesture app process.
 */
data class ShellCommandPreset(
    val id: String,
    val name: String,
    val command: String,
    val useRoot: Boolean = false,
) {
    fun sanitized(): ShellCommandPreset? {
        val cleanId = sanitizeId(id) ?: return null
        val cleanCommand = command.trim().take(MAX_COMMAND_LENGTH)
        if (cleanCommand.isEmpty()) return null
        val cleanName =
            name.trim().take(MAX_NAME_LENGTH).ifEmpty {
                cleanCommand.lineSequence().firstOrNull()?.trim()?.take(MAX_NAME_LENGTH).orEmpty().ifEmpty { "Shell" }
            }
        return ShellCommandPreset(
            id = cleanId,
            name = cleanName,
            command = cleanCommand,
            useRoot = useRoot,
        )
    }

    fun toJson(): JSONObject {
        return JSONObject()
            .put(KEY_ID, id)
            .put(KEY_NAME, name)
            .put(KEY_COMMAND, command)
            .put(KEY_USE_ROOT, useRoot)
    }

    companion object {
        const val MAX_COMMANDS = 64
        const val MAX_ID_LENGTH = 64
        const val MAX_NAME_LENGTH = 36
        const val MAX_COMMAND_LENGTH = 2000

        private const val KEY_ID = "id"
        private const val KEY_NAME = "name"
        private const val KEY_COMMAND = "command"
        private const val KEY_USE_ROOT = "useRoot"

        fun newId(): String = "sh_${UUID.randomUUID().toString().replace("-", "").take(10)}"

        fun sanitizeId(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.length !in 1..MAX_ID_LENGTH) return null
            if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
            return trimmed
        }

        fun fromJson(
            json: JSONObject?,
            stripRoot: Boolean = false,
        ): ShellCommandPreset? {
            if (json == null) return null
            val rawId = json.optString(KEY_ID, "")
            val rawName = json.optString(KEY_NAME, "")
            val rawCommand = json.optString(KEY_COMMAND, "")
            val rawUseRoot = if (stripRoot) false else json.optBoolean(KEY_USE_ROOT, false)
            return ShellCommandPreset(
                id = rawId,
                name = rawName,
                command = rawCommand,
                useRoot = rawUseRoot,
            ).sanitized()
        }

        fun sanitizeList(commands: List<ShellCommandPreset>): List<ShellCommandPreset> {
            val seen = HashSet<String>()
            val result = ArrayList<ShellCommandPreset>(commands.size.coerceAtMost(MAX_COMMANDS))
            for (preset in commands) {
                val clean = preset.sanitized() ?: continue
                if (!seen.add(clean.id)) continue
                result.add(clean)
                if (result.size >= MAX_COMMANDS) break
            }
            return result
        }

        fun toJsonArray(commands: List<ShellCommandPreset>): JSONArray {
            val array = JSONArray()
            sanitizeList(commands).forEach { array.put(it.toJson()) }
            return array
        }

        fun toJsonString(commands: List<ShellCommandPreset>): String = toJsonArray(commands).toString()

        fun fromJsonArray(
            array: JSONArray?,
            stripRoot: Boolean = false,
        ): List<ShellCommandPreset> {
            if (array == null) return emptyList()
            val parsed = ArrayList<ShellCommandPreset>(array.length().coerceAtMost(MAX_COMMANDS))
            for (index in 0 until array.length()) {
                val item = fromJson(array.optJSONObject(index), stripRoot = stripRoot) ?: continue
                parsed.add(item)
            }
            return sanitizeList(parsed)
        }

        fun fromJsonString(
            raw: String?,
            stripRoot: Boolean = false,
        ): List<ShellCommandPreset> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                fromJsonArray(JSONArray(raw), stripRoot = stripRoot)
            }.getOrDefault(emptyList())
        }

        fun toNameMapJson(commands: List<ShellCommandPreset>): String {
            val obj = JSONObject()
            sanitizeList(commands).forEach { preset ->
                obj.put(preset.id, preset.name)
            }
            return obj.toString()
        }

        fun parseNameMapJson(raw: String?): Map<String, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                val result = LinkedHashMap<String, String>(obj.length().coerceAtMost(MAX_COMMANDS))
                val keys = obj.keys()
                while (keys.hasNext() && result.size < MAX_COMMANDS) {
                    val rawKey = keys.next()
                    val cleanId = sanitizeId(rawKey) ?: continue
                    val name = obj.optString(rawKey, "").trim().take(MAX_NAME_LENGTH)
                    if (name.isNotEmpty()) {
                        result[cleanId] = name
                    }
                }
                result
            }.getOrDefault(emptyMap())
        }
    }
}
