package io.github.ra1nify.luckyfuse.xposed.hooks.oshin

import android.os.SystemClock
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.data.pref.OShinPrefs
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages

/**
 * OShin hook-side config reader with a one-second snapshot TTL.
 * Read failures, package mismatches and invalid values fall back to all-off defaults.
 */
object OShinConfig {

    private const val TAG = "OShinConfig"

    /** Snapshot lifetime in milliseconds. */
    private const val TTL_MS = 1_000L

    private val lock = Any()

    /** One atomically published snapshot: values, owning package and capture time. */
    private class Snapshot(
        val values: OShinPrefs.Values,
        val packageName: String,
        val capturedAt: Long
    )

    @Volatile
    private var snapshot: Snapshot? = null

    /** Returns the current config snapshot. */
    fun values(module: XposedModule, packageName: String): OShinPrefs.Values {
        val now = SystemClock.elapsedRealtime()
        snapshot?.let { snap ->
            if (snap.packageName == packageName && now - snap.capturedAt < TTL_MS) {
                return snap.values
            }
        }
        return synchronized(lock) {
            val current = snapshot
            val recheckedAt = SystemClock.elapsedRealtime()
            if (current != null && current.packageName == packageName &&
                recheckedAt - current.capturedAt < TTL_MS
            ) {
                return@synchronized current.values
            }
            readOrFailClosed(module, packageName).also { fresh ->
                snapshot = Snapshot(fresh, packageName, recheckedAt)
            }
        }
    }

    private fun readOrFailClosed(module: XposedModule, packageName: String): OShinPrefs.Values {
        if (packageName != SpecPackages.OSHIN) return OShinPrefs.Values()
        return try {
            val prefs = module.getRemotePreferences(OShinPrefs.PREFS_NAME)
            OShinPrefs.read(prefs, packageName)
        } catch (t: Throwable) {
            android.util.Log.w(TAG, "config read failed, failing closed (${t.javaClass.simpleName})")
            OShinPrefs.Values()
        }
    }
}
