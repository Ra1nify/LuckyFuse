package io.github.ra1nify.luckyfuse.data.pref

import android.content.SharedPreferences

/** Minimal in-memory [SharedPreferences] for pure-JVM unit tests. */
class FakeSharedPreferences : SharedPreferences {

    private val map = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map.toMutableMap()

    override fun getString(key: String, defValue: String?): String? =
        map[key] as? String ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        map[key] as? MutableSet<String> ?: defValues

    override fun getInt(key: String, defValue: Int): Int = map[key] as? Int ?: defValue

    override fun getLong(key: String, defValue: Long): Long = map[key] as? Long ?: defValue

    override fun getFloat(key: String, defValue: Float): Float = map[key] as? Float ?: defValue

    override fun getBoolean(key: String, defValue: Boolean): Boolean =
        map[key] as? Boolean ?: defValue

    override fun contains(key: String): Boolean = map.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) = Unit

    inner class Editor : SharedPreferences.Editor {

        private val updates = mutableMapOf<String, Any?>()
        private var clearAll = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor =
            apply { updates[key] = value }

        override fun putStringSet(
            key: String,
            values: MutableSet<String>?
        ): SharedPreferences.Editor = apply { updates[key] = values }

        override fun putInt(key: String, value: Int): SharedPreferences.Editor =
            apply { updates[key] = value }

        override fun putLong(key: String, value: Long): SharedPreferences.Editor =
            apply { updates[key] = value }

        override fun putFloat(key: String, value: Float): SharedPreferences.Editor =
            apply { updates[key] = value }

        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor =
            apply { updates[key] = value }

        override fun remove(key: String): SharedPreferences.Editor =
            apply { updates[key] = REMOVED }

        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }

        override fun commit(): Boolean {
            applyUpdates()
            return true
        }

        override fun apply() = applyUpdates()

        private fun applyUpdates() {
            if (clearAll) map.clear()
            for ((key, value) in updates) {
                if (value === REMOVED) map.remove(key) else map[key] = value
            }
        }

        private val REMOVED = Any()
    }
}
