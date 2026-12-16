package io.github.ra1nify.luckyfuse.data.pref

import android.content.SharedPreferences
import java.security.MessageDigest
import java.util.Locale

/**
 * OShin information disguise: config keys, defaults, validation and derived values.
 * Shared by the UI and hook sides through LSPosed remote prefs `app_config`.
 */
object OShinPrefs {

    const val PREFS_NAME = "app_config"

    // Key base names; actual keys are `<base>_<host package>`.
    const val KEY_AD_BLOCK = "oshin_ad_block"
    const val KEY_DEVICE_CODE_SPOOF = "oshin_spoof_device_code"
    const val KEY_WIDEVINE_SPOOF = "oshin_spoof_widevine"
    const val KEY_ANDROID_ID_SPOOF = "oshin_spoof_android_id"
    const val KEY_ANDROID_ID = "oshin_custom_android_id"
    const val KEY_MAC_SPOOF = "oshin_spoof_mac"
    const val KEY_MAC = "oshin_custom_mac"
    const val KEY_DEVICE_NAME_SPOOF = "oshin_spoof_device_name"
    const val KEY_DEVICE_NAME = "oshin_custom_device_name"
    const val KEY_SERIAL_SPOOF = "oshin_spoof_serial"
    const val KEY_SERIAL = "oshin_custom_serial"
    const val KEY_COOLAPK_BLOCK = "oshin_block_coolapk"
    const val KEY_SKIP_SETUP = "oshin_skip_setup"
    const val KEY_REMOVE_COMMUNITY = "oshin_remove_community"
    const val KEY_REMOVE_ASSISTANT = "oshin_remove_assistant"
    const val KEY_DEVICE_CODE_MODE = "oshin_device_code_mode"
    const val KEY_CUSTOM_DEVICE_CODE = "oshin_custom_device_code"

    /** Device-code mode: use the 24-hex code provided by the user. */
    const val MODE_OVERRIDE = "override"

    /** Device-code mode: derive from segments A and B using the host algorithm. */
    const val MODE_DYNAMIC = "dynamic"

    // Default values shared with the UI placeholders.
    const val DEFAULT_ANDROID_ID = "aaaaaaaaaaaaaaaa"
    const val DEFAULT_MAC = "00:00:00:00:00:00"
    const val DEFAULT_DEVICE_NAME = "OShit"
    const val DEFAULT_SERIAL = "unknown"

    /** Maximum custom text length. */
    private const val MAX_TEXT_LENGTH = 64

    /** Hex representation of the spoofed 32-byte all-zero Widevine `deviceUniqueId`. */
    const val SPOOFED_DRM_HEX =
        "0000000000000000000000000000000000000000000000000000000000000000"

    /** Device-code length in hex characters. */
    const val DEVICE_CODE_LENGTH = 24

    private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

    fun key(base: String, packageName: String): String = "${base}_$packageName"

    // Validation.

    fun isValidAndroidId(value: String): Boolean =
        value.length == 16 && value.all { it.isHexDigit() }

    fun isValidMac(value: String): Boolean = MAC_REGEX.matches(value)

    fun isValidText(value: String): Boolean =
        value.isNotBlank() && value.length <= MAX_TEXT_LENGTH && !value.contains('\n')

    /** Validates an Override-mode device code: exactly [DEVICE_CODE_LENGTH] hex chars. */
    fun isValidDeviceCode(value: String): Boolean =
        value.length == DEVICE_CODE_LENGTH && value.all { it.isHexDigit() }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    // Derived device code.

    /** Returns `sha256(A|B)` truncated to 24 hex chars; A is the spoofed Widevine segment. */
    fun deviceCode(androidId: String): String {
        val input = "$SPOOFED_DRM_HEX|$androidId"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(DEVICE_CODE_LENGTH) {
            for (index in 0 until DEVICE_CODE_LENGTH / 2) {
                append(String.format(Locale.ROOT, "%02x", digest[index]))
            }
        }
    }

    // Read / write.

    /** Complete OShin config snapshot with effective values. */
    data class Values(
        val adBlockEnabled: Boolean = false,
        val deviceCodeSpoofEnabled: Boolean = false,
        val widevineSpoofEnabled: Boolean = false,
        val androidIdSpoofEnabled: Boolean = false,
        val androidId: String = OShinPrefs.DEFAULT_ANDROID_ID,
        val macSpoofEnabled: Boolean = false,
        val mac: String = OShinPrefs.DEFAULT_MAC,
        val deviceNameSpoofEnabled: Boolean = false,
        val deviceName: String = OShinPrefs.DEFAULT_DEVICE_NAME,
        val serialSpoofEnabled: Boolean = false,
        val serial: String = OShinPrefs.DEFAULT_SERIAL,
        val coolapkBlocked: Boolean = false,
        val skipSetupEnabled: Boolean = false,
        val removeCommunityEnabled: Boolean = false,
        val removeAssistantEnabled: Boolean = false,
        val deviceCodeMode: String = OShinPrefs.MODE_DYNAMIC,
        val customDeviceCode: String = ""
    ) {
        /** Device code derived from segments A and B; null when disabled. Computed once per instance. */
        val derivedDeviceCode: String? by lazy {
            if (deviceCodeSpoofEnabled && androidIdSpoofEnabled) {
                OShinPrefs.deviceCode(androidId)
            } else {
                null
            }
        }

        /** Whether any information disguise switch is enabled. */
        val anyDisguiseEnabled: Boolean
            get() = deviceCodeSpoofEnabled || widevineSpoofEnabled || androidIdSpoofEnabled ||
                macSpoofEnabled || deviceNameSpoofEnabled || serialSpoofEnabled || coolapkBlocked

        /** Whether any hook group needs to be installed in `onPackageReady`. */
        val anyHookEnabled: Boolean
            get() = adBlockEnabled || anyDisguiseEnabled || removeCommunityEnabled ||
                removeAssistantEnabled

        /**
         * Device code returned to the host; null when the switch is off or the value is invalid.
         * Computed once per instance, so hook callbacks do not re-hash on every call.
         */
        val effectiveDeviceCode: String? by lazy {
            when {
                !deviceCodeSpoofEnabled -> null
                deviceCodeMode == OShinPrefs.MODE_OVERRIDE -> {
                    customDeviceCode.takeIf { OShinPrefs.isValidDeviceCode(it) }?.lowercase()
                }
                else -> derivedDeviceCode
            }
        }
    }

    fun read(prefs: SharedPreferences, packageName: String): Values = Values(
        adBlockEnabled = prefs.getBoolean(key(KEY_AD_BLOCK, packageName), false),
        deviceCodeSpoofEnabled = prefs.getBoolean(key(KEY_DEVICE_CODE_SPOOF, packageName), false),
        widevineSpoofEnabled = prefs.getBoolean(key(KEY_WIDEVINE_SPOOF, packageName), false),
        androidIdSpoofEnabled = prefs.getBoolean(key(KEY_ANDROID_ID_SPOOF, packageName), false),
        androidId = prefs.validText(key(KEY_ANDROID_ID, packageName), ::isValidAndroidId, DEFAULT_ANDROID_ID),
        macSpoofEnabled = prefs.getBoolean(key(KEY_MAC_SPOOF, packageName), false),
        mac = prefs.validText(key(KEY_MAC, packageName), ::isValidMac, DEFAULT_MAC),
        deviceNameSpoofEnabled = prefs.getBoolean(key(KEY_DEVICE_NAME_SPOOF, packageName), false),
        deviceName = prefs.validText(key(KEY_DEVICE_NAME, packageName), ::isValidText, DEFAULT_DEVICE_NAME),
        serialSpoofEnabled = prefs.getBoolean(key(KEY_SERIAL_SPOOF, packageName), false),
        serial = prefs.validText(key(KEY_SERIAL, packageName), ::isValidText, DEFAULT_SERIAL),
        coolapkBlocked = prefs.getBoolean(key(KEY_COOLAPK_BLOCK, packageName), false),
        skipSetupEnabled = prefs.getBoolean(key(KEY_SKIP_SETUP, packageName), false),
        removeCommunityEnabled = prefs.getBoolean(key(KEY_REMOVE_COMMUNITY, packageName), false),
        removeAssistantEnabled = prefs.getBoolean(key(KEY_REMOVE_ASSISTANT, packageName), false),
        deviceCodeMode = prefs.deviceCodeMode(packageName),
        customDeviceCode = prefs.getString(key(KEY_CUSTOM_DEVICE_CODE, packageName), null)
            ?.trim()
            .orEmpty()
    )

    fun write(
        editor: SharedPreferences.Editor,
        packageName: String,
        values: Values
    ): SharedPreferences.Editor = editor
        .putBoolean(key(KEY_AD_BLOCK, packageName), values.adBlockEnabled)
        .putBoolean(key(KEY_DEVICE_CODE_SPOOF, packageName), values.deviceCodeSpoofEnabled)
        .putBoolean(key(KEY_WIDEVINE_SPOOF, packageName), values.widevineSpoofEnabled)
        .putBoolean(key(KEY_ANDROID_ID_SPOOF, packageName), values.androidIdSpoofEnabled)
        .putString(key(KEY_ANDROID_ID, packageName), values.androidId)
        .putBoolean(key(KEY_MAC_SPOOF, packageName), values.macSpoofEnabled)
        .putString(key(KEY_MAC, packageName), values.mac)
        .putBoolean(key(KEY_DEVICE_NAME_SPOOF, packageName), values.deviceNameSpoofEnabled)
        .putString(key(KEY_DEVICE_NAME, packageName), values.deviceName)
        .putBoolean(key(KEY_SERIAL_SPOOF, packageName), values.serialSpoofEnabled)
        .putString(key(KEY_SERIAL, packageName), values.serial)
        .putBoolean(key(KEY_COOLAPK_BLOCK, packageName), values.coolapkBlocked)
        .putBoolean(key(KEY_SKIP_SETUP, packageName), values.skipSetupEnabled)
        .putBoolean(key(KEY_REMOVE_COMMUNITY, packageName), values.removeCommunityEnabled)
        .putBoolean(key(KEY_REMOVE_ASSISTANT, packageName), values.removeAssistantEnabled)
        .putString(key(KEY_DEVICE_CODE_MODE, packageName), values.deviceCodeMode)
        .putString(key(KEY_CUSTOM_DEVICE_CODE, packageName), values.customDeviceCode)

    /** Accepts only the two known modes; other values fall back to Dynamic. */
    private fun SharedPreferences.deviceCodeMode(packageName: String): String {
        val raw = getString(key(KEY_DEVICE_CODE_MODE, packageName), null)
        return if (raw == MODE_OVERRIDE) MODE_OVERRIDE else MODE_DYNAMIC
    }

    /** Reads and validates a string config value; missing or invalid values use [fallback]. */
    private fun SharedPreferences.validText(
        key: String,
        validate: (String) -> Boolean,
        fallback: String
    ): String {
        val raw = getString(key, null)?.trim()
        return if (raw != null && validate(raw)) raw else fallback
    }
}

