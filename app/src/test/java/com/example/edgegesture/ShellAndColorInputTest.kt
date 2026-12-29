package com.example.edgegesture

import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.formatHexRgb
import com.example.edgegesture.ui.components.parseHexRgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellAndColorInputTest {
    @Test
    fun shellCommandPresetSanitizesAndRoundTripsJson() {
        val list =
            listOf(
                ShellCommandPreset(id = "cmd_wifi", name = "  Toggle Wi-Fi  ", command = "  svc wifi disable  ", useRoot = true),
                ShellCommandPreset(id = "cmd_wifi", name = "Duplicate ID", command = "echo dup", useRoot = false),
                ShellCommandPreset(id = "bad id", name = "Spaces", command = "echo bad", useRoot = false),
                ShellCommandPreset(id = "cmd_empty", name = "Empty", command = "   ", useRoot = false),
                ShellCommandPreset(id = "cmd_noname", name = "", command = "echo hello\necho world", useRoot = false),
            )
        val json = ShellCommandPreset.toJsonString(list)
        val restored = ShellCommandPreset.fromJsonString(json)
        assertEquals(2, restored.size)
        assertEquals("cmd_wifi", restored[0].id)
        assertEquals("Toggle Wi-Fi", restored[0].name)
        assertEquals("svc wifi disable", restored[0].command)
        assertTrue(restored[0].useRoot)
        assertEquals("cmd_noname", restored[1].id)
        assertEquals("echo hello", restored[1].name)
        assertFalse(restored[1].useRoot)

        val stripped = ShellCommandPreset.fromJsonString(json, stripRoot = true)
        assertEquals(2, stripped.size)
        assertFalse(stripped[0].useRoot)
    }

    @Test
    fun shellActionAllowedAcrossEdgesPieAndSubGestureAndStripsRootOnSettingsImport() {
        val action = GestureConfig.shellCommandAction("cmd_1")
        assertTrue(GestureConfig.isShellCommandAction(action))
        assertEquals("cmd_1", GestureConfig.extractShellCommandId(action))
        assertFalse(GestureConfig.isShellCommandAction("shell:"))
        assertFalse(GestureConfig.isShellCommandAction("shell:bad id"))

        assertEquals(action, GestureConfig.sanitizeAction(GestureConfig.GESTURE_SWIPE_UP, action))
        assertEquals(action, GestureConfig.sanitizeAction(GestureConfig.GESTURE_DOUBLE_CLICK, action))
        assertEquals(action, GestureConfig.sanitizeAction(GestureConfig.GESTURE_LONG_PRESS, action))
        assertEquals(action, sanitizeSlotAction(action, allowPie = false, allowSubGesture = false))

        val base = SettingsState.default()
        val key = GestureConfig.actionKey("right", GestureConfig.GESTURE_DOUBLE_CLICK)
        val updated =
            base.copy(
                actionByKey = base.actionByKey + (key to action),
                shellCommands =
                    listOf(
                        ShellCommandPreset(id = "cmd_1", name = "Reboot UI", command = "killall com.android.systemui", useRoot = true),
                    ),
            )
        val imported = SettingsState.fromJsonString(updated.toJsonString())
        assertEquals(action, imported.actionByKey[key])
        assertEquals(1, imported.shellCommands.size)
        assertEquals("cmd_1", imported.shellCommands[0].id)
        // Security invariant: imported JSON backups never silently enable su
        assertFalse(imported.shellCommands[0].useRoot)
    }

    @Test
    fun hexColorParsingAndFormattingHandleValidAndInvalidInputs() {
        assertEquals("#146C43", formatHexRgb(0x14, 0x6C, 0x43))
        assertEquals("#00FF00", formatHexRgb(-5, 300, 0))

        assertEquals(Triple(0x14, 0x6C, 0x43), parseHexRgb("#146C43"))
        assertEquals(Triple(0x14, 0x6C, 0x43), parseHexRgb("146c43"))
        assertEquals(Triple(0x14, 0x6C, 0x43), parseHexRgb("  #FF146C43  "))
        assertNull(parseHexRgb(""))
        assertNull(parseHexRgb("#146"))
        assertNull(parseHexRgb("#146C4"))
        assertNull(parseHexRgb("#GGGGGG"))
        assertNull(parseHexRgb("#146C43999"))
    }

    @Test
    fun shellCommandNameMapRoundTripsAndResolvesLiveRuntimeLabel() {
        val commands =
            listOf(
                ShellCommandPreset(id = "tpl_wifi", name = "切换 Wi-Fi", command = "svc wifi enable", useRoot = true),
                ShellCommandPreset(id = "cmd_sysui", name = "重启桌面", command = "pkill -f com.android.systemui", useRoot = true),
            )
        val namesJson = ShellCommandPreset.toNameMapJson(commands)
        // Name map only contains id -> name, never raw shell scripts
        assertFalse(namesJson.contains("svc wifi"))
        assertFalse(namesJson.contains("pkill"))

        val parsed = ShellCommandPreset.parseNameMapJson(namesJson)
        assertEquals(mapOf("tpl_wifi" to "切换 Wi-Fi", "cmd_sysui" to "重启桌面"), parsed)

        RuntimeGestureConfig.shellCommandNames = parsed
        assertEquals("切换 Wi-Fi", RuntimeGestureConfig.shellCommandNameFor("tpl_wifi"))
        assertEquals("重启桌面", RuntimeGestureConfig.shellCommandNameFor("cmd_sysui"))
        assertNull(RuntimeGestureConfig.shellCommandNameFor("missing"))
        RuntimeGestureConfig.shellCommandNames = emptyMap()
    }
}
