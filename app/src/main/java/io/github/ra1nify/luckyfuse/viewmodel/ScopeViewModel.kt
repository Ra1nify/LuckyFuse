package io.github.ra1nify.luckyfuse.viewmodel

import android.app.Application
import android.content.pm.ApplicationInfo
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
import io.github.ra1nify.luckyfuse.opcamerapro.OPCameraProPrefs
import io.github.libxposed.service.HookedTarget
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

/** Info about an installed app for search results. */
data class AllAppInfo(
    val packageName: String,
    val appName: String,
    val icon: Bitmap?,
    val isSystemApp: Boolean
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

    private companion object {
        const val TAG = "ScopeViewModel"
    }

    private val pm: PackageManager = application.packageManager

    private val ownPackageName: String = application.packageName

    /** Page-level key-lock unlock state; UI-only, stored in DataStore. */
    private val prefsRepository = UserPreferencesRepository(application)

    private val _unlockedPackages = MutableStateFlow<Set<String>>(emptySet())
    val unlockedPackages: StateFlow<Set<String>> = _unlockedPackages.asStateFlow()

    private val _scopeApps = MutableStateFlow<List<ScopeAppInfo>>(emptyList())
    val scopeApps: StateFlow<List<ScopeAppInfo>> = _scopeApps.asStateFlow()

    private val _allApps = MutableStateFlow<List<AllAppInfo>>(emptyList())
    val allApps: StateFlow<List<AllAppInfo>> = _allApps.asStateFlow()

    private val _targets = MutableStateFlow<List<HookedTarget>>(emptyList())
    val targets: StateFlow<List<HookedTarget>> = _targets.asStateFlow()

    private val _rootState = MutableStateFlow(RootState.UNKNOWN)
    val rootState: StateFlow<RootState> = _rootState.asStateFlow()

    val serviceConnected: StateFlow<Boolean> = XposedServiceManager.serviceConnected

    // Module metadata is loaded off the main thread in init; the UI collects these flows
    // instead of triggering PackageManager work during composition.
    private val _moduleName = MutableStateFlow("LuckyFuse")
    val moduleName: StateFlow<String> = _moduleName.asStateFlow()

    private val _moduleIcon = MutableStateFlow<Bitmap?>(null)
    val moduleIcon: StateFlow<Bitmap?> = _moduleIcon.asStateFlow()

    private val _moduleVersion = MutableStateFlow("1.0")
    val moduleVersion: StateFlow<String> = _moduleVersion.asStateFlow()

    private val _frameworkName = MutableStateFlow<String?>(null)
    val frameworkName: StateFlow<String?> = _frameworkName.asStateFlow()

    private val _frameworkVersion = MutableStateFlow<String?>(null)
    val frameworkVersion: StateFlow<String?> = _frameworkVersion.asStateFlow()

    @Volatile
    private var allAppsLoadRequested = false

    init {
        // DataStore is the source of truth; the flow updates the card state.
        viewModelScope.launch {
            prefsRepository.unlockedPackages.collect { _unlockedPackages.value = it }
        }

        // Module metadata off the main thread.
        viewModelScope.launch(Dispatchers.IO) { loadModuleMetadata() }

        // Auto-refresh scope when service connects. All-apps enumeration and the root
        // probe are deferred until the screens that need them are shown.
        viewModelScope.launch {
            XposedServiceManager.serviceConnected.collect { connected ->
                if (connected) {
                    refreshFrameworkInfo()
                    refreshScope()
                } else {
                    _scopeApps.value = emptyList()
                    _targets.value = emptyList()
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
            _moduleIcon.value = drawableToBitmap(ai.loadIcon(pm))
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

    /** Loads the full installed-app list (with icons) the first time the picker is shown. */
    fun ensureAllAppsLoaded() {
        if (allAppsLoadRequested) return
        allAppsLoadRequested = true
        viewModelScope.launch { loadAllApps() }
    }

    /** Refreshes the scope app list from the framework. */
    fun refreshScope() {
        viewModelScope.launch {
            val scopePkgs = XposedServiceManager.getScope()
            val runningTargets = XposedServiceManager.getRunningTargets()
            _targets.value = runningTargets

            // Map process names to base package names.
            val stateMap = mutableMapOf<String, HookedTarget.State>()
            for (target in runningTargets) {
                val pkg = target.processName
                // Process names may include a colon suffix.
                val basePkg = pkg.substringBefore(":")
                stateMap[basePkg] = target.state
                if (basePkg == "system") {
                    stateMap["android"] = target.state
                } else if (basePkg == "android") {
                    stateMap["system"] = target.state
                }
            }

            val resolved = withContext(Dispatchers.IO) {
                scopePkgs.mapNotNull { pkgName ->
                    resolveScopeApp(pkgName, stateMap[pkgName])
                }
            }
            _scopeApps.value = resolved
        }
    }

    /** Requests adding packages to the module scope. */
    fun requestAddToScope(packages: List<String>, onResult: (Boolean) -> Unit = {}) {
        XposedServiceManager.requestAddToScope(
            packages = packages,
            onApproved = {
                refreshScope()
                onResult(true)
            },
            onFailed = {
                onResult(false)
            }
        )
    }

    /** Removes a package from the module scope. */
    fun removeFromScope(packageName: String) {
        XposedServiceManager.removeFromScope(listOf(packageName))
        // Clear the unlock state when the package leaves scope.
        viewModelScope.launch { prefsRepository.setPackageUnlocked(packageName, false) }
        refreshScope()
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

    /** Reads the OPCameraPro adapter state for a host package. */
    fun isOPCameraProEnabled(packageName: String): Boolean {
        val prefs = XposedServiceManager.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
            ?: return false
        return OPCameraProPrefs.isEnabled(prefs, packageName)
    }

    /** Enable/disable the OPCameraPro adapter for one scoped target package. */
    fun setOPCameraProEnabled(packageName: String, enabled: Boolean) {
        val prefs = XposedServiceManager.getRemotePreferences(OPCameraProPrefs.PREFS_NAME)
            ?: return
        prefs.edit()
            .putBoolean(OPCameraProPrefs.enabledKey(packageName), enabled)
            .apply()
    }

    private suspend fun loadAllApps() {
        val apps = withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
            } else {
                pm.getInstalledApplications(0)
            }

            installed.mapNotNull { ai ->
                try {
                    val name = pm.getApplicationLabel(ai).toString()
                    val icon = drawableToBitmap(ai.loadIcon(pm))
                    val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    AllAppInfo(
                        packageName = ai.packageName,
                        appName = name,
                        icon = icon,
                        isSystemApp = isSystem
                    )
                } catch (e: Exception) {
                    null
                }
            }.sortedBy { it.appName }
        }
        _allApps.value = apps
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
            // App is in scope but not installed — still show it
            ScopeAppInfo(
                packageName = packageName,
                appName = packageName,
                icon = null,
                state = state
            )
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        // Icons are displayed at most ~48dp; cap the raster so hundreds of cached
        // app icons do not each hold a full-size bitmap.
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
