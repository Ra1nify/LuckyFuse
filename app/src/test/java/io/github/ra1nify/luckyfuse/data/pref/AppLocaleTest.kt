package io.github.ra1nify.luckyfuse.data.pref

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLocaleTest {

    @Test
    fun fromSystemTagMatchesKnownLocales() {
        assertEquals(AppLocale.ZH_TW, AppLocale.fromSystemTag("zh-TW"))
        assertEquals(AppLocale.ZH_HK, AppLocale.fromSystemTag("zh-HK"))
        assertEquals(AppLocale.ZH_CN, AppLocale.fromSystemTag("zh-CN"))
        assertEquals(AppLocale.JA, AppLocale.fromSystemTag("ja-JP"))
        assertEquals(AppLocale.FR, AppLocale.fromSystemTag("fr"))
        assertEquals(AppLocale.EN_US, AppLocale.fromSystemTag("en-US"))
    }

    @Test
    fun fromSystemTagRejectsBlankAndUnknown() {
        assertNull(AppLocale.fromSystemTag(""))
        assertNull(AppLocale.fromSystemTag("de-DE"))
    }
}
