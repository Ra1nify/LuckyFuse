package io.github.ra1nify.luckyfuse.ui.specs

import io.github.ra1nify.luckyfuse.ui.specs.sections.OShinAdSection
import io.github.ra1nify.luckyfuse.ui.specs.sections.OShinFeatureRemovalSection
import io.github.ra1nify.luckyfuse.ui.specs.sections.OShinPrivacySection
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages

/** OShin spec — UI side: ad block, information disguise and feature removal toggles. */
object OShinSpec : AppSpec {
    override val packageNames: Set<String> = SpecPackages.OSHIN_VARIANTS

    /** Page-level key lock. */
    override val keyGate: KeyGate = KeyGate("OShit")

    override val sections: List<AppSection> = listOf(
        OShinAdSection,
        OShinPrivacySection,
        OShinFeatureRemovalSection
    )
}
