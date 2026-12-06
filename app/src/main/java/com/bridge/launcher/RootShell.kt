package com.bridge.launcher

import android.os.SystemClock
import android.util.Log

/**
 * Ejecuta comandos con `su` si el dispositivo lo permite a las apps.
 * NOTA: `adb root` NO implica que las apps tengan `su`; por eso todo es opcional
 * y siempre hay un plan B (selector del sistema / comandos ADB).
 * Debe llamarse SIEMPRE fuera del hilo principal.
 */
object RootShell {

    private const val TAG = "BridgeLauncher"

    data class Result(val success: Boolean, val output: String)

    private val suPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/vendor/bin/su",
        "su"
    )

    fun exec(commands: List<String>, timeoutMs: Long = 15_000L): Result {
        val suBin = suPaths.firstOrNull { path ->
            path == "su" || java.io.File(path).canExecute()
        } ?: "su"
        val process = try {
            ProcessBuilder(suBin).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return Result(false, e.message ?: "su no disponible")
        }

        val output = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(output) { output.append(line).append('\n') }
                }
            } catch (_: Exception) {
            }
        }.apply {
            isDaemon = true
            start()
        }

        try {
            process.outputStream.bufferedWriter().use { writer ->
                commands.forEach { writer.write(it); writer.write("\n") }
                writer.write("exit\n")
                writer.flush()
            }
        } catch (_: Exception) {
            // su puede haber terminado ya (p. ej. "not allowed")
        }

        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var exitCode: Int? = null
        while (SystemClock.uptimeMillis() < deadline) {
            try {
                exitCode = process.exitValue()
                break
            } catch (_: IllegalThreadStateException) {
                Thread.sleep(100)
            }
        }
        if (exitCode == null) {
            process.destroy()
            return Result(false, "timeout")
        }
        reader.join(500)
        val text = synchronized(output) { output.toString().trim() }
        Log.i(TAG, "su ${commands.joinToString(" ; ")} -> exit=$exitCode $text")
        return Result(exitCode == 0, text)
    }

    fun isRootAvailable(): Boolean {
        val r = exec(listOf("id"), 10_000L)
        return r.success && r.output.contains("uid=0")
    }
}
