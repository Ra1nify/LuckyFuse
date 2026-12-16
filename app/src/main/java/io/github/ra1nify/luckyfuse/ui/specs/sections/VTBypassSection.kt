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
import io.github.ra1nify.luckyfuse.viewmodel.VTConfig

/** VirtualTablet subscription bypass toggle. */
object VTBypassSection : AppSection {

    override val title: String? = null

    @Composable
    override fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav) {
        val initialVT = remember(packageName) { viewModel.getVTConfig(packageName) }
        var vtEnabled by remember(packageName) { mutableStateOf(initialVT.bypassEnabled) }

        SectionCard(
            title = stringResource(R.string.vt_subscription_bypass_enable),
            summary = stringResource(R.string.vt_section_title),
            checked = vtEnabled,
            onCheckedChange = { enabled ->
                vtEnabled = enabled
                viewModel.setVTConfig(packageName, VTConfig(enabled))
            }
        )
    }
}
