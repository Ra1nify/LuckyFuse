package io.github.ra1nify.luckyfuse.xposed.hooks.loader

import android.app.Application
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedInterface

/**
 * Dispatches spec hooks around the host Application.onCreate call:
 * onAppPreStart, proceed, onAppStart.
 */
object HookLoader {

    private const val TAG = "HookLoader"

    @Throws(Throwable::class)
    fun load(
        module: XposedModule,
        app: Application,
        chain: XposedInterface.Chain
    ): Any? {
        val pkg = app.packageName
        val spec = SpecRegistry.findSpec(pkg)

        if (spec != null) {
            try {
                spec.onAppPreStart(module, app)
            } catch (t: Throwable) {
                Log.e(TAG, "Spec onAppPreStart failed for $pkg", t)
            }
        }

        val result = chain.proceed()

        if (spec != null) {
            try {
                Log.i(TAG, "Running spec ${spec::class.simpleName} for $pkg")
                spec.onAppStart(module, app)
            } catch (t: Throwable) {
                Log.e(TAG, "Spec onAppStart failed for $pkg", t)
            }
        }

        return result
    }
}
