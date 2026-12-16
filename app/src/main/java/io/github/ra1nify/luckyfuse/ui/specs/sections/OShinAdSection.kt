package io.github.ra1nify.luckyfuse.ui.specs.sections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.ra1nify.luckyfuse.R
import io.github.ra1nify.luckyfuse.ui.components.SectionCard
import io.github.ra1nify.luckyfuse.ui.specs.AppSection
import io.github.ra1nify.luckyfuse.ui.specs.SectionNav
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

/** OShin ad blocking toggle section. */
object OShinAdSection : AppSection {

    override val title: String? = null

    @Composable
    override fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav) {
        val initialConfig = remember(packageName) { viewModel.getOShinConfig(packageName) }
        var adBlockEnabled by remember(packageName) { mutableStateOf(initialConfig.adBlockEnabled) }

        SectionCard(
            title = stringResource(R.string.oshin_ad_block_title),
            summary = stringResource(R.string.oshin_ad_block_summary),
            checked = adBlockEnabled,
            onCheckedChange = { enabled ->
                adBlockEnabled = enabled
                val current = viewModel.getOShinConfig(packageName)
                viewModel.setOShinConfig(packageName, current.copy(adBlockEnabled = enabled))
            }
        )
    }
}
