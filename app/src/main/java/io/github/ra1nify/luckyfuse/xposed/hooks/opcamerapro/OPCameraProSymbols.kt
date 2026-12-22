package io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro

import io.github.ra1nify.luckyfuse.xposed.symbol.HookPoint
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor

/** Resolved OPCameraPro symbols. */
data class OPCameraProSymbols(
    /** Gate method descriptor; null when unresolved. */
    val gate: MethodDescriptor? = null,
    /** Number of feature constants exposed by the gate enum. */
    val featureCount: Int = 0,
    /** Activation-code verifier `(String, String) -> boolean`; null when unresolved. */
    val activationVerifier: MethodDescriptor? = null,
    val hookPoints: List<HookPoint> = emptyList(),
    val scanErrors: List<String> = emptyList(),
    /** Resolution source: `cache` or `scan`. */
    val source: String = "scan"
) {
    fun summary(): String {
        return "gate=${gate != null} verifier=${activationVerifier != null} features=$featureCount " +
            HookPointReport.countsSuffix(hookPoints, scanErrors)
    }
}
