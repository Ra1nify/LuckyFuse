package io.github.ra1nify.luckyfuse.xposed.symbol

import org.luckypray.dexkit.DexKitBridge
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Creates and closes a [DexKitBridge] for one scan.
 *
 * Bridges are memoized per source APK for the lifetime of the process: creating a bridge
 * re-parses the dex headers, and several resolvers run during one cold start. Callers run
 * sequentially during installation, so sharing one bridge is safe; [closeShared] releases it
 * before a hot reload unloads this generation.
 */
object DexKitSession {

    private val libraryLoaded = AtomicBoolean(false)

    private val bridgeLock = Any()

    @Volatile
    private var sharedSourceDir: String? = null

    @Volatile
    private var sharedBridge: DexKitBridge? = null

    fun <T> withBridge(
        sourceDir: String?,
        report: HookPointReport,
        point: String = "dexkit",
        block: (DexKitBridge?) -> T
    ): T {
        if (sourceDir.isNullOrEmpty()) {
            report.error(point, "sourceDir unavailable")
            return block(null)
        }
        val bridge = sharedBridge(sourceDir, report, point)
        return synchronized(bridgeLock) { block(bridge) }
    }

    /** Returns the process-wide bridge for [sourceDir], creating it on first use. */
    private fun sharedBridge(sourceDir: String, report: HookPointReport, point: String): DexKitBridge? {
        if (sharedBridge != null && sharedSourceDir == sourceDir) return sharedBridge
        return synchronized(bridgeLock) {
            if (sharedBridge != null && sharedSourceDir == sourceDir) {
                return@synchronized sharedBridge
            }
            closeSharedLocked()
            val bridge = try {
                if (libraryLoaded.compareAndSet(false, true)) {
                    System.loadLibrary("dexkit")
                }
                DexKitBridge.create(sourceDir)
            } catch (t: Throwable) {
                libraryLoaded.set(false)
                report.error(point, t)
                null
            }
            sharedBridge = bridge
            sharedSourceDir = sourceDir
            bridge
        }
    }

    /** Releases the shared bridge; called before a hot reload unloads this generation. */
    fun closeShared() {
        synchronized(bridgeLock) { closeSharedLocked() }
    }

    private fun closeSharedLocked() {
        runCatching { sharedBridge?.close() }
        sharedBridge = null
        sharedSourceDir = null
    }
}
