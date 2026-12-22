package io.github.ra1nify.luckyfuse.xposed.symbol

import io.github.ra1nify.luckyfuse.logging.LuckyLog
import org.json.JSONObject

/** Shared memo and file-cache skeleton for per-host symbol resolvers. */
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
                LuckyLog.i(tag, "symbols restored from cache: ${summarize(it)}")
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

    /** Serializes [symbols] for the cache file. */
    protected abstract fun persist(symbols: T): JSONObject

    /** One-line diagnostic used in the cache-restore log. */
    protected open fun summarize(symbols: T): String = symbols.toString()

    /** Marks a cache-restored value. */
    protected open fun withCacheSource(symbols: T): T = symbols
}
