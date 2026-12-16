package io.github.ra1nify.luckyfuse.xposed.hooks.oshin

import android.util.Log
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import io.github.ra1nify.luckyfuse.xposed.symbol.SymbolCache
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Resolves and caches the OShin settings facade class.
 * The facade exposes `static (String, boolean)` boolean accessors.
 */
object OShinSettingsStore {

    private const val TAG = "OShinSettingsStore"

    private const val RULE_VERSION = 1

    private const val CACHE_FILE = "luckyfuse_oshin_settings_store.json"

    private const val KEY_STORE = "store"

    private const val SEED = "is_first_launch"

    private val lock = Any()

    @Volatile
    private var memoKey: String? = null

    @Volatile
    private var memo: Class<*>? = null

    /** Resolves the settings facade class; returns null on failure. */
    fun resolve(
        env: HostEnv,
        classLoader: ClassLoader,
        report: HookPointReport
    ): Class<*>? {
        val key = env.fingerprint.toString()
        memo?.let { if (memoKey == key) return it }
        synchronized(lock) {
            memo?.let { if (memoKey == key) return it }
            val resolved = loadOrScan(env, classLoader, report)
            memo = resolved
            memoKey = key
            return resolved
        }
    }

    /** Returns the `static (String, boolean) -> void` boolean setter. */
    fun boolSetter(clazz: Class<*>): Method? = clazz.declaredMethods.firstOrNull { method ->
        Modifier.isStatic(method.modifiers) &&
            method.returnType == Void.TYPE &&
            method.parameterCount == 2 &&
            method.parameterTypes[0] == String::class.java &&
            method.parameterTypes[1] == java.lang.Boolean.TYPE
    }

    /** Returns the `static (String, boolean) -> boolean` boolean getter. */
    fun boolGetter(clazz: Class<*>): Method? = clazz.declaredMethods.firstOrNull { method ->
        Modifier.isStatic(method.modifiers) &&
            method.returnType == java.lang.Boolean.TYPE &&
            method.parameterCount == 2 &&
            method.parameterTypes[0] == String::class.java &&
            method.parameterTypes[1] == java.lang.Boolean.TYPE
    }

    private fun loadOrScan(
        env: HostEnv,
        classLoader: ClassLoader,
        report: HookPointReport
    ): Class<*>? {
        val cache = SymbolCache.create(env.dataDir, CACHE_FILE, TAG)
        cache.load(RULE_VERSION, env.fingerprint)
            ?.optString(KEY_STORE, "")
            ?.takeIf { it.isNotEmpty() }
            ?.let { name ->
                runCatching { Class.forName(name, false, classLoader) }.getOrNull()
                    ?.takeIf { boolSetter(it) != null }
                    ?.let { return it }
            }

        var found: Class<*>? = null
        DexKitSession.withBridge(env.fingerprint.sourceDir, report, "settings-store-scan") { bridge ->
            found = scan(classLoader, bridge, report)
        }
        found?.let {
            cache.save(RULE_VERSION, env.fingerprint, JSONObject().put(KEY_STORE, it.name))
            Log.i(TAG, "settings store: ${it.name}")
        }
        return found
    }

    private fun scan(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): Class<*>? {
        if (bridge == null) {
            report.error("settings-store", "DexKit unavailable")
            return null
        }
        val seeds = bridge.findClass {
            matcher {
                usingStrings(SEED)
            }
        }
        if (seeds.isEmpty()) {
            report.missing("settings-store", "no class carries \"$SEED\"")
            return null
        }
        val candidates = seeds.mapNotNull { data ->
            runCatching { data.getInstance(classLoader) }.getOrNull()
                ?.takeIf { boolSetter(it) != null }
        }
        if (candidates.isEmpty()) {
            report.missing(
                "settings-store",
                "${seeds.size} class(es) use \"$SEED\" but none declares static (String,boolean)->void"
            )
            return null
        }
        if (candidates.size > 1) {
            report.error(
                "settings-store",
                "ambiguous: " + candidates.joinToString { it.name }
            )
            return null
        }
        val store = candidates.single()
        report.found("settings-store", store.name)
        return store
    }
}
