package io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro

import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.xposed.symbol.CachedSymbolResolver
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor
import org.json.JSONArray
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolves OPCameraPro symbols and caches them per host fingerprint. */
object OPCameraProResolver : CachedSymbolResolver<OPCameraProSymbols>(
    "OPCameraProResolver",
    "luckyfuse_opcamerapro_symbols.json",
    4
) {

    private const val TAG = "OPCameraProResolver"

    private const val KEY_GATE = "gate"
    private const val KEY_VERIFIER = "activation_verifier"
    private const val KEY_FEATURE_COUNT = "feature_count"
    private const val KEY_POINTS = "hook_points"
    private const val KEY_SCAN_ERRORS = "scan_errors"

    /** JDK signature API used by the verifier. */
    private const val SIGNATURE_CLASS = "java.security.Signature"
    private const val SIGNATURE_VERIFY_NAME = "verify"

    override fun summarize(symbols: OPCameraProSymbols): String = symbols.summary()

    override fun withCacheSource(symbols: OPCameraProSymbols): OPCameraProSymbols =
        symbols.copy(source = "cache")

    override fun restore(root: JSONObject, classLoader: ClassLoader): OPCameraProSymbols? {
        return try {
            val gate = root.optJSONObject(KEY_GATE)?.let { obj ->
                val descriptor = MethodDescriptor.fromJson(obj) ?: return null
                if (descriptor.restore(classLoader, requireStatic = false) == null) return null
                descriptor
            }
            val activationVerifier = root.optJSONObject(KEY_VERIFIER)?.let { obj ->
                val descriptor = MethodDescriptor.fromJson(obj) ?: return null
                if (descriptor.restore(classLoader, requireStatic = true) == null) return null
                descriptor
            }
            OPCameraProSymbols(
                gate = gate,
                featureCount = root.optInt(KEY_FEATURE_COUNT, 0),
                activationVerifier = activationVerifier,
                hookPoints = HookPointReport.pointsFromJson(root.optJSONArray(KEY_POINTS)),
                scanErrors = HookPointReport.stringsFromJson(root.optJSONArray(KEY_SCAN_ERRORS))
            )
        } catch (t: Throwable) {
            LuckyLog.w(TAG, "symbol cache restore failed (${HookPointReport.describe(t)}); rescan")
            null
        }
    }

    override fun persist(symbols: OPCameraProSymbols): JSONObject {
        val root = JSONObject()
        symbols.gate?.let { root.put(KEY_GATE, it.toJson()) }
        symbols.activationVerifier?.let { root.put(KEY_VERIFIER, it.toJson()) }
        if (symbols.featureCount > 0) root.put(KEY_FEATURE_COUNT, symbols.featureCount)
        root.put(KEY_POINTS, HookPointReport.pointsToJson(symbols.hookPoints))
        if (symbols.scanErrors.isNotEmpty()) {
            root.put(KEY_SCAN_ERRORS, JSONArray(symbols.scanErrors))
        }
        return root
    }

    override fun scan(env: HostEnv, classLoader: ClassLoader): OPCameraProSymbols {
        val report = HookPointReport(TAG)
        return DexKitSession.withBridge(env.fingerprint.sourceDir, report, "feature-gate-scan") { bridge ->
            val gate = report.isolate("feature-gate") { scanGate(classLoader, bridge, report) }
            val verifier = report.isolate("activation-verifier") {
                scanActivationVerifier(classLoader, bridge, report)
            }
            val symbols = OPCameraProSymbols(
                gate = gate?.first,
                featureCount = gate?.second ?: 0,
                activationVerifier = verifier,
                hookPoints = report.points(),
                scanErrors = report.scanErrors()
            )
            report.log("resolve: ${symbols.summary()}")
            symbols
        }
    }

    /** Returns the gate descriptor and feature count, or null when unresolved. */
    private fun scanGate(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): Pair<MethodDescriptor, Int>? {
        if (bridge == null) {
            report.error("feature-gate", "DexKit unavailable; gate cannot be resolved")
            return null
        }

        val methods = bridge.findMethod {
            matcher {
                paramCount(count = 1)
                returnType(Boolean::class.javaPrimitiveType!!)
            }
        }

        // Resolve enum parameters and their constant counts.
        val enumCounts = LinkedHashMap<String, Int>()
        var unresolvedParamTypes = 0
        val paramNames = methods.mapNotNull { it.paramTypeNames.firstOrNull() }.distinct()
        for (name in paramNames) {
            val paramClass = try {
                Class.forName(name, false, classLoader)
            } catch (t: Throwable) {
                unresolvedParamTypes++
                continue
            }
            if (!paramClass.isEnum) continue
            val count = runCatching { paramClass.declaredFields.count { it.isEnumConstant } }
                .getOrDefault(0)
            if (count > 0) enumCounts[name] = count
        }
        if (enumCounts.isEmpty()) {
            report.missing(
                "feature-gate",
                "no enum parameter among ${paramNames.size} distinct param type(s)" +
                    if (unresolvedParamTypes == 0) "" else " ($unresolvedParamTypes unresolvable)"
            )
            return null
        }

        val candidates = ArrayList<Pair<Method, Int>>()
        var skipped = 0
        for (data in methods) {
            val paramName = data.paramTypeNames.firstOrNull() ?: continue
            val featureCount = enumCounts[paramName] ?: continue
            if (Modifier.isStatic(data.modifiers) || !Modifier.isPublic(data.modifiers)) continue

            val method = try {
                data.getMethodInstance(classLoader)
            } catch (t: Throwable) {
                skipped++
                continue
            }
            val owner = method.declaringClass
            val instanceFields = try {
                owner.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
            } catch (t: Throwable) {
                skipped++
                continue
            }
            val booleanFields = instanceFields.count { it.type == java.lang.Boolean.TYPE }
            val objectFields = instanceFields.count { !it.type.isPrimitive }
            // License-state shape: at least one boolean and two object fields.
            if (booleanFields < 1 || objectFields < 2) continue

            candidates += method to featureCount
        }

        if (candidates.isEmpty()) {
            report.missing(
                "feature-gate",
                "no candidate matched the license-state shape" +
                    if (skipped == 0) "" else " ($skipped method(s) could not be loaded)"
            )
            return null
        }
        val maxFeatures = candidates.maxOf { it.second }
        val best = candidates.filter { it.second == maxFeatures }
        if (best.size > 1) {
            report.error(
                "feature-gate",
                "ambiguous candidates=" +
                    best.joinToString(",") { "${it.first.declaringClass.name}#${it.first.name} features=${it.second}" }
            )
            return null
        }
        val (method, featureCount) = best.first()
        report.found(
            "feature-gate",
            "${method.declaringClass.name}#${method.name} features=$featureCount"
        )
        return MethodDescriptor.of(method) to featureCount
    }

    /** Finds the public static `(String, String) -> boolean` calling `Signature.verify`. */
    private fun scanActivationVerifier(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): MethodDescriptor? {
        if (bridge == null) {
            report.error("activation-verifier", "DexKit unavailable; verifier cannot be resolved")
            return null
        }
        // Filter `(String, String) -> boolean` methods by the `Signature.verify` call.
        val methods = bridge.findMethod {
            matcher {
                modifiers(Modifier.PUBLIC or Modifier.STATIC)
                paramTypes(String::class.java, String::class.java)
                returnType(Boolean::class.javaPrimitiveType!!)
            }
        }.filter { data ->
            data.invokes.any { invoked ->
                invoked.className == SIGNATURE_CLASS && invoked.name == SIGNATURE_VERIFY_NAME
            }
        }
        if (methods.isEmpty()) {
            report.missing(
                "activation-verifier",
                "no public static (String,String)->boolean calling $SIGNATURE_CLASS.$SIGNATURE_VERIFY_NAME"
            )
            return null
        }
        if (methods.size > 1) {
            report.error(
                "activation-verifier",
                "ambiguous candidates=" +
                    methods.joinToString(",") { "${it.className}#${it.methodName}" }
            )
            return null
        }
        val data = methods.first()
        val method = try {
            data.getMethodInstance(classLoader)
        } catch (t: Throwable) {
            report.error(
                "activation-verifier",
                "cannot load ${data.className}#${data.methodName}: ${HookPointReport.describe(t)}"
            )
            return null
        }
        report.found(
            "activation-verifier",
            "${method.declaringClass.name}#${method.name}"
        )
        return MethodDescriptor.of(method)
    }
}
