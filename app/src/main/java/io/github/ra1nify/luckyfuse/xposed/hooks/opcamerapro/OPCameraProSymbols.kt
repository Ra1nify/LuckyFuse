package io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport

import io.github.ra1nify.luckyfuse.xposed.symbol.HookPoint
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointStatus
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor

/**
 * Resolved OPCameraPro symbols: the gate descriptor, feature count, hook point states and scan errors.
 */
data class OPCameraProSymbols(
    /** Gate method descriptor; null means no hook installed. */
    val gate: MethodDescriptor? = null,
    /** Number of feature constants exposed by the gate enum. */
    val featureCount: Int = 0,
    val hookPoints: List<HookPoint> = emptyList(),
    val scanErrors: List<String> = emptyList(),
    /** Resolution source: `cache` or `scan`. */
    val source: String = "scan"
) {
    fun statusOf(name: String): HookPointStatus =
        hookPoints.firstOrNull { it.name == name }?.status ?: HookPointStatus.MISSING

    fun summary(): String {
        return "gate=${gate != null} features=$featureCount " +
            HookPointReport.countsSuffix(hookPoints, scanErrors)
    }
}
