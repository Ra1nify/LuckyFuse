package io.github.ra1nify.luckyfuse.ui.specs

import io.github.ra1nify.luckyfuse.ui.specs.sections.OPCameraProActivationSection
import io.github.ra1nify.luckyfuse.ui.specs.sections.OPCameraProGateSection
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages

/** OPCameraPro adapter UI: gate unlock and activation-code bypass switches. */
object OPCameraProSpec : AppSpec {
    override val packageNames: Set<String> = SpecPackages.OPCAMERAPRO_VARIANTS

    /** Page-level key lock. */
    override val keyGate: KeyGate = KeyGate("OnePersonCompany")

    override val sections: List<AppSection> = listOf(
        OPCameraProGateSection,
        OPCameraProActivationSection
    )
}
