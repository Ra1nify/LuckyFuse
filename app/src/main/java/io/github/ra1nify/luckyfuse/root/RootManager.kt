package io.github.ra1nify.luckyfuse.root

import io.github.ra1nify.luckyfuse.logging.LuckyLog
import java.util.concurrent.TimeUnit

/** Root permission state. */
enum class RootState {
    UNKNOWN,
    GRANTED,
    NOT_GRANTED
}

/** Runs root commands through `su`. */
object RootManager {

    private const val TAG = "RootManager"

    /** su timeout in milliseconds. */
    private const val SU_TIMEOUT_MILLIS = 15000L

    private val SHELL_METACHARS = charArrayOf(';', '|', '&', '$', '`', '\\', '<', '>', '\n', '\r')

    data class SuResult(val exitCode: Int, val output: String) {
        val isSuccess: Boolean get() = exitCode == 0
    }

    /** Runs `su -M -c <command>` and returns its output. */
    fun suExecRaw(command: String, timeoutMillis: Long = SU_TIMEOUT_MILLIS): SuResult {
        if (command.any { it in SHELL_METACHARS }) {
            LuckyLog.e(TAG, "su command rejected: shell metacharacters are not allowed")
            return SuResult(-1, "")
        }
        return try {
            val process = ProcessBuilder("su", "-M", "-c", command)
                .redirectErrorStream(true)
                .start()

            val outputBuf = StringBuilder()
            val readerThread = Thread {
                try {
                    process.inputStream.bufferedReader().use { r ->
                        while (true) {
                            val line = r.readLine() ?: break
                            synchronized(outputBuf) { outputBuf.appendLine(line) }
                        }
                    }
                } catch (_: Throwable) {
                }
            }.apply { isDaemon = true }
            readerThread.start()

            val finished = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                joinReaderQuietly(readerThread)
                LuckyLog.e(TAG, "su timed out after ${timeoutMillis}ms")
                return SuResult(-1, synchronized(outputBuf) { outputBuf.toString() })
            }
            // Drain output before reading the exit code.
            joinReaderQuietly(readerThread)
            SuResult(process.exitValue(), synchronized(outputBuf) { outputBuf.toString() })
        } catch (t: Throwable) {
            LuckyLog.e(TAG, "su exec failed", t)
            SuResult(-1, "")
        }
    }

    /** Joins the reader thread and restores the interrupt flag on interruption. */
    private fun joinReaderQuietly(thread: Thread, timeoutMillis: Long = 2000L) {
        try {
            thread.join(timeoutMillis)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /** Checks root access via `id`. */
    fun checkRoot(): Boolean {
        val r = suExecRaw("id")
        LuckyLog.i(TAG, "su id -> rc=${r.exitCode}")
        return r.isSuccess && r.output.contains("uid=0")
    }

    // Cached root state with single-flight probing.
    private val probeLock = Any()

    @Volatile
    private var cachedRootState: RootState = RootState.UNKNOWN

    /** Probes and caches root state. */
    fun probeRootState(): RootState = synchronized(probeLock) { probeRootStateLocked() }

    /** Returns the cached root state, probing once per process if unknown. */
    fun rootStateOrProbe(): RootState {
        cachedRootState.takeIf { it != RootState.UNKNOWN }?.let { return it }
        return synchronized(probeLock) {
            cachedRootState.takeIf { it != RootState.UNKNOWN } ?: probeRootStateLocked()
        }
    }

    /** Forces a fresh root probe. */
    fun reprobeRootState(): RootState = synchronized(probeLock) { probeRootStateLocked() }

    private fun probeRootStateLocked(): RootState {
        val st = if (checkRoot()) RootState.GRANTED else RootState.NOT_GRANTED
        cachedRootState = st
        LuckyLog.i(TAG, "root state probed -> $st")
        return st
    }
}
