package io.github.ra1nify.luckyfuse.logging

import android.util.Log
import io.github.ra1nify.luckyfuse.data.pref.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogLevelTest {

    @Test
    fun parseFallsBackToDefault() {
        assertEquals(LogLevel.INFO, LogLevel.parse(null))
        assertEquals(LogLevel.INFO, LogLevel.parse("invalid"))
        assertEquals(LogLevel.WARNING, LogLevel.parse("warning"))
        assertEquals(LogLevel.DEBUG, LogLevel.parse(" DEBUG "))
    }

    @Test
    fun allowsFiltersByPriority() {
        assertFalse(LogLevel.NONE.allows(Log.ERROR))
        assertTrue(LogLevel.ERROR.allows(Log.ERROR))
        assertFalse(LogLevel.ERROR.allows(Log.WARN))
        assertTrue(LogLevel.WARNING.allows(Log.WARN))
        assertFalse(LogLevel.WARNING.allows(Log.INFO))
        assertTrue(LogLevel.INFO.allows(Log.INFO))
        assertFalse(LogLevel.INFO.allows(Log.DEBUG))
        assertTrue(LogLevel.DEBUG.allows(Log.DEBUG))
        assertTrue(LogLevel.DEBUG.allows(Log.INFO))
    }

    @Test
    fun prefsRoundTrip() {
        val prefs = FakeSharedPreferences()
        LogPrefs.write(prefs, LogLevel.DEBUG)
        assertEquals(LogLevel.DEBUG, LogPrefs.read(prefs))
        assertEquals(LogLevel.INFO, LogPrefs.read(FakeSharedPreferences()))
    }
}
