package io.github.ra1nify.luckyfuse.xposed.hooks.oshin

import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport

import io.github.ra1nify.luckyfuse.xposed.symbol.HookPoint
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor

/** Resolved OShin privacy symbols. */
data class OShinPrivacySymbols(
    /** `static (Context) -> String` device-code methods on the class holding the UUID constant. */
    val deviceCodeMethods: List<MethodDescriptor> = emptyList(),
    /** `static void(String)` methods that write the `oshin_sfglass_device` path. */
    val sfglassWriteMethods: List<MethodDescriptor> = emptyList(),
    val hookPoints: List<HookPoint> = emptyList(),
    val scanErrors: List<String> = emptyList()
) {
    fun summary(): String {
        return "deviceCode=${deviceCodeMethods.size} sfglassWrite=${sfglassWriteMethods.size} " +
            HookPointReport.countsSuffix(hookPoints, scanErrors)
    }
}
