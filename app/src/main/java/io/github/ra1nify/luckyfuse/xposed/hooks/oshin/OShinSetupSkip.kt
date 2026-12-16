package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.app.Application
import android.content.Context
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.DexKitSession
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Skips the OShin first-run wizard by writing setup credentials and redirecting the start destination.
 */
object OShinSetupSkip {

    private const val TAG = "OShinSetupSkip"

    private const val KEY_SEED = "is_first_launch"

    private const val MAIN_DESTINATION = "MainDestination"

    private const val WELCOME_DESTINATION = "WelcomeDestination"

    /** Setup credentials written through the settings facade. */
    private val CREDENTIALS = listOf(
        "is_first_launch" to true,
        "legal_1.2" to true,
        "desktop_mode_intro_shown" to true
    )

    /** True once a full apply() succeeded in this process; prevents interceptor stacking. */
    private val applied = AtomicBoolean(false)

    private val memoLock = Any()

    @Volatile
    private var memoKey: String? = null

    @Volatile
    private var memoSeeds: List<Class<*>>? = null

    @Volatile
    private var memoMain: Any? = null

    fun apply(module: XposedModule, app: Application) {
        if (app.packageName != SpecPackages.OSHIN) return
        if (!applied.compareAndSet(false, true)) return
        val reports = HookPointReport(TAG)
        val classLoader = app.classLoader
        val env = HostEnv.of(app.applicationInfo)

        val store = OShinSettingsStore.resolve(env, classLoader, reports)
        if (store != null) {
            writeCredentials(store, reports)
        }

        var hooked = 0
        DexKitSession.withBridge(env.fingerprint.sourceDir, reports, "setup-scan") { bridge ->
            val seeds = seedClasses(classLoader, bridge, reports, env)
            hooked = pinStartDestination(module, classLoader, bridge, seeds, reports, env)
        }

        if (hooked == 0) {
            // Nothing installed (host changed or classes unavailable); allow a later retry.
            applied.set(false)
        }
        reports.logStatus("oshin-setup", app.packageName, "runtime", installed = hooked)
    }

    /** Replaces the Welcome destination returned by the start resolver with Main. */
    private fun pinStartDestination(
        module: XposedModule,
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        seeds: List<Class<*>>,
        report: HookPointReport,
        env: HostEnv
    ): Int {
        val resolvers = seeds.flatMap { clazz ->
            clazz.declaredMethods.filter { isStartResolver(it) }
        }
        if (resolvers.isEmpty()) {
            report.missing("setup-nav", "no static (Context) -> interface method in the seed classes")
            return 0
        }
        if (bridge == null) {
            report.error("setup-nav", "DexKit unavailable; cannot resolve the destination singletons")
            return 0
        }

        val navType = resolvers.first().returnType
        val main = memoizedMain(env, bridge, classLoader, navType)
        if (main == null) {
            report.missing("setup-nav", "no ${navType.name} implementation named $MAIN_DESTINATION")
            return 0
        }

        var hooked = 0
        for (method in resolvers) {
            try {
                module.hookTracked(method, "oshin-setup-0").intercept { chain ->
                    val actual = chain.proceed()
                    if (actual?.toString() == WELCOME_DESTINATION) main else actual
                }
                hooked++
            } catch (t: Throwable) {
                report.error("setup-nav:${method.name}", t)
            }
        }
        if (hooked > 0) {
            report.found("setup-nav", "$hooked resolver(s): $WELCOME_DESTINATION -> $MAIN_DESTINATION")
        }
        return if (hooked > 0) 1 else 0
    }

    /** Returns the memoized Main destination for this host build, scanning once per process. */
    private fun memoizedMain(
        env: HostEnv,
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        navType: Class<*>
    ): Any? {
        val key = env.fingerprint.toString()
        memoMain?.takeIf { memoKey == key }?.let { return it }
        return synchronized(memoLock) {
            memoMain?.takeIf { memoKey == key }
                ?: destinationInstance(bridge, classLoader, navType, MAIN_DESTINATION).also { main ->
                    if (main != null) {
                        memoMain = main
                        memoKey = key
                    }
                }
        }
    }

    /** Finds the `INSTANCE` singleton of [navType] whose `toString()` equals [wanted]. */
    private fun destinationInstance(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        navType: Class<*>,
        wanted: String
    ): Any? {
        val implementors = bridge.findClass {
            matcher {
                addInterface(navType.name)
            }
        }
        for (data in implementors) {
            val clazz = runCatching { data.getInstance(classLoader) }.getOrNull() ?: continue
            val field = clazz.declaredFields.firstOrNull { it.name == "INSTANCE" } ?: continue
            val instance = runCatching {
                field.isAccessible = true
                field.get(null)
            }.getOrNull() ?: continue
            if (instance.toString() == wanted) return instance
        }
        return null
    }

    private fun isStartResolver(method: Method): Boolean =
        Modifier.isStatic(method.modifiers) &&
            method.returnType.isInterface &&
            method.parameterCount == 1 &&
            method.parameterTypes[0] == Context::class.java

    private fun writeCredentials(store: Class<*>, report: HookPointReport) {
        val setter = OShinSettingsStore.boolSetter(store)
        if (setter == null) {
            report.error("setup-skip", "${store.name} has no static (String,boolean)->void")
            return
        }
        var written = 0
        for ((key, value) in CREDENTIALS) {
            try {
                setter.invoke(null, key, value)
                written++
            } catch (t: Throwable) {
                report.error("setup-skip", "cannot write $key: ${HookPointReport.describe(t)}")
            }
        }
        if (written == CREDENTIALS.size) {
            report.found(
                "setup-skip",
                "wrote ${CREDENTIALS.joinToString(", ") { "${it.first}=${it.second}" }}"
            )
        }
    }

    /** Returns classes whose constant pool contains [KEY_SEED], memoized per host build. */
    private fun seedClasses(
        classLoader: ClassLoader,
        bridge: DexKitBridge?,
        report: HookPointReport,
        env: HostEnv
    ): List<Class<*>> {
        val key = env.fingerprint.toString()
        memoSeeds?.takeIf { memoKey == key }?.let { return it }
        if (bridge == null) {
            report.error("setup", "DexKit unavailable")
            return emptyList()
        }
        val seeds = bridge.findClass {
            matcher {
                usingStrings(KEY_SEED)
            }
        }
        if (seeds.isEmpty()) {
            report.missing("setup", "no class carries \"$KEY_SEED\"")
            return emptyList()
        }
        val resolved = seeds.mapNotNull { runCatching { it.getInstance(classLoader) }.getOrNull() }
        if (resolved.isNotEmpty()) {
            synchronized(memoLock) {
                memoSeeds = resolved
                memoKey = key
            }
        }
        return resolved
    }
}
