package io.github.ra1nify.luckyfuse.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.data.pref.AppLocale
import io.github.ra1nify.luckyfuse.data.pref.ColorSource
import io.github.ra1nify.luckyfuse.data.pref.ThemeMode
import io.github.ra1nify.luckyfuse.logging.LogLevel
import io.github.ra1nify.luckyfuse.ui.components.ColorPickerWheel
import io.github.ra1nify.luckyfuse.ui.components.SegmentSwitch
import io.github.ra1nify.luckyfuse.util.applyLocale
import io.github.ra1nify.luckyfuse.viewmodel.SettingsViewModel
import com.materialkolor.PaletteStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val supportsMonet = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val themeMode = uiState.themeMode
    val colorSource = uiState.colorSource
    val seedColor = uiState.seedColor
    val paletteStyle = uiState.paletteStyle
    val appLocale = uiState.appLocale
    val logLevel = uiState.logLevel

    var previewColor by remember { mutableStateOf(seedColor) }
    var showPicker by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // --- Group: Theme Mode ---
            SettingGroup {
                SettingHeader(icon = Icons.Filled.DarkMode, title = stringResource(R.string.setting_theme_mode))
                SegmentSwitch(
                    options       = listOf(
                        stringResource(R.string.theme_system),
                        stringResource(R.string.theme_light),
                        stringResource(R.string.theme_dark)
                    ),
                    selectedIndex = themeMode.ordinal,
                    onSelect      = { viewModel.setThemeMode(ThemeMode.entries[it]) }
                )
            }

            // --- Group: Theme Color ---
            SettingGroup {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    SettingHeader(icon = Icons.Outlined.Palette, title = stringResource(R.string.setting_color_source))
                    val colorOptions = if (supportsMonet)
                        listOf(
                            stringResource(R.string.setting_color_system),
                            stringResource(R.string.setting_color_custom)
                        )
                    else
                        listOf(stringResource(R.string.setting_color_custom))
                    val selectedIndex = if (supportsMonet && colorSource == ColorSource.MONET) 0 else 1

                    SegmentSwitch(
                        options       = colorOptions,
                        selectedIndex = selectedIndex,
                        onSelect      = { index ->
                            val next = if (supportsMonet && index == 0) ColorSource.MONET else ColorSource.PRESET
                            viewModel.setColorSource(next)
                            if (next == ColorSource.PRESET) showPicker = !showPicker
                        }
                    )

                    AnimatedVisibility(
                        visible = colorSource == ColorSource.PRESET && showPicker,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ColorPickerWheel(
                                initialColor = previewColor,
                                onColorChanged = { previewColor = it },
                                modifier = Modifier.padding(top = 8.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = { previewColor = seedColor; showPicker = false }) {
                                    Text(stringResource(R.string.card_add_cancel))
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(onClick = {
                                    viewModel.setSeedColor(previewColor.toArgb())
                                    showPicker = false
                                }) {
                                    Text(stringResource(R.string.card_add_confirm))
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = colorSource == ColorSource.PRESET && !showPicker,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { showPicker = true },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.size(28.dp),
                                    shape = MaterialTheme.shapes.small,
                                    color = seedColor,
                                    tonalElevation = 2.dp
                                ) {}
                                Text(
                                    text = "#%06X".format(seedColor.toArgb() and 0xFFFFFF),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )

                    // Palette Style selector
                    PaletteStyleItem(paletteStyle) { viewModel.setPaletteStyle(it) }

                }
            }

            // --- Group: Language ---
            SettingGroup {
                LanguageItem(appLocale) { locale ->
                    viewModel.setAppLocale(locale)
                    context.applyLocale(locale.tag)
                }
            }

            // --- Group: Log Level ---
            SettingGroup {
                LogLevelItem(logLevel) { level ->
                    viewModel.setLogLevel(level)
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

// Reusable setting group components

@Composable
private fun SettingGroup(content: @Composable ColumnScope.() -> Unit) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.extraLarge,
        colors   = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            content  = content
        )
    }
}

@Composable
private fun SettingHeader(icon: ImageVector, title: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary
        )
    }
}

@Composable
private fun PaletteStyleItem(current: PaletteStyle, onSelect: (PaletteStyle) -> Unit) {
    val options = listOf(
        PaletteStyle.TonalSpot  to stringResource(R.string.setting_palette_style_tonalspot),
        PaletteStyle.Neutral    to stringResource(R.string.setting_palette_style_neutral),
        PaletteStyle.Vibrant    to stringResource(R.string.setting_palette_style_vibrant),
        PaletteStyle.Expressive to stringResource(R.string.setting_palette_style_expressive),
        PaletteStyle.Monochrome to stringResource(R.string.setting_palette_style_monochrome),
        PaletteStyle.Fidelity   to stringResource(R.string.setting_palette_style_fidelity),
        PaletteStyle.Rainbow    to stringResource(R.string.setting_palette_style_rainbow),
    )
    ExpandableOptionPicker(
        icon = Icons.Outlined.Colorize,
        title = stringResource(R.string.setting_palette_style),
        options = options.map { (value, label) -> label to value },
        current = current,
        fallbackLabel = current.name,
        requireConfirm = false,
        optionTextStyle = MaterialTheme.typography.bodyMedium,
        optionVerticalPadding = 10.dp,
        onSelect = onSelect
    )
}

@Composable
private fun LanguageItem(appLocale: AppLocale, onSelect: (AppLocale) -> Unit) {
    val options = AppLocale.entries.filter { it != AppLocale.SYSTEM }.map { locale ->
        stringResource(when (locale) {
            AppLocale.ZH_CN -> R.string.setting_language_zh
            AppLocale.ZH_TW -> R.string.setting_language_zh_tw
            AppLocale.ZH_HK -> R.string.setting_language_zh_hk
            AppLocale.JA    -> R.string.setting_language_ja
            AppLocale.KO    -> R.string.setting_language_ko
            AppLocale.FR    -> R.string.setting_language_fr
            AppLocale.EN_US -> R.string.setting_language_en
            else -> R.string.setting_language_en
        }) to locale
    }
    ExpandableOptionPicker(
        icon = Icons.Outlined.Language,
        title = stringResource(R.string.settings_language),
        options = options,
        current = appLocale,
        fallbackLabel = stringResource(R.string.setting_language_en),
        requireConfirm = true,
        optionTextStyle = MaterialTheme.typography.bodyLarge,
        optionVerticalPadding = 12.dp,
        onSelect = onSelect
    )
}

@Composable
private fun LogLevelItem(current: LogLevel, onSelect: (LogLevel) -> Unit) {
    val options = listOf(
        LogLevel.NONE to stringResource(R.string.log_level_none),
        LogLevel.ERROR to stringResource(R.string.log_level_error),
        LogLevel.WARNING to stringResource(R.string.log_level_warning),
        LogLevel.DEBUG to stringResource(R.string.log_level_debug),
        LogLevel.INFO to stringResource(R.string.log_level_info)
    )
    ExpandableOptionPicker(
        icon = Icons.Outlined.BugReport,
        title = stringResource(R.string.setting_log_level),
        options = options.map { (value, label) -> label to value },
        current = current,
        fallbackLabel = stringResource(R.string.log_level_info),
        requireConfirm = false,
        optionTextStyle = MaterialTheme.typography.bodyMedium,
        optionVerticalPadding = 10.dp,
        onSelect = onSelect
    )
}

/** Expandable radio-option picker; [requireConfirm] stages selection until confirmed. */
@Composable
private fun <T> ExpandableOptionPicker(
    icon: ImageVector,
    title: String,
    options: List<Pair<String, T>>,
    current: T,
    fallbackLabel: String,
    requireConfirm: Boolean,
    optionTextStyle: androidx.compose.ui.text.TextStyle,
    optionVerticalPadding: androidx.compose.ui.unit.Dp,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var pending by remember(current) { mutableStateOf(current) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (!expanded) {
                    Text(
                        options.firstOrNull { it.second == current }?.first ?: fallbackLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                options.forEach { (label, value) ->
                    val isChosen = if (requireConfirm) pending == value else current == value
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (requireConfirm) {
                                    pending = value
                                } else {
                                    expanded = false
                                    onSelect(value)
                                }
                            }
                            .padding(vertical = optionVerticalPadding, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(
                            selected = isChosen,
                            onClick = {
                                if (requireConfirm) {
                                    pending = value
                                } else {
                                    expanded = false
                                    onSelect(value)
                                }
                            }
                        )
                        Text(label, style = optionTextStyle)
                    }
                }
                if (requireConfirm) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { pending = current; expanded = false }) {
                            Text(stringResource(R.string.card_add_cancel))
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            expanded = false
                            if (pending != current) {
                                onSelect(pending)
                            }
                        }) {
                            Text(stringResource(R.string.card_add_confirm))
                        }
                    }
                }
            }
        }
    }
}
