package io.github.ra1nify.luckyfuse.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotInterested
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.root.RootState
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoScreen(
    viewModel: ScopeViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val serviceConnected by viewModel.serviceConnected.collectAsStateWithLifecycle()
    val scopeApps by viewModel.scopeApps.collectAsStateWithLifecycle()
    val rootState by viewModel.rootState.collectAsStateWithLifecycle()
    val moduleIcon by viewModel.moduleIcon.collectAsStateWithLifecycle()
    val moduleName by viewModel.moduleName.collectAsStateWithLifecycle()
    val moduleVersion by viewModel.moduleVersion.collectAsStateWithLifecycle()
    val frameworkName by viewModel.frameworkName.collectAsStateWithLifecycle()
    val frameworkVersion by viewModel.frameworkVersion.collectAsStateWithLifecycle()

    // Probe root only when this screen (the only place showing root state) is entered.
    LaunchedEffect(Unit) { viewModel.refreshRootState(force = true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_info)) }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card 1: Module info (app icon + name + version)
            item {
                val icon = moduleIcon
                if (icon != null) {
                    InfoIconCard(
                        iconBitmap = icon,
                        title = moduleName,
                        subtitle = "v$moduleVersion",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    StatusCard(
                        icon = Icons.Outlined.SmartToy,
                        title = moduleName,
                        subtitle = "v$moduleVersion",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            // Card 2: Framework status + scope count
            item {
                val frameworkName = if (serviceConnected) frameworkName else null
                val frameworkVersion = if (serviceConnected) frameworkVersion else null
                StatusCard(
                    icon = if (serviceConnected) Icons.Outlined.CheckCircleOutline else Icons.Outlined.NotInterested,
                    title = if (serviceConnected) {
                        val name = frameworkName ?: stringResource(R.string.info_status_connected)
                        if (frameworkVersion != null) "$name v$frameworkVersion" else name
                    } else
                        stringResource(R.string.info_status_disconnected),
                    subtitle = if (serviceConnected)
                        stringResource(R.string.info_scope_count, scopeApps.size)
                    else
                        stringResource(R.string.info_status_disconnected_desc),
                    containerColor = if (serviceConnected)
                        MaterialTheme.colorScheme.tertiaryContainer
                    else
                        MaterialTheme.colorScheme.errorContainer,
                    contentColor = if (serviceConnected)
                        MaterialTheme.colorScheme.onTertiaryContainer
                    else
                        MaterialTheme.colorScheme.onErrorContainer
                )
            }

            // Card 3: Root status
            item {
                val card = when (rootState) {
                    RootState.GRANTED -> RootCardInfo(
                        icon = Icons.Outlined.Security,
                        title = stringResource(R.string.info_root_granted_title),
                        subtitle = stringResource(R.string.info_root_granted_desc),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    RootState.NOT_GRANTED -> RootCardInfo(
                        icon = Icons.Outlined.NotInterested,
                        title = stringResource(R.string.info_root_denied_title),
                        subtitle = stringResource(R.string.info_root_denied_desc),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                    else -> RootCardInfo(
                        icon = Icons.Outlined.Security,
                        title = stringResource(R.string.info_root_checking_title),
                        subtitle = stringResource(R.string.info_root_checking_desc),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusCard(
                    icon = card.icon,
                    title = card.title,
                    subtitle = card.subtitle,
                    containerColor = card.containerColor,
                    contentColor = card.contentColor
                )
            }

            // Divider
            item {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }

            // Link: GitHub
            item {
                LinkCard(
                    icon = Icons.Outlined.Public,
                    title = "GitHub",
                    subtitle = "github.com/C-F0x",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/C-F0x"))
                            )
                        }
                    }
                )
            }

            // Link: Telegram
            item {
                LinkCard(
                    icon = Icons.AutoMirrored.Filled.Send,
                    title = "Telegram",
                    subtitle = "t.me/LuckyFuse",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/LuckyFuse"))
                            )
                        }
                    }
                )
            }

            // Bottom spacing
            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun StatusCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun InfoIconCard(
    iconBitmap: android.graphics.Bitmap,
    title: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                bitmap = iconBitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun LinkCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
            Icon(
                imageVector = Icons.Outlined.Link,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

/** Data shown by the Info page root-status card. */
private data class RootCardInfo(
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val containerColor: Color,
    val contentColor: Color,
)
