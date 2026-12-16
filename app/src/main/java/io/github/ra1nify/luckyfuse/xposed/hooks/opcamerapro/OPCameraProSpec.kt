package io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.app.Application
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.opcamerapro.OPCameraProPrefs
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * OPCameraPro feature-gate hook. Installs only in the host process when enabled.
 * Reports HookPoint state on every install attempt.
 */
object OPCameraProSpec : SpecLoader {

    private const val TAG = "OPCameraProSpec"

    private const val SPEC = "opcamerapro"

    private val installed = AtomicBoolean(false)

    override val packageNames: Set<String> = SpecPackages.OPCAMERAPRO_VARIANTS

    /** Installs the gate hook in the host process when enabled; fails closed if unresolved. */
    override fun onAppStart(module: XposedModule, app: Application) {
        val pkg = app.packageName
        if (pkg != SpecPackages.OPCAMERAPRO) {
            Log.i(TAG, "$pkg: not the adapter process, gate hook skipped")
            return
        }
        if (!isEnabled(module, pkg)) {
            Log.i(TAG, "adapter disabled for $pkg; resolver skipped")
            Log.i(TAG, HookPointReport.statusLine(SPEC, pkg, "disabled", emptyList(), emptyList()))
            return
        }

        val env = HostEnv.of(app.applicationInfo)
        val symbols = OPCameraProResolver.resolve(env, app.classLoader)
        // Cache restores do not log hook points; log them again here.
        HookPointReport.logPoints(TAG, symbols.hookPoints)

        val gate = symbols.gate
        if (gate == null) {
            Log.e(
                TAG,
                "HookPoint[feature-gate] unresolved (see OPCameraProResolver); gate not hooked for $pkg"
            )
            Log.w(
                TAG,
                HookPointReport.statusLine(
                    SPEC, pkg, symbols.source, symbols.hookPoints, symbols.scanErrors
                )
            )
            return
        }

        val hooked = install(module, app.classLoader, gate, symbols.featureCount)
        val line = HookPointReport.statusLine(
            SPEC, pkg, symbols.source, symbols.hookPoints, symbols.scanErrors,
            installed = if (hooked) 1 else 0, total = 1
        )
        if (hooked) Log.i(TAG, line) else Log.e(TAG, line)
    }

    private fun isEnabled(module: XposedModule, packageName: String): Boolean = try {
        OPCameraProPrefs.isEnabled(
            module.getRemotePreferences(OPCameraProPrefs.PREFS_NAME),
            packageName
        )
    } catch (t: Throwable) {
        Log.e(TAG, "cannot read adapter preference; fail closed", t)
        false
    }

    /** Installs the gate hook; returns true when installed or already installed. */
    private fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        descriptor: MethodDescriptor,
        featureCount: Int
    ): Boolean {
        if (!installed.compareAndSet(false, true)) return true

        // The gate is an instance method; restore without the static requirement.
        val method = descriptor.restore(classLoader, requireStatic = false)
        if (method == null) {
            installed.set(false)
            Log.e(
                TAG,
                "Fail-closed: ${descriptor.className}#${descriptor.methodName} no longer matches the host"
            )
            return false
        }

        return try {
            module.hookTracked(method, "opcamerapro-gate-0").intercept { true }
            Log.i(
                TAG,
                "HookPoint[feature-gate] state=FOUND hooked " +
                    "${descriptor.className}#${descriptor.methodName} features=$featureCount"
            )
            true
        } catch (t: Throwable) {
            installed.set(false)
            Log.e(TAG, "HookPoint[feature-gate] state=ERROR cannot hook; fail closed", t)
            false
        }
    }
}
