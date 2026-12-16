package io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro
import io.github.ra1nify.luckyfuse.xposed.symbol.CachedSymbolResolver

import android.util.Log
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor
import io.github.ra1nify.luckyfuse.xposed.symbol.SymbolCache
import org.json.JSONArray
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Resolves OPCameraPro symbols (Layer 1) and caches them per host fingerprint.
 * Gate is null when no unique candidate matches the structural rules.
 */
object OPCameraProResolver : CachedSymbolResolver<OPCameraProSymbols>("OPCameraProResolver", "luckyfuse_opcamerapro_symbols.json", 1) {

    private const val TAG = "OPCameraProResolver"

    private const val KEY_GATE = "gate"
    private const val KEY_FEATURE_COUNT = "feature_count"
    private const val KEY_POINTS = "hook_points"
    private const val KEY_SCAN_ERRORS = "scan_errors"

    /** Minimum feature-enum constant count for the gate parameter. */
    private const val MIN_FEATURE_CONSTANTS = 10

    override fun summarize(symbols: OPCameraProSymbols): String = symbols.summary()

    override fun withCacheSource(symbols: OPCameraProSymbols): OPCameraProSymbols = symbols.copy(source = "cache")

    override fun restore(root: JSONObject, classLoader: ClassLoader): OPCameraProSymbols? {
        return try {
            val gate = root.optJSONObject(KEY_GATE)?.let { obj ->
                val descriptor = MethodDescriptor.fromJson(obj) ?: return null
                // The gate is an instance method; validate cache restores with the same rule.
                if (descriptor.restore(classLoader, requireStatic = false) == null) return null
                descriptor
            }
            OPCameraProSymbols(
                gate = gate,
                featureCount = root.optInt(KEY_FEATURE_COUNT, 0),
                hookPoints = HookPointReport.pointsFromJson(root.optJSONArray(KEY_POINTS)),
                scanErrors = HookPointReport.stringsFromJson(root.optJSONArray(KEY_SCAN_ERRORS))
            )
        } catch (t: Throwable) {
            Log.w(TAG, "symbol cache restore failed (${HookPointReport.describe(t)}); rescan")
            null
        }
    }

    override fun persist(symbols: OPCameraProSymbols): JSONObject {
        val root = JSONObject()
        symbols.gate?.let { root.put(KEY_GATE, it.toJson()) }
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
            val symbols = OPCameraProSymbols(
                gate = gate?.first,
                featureCount = gate?.second ?: 0,
                hookPoints = report.points(),
                scanErrors = report.scanErrors()
            )
            report.log("resolve: ${symbols.summary()}")
            symbols
        }
    }

    /** Returns the gate descriptor plus its protected-feature count, or null with a reason. */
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

        val featureEnums = LinkedHashMap<String, Int>()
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
            if (count < MIN_FEATURE_CONSTANTS) continue
            featureEnums[name] = count
        }
        if (featureEnums.isEmpty()) {
            report.missing(
                "feature-gate",
                "no enum parameter with >= $MIN_FEATURE_CONSTANTS constants among " +
                    "${paramNames.size} distinct param type(s)" +
                    if (unresolvedParamTypes == 0) "" else " ($unresolvedParamTypes unresolvable)"
            )
            return null
        }

        val candidates = ArrayList<Pair<Method, Int>>()
        var skipped = 0
        for (data in methods) {
            val paramName = data.paramTypeNames.firstOrNull() ?: continue
            val featureCount = featureEnums[paramName] ?: continue
            if (Modifier.isStatic(data.modifiers)) continue
            if (!Modifier.isPublic(data.modifiers)) continue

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
            if (booleanFields != 1 || objectFields < 2) continue

            candidates += method to featureCount
        }

        return when {
            candidates.isEmpty() -> {
                report.missing(
                    "feature-gate",
                    "no candidate matched the license-state shape" +
                        if (skipped == 0) "" else " ($skipped method(s) could not be loaded)"
                )
                null
            }
            candidates.size > 1 -> {
                report.error(
                    "feature-gate",
                    "ambiguous candidates=" +
                        candidates.joinToString(",") { "${it.first.declaringClass.name}#${it.first.name}" }
                )
                null
            }
            else -> {
                val (method, featureCount) = candidates.first()
                report.found(
                    "feature-gate",
                    "${method.declaringClass.name}#${method.name} features=$featureCount"
                )
                MethodDescriptor.of(method) to featureCount
            }
        }
    }
}
