package io.github.ra1nify.luckyfuse.xposed.hooks.oshin

import android.app.Application
import android.content.pm.ApplicationInfo
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import io.github.ra1nify.luckyfuse.xposed.symbol.HostEnv

/**
 * OShin lifecycle wiring: installs ad, privacy and feature-removal hooks from config switches.
 */
object OShinSpec : SpecLoader {

    private const val TAG = "OShinSpec"

    private const val SPEC = "oshin"

    override val packageNames: Set<String> = SpecPackages.OSHIN_VARIANTS

    /** Installs ad, privacy and feature-removal hooks before `Application.onCreate`. */
    override fun onPackageReady(
        module: XposedModule,
        packageName: String,
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?
    ) {
        if (packageName != SpecPackages.OSHIN) return

        val report = HookPointReport(TAG)

        val config = OShinConfig.values(module, packageName)
        val env = HostEnv.of(appInfo)

        // Each feature group installs in isolation: one failure must not block the others.
        fun isolated(name: String, block: () -> Unit) {
            runCatching(block).onFailure { t ->
                report.error(name, t)
                report.logStatus(SPEC, packageName, "runtime")
            }
        }

        if (config.removeAssistantEnabled) {
            isolated("assistant") {
                OShinFeatureRemoval.installAssistant(module, classLoader, packageName, env)
            }
        } else {
            Log.i(TAG, "assistant removal disabled for $packageName")
        }
        if (config.removeCommunityEnabled) {
            isolated("community") {
                OShinFeatureRemoval.installCommunity(module, classLoader, packageName)
            }
        } else {
            Log.i(TAG, "community removal disabled for $packageName")
        }

        val adBlock = config.adBlockEnabled
        val disguise = config.anyDisguiseEnabled
        if (!config.anyHookEnabled) {
            Log.i(TAG, "nothing enabled for $packageName; nothing installed")
            report.logStatus(SPEC, packageName, "disabled")
            return
        }

        if (adBlock) {
            isolated("ad-sdk") {
                OShinAdHook.installSdkBlock(module, classLoader, packageName)
            }
            isolated("umeng") {
                OShinPrivacyHook.installUmeng(module, classLoader, packageName)
            }
            isolated("carousel") {
                val carousel = OShinAdResolver.resolve(env, classLoader)
                HookPointReport.logPoints(TAG, carousel.hookPoints)
                OShinAdHook.installCarouselBlock(module, carousel, classLoader, packageName)
            }
        } else {
            Log.i(TAG, "ad block disabled for $packageName; SDK + carousel hooks not installed")
        }

        if (disguise) {
            isolated("privacy") {
                val symbols = OShinPrivacyResolver.resolve(env, classLoader)
                HookPointReport.logPoints(TAG, symbols.hookPoints)
                OShinPrivacyHook.install(module, classLoader, packageName, symbols)
            }
        } else {
            Log.i(TAG, "no disguise item enabled for $packageName; privacy hooks not installed")
        }

        Log.i(TAG, "installed for $packageName: adBlock=$adBlock disguise=$disguise")
    }

    /** No-op. */
    override fun onAppPreStart(module: XposedModule, app: Application) = Unit

    /** Re-installs package-ready hooks and the setup skip after a hot reload. */
    override fun onHotReload(module: XposedModule, app: Application) {
        onPackageReady(module, app.packageName, app.classLoader, app.applicationInfo)
        onAppStart(module, app)
    }

    /**
     * Applies the first-run skip when `skipSetupEnabled` is set.
     */
    override fun onAppStart(module: XposedModule, app: Application) {
        if (!OShinConfig.values(module, app.packageName).skipSetupEnabled) return
        OShinSetupSkip.apply(module, app)
    }
}
