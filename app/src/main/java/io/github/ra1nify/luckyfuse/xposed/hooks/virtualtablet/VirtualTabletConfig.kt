package io.github.ra1nify.luckyfuse.xposed.hooks.virtualtablet

import io.github.libxposed.api.XposedModule

/** VirtualTablet subscription bypass configuration. */
object VirtualTabletConfig {
    
    private const val PREFS_NAME = "app_config"
    
    private fun prefKey(key: String, pkg: String) = "${key}_$pkg"
    
    /** Returns whether subscription bypass is enabled for the package. */
    fun isSubscriptionBypassEnabled(module: XposedModule, packageName: String): Boolean {
        return try {
            val prefs = module.getRemotePreferences(PREFS_NAME)
            prefs.getBoolean(prefKey("vt_enabled", packageName), false)
        } catch (t: Throwable) {
            false
        }
    }
}
