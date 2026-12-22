package io.github.ra1nify.luckyfuse.logging

import android.content.SharedPreferences

/** Remote preference key for the module log level. */
object LogPrefs {

    const val PREFS_NAME = "app_config"
    const val KEY_LOG_LEVEL = "log_level"

    fun read(prefs: SharedPreferences?): LogLevel =
        LogLevel.parse(prefs?.getString(KEY_LOG_LEVEL, null))

    fun write(prefs: SharedPreferences, level: LogLevel) {
        prefs.edit().putString(KEY_LOG_LEVEL, level.key).apply()
    }
}
