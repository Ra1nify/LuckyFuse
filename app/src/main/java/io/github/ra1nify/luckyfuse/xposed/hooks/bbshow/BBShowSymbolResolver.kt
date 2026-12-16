package io.github.ra1nify.luckyfuse.xposed.hooks.bbshow
import io.github.ra1nify.luckyfuse.xposed.symbol.CachedSymbolResolver

import android.content.Context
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
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Resolves bbshow symbols: client traits, gate flags, login probes, anti-detect, signature check
 * and toast targets.
 */
object BBShowSymbolResolver : CachedSymbolResolver<BBShowSymbols>("BBShowSymbolResolver", "luckyfuse_bbshow_symbols.json", 5) {

    private const val TAG = "BBShowSymbolResolver"

    /** Legacy SharedPreferences cache name. */
    private const val LEGACY_PREFS_CACHE = "luckyfuse_bili_symbols"

    // Cache payload keys.
    private const val KEY_TRAITS = "traits"
    private const val KEY_GATE = "gate"
    private const val KEY_ANTI = "anti_detect"
    private const val KEY_SIGNATURE = "signature_check"
    private const val KEY_TOAST = "toast_targets"
    private const val KEY_GUARD = "guard_loader"
    private const val KEY_GUARD_LIB = "library"
    private const val KEY_GUARD_CLASS = "class"
    private const val KEY_GUARD_METHOD = "method"
    private const val KEY_POINTS = "hook_points"
    private const val KEY_SCAN_ERRORS = "scan_errors"
    private const val KEY_CLASS = "class"
    private const val KEY_METHOD = "method"
    private const val KEY_METHODS = "methods"
    private const val KEY_MID = "mid_probe"
    private const val KEY_ACCOUNT = "account_probe"
    private const val KEY_AGGREGATE = "aggregate"
    private const val KEY_RESULT = "result_class"
    private const val KEY_TEXT_ARG = "text_arg"

    // Host facts used as discovery seeds (never hooked directly).
    private const val SEED_MOD_PROVIDER = "app.revanced.bilibili.content.BiliDocumentsProvider"
    private const val SEED_MOD_UTILS = "app.revanced.bilibili.utils.Utils"
    private const val SEED_MOD_TOASTS = "app.revanced.bilibili.utils.Toasts"
    private const val SEED_HOST_BTOAST = "com.bilibili.droid.toast.BToastV3"
    private const val SEED_HOST_TOAST_HELPER = "com.bilibili.droid.ToastHelper"

    /** Native library stem used as the patch trait. */
    private const val MOD_NATIVE_LIB_STEM = "biliroamingx"
    private const val MOD_NATIVE_LIB = "libbiliroamingx.so"

    /** Guard-loader discovery constants. */
    private const val JAVA_LANG_SYSTEM = "java.lang.System"
    private const val SYSTEM_LOAD_LIBRARY = "loadLibrary"
    private const val STATIC_INITIALIZER = "<clinit>"

    /** Package-manager namespace used as signature-check evidence. */
    private const val PMS_PACKAGE_PREFIX = "android.content.pm."

    /** Guards the one-shot legacy cache cleanup. */
    private val legacyCacheDropped = AtomicBoolean(false)

    /** Deletes the legacy SharedPreferences cache once per process. */
    fun dropLegacyPrefsCache(context: Context) {
        if (!legacyCacheDropped.compareAndSet(false, true)) return
        try {
            context.deleteSharedPreferences(LEGACY_PREFS_CACHE)
        } catch (t: Throwable) {
            Log.d(TAG, "legacy prefs cache cleanup skipped (${HookPointReport.describe(t)})")
        }
    }


    override fun summarize(symbols: BBShowSymbols): String = symbols.summary()

    override fun withCacheSource(symbols: BBShowSymbols): BBShowSymbols = symbols.copy(source = "cache")

    override fun restore(root: JSONObject, classLoader: ClassLoader): BBShowSymbols? {
        return try {
            val traitsObj = root.optJSONObject(KEY_TRAITS) ?: throw InvalidCache("traits missing")
            val traits = BBShowClientTraits(
                isModClient = traitsObj.optBoolean("is_mod_client", false),
                evidence = HookPointReport.stringsFromJson(traitsObj.optJSONArray("evidence"))
            )
            // Per-group isolation: one stale group (e.g. after a host update) drops only
            // itself instead of invalidating every other cached resolution.
            val restoreErrors = ArrayList<String>()
            fun <T> isolated(name: String, block: () -> T?): T? =
                runCatching(block).getOrElse { t ->
                    restoreErrors += "$name: ${HookPointReport.describe(t)}"
                    null
                }
            BBShowSymbols(
                clientTraits = traits,
                gate = root.optJSONObject(KEY_GATE)?.let { isolated("gate") { restoreGate(it, classLoader) } },
                antiDetect = root.optJSONObject(KEY_ANTI)?.let { isolated("anti-detect") { restoreAntiDetect(it, classLoader) } },
                signatureCheck = root.optJSONObject(KEY_SIGNATURE)?.let { isolated("signature-check") { restoreSignature(it, classLoader) } },
                toastTargets = root.optJSONArray(KEY_TOAST)?.let { restoreToasts(it, classLoader) }.orEmpty(),
                guardLoader = root.optJSONObject(KEY_GUARD)?.let { isolated("guard-loader") { restoreGuard(it, classLoader) } },
                hookPoints = HookPointReport.pointsFromJson(root.optJSONArray(KEY_POINTS)),
                scanErrors = HookPointReport.stringsFromJson(root.optJSONArray(KEY_SCAN_ERRORS)) + restoreErrors
            )
        } catch (t: InvalidCache) {
            Log.i(TAG, "symbol cache invalidated during restore: ${t.message}")
            null
        } catch (t: Throwable) {
            Log.w(TAG, "symbol cache restore failed (${HookPointReport.describe(t)}); rescan")
            null
        }
    }

    private fun restoreGate(obj: JSONObject, classLoader: ClassLoader): BBShowGateSymbols {
        val gateClass = requireClass(obj.optString(KEY_CLASS), classLoader, "gate")
        val gates = requireMethods(obj.optJSONArray(KEY_METHODS), classLoader, "gate flag")
        if (gates.isEmpty()) throw InvalidCache("gate flags empty")
        val mid = obj.optJSONObject(KEY_MID)?.let { requireMethod(it, classLoader, "gate mid") }
        val account = obj.optJSONObject(KEY_ACCOUNT)?.let { requireMethod(it, classLoader, "gate account") }
        return BBShowGateSymbols(gateClass, gates, mid, account)
    }

    private fun restoreAntiDetect(obj: JSONObject, classLoader: ClassLoader): BBShowAntiDetectSymbols {
        val detector = requireClass(obj.optString(KEY_CLASS), classLoader, "anti-detect")
        val detects = requireMethods(obj.optJSONArray(KEY_METHODS), classLoader, "anti-detect")
        if (detects.isEmpty()) throw InvalidCache("anti-detect methods empty")
        val aggregate = obj.optJSONObject(KEY_AGGREGATE)
            ?.let { requireMethod(it, classLoader, "anti-detect aggregate") }
            ?: throw InvalidCache("anti-detect aggregate missing")
        val resultClass = requireClass(obj.optString(KEY_RESULT), classLoader, "anti-detect result")
        return BBShowAntiDetectSymbols(detector, detects, aggregate, resultClass)
    }

    private fun restoreSignature(obj: JSONObject, classLoader: ClassLoader): BBShowSignatureCheckSymbols {
        val target = requireMethod(obj, classLoader, "signature check")
        return BBShowSignatureCheckSymbols(target)
    }

    /** Restores the guard-loader entry and re-validates its class and method. */
    private fun restoreGuard(obj: JSONObject, classLoader: ClassLoader): BBShowGuardLoader {
        val library = obj.optString(KEY_GUARD_LIB, "")
        if (library.isEmpty()) throw InvalidCache("guard loader has no library name")
        val className = obj.optString(KEY_GUARD_CLASS, "").takeIf { it.isNotEmpty() }
        val methodName = obj.optString(KEY_GUARD_METHOD, "").takeIf { it.isNotEmpty() }
        if (className != null) {
            val clazz = ClassDescriptor(className).restore(classLoader)
                ?: throw InvalidCache("guard loader class $className no longer loadable")
            // `<clinit>` cannot be looked up; other methods must exist.
            if (methodName != null && methodName != STATIC_INITIALIZER &&
                clazz.declaredMethods.none { it.name == methodName }
            ) {
                throw InvalidCache("guard loader $className#$methodName no longer present")
            }
        }
        return BBShowGuardLoader(library, className, methodName)
    }

    private fun restoreToasts(arr: JSONArray, classLoader: ClassLoader): List<BBShowToastTarget> {
        val out = ArrayList<BBShowToastTarget>(arr.length())
        for (i in 0 until arr.length()) {
            // Per-entry isolation: one stale toast target drops only itself.
            runCatching {
                val obj = arr.optJSONObject(i) ?: throw InvalidCache("toast entry $i malformed")
                val target = requireMethod(obj.optJSONObject(KEY_METHOD) ?: obj, classLoader, "toast target")
                val textArg = obj.optInt(KEY_TEXT_ARG, -1)
                if (textArg < 0) throw InvalidCache("toast entry $i has no message index")
                out += BBShowToastTarget(target, textArg)
            }.onFailure { t ->
                Log.w(TAG, "toast restore skipped (${HookPointReport.describe(t)})")
            }
        }
        return out
    }

    private fun requireClass(name: String, classLoader: ClassLoader, what: String): ClassDescriptor {
        if (name.isEmpty()) throw InvalidCache("$what class missing")
        val descriptor = ClassDescriptor(name)
        if (descriptor.restore(classLoader) == null) throw InvalidCache("$what class no longer loadable")
        return descriptor
    }

    private fun requireMethod(obj: JSONObject, classLoader: ClassLoader, what: String): MethodDescriptor {
        val descriptor = MethodDescriptor.fromJson(obj) ?: throw InvalidCache("$what descriptor unreadable")
        if (descriptor.restore(classLoader) == null) throw InvalidCache("$what no longer matches the host")
        return descriptor
    }

    private fun requireMethods(
        arr: JSONArray?,
        classLoader: ClassLoader,
        what: String
    ): List<MethodDescriptor> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val obj = arr.optJSONObject(i) ?: throw InvalidCache("$what entry $i malformed")
            requireMethod(obj, classLoader, "$what #$i")
        }
    }

    override fun persist(symbols: BBShowSymbols): JSONObject {
        val root = JSONObject()
        root.put(
            KEY_TRAITS,
            JSONObject()
                .put("is_mod_client", symbols.clientTraits.isModClient)
                .put("evidence", JSONArray(symbols.clientTraits.evidence))
        )
        symbols.gate?.let { gate ->
            root.put(
                KEY_GATE,
                JSONObject()
                    .put(KEY_CLASS, gate.gateClass.className)
                    .put(KEY_METHODS, methodsJson(gate.gates))
                    .put(KEY_MID, gate.midProbe?.toJson() ?: JSONObject.NULL)
                    .put(KEY_ACCOUNT, gate.accountProbe?.toJson() ?: JSONObject.NULL)
            )
        }
        symbols.antiDetect?.let { anti ->
            root.put(
                KEY_ANTI,
                JSONObject()
                    .put(KEY_CLASS, anti.detector.className)
                    .put(KEY_METHODS, methodsJson(anti.detects))
                    .put(KEY_AGGREGATE, anti.aggregate.toJson())
                    .put(KEY_RESULT, anti.resultClass.className)
            )
        }
        symbols.signatureCheck?.let { signature ->
            root.put(KEY_SIGNATURE, signature.target.toJson())
        }
        symbols.guardLoader?.let { guard ->
            root.put(
                KEY_GUARD,
                JSONObject()
                    .put(KEY_GUARD_LIB, guard.libraryName)
                    .put(KEY_GUARD_CLASS, guard.className ?: JSONObject.NULL)
                    .put(KEY_GUARD_METHOD, guard.methodName ?: JSONObject.NULL)
            )
        }
        if (symbols.toastTargets.isNotEmpty()) {
            val arr = JSONArray()
            symbols.toastTargets.forEach { toast ->
                arr.put(
                    JSONObject()
                        .put(KEY_METHOD, toast.target.toJson())
                        .put(KEY_TEXT_ARG, toast.textArgIndex)
                )
            }
            root.put(KEY_TOAST, arr)
        }
        root.put(KEY_POINTS, pointsJson(symbols))
        if (symbols.scanErrors.isNotEmpty()) {
            root.put(KEY_SCAN_ERRORS, JSONArray(symbols.scanErrors))
        }
        return root
    }

    private fun methodsJson(methods: List<MethodDescriptor>): JSONArray {
        val arr = JSONArray()
        methods.forEach { arr.put(it.toJson()) }
        return arr
    }

    private fun pointsJson(symbols: BBShowSymbols): JSONArray =
        HookPointReport.pointsToJson(symbols.hookPoints)

    // ── scan ────────────────────────────────────────────────────────────

    override fun scan(env: HostEnv, classLoader: ClassLoader): BBShowSymbols {
        val report = HookPointReport(TAG)
        return DexKitSession.withBridge(env.fingerprint.sourceDir, report, "bbshow-scan") { bridge ->
            val traits = probeTraits(classLoader, bridge, report)
            val symbols = if (!traits.isModClient) {
                report.missing("gate", "official client: no $MOD_NATIVE_LIB_STEM traits")
                report.missing("anti-detect", "official client: no $MOD_NATIVE_LIB_STEM traits")
                report.optional("signature-check", "official client")
                report.optional("toast-targets", "official client")
                BBShowSymbols(
                    clientTraits = traits,
                    hookPoints = report.points(),
                    scanErrors = report.scanErrors()
                )
            } else {
                val gate = report.isolate("gate") { scanGate(classLoader, bridge, report) }
                val antiDetect = report.isolate("anti-detect") { scanAntiDetect(classLoader, bridge, report) }
                val signature = report.isolate("signature-check") {
                    scanSignatureCheck(classLoader, bridge, report)
                }
                val toasts = report.isolate("toast-targets") { scanToastTargets(classLoader, report) }.orEmpty()
                val guardLoader = report.isolate("guard-loader") { scanGuardLoader(bridge, report) }
                BBShowSymbols(
                    clientTraits = traits,
                    gate = gate,
                    antiDetect = antiDetect,
                    signatureCheck = signature,
                    toastTargets = toasts,
                    guardLoader = guardLoader,
                    hookPoints = report.points(),
                    scanErrors = report.scanErrors()
                )
            }
            report.log("resolve: ${symbols.summary()}")
            symbols
        }
    }

    /** Detects a patched client from DEX, provider, utils and mapped-library evidence. */
    private fun probeTraits(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): BBShowClientTraits {
        val evidence = ArrayList<String>()
        if (bridge != null) {
            report.isolate("client-traits") {
                bridge.findClass { matcher { usingStrings(MOD_NATIVE_LIB_STEM) } }
                    .map { it.name }
                    .take(3)
                    .forEach { evidence += "class:$it" }
                null
            }
        }
        if (evidence.isEmpty() && classLoader.isLoadable(SEED_MOD_PROVIDER)) {
            evidence += "provider:$SEED_MOD_PROVIDER"
        }
        if (evidence.isEmpty() && classLoader.isLoadable(SEED_MOD_UTILS)) {
            evidence += "seed:$SEED_MOD_UTILS"
        }
        if (evidence.isEmpty() && nativeLibMapped()) evidence += "native:$MOD_NATIVE_LIB"
        val isMod = evidence.isNotEmpty()
        if (isMod) {
            report.found("client-traits", evidence.joinToString(", "))
        } else {
            report.missing(
                "client-traits",
                "no provider $SEED_MOD_PROVIDER, no \"$MOD_NATIVE_LIB_STEM\" reference, " +
                    "no $SEED_MOD_UTILS, no mapped $MOD_NATIVE_LIB"
            )
        }
        return BBShowClientTraits(isMod, evidence)
    }

    private fun nativeLibMapped(): Boolean = try {
        File("/proc/self/maps").useLines { lines -> lines.any { it.contains(MOD_NATIVE_LIB) } }
    } catch (t: Throwable) {
        Log.w(TAG, "read /proc/self/maps failed (${HookPointReport.describe(t)})")
        false
    }

    /** Discovers the guard library load site that calls `System.loadLibrary`. */
    private fun scanGuardLoader(
        bridge: DexKitBridge?,
        report: HookPointReport
    ): BBShowGuardLoader? {
        if (bridge == null) {
            report.optional(
                "guard-loader",
                "DexKit unavailable; only the trait-named library is known"
            )
            return BBShowGuardLoader(MOD_NATIVE_LIB_STEM, null, null)
        }

        val candidates = runCatching {
            bridge.findMethod { matcher { usingStrings(MOD_NATIVE_LIB_STEM) } }
        }.getOrElse { t ->
            report.error("guard-loader", t)
            return BBShowGuardLoader(MOD_NATIVE_LIB_STEM, null, null)
        }

        val found = ArrayList<BBShowGuardLoader>()
        var loadSites = 0
        for (data in candidates) {
            val invokes = runCatching { data.invokes }.getOrNull().orEmpty()
            val loadsLibrary = invokes.any { invoked ->
                invoked.className == JAVA_LANG_SYSTEM && invoked.name == SYSTEM_LOAD_LIBRARY
            }
            if (!loadsLibrary) continue
            loadSites++
            val literal = runCatching { data.usingStrings }.getOrNull().orEmpty()
                .filter { it.contains(MOD_NATIVE_LIB_STEM) }
                .minByOrNull { it.length }
                ?: continue
            found += BBShowGuardLoader(literal, data.className, data.methodName)
        }

        if (found.isEmpty()) {
            report.optional(
                "guard-loader",
                "no System.loadLibrary site references \"$MOD_NATIVE_LIB_STEM\" " +
                    "($loadSites load site(s) inspected); hiding the trait-named library only"
            )
            return BBShowGuardLoader(MOD_NATIVE_LIB_STEM, null, null)
        }

        val libraries = found.map { it.libraryName }.distinct()
        if (libraries.size > 1) {
            report.error("guard-loader", "ambiguous load literals=${libraries}")
            return null
        }
        val loader = found.first()
        val statics = found.count { it.methodName == STATIC_INITIALIZER }
        report.found(
            "guard-loader",
            "${loader.className}#${loader.methodName} loads \"${loader.libraryName}\"" +
                (if (found.size > 1) " (+${found.size - 1} site(s), $statics static initializer(s))" else "")
        )
        return loader
    }

    /** Discovers the gate class by its strings and static 0-arg boolean flags. */
    private fun scanGate(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): BBShowGateSymbols? {
        if (bridge == null) {
            report.error("gate", "DexKit unavailable; gate symbols cannot be resolved")
            return null
        }
        val classDataList = bridge.findClass {
            matcher { usingStrings("accountMigrate", "bili.passport.auth") }
        }
        if (classDataList.isEmpty()) {
            report.missing("gate", "no class uses \"accountMigrate\" + \"bili.passport.auth\"")
            return null
        }
        val candidates = classDataList.mapNotNull { data ->
            val clazz = runCatching { data.getInstance(classLoader) }.getOrNull() ?: return@mapNotNull null
            if (clazz.isInterface) return@mapNotNull null
            val gates = clazz.declaredMethods.filter {
                Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 &&
                    it.returnType == java.lang.Boolean.TYPE
            }
            if (gates.isEmpty()) null else clazz to gates
        }
        when {
            candidates.isEmpty() -> {
                report.missing(
                    "gate",
                    "${classDataList.size} class(es) matched but none declare static 0-arg boolean gates"
                )
                return null
            }
            candidates.size > 1 -> {
                report.error("gate", "ambiguous candidates=${candidates.map { it.first.name }}")
                return null
            }
        }

        val (clazz, gates) = candidates.first()
        val mid = uniqueStatic(clazz, "gate-mid", report) { it.returnType == java.lang.Long.TYPE }
        val account = uniqueStatic(clazz, "gate-account", report) {
            !it.returnType.isPrimitive &&
                it.returnType != String::class.java &&
                !it.returnType.name.startsWith("java.")
        }
        if (mid == null && account == null) {
            // Requires at least one login probe.
            report.error("gate", "no login probe (mid/account) resolved; gate hook not installed")
            return null
        }
        report.found("gate", clazz.name)
        report.found("gate-flags", gates.joinToString(",") { it.name })
        return BBShowGateSymbols(
            gateClass = ClassDescriptor.of(clazz),
            gates = gates.map { MethodDescriptor.of(it) },
            midProbe = mid,
            accountProbe = account
        )
    }

    /** Discovers the anti-Xposed detector by its strings and result shape. */
    private fun scanAntiDetect(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): BBShowAntiDetectSymbols? {
        if (bridge == null) {
            report.error("anti-detect", "DexKit unavailable; anti-detect symbols cannot be resolved")
            return null
        }
        val classDataList = bridge.findClass {
            matcher { usingStrings("de.robv.android.xposed.XposedBridge", "riskdetect.hook") }
        }
        if (classDataList.isEmpty()) {
            report.missing(
                "anti-detect",
                "no class uses \"de.robv.android.xposed.XposedBridge\" + \"riskdetect.hook\""
            )
            return null
        }

        class Candidate(
            val clazz: Class<*>,
            val detects: List<Method>,
            val aggregate: Method,
            val resultType: Class<*>
        )

        val candidates = classDataList.mapNotNull { data ->
            val clazz = runCatching { data.getInstance(classLoader) }.getOrNull() ?: return@mapNotNull null
            val aggregate = clazz.declaredMethods.firstOrNull {
                Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 &&
                    java.util.Map::class.java.isAssignableFrom(it.returnType)
            } ?: return@mapNotNull null
            val detects = clazz.declaredMethods.filter {
                Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 &&
                    !it.returnType.isPrimitive &&
                    it.returnType != String::class.java &&
                    !java.util.Map::class.java.isAssignableFrom(it.returnType)
            }
            if (detects.isEmpty()) return@mapNotNull null
            val resultType = detects.first().returnType
            if (detects.any { it.returnType != resultType }) return@mapNotNull null
            if (runCatching { resultType.getDeclaredConstructor() }.isFailure) return@mapNotNull null
            if (resultType.declaredFields.count { it.type == java.lang.Boolean.TYPE } < 3) {
                return@mapNotNull null
            }
            Candidate(clazz, detects, aggregate, resultType)
        }

        when {
            candidates.isEmpty() -> {
                report.missing(
                    "anti-detect",
                    "${classDataList.size} class(es) matched but none satisfy the structural invariants"
                )
                return null
            }
            candidates.size > 1 -> {
                report.error("anti-detect", "ambiguous candidates=${candidates.map { it.clazz.name }}")
                return null
            }
        }

        val candidate = candidates.first()
        report.found("anti-detect", candidate.clazz.name)
        report.found("anti-detect-methods", candidate.detects.joinToString(",") { it.name })
        report.found("anti-detect-aggregate", candidate.aggregate.name)
        report.found("anti-detect-result", candidate.resultType.name)
        return BBShowAntiDetectSymbols(
            detector = ClassDescriptor.of(candidate.clazz),
            detects = candidate.detects.map { MethodDescriptor.of(it) },
            aggregate = MethodDescriptor.of(candidate.aggregate),
            resultClass = ClassDescriptor.of(candidate.resultType)
        )
    }

    /** Discovers the APK signature check in the patch's Utils class. */
    private fun scanSignatureCheck(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport
    ): BBShowSignatureCheckSymbols? {
        val clazz = runCatching { classLoader.loadClass(SEED_MOD_UTILS) }.getOrNull()
        if (clazz == null) {
            report.optional("signature-check", "seed $SEED_MOD_UTILS not present in this client")
            return null
        }
        val candidates = clazz.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 0 &&
                it.returnType == java.lang.Boolean.TYPE
        }
        when {
            candidates.isEmpty() -> {
                report.optional("signature-check", "no static 0-arg boolean in ${clazz.name}")
                return null
            }
            candidates.size == 1 -> {
                val only = candidates.first()
                report.found("signature-check", "${clazz.name}#${only.name} (sole candidate)")
                return BBShowSignatureCheckSymbols(MethodDescriptor.of(only))
            }
        }

        val evidenceByMethod = signatureEvidence(bridge, clazz, candidates.map { it.name })
        val scored = candidates.map { it to (evidenceByMethod[it.name] ?: emptyList()) }
        val withEvidence = scored.filter { it.second.isNotEmpty() }
        return when {
            withEvidence.size == 1 -> {
                val (method, evidence) = withEvidence.first()
                report.found("signature-check", "${clazz.name}#${method.name} (${evidence.joinToString(", ")})")
                BBShowSignatureCheckSymbols(MethodDescriptor.of(method))
            }
            withEvidence.isEmpty() -> {
                report.error(
                    "signature-check",
                    "ambiguous candidates=${candidates.map { it.name }} and no android.content.pm call evidence"
                )
                null
            }
            else -> {
                report.error(
                    "signature-check",
                    "ambiguous candidates with pm evidence=${withEvidence.map { it.first.name }}"
                )
                null
            }
        }
    }

    /**
     * Returns android.content.pm call evidence for each of [methodNames] in one bridge query:
     * all 0-arg methods of [owner] are fetched once and matched by name.
     */
    private fun signatureEvidence(
        bridge: DexKitBridge?,
        owner: Class<*>,
        methodNames: List<String>
    ): Map<String, List<String>> {
        if (bridge == null) return emptyMap()
        val wanted = methodNames.toSet()
        val found = runCatching {
            bridge.findMethod {
                matcher {
                    declaredClass(owner)
                    paramCount(count = 0)
                }
            }
        }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, List<String>>()
        for (data in found) {
            if (data.name !in wanted) continue
            out[data.name] = data.invokes.mapNotNull { invoked ->
                val owner2 = invoked.className
                val returnType = invoked.returnTypeName
                when {
                    owner2.startsWith(PMS_PACKAGE_PREFIX) -> "$owner2.${invoked.name}"
                    returnType.startsWith(PMS_PACKAGE_PREFIX) ||
                        returnType.startsWith("[L" + PMS_PACKAGE_PREFIX) -> "$owner2.${invoked.name}->$returnType"
                    else -> null
                }
            }.distinct().take(3)
        }
        return out
    }

    private class ToastSeed(
        val point: String,
        val className: String,
        val methodName: String,
        val paramTypes: List<Class<*>>
    )

    private fun toastSeeds(): List<ToastSeed> = listOf(
        ToastSeed(
            "toast-btoastv3", SEED_HOST_BTOAST, "show",
            listOf(Context::class.java, String::class.java, java.lang.Integer.TYPE, java.lang.Integer.TYPE)
        ),
        ToastSeed(
            "toast-revanced-string", SEED_MOD_TOASTS, "show",
            listOf(String::class.java, java.lang.Integer.TYPE, java.lang.Integer.TYPE)
        ),
        ToastSeed(
            "toast-revanced-context", SEED_MOD_TOASTS, "show",
            listOf(Context::class.java, String::class.java, java.lang.Integer.TYPE, java.lang.Integer.TYPE)
        ),
        ToastSeed(
            "toast-toasthelper", SEED_HOST_TOAST_HELPER, "showToast",
            listOf(Context::class.java, String::class.java, java.lang.Integer.TYPE, java.lang.Integer.TYPE)
        )
    )

    /** Validates toast seeds and pre-computes the String argument index of each target. */
    private fun scanToastTargets(classLoader: ClassLoader, report: HookPointReport): List<BBShowToastTarget> {
        val out = ArrayList<BBShowToastTarget>()
        for (seed in toastSeeds()) {
            val clazz = runCatching { classLoader.loadClass(seed.className) }.getOrNull()
            if (clazz == null) {
                report.optional(seed.point, "${seed.className} absent")
                continue
            }
            val stringIndexes = seed.paramTypes.withIndex()
                .filter { it.value == String::class.java }
                .map { it.index }
            if (stringIndexes.size != 1) {
                report.optional(seed.point, "seed signature has ${stringIndexes.size} String params")
                continue
            }
            val method = runCatching {
                clazz.getDeclaredMethod(seed.methodName, *seed.paramTypes.toTypedArray())
            }.getOrNull()
            if (method == null) {
                report.optional(seed.point, "${seed.className}#${seed.methodName} missing")
                continue
            }
            out += BBShowToastTarget(MethodDescriptor.of(method), stringIndexes.first())
            report.found(seed.point, "${seed.className}#${seed.methodName}")
        }
        return out
    }

    // ── helpers ─────────────────────────────────────────────────────────

    /** Returns the single static 0-arg method matching [predicate], or null. */
    private fun uniqueStatic(
        clazz: Class<*>,
        point: String,
        report: HookPointReport,
        predicate: (Method) -> Boolean
    ): MethodDescriptor? {
        val matches = clazz.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && predicate(it)
        }
        return when {
            matches.isEmpty() -> {
                report.optional(point, "no matching static 0-arg method on ${clazz.name}")
                null
            }
            matches.size > 1 -> {
                report.error(point, "ambiguous=${matches.map { it.name }} on ${clazz.name}")
                null
            }
            else -> {
                report.found(point, matches.first().name)
                MethodDescriptor.of(matches.first())
            }
        }
    }

    private fun ClassLoader.isLoadable(name: String): Boolean =
        runCatching { loadClass(name) }.isSuccess

    /** Marker exception that invalidates the whole cache. */
    private class InvalidCache(message: String) : Exception(message)
}
