package io.github.ra1nify.luckyfuse.service

import android.content.SharedPreferences
import android.util.Log
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.github.libxposed.service.XposedServiceHelper.OnServiceListener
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
            Log.w(TAG, "Already initialized, skipping")
            return
        }
        synchronized(initLock) {
            if (initialized) return
            initialized = true
        }
        Log.i(TAG, "Registering XposedService listener...")
        XposedServiceHelper.registerListener(object : OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                Log.i(TAG, "Xposed service connected")
                currentService = service
                _serviceConnected.value = true
            }

            override fun onServiceDied(service: XposedService) {
                Log.w(TAG, "Xposed service died")
                if (currentService == service) {
                    currentService = null
                    remotePrefsCache.clear()
                    _serviceConnected.value = false
                }
            }
        })
    }

    /** Returns the module's current scope. Runs on IO: the service call is a Binder IPC. */
    suspend fun getScope(): List<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val service = currentService ?: return@withContext emptyList()
        try {
            service.scope
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get scope", e)
            emptyList()
        }
    }

    /** Returns currently running hooked targets. Runs on IO: the service call is a Binder IPC. */
    suspend fun getRunningTargets(): List<HookedTarget> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val service = currentService ?: return@withContext emptyList()
            try {
                service.runningTargets
            } catch (e: Exception) {
                Log.e(TAG, "Failed to get running targets", e)
                emptyList()
            }
        }

    /** Requests adding packages to the module scope. */
    fun requestAddToScope(
        packages: List<String>,
        onApproved: (List<String>) -> Unit = {},
        onFailed: (String) -> Unit = {}
    ) {
        val service = currentService
        if (service == null) {
            onFailed("Xposed service not connected")
            return
        }
        try {
            service.requestScope(packages, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: List<String>) {
                    onApproved(approved)
                }

                override fun onScopeRequestFailed(message: String) {
                    onFailed(message)
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request scope", e)
            onFailed(e.message ?: "Unknown error")
        }
    }

    /** Removes packages from the module scope. */
    fun removeFromScope(packages: List<String>) {
        val service = currentService
        if (service == null) {
            Log.w(TAG, "Service not connected, cannot remove scope")
            return
        }
        try {
            service.removeScope(packages)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove scope", e)
        }
    }

    /** Returns remote prefs for a group (cached per group), or null when disconnected. */
    fun getRemotePreferences(group: String): SharedPreferences? {
        remotePrefsCache[group]?.let { return it }
        val service = currentService ?: return null
        return try {
            service.getRemotePreferences(group).also { remotePrefsCache[group] = it }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get remote preferences", e)
            null
        }
    }

    /** Returns the framework name, or null when disconnected. */
    fun getFrameworkName(): String? {
        val service = currentService ?: return null
        return try {
            service.frameworkName
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get framework name", e)
            null
        }
    }

    /** Returns the framework version, or null when disconnected. */
    fun getFrameworkVersion(): String? {
        val service = currentService ?: return null
        return try {
            service.frameworkVersion
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get framework version", e)
            null
        }
    }

}
