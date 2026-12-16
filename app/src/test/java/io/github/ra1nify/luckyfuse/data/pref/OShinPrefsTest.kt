package io.github.ra1nify.luckyfuse.data.pref

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OShinPrefsTest {

    private val pkg = "com.suqi8.oshin"

    private fun roundTrip(values: OShinPrefs.Values): OShinPrefs.Values {
        val prefs = FakeSharedPreferences()
        OShinPrefs.write(prefs.edit(), pkg, values).apply()
        return OShinPrefs.read(prefs, pkg)
    }

    @Test
    fun writeReadRoundTripPreservesValues() {
        val values = OShinPrefs.Values(
            adBlockEnabled = true,
            deviceCodeSpoofEnabled = true,
            widevineSpoofEnabled = true,
            androidIdSpoofEnabled = true,
            androidId = "0123456789abcdef",
            macSpoofEnabled = true,
            mac = "AA:BB:CC:DD:EE:FF",
            deviceNameSpoofEnabled = true,
            deviceName = "Pixel 9",
            serialSpoofEnabled = true,
            serial = "SN123",
            coolapkBlocked = true,
            skipSetupEnabled = true,
            removeCommunityEnabled = true,
            removeAssistantEnabled = true,
            deviceCodeMode = OShinPrefs.MODE_OVERRIDE,
            customDeviceCode = "ABCDEF0123456789ABCDEF01"
        )
        assertEquals(values, roundTrip(values))
    }

    @Test
    fun invalidStoredTextFallsBackToDefaults() {
        val prefs = FakeSharedPreferences()
        prefs.edit()
            .putString(OShinPrefs.key(OShinPrefs.KEY_ANDROID_ID, pkg), "not-hex")
            .putString(OShinPrefs.key(OShinPrefs.KEY_SERIAL, pkg), "")
            .apply()
        val read = OShinPrefs.read(prefs, pkg)
        assertEquals(OShinPrefs.DEFAULT_ANDROID_ID, read.androidId)
        assertEquals(OShinPrefs.DEFAULT_SERIAL, read.serial)
    }

    @Test
    fun effectiveDeviceCodeNullWhenDisabled() {
        val values = OShinPrefs.Values(deviceCodeSpoofEnabled = false)
        assertNull(values.effectiveDeviceCode)
    }

    @Test
    fun dynamicDeviceCodeMatchesDerivation() {
        val values = OShinPrefs.Values(
            deviceCodeSpoofEnabled = true,
            androidIdSpoofEnabled = true,
            androidId = "0123456789abcdef",
            deviceCodeMode = OShinPrefs.MODE_DYNAMIC
        )
        val code = values.effectiveDeviceCode
        assertEquals(OShinPrefs.deviceCode("0123456789abcdef"), code)
        assertEquals(OShinPrefs.DEVICE_CODE_LENGTH, code?.length)
        assertTrue(code!!.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun overrideDeviceCodeValidatedAndLowercased() {
        val valid = OShinPrefs.Values(
            deviceCodeSpoofEnabled = true,
            deviceCodeMode = OShinPrefs.MODE_OVERRIDE,
            customDeviceCode = "ABCDEF0123456789ABCDEF01"
        )
        assertEquals("abcdef0123456789abcdef01", valid.effectiveDeviceCode)

        val invalid = valid.copy(customDeviceCode = "xyz")
        assertNull(invalid.effectiveDeviceCode)
    }
}
