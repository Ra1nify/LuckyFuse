package io.github.ra1nify.luckyfuse.service

import android.content.SharedPreferences
import android.os.Bundle
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.github.libxposed.service.XposedServiceHelper.OnServiceListener
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Connects to the Xposed framework service. */
object XposedServiceManager {

    private const val TAG = "XposedServiceManager"

    private val _serviceConnected = MutableStateFlow(false)

    @Volatile
    private var currentService: XposedService? = null

    /** Remote preferences cached per group until the service dies. */
    private val remotePrefsCache = java.util.concurrent.ConcurrentHashMap<String, SharedPreferences>()

    /** Whether the service is connected. */
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    @Volatile
    private var initialized = false

    private val initLock = Any()

    /** Registers the service listener once. */
    fun initialize() {
        if (initialized) {
            LuckyLog.w(TAG, "Already initialized, skipping")
            return
        }
        synchronized(initLock) {
            if (initialized) return
            initialized = true
        }
        LuckyLog.i(TAG, "Registering XposedService listener...")
        XposedServiceHelper.registerListener(object : OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                LuckyLog.i(TAG, "Xposed service connected")
                currentService = service
                _serviceConnected.value = true
            }

            override fun onServiceDied(service: XposedService) {
                LuckyLog.w(TAG, "Xposed service died")
                if (currentService == service) {
                    currentService = null
                    remotePrefsCache.clear()
                    _serviceConnected.value = false
                }
            }
        })
    }

    /** Returns the module's current scope. */
    suspend fun getScope(): List<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val service = currentService ?: return@withContext emptyList()
        try {
            service.scope
        } catch (e: Exception) {
            LuckyLog.e(TAG, "Failed to get scope", e)
            emptyList()
        }
    }

    /** Returns currently running hooked targets. */
    suspend fun getRunningTargets(): List<HookedTarget> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val service = currentService ?: return@withContext emptyList()
            try {
                service.runningTargets
            } catch (e: Exception) {
                LuckyLog.e(TAG, "Failed to get running targets", e)
                emptyList()
            }
        }

    /** Requests hot reload for [target]; callback runs on a Binder thread. */
    fun hotReloadTarget(
        target: HookedTarget,
        onResult: (HotReloadResult) -> Unit
    ): Boolean {
        val service = currentService ?: return false
        return try {
            service.hotReloadModule(target, Bundle.EMPTY) { _, result -> onResult(result) }
            true
        } catch (t: Throwable) {
            LuckyLog.e(TAG, "Failed to request hot reload", t)
            false
        }
    }

    /** Returns remote prefs for a group (cached per group), or null when disconnected. */
    fun getRemotePreferences(group: String): SharedPreferences? {
        remotePrefsCache[group]?.let { return it }
        val service = currentService ?: return null
        return try {
            service.getRemotePreferences(group).also { remotePrefsCache[group] = it }
        } catch (e: Exception) {
            LuckyLog.e(TAG, "Failed to get remote preferences", e)
            null
        }
    }

    /** Returns the framework name, or null when disconnected. */
    fun getFrameworkName(): String? {
        val service = currentService ?: return null
        return try {
            service.frameworkName
        } catch (e: Exception) {
            LuckyLog.e(TAG, "Failed to get framework name", e)
            null
        }
    }

    /** Returns the framework version, or null when disconnected. */
    fun getFrameworkVersion(): String? {
        val service = currentService ?: return null
        return try {
            service.frameworkVersion
        } catch (e: Exception) {
            LuckyLog.e(TAG, "Failed to get framework version", e)
            null
        }
    }

}
