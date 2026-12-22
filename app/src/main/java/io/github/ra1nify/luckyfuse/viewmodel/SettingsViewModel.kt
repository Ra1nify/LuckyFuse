package io.github.ra1nify.luckyfuse.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.materialkolor.PaletteStyle
import io.github.ra1nify.luckyfuse.data.pref.AppLocale
import io.github.ra1nify.luckyfuse.data.pref.ColorSource
import io.github.ra1nify.luckyfuse.data.pref.ThemeMode
import io.github.ra1nify.luckyfuse.data.pref.UserPreferencesRepository
import io.github.ra1nify.luckyfuse.logging.LogLevel
import io.github.ra1nify.luckyfuse.logging.LogPrefs
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.service.XposedServiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Combined settings snapshot collected once by the UI. */
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorSource: ColorSource = ColorSource.MONET,
    val seedColor: Color = Color(0xFF6750A4),
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val appLocale: AppLocale = AppLocale.SYSTEM,
    val logLevel: LogLevel = LogLevel.DEFAULT
)

class SettingsViewModel(private val repository: UserPreferencesRepository) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(
            repository.themeMode,
            repository.colorSource,
            repository.seedColor,
            repository.paletteStyle,
            repository.appLocale
        ) { themeMode, colorSource, seedColor, paletteStyle, appLocale ->
            SettingsUiState(themeMode, colorSource, seedColor, paletteStyle, appLocale)
        },
        repository.logLevel
    ) { state, logLevel ->
        state.copy(logLevel = logLevel)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    init {
        viewModelScope.launch {
            repository.logLevel.collect { level ->
                LuckyLog.setLevel(level)
                syncLogLevel(level)
            }
        }
        viewModelScope.launch {
            XposedServiceManager.serviceConnected.filter { it }.collect {
                val level = repository.logLevel.first()
                LuckyLog.setLevel(level)
                syncLogLevel(level)
            }
        }
    }

    private suspend fun syncLogLevel(level: LogLevel) {
        withContext(Dispatchers.IO) {
            val prefs = XposedServiceManager.getRemotePreferences(LogPrefs.PREFS_NAME)
                ?: return@withContext
            LogPrefs.write(prefs, level)
        }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(themeMode) }
    }

    fun setColorSource(source: ColorSource) {
        viewModelScope.launch { repository.setColorSource(source) }
    }

    fun setSeedColor(color: Int) {
        viewModelScope.launch { repository.setSeedColor(color) }
    }

    fun setPaletteStyle(style: PaletteStyle) {
        viewModelScope.launch { repository.setPaletteStyle(style) }
    }

    fun setAppLocale(locale: AppLocale) {
        viewModelScope.launch { repository.setAppLocale(locale) }
    }

    fun setLogLevel(level: LogLevel) {
        viewModelScope.launch { repository.setLogLevel(level) }
    }
}
