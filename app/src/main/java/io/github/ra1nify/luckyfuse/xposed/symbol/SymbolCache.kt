package io.github.ra1nify.luckyfuse.xposed.symbol

import android.content.pm.ApplicationInfo
import android.util.Log
import org.json.JSONObject
import java.io.File

/** Host APK identity used to invalidate symbol caches. */
data class HostFingerprint(
    val sourceDir: String?,
    val apkSize: Long,
    val apkModified: Long
) {
    override fun toString(): String = "$sourceDir|$apkSize@$apkModified"

    companion object {
        fun of(info: ApplicationInfo?): HostFingerprint {
            if (info == null) return HostFingerprint(null, 0L, 0L)
            val sourceDir = info.sourceDir?.takeIf { it.isNotEmpty() }
            val apk = sourceDir?.let { File(it) }?.takeIf { it.isFile }
            return HostFingerprint(
                sourceDir = sourceDir,
                apkSize = apk?.length() ?: 0L,
                apkModified = apk?.lastModified() ?: 0L
            )
        }
    }
}

/** Cache identity plus the host data directory. */
data class HostEnv(val fingerprint: HostFingerprint, val dataDir: String?) {

    companion object {
        fun of(info: ApplicationInfo?): HostEnv =
            HostEnv(HostFingerprint.of(info), info?.dataDir?.takeIf { it.isNotEmpty() })
    }
}

/** JSON symbol cache stored under the host's files directory. */
class SymbolCache private constructor(
    private val file: File?,
    private val tag: String
) {

    fun load(ruleVersion: Int, fingerprint: HostFingerprint): JSONObject? {
        val cacheFile = file ?: return null
        if (!cacheFile.isFile) return null
        val root = try {
            JSONObject(cacheFile.readText())
        } catch (t: Throwable) {
            Log.w(tag, "symbol cache unreadable (${HookPointReport.describe(t)}); rescan")
            return null
        }
        if (root.optInt(KEY_RULE_VERSION, -1) != ruleVersion) {
            Log.i(tag, "symbol cache invalidated: rule version changed")
            return null
        }
        if (root.optString(KEY_FINGERPRINT, "") != fingerprint.toString()) {
            Log.i(tag, "symbol cache invalidated: host APK changed")
            return null
        }
        return root
    }

    /**
     * Persists [payload] asynchronously: cache writes happen during host startup on the main
     * thread, and a lost write only costs a rescan next process.
     */
    fun save(ruleVersion: Int, fingerprint: HostFingerprint, payload: JSONObject) {
        val cacheFile = file ?: return
        writer.execute {
            try {
                payload.put(KEY_RULE_VERSION, ruleVersion)
                payload.put(KEY_FINGERPRINT, fingerprint.toString())
                val tmp = File(cacheFile.parentFile, cacheFile.name + ".tmp")
                tmp.writeText(payload.toString())
                synchronized(cacheFile) {
                    if (!tmp.renameTo(cacheFile)) {
                        cacheFile.delete()
                        if (!tmp.renameTo(cacheFile)) {
                            tmp.delete()
                            Log.w(tag, "symbol cache rename failed; not persisted")
                            return@execute
                        }
                    }
                }
                Log.i(tag, "symbol cache written (rule=$ruleVersion)")
            } catch (t: Throwable) {
                Log.w(tag, "symbol cache write failed (${HookPointReport.describe(t)})")
            }
        }
    }

    companion object {
        private const val KEY_RULE_VERSION = "rule_version"
        private const val KEY_FINGERPRINT = "host_fingerprint"

        /** Single-threaded cache writer so rename order matches save order. */
        private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "LuckyFuse-SymbolCache").apply { isDaemon = true }
        }

        /** Creates a cache under `<hostDataDir>/files/`; returns a no-op cache when unavailable. */
        fun create(dataDir: String?, fileName: String, tag: String): SymbolCache {
            if (dataDir.isNullOrEmpty()) {
                Log.w(tag, "host dataDir unavailable; symbol cache disabled for this process")
                return SymbolCache(null, tag)
            }
            val dir = File(dataDir, "files")
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
                Log.w(tag, "cannot create ${dir.absolutePath}; symbol cache disabled")
                return SymbolCache(null, tag)
            }
            if (!dir.canWrite()) {
                Log.w(tag, "${dir.absolutePath} not writable; symbol cache disabled")
                return SymbolCache(null, tag)
            }
            return SymbolCache(File(dir, fileName), tag)
        }
    }
}
