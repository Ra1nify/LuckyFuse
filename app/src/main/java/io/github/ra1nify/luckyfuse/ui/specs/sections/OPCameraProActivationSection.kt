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

/** OPCameraPro activation-code bypass switch. */
object OPCameraProActivationSection : AppSection {

    override val title: String? = null

    @Composable
    override fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav) {
        var enabled by remember(packageName) {
            mutableStateOf(viewModel.isOPCameraProActivationBypassEnabled(packageName))
        }

        SectionCard(
            title = stringResource(R.string.opcamerapro_activation_title),
            summary = stringResource(R.string.opcamerapro_activation_desc),
            switchLabel = stringResource(R.string.opcamerapro_activation_enable),
            checked = enabled,
            onCheckedChange = { next ->
                enabled = next
                viewModel.setOPCameraProActivationBypassEnabled(packageName, next)
            }
        )
    }
}
