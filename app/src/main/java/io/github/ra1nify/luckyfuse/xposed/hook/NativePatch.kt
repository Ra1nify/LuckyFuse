package io.github.ra1nify.luckyfuse.xposed.hook

import io.github.ra1nify.luckyfuse.logging.LuckyLog

/** JNI bridge to ShadowHook; lazy-loaded with fail-closed return codes. */
internal object NativePatch {

    private const val TAG = "NativePatch"

    private const val LIBRARY = "luckyfuse"

    @Volatile
    private var loaded: Boolean? = null

    /** Loads the native library once. Returns whether it is usable. */
    fun ensureLoaded(): Boolean {
        loaded?.let { return it }
        synchronized(this) {
            loaded?.let { return it }
            val ok = try {
                System.loadLibrary(LIBRARY)
                true
            } catch (t: Throwable) {
                LuckyLog.e(TAG, "cannot load lib$LIBRARY.so", t)
                false
            }
            loaded = ok
            return ok
        }
    }

    /** ShadowHook version string, or null when the library is unavailable. */
    fun version(): String? {
        if (!ensureLoaded()) return null
        return runCatching { versionNative() }.getOrNull()
    }

    /** Installs the syscall hook that swallows guard `exit_group` calls; returns 0 on success. */
    @Deprecated("Use gate bypass + guard-hide instead.")
    fun installGuardExitBlock(): Int {
        if (!ensureLoaded()) return -1
        return runCatching { installGuardExitBlockNative() }.getOrElse { t ->
            LuckyLog.e(TAG, "installGuardExitBlock failed", t)
            -1
        }
    }

    /** Removes the guard exit block; returns 0 on success. */
    @Deprecated("Use gate bypass + guard-hide instead.")
    fun uninstallGuardExitBlock(): Int {
        if (!ensureLoaded()) return -1
        return runCatching { uninstallGuardExitBlockNative() }.getOrElse { t ->
            LuckyLog.e(TAG, "uninstallGuardExitBlock failed", t)
            -1
        }
    }

    /** How many guard exit attempts the hook has swallowed. */
    @Deprecated("Use gate bypass + guard-hide instead.")
    fun blockedExitCount(): Int {
        if (!ensureLoaded()) return -1
        return runCatching { blockedExitCountNative() }.getOrDefault(-1)
    }

    @JvmStatic
    private external fun installGuardExitBlockNative(): Int

    @JvmStatic
    private external fun uninstallGuardExitBlockNative(): Int

    @JvmStatic
    private external fun blockedExitCountNative(): Int

    @JvmStatic
    private external fun versionNative(): String
}
