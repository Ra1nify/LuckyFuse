package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.symbol.CachedSymbolResolver

import android.util.Log
import io.github.ra1nify.luckyfuse.xposed.symbol.ClassDescriptor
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
 * Resolves the OShin carousel banner symbols: the fetch coroutine and the holder publish methods.
 */
object OShinAdResolver : CachedSymbolResolver<OShinAdSymbols>("OShinAdResolver", "luckyfuse_oshin_ad_symbols.json", 2) {

    private const val TAG = "OShinAdResolver"

    private const val KEY_FETCH = "carousel_fetch"
    private const val KEY_HOLDER = "carousel_holder"
    private const val KEY_HOLDER_METHODS = "carousel_holder_methods"
    private const val KEY_MODEL_FIELDS = "model_fields"
    private const val KEY_POINTS = "hook_points"
    private const val KEY_SCAN_ERRORS = "scan_errors"

    /** Carousel data file name used to locate the fetch coroutine. */
    private const val CAROUSEL_URL_MARKER = "lunbo.json"

    /** Unobfuscated carousel model class. */
    private const val CAROUSEL_MODEL = "com.suqi8.oshin.ads.carousel.CarouselItem"

    /** Field type prefixes excluded from the holder search. */
    private val NON_HOLDER_PREFIXES = listOf(
        "kotlin.",
        "kotlinx.",
        "java.",
        "javax.",
        "android.",
        "androidx."
    )

    override fun summarize(symbols: OShinAdSymbols): String = symbols.summary()

    override fun withCacheSource(symbols: OShinAdSymbols): OShinAdSymbols = symbols.copy(source = "cache")

    override fun restore(root: JSONObject, classLoader: ClassLoader): OShinAdSymbols? {
        return try {
            val fetch = root.optJSONObject(KEY_FETCH)?.let { obj ->
                val descriptor = MethodDescriptor.fromJson(obj) ?: return null
                if (descriptor.restore(classLoader, requireStatic = false) == null) return null
                descriptor
            }
            val holder = root.optJSONObject(KEY_HOLDER)?.let { ClassDescriptor.fromJson(it) }
                ?.takeIf { it.restore(classLoader) != null }
            val holderMethods = ArrayList<MethodDescriptor>()
            root.optJSONArray(KEY_HOLDER_METHODS)?.let { arr ->
                for (i in 0 until arr.length()) {
                    val descriptor = MethodDescriptor.fromJson(arr.optJSONObject(i)) ?: return null
                    if (descriptor.restore(classLoader, requireStatic = false) == null) return null
                    holderMethods += descriptor
                }
            }
            if (fetch == null && holderMethods.isEmpty()) return null
            OShinAdSymbols(
                carouselFetch = fetch,
                carouselHolder = holder,
                carouselHolderMethods = holderMethods,
                modelFields = root.optInt(KEY_MODEL_FIELDS, 0),
                hookPoints = HookPointReport.pointsFromJson(root.optJSONArray(KEY_POINTS)),
                scanErrors = HookPointReport.stringsFromJson(root.optJSONArray(KEY_SCAN_ERRORS))
            )
        } catch (t: Throwable) {
            Log.w(TAG, "symbol cache restore failed (${HookPointReport.describe(t)}); rescan")
            null
        }
    }

    override fun persist(symbols: OShinAdSymbols): JSONObject {
        val root = JSONObject()
        symbols.carouselFetch?.let { root.put(KEY_FETCH, it.toJson()) }
        symbols.carouselHolder?.let { root.put(KEY_HOLDER, it.toJson()) }
        if (symbols.carouselHolderMethods.isNotEmpty()) {
            val arr = JSONArray()
            symbols.carouselHolderMethods.forEach { arr.put(it.toJson()) }
            root.put(KEY_HOLDER_METHODS, arr)
        }
        if (symbols.modelFields > 0) root.put(KEY_MODEL_FIELDS, symbols.modelFields)
        root.put(KEY_POINTS, HookPointReport.pointsToJson(symbols.hookPoints))
        if (symbols.scanErrors.isNotEmpty()) {
            root.put(KEY_SCAN_ERRORS, JSONArray(symbols.scanErrors))
        }
        return root
    }

    override fun scan(env: HostEnv, classLoader: ClassLoader): OShinAdSymbols {
        val report = HookPointReport(TAG)
        return DexKitSession.withBridge(env.fingerprint.sourceDir, report, "carousel-scan") { bridge ->
            val model = report.isolate("carousel-model") { loadModel(classLoader, report) }

            val seed = report.isolate("carousel-seed") {
                findCarouselSource(classLoader, bridge, report)
            }

            val fetch = seed?.fetch
            val holderMethods = seed?.holderMethods.orEmpty()

            val symbols = OShinAdSymbols(
                carouselFetch = fetch,
                carouselHolder = seed?.holder,
                carouselHolderMethods = holderMethods,
                modelFields = model ?: 0,
                hookPoints = report.points(),
                scanErrors = report.scanErrors()
            )
            report.log("resolve: ${symbols.summary()}")
            symbols
        }
    }

    /** Loads the unobfuscated carousel model and returns its declared field count. */
    private fun loadModel(classLoader: ClassLoader, report: HookPointReport): Int {
        val clazz = try {
            Class.forName(CAROUSEL_MODEL, false, classLoader)
        } catch (t: Throwable) {
            report.optional(
                "carousel-model",
                "$CAROUSEL_MODEL absent; this build has no self-hosted carousel"
            )
            return 0
        }
        val count = clazz.declaredFields.size
        report.found("carousel-model", "$CAROUSEL_MODEL fields=$count")
        return count
    }

    private class CarouselSource(
        val fetch: MethodDescriptor?,
        val holder: ClassDescriptor?,
        val holderMethods: List<MethodDescriptor>
    )

    /** Locates the fetch coroutine by its URL literal and validates its holder. */
    private fun findCarouselSource(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): CarouselSource? {
        if (bridge == null) {
            report.error("carousel-seed", "DexKit unavailable; carousel cannot be resolved")
            return null
        }

        val seeds = bridge.findClass {
            matcher {
                usingStrings(CAROUSEL_URL_MARKER)
            }
        }
        if (seeds.isEmpty()) {
            report.missing("carousel-seed", "no class carries the \"$CAROUSEL_URL_MARKER\" literal")
            return null
        }
        if (seeds.size > 1) {
            report.error(
                "carousel-seed",
                "ambiguous candidates=" + seeds.joinToString(",") { it.name }
            )
            return null
        }

        val seedData = seeds.first()
        val coroutineClass = runCatching { seedData.getInstance(classLoader) }.getOrNull()
        if (coroutineClass == null) {
            report.error("carousel-seed", "${seedData.name} could not be loaded")
            return null
        }
        report.found("carousel-seed", coroutineClass.name)

        val fetch = coroutineClass.declaredMethods.firstOrNull { method ->
            method.name == "invokeSuspend" &&
                method.parameterCount == 1 &&
                method.parameterTypes[0] == Any::class.java &&
                method.returnType == Any::class.java
        }
        if (fetch == null) {
            report.missing(
                "carousel-fetch",
                "${coroutineClass.name} has no invokeSuspend(Object):Object"
            )
        } else {
            report.found("carousel-fetch", "${coroutineClass.name}#invokeSuspend")
        }

        val holderTypes = coroutineClass.declaredFields
            .map { it.type }
            .filterNot { it.isPrimitive }
            .filterNot { type -> NON_HOLDER_PREFIXES.any { type.name.startsWith(it) } }
            .distinct()
        if (holderTypes.size != 1) {
            report.error(
                "carousel-holder",
                "expected one owner field on ${coroutineClass.name}, found " +
                    holderTypes.joinToString(",") { it.name }
            )
            return CarouselSource(fetch?.let { MethodDescriptor.of(it) }, null, emptyList())
        }

        val holderClass = holderTypes.first()
        val holderMethods: List<Method> = holderClass.declaredMethods.filter {
            !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 0 &&
                it.returnType == Void.TYPE
        }
        if (holderMethods.isEmpty()) {
            report.missing("carousel-holder", "${holderClass.name} has no no-arg void method")
            return CarouselSource(fetch?.let { MethodDescriptor.of(it) }, ClassDescriptor.of(holderClass), emptyList())
        }
        if (holderMethods.size > 2) {
            report.error(
                "carousel-holder",
                "${holderClass.name} shape changed: void() candidates=" +
                    holderMethods.joinToString(",") { it.name }
            )
            return CarouselSource(fetch?.let { MethodDescriptor.of(it) }, ClassDescriptor.of(holderClass), emptyList())
        }
        report.found(
            "carousel-holder",
            "${holderClass.name}: " + holderMethods.joinToString(",") { it.name }
        )
        return CarouselSource(
            fetch = fetch?.let { MethodDescriptor.of(it) },
            holder = ClassDescriptor.of(holderClass),
            holderMethods = holderMethods.map { MethodDescriptor.of(it) }
        )
    }
}
