package io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro

import android.app.Application
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.opcamerapro.OPCameraProPrefs
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor
import java.util.concurrent.atomic.AtomicBoolean

/** OPCameraPro hook spec: gate unlock and activation-code bypass. */
object OPCameraProSpec : SpecLoader {

    private const val TAG = "OPCameraProSpec"

    private const val SPEC = "opcamerapro"

    private val installed = AtomicBoolean(false)

    @Volatile
    private var lastInstalled = 0

    @Volatile
    private var lastTotal = 0

    override val packageNames: Set<String> = SpecPackages.OPCAMERAPRO_VARIANTS

    /** Installs requested hooks in the adapter process. */
    override fun onAppStart(module: XposedModule, app: Application) {
        val pkg = app.packageName
        if (pkg != SpecPackages.OPCAMERAPRO) {
            LuckyLog.i(TAG, "$pkg: not the adapter process; hooks skipped")
            return
        }

        val prefs = try {
            module.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
        } catch (t: Throwable) {
            LuckyLog.e(TAG, "cannot read preferences; fail closed", t)
            null
        }
        val gateRequested = prefs != null && OPCameraProPrefs.isGateEnabled(prefs, pkg)
        val activationRequested =
            prefs != null && OPCameraProPrefs.isActivationBypassEnabled(prefs, pkg)
        if (!gateRequested && !activationRequested) {
            LuckyLog.i(TAG, "adapter disabled for $pkg; resolver skipped")
            LuckyLog.i(TAG, HookPointReport.statusLine(SPEC, pkg, "disabled", emptyList(), emptyList()))
            return
        }

        val env = HostEnv.of(app.applicationInfo)
        val symbols = OPCameraProResolver.resolve(env, app.classLoader)
        HookPointReport.logPoints(TAG, symbols.hookPoints)

        val gate = symbols.gate.takeIf { gateRequested }
        if (gateRequested && gate == null) {
            LuckyLog.e(
                TAG,
                "HookPoint[feature-gate] unresolved (see OPCameraProResolver); gate not hooked for $pkg"
            )
        }
        val verifier = symbols.activationVerifier.takeIf { activationRequested }
        if (activationRequested && verifier == null) {
            LuckyLog.w(
                TAG,
                "HookPoint[activation-verifier] unresolved (see OPCameraProResolver); " +
                    "activation bypass not installed for $pkg"
            )
        }
        if (gate == null && verifier == null) {
            LuckyLog.w(
                TAG,
                HookPointReport.statusLine(
                    SPEC, pkg, symbols.source, symbols.hookPoints, symbols.scanErrors
                )
            )
            return
        }

        val (installedCount, total) =
            install(module, app.classLoader, gate, symbols.featureCount, verifier)
        val line = HookPointReport.statusLine(
            SPEC, pkg, symbols.source, symbols.hookPoints, symbols.scanErrors,
            installed = installedCount, total = total
        )
        if (installedCount > 0) LuckyLog.i(TAG, line) else LuckyLog.e(TAG, line)
    }

    /** Installs requested hooks; returns (installed, total). */
    private fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        gate: MethodDescriptor?,
        featureCount: Int,
        verifier: MethodDescriptor?
    ): Pair<Int, Int> {
        if (!installed.compareAndSet(false, true)) return lastInstalled to lastTotal

        var installedCount = 0
        var total = 0
        gate?.let {
            total++
            if (installGate(module, classLoader, it, featureCount)) installedCount++
        }
        verifier?.let {
            total++
            if (installVerifier(module, classLoader, it)) installedCount++
        }
        if (installedCount == 0) {
            installed.set(false)
        } else {
            lastInstalled = installedCount
            lastTotal = total
        }
        return installedCount to total
    }

    /** Installs the gate hook; returns true when installed. */
    private fun installGate(
        module: XposedModule,
        classLoader: ClassLoader,
        descriptor: MethodDescriptor,
        featureCount: Int
    ): Boolean {
        val method = descriptor.restore(classLoader, requireStatic = false)
        if (method == null) {
            LuckyLog.e(
                TAG,
                "Fail-closed: ${descriptor.className}#${descriptor.methodName} no longer matches the host"
            )
            return false
        }

        return try {
            module.hookTracked(method, "opcamerapro-gate-0").intercept { true }
            LuckyLog.i(
                TAG,
                "HookPoint[feature-gate] state=FOUND hooked " +
                    "${descriptor.className}#${descriptor.methodName} features=$featureCount"
            )
            true
        } catch (t: Throwable) {
            LuckyLog.e(TAG, "HookPoint[feature-gate] state=ERROR cannot hook; fail closed", t)
            false
        }
    }

    /** Installs the activation-code verifier hook; any non-blank input passes. */
    private fun installVerifier(
        module: XposedModule,
        classLoader: ClassLoader,
        descriptor: MethodDescriptor
    ): Boolean {
        val method = descriptor.restore(classLoader, requireStatic = true)
        if (method == null) {
            LuckyLog.e(
                TAG,
                "Fail-closed: ${descriptor.className}#${descriptor.methodName} no longer matches the host"
            )
            return false
        }

        return try {
            module.hookTracked(method, "opcamerapro-verifier-0").intercept { chain ->
                val activationCode = chain.getArg(1) as? String
                activationCode != null && activationCode.isNotBlank()
            }
            LuckyLog.i(
                TAG,
                "HookPoint[activation-verifier] state=FOUND hooked " +
                    "${descriptor.className}#${descriptor.methodName}"
            )
            true
        } catch (t: Throwable) {
            LuckyLog.e(TAG, "HookPoint[activation-verifier] state=ERROR cannot hook; fail closed", t)
            false
        }
    }
}
