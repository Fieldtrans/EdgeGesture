package com.example.edgegesture.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RollingLogStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun rotatesToBackupWhenActiveFileExceedsLimit() {
        val dir = tempFolder.newFolder("logs_rotate")
        val store = RollingLogStore(logDir = dir, maxFileBytes = 220L, maxMemoryLines = 100)

        for (i in 1..12) {
            val line =
                LogRecord(
                    timestampText = "2026-12-26 01:00:00.${i.toString().padStart(3, '0')}",
                    level = LogLevel.INFO,
                    source = LogSource.HOOK,
                    category = "Config",
                    message = "entry=$i payload=abcdefghijklmnopqrstuvwxyz",
                ).formatLine()
            store.appendNow(line)
        }

        val activeFile = File(dir, RollingLogStore.ACTIVE_FILE_NAME)
        val backupFile = File(dir, RollingLogStore.BACKUP_FILE_NAME)
        assertTrue(activeFile.exists())
        assertTrue(backupFile.exists())
        assertTrue(activeFile.length() <= 220L)

        val records = store.readRecords(maxRecords = 20)
        assertTrue(records.size >= 4)
        assertEquals("entry=12 payload=abcdefghijklmnopqrstuvwxyz", records.last().message)
    }

    @Test
    fun parsesMultiLineEntriesAndLevelsAcrossBackupAndActive() {
        val dir = tempFolder.newFolder("logs_multiline")
        val store = RollingLogStore(logDir = dir, maxFileBytes = 1024L, maxMemoryLines = 100)

        store.appendNow(
            LogRecord(
                timestampText = "2026-12-26 01:01:00.100",
                level = LogLevel.INFO,
                source = LogSource.APP,
                category = "App",
                message = "MainActivity started",
            ).formatLine(),
        )
        store.appendNow(
            LogRecord(
                timestampText = "2026-12-26 01:01:01.200",
                level = LogLevel.ERROR,
                source = LogSource.CRASH,
                category = "Crash",
                message = "Uncaught exception\njava.lang.IllegalStateException: boom\nat com.example.edgegesture.Test",
            ).formatLine(),
        )

        val records = store.readRecords(maxRecords = 10)
        assertEquals(2, records.size)
        assertEquals(LogLevel.INFO, records[0].level)
        assertEquals(LogSource.APP, records[0].source)
        assertEquals("App", records[0].category)
        assertEquals(LogLevel.ERROR, records[1].level)
        assertEquals(LogSource.CRASH, records[1].source)
        assertEquals("Crash", records[1].category)
        assertTrue(records[1].message.contains("IllegalStateException: boom"))
        assertTrue(records[1].message.contains("at com.example.edgegesture.Test"))
    }

    @Test
    fun clearRemovesDiskFilesAndMemoryBuffer() {
        val dir = tempFolder.newFolder("logs_clear")
        val store = RollingLogStore(logDir = dir, maxFileBytes = 1024L, maxMemoryLines = 100)

        store.appendAsync("2026-12-26 01:02:00.001 W/A11Y [Overlay] paused")
        store.flushPending()
        assertEquals(1, store.readRecords().size)

        store.clear()

        assertFalse(File(dir, RollingLogStore.ACTIVE_FILE_NAME).exists())
        assertFalse(File(dir, RollingLogStore.BACKUP_FILE_NAME).exists())
        assertTrue(store.readRecords().isEmpty())
    }
}
