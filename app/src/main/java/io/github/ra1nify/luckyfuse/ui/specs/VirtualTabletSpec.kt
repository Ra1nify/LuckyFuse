package io.github.ra1nify.luckyfuse.ui.specs

import io.github.ra1nify.luckyfuse.ui.specs.sections.VTBypassSection
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages

/** VirtualTablet spec — UI side: subscription bypass toggle. */
object VirtualTabletSpec : AppSpec {
    override val packageNames: Set<String> = SpecPackages.VIRTUAL_TABLET_VARIANTS
    override val sections: List<AppSection> = listOf(
        VTBypassSection
    )
}
