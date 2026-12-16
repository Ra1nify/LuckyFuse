package io.github.ra1nify.luckyfuse.xposed.symbol

import android.util.Log
import org.json.JSONObject

/**
 * Shared memo + file-cache skeleton for per-host symbol resolvers.
 *
 * Subclasses supply the host-specific [restore]/[scan]/[persist] trio; this base owns the
 * fingerprint-keyed in-process memo, the [SymbolCache] load/save orchestration and the
 * single-flight lock, so every resolver restores and rescans identically.
 */
abstract class CachedSymbolResolver<T>(
    private val tag: String,
    private val cacheFile: String,
    private val ruleVersion: Int
) {

    private val lock = Any()

    @Volatile
    private var memoKey: String? = null

    @Volatile
    private var memo: T? = null

    /** Resolves the symbols for [env]; memo hits return without touching the cache file. */
    fun resolve(env: HostEnv, classLoader: ClassLoader): T {
        val key = env.fingerprint.toString()
        memo?.let { if (memoKey == key) return it }
        return synchronized(lock) {
            memo?.takeIf { memoKey == key } ?: loadOrScan(env, classLoader).also { symbols ->
                memo = symbols
                memoKey = key
            }
        }
    }

    private fun loadOrScan(env: HostEnv, classLoader: ClassLoader): T {
        val cache = SymbolCache.create(env.dataDir, cacheFile, tag)
        val cached = cache.load(ruleVersion, env.fingerprint)?.let { root ->
            restore(root, classLoader)?.also {
                Log.i(tag, "symbols restored from cache: ${summarize(it)}")
            }
        }
        if (cached != null) return withCacheSource(cached)
        val scanned = scan(env, classLoader)
        cache.save(ruleVersion, env.fingerprint, persist(scanned))
        return scanned
    }

    /** Restores and re-validates cached symbols; null means the cache is unusable. */
    protected abstract fun restore(root: JSONObject, classLoader: ClassLoader): T?

    /** Runs the DexKit scan for this host. */
    protected abstract fun scan(env: HostEnv, classLoader: ClassLoader): T

    /** Serializes [symbols] for the cache file (version/fingerprint are added by the cache). */
    protected abstract fun persist(symbols: T): JSONObject

    /** One-line diagnostic used in the cache-restore log. */
    protected open fun summarize(symbols: T): String = symbols.toString()

    /** Marks a cache-restored value; identity unless the symbol type carries a source field. */
    protected open fun withCacheSource(symbols: T): T = symbols
}
