package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow

import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hooks bbshow gate flags and returns true while the user is logged in; otherwise proceeds.
 */
object BBShowGateHook {

    private const val TAG = "BBShowGateHook"

    /** Gate flags already hooked in this process. */
    private val installedTargets: MutableSet<String> =
        java.util.Collections.synchronizedSet(HashSet<String>())

    /** True while this thread is already inside a login probe. */
    private val probing = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    /** Reports a login probe failure once per process. */
    private val probeFailureLogged = AtomicBoolean(false)

    /** How long a successful login probe result stays cached. */
    private const val PROBE_TTL_MS = 1_000L

    @Volatile
    private var probeCachedLoggedIn = false

    @Volatile
    private var probeCachedAtMs = 0L

    fun install(module: XposedModule, classLoader: ClassLoader, symbols: BBShowGateSymbols) {
        // Install only when at least one login probe restores.
        val midMethod = symbols.midProbe?.restore(classLoader)
        val accountMethod = symbols.accountProbe?.restore(classLoader)
        if (midMethod == null && accountMethod == null) {
            LuckyLog.e(TAG, "Fail-closed: no login probe restorable; gate bypass not installed")
            return
        }

        var hookCount = 0
        for (descriptor in symbols.gates) {
            val key = "${descriptor.className}#${descriptor.methodName}"
            val method = descriptor.restore(classLoader)
            if (method == null) {
                LuckyLog.w(TAG, "Fail-closed: $key no longer matches the host; skipped")
                continue
            }
            if (!installedTargets.add(key)) continue
            try {
                module.hookTracked(method, "bbshow-gate-0").intercept { chain ->
                    if (probing.get() == true) {
                        // Re-entry from the login probe proceeds.
                        chain.proceed()
                    } else if (isProbeCacheFresh()) {
                        if (probeCachedLoggedIn) true else chain.proceed()
                    } else {
                        probing.set(true)
                        try {
                            val loggedIn = isUserLoggedIn(midMethod, accountMethod)
                            probeCachedLoggedIn = loggedIn
                            probeCachedAtMs = android.os.SystemClock.elapsedRealtime()
                            if (loggedIn) true else chain.proceed()
                        } finally {
                            probing.remove()
                        }
                    }
                }
                hookCount++
                LuckyLog.i(TAG, "HookPoint[gate] state=FOUND hooked $key")
            } catch (t: Throwable) {
                installedTargets.remove(key)
                LuckyLog.e(TAG, "HookPoint[gate] state=ERROR cannot hook $key", t)
            }
        }

        LuckyLog.i(TAG, "gate bypass installed ($hookCount/${symbols.gates.size} flags)")
    }

    private fun isProbeCacheFresh(): Boolean =
        android.os.SystemClock.elapsedRealtime() - probeCachedAtMs < PROBE_TTL_MS

    private fun isUserLoggedIn(midMethod: Method?, accountMethod: Method?): Boolean {
        try {
            if (midMethod != null) {
                val mid = (midMethod.invoke(null) as? Long) ?: 0L
                if (mid > 0L) return true
            }
            if (accountMethod != null) {
                val account = accountMethod.invoke(null)
                if (account != null) return true
            }
        } catch (t: Throwable) {
            if (probeFailureLogged.compareAndSet(false, true)) {
                LuckyLog.w(
                    TAG,
                    "login probe failed: ${t.javaClass.simpleName}: ${t.message}; " +
                        "gates fall back to the host result"
                )
            }
        }
        return false
    }
}
