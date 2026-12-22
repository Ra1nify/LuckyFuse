package io.github.ra1nify.luckyfuse.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.libxposed.service.HookedTarget
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.ui.components.KeyGateCard
import io.github.ra1nify.luckyfuse.ui.specs.SectionNav
import io.github.ra1nify.luckyfuse.ui.specs.SpecRegistry
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(
    packageName: String,
    viewModel: ScopeViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scopeApps by viewModel.scopeApps.collectAsStateWithLifecycle()
    val app = scopeApps.find { it.packageName == packageName }
    val unlockedPackages by viewModel.unlockedPackages.collectAsStateWithLifecycle()

    val context = LocalContext.current
    // Resolve the UI spec.
    val spec = remember(packageName) {
        SpecRegistry.find(packageName)?.takeIf { it.isAvailable(context, packageName) }
    }
    var reloading by remember(packageName) { mutableStateOf(false) }
    var restarting by remember(packageName) { mutableStateOf(false) }

    LaunchedEffect(packageName) {
        viewModel.refreshScope()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(app?.appName ?: packageName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back)
                        )
                    }
                },
                actions = {
                    if (packageName != "android" && packageName != "system") {
                        IconButton(
                            onClick = {
                                if (!restarting) {
                                    restarting = true
                                    viewModel.forceStopApp(packageName) { success ->
                                        restarting = false
                                        val messageRes = if (success) {
                                            R.string.restart_stopped
                                        } else {
                                            R.string.restart_failed
                                        }
                                        Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            enabled = !restarting
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.RestartAlt,
                                contentDescription = stringResource(R.string.action_restart)
                            )
                        }
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            // App icon
            if (app?.icon != null) {
                Image(
                    bitmap = app.icon.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                )
            } else {
                Surface(
                    modifier = Modifier.size(80.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Circle,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(20.dp)
                            .fillMaxSize(),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // App name
            Text(
                text = app?.appName ?: packageName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Package name
            Text(
                text = packageName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            // State badge
            if (app?.state != null) {
                Spacer(modifier = Modifier.height(8.dp))
                StateBadge(state = app.state)
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Render sections from the spec.
            val keyGate = spec?.keyGate
            if (spec != null) {
                if (keyGate != null && packageName !in unlockedPackages) {
                    // Key-gate card.
                    KeyGateCard(
                        gate = keyGate,
                        packageName = packageName,
                        viewModel = viewModel
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                } else {
                    SpecStateHint(
                        state = if (reloading) HookedTarget.State.RELOADING else app?.state,
                        onReload = {
                            if (!reloading) {
                                reloading = true
                                viewModel.requestHotReload(packageName) { success ->
                                    reloading = false
                                    if (!success) {
                                        Toast.makeText(
                                            context,
                                            R.string.spec_status_failed,
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    spec.sections.forEach { section ->
                        val sectionTitle = section.title
                        if (sectionTitle != null) {
                            Text(
                                text = sectionTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        section.Content(
                            packageName = packageName,
                            viewModel = viewModel,
                            nav = SectionNav()
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }

            // Bottom safe area
            Spacer(modifier = Modifier.height(24.dp))
            Spacer(modifier = Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

/** Shows the framework-reported state of the host process. */
@Composable
private fun SpecStateHint(state: HookedTarget.State?, onReload: () -> Unit) {
    val info = when (state) {
        HookedTarget.State.UP_TO_DATE -> return
        null -> SpecStateInfo(
            Icons.Outlined.Info,
            R.string.spec_status_not_running,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
        HookedTarget.State.STALE -> SpecStateInfo(
            Icons.Outlined.Schedule,
            R.string.spec_status_stale,
            MaterialTheme.colorScheme.tertiary,
            canReload = true
        )
        HookedTarget.State.FAILED -> SpecStateInfo(
            Icons.Outlined.ErrorOutline,
            R.string.spec_status_failed,
            MaterialTheme.colorScheme.error,
            canReload = true
        )
        HookedTarget.State.RELOADING -> SpecStateInfo(
            Icons.Outlined.Schedule,
            R.string.state_reloading,
            MaterialTheme.colorScheme.tertiary
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = info.icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = info.tint
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(info.textRes),
            style = MaterialTheme.typography.bodySmall,
            color = info.tint
        )
        if (info.canReload) {
            Spacer(modifier = Modifier.width(4.dp))
            TextButton(
                onClick = onReload,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text(stringResource(R.string.action_reload))
            }
        }
    }
}

private data class SpecStateInfo(
    val icon: ImageVector,
    val textRes: Int,
    val tint: Color,
    val canReload: Boolean = false
)
