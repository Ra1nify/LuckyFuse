package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport

import io.github.ra1nify.luckyfuse.xposed.symbol.ClassDescriptor
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPoint
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointStatus
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor

/**
 * Resolved bbshow symbols produced by [BBShowSymbolResolver].
 */

/** Gate (login-gated feature) symbols. Every entry in [gates] is a 0-arg static boolean flag. */
data class BBShowGateSymbols(
    val gateClass: ClassDescriptor,
    val gates: List<MethodDescriptor>,
    val midProbe: MethodDescriptor?,
    val accountProbe: MethodDescriptor?
)

/** Anti-Xposed risk-detection symbols. */
data class BBShowAntiDetectSymbols(
    val detector: ClassDescriptor,
    val detects: List<MethodDescriptor>,
    val aggregate: MethodDescriptor,
    val resultClass: ClassDescriptor
)

/** APK signature / integrity check bypass point. */
data class BBShowSignatureCheckSymbols(val target: MethodDescriptor)

/** One toast-suppression target plus the pre-computed index of its message argument. */
data class BBShowToastTarget(
    val target: MethodDescriptor,
    val textArgIndex: Int
)

/** The patch's native guard library discovered from the host DEX. */
data class BBShowGuardLoader(
    /** Literal passed to `System.loadLibrary`. */
    val libraryName: String,
    /** Declaring class of the load call site, or null when only the name is known. */
    val className: String?,
    /** Declared method of the load call site, or null. */
    val methodName: String?
)

/** Whether the host is a patched client and the evidence for it. */
data class BBShowClientTraits(
    val isModClient: Boolean,
    val evidence: List<String>
)

/** Symbols and scan report of one resolution. */
data class BBShowSymbols(
    val clientTraits: BBShowClientTraits,
    val gate: BBShowGateSymbols? = null,
    val antiDetect: BBShowAntiDetectSymbols? = null,
    val signatureCheck: BBShowSignatureCheckSymbols? = null,
    val toastTargets: List<BBShowToastTarget> = emptyList(),
    /** Native guard library; null when none is known. */
    val guardLoader: BBShowGuardLoader? = null,
    val hookPoints: List<HookPoint> = emptyList(),
    val scanErrors: List<String> = emptyList(),
    /** `cache` or `scan`; diagnostics only. */
    val source: String = "scan"
) {
    fun statusOf(name: String): HookPointStatus =
        hookPoints.firstOrNull { it.name == name }?.status ?: HookPointStatus.MISSING

    /** One-line summary for the log. */
    fun summary(): String {
        val mode = if (clientTraits.isModClient) "patched" else "official"
        return "traits=$mode " + HookPointReport.countsSuffix(hookPoints, scanErrors)
    }
}
