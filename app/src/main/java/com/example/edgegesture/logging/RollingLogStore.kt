package com.example.edgegesture.logging

import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RollingLogStore(
    private val logDir: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxMemoryLines: Int = DEFAULT_MAX_MEMORY_LINES,
) {
    private val activeFile = File(logDir, ACTIVE_FILE_NAME)
    private val backupFile = File(logDir, BACKUP_FILE_NAME)
    private val fileLock = Any()
    private val memoryLock = Any()
    private val memoryLines = ArrayDeque<String>()

    private val writerExecutor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "EdgeGestureLogWriter").apply { isDaemon = true }
        }

    fun appendAsync(formattedEntry: String) {
        addToMemory(formattedEntry)
        runCatching {
            writerExecutor.execute {
                runCatching { writeBatchLocked(listOf(formattedEntry)) }
            }
        }
    }

    fun appendBatchAsync(entries: List<String>) {
        if (entries.isEmpty()) return
        for (entry in entries) {
            addToMemory(entry)
        }
        val snapshot = entries.toList()
        runCatching {
            writerExecutor.execute {
                runCatching { writeBatchLocked(snapshot) }
            }
        }
    }

    fun appendNow(formattedEntry: String) {
        addToMemory(formattedEntry)
        runCatching {
            synchronized(fileLock) {
                writeBatchLocked(listOf(formattedEntry))
            }
        }
    }

    fun flushPending(timeoutMs: Long = 800L) {
        val latch = CountDownLatch(1)
        val submitted =
            runCatching {
                writerExecutor.execute { latch.countDown() }
                true
            }.getOrDefault(false)
        if (submitted) {
            runCatching { latch.await(timeoutMs, TimeUnit.MILLISECONDS) }
        }
    }

    fun readRecentLines(maxLines: Int = 400): List<String> {
        if (maxLines <= 0) return emptyList()
        flushPending()
        val fromDisk =
            runCatching {
                synchronized(fileLock) {
                    val combined = ArrayList<String>()
                    if (backupFile.exists()) {
                        combined.addAll(backupFile.readLines(Charsets.UTF_8))
                    }
                    if (activeFile.exists()) {
                        combined.addAll(activeFile.readLines(Charsets.UTF_8))
                    }
                    if (combined.size > maxLines) {
                        combined.subList(combined.size - maxLines, combined.size).toList()
                    } else {
                        combined
                    }
                }
            }.getOrNull().orEmpty()
        if (fromDisk.isNotEmpty()) {
            return fromDisk
        }
        return synchronized(memoryLock) {
            if (memoryLines.size > maxLines) {
                memoryLines.toList().takeLast(maxLines)
            } else {
                memoryLines.toList()
            }
        }
    }

    fun readRecords(maxRecords: Int = 300): List<LogRecord> {
        if (maxRecords <= 0) return emptyList()
        return parseLogLines(readRecentLines(maxRecords * 4)).takeLast(maxRecords)
    }

    fun clear() {
        flushPending()
        synchronized(memoryLock) {
            memoryLines.clear()
        }
        synchronized(fileLock) {
            runCatching { if (activeFile.exists()) activeFile.delete() }
            runCatching { if (backupFile.exists()) backupFile.delete() }
        }
    }

    private fun addToMemory(formattedEntry: String) {
        val split = formattedEntry.replace("\r\n", "\n").split('\n')
        synchronized(memoryLock) {
            for (line in split) {
                if (memoryLines.size >= maxMemoryLines) {
                    memoryLines.removeFirst()
                }
                memoryLines.addLast(line)
            }
        }
    }

    private fun writeBatchLocked(entries: List<String>) {
        synchronized(fileLock) {
            if (!logDir.exists()) {
                logDir.mkdirs()
            }
            for (entry in entries) {
                val payload = (entry.trimEnd('\n') + "\n").toByteArray(Charsets.UTF_8)
                if (activeFile.exists() && activeFile.length() + payload.size > maxFileBytes) {
                    rotateLocked()
                }
                FileOutputStream(activeFile, true).use { output ->
                    output.write(payload)
                }
            }
        }
    }

    private fun rotateLocked() {
        if (backupFile.exists()) {
            backupFile.delete()
        }
        val renamed = activeFile.renameTo(backupFile)
        if (!renamed && activeFile.exists()) {
            runCatching { FileOutputStream(activeFile, false).use {} }
        }
    }

    companion object {
        const val ACTIVE_FILE_NAME = "edgegesture.log"
        const val BACKUP_FILE_NAME = "edgegesture.log.1"
        const val DEFAULT_MAX_FILE_BYTES = 256L * 1024L
        const val DEFAULT_MAX_MEMORY_LINES = 500
    }
}
