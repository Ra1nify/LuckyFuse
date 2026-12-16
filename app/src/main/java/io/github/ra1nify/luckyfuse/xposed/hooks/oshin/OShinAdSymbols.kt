package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport

import io.github.ra1nify.luckyfuse.xposed.symbol.ClassDescriptor
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPoint
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointStatus
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor

/**
 * Resolved OShin carousel symbols.
 * Produced by [OShinAdResolver] and consumed by [OShinAdHook].
 */
data class OShinAdSymbols(
    /** `invokeSuspend()` of the class carrying the carousel URL literal. */
    val carouselFetch: MethodDescriptor? = null,
    /** Holder that owns the fetch coroutine and publishes the list. */
    val carouselHolder: ClassDescriptor? = null,
    /** No-arg void methods on the holder. */
    val carouselHolderMethods: List<MethodDescriptor> = emptyList(),
    /** Declared field count of the unobfuscated model; diagnostics only. */
    val modelFields: Int = 0,
    val hookPoints: List<HookPoint> = emptyList(),
    val scanErrors: List<String> = emptyList(),
    /** Resolution source: `cache` or `scan`; diagnostics only. */
    val source: String = "scan"
) {
    fun statusOf(name: String): HookPointStatus =
        hookPoints.firstOrNull { it.name == name }?.status ?: HookPointStatus.MISSING

    fun summary(): String {
        return "fetch=${carouselFetch != null} holder=${carouselHolder?.className ?: "-"} " +
            "holderMethods=${carouselHolderMethods.size} " +
            HookPointReport.countsSuffix(hookPoints, scanErrors)
    }
}
