package io.github.ra1nify.luckyfuse.xposed.hooks.loader

import android.util.Log
import io.github.ra1nify.luckyfuse.BuildConfig
import io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro.OPCameraProSpec
import io.github.ra1nify.luckyfuse.xposed.hooks.virtualtablet.VirtualTabletSpec
import io.github.ra1nify.luckyfuse.xposed.hooks.bbshow.BBShowSpec
import io.github.ra1nify.luckyfuse.xposed.hooks.oshin.OShinSpec

/**
 * Central registry mapping exact package names to specs enabled by BuildConfig.SCOPE_* flags.
 */
object SpecRegistry {

    private const val TAG = "SpecRegistry"

    /** Per-app specs included in current build. */
    val specs: List<SpecLoader> = buildList {
        if (BuildConfig.SCOPE_OPCAMERAPRO) add(OPCameraProSpec)
        if (BuildConfig.SCOPE_VIRTUAL_TABLET) add(VirtualTabletSpec)
        if (BuildConfig.SCOPE_BBSHOW) add(BBShowSpec)
        if (BuildConfig.SCOPE_OSHIN) add(OShinSpec)
    }

    private val specByPackage: Map<String, SpecLoader> by lazy {
        val map = HashMap<String, SpecLoader>()
        for (spec in specs) {
            for (pkg in spec.packageNames) {
                val previous = map.putIfAbsent(pkg, spec)
                if (previous != null) {
                    Log.w(TAG, "Duplicate spec for package $pkg: " +
                        "${previous::class.simpleName} and ${spec::class.simpleName} — " +
                        "the first one wins")
                }
            }
        }
        map
    }

    /** Resolve the spec for a package name, or null if the package is not covered. */
    fun findSpec(packageName: String): SpecLoader? = specByPackage[packageName]
}
