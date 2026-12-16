package io.github.ra1nify.luckyfuse.ui.specs

import io.github.ra1nify.luckyfuse.ui.specs.sections.OPCameraProSection
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages

/** OPCameraPro adapter UI: per-package enable gate for the feature-license bypass. */
object OPCameraProSpec : AppSpec {
    override val packageNames: Set<String> = SpecPackages.OPCAMERAPRO_VARIANTS

    /** Page-level key lock. */
    override val keyGate: KeyGate = KeyGate("OnePersonCompany")

    override val sections: List<AppSection> = listOf(
        OPCameraProSection
    )
}
