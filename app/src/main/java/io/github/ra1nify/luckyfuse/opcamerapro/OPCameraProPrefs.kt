package io.github.ra1nify.luckyfuse.opcamerapro

import android.content.SharedPreferences

/** OPCameraPro remote preference keys; both switches default to false. */
object OPCameraProPrefs {

    const val PREFS_NAME = "app_config"

    private const val GATE_ENABLED_KEY_PREFIX = "opcamerapro_enabled_"
    private const val ACTIVATION_BYPASS_KEY_PREFIX = "opcamerapro_activation_bypass_"

    fun gateEnabledKey(packageName: String): String = "$GATE_ENABLED_KEY_PREFIX$packageName"

    fun activationBypassKey(packageName: String): String =
        "$ACTIVATION_BYPASS_KEY_PREFIX$packageName"

    fun isGateEnabled(prefs: SharedPreferences, packageName: String): Boolean =
        prefs.getBoolean(gateEnabledKey(packageName), false)

    fun isActivationBypassEnabled(prefs: SharedPreferences, packageName: String): Boolean =
        prefs.getBoolean(activationBypassKey(packageName), false)
}
