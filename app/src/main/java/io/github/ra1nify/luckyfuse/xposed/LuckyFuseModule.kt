package io.github.ra1nify.luckyfuse.xposed

import android.app.Application
import androidx.annotation.Keep
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import io.github.ra1nify.luckyfuse.logging.LogPrefs
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.HookLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.HookRegistry
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecRegistry
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession

@Keep
class LuckyFuseModule : XposedModule() {

    private val tag = "LuckyFuseModule"

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        bindLogPrefs()
        LuckyLog.i(tag, "LuckyFuse module loaded for process: ${param.processName}")
    }

    private fun bindLogPrefs() {
        LuckyLog.bindRemotePreferences {
            runCatching { getRemotePreferences(LogPrefs.PREFS_NAME) }.getOrNull()
        }
    }

    /** Releases old-generation resources before hot reload. */
    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        LuckyLog.i(tag, "Hot reloading requested. Cleaning old generation resources.")
        // Refuse reload when a spec cannot release resources.
        var allow = true
        for (spec in SpecRegistry.specs) {
            val cleaned = runCatching { spec.onHotReloadCleanup() }.getOrElse { t ->
                LuckyLog.e(tag, "Hot reload cleanup failed for ${spec::class.simpleName}", t)
                false
            }
            if (!cleaned) {
                allow = false
            }
        }
        if (!allow) {
            LuckyLog.w(tag, "Hot reload refused: cleanup incomplete")
        } else {
            // Release the shared DexKit bridge.
            DexKitSession.closeShared()
        }
        return allow
    }

    /** Reinstalls hooks and retires unreplaced old handles after hot reload. */
    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        bindLogPrefs()
        LuckyLog.i(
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
            LuckyLog.e(tag, "Failed to get currentApplication during hot reload", t)
            null
        }

        if (app == null) {
            // Unhook all old handles when Application is unavailable.
            LuckyLog.w(tag, "currentApplication was null during hot reload; unhooking all old handles")
            param.oldHookHandles.forEach { handle ->
                runCatching { handle.unhook() }
            }
            return
        }

        val pkg = app.packageName
        LuckyLog.i(tag, "Hot reloaded in host package: $pkg")
        // Reinstall the Application.onCreate dispatch hook.
        if (pkg !in SpecPackages.ANDROID_VARIANTS) {
            installApplicationHook(app.javaClass)
        }
        val spec = SpecRegistry.findSpec(pkg)
        if (spec != null) {
            try {
                spec.onHotReload(this, app)
                LuckyLog.i(tag, "Spec ${spec::class.simpleName} re-installed on hot reload for $pkg")
            } catch (t: Throwable) {
                LuckyLog.e(tag, "Failed to re-install spec for $pkg on hot reload", t)
            }
        }

        // Unhook old handles not replaced by the new generation.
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
        LuckyLog.i(tag, "Hot reload handles: replaced=$replaced retired=$retired")
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        LuckyLog.i(tag, "SystemServer starting, installing system hooks")
        for (spec in SpecRegistry.specs) {
            try {
                spec.onSystemServerStarting(this, param.classLoader)
            } catch (t: Throwable) {
                LuckyLog.e(tag, "Failed to install system hooks for ${spec::class.simpleName}", t)
            }
        }
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        LuckyLog.i(tag, "Package ready: ${param.packageName}")

        for (spec in SpecRegistry.specs) {
            if (param.packageName in spec.packageNames) {
                try {
                    spec.onPackageReady(this, param.packageName, param.classLoader, param.applicationInfo)
                } catch (t: Throwable) {
                    LuckyLog.e(tag, "Spec onPackageReady failed: ${spec::class.simpleName}", t)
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

    /** Hooks Application.onCreate to dispatch specs. */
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
            LuckyLog.i(tag, "HookLoader installed on ${appClass.name}")
        } catch (t: Throwable) {
            LuckyLog.e(tag, "Failed to install HookLoader", t)
        }
    }
}
