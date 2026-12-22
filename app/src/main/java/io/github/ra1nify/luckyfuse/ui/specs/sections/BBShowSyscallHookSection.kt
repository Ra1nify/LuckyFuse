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

/** Syscall hook switch. */
object BBShowSyscallHookSection : AppSection {

    override val title: String? = null

    @Composable
    override fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav) {
        val initial = remember(packageName) { viewModel.getBBShowConfig(packageName) }
        var enabled by remember(packageName) { mutableStateOf(initial.syscallHookEnabled) }

        SectionCard(
            title = stringResource(R.string.bbshow_syscall_hook_title),
            summary = stringResource(R.string.bbshow_syscall_hook_summary),
            checked = enabled,
            onCheckedChange = { next ->
                enabled = next
                val current = viewModel.getBBShowConfig(packageName)
                viewModel.setBBShowConfig(
                    packageName,
                    current.copy(syscallHookEnabled = next)
                )
            }
        )
    }
}
