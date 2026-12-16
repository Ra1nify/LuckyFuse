package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.util.Log
import io.github.libxposed.api.XposedModule

/**
 * Hooks bbshow anti-Xposed checks: signature verification, toast suppression and risk detection.
 */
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
            Log.w(TAG, "HookPoint[signature-check] not resolved; bypass skipped (fail closed)")
            return
        }
        val key = "${symbols.target.className}#${symbols.target.methodName}"

        val method = symbols.target.restore(classLoader)
        if (method == null) {
            Log.w(TAG, "Fail-closed: $key no longer matches the host; bypass skipped")
            return
        }

        try {
            if (!claim("signature:$key")) return
            module.hookTracked(method, "bbshow-antidetect-0").intercept { true }
            Log.i(TAG, "HookPoint[signature-check] state=FOUND hooked $key() -> true")
        } catch (t: Throwable) {
            installedTargets.remove("signature:$key")
            Log.e(TAG, "HookPoint[signature-check] state=ERROR cannot hook $key", t)
        }
    }

    /** Hooks the resolved toast methods and drops anti-Xposed messages. */
    fun hookToastSuppression(
        module: XposedModule,
        classLoader: ClassLoader,
        targets: List<BBShowToastTarget>
    ) {
        if (targets.isEmpty()) {
            Log.w(TAG, "HookPoint[toast-targets] none resolved; toast suppression skipped")
            return
        }
        var hookCount = 0
        for (target in targets) {
            val descriptor = target.target
            val key = "toast:${descriptor.className}#${descriptor.methodName}"

            val method = descriptor.restore(classLoader)
            if (method == null) {
                Log.w(TAG, "Fail-closed: $key no longer matches the host; target skipped")
                continue
            }

            try {
                if (!claim(key)) continue
                module.hookTracked(method, "bbshow-antidetect-1").intercept { chain ->
                    val text = chain.args.getOrNull(target.textArgIndex) as? String
                    if (isAntiXposedText(text)) {
                        Log.w(TAG, "blocked anti-Xposed toast from $key")
                        null
                    } else {
                        chain.proceed()
                    }
                }
                hookCount++
                Log.i(TAG, "HookPoint[toast] state=FOUND hooked $key")
            } catch (t: Throwable) {
                installedTargets.remove(key)
                Log.e(TAG, "HookPoint[toast] state=ERROR cannot hook $key", t)
            }
        }
        Log.i(TAG, "toast suppression installed ($hookCount/${targets.size} targets)")
    }

    private fun isAntiXposedText(text: String?): Boolean {
        if (text == null) return false
        // Host toast fragments; they must match the host message text.
        return text.contains("xposed", ignoreCase = true) ||
               text.contains("不支持在", ignoreCase = true) ||
               text.contains("请禁用", ignoreCase = true) ||
               text.contains("用于本APP", ignoreCase = true)
    }

    fun install(module: XposedModule, classLoader: ClassLoader, symbols: BBShowAntiDetectSymbols) {
        if (symbols.detector.restore(classLoader) == null) {
            Log.e(TAG, "Fail-closed: detector ${symbols.detector.className} no longer loadable")
            return
        }
        val resultClass = symbols.resultClass.restore(classLoader)
        if (resultClass == null) {
            Log.e(TAG, "Fail-closed: result class ${symbols.resultClass.className} no longer loadable")
            return
        }
        val resultConstructor = runCatching {
            resultClass.getDeclaredConstructor().apply { isAccessible = true }
        }.getOrNull()
        if (resultConstructor == null) {
            Log.e(TAG, "Fail-closed: result class ${resultClass.name} has no 0-arg constructor")
            return
        }

        var hookCount = 0

        // 1. Detection methods: return a clean result instance.
        for (descriptor in symbols.detects) {
            val key = "detect:${descriptor.className}#${descriptor.methodName}"
            val method = descriptor.restore(classLoader)
            if (method == null) {
                Log.w(TAG, "Fail-closed: $key no longer matches the host; skipped")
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
                Log.i(TAG, "HookPoint[anti-detect] state=FOUND hooked $key")
            } catch (t: Throwable) {
                installedTargets.remove(key)
                Log.e(TAG, "HookPoint[anti-detect] state=ERROR cannot hook $key", t)
            }
        }

        // 2. Aggregate method: hand back a clean detection map.
        val aggregateMethod = symbols.aggregate.restore(classLoader)
        if (aggregateMethod == null) {
            Log.w(TAG, "Fail-closed: aggregate ${symbols.aggregate.methodName} no longer matches the host; skipped")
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
                    // Fresh copy per call: a host-side mutation must not pollute later calls.
                    module.hookTracked(aggregateMethod, "bbshow-antidetect-3").intercept { HashMap(cleanMap) }
                    hookCount++
                    Log.i(TAG, "HookPoint[anti-detect-aggregate] state=FOUND hooked $key")
                } catch (t: Throwable) {
                    installedTargets.remove(key)
                    Log.e(TAG, "HookPoint[anti-detect-aggregate] state=ERROR cannot hook $key", t)
                }
            }
        }

        Log.i(TAG, "anti-detect hooks installed ($hookCount/${symbols.detects.size + 1} targets)")
    }
}
