package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.symbol.CachedSymbolResolver

import android.content.Context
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
 * Resolves the OShin device-code generator and sfglass writer methods.
 */
object OShinPrivacyResolver : CachedSymbolResolver<OShinPrivacySymbols>("OShinPrivacyResolver", "luckyfuse_oshin_privacy_symbols.json", 2) {

    private const val TAG = "OShinPrivacyResolver"

    private const val KEY_DEVICE_CODE = "device_code"
    private const val KEY_SFGLASS_WRITE = "sfglass_write"
    private const val KEY_POINTS = "hook_points"
    private const val KEY_SCAN_ERRORS = "scan_errors"

    /** Unobfuscated host class that owns the binding writer. */
    private const val SFGLASS_OWNER = "com.suqi8.oshin.application.DefaultApplication"

    /** Device-binding file path constant used to locate the writer. */
    private const val SFGLASS_PATH_MARKER = "oshin_sfglass_device"

    /** Third-party ad SDK package prefixes excluded from the host scan. */
    private val NON_HOST_PREFIXES = listOf(
        "com.anythink.",
        "com.yd.saas.",
        "com.smartdigimkt.",
        "com.mgmobi",
        "com.huawei.",
        "com.umeng."
    )

    override fun summarize(symbols: OShinPrivacySymbols): String = symbols.summary()

    override fun restore(root: JSONObject, classLoader: ClassLoader): OShinPrivacySymbols? {
        return try {
            val methods = ArrayList<MethodDescriptor>()
            val arr = root.optJSONArray(KEY_DEVICE_CODE)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val descriptor = MethodDescriptor.fromJson(arr.optJSONObject(i))
                        ?: return null
                    if (descriptor.restore(classLoader) == null) return null
                    methods += descriptor
                }
            }
            if (methods.isEmpty()) return null
            val sfglass = root.optJSONArray(KEY_SFGLASS_WRITE)?.let { array ->
                val descriptors = ArrayList<MethodDescriptor>()
                for (i in 0 until array.length()) {
                    descriptors += MethodDescriptor.fromJson(array.optJSONObject(i)) ?: return null
                }
                descriptors
            }.orEmpty()
            OShinPrivacySymbols(
                deviceCodeMethods = methods,
                sfglassWriteMethods = sfglass,
                hookPoints = HookPointReport.pointsFromJson(root.optJSONArray(KEY_POINTS)),
                scanErrors = HookPointReport.stringsFromJson(root.optJSONArray(KEY_SCAN_ERRORS))
            )
        } catch (t: Throwable) {
            Log.w(TAG, "symbol cache restore failed (${HookPointReport.describe(t)}); rescan")
            null
        }
    }

    override fun persist(symbols: OShinPrivacySymbols): JSONObject {
        val root = JSONObject()
        val arr = JSONArray()
        symbols.deviceCodeMethods.forEach { arr.put(it.toJson()) }
        root.put(KEY_DEVICE_CODE, arr)
        val sfglass = JSONArray()
        symbols.sfglassWriteMethods.forEach { sfglass.put(it.toJson()) }
        root.put(KEY_SFGLASS_WRITE, sfglass)
        root.put(KEY_POINTS, HookPointReport.pointsToJson(symbols.hookPoints))
        if (symbols.scanErrors.isNotEmpty()) {
            root.put(KEY_SCAN_ERRORS, JSONArray(symbols.scanErrors))
        }
        return root
    }

    override fun scan(env: HostEnv, classLoader: ClassLoader): OShinPrivacySymbols {
        val report = HookPointReport(TAG)
        return DexKitSession.withBridge(env.fingerprint.sourceDir, report, "privacy-scan") { bridge ->
            val deviceCode = report.isolate("device-code") {
                scanDeviceCode(classLoader, bridge, report)
            }.orEmpty()

            val sfglass = report.isolate("sfglass-write") {
                scanSfglassWrite(classLoader, bridge, report)
            }.orEmpty()

            val symbols = OShinPrivacySymbols(
                deviceCodeMethods = deviceCode,
                sfglassWriteMethods = sfglass,
                hookPoints = report.points(),
                scanErrors = report.scanErrors()
            )
            report.log("resolve: ${symbols.summary()}")
            symbols
        }
    }

    /** Locates the `static void(String)` writer in `DefaultApplication` by its path constant. */
    private fun scanSfglassWrite(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): List<MethodDescriptor> {
        if (bridge == null) {
            report.error("sfglass-write", "DexKit unavailable; the binding writer stays unhooked")
            return emptyList()
        }
        val seeds = bridge.findMethod {
            matcher {
                usingStrings(SFGLASS_PATH_MARKER)
            }
        }
        if (seeds.isEmpty()) {
            report.missing("sfglass-write", "no method references \"$SFGLASS_PATH_MARKER\"")
            return emptyList()
        }

        val candidates = seeds.mapNotNull { data ->
            runCatching { data.getMethodInstance(classLoader) }.getOrNull()
        }.filter { method ->
            method.declaringClass.name == SFGLASS_OWNER &&
                Modifier.isStatic(method.modifiers) &&
                method.returnType == Void.TYPE &&
                method.parameterCount == 1 &&
                method.parameterTypes[0] == String::class.java
        }

        when {
            candidates.isEmpty() -> {
                report.missing(
                    "sfglass-write",
                    "${seeds.size} method(s) use the path but none is [static void(String)] on $SFGLASS_OWNER"
                )
                return emptyList()
            }
            candidates.size > 1 -> {
                report.error(
                    "sfglass-write",
                    "ambiguous candidates=" + candidates.joinToString(",") {
                        "${it.declaringClass.name}#${it.name}"
                    }
                )
                return emptyList()
            }
        }

        val method = candidates.single()
        report.found("sfglass-write", "${method.declaringClass.name}#${method.name}")
        return listOf(MethodDescriptor.of(method))
    }

    private fun scanDeviceCode(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): List<MethodDescriptor> {
        if (bridge == null) {
            report.error("device-code", "DexKit unavailable; device code cannot be resolved")
            return emptyList()
        }

        val seeds = bridge.findClass {
            matcher {
                addFieldForType("java.util.UUID")
            }
        }
        if (seeds.isEmpty()) {
            report.missing("device-code", "no class declares a java.util.UUID field")
            return emptyList()
        }

        val candidates = seeds.mapNotNull { data ->
            val clazz = runCatching { data.getInstance(classLoader) }.getOrNull()
                ?: return@mapNotNull null
            if (NON_HOST_PREFIXES.any { clazz.name.startsWith(it) }) return@mapNotNull null

            val methods: List<Method> = clazz.declaredMethods.filter {
                Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == Context::class.java &&
                    it.returnType == String::class.java
            }
            if (methods.isEmpty()) null else clazz to methods
        }

        when {
            candidates.isEmpty() -> {
                report.missing(
                    "device-code",
                    "${seeds.size} UUID holder(s) matched but none declares a static (Context)->String"
                )
                return emptyList()
            }
            candidates.size > 1 -> {
                report.error(
                    "device-code",
                    "ambiguous candidates=" + candidates.joinToString(",") { "${it.first.name}(${it.second.size})" }
                )
                return emptyList()
            }
        }

        val (clazz, methods) = candidates.first()
        report.found(
            "device-code",
            "${clazz.name}: " + methods.joinToString(",") { it.name }
        )
        return methods.map { MethodDescriptor.of(it) }
    }
}
