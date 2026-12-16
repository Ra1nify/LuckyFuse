package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import io.github.ra1nify.luckyfuse.xposed.symbol.MethodDescriptor
import io.github.ra1nify.luckyfuse.xposed.symbol.SymbolCache
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Disables OShin AI assistant and community features.
 * Assistant entries are short-circuited at manifest components; community calls return host `Result.failure`.
 */
object OShinFeatureRemoval {

    private const val TAG = "OShinFeatureRemoval"

    private const val SPEC = "oshin"

    /** Failure message shown by the host community UI. */
    private const val COMMUNITY_DISABLED_MESSAGE = "OShit Target\nCommunity disabled"

    // Unobfuscated host classes and manifest components.
    private const val COMMUNITY_VM = "com.suqi8.oshin.ui.feature.community.CommunityHomeViewModel"
    private const val RULE_IMPORT_VM = "com.suqi8.oshin.ui.feature.rule.RuleImportViewModel"

    private const val ASSISTANT_ENTRY = "com.suqi8.oshin.assistant.entry.AssistantEntryActivity"
    private const val ASSISTANT_RETURN = "com.suqi8.oshin.assistant.AssistantReturnActivity"
    private const val ASSISTANT_OPEN = "com.suqi8.oshin.assistant.background.AssistantOpenActivity"
    private const val ASSISTANT_TILE = "com.suqi8.oshin.assistant.entry.AssistantTileService"
    private const val ASSISTANT_BOOT = "com.suqi8.oshin.assistant.background.AssistantBootReceiver"
    private const val ASSISTANT_CHECK = "com.suqi8.oshin.assistant.background.AssistantCheckReceiver"
    private const val ASSISTANT_RUN = "com.suqi8.oshin.assistant.background.AssistantRunService"

    /** AI navigation destination prefix. */
    private const val AI_NAV_PREFIX = "com.suqi8.oshin.navigation.Assistant"

    private const val AI_DESTINATION = "com.suqi8.oshin.navigation.AssistantDestination"

    /** Assistant bubble preference key. */
    private const val BUBBLE_PREF_KEY = "assistant_bubble"

    private const val NAV_CACHE_FILE = "luckyfuse_oshin_assistant_nav.json"

    private const val NAV_RULE_VERSION = 1

    private const val KEY_NAV_METHODS = "nav_methods"

    /** Community view models with suspend loaders. */
    private val COMMUNITY_LOADER_VMS = listOf(
        COMMUNITY_VM,
        "com.suqi8.oshin.ui.feature.community.CommunityPostViewModel",
        "com.suqi8.oshin.ui.feature.community.CommunityPublishViewModel"
    )

    private val assistantInstalled = AtomicBoolean(false)

    private val communityInstalled = AtomicBoolean(false)

    /** Installs hooks for every AI assistant entry. */
    fun installAssistant(
        module: XposedModule,
        classLoader: ClassLoader,
        packageName: String,
        env: HostEnv
    ) {
        if (packageName != SpecPackages.OSHIN) return
        if (!assistantInstalled.compareAndSet(false, true)) return

        val report = HookPointReport(TAG)
        var hooked = 0
        var total = 0

        total++
        hooked += finishOnCreate(
            module, classLoader, ASSISTANT_ENTRY, "assistant-entry", report
        )
        total++
        hooked += finishOnCreate(
            module, classLoader, ASSISTANT_RETURN, "assistant-return", report
        )
        total++
        hooked += finishOnCreate(
            module, classLoader, ASSISTANT_OPEN, "assistant-open", report
        )
        total++
        hooked += muteTileClick(
            module, classLoader, ASSISTANT_TILE, "assistant-tile", report
        )
        total++
        hooked += blockReceive(
            module, classLoader, ASSISTANT_BOOT, "assistant-boot", report
        )
        total++
        hooked += blockReceive(
            module, classLoader, ASSISTANT_CHECK, "assistant-check", report
        )
        total++
        hooked += blockForegroundService(
            module, classLoader, ASSISTANT_RUN, "assistant-run-service", report
        )

        total++
        hooked += muteTileState(module, classLoader, "assistant-tile-state", report)

        total++
        hooked += blockShortcutPush(module, classLoader, "assistant-shortcut", report)

        total++
        hooked += blockAssistantNavigation(module, classLoader, env, "assistant-nav", report)

        total++
        hooked += forceBubbleOff(module, classLoader, env, "assistant-bubble", report)

        if (hooked == 0) {
            assistantInstalled.set(false)
            Log.e(TAG, "assistant: no entry could be muted for $packageName")
        }
        report.logStatus("$SPEC/assistant", packageName, "runtime", installed = hooked, total = total)
    }

    /** Installs hooks for community repository endpoints and VM suspend loaders. */
    fun installCommunity(module: XposedModule, classLoader: ClassLoader, packageName: String) {
        if (packageName != SpecPackages.OSHIN) return
        if (!communityInstalled.compareAndSet(false, true)) return

        val report = HookPointReport(TAG)
        var hooked = 0
        val total = 2

        hooked += killCommunityRepository(module, classLoader, report)
        hooked += muteCommunityLoaders(module, classLoader, report)

        if (hooked == 0) {
            communityInstalled.set(false)
            Log.e(TAG, "community: no repository/loader could be hooked for $packageName")
        }
        report.logStatus("$SPEC/community", packageName, "runtime", installed = hooked, total = total)
    }

    /** Hooks `onCreate` and finishes the entry Activity. */
    private fun finishOnCreate(
        module: XposedModule,
        classLoader: ClassLoader,
        className: String,
        point: String,
        report: HookPointReport
    ): Int {
        val onCreate = declaredMethod(classLoader, className, "onCreate", Bundle::class.java)
            ?: return miss(report, point, className)
        return try {
            module.hookTracked(onCreate, "oshin-feature-0").intercept { chain ->
                (chain.thisObject as? Activity)?.let { activity ->
                    runCatching { activity.finish() }
                }
                null
            }
            report.found(point, "$className#onCreate")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Hooks `onClick` and ignores quick-settings tile taps. */
    private fun muteTileClick(
        module: XposedModule,
        classLoader: ClassLoader,
        className: String,
        point: String,
        report: HookPointReport
    ): Int {
        val onClick = declaredMethod(classLoader, className, "onClick")
            ?: return miss(report, point, className)
        return try {
            module.hookTracked(onClick, "oshin-feature-1").intercept { null }
            report.found(point, "$className#onClick")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Hooks `onReceive` and drops the broadcast. */
    private fun blockReceive(
        module: XposedModule,
        classLoader: ClassLoader,
        className: String,
        point: String,
        report: HookPointReport
    ): Int {
        val onReceive = declaredMethod(
            classLoader, className, "onReceive", Context::class.java, Intent::class.java
        ) ?: return miss(report, point, className)
        return try {
            module.hookTracked(onReceive, "oshin-feature-2").intercept { null }
            report.found(point, "$className#onReceive")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Hooks `onStartCommand`, stops the service and returns `START_NOT_STICKY`. */
    private fun blockForegroundService(
        module: XposedModule,
        classLoader: ClassLoader,
        className: String,
        point: String,
        report: HookPointReport
    ): Int {
        val onStartCommand = declaredMethod(
            classLoader, className, "onStartCommand",
            Intent::class.java, Integer.TYPE, Integer.TYPE
        ) ?: return miss(report, point, className)
        return try {
            module.hookTracked(onStartCommand, "oshin-feature-3").intercept { chain ->
                (chain.thisObject as? Service)?.let { service ->
                    runCatching { service.stopSelf() }
                }
                // Service.START_NOT_STICKY
                2
            }
            report.found(point, "$className#onStartCommand")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Marks the tile `STATE_UNAVAILABLE` in `onStartListening`. */
    private fun muteTileState(
        module: XposedModule,
        classLoader: ClassLoader,
        point: String,
        report: HookPointReport
    ): Int {
        val method = declaredMethod(classLoader, ASSISTANT_TILE, "onStartListening")
            ?: return miss(report, point, ASSISTANT_TILE)
        return try {
            module.hookTracked(method, "oshin-feature-4").intercept { chain ->
                (chain.thisObject as? TileService)?.let { service ->
                    runCatching {
                        service.qsTile?.apply {
                            state = Tile.STATE_UNAVAILABLE
                            updateTile()
                        }
                    }
                }
                null
            }
            report.found(point, "$ASSISTANT_TILE#onStartListening -> STATE_UNAVAILABLE")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Hooks `ShortcutManager.pushDynamicShortcut`. */
    private fun blockShortcutPush(
        module: XposedModule,
        classLoader: ClassLoader,
        point: String,
        report: HookPointReport
    ): Int {
        val method = runCatching {
            Class.forName("android.content.pm.ShortcutManager", false, classLoader)
                .getDeclaredMethod("pushDynamicShortcut", ShortcutInfo::class.java)
        }.getOrNull() ?: return miss(report, point, "android.content.pm.ShortcutManager")
        return try {
            module.hookTracked(method, "oshin-feature-5").intercept { null }
            report.found(point, "ShortcutManager#pushDynamicShortcut -> not pushed")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Hooks boolean navigation methods and drops destinations under [AI_NAV_PREFIX]. */
    private fun blockAssistantNavigation(
        module: XposedModule,
        classLoader: ClassLoader,
        env: HostEnv,
        point: String,
        report: HookPointReport
    ): Int {
        val destination = loadClass(classLoader, AI_DESTINATION)
            ?: return miss(report, point, AI_DESTINATION)
        val navKey = destination.interfaces.firstOrNull()
            ?: return miss(report, point, "$AI_DESTINATION nav key interface")

        var hooked = 0
        for (method in resolveAssistantNavMethods(classLoader, env, navKey, point, report)) {
            try {
                module.hookTracked(method, "oshin-feature-6").intercept { chain ->
                    val target = chain.getArg(0)
                    if (target != null && target.javaClass.name.startsWith(AI_NAV_PREFIX)) {
                        false
                    } else {
                        chain.proceed()
                    }
                }
                hooked++
            } catch (t: Throwable) {
                report.error("$point:${method.name}", t)
            }
        }

        if (hooked > 0) {
            report.found(point, "$hooked navigate method(s) drop $AI_NAV_PREFIX*")
        } else {
            report.missing(point, "no (${navKey.name})->boolean method found")
        }
        return if (hooked > 0) 1 else 0
    }

    /**
     * Resolves `(navKey) -> boolean` navigation methods, restoring them from the symbol
     * cache when possible and scanning with DexKit only on a cache miss.
     */
    private fun resolveAssistantNavMethods(
        classLoader: ClassLoader,
        env: HostEnv,
        navKey: Class<*>,
        point: String,
        report: HookPointReport
    ): List<Method> {
        val cache = SymbolCache.create(env.dataDir, NAV_CACHE_FILE, TAG)
        cache.load(NAV_RULE_VERSION, env.fingerprint)?.let { root ->
            val restored = ArrayList<Method>()
            val arr = root.optJSONArray(KEY_NAV_METHODS)
            var intact = arr != null
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val descriptor = MethodDescriptor.fromJson(arr.optJSONObject(i))
                    val method = descriptor?.restore(classLoader, requireStatic = false)
                    if (method == null || method.returnType != java.lang.Boolean.TYPE) {
                        intact = false
                        break
                    }
                    restored += method
                }
            }
            if (intact && restored.isNotEmpty()) return restored
        }

        var scanned: List<Method> = emptyList()
        DexKitSession.withBridge(env.fingerprint.sourceDir, report, point) { bridge ->
            val found = bridge?.findMethod {
                matcher {
                    paramTypes(navKey)
                    returnType(java.lang.Boolean.TYPE)
                }
            } ?: emptyList()
            scanned = found.mapNotNull { data ->
                runCatching { data.getMethodInstance(classLoader) }.getOrNull()
            }
        }
        if (scanned.isNotEmpty()) {
            val arr = JSONArray()
            scanned.forEach { arr.put(MethodDescriptor.of(it).toJson()) }
            cache.save(
                NAV_RULE_VERSION,
                env.fingerprint,
                JSONObject().put(KEY_NAV_METHODS, arr)
            )
        }
        return scanned
    }

    /** Hooks the settings getter and forces `assistant_bubble` to false. */
    private fun forceBubbleOff(
        module: XposedModule,
        classLoader: ClassLoader,
        env: HostEnv,
        point: String,
        report: HookPointReport
    ): Int {
        val store = OShinSettingsStore.resolve(env, classLoader, report)
            ?: return miss(report, point, "OShin settings store")
        val getter = OShinSettingsStore.boolGetter(store)
            ?: return miss(report, point, "${store.name} bool getter")
        return try {
            module.hookTracked(getter, "oshin-feature-7").intercept { chain ->
                if (chain.args.getOrNull(0) == BUBBLE_PREF_KEY) false else chain.proceed()
            }
            report.found(point, "${store.name}#boolGetter($BUBBLE_PREF_KEY) -> false")
            1
        } catch (t: Throwable) {
            report.error(point, t)
            0
        }
    }

    /** Makes community repository endpoints return a host-built `Result.failure`. */
    private fun killCommunityRepository(
        module: XposedModule,
        classLoader: ClassLoader,
        report: HookPointReport
    ): Int {
        val homeVm = loadClass(classLoader, COMMUNITY_VM)
            ?: return miss(report, "community", COMMUNITY_VM)
        val ruleVm = loadClass(classLoader, RULE_IMPORT_VM)
            ?: return miss(report, "community", RULE_IMPORT_VM)

        val homeParams = homeVm.declaredConstructors.firstOrNull()?.parameterTypes.orEmpty()
        val ruleParams = ruleVm.declaredConstructors.firstOrNull()?.parameterTypes.orEmpty()
        if (homeParams.size < 2 || ruleParams.size < 3) {
            report.error(
                "community",
                "unexpected ctor shapes: $COMMUNITY_VM($homeParams.size) / $RULE_IMPORT_VM($ruleParams.size)"
            )
            return 0
        }

        val repository = homeParams[1]
        if (repository != ruleParams[2]) {
            report.error(
                "community",
                "repository identity mismatch: ${repository.name} vs ${ruleParams[2].name}"
            )
            return 0
        }

        val endpoints = repository.declaredMethods.filter { method ->
            method.returnType == Any::class.java &&
                !method.isSynthetic &&
                !(method.parameterCount >= 2 && method.parameterTypes[0].isInterface)
        }
        if (endpoints.isEmpty()) {
            report.error("community", "${repository.name}: no outer endpoint found")
            return 0
        }

        val createFailure = hostFailureFactory(classLoader)
        if (createFailure == null) {
            report.error("community", "host kotlin.ResultKt.createFailure unavailable")
            return 0
        }

        var hooked = 0
        for (method in endpoints) {
            try {
                module.hookTracked(method, "oshin-feature-8").intercept { chain ->
                    try {
                        createFailure.invoke(null, RuntimeException(COMMUNITY_DISABLED_MESSAGE))
                    } catch (t: Throwable) {
                        chain.proceed()
                    }
                }
                hooked++
            } catch (t: Throwable) {
                report.error("community:${method.name}", t)
            }
        }
        if (hooked == 0) {
            report.error("community", "${repository.name}: no endpoint could be hooked")
            return 0
        }
        report.found(
            "community",
            "${repository.name}: $hooked/${endpoints.size} endpoint(s) -> Result.failure " +
                "(choke point untouched; script/rule sharing dies too)"
        )
        return 1
    }

    /** Hooks community VM suspend loaders and returns a host-built `Result.failure`. */
    private fun muteCommunityLoaders(
        module: XposedModule,
        classLoader: ClassLoader,
        report: HookPointReport
    ): Int {
        val createFailure = hostFailureFactory(classLoader)
            ?: run {
                report.error("community-loader", "host kotlin.ResultKt.createFailure unavailable")
                return 0
            }

        var hooked = 0
        for (className in COMMUNITY_LOADER_VMS) {
            val clazz = loadClass(classLoader, className)
            if (clazz == null) {
                report.optional("community-loader:${className.substringAfterLast('.')}", "absent")
                continue
            }
            var count = 0
            for (method in clazz.declaredMethods) {
                if (method.returnType != Any::class.java || method.isSynthetic) continue
                if (Modifier.isStatic(method.modifiers)) continue
                if (method.parameterTypes.lastOrNull()?.name != "kotlin.coroutines.Continuation") {
                    continue
                }
                try {
                    module.hookTracked(method, "oshin-feature-9").intercept { chain ->
                        try {
                            createFailure.invoke(
                                null,
                                RuntimeException(COMMUNITY_DISABLED_MESSAGE)
                            )
                        } catch (t: Throwable) {
                            chain.proceed()
                        }
                    }
                    count++
                } catch (t: Throwable) {
                    report.error("community-loader:${clazz.simpleName}#${method.name}", t)
                }
            }
            if (count > 0) {
                report.found("community-loader:${clazz.simpleName}", "$count suspend method(s)")
                hooked += count
            } else {
                report.optional("community-loader:${clazz.simpleName}", "no suspend loader method")
            }
        }
        return if (hooked > 0) 1 else 0
    }

    /** Returns the host `ResultKt.createFailure` method. */
    private fun hostFailureFactory(classLoader: ClassLoader): Method? = runCatching {
        Class.forName("kotlin.ResultKt", false, classLoader)
            .getDeclaredMethod("createFailure", Throwable::class.java)
            .apply { isAccessible = true }
    }.getOrNull()

    private fun loadClass(classLoader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, classLoader) }.getOrNull()

    private fun declaredMethod(
        classLoader: ClassLoader,
        className: String,
        methodName: String,
        vararg parameterTypes: Class<*>
    ): Method? {
        val clazz = loadClass(classLoader, className) ?: return null
        return runCatching {
            clazz.getDeclaredMethod(methodName, *parameterTypes)
        }.getOrNull()
    }

    private fun miss(report: HookPointReport, point: String, className: String): Int {
        report.missing(point, "$className not present in this build")
        return 0
    }
}
