package io.github.ra1nify.luckyfuse.viewmodel

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.ra1nify.luckyfuse.data.pref.AppLocale
import io.github.ra1nify.luckyfuse.data.pref.ColorSource
import io.github.ra1nify.luckyfuse.data.pref.ThemeMode
import io.github.ra1nify.luckyfuse.data.pref.UserPreferencesRepository
import com.materialkolor.PaletteStyle
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Combined settings snapshot collected once by the UI. */
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorSource: ColorSource = ColorSource.MONET,
    val seedColor: Color = Color(0xFF6750A4),
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,
    val appLocale: AppLocale = AppLocale.SYSTEM
)

class SettingsViewModel(private val repository: UserPreferencesRepository) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        repository.themeMode,
        repository.colorSource,
        repository.seedColor,
        repository.paletteStyle,
        repository.appLocale
    ) { themeMode, colorSource, seedColor, paletteStyle, appLocale ->
        SettingsUiState(themeMode, colorSource, seedColor, paletteStyle, appLocale)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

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
}
