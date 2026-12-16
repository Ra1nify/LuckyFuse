package io.github.ra1nify.luckyfuse.xposed

import android.app.Application
import android.util.Log
import androidx.annotation.Keep
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.HookLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.HookRegistry
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecRegistry
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession

@Keep
class LuckyFuseModule : XposedModule() {

    private val tag = "LuckyFuseModule"

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        log(Log.INFO, tag, "LuckyFuse module loaded for process: ${param.processName}")
    }

    /**
     * Cleans up the old generation before hot reload.
     * Returns true to allow the framework to unload the old module.
     */
    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, tag, "Hot reloading requested. Cleaning old generation resources.")
        // A spec that cannot release its resources (e.g. a native hook) refuses the reload,
        // so no callback from this generation outlives its classloader.
        var allow = true
        for (spec in SpecRegistry.specs) {
            val cleaned = runCatching { spec.onHotReloadCleanup() }.getOrElse { t ->
                log(Log.ERROR, tag, "Hot reload cleanup failed for ${spec::class.simpleName}", t)
                false
            }
            if (!cleaned) {
                allow = false
            }
        }
        if (!allow) {
            log(Log.WARN, tag, "Hot reload refused: cleanup incomplete")
        } else {
            // Release the process-wide DexKit bridge with this generation.
            DexKitSession.closeShared()
        }
        return allow
    }

    /**
     * Re-installs this generation's hooks first — tracked installs share their deterministic
     * id with the previous generation, so the framework atomically replaces those hooks with
     * no coverage gap — then unhooks only the old handles that were not replaced.
     */
    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        log(
            Log.INFO,
            tag,
            "Hot reloaded (${param.oldHookHandles.size} old handles). " +
                "Re-installing hooks (atomic replace by id), then retiring stale handles..."
        )
        HookRegistry.clear()

        val app = try {
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val currentAppMethod = activityThreadClass.getMethod("currentApplication")
            currentAppMethod.invoke(null) as? Application
        } catch (t: Throwable) {
            log(Log.ERROR, tag, "Failed to get currentApplication during hot reload", t)
            null
        }

        if (app == null) {
            // Without a running Application we cannot reinstall; retire every old handle so
            // no callback from the previous generation stays registered against dead code.
            log(Log.WARN, tag, "currentApplication was null during hot reload; unhooking all old handles")
            param.oldHookHandles.forEach { handle ->
                runCatching { handle.unhook() }
            }
            return
        }

        val pkg = app.packageName
        log(Log.INFO, tag, "Hot reloaded in host package: $pkg")
        // The Application.onCreate dispatch hook must be reinstalled by this generation
        // (the framework does not replay lifecycle callbacks); its tracked id makes the
        // reinstall atomically replace the previous generation's hook.
        if (pkg !in SpecPackages.ANDROID_VARIANTS) {
            installApplicationHook(app.javaClass)
        }
        val spec = SpecRegistry.findSpec(pkg)
        if (spec != null) {
            try {
                spec.onHotReload(this, app)
                log(Log.INFO, tag, "Spec ${spec::class.simpleName} re-installed on hot reload for $pkg")
            } catch (t: Throwable) {
                log(Log.ERROR, tag, "Failed to re-install spec for $pkg on hot reload", t)
            }
        }

        // Retire old handles the new generation did not replace (hook removed, feature
        // disabled, or installed without an id by an older module version).
        var replaced = 0
        var retired = 0
        param.oldHookHandles.forEach { handle ->
            val wasReplaced = runCatching {
                HookRegistry.wasInstalled(handle.executable, handle.id)
            }.getOrDefault(false)
            if (wasReplaced) {
                replaced++
            } else {
                runCatching { handle.unhook() }
                retired++
            }
        }
        log(Log.INFO, tag, "Hot reload handles: replaced=$replaced retired=$retired")
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        log(Log.INFO, tag, "SystemServer starting, installing system hooks")
        for (spec in SpecRegistry.specs) {
            try {
                spec.onSystemServerStarting(this, param.classLoader)
            } catch (t: Throwable) {
                log(Log.ERROR, tag, "Failed to install system hooks for ${spec::class.simpleName}", t)
            }
        }
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        log(Log.INFO, tag, "Package ready: ${param.packageName}")

        for (spec in SpecRegistry.specs) {
            if (param.packageName in spec.packageNames) {
                try {
                    spec.onPackageReady(this, param.packageName, param.classLoader, param.applicationInfo)
                } catch (t: Throwable) {
                    log(Log.ERROR, tag, "Spec onPackageReady failed: ${spec::class.simpleName}", t)
                }
            }
        }

        if (param.packageName in SpecPackages.ANDROID_VARIANTS) {
            return
        }

        val appClassName = param.applicationInfo.className ?: "android.app.Application"
        val appClass = try {
            param.classLoader.loadClass(appClassName)
        } catch (_: Throwable) {
            Application::class.java
        }
        installApplicationHook(appClass)
    }

    /** Hooks Application.onCreate to dispatch specs; tracked so a hot reload replaces it atomically. */
    private fun installApplicationHook(appClass: Class<*>) {
        try {
            val method = try {
                appClass.getMethod("onCreate")
            } catch (_: Throwable) {
                Application::class.java.getDeclaredMethod("onCreate")
            }
            hookTracked(method, "app-oncreate").intercept { chain ->
                val app = chain.thisObject as? Application
                if (app != null) {
                    HookLoader.load(this@LuckyFuseModule, app, chain)
                } else {
                    chain.proceed()
                }
            }
            log(Log.INFO, tag, "HookLoader installed on ${appClass.name}")
        } catch (t: Throwable) {
            log(Log.ERROR, tag, "Failed to install HookLoader", t)
        }
    }
}
