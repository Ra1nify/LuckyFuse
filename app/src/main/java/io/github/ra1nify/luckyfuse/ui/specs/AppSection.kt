package io.github.ra1nify.luckyfuse.ui.specs

import androidx.compose.runtime.Composable
import io.github.ra1nify.luckyfuse.viewmodel.ScopeViewModel

/** Navigation actions a section may trigger. */
class SectionNav
/** A config section rendered in AppDetailScreen. */
interface AppSection {

    /** Title shown above the card; null = no title. */
    val title: String?

    @Composable
    fun Content(packageName: String, viewModel: ScopeViewModel, nav: SectionNav)
}
