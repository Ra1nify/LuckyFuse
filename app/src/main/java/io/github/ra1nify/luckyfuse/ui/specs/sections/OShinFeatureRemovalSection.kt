package io.github.ra1nify.luckyfuse.ui.specs.sections

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.ui.components.SwitchRow
import io.github.ra1nify.luckyfuse.ui.specs.AppSection
import io.github.ra1nify.luckyfuse.ui.specs.SectionNav
import io.github.ra1nify.luckyfuse.viewmodel.OShinConfig
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

/** OShin feature-removal switches: first-run skip, community and AI assistant. */
object OShinFeatureRemovalSection : AppSection {

    override val title: String? = null

    @Composable
    override fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav) {
        var config by remember(packageName) { mutableStateOf(viewModel.getOShinConfig(packageName)) }

        fun update(transform: (OShinConfig) -> OShinConfig) {
            // Re-read before writing: other sections share the same stored config, and
            // writing this stale snapshot back would silently revert their switches.
            config = transform(viewModel.getOShinConfig(packageName))
            viewModel.setOShinConfig(packageName, config)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.oshin_group_removal),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )

            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SwitchRow(
                        title = stringResource(R.string.oshin_item_skip_setup),
                        checked = config.skipSetupEnabled,
                        onCheckedChange = { enabled -> update { it.copy(skipSetupEnabled = enabled) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchRow(
                        title = stringResource(R.string.oshin_item_remove_community),
                        checked = config.removeCommunityEnabled,
                        onCheckedChange = { enabled -> update { it.copy(removeCommunityEnabled = enabled) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchRow(
                        title = stringResource(R.string.oshin_item_remove_assistant),
                        checked = config.removeAssistantEnabled,
                        onCheckedChange = { enabled -> update { it.copy(removeAssistantEnabled = enabled) } }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.oshin_restart_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}
