package io.github.ra1nify.luckyfuse.data.pref

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.materialkolor.PaletteStyle
import io.github.ra1nify.luckyfuse.logging.LogLevel
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

private const val TAG = "UserPreferencesRepository"

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class ColorSource { MONET, PRESET }

enum class AppLocale(val tag: String) {
    SYSTEM(""),
    ZH_CN("zh-CN"),
    ZH_TW("zh-TW"),
    ZH_HK("zh-HK"),
    JA("ja"),
    KO("ko"),
    FR("fr"),
    EN_US("en-US");

    fun toLocale(): java.util.Locale = when (this) {
        SYSTEM -> java.util.Locale.getDefault()
        ZH_CN  -> java.util.Locale.CHINA
        ZH_TW  -> java.util.Locale.TAIWAN
        ZH_HK  -> java.util.Locale.forLanguageTag("zh-HK")
        JA     -> java.util.Locale.JAPAN
        KO     -> java.util.Locale.KOREA
        FR     -> java.util.Locale.FRANCE
        EN_US  -> java.util.Locale.US
    }

    companion object {
        fun fromSystemTag(tag: String): AppLocale? {
            if (tag.isBlank()) return null
            val sysLocale = java.util.Locale.forLanguageTag(tag)
            return entries.firstOrNull { entry ->
                if (entry.tag.isBlank()) return@firstOrNull false
                val e = entry.toLocale()
                e.language == sysLocale.language &&
                (sysLocale.country.isBlank() || e.country == sysLocale.country)
            }
        }
    }
}

class UserPreferencesRepository(context: Context) {

    // Normalize to the application context.
    private val context: Context = context.applicationContext

    /** Reads preferences; IO failures return empty preferences. */
    private val safeData: Flow<Preferences> = context.dataStore.data.catch { t ->
        if (t is IOException) {
            LuckyLog.w(TAG, "DataStore read failed; falling back to empty preferences", t)
            emit(emptyPreferences())
        } else {
            throw t
        }
    }

    private object PreferencesKeys {
        val THEME_MODE      = stringPreferencesKey("theme_mode")
        val COLOR_SOURCE    = stringPreferencesKey("color_source")
        val SEED_COLOR      = intPreferencesKey("seed_color")
        val PALETTE_STYLE   = stringPreferencesKey("palette_style")
        val APP_LOCALE      = stringPreferencesKey("app_locale")
        val LOG_LEVEL       = stringPreferencesKey("log_level")

        /** Host packages unlocked on their page. */
        val UNLOCKED_PACKAGES = stringSetPreferencesKey("unlocked_packages")
    }

    val themeMode: Flow<ThemeMode> = safeData.map { p ->
        parseEnum(p[PreferencesKeys.THEME_MODE], ThemeMode.SYSTEM, "THEME_MODE")
    }

    val colorSource: Flow<ColorSource> = safeData.map { p ->
        parseEnum(p[PreferencesKeys.COLOR_SOURCE], ColorSource.MONET, "COLOR_SOURCE")
    }

    val seedColor: Flow<Color> = safeData.map { p ->
        Color(p[PreferencesKeys.SEED_COLOR] ?: 0xFF6750A4.toInt())
    }

    val paletteStyle: Flow<PaletteStyle> = safeData.map { p ->
        parseEnum(p[PreferencesKeys.PALETTE_STYLE], PaletteStyle.TonalSpot, "PALETTE_STYLE")
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, default: T, label: String): T {
        val value = runCatching { enumValueOf<T>(raw ?: "") }.getOrDefault(default)
        if (raw != null && value == default && raw != default.name) {
            LuckyLog.w(TAG, "Unknown $label: $raw")
        }
        return value
    }

    val appLocale: Flow<AppLocale> = safeData.map { p ->
        val tag = p[PreferencesKeys.APP_LOCALE] ?: ""
        AppLocale.entries.find { it.tag == tag } ?: detectSystemLocale()
    }

    val logLevel: Flow<LogLevel> = safeData.map { p ->
        LogLevel.parse(p[PreferencesKeys.LOG_LEVEL])
    }

    private fun detectSystemLocale(): AppLocale {
        val locale = java.util.Locale.getDefault()
        return when (locale.language) {
            "zh" -> if (locale.country in listOf("TW", "HK", "MO")) AppLocale.ZH_TW
                    else AppLocale.ZH_CN
            "ja" -> AppLocale.JA
            "ko" -> AppLocale.KO
            "fr" -> AppLocale.FR
            else -> AppLocale.EN_US
        }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        context.dataStore.edit { it[PreferencesKeys.THEME_MODE] = themeMode.name }
    }

    suspend fun setColorSource(source: ColorSource) {
        context.dataStore.edit { it[PreferencesKeys.COLOR_SOURCE] = source.name }
    }

    suspend fun setSeedColor(color: Int) {
        context.dataStore.edit { it[PreferencesKeys.SEED_COLOR] = color }
    }


    suspend fun setPaletteStyle(style: PaletteStyle) {
        context.dataStore.edit { it[PreferencesKeys.PALETTE_STYLE] = style.name }
    }

    suspend fun setAppLocale(locale: AppLocale) {
        context.dataStore.edit { it[PreferencesKeys.APP_LOCALE] = locale.tag }
    }

    suspend fun setLogLevel(level: LogLevel) {
        context.dataStore.edit { it[PreferencesKeys.LOG_LEVEL] = level.key }
    }

    /** Page-level key lock: unlocked host packages. */
    val unlockedPackages: Flow<Set<String>> = safeData.map { prefs ->
        prefs[PreferencesKeys.UNLOCKED_PACKAGES] ?: emptySet()
    }

    /** Records or clears the unlock state for a host package. */
    suspend fun setPackageUnlocked(packageName: String, unlocked: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[PreferencesKeys.UNLOCKED_PACKAGES] ?: emptySet()
            prefs[PreferencesKeys.UNLOCKED_PACKAGES] =
                if (unlocked) current + packageName else current - packageName
        }
    }
}
