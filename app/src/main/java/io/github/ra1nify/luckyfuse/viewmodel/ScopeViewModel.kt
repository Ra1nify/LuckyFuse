package io.github.ra1nify.luckyfuse.viewmodel

import android.app.Application
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.ra1nify.luckyfuse.data.pref.OShinPrefs
import io.github.ra1nify.luckyfuse.data.pref.UserPreferencesRepository
import io.github.ra1nify.luckyfuse.root.RootManager
import io.github.ra1nify.luckyfuse.root.RootState
import io.github.ra1nify.luckyfuse.service.XposedServiceManager
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.opcamerapro.OPCameraProPrefs
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Info about an app in the module scope. */
data class ScopeAppInfo(
    val packageName: String,
    val appName: String,
    val icon: Bitmap?,
    val state: HookedTarget.State?
)

/** VirtualTablet subscription bypass config. */
data class VTConfig(
    val bypassEnabled: Boolean
) {
    companion object {
        fun defaultFor() = VTConfig(
            bypassEnabled = false
        )
    }
}

/** UI-side OShin config snapshot. */
typealias OShinConfig = OShinPrefs.Values

data class BBShowConfig(
    val gateBypassEnabled: Boolean,
    val syscallHookEnabled: Boolean
) {
    companion object {
        fun defaultFor() = BBShowConfig(
            gateBypassEnabled = false,
            syscallHookEnabled = false
        )
    }
}

class ScopeViewModel(application: Application) : AndroidViewModel(application) {

    private val pm: PackageManager = application.packageManager

    private val ownPackageName: String = application.packageName

    /** Page-level key-lock unlock state; UI-only, stored in DataStore. */
    private val prefsRepository = UserPreferencesRepository(application)

    private val _unlockedPackages = MutableStateFlow<Set<String>>(emptySet())
    val unlockedPackages: StateFlow<Set<String>> = _unlockedPackages.asStateFlow()

    private val _scopeApps = MutableStateFlow<List<ScopeAppInfo>>(emptyList())
    val scopeApps: StateFlow<List<ScopeAppInfo>> = _scopeApps.asStateFlow()

    private val _rootState = MutableStateFlow(RootState.UNKNOWN)
    val rootState: StateFlow<RootState> = _rootState.asStateFlow()

    val serviceConnected: StateFlow<Boolean> = XposedServiceManager.serviceConnected

    // Module metadata flows are loaded off the main thread.
    private val _moduleName = MutableStateFlow("LuckyFuse")
    val moduleName: StateFlow<String> = _moduleName.asStateFlow()

    private val _moduleVersion = MutableStateFlow("1.0")
    val moduleVersion: StateFlow<String> = _moduleVersion.asStateFlow()

    private val _frameworkName = MutableStateFlow<String?>(null)
    val frameworkName: StateFlow<String?> = _frameworkName.asStateFlow()

    private val _frameworkVersion = MutableStateFlow<String?>(null)
    val frameworkVersion: StateFlow<String?> = _frameworkVersion.asStateFlow()

    private val packageNameRegex = Regex("^[A-Za-z0-9._]+$")

    private companion object {
        const val TAG = "ScopeViewModel"
    }

    init {
        // DataStore is the source of truth; the flow updates the card state.
        viewModelScope.launch {
            prefsRepository.unlockedPackages.collect { _unlockedPackages.value = it }
        }

        // Module metadata off the main thread.
        viewModelScope.launch(Dispatchers.IO) { loadModuleMetadata() }

        // Refresh scope on service connect; root state loads on demand.
        viewModelScope.launch {
            XposedServiceManager.serviceConnected.collect { connected ->
                if (connected) {
                    refreshFrameworkInfo()
                    refreshScope()
                } else {
                    _scopeApps.value = emptyList()
                    _frameworkName.value = null
                    _frameworkVersion.value = null
                }
            }
        }
    }

    private fun loadModuleMetadata() {
        try {
            val ai = pm.getApplicationInfo(ownPackageName, 0)
            _moduleName.value = pm.getApplicationLabel(ai).toString()
        } catch (e: Exception) {
            // Keep the defaults.
        }
        try {
            val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(ownPackageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(ownPackageName, 0)
            }
            _moduleVersion.value = pkg.versionName ?: "1.0"
        } catch (e: Exception) {
            // Keep the default.
        }
    }

    /** Refreshes cached framework name/version from the connected service. */
    private fun refreshFrameworkInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            _frameworkName.value = XposedServiceManager.getFrameworkName()
            _frameworkVersion.value = XposedServiceManager.getFrameworkVersion()
        }
    }

    /** Refreshes the scope app list from the framework. */
    fun refreshScope() {
        viewModelScope.launch { refreshScopeNow() }
    }

    private suspend fun refreshScopeNow() {
        val scopePkgs = XposedServiceManager.getScope()
        val runningTargets = XposedServiceManager.getRunningTargets()

        // Map process names to base package names.
        val stateMap = mutableMapOf<String, HookedTarget.State>()
        fun recordState(key: String, state: HookedTarget.State) {
            val current = stateMap[key]
            stateMap[key] = when {
                current == null || current == HookedTarget.State.UP_TO_DATE -> state
                state == HookedTarget.State.UP_TO_DATE -> current
                current == HookedTarget.State.RELOADING ||
                    state == HookedTarget.State.RELOADING -> HookedTarget.State.RELOADING
                current == HookedTarget.State.STALE ||
                    state == HookedTarget.State.STALE -> HookedTarget.State.STALE
                else -> current
            }
        }
        for (target in runningTargets) {
            val pkg = target.processName
            // Process names may include a colon suffix.
            val basePkg = pkg.substringBefore(":")
            recordState(basePkg, target.state)
            if (basePkg == "system") {
                recordState("android", target.state)
            } else if (basePkg == "android") {
                recordState("system", target.state)
            }
        }

        val resolved = withContext(Dispatchers.IO) {
            scopePkgs.mapNotNull { pkgName ->
                resolveScopeApp(pkgName, stateMap[pkgName])
            }
        }
        _scopeApps.value = resolved
    }

    /** Requests hot reload for stale or failed targets of [packageName]. */
    fun requestHotReload(packageName: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val targets = XposedServiceManager.getRunningTargets().filter { target ->
                matchesPackage(target.processName, packageName) &&
                    (target.state == HookedTarget.State.STALE ||
                        target.state == HookedTarget.State.FAILED)
            }
            if (targets.isEmpty()) {
                onResult(false)
                return@launch
            }
            val pending = java.util.concurrent.atomic.AtomicInteger(targets.size)
            val failed = java.util.concurrent.atomic.AtomicBoolean(false)
            fun finishOne() {
                if (pending.decrementAndGet() != 0) return
                viewModelScope.launch {
                    refreshScopeNow()
                    onResult(!failed.get())
                }
            }
            for (target in targets) {
                val sent = withContext(Dispatchers.IO) {
                    XposedServiceManager.hotReloadTarget(target) { result ->
                        if (result.status != HotReloadResult.Status.SUCCEEDED) {
                            failed.set(true)
                            LuckyLog.w(
                                TAG,
                                "hot reload ${target.processName}: ${result.status} ${result.message.orEmpty()}"
                            )
                        }
                        finishOne()
                    }
                }
                if (!sent) {
                    failed.set(true)
                    finishOne()
                }
            }
            refreshScope()
        }
    }

    /** Force-stops [packageName] via root `am force-stop`. */
    fun forceStopApp(packageName: String, onResult: (Boolean) -> Unit = {}) {
        if (!packageNameRegex.matches(packageName)) {
            onResult(false)
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                RootManager.suExecRaw("am force-stop $packageName")
            }
            if (result.isSuccess) refreshScopeNow()
            onResult(result.isSuccess)
        }
    }

    private fun matchesPackage(processName: String, packageName: String): Boolean {
        val base = processName.substringBefore(":")
        return base == packageName ||
            (base == "system" && packageName == "android") ||
            (base == "android" && packageName == "system")
    }

    /** Called after the page passphrase matches. */
    fun unlockWithKey(packageName: String) {
        if (packageName in _unlockedPackages.value) return
        viewModelScope.launch { prefsRepository.setPackageUnlocked(packageName, true) }
    }

    /** Returns the VirtualTablet bypass config. */
    fun getVTConfig(packageName: String): VTConfig {
        val prefs = XposedServiceManager.getRemotePreferences("app_config") ?: return VTConfig.defaultFor()
        val enabled = prefs.getBoolean("vt_enabled_$packageName", false)
        return VTConfig(bypassEnabled = enabled)
    }

    /** Sets the VirtualTablet bypass config. */
    fun setVTConfig(packageName: String, config: VTConfig) {
        val prefs = XposedServiceManager.getRemotePreferences("app_config") ?: return
        prefs.edit()
            .putBoolean("vt_enabled_$packageName", config.bypassEnabled)
            .apply()
    }

    /** Returns the bbshow config. */
    fun getBBShowConfig(packageName: String): BBShowConfig {
        val prefs = XposedServiceManager.getRemotePreferences("app_config") ?: return BBShowConfig.defaultFor()
        val enabled = prefs.getBoolean("bbshow_bypass_gate_$packageName", false)
        val syscallHook = prefs.getBoolean("bbshow_syscall_hook_$packageName", false)
        return BBShowConfig(gateBypassEnabled = enabled, syscallHookEnabled = syscallHook)
    }

    /** Sets the bbshow config. */
    fun setBBShowConfig(packageName: String, config: BBShowConfig) {
        val prefs = XposedServiceManager.getRemotePreferences("app_config") ?: return
        prefs.edit()
            .putBoolean("bbshow_bypass_gate_$packageName", config.gateBypassEnabled)
            .putBoolean("bbshow_syscall_hook_$packageName", config.syscallHookEnabled)
            .apply()
    }

    /** Returns the OShin config. */
    fun getOShinConfig(packageName: String): OShinConfig {
        val prefs = XposedServiceManager.getRemotePreferences(OShinPrefs.PREFS_NAME) ?: return OShinConfig()
        return OShinPrefs.read(prefs, packageName)
    }

    /** Sets the OShin config. */
    fun setOShinConfig(packageName: String, config: OShinConfig) {
        val prefs = XposedServiceManager.getRemotePreferences(OShinPrefs.PREFS_NAME) ?: return
        OShinPrefs.write(prefs.edit(), packageName, config).apply()
    }

    /** Reads the OPCameraPro gate-unlock state. */
    fun isOPCameraProGateEnabled(packageName: String): Boolean {
        val prefs = XposedServiceManager.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
            ?: return false
        return OPCameraProPrefs.isGateEnabled(prefs, packageName)
    }

    /** Enables or disables the OPCameraPro gate unlock. */
    fun setOPCameraProGateEnabled(packageName: String, enabled: Boolean) {
        val prefs = XposedServiceManager.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
            ?: return
        prefs.edit()
            .putBoolean(OPCameraProPrefs.gateEnabledKey(packageName), enabled)
            .apply()
    }

    /** Reads the OPCameraPro activation-code bypass state. */
    fun isOPCameraProActivationBypassEnabled(packageName: String): Boolean {
        val prefs = XposedServiceManager.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
            ?: return false
        return OPCameraProPrefs.isActivationBypassEnabled(prefs, packageName)
    }

    /** Enables or disables the OPCameraPro activation-code bypass. */
    fun setOPCameraProActivationBypassEnabled(packageName: String, enabled: Boolean) {
        val prefs = XposedServiceManager.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
            ?: return
        prefs.edit()
            .putBoolean(OPCameraProPrefs.activationBypassKey(packageName), enabled)
            .apply()
    }

    private fun resolveScopeApp(
        packageName: String,
        state: HookedTarget.State?
    ): ScopeAppInfo? {
        val targetPkg = if (packageName == "system") "android" else packageName
        return try {
            val ai = pm.getApplicationInfo(targetPkg, 0)
            val name = pm.getApplicationLabel(ai).toString()
            val icon = drawableToBitmap(ai.loadIcon(pm))
            ScopeAppInfo(
                packageName = packageName,
                appName = name,
                icon = icon,
                state = state
            )
        } catch (e: PackageManager.NameNotFoundException) {
            // Show scoped apps that are not installed.
            ScopeAppInfo(
                packageName = packageName,
                appName = packageName,
                icon = null,
                state = state
            )
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        // Cap icon raster size.
        val targetPx = 144
        fun downscale(source: Bitmap): Bitmap {
            if (source.width <= targetPx && source.height <= targetPx) return source
            val scale = minOf(
                targetPx.toFloat() / source.width,
                targetPx.toFloat() / source.height
            )
            return Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true
            )
        }
        if (drawable is BitmapDrawable) {
            val source = drawable.bitmap ?: return null
            return downscale(source)
        }
        val bitmap = try {
            Bitmap.createBitmap(
                drawable.intrinsicWidth.takeIf { it > 0 } ?: targetPx,
                drawable.intrinsicHeight.takeIf { it > 0 } ?: targetPx,
                Bitmap.Config.ARGB_8888
            )
        } catch (e: Exception) {
            return null
        }
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return downscale(bitmap)
    }

    /** Re-probes root state asynchronously; [force] bypasses the process-lifetime cache. */
    fun refreshRootState(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val st = try {
                if (force) RootManager.reprobeRootState() else RootManager.rootStateOrProbe()
            } catch (t: Throwable) {
                RootState.NOT_GRANTED
            }
            _rootState.value = st
        }
    }
}
