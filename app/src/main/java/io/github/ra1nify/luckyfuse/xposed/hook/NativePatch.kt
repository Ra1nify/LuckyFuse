package io.github.ra1nify.luckyfuse.xposed.hook

import android.util.Log

/**
 * JNI bridge to ShadowHook.
 *
 * The native library is loaded lazily; a missing library or a failed load leaves every entry point
 * returning a failure code so callers can fail closed.
 */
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
                Log.e(TAG, "cannot load lib$LIBRARY.so", t)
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

    /**
     * Installs the syscall hook that swallows guard-initiated `exit_group` calls.
     *
     * @return 0 on success, non-zero otherwise.
     */
    @Deprecated("Syscall exit-block is deprecated: it only skips exit_group and does not restore revanced features. Use gate bypass + guard-hide (.data neutralization) instead.")
    fun installGuardExitBlock(): Int {
        if (!ensureLoaded()) return -1
        return runCatching { installGuardExitBlockNative() }.getOrElse { t ->
            Log.e(TAG, "installGuardExitBlock failed", t)
            -1
        }
    }

    /**
     * Removes the guard exit block installed by [installGuardExitBlock].
     *
     * Must succeed before a hot reload is approved, so no native callback outlives
     * the old generation's classloader.
     *
     * @return 0 on success, non-zero otherwise.
     */
    @Deprecated("Syscall exit-block is deprecated: it only skips exit_group and does not restore revanced features. Use gate bypass + guard-hide (.data neutralization) instead.")
    fun uninstallGuardExitBlock(): Int {
        if (!ensureLoaded()) return -1
        return runCatching { uninstallGuardExitBlockNative() }.getOrElse { t ->
            Log.e(TAG, "uninstallGuardExitBlock failed", t)
            -1
        }
    }

    /** How many guard exit attempts the hook has swallowed. */
    @Deprecated("Syscall exit-block is deprecated: it only skips exit_group and does not restore revanced features. Use gate bypass + guard-hide (.data neutralization) instead.")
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
