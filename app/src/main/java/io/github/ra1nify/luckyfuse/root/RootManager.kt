package io.github.ra1nify.luckyfuse.root

import android.util.Log
import java.util.concurrent.TimeUnit

/**
 * Root permission state: granted, not granted or unknown.
 */
enum class RootState {
    UNKNOWN,
    GRANTED,
    NOT_GRANTED
}

/**
 * Root access helper using `su -c` through ProcessBuilder.
 * All methods block and are expected to run off the main thread.
 *
 * Commands are restricted to a fixed allow-list shape: [suExecRaw] rejects shell
 * metacharacters, so callers must pass constant commands, never interpolated input.
 */
object RootManager {

    private const val TAG = "RootManager"

    /** su timeout in milliseconds. */
    private const val SU_TIMEOUT_MILLIS = 15000L

    private val SHELL_METACHARS = charArrayOf(';', '|', '&', '$', '`', '\\', '<', '>', '\n', '\r')

    data class SuResult(val exitCode: Int, val output: String) {
        val isSuccess: Boolean get() = exitCode == 0
    }

    /**
     * Runs `su -M -c <command>` and reads stdout and stderr asynchronously.
     * `-M` switches to the global mount namespace for cross-app data access.
     *
     * @return the result, or exit code -1 when the command is rejected or timed out.
     */
    fun suExecRaw(command: String, timeoutMillis: Long = SU_TIMEOUT_MILLIS): SuResult {
        if (command.any { it in SHELL_METACHARS }) {
            Log.e(TAG, "su command rejected: shell metacharacters are not allowed")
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
                    // Ignore the stream if the process is killed.
                }
            }.apply { isDaemon = true }
            readerThread.start()

            val finished = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
            if (!finished) {
                process.destroyForcibly()
                // Wait for the reader after killing the process to avoid partial output.
                joinReaderQuietly(readerThread)
                Log.e(TAG, "su timed out after ${timeoutMillis}ms")
                return SuResult(-1, synchronized(outputBuf) { outputBuf.toString() })
            }
            // waitFor returns before the pipe is drained; read to EOF first.
            joinReaderQuietly(readerThread)
            SuResult(process.exitValue(), synchronized(outputBuf) { outputBuf.toString() })
        } catch (t: Throwable) {
            Log.e(TAG, "su exec failed", t)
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

    /** Checks root by running `id`; may show the su authorization prompt. */
    fun checkRoot(): Boolean {
        val r = suExecRaw("id")
        Log.i(TAG, "su id -> rc=${r.exitCode}")
        return r.isSuccess && r.output.contains("uid=0")
    }

    // Root state cache: single-flight probe, invalidated only by an explicit re-probe.
    private val probeLock = Any()

    @Volatile
    private var cachedRootState: RootState = RootState.UNKNOWN

    /** Probes root and caches the result; concurrent callers share one probe. */
    fun probeRootState(): RootState = synchronized(probeLock) {
        val st = if (checkRoot()) RootState.GRANTED else RootState.NOT_GRANTED
        cachedRootState = st
        Log.i(TAG, "root state probed -> $st")
        st
    }

    /** Returns the cached root state, probing once per process if unknown. */
    fun rootStateOrProbe(): RootState {
        cachedRootState.takeIf { it != RootState.UNKNOWN }?.let { return it }
        return synchronized(probeLock) {
            cachedRootState.takeIf { it != RootState.UNKNOWN } ?: probeRootStateLocked()
        }
    }

    /** Forces a fresh probe (e.g. after the user grants root in the su manager). */
    fun reprobeRootState(): RootState = synchronized(probeLock) { probeRootStateLocked() }

    private fun probeRootStateLocked(): RootState {
        val st = if (checkRoot()) RootState.GRANTED else RootState.NOT_GRANTED
        cachedRootState = st
        Log.i(TAG, "root state probed -> $st")
        return st
    }
}
