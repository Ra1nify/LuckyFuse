package io.github.ra1nify.luckyfuse.ui.specs

import io.github.ra1nify.luckyfuse.BuildConfig
import io.github.ra1nify.luckyfuse.logging.LuckyLog

/** UI-side spec registry gated by `BuildConfig.SCOPE_*`. */
object SpecRegistry {

    private const val TAG = "SpecRegistry"

    val specs: List<AppSpec> = buildList {
        if (BuildConfig.SCOPE_VIRTUAL_TABLET) add(VirtualTabletSpec)
        if (BuildConfig.SCOPE_OPCAMERAPRO) add(OPCameraProSpec)
        if (BuildConfig.SCOPE_BBSHOW) add(BBShowSpec)
        if (BuildConfig.SCOPE_OSHIN) add(OShinSpec)
    }

    private val byPackage: Map<String, AppSpec> by lazy {
        val map = HashMap<String, AppSpec>()
        for (spec in specs) {
            for (pkg in spec.packageNames) {
                val previous = map.putIfAbsent(pkg, spec)
                if (previous != null) {
                    LuckyLog.w(TAG, "Duplicate UI spec for package $pkg: " +
                        "${previous::class.simpleName} and ${spec::class.simpleName}")
                }
            }
        }
        map
    }

    fun find(packageName: String): AppSpec? = byPackage[packageName]
}
