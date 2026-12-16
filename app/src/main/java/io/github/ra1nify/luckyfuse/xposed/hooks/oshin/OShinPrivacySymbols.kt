package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport

import io.github.ra1nify.luckyfuse.xposed.symbol.HookPoint
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointStatus
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor

/**
 * Resolved OShin privacy symbols.
 * Produced by [OShinPrivacyResolver] and consumed by [OShinPrivacyHook].
 */
data class OShinPrivacySymbols(
    /** `static (Context) -> String` device-code methods on the class holding the UUID constant. */
    val deviceCodeMethods: List<MethodDescriptor> = emptyList(),
    /** `static void(String)` methods that write the `oshin_sfglass_device` path. */
    val sfglassWriteMethods: List<MethodDescriptor> = emptyList(),
    val hookPoints: List<HookPoint> = emptyList(),
    val scanErrors: List<String> = emptyList()
) {
    fun statusOf(name: String): HookPointStatus =
        hookPoints.firstOrNull { it.name == name }?.status ?: HookPointStatus.MISSING

    fun summary(): String {
        return "deviceCode=${deviceCodeMethods.size} sfglassWrite=${sfglassWriteMethods.size} " +
            HookPointReport.countsSuffix(hookPoints, scanErrors)
    }
}
