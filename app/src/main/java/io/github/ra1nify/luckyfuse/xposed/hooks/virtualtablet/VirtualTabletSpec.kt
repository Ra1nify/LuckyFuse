package io.github.ra1nify.luckyfuse.xposed.hooks.virtualtablet
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.app.Application
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecLoader
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import io.github.ra1nify.luckyfuse.xposed.symbol.HookPointReport
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

/**
 * VirtualTablet subscription bypass: injects a `pro` entitlement through RevenueCat's
 * `EntitlementInfos` constructor and makes `EntitlementInfo.isActive` return true.
 */
object VirtualTabletSpec : SpecLoader {

    private const val TAG = "VirtualTabletSpec"

    private const val SPEC = "virtualtablet"

    private val installed = AtomicBoolean(false)

    /** Logs an entitlement-construction failure once per process. */
    private val entitlementFailureLogged = AtomicBoolean(false)

    override val packageNames: Set<String> = SpecPackages.VIRTUAL_TABLET_VARIANTS

    /** Installs the bypass hooks before `Application.onCreate` and reports HookPoint state. */
    override fun onAppPreStart(module: XposedModule, app: Application) {
        val pkg = app.packageName
        val report = HookPointReport(TAG)
        if (!VirtualTabletConfig.isSubscriptionBypassEnabled(module, pkg)) {
            Log.i(TAG, "bypass disabled for $pkg; no hooks installed")
            report.logStatus(SPEC, pkg, "disabled")
            return
        }
        if (!installed.compareAndSet(false, true)) return

        val symbols = try {
            resolve(app.classLoader, report)
        } catch (t: Throwable) {
            installed.set(false)
            report.error("symbols", t)
            report.logStatus(SPEC, pkg, "runtime", installed = 0, total = 0)
            return
        }
        if (symbols == null) {
            installed.set(false)
            report.logStatus(SPEC, pkg, "runtime", installed = 0, total = 0)
            return
        }

        val (found, total) = install(module, symbols, report)
        report.logStatus(SPEC, pkg, "runtime", installed = found, total = total)
    }

    private class VtSymbols(
        /** `EntitlementInfos(Map, VerificationResult)` constructor. */
        val infosCtor: Constructor<*>,
        /** 16-arg `EntitlementInfo` constructor. */
        val infoCtor: Constructor<*>,
        val isActiveMethod: Method?,
        val verified: Any,
        val periodTypeNormal: Any,
        val storePlayStore: Any,
        val ownershipPurchased: Any
    )

    private fun resolve(classLoader: ClassLoader, report: HookPointReport): VtSymbols? {
        val infoClass = loadClass(classLoader, VirtualTabletConstants.CLASS_ENTITLEMENT_INFO, report)
            ?: return null
        val infosClass = loadClass(classLoader, VirtualTabletConstants.CLASS_ENTITLEMENT_INFOS, report)
            ?: return null
        val verificationClass =
            loadClass(classLoader, VirtualTabletConstants.CLASS_VERIFICATION_RESULT, report) ?: return null
        val periodTypeClass = loadClass(classLoader, VirtualTabletConstants.CLASS_PERIOD_TYPE, report)
            ?: return null
        val storeClass = loadClass(classLoader, VirtualTabletConstants.CLASS_STORE, report) ?: return null
        val ownershipClass = loadClass(classLoader, VirtualTabletConstants.CLASS_OWNERSHIP_TYPE, report)
            ?: return null

        val verified = enumConstant(verificationClass, "VERIFIED", report) ?: return null
        val periodTypeNormal = enumConstant(periodTypeClass, "NORMAL", report) ?: return null
        val storePlayStore = enumConstant(storeClass, "PLAY_STORE", report) ?: return null
        val ownershipPurchased = enumConstant(ownershipClass, "PURCHASED", report) ?: return null

        val infosCtor = infosClass.declaredConstructors.firstOrNull {
            it.parameterTypes.size == 2 &&
                it.parameterTypes[0] == Map::class.java &&
                it.parameterTypes[1] == verificationClass
        } ?: run {
            report.missing(
                "entitlement-infos-ctor",
                "no (Map, VerificationResult) constructor on ${infosClass.name}"
            )
            return null
        }

        val expectedInfoParams = listOf(
            String::class.java,
            Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            periodTypeClass,
            Date::class.java,
            Date::class.java,
            Date::class.java,
            storeClass,
            String::class.java,
            String::class.java,
            Boolean::class.javaPrimitiveType,
            Date::class.java,
            Date::class.java,
            ownershipClass,
            JSONObject::class.java,
            verificationClass
        )
        val infoCtor = infoClass.declaredConstructors.firstOrNull {
            it.parameterTypes.toList() == expectedInfoParams
        } ?: run {
            report.missing(
                "entitlement-info-ctor",
                "no constructor matching the 16-arg entitlement signature on ${infoClass.name}"
            )
            return null
        }

        infosCtor.isAccessible = true
        infoCtor.isAccessible = true

        val isActiveMethod = try {
            infoClass.getDeclaredMethod("isActive").apply { isAccessible = true }
        } catch (_: Throwable) {
            null
        }

        return VtSymbols(
            infosCtor = infosCtor,
            infoCtor = infoCtor,
            isActiveMethod = isActiveMethod,
            verified = verified,
            periodTypeNormal = periodTypeNormal,
            storePlayStore = storePlayStore,
            ownershipPurchased = ownershipPurchased
        )
    }

    private fun loadClass(
        classLoader: ClassLoader,
        name: String,
        report: HookPointReport
    ): Class<*>? = try {
        classLoader.loadClass(name)
    } catch (t: Throwable) {
        report.error("class:$name", t)
        null
    }

    private fun enumConstant(enumClass: Class<*>, name: String, report: HookPointReport): Any? = try {
        enumClass.getDeclaredField(name).get(null)
    } catch (t: Throwable) {
        report.error("enum:${enumClass.name}.$name", t)
        null
    }

    private fun install(
        module: XposedModule,
        symbols: VtSymbols,
        report: HookPointReport
    ): Pair<Int, Int> {
        val ids = VirtualTabletConstants.DEFAULT_ENTITLEMENTS
        var found = 0
        var total = 0

        total++
        try {
            module.hookTracked(symbols.infosCtor, "virtualtablet-0").intercept { chain ->
                val all = chain.getArg(0) as? Map<*, *>
                val verification = chain.getArg(1)
                // Proceed unchanged when the target entitlement is present and verified.
                if (all == null || (verification === symbols.verified && ids.all { all.containsKey(it) })) {
                    chain.proceed()
                } else {
                    try {
                        val merged = LinkedHashMap<Any?, Any?>(all)
                        for (id in ids) {
                            if (!merged.containsKey(id)) merged[id] = createEntitlement(symbols, id)
                        }
                        chain.proceed(arrayOf<Any>(merged, symbols.verified))
                    } catch (t: Throwable) {
                        if (entitlementFailureLogged.compareAndSet(false, true)) {
                            Log.w(
                                TAG,
                                "entitlement injection failed (${t.javaClass.simpleName}: ${t.message}); " +
                                    "proceeding with the host result"
                            )
                        }
                        chain.proceed()
                    }
                }
            }
            found++
            report.found(
                "entitlement-infos-ctor",
                "${symbols.infosCtor.declaringClass.name}#<init>(Map, VerificationResult)"
            )
        } catch (t: Throwable) {
            report.error("entitlement-infos-ctor", t)
        }

        val isActive = symbols.isActiveMethod
        if (isActive == null) {
            report.optional("entitlement-info-isActive", "method not found")
        } else {
            total++
            try {
                module.hookTracked(isActive, "virtualtablet-1").intercept { true }
                found++
                report.found("entitlement-info-isActive")
            } catch (t: Throwable) {
                report.error("entitlement-info-isActive", t)
            }
        }

        if (found == 0) {
            installed.set(false)
            Log.e(TAG, "no hook point installed; fail closed")
        }
        return found to total
    }

    /** Builds a permanent entitlement record. */
    private fun createEntitlement(symbols: VtSymbols, identifier: String): Any {
        val now = Date()
        return symbols.infoCtor.newInstance(
            identifier,                 // identifier
            true,                       // isActive
            false,                      // willRenew
            symbols.periodTypeNormal,   // periodType
            now,                        // latestPurchaseDate
            now,                        // originalPurchaseDate
            null,                       // expirationDate (permanent)
            symbols.storePlayStore,     // store
            identifier,                 // productIdentifier
            null,                       // productPlanIdentifier
            false,                      // isSandbox
            null,                       // unsubscribeDetectedAt
            null,                       // billingDetectedAt
            symbols.ownershipPurchased, // ownershipType
            JSONObject(),               // jsonObject
            symbols.verified            // verification (VERIFIED required by host STRICT mode)
        )
    }
}
