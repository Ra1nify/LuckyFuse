package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow

import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import io.github.libxposed.api.XposedModule

/** Hooks bbshow anti-Xposed checks. */
object BBShowAntiDetectHook {

    private const val TAG = "BBShowAntiDetectHook"

    /** Hook targets already installed in this process, keyed by class#method. */
    private val installedTargets: MutableSet<String> =
        java.util.Collections.synchronizedSet(HashSet<String>())

    private fun claim(key: String): Boolean = installedTargets.add(key)

    /** Hooks the APK signature check to return true. */
    fun hookSignatureVerificationBypass(
        module: XposedModule,
        classLoader: ClassLoader,
        symbols: BBShowSignatureCheckSymbols?
    ) {
        if (symbols == null) {
            LuckyLog.w(TAG, "HookPoint[signature-check] not resolved; bypass skipped (fail closed)")
            return
        }
        val key = "${symbols.target.className}#${symbols.target.methodName}"

        val method = symbols.target.restore(classLoader)
        if (method == null) {
            LuckyLog.w(TAG, "Fail-closed: $key no longer matches the host; bypass skipped")
            return
        }

        try {
            if (!claim("signature:$key")) return
            module.hookTracked(method, "bbshow-antidetect-0").intercept { true }
            LuckyLog.i(TAG, "HookPoint[signature-check] state=FOUND hooked $key() -> true")
        } catch (t: Throwable) {
            installedTargets.remove("signature:$key")
            LuckyLog.e(TAG, "HookPoint[signature-check] state=ERROR cannot hook $key", t)
        }
    }

    /** Hooks the resolved toast methods and drops anti-Xposed messages. */
    fun hookToastSuppression(
        module: XposedModule,
        classLoader: ClassLoader,
        targets: List<BBShowToastTarget>
    ) {
        if (targets.isEmpty()) {
            LuckyLog.w(TAG, "HookPoint[toast-targets] none resolved; toast suppression skipped")
            return
        }
        var hookCount = 0
        for (target in targets) {
            val descriptor = target.target
            val key = "toast:${descriptor.className}#${descriptor.methodName}"

            val method = descriptor.restore(classLoader)
            if (method == null) {
                LuckyLog.w(TAG, "Fail-closed: $key no longer matches the host; target skipped")
                continue
            }

            try {
                if (!claim(key)) continue
                module.hookTracked(method, "bbshow-antidetect-1").intercept { chain ->
                    val text = chain.args.getOrNull(target.textArgIndex) as? String
                    if (isAntiXposedText(text)) {
                        LuckyLog.w(TAG, "blocked anti-Xposed toast from $key")
                        null
                    } else {
                        chain.proceed()
                    }
                }
                hookCount++
                LuckyLog.i(TAG, "HookPoint[toast] state=FOUND hooked $key")
            } catch (t: Throwable) {
                installedTargets.remove(key)
                LuckyLog.e(TAG, "HookPoint[toast] state=ERROR cannot hook $key", t)
            }
        }
        LuckyLog.i(TAG, "toast suppression installed ($hookCount/${targets.size} targets)")
    }

    private fun isAntiXposedText(text: String?): Boolean {
        if (text == null) return false
        // Host anti-Xposed toast fragments.
        return text.contains("xposed", ignoreCase = true) ||
               text.contains("\u4e0d\u652f\u6301\u5728", ignoreCase = true) ||
               text.contains("\u8bf7\u7981\u7528", ignoreCase = true) ||
               text.contains("\u7528\u4e8e\u672cAPP", ignoreCase = true)
    }

    fun install(module: XposedModule, classLoader: ClassLoader, symbols: BBShowAntiDetectSymbols) {
        if (symbols.detector.restore(classLoader) == null) {
            LuckyLog.e(TAG, "Fail-closed: detector ${symbols.detector.className} no longer loadable")
            return
        }
        val resultClass = symbols.resultClass.restore(classLoader)
        if (resultClass == null) {
            LuckyLog.e(TAG, "Fail-closed: result class ${symbols.resultClass.className} no longer loadable")
            return
        }
        val resultConstructor = runCatching {
            resultClass.getDeclaredConstructor().apply { isAccessible = true }
        }.getOrNull()
        if (resultConstructor == null) {
            LuckyLog.e(TAG, "Fail-closed: result class ${resultClass.name} has no 0-arg constructor")
            return
        }

        var hookCount = 0

        // Detection methods: return a clean result.
        for (descriptor in symbols.detects) {
            val key = "detect:${descriptor.className}#${descriptor.methodName}"
            val method = descriptor.restore(classLoader)
            if (method == null) {
                LuckyLog.w(TAG, "Fail-closed: $key no longer matches the host; skipped")
                continue
            }
            if (!claim(key)) continue
            try {
                module.hookTracked(method, "bbshow-antidetect-2").intercept { chain ->
                    try {
                        resultConstructor.newInstance()
                    } catch (t: Throwable) {
                        chain.proceed()
                    }
                }
                hookCount++
                LuckyLog.i(TAG, "HookPoint[anti-detect] state=FOUND hooked $key")
            } catch (t: Throwable) {
                installedTargets.remove(key)
                LuckyLog.e(TAG, "HookPoint[anti-detect] state=ERROR cannot hook $key", t)
            }
        }

        // Aggregate method: return a clean map.
        val aggregateMethod = symbols.aggregate.restore(classLoader)
        if (aggregateMethod == null) {
            LuckyLog.w(TAG, "Fail-closed: aggregate ${symbols.aggregate.methodName} no longer matches the host; skipped")
        } else {
            val key = "aggregate:${symbols.aggregate.className}#${symbols.aggregate.methodName}"
            if (claim(key)) {
                try {
                    val cleanMap = mapOf(
                        "xposed" to false,
                        "substrate" to false,
                        "frida" to false,
                        "riru" to false
                    )
                    // Return a fresh map per call.
                    module.hookTracked(aggregateMethod, "bbshow-antidetect-3").intercept { HashMap(cleanMap) }
                    hookCount++
                    LuckyLog.i(TAG, "HookPoint[anti-detect-aggregate] state=FOUND hooked $key")
                } catch (t: Throwable) {
                    installedTargets.remove(key)
                    LuckyLog.e(TAG, "HookPoint[anti-detect-aggregate] state=ERROR cannot hook $key", t)
                }
            }
        }

        LuckyLog.i(TAG, "anti-detect hooks installed ($hookCount/${symbols.detects.size + 1} targets)")
    }
}
