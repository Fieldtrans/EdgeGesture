package com.example.edgegesture

import android.content.Context
import com.example.edgegesture.logging.AppLogger
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class ShellExecutionResult(
    val exitCode: Int,
    val output: String,
    val timedOut: Boolean = false,
    val error: String? = null,
) {
    val isSuccess: Boolean
        get() = !timedOut && error == null && exitCode == 0
}

/**
 * Executes user-configured Shell commands strictly inside the EdgeGesture app process on a
 * dedicated daemon thread with timeout and bounded output capture (never inside system_server).
 */
object ShellCommandExecutor {
    private const val EXECUTION_TIMEOUT_MS = 15_000L
    private const val MAX_OUTPUT_CHARS = 600

    private val executor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "EdgeGesture-Shell").apply {
                isDaemon = true
            }
        }

    fun loadCommands(context: Context): List<ShellCommandPreset> {
        val appContext = context.applicationContext ?: context
        val primary =
            runCatching {
                appContext
                    .getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(GestureConfig.KEY_SHELL_COMMANDS_JSON, null)
            }.getOrNull()
        if (!primary.isNullOrBlank()) {
            val parsed = ShellCommandPreset.fromJsonString(primary)
            if (parsed.isNotEmpty()) return parsed
        }
        val deviceRaw =
            runCatching {
                appContext
                    .createDeviceProtectedStorageContext()
                    .getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(GestureConfig.KEY_SHELL_COMMANDS_JSON, null)
            }.getOrNull()
        return ShellCommandPreset.fromJsonString(deviceRaw)
    }

    fun executeByIdAsync(
        context: Context,
        commandId: String,
    ) {
        val cleanId = ShellCommandPreset.sanitizeId(commandId) ?: return
        val appContext = context.applicationContext ?: context
        executor.execute {
            val preset = loadCommands(appContext).firstOrNull { it.id == cleanId }
            if (preset == null) {
                AppLogger.w("Shell", "shell command not found id=$cleanId")
                return@execute
            }
            val result = executeBlocking(preset)
            val mode = if (preset.useRoot) "su" else "sh"
            val summary = result.output.replace('\n', ' ').take(180)
            if (result.isSuccess) {
                AppLogger.i("Shell", "ok [$mode] ${preset.name} (exit=0) $summary".trim())
            } else {
                val detail = "exit=${result.exitCode}, timeout=${result.timedOut}, err=${result.error}"
                AppLogger.w(
                    "Shell",
                    "fail [$mode] ${preset.name} ($detail) $summary".trim(),
                )
            }
        }
    }

    fun executeBlocking(preset: ShellCommandPreset): ShellExecutionResult {
        val clean =
            preset.sanitized()
                ?: return ShellExecutionResult(exitCode = -1, output = "", error = "Empty command")
        val binary = if (clean.useRoot) "su" else "sh"
        var process: Process? = null
        return try {
            val builder =
                ProcessBuilder(binary, "-c", clean.command)
                    .redirectErrorStream(true)
            process = builder.start()
            val outputBuilder = StringBuilder()
            val readerThread =
                Thread(
                    {
                        runCatching {
                            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                                val buffer = CharArray(256)
                                while (true) {
                                    val count = reader.read(buffer)
                                    if (count <= 0) break
                                    if (outputBuilder.length < MAX_OUTPUT_CHARS) {
                                        val remaining = MAX_OUTPUT_CHARS - outputBuilder.length
                                        outputBuilder.append(buffer, 0, minOf(count, remaining))
                                    }
                                }
                            }
                        }
                    },
                    "EdgeGesture-ShellReader",
                ).apply {
                    isDaemon = true
                    start()
                }

            val finished = process.waitFor(EXECUTION_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                readerThread.join(300L)
                ShellExecutionResult(
                    exitCode = -1,
                    output = outputBuilder.toString().trim(),
                    timedOut = true,
                    error = "Timed out after ${EXECUTION_TIMEOUT_MS / 1000}s",
                )
            } else {
                readerThread.join(500L)
                ShellExecutionResult(
                    exitCode = process.exitValue(),
                    output = outputBuilder.toString().trim(),
                )
            }
        } catch (t: Throwable) {
            process?.destroyForcibly()
            ShellExecutionResult(
                exitCode = -1,
                output = "",
                error = t.message ?: t.javaClass.simpleName,
            )
        }
    }
}
