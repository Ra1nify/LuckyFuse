package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow

import android.app.Application
import android.content.pm.ApplicationInfo
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.xposed.hook.NativePatch
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.HookConfig
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv

/** bbshow lifecycle: resolves symbols and installs hooks. */
@Suppress("DEPRECATION")
object BBShowSpec : SpecLoader {

    private const val TAG = "BBShowSpec"

    private const val SPEC = "bbshow"

    override val packageNames: Set<String> = setOf(SpecPackages.BBSHOW)

    /** Resolution result reused by later stages. */
    @Volatile
    private var symbols: BBShowSymbols? = null

    /** Host fingerprint the memoized [symbols] were resolved for. */
    @Volatile
    private var symbolsKey: String? = null

    private val resolveLock = Any()

    /** Resolves symbols before `Application.onCreate` and installs mod-client hooks. */
    override fun onPackageReady(
        module: XposedModule,
        packageName: String,
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?
    ) {
        installGuardExitBlock(module, packageName)

        val env = HostEnv.of(appInfo)
        val resolved = resolveFor(env, classLoader)
        if (!resolved.clientTraits.isModClient) {
            LuckyLog.i(TAG, "official client (no patched traits); only a manual force-unlock can enable the gate")
            return
        }

        if (!isEnabled(module, packageName, "onPackageReady")) return

        BBShowAntiDetectHook.hookSignatureVerificationBypass(module, classLoader, resolved.signatureCheck)
        BBShowAntiDetectHook.hookToastSuppression(module, classLoader, resolved.toastTargets)

        // Neutralize the native guard state.
        installNativeHiding(module, classLoader, resolved, env.fingerprint.sourceDir)
    }

    /** Deprecated syscall exit-block fallback. */
    @Deprecated("Use gate bypass + guard-hide instead.")
    private fun installGuardExitBlock(module: XposedModule, packageName: String) {
        if (!HookConfig.isBBShowSyscallHookEnabled(module, packageName)) {
            LuckyLog.i(TAG, "HookPoint[guard-exit] state=OPTIONAL syscall hook disabled")
            return
        }
        val version = NativePatch.version()
        if (version == null) {
            LuckyLog.e(TAG, "HookPoint[guard-exit] state=ERROR native library unavailable")
            return
        }
        val rc = NativePatch.installGuardExitBlock()
        if (rc == 0) {
            LuckyLog.i(TAG, "HookPoint[guard-exit] state=FOUND shadowhook=$version")
        } else {
            LuckyLog.e(TAG, "HookPoint[guard-exit] state=ERROR rc=$rc shadowhook=$version")
        }
    }

    /** Runs inside the Application.onCreate chain before chain.proceed(). */
    override fun onAppPreStart(module: XposedModule, app: Application) {
        val pkg = app.packageName
        val env = HostEnv.of(app.applicationInfo)
        if (!HookConfig.isBBShowGateBypassEnabled(module, pkg)) {
            LuckyLog.i(TAG, "onAppPreStart: bypass disabled for $pkg; complete short-circuit")
            LuckyLog.i(TAG, HookPointReport.statusLine(SPEC, pkg, "disabled", emptyList(), emptyList()))
            return
        }
        BBShowSymbolResolver.dropLegacyPrefsCache(app)

        val resolved = resolveFor(env, app.classLoader)
        if (!resolved.clientTraits.isModClient) {
            LuckyLog.i(TAG, "official client (no patched traits); complete short-circuit")
            LuckyLog.i(
                TAG,
                HookPointReport.statusLine(
                    SPEC, pkg, resolved.source, resolved.hookPoints, resolved.scanErrors
                )
            )
            return
        }

        // Already installed targets are skipped.
        installNativeHiding(module, app.classLoader, resolved, app.applicationInfo.sourceDir)
        BBShowAntiDetectHook.hookSignatureVerificationBypass(module, app.classLoader, resolved.signatureCheck)
        BBShowAntiDetectHook.hookToastSuppression(module, app.classLoader, resolved.toastTargets)

        val antiDetect = resolved.antiDetect
        if (antiDetect == null) {
            LuckyLog.w(TAG, "HookPoint[anti-detect] unresolved (see BBShowSymbolResolver); anti-detect not installed")
        } else {
            BBShowAntiDetectHook.install(module, app.classLoader, antiDetect)
        }

        val gate = resolved.gate
        if (gate == null) {
            LuckyLog.w(TAG, "HookPoint[gate] unresolved (see BBShowSymbolResolver); gate bypass not installed")
        } else {
            BBShowGateHook.install(module, app.classLoader, gate)
        }

        reportStatus(resolved, pkg)
    }

    override fun onAppStart(module: XposedModule, app: Application) {
        if (!isEnabled(module, app.packageName, "onAppStart")) return
        val resolved = symbols
        if (resolved?.clientTraits?.isModClient == true) {
            // Retry native hiding once the host is running.
            installNativeHiding(module, app.classLoader, resolved, app.applicationInfo.sourceDir)
        }
        LuckyLog.i(TAG, "onAppStart pkg=${app.packageName} ${resolved?.summary() ?: "symbols unresolved"}")
    }

    override fun onHotReloadCleanup(): Boolean {
        // Uninstall the native guard-exit block.
        val rc = NativePatch.uninstallGuardExitBlock()
        if (rc != 0) {
            LuckyLog.e(TAG, "HookPoint[guard-exit] state=ERROR uninstall failed rc=$rc; refusing hot reload")
            return false
        }
        LuckyLog.i(TAG, "HookPoint[guard-exit] state=FOUND uninstalled for hot reload")
        return true
    }

    /** Re-installs symbol-driven hooks. */
    override fun onHotReload(module: XposedModule, app: Application) {
        LuckyLog.i(TAG, "hot reload: re-installing hooks for ${app.packageName}")
        symbols = null
        symbolsKey = null
        installGuardExitBlock(module, app.packageName)
        onAppPreStart(module, app)
        onAppStart(module, app)
    }

    private fun isEnabled(module: XposedModule, pkg: String, stage: String): Boolean {
        val enabled = HookConfig.isBBShowGateBypassEnabled(module, pkg)
        if (!enabled) LuckyLog.i(TAG, "$stage: bypass disabled for $pkg; complete short-circuit")
        return enabled
    }

    /** Returns the memoized resolution for this process, keyed by host fingerprint. */
    private fun resolveFor(env: HostEnv, classLoader: ClassLoader): BBShowSymbols {
        val key = env.fingerprint.toString()
        symbols?.takeIf { symbolsKey == key }?.let { return it }
        return synchronized(resolveLock) {
            symbols?.takeIf { symbolsKey == key }
                ?: BBShowSymbolResolver.resolve(env, classLoader).also {
                    symbols = it
                    symbolsKey = key
                }
        }
    }

    /** Installs the guard-loader initializer hook and neutralizes the guard state. */
    private fun installNativeHiding(
        module: XposedModule,
        classLoader: ClassLoader,
        resolved: BBShowSymbols,
        apkPath: String?
    ) {
        val guard = resolved.guardLoader ?: run {
            LuckyLog.w(TAG, "HookPoint[guard-hide] unresolved; the native guard keeps its own state")
            return
        }
        BBShowNativeHiding.hookLoaderInitializer(module, classLoader, guard, apkPath)
        BBShowNativeHiding.install(guard.libraryName, apkPath)
    }

    /** Logs the usable hook points and the scan status. */
    private fun reportStatus(
        resolved: BBShowSymbols,
        pkg: String
    ) {
        val usable = buildList {
            if (resolved.gate != null) add("gate")
            if (resolved.antiDetect != null) add("anti-detect")
            if (resolved.signatureCheck != null) add("signature-check")
            if (resolved.toastTargets.isNotEmpty()) add("toast(${resolved.toastTargets.size})")
            if (resolved.guardLoader != null) add("guard-hide")
        }
        LuckyLog.i(
            TAG,
            "usable hook points: ${if (usable.isEmpty()) "none" else usable.joinToString(", ")}"
        )
        LuckyLog.i(
            TAG,
            HookPointReport.statusLine(
                SPEC, pkg, resolved.source, resolved.hookPoints, resolved.scanErrors
            )
        )
    }
}
