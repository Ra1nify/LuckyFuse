package io.github.ra1nify.luckyfuse.logging

import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log

/** Level-filtered logger shared by the app and hook processes. */
object LuckyLog {

    private const val REFRESH_INTERVAL_MS = 1_000L

    private val lock = Any()

    @Volatile
    private var level: LogLevel = LogLevel.DEFAULT

    @Volatile
    private var prefsProvider: (() -> SharedPreferences?)? = null

    @Volatile
    private var lastRefreshAt = -REFRESH_INTERVAL_MS

    fun setLevel(value: LogLevel) {
        level = value
    }

    /** Binds a remote-preferences provider for hook-side level refresh. */
    fun bindRemotePreferences(provider: (() -> SharedPreferences?)?) {
        prefsProvider = provider
        lastRefreshAt = -REFRESH_INTERVAL_MS
    }

    fun isEnabled(priority: Int): Boolean = currentLevel().allows(priority)

    private fun currentLevel(): LogLevel {
        val provider = prefsProvider ?: return level
        val now = SystemClock.elapsedRealtime()
        if (now - lastRefreshAt < REFRESH_INTERVAL_MS) return level
        synchronized(lock) {
            val checkedAt = SystemClock.elapsedRealtime()
            if (checkedAt - lastRefreshAt < REFRESH_INTERVAL_MS) return level
            lastRefreshAt = checkedAt
            val prefs = runCatching { provider() }.getOrNull() ?: return level
            level = LogPrefs.read(prefs)
            return level
        }
    }

    fun d(tag: String, msg: String) {
        if (isEnabled(Log.DEBUG)) Log.d(tag, msg)
    }

    fun i(tag: String, msg: String) {
        if (isEnabled(Log.INFO)) Log.i(tag, msg)
    }

    fun w(tag: String, msg: String) {
        if (isEnabled(Log.WARN)) Log.w(tag, msg)
    }

    fun w(tag: String, msg: String, tr: Throwable) {
        if (isEnabled(Log.WARN)) Log.w(tag, msg, tr)
    }

    fun e(tag: String, msg: String) {
        if (isEnabled(Log.ERROR)) Log.e(tag, msg)
    }

    fun e(tag: String, msg: String, tr: Throwable) {
        if (isEnabled(Log.ERROR)) Log.e(tag, msg, tr)
    }
}
