package io.github.ra1nify.luckyfuse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.ui.NavDisplay
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.data.pref.UserPreferencesRepository
import io.github.ra1nify.luckyfuse.navigation.Destination
import io.github.ra1nify.luckyfuse.service.XposedServiceManager
import io.github.ra1nify.luckyfuse.ui.screens.AppDetailScreen
import io.github.ra1nify.luckyfuse.ui.screens.AppPickerScreen
import io.github.ra1nify.luckyfuse.ui.screens.DetailScreen
import io.github.ra1nify.luckyfuse.ui.screens.InfoScreen
import io.github.ra1nify.luckyfuse.ui.screens.SettingsScreen
import io.github.ra1nify.luckyfuse.ui.theme.LuckyFuseTheme
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel
import io.github.ra1nify.luckyfuse.viewmodel.SettingsViewModel
import io.github.ra1nify.luckyfuse.viewmodel.SettingsViewModelFactory
import kotlinx.coroutines.delay

enum class AppDestination(
    val route: Destination,
    val labelRes: Int,
    val icon: ImageVector
) {
    Info(Destination.Info, R.string.nav_info, Icons.Rounded.Info),
    Detail(Destination.Detail, R.string.nav_detail, Icons.Rounded.Star),
    Settings(Destination.Settings, R.string.nav_settings, Icons.Rounded.Settings)
}

@Composable
fun MainApp() {
    val context = LocalContext.current
    val repository = remember { UserPreferencesRepository(context.applicationContext) }
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModelFactory(repository)
    )
    val scopeViewModel: ScopeViewModel = viewModel()

    // Initialize XposedServiceManager on app launch
    LaunchedEffect(Unit) {
        XposedServiceManager.initialize()
    }

    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val themeMode = settingsUiState.themeMode
    val colorSource = settingsUiState.colorSource
    val seedColor = settingsUiState.seedColor
    val paletteStyle = settingsUiState.paletteStyle

    LuckyFuseTheme(
        themeMode    = themeMode,
        colorSource  = colorSource,
        seedColor    = seedColor,
        paletteStyle = paletteStyle
    ) {
        val backStack = rememberNavBackStack(Destination.Info)
        val currentDestination = backStack.lastOrNull() ?: Destination.Info

        // Block touches during the page transition animation.
        var touchLocked by remember { mutableStateOf(false) }
        var firstDestination by remember { mutableStateOf<NavKey?>(null) }
        LaunchedEffect(currentDestination) {
            if (firstDestination == null) {
                firstDestination = currentDestination
                return@LaunchedEffect
            }
            touchLocked = true
            delay(TOUCH_LOCK_MILLIS)
            touchLocked = false
        }

        // Show bottom navigation only on the three top-level tabs.
        val isTopLevel = currentDestination is Destination.Info ||
            currentDestination is Destination.Detail ||
            currentDestination is Destination.Settings

        val onBack: () -> Unit = {
            if (backStack.size > 1) {
                backStack.removeAt(backStack.size - 1)
            }
        }

        val decorators: List<NavEntryDecorator<NavKey>> = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        )

        val entries = rememberDecoratedNavEntries(
            backStack = backStack,
            entryDecorators = decorators
        ) { key ->
            when (key) {
                is Destination.Info -> NavEntry(key) { InfoScreen(scopeViewModel) }
                is Destination.Detail -> NavEntry(key) {
                    DetailScreen(
                        viewModel = scopeViewModel,
                        onNavigateToAppDetail = { pkg ->
                            backStack.add(Destination.AppDetail(pkg))
                        },
                        onNavigateToAppPicker = {
                            backStack.add(Destination.AppPicker)
                        }
                    )
                }
                is Destination.AppPicker -> NavEntry(key) {
                    AppPickerScreen(
                        scopeViewModel = scopeViewModel,
                        onBack = {
                            backStack.removeAt(backStack.size - 1)
                        },
                        onConfirm = { selected ->
                            scopeViewModel.requestAddToScope(selected)
                            backStack.removeAt(backStack.size - 1)
                            scopeViewModel.refreshScope()
                        }
                    )
                }
                is Destination.AppDetail -> NavEntry(key) {
                    AppDetailScreen(
                        packageName = key.packageName,
                        viewModel = scopeViewModel,
                        onBack = {
                            backStack.removeAt(backStack.size - 1)
                        }
                    )
                }
                is Destination.Settings -> NavEntry(key) { SettingsScreen(settingsViewModel) }
                else -> NavEntry(key) { InfoScreen(scopeViewModel) }
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (isTopLevel) {
                NavigationSuiteScaffold(
                    navigationSuiteItems = {
                        AppDestination.entries.forEach { destination ->
                            item(
                                icon = {
                                    Icon(
                                        destination.icon,
                                        contentDescription = stringResource(destination.labelRes)
                                    )
                                },
                                label = { Text(stringResource(destination.labelRes)) },
                                selected = currentDestination == destination.route,
                                onClick = {
                                    if (currentDestination != destination.route) {
                                        backStack.clear()
                                        backStack.add(destination.route)
                                    }
                                }
                            )
                        }
                    }
                ) {
                    NavDisplay(
                        entries = entries,
                        onBack = onBack
                    )
                }
            } else {
                // Secondary pages render only the top entry; BackHandler handles system back.
                val topEntry = entries.lastOrNull()
                if (topEntry != null) {
                    var entered by remember { mutableStateOf(false) }
                    LaunchedEffect(topEntry) { entered = true }
                    val alpha by animateFloatAsState(
                        targetValue = if (entered) 1f else 0f,
                        animationSpec = tween(durationMillis = 250)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { this.alpha = alpha }
                    ) {
                        BackHandler(onBack = onBack)
                        topEntry.Content()
                    }
                }
            }

            // Touch-lock overlay during page transitions.
            if (touchLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                                }
                            }
                        }
                )
            }
        }
    }
}

/** Page transition touch-lock duration in milliseconds. */
private const val TOUCH_LOCK_MILLIS = 500L
