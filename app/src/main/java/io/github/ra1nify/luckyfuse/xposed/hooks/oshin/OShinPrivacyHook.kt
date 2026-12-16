package io.github.ra1nify.luckyfuse.xposed.hooks.oshin
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.hookTracked

import android.content.ContentResolver
import android.media.MediaDrm
import android.provider.Settings
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.ra1nify.luckyfuse.xposed.hooks.loader.SpecPackages
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/**
 * OShin privacy hooks: MediaDrm, Settings, device code, sfglass writer and Umeng entry points.
 */
object OShinPrivacyHook {

    private const val TAG = "OShinPrivacyHook"

    /** Spoofed Widevine `deviceUniqueId`: 32 zero bytes. */
    private val SPOOFED_DRM_BYTES = ByteArray(32)

    /** Logs a blocked Coolapk call once per process instead of per call. */
    private val coolapkBlockedLogged = AtomicBoolean(false)

    /** Logs a sfglass device-code write once per process instead of per call. */
    private val sfglassWriteLogged = AtomicBoolean(false)

    private val frameworkHooksInstalled = AtomicBoolean(false)
    private val oshinHooksInstalled = AtomicBoolean(false)
    private val umengHooksInstalled = AtomicBoolean(false)

    fun install(
        module: XposedModule,
        classLoader: ClassLoader,
        packageName: String,
        symbols: OShinPrivacySymbols
    ) {
        if (frameworkHooksInstalled.compareAndSet(false, true)) {
            var count = 0
            count += hookMediaDrm(module, packageName)
            count += hookSettings(module, packageName)
            if (count == 0) frameworkHooksInstalled.set(false)
            Log.i(TAG, "[$packageName] Framework hooks established: $count points")
        }

        if (packageName == SpecPackages.OSHIN) {
            if (oshinHooksInstalled.compareAndSet(false, true)) {
                var count = 0
                count += hookDeviceCode(module, classLoader, packageName, symbols)
                count += hookCoolapkVerifier(module, classLoader, packageName)
                count += hookDefaultApplicationRootWrite(module, classLoader, packageName, symbols)
                if (count == 0) oshinHooksInstalled.set(false)
                Log.i(TAG, "[$packageName] OShin app privacy hooks established: $count points")
            }
        }
    }

    /** Installs Umeng device and lifecycle hooks; controlled by the ad-block switch. */
    fun installUmeng(module: XposedModule, classLoader: ClassLoader, packageName: String) {
        if (packageName != SpecPackages.OSHIN) return
        if (!umengHooksInstalled.compareAndSet(false, true)) return
        var count = 0
        count += hookUmengDeviceConfig(module, classLoader, packageName)
        count += hookUmengLifecycle(module, classLoader, packageName)
        count += hookMobclickAgent(module, classLoader, packageName)
        if (count == 0) umengHooksInstalled.set(false)
        Log.i(TAG, "[$packageName] Umeng attribution hooks established: $count points")
    }

    /** Installs device-code generator hooks; returns the installed hook point count. */
    private fun hookDeviceCode(
        module: XposedModule,
        classLoader: ClassLoader,
        packageName: String,
        symbols: OShinPrivacySymbols
    ): Int {
        if (symbols.deviceCodeMethods.isEmpty()) {
            val reason = symbols.scanErrors.firstOrNull() ?: "resolver produced nothing"
            Log.w(TAG, "HookPoint[device-code] state=MISSING reason=$reason")
            return 0
        }

        var count = 0
        for (descriptor in symbols.deviceCodeMethods) {
            val method = descriptor.restore(classLoader)
            if (method == null) {
                val reason = "${descriptor.className}#${descriptor.methodName} no longer matches"
                Log.w(TAG, "HookPoint[device-code] state=ERROR reason=$reason")
                continue
            }
            try {
                module.hookTracked(method, "oshin-privacy-0").intercept { chain ->
                    val config = OShinConfig.values(module, packageName)
                    config.effectiveDeviceCode ?: return@intercept chain.proceed()
                }
                count++
                Log.i(
                    TAG,
                    "HookPoint[device-code] state=FOUND hooked ${descriptor.className}#${descriptor.methodName}"
                )
            } catch (t: Throwable) {
                Log.w(TAG, "HookPoint[device-code] state=ERROR", t)
            }
        }
        return count
    }

    private fun hookMediaDrm(module: XposedModule, packageName: String): Int {
        var count = 0
        try {
            val byteMethod = MediaDrm::class.java.getDeclaredMethod("getPropertyByteArray", String::class.java)
            byteMethod.isAccessible = true
            module.hookTracked(byteMethod, "oshin-privacy-1").intercept { chain ->
                val prop = chain.getArg(0) as? String
                if (prop != "deviceUniqueId" ||
                    !OShinConfig.values(module, packageName).widevineSpoofEnabled
                ) {
                    return@intercept chain.proceed()
                }
                if (prop == "deviceUniqueId") {
                    SPOOFED_DRM_BYTES.copyOf()
                } else {
                    chain.proceed()
                }
            }
            count++
            Log.i(TAG, "HookPoint[mediadrm-byte-property] state=FOUND")
        } catch (t: Throwable) {
            Log.w(TAG, "HookPoint[mediadrm-byte-property] state=ERROR", t)
        }

        try {
            val stringMethod = MediaDrm::class.java.getDeclaredMethod("getPropertyString", String::class.java)
            stringMethod.isAccessible = true
            module.hookTracked(stringMethod, "oshin-privacy-2").intercept { chain ->
                val prop = chain.getArg(0) as? String
                if ((prop != "deviceUniqueId" && prop != "device_id") ||
                    !OShinConfig.values(module, packageName).widevineSpoofEnabled
                ) {
                    return@intercept chain.proceed()
                }
                if (prop == "deviceUniqueId" || prop == "device_id") {
                    ""
                } else {
                    chain.proceed()
                }
            }
            count++
            Log.i(TAG, "HookPoint[mediadrm-string-property] state=FOUND")
        } catch (t: Throwable) {
            Log.w(TAG, "HookPoint[mediadrm-string-property] state=ERROR", t)
        }

        return count
    }

    private fun hookSettings(module: XposedModule, packageName: String): Int {
        var count = 0
        try {
            val secureMethod = Settings.Secure::class.java.getDeclaredMethod(
                "getString",
                ContentResolver::class.java,
                String::class.java
            )
            secureMethod.isAccessible = true
            module.hookTracked(secureMethod, "oshin-privacy-3").intercept { chain ->
                val name = chain.getArg(1) as? String
                if (name != Settings.Secure.ANDROID_ID) {
                    return@intercept chain.proceed()
                }
                val config = OShinConfig.values(module, packageName)
                if (config.androidIdSpoofEnabled) {
                    config.androidId
                } else {
                    chain.proceed()
                }
            }
            count++
            Log.i(TAG, "HookPoint[settings-secure-android-id] state=FOUND")
        } catch (t: Throwable) {
            Log.w(TAG, "HookPoint[settings-secure-android-id] state=ERROR", t)
        }

        try {
            val globalMethod = Settings.Global::class.java.getDeclaredMethod(
                "getString",
                ContentResolver::class.java,
                String::class.java
            )
            globalMethod.isAccessible = true
            module.hookTracked(globalMethod, "oshin-privacy-4").intercept { chain ->
                val name = chain.getArg(1) as? String
                if (name != "revise_device_name") {
                    return@intercept chain.proceed()
                }
                val config = OShinConfig.values(module, packageName)
                if (config.deviceNameSpoofEnabled) {
                    config.deviceName
                } else {
                    chain.proceed()
                }
            }
            count++
            Log.i(TAG, "HookPoint[settings-global-device-name] state=FOUND")
        } catch (t: Throwable) {
            Log.w(TAG, "HookPoint[settings-global-device-name] state=ERROR", t)
        }

        return count
    }

    /** Hooks third-party Umeng device-info methods. */
    private fun hookUmengDeviceConfig(module: XposedModule, classLoader: ClassLoader, packageName: String): Int {
        val deviceConfigClass = runCatching {
            classLoader.loadClass("com.umeng.commonsdk.statistics.common.DeviceConfig")
        }.getOrNull() ?: run {
            Log.w(TAG, "HookPoint[umeng-deviceconfig] state=OPTIONAL reason=DeviceConfig class absent")
            return 0
        }

        var count = 0
        val dummyEmptyMethods = setOf(
            "getDeviceId", "getDeviceIdForGeneral", "getDeviceIdForBox", "getDeviceIdUmengMD5",
            "getImei", "getImeiNew", "getSecondSimIMEi", "getImsi", "getMeid", "getSimICCID",
            "getOaid", "getHonorOaid", "getIdfa"
        )

        for (method in deviceConfigClass.declaredMethods) {
            if (!Modifier.isStatic(method.modifiers)) continue
            val name = method.name
            try {
                if (name == "getAndroidId" && method.returnType == String::class.java) {
                    method.isAccessible = true
                    module.hookTracked(method, "oshin-privacy-5").intercept { chain ->
                        val config = OShinConfig.values(module, packageName)
                        if (config.adBlockEnabled) {
                            config.androidId
                        } else {
                            chain.proceed()
                        }
                    }
                    count++
                    Log.i(TAG, "HookPoint[umeng-deviceconfig-androidid] state=FOUND")
                } else if (name == "getMac" && method.returnType == String::class.java) {
                    method.isAccessible = true
                    module.hookTracked(method, "oshin-privacy-6").intercept { chain ->
                        val config = OShinConfig.values(module, packageName)
                        if (config.adBlockEnabled) {
                            config.mac
                        } else {
                            chain.proceed()
                        }
                    }
                    count++
                    Log.i(TAG, "HookPoint[umeng-deviceconfig-mac] state=FOUND")
                } else if (name == "getSerial" && method.returnType == String::class.java) {
                    method.isAccessible = true
                    module.hookTracked(method, "oshin-privacy-7").intercept { chain ->
                        val config = OShinConfig.values(module, packageName)
                        if (config.adBlockEnabled) {
                            config.serial
                        } else {
                            chain.proceed()
                        }
                    }
                    count++
                    Log.i(TAG, "HookPoint[umeng-deviceconfig-serial] state=FOUND")
                } else if (name in dummyEmptyMethods && method.returnType == String::class.java) {
                    method.isAccessible = true
                    module.hookTracked(method, "oshin-privacy-8").intercept { chain ->
                        if (OShinConfig.values(module, packageName).adBlockEnabled) "" else chain.proceed()
                    }
                    count++
                    Log.i(TAG, "HookPoint[umeng-deviceconfig-$name] state=FOUND")
                }
            } catch (t: Throwable) {
                Log.w(TAG, "HookPoint[umeng-deviceconfig-$name] state=ERROR", t)
            }
        }
        return count
    }

    /** Hooks third-party Umeng lifecycle methods. */
    private fun hookUmengLifecycle(module: XposedModule, classLoader: ClassLoader, packageName: String): Int {
        var count = 0
        val umConfigureClass = runCatching {
            classLoader.loadClass("com.umeng.commonsdk.UMConfigure")
        }.getOrNull()

        if (umConfigureClass != null) {
            for (method in umConfigureClass.declaredMethods) {
                if (!Modifier.isStatic(method.modifiers)) continue
                val name = method.name
                if (name == "preInit" || name == "init") {
                    try {
                        method.isAccessible = true
                        module.hookTracked(method, "oshin-privacy-9").intercept { chain ->
                            if (OShinConfig.values(module, packageName).adBlockEnabled) null else chain.proceed()
                        }
                        count++
                        Log.i(TAG, "HookPoint[umeng-configure-$name] state=FOUND")
                    } catch (t: Throwable) {
                        Log.w(TAG, "HookPoint[umeng-configure-$name] state=ERROR", t)
                    }
                } else if (name == "getUMIDString" || name == "getUmengZID") {
                    try {
                        method.isAccessible = true
                        module.hookTracked(method, "oshin-privacy-10").intercept { chain ->
                            if (OShinConfig.values(module, packageName).adBlockEnabled) "" else chain.proceed()
                        }
                        count++
                        Log.i(TAG, "HookPoint[umeng-configure-$name] state=FOUND")
                    } catch (t: Throwable) {
                        Log.w(TAG, "HookPoint[umeng-configure-$name] state=ERROR", t)
                    }
                }
            }
        }

        val zidManagerClass = runCatching {
            classLoader.loadClass("com.umeng.umzid.ZIDManager")
        }.getOrNull()

        if (zidManagerClass != null) {
            for (method in zidManagerClass.declaredMethods) {
                val name = method.name
                if (name == "getZID" && method.returnType == String::class.java) {
                    try {
                        method.isAccessible = true
                        module.hookTracked(method, "oshin-privacy-11").intercept { chain ->
                            if (OShinConfig.values(module, packageName).adBlockEnabled) "" else chain.proceed()
                        }
                        count++
                        Log.i(TAG, "HookPoint[umeng-zid-getZID] state=FOUND")
                    } catch (t: Throwable) {
                        Log.w(TAG, "HookPoint[umeng-zid-getZID] state=ERROR", t)
                    }
                } else if (name == "init" && method.returnType == Void.TYPE) {
                    try {
                        method.isAccessible = true
                        module.hookTracked(method, "oshin-privacy-12").intercept { chain ->
                            if (OShinConfig.values(module, packageName).adBlockEnabled) null else chain.proceed()
                        }
                        count++
                        Log.i(TAG, "HookPoint[umeng-zid-init] state=FOUND")
                    } catch (t: Throwable) {
                        Log.w(TAG, "HookPoint[umeng-zid-init] state=ERROR", t)
                    }
                }
            }
        }
        return count
    }

    /** Hooks third-party Mobclick event methods. */
    private fun hookMobclickAgent(module: XposedModule, classLoader: ClassLoader, packageName: String): Int {
        val mobclickClass = runCatching {
            classLoader.loadClass("com.umeng.analytics.MobclickAgent")
        }.getOrNull() ?: run {
            Log.w(TAG, "HookPoint[mobclick] state=OPTIONAL reason=MobclickAgent class absent")
            return 0
        }

        var count = 0
        for (method in mobclickClass.declaredMethods) {
            if (!Modifier.isStatic(method.modifiers)) continue
            val name = method.name
            if (name.startsWith("onEvent") || name.startsWith("onPage") ||
                name == "reportError" || name.startsWith("onProfile") || name.startsWith("userProfile")
            ) {
                if (method.returnType == Void.TYPE) {
                    try {
                        method.isAccessible = true
                        module.hookTracked(method, "oshin-privacy-13").intercept { chain ->
                            if (OShinConfig.values(module, packageName).adBlockEnabled) null else chain.proceed()
                        }
                        count++
                        Log.i(TAG, "HookPoint[mobclick-$name] state=FOUND")
                    } catch (t: Throwable) {
                        Log.w(TAG, "HookPoint[mobclick-$name] state=ERROR", t)
                    }
                }
            }
        }
        return count
    }

    /** Hooks the unobfuscated Coolapk verifier. */
    private fun hookCoolapkVerifier(module: XposedModule, classLoader: ClassLoader, packageName: String): Int {
        val verifierClass = runCatching {
            classLoader.loadClass("com.suqi8.oshin.utils.network.CoolapkFollowVerifier")
        }.getOrNull() ?: run {
            Log.w(TAG, "HookPoint[coolapk] state=OPTIONAL reason=CoolapkFollowVerifier class absent")
            return 0
        }

        var count = 0
        val readCredsMethod = verifierClass.declaredMethods.firstOrNull { it.name == "readCredentials" }
        if (readCredsMethod != null) {
            try {
                readCredsMethod.isAccessible = true
                module.hookTracked(readCredsMethod, "oshin-privacy-14").intercept { chain ->
                    if (OShinConfig.values(module, packageName).coolapkBlocked) {
                        if (coolapkBlockedLogged.compareAndSet(false, true)) {
                            Log.d(TAG, "Blocked CoolapkFollowVerifier.readCredentials() root file access")
                        }
                        null
                    } else {
                        chain.proceed()
                    }
                }
                count++
                Log.i(TAG, "HookPoint[coolapk-read-credentials] state=FOUND")
            } catch (t: Throwable) {
                Log.w(TAG, "HookPoint[coolapk-read-credentials] state=ERROR", t)
            }
        }

        val resultClass = runCatching {
            classLoader.loadClass("com.suqi8.oshin.utils.network.CoolapkFollowVerifier\$Result")
        }.getOrNull()

        val reasonClass = runCatching {
            classLoader.loadClass("com.suqi8.oshin.utils.network.CoolapkFollowVerifier\$Reason")
        }.getOrNull()

        // Fail closed when the FOLLOWING constant is gone; never guess another enum entry.
        val followingReason = reasonClass?.enumConstants?.firstOrNull { (it as Enum<*>).name == "FOLLOWING" }

        val resultConstructor = resultClass?.declaredConstructors?.firstOrNull {
            it.parameterTypes.size == 3 &&
                it.parameterTypes[0] == java.lang.Boolean.TYPE &&
                it.parameterTypes[1] == reasonClass &&
                it.parameterTypes[2] == String::class.java
        }?.apply { isAccessible = true }

        // Build a fresh result per call so a host-side mutation cannot pollute later calls.
        val mockFactory: (() -> Any?)? = if (resultConstructor != null && followingReason != null) {
            { runCatching { resultConstructor.newInstance(true, followingReason, "") }.getOrNull() }
        } else null

        if (mockFactory != null) {
            for (method in verifierClass.declaredMethods) {
                val name = method.name
                if (name == "verify" || name == "follow") {
                    try {
                        method.isAccessible = true
                        module.hookTracked(method, "oshin-privacy-15").intercept { chain ->
                            if (OShinConfig.values(module, packageName).coolapkBlocked) {
                                if (coolapkBlockedLogged.compareAndSet(false, true)) {
                                    Log.d(TAG, "Intercepted CoolapkFollowVerifier.$name() -> returning following=true")
                                }
                                mockFactory?.invoke() ?: chain.proceed()
                            } else {
                                chain.proceed()
                            }
                        }
                        count++
                        Log.i(TAG, "HookPoint[coolapk-$name] state=FOUND")
                    } catch (t: Throwable) {
                        Log.w(TAG, "HookPoint[coolapk-$name] state=ERROR", t)
                    }
                }
            }
        }

        return count
    }

    /** Replaces the sfglass device-binding write argument with the configured device code. */
    private fun hookDefaultApplicationRootWrite(
        module: XposedModule,
        classLoader: ClassLoader,
        packageName: String,
        symbols: OShinPrivacySymbols
    ): Int {
        val descriptor = symbols.sfglassWriteMethods.firstOrNull()
        if (descriptor == null) {
            Log.w(
                TAG,
                "HookPoint[default-app-sfglass-device-write] state=MISSING reason=" +
                    (symbols.scanErrors.firstOrNull() ?: "resolver produced nothing")
            )
            return 0
        }
        val targetMethod = descriptor.restore(classLoader)
        if (targetMethod == null) {
            Log.w(
                TAG,
                "HookPoint[default-app-sfglass-device-write] state=ERROR reason=" +
                    "${descriptor.className}#${descriptor.methodName} no longer matches"
            )
            return 0
        }

        return try {
            targetMethod.isAccessible = true
            module.hookTracked(targetMethod, "oshin-privacy-16").intercept { chain ->
                val config = OShinConfig.values(module, packageName)
                val code = config.effectiveDeviceCode
                if (code == null) {
                    chain.proceed()
                } else {
                    if (sfglassWriteLogged.compareAndSet(false, true)) {
                        Log.i(TAG, "Writing device code to root binding file (mode=${config.deviceCodeMode})")
                    }
                    chain.proceed(arrayOf<Any>(code))
                }
            }
            Log.i(TAG, "HookPoint[default-app-sfglass-device-write] state=FOUND method=${targetMethod.name}")
            1
        } catch (t: Throwable) {
            Log.w(TAG, "HookPoint[default-app-sfglass-device-write] state=ERROR", t)
            0
        }
    }
}
