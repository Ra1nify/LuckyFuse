package io.github.ra1nify.luckyfuse.opcamerapro

import android.content.SharedPreferences

/**
 * OPCameraPro adapter switch stored in remote prefs `app_config`.
 * Key: `opcamerapro_enabled_<pkg>`; off by default.
 */
object OPCameraProPrefs {

    const val PREFS_NAME = "app_config"

    private const val ENABLED_KEY_PREFIX = "opcamerapro_enabled_"

    fun enabledKey(packageName: String): String = "$ENABLED_KEY_PREFIX$packageName"

    fun isEnabled(prefs: SharedPreferences, packageName: String): Boolean =
        prefs.getBoolean(enabledKey(packageName), false)
}
