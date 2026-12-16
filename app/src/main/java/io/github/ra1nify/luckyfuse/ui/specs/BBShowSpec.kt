package io.github.ra1nify.luckyfuse.ui.specs

import io.github.ra1nify.luckyfuse.ui.specs.sections.BBShowGateSection
import io.github.ra1nify.luckyfuse.ui.specs.sections.BBShowSyscallHookSection
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages

/** bbshow UI spec: gate bypass and syscall hook toggles. */
object BBShowSpec : AppSpec {

    override val packageNames: Set<String> = setOf(SpecPackages.BBSHOW)

    /** Page-level key lock. */
    override val keyGate: KeyGate = KeyGate("BBShow")

    override val sections: List<AppSection> = listOf(
        BBShowGateSection,
        BBShowSyscallHookSection
    )
}
