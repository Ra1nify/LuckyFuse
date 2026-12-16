package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.content.ContentProvider
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import java.util.concurrent.atomic.AtomicBoolean

/**
 * OShin ad blocking: SDK bootstrap blocking and carousel banner removal.
 * Carousel symbols come from [OShinAdResolver].
 */
object OShinAdHook {

    private const val TAG = "OShinAdHook"

    private const val SPEC = "oshin"

    /** Ad SDK provider package prefixes. */
    private val AD_PROVIDER_PREFIXES = listOf(
        "com.anythink.",
        "com.yd.saas.",
        "com.smartdigimkt.",
        "com.mgmobi",
        "com.huawei.openalliance.ad."
    )

    /** TopOn ad manager class. */
    private const val TO_AD_MANAGER_HOLDER = "com.yd.saas.topon.config.TOAdManagerHolder"

    /** SDK hook point count. */
    private const val SDK_HOOK_POINTS = 2

    private val installed = AtomicBoolean(false)

    private val carouselInstalled = AtomicBoolean(false)

    /** Number of carousel hook points installed by the last attempt. */
    @Volatile
    private var lastCarouselHooked = 0

    /** Number of SDK hook points installed by the last attempt. */
    @Volatile
    private var lastSdkHooked = 0

    /**
     * Installs the SDK hooks and returns the installed hook point count.
     * Returns the previous result when already installed.
     */
    fun installSdkBlock(module: XposedModule, classLoader: ClassLoader, packageName: String): Int {
        if (packageName != SpecPackages.OSHIN) return 0
        if (!installed.compareAndSet(false, true)) return lastSdkHooked

        val report = HookPointReport(TAG)
        var hooked = 0

        hooked += blockAdProviders(module, report)
        hooked += blockAdManagerInit(module, classLoader, report)

        if (hooked == 0) {
            installed.set(false)
            Log.e(TAG, "no SDK hook point installed for $packageName; SDK ads stay enabled")
        }
        lastSdkHooked = hooked
        report.logStatus(SPEC, packageName, "runtime", installed = hooked, total = SDK_HOOK_POINTS)
        return hooked
    }

    /** Returns false from ad SDK provider `onCreate` calls. */
    private fun blockAdProviders(module: XposedModule, report: HookPointReport): Int {
        return try {
            val onCreate = ContentProvider::class.java.getDeclaredMethod("onCreate")
            module.hookTracked(onCreate, "oshin-ad-0").intercept { chain ->
                val provider = chain.thisObject as? ContentProvider
                val className = provider?.javaClass?.name
                if (className != null && AD_PROVIDER_PREFIXES.any { className.startsWith(it) }) {
                    false
                } else {
                    chain.proceed()
                }
            }
            report.found(
                "ad-providers",
                "ContentProvider.onCreate gated for ${AD_PROVIDER_PREFIXES.size} prefixes"
            )
            1
        } catch (t: Throwable) {
            report.error("ad-providers", t)
            0
        }
    }

    /** Short-circuits TopOn `init`/`initSdk` void methods. */
    private fun blockAdManagerInit(
        module: XposedModule,
        classLoader: ClassLoader,
        report: HookPointReport
    ): Int {
        val clazz = try {
            classLoader.loadClass(TO_AD_MANAGER_HOLDER)
        } catch (t: Throwable) {
            report.optional("topon-ad-manager", "$TO_AD_MANAGER_HOLDER not present (SDK absent)")
            return 0
        }

        val targets = clazz.declaredMethods.filter {
            (it.name == "init" || it.name == "initSdk") && it.returnType == Void.TYPE
        }
        if (targets.isEmpty()) {
            report.missing("topon-ad-manager", "no void init/initSdk on $TO_AD_MANAGER_HOLDER")
            return 0
        }

        var count = 0
        targets.forEach { method ->
            try {
                method.isAccessible = true
                module.hookTracked(method, "oshin-ad-1").intercept { null }
                count++
            } catch (t: Throwable) {
                report.error("topon-ad-manager:${method.name}", t)
            }
        }
        if (count > 0) {
            report.found(
                "topon-ad-manager",
                "$TO_AD_MANAGER_HOLDER init/initSdk ×$count (of ${targets.size})"
            )
        }
        return count
    }

    /** Installs carousel fetch/publish hooks and returns the installed hook point count. */
    fun installCarouselBlock(
        module: XposedModule,
        symbols: OShinAdSymbols,
        classLoader: ClassLoader,
        packageName: String
    ): Int {
        if (packageName != SpecPackages.OSHIN) return 0
        if (!carouselInstalled.compareAndSet(false, true)) return lastCarouselHooked

        val report = HookPointReport(TAG)
        var hooked = 0
        var total = 0

        total++
        val fetch = symbols.carouselFetch
        if (fetch == null) {
            report.missing("carousel-fetch", "resolver produced no fetch coroutine")
        } else {
            val method = fetch.restore(classLoader, requireStatic = false)
            if (method == null) {
                report.error(
                    "carousel-fetch",
                    "${fetch.className}#${fetch.methodName} no longer matches the host"
                )
            } else {
                try {
                    module.hookTracked(method, "oshin-ad-2").intercept { emptyList<Any>() }
                    report.found("carousel-fetch", "${fetch.className}#${fetch.methodName}")
                    hooked++
                } catch (t: Throwable) {
                    report.error("carousel-fetch", t)
                }
            }
        }

        if (symbols.carouselHolderMethods.isEmpty()) {
            report.missing("carousel-publish", "resolver produced no holder method")
        }
        for (descriptor in symbols.carouselHolderMethods) {
            total++
            val method = descriptor.restore(classLoader, requireStatic = false)
            if (method == null) {
                report.error(
                    "carousel-publish",
                    "${descriptor.className}#${descriptor.methodName} no longer matches the host"
                )
                continue
            }
            try {
                module.hookTracked(method, "oshin-ad-3").intercept { null }
                report.found("carousel-publish", "${descriptor.className}#${descriptor.methodName}")
                hooked++
            } catch (t: Throwable) {
                report.error("carousel-publish", t)
            }
        }

        if (hooked == 0) {
            carouselInstalled.set(false)
            Log.e(TAG, "carousel hooks could not be installed for $packageName; banner stays")
        }
        lastCarouselHooked = hooked
        report.logStatus(SPEC, packageName, symbols.source, installed = hooked, total = total)
        return hooked
    }
}
