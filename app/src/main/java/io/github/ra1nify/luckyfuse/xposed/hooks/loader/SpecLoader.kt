package io.github.ra1nify.luckyfuse.xposed.hooks.loader

import android.app.Application
import android.content.pm.ApplicationInfo
import io.github.libxposed.api.XposedModule

/**
 * Per-app spec interface covering one or more package names.
 */
interface SpecLoader {

    /** Package names matched exactly by this spec. */
    val packageNames: Set<String>

    /** Early hook called before the target Application.onCreate; default no-op. */
    fun onPackageReady(module: XposedModule, classLoader: ClassLoader) {}

    fun onPackageReady(module: XposedModule, packageName: String, classLoader: ClassLoader) {
        onPackageReady(module, classLoader)
    }

    /** Early hook entry carrying host ApplicationInfo; default delegates to the classLoader overload. */
    fun onPackageReady(
        module: XposedModule,
        packageName: String,
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?
    ) {
        onPackageReady(module, packageName, classLoader)
    }

    /** Pre-start hook called before the original Application.onCreate runs; default no-op. */
    fun onAppPreStart(module: XposedModule, app: Application) {}

    /** Called after the original Application.onCreate call proceeds; default no-op. */
    fun onAppStart(module: XposedModule, app: Application) {}

    /** Optional system_server hook called from onSystemServerStarting. */
    fun onSystemServerStarting(module: XposedModule, classLoader: ClassLoader) {}

    /**
     * Called before hot reload to release generation-owned resources (native hooks, bridges).
     *
     * @return true when cleanup is complete and the reload may proceed; false refuses the reload
     * so no callback outlives this generation. Default allows the reload.
     */
    fun onHotReloadCleanup(): Boolean = true

    /** Called after hot reload; default delegates to the ready and start hooks. */
    fun onHotReload(module: XposedModule, app: Application) {
        onPackageReady(module, app.classLoader)
        onAppPreStart(module, app)
        onAppStart(module, app)
    }
}
