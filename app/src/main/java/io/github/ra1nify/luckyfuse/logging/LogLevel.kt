package io.github.ra1nify.luckyfuse.logging

import android.util.Log

/** Module log level. */
enum class LogLevel(val key: String) {
    NONE("none"),
    ERROR("error"),
    WARNING("warning"),
    DEBUG("debug"),
    INFO("info");

    /** Returns whether [priority] is emitted at this level. */
    fun allows(priority: Int): Boolean = when (this) {
        NONE -> false
        ERROR -> priority >= Log.ERROR
        WARNING -> priority >= Log.WARN
        DEBUG -> priority >= Log.DEBUG
        INFO -> priority >= Log.INFO
    }

    companion object {
        val DEFAULT = INFO

        fun parse(raw: String?): LogLevel {
            val value = raw?.trim()?.lowercase() ?: return DEFAULT
            return entries.firstOrNull { it.key == value } ?: DEFAULT
        }
    }
}
