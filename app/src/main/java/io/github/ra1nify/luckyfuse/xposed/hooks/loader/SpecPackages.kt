package io.github.ra1nify.luckyfuse.xposed.hooks.loader

/** Package names shared by hook specs and the LuckyFuse UI. */
object SpecPackages {


    const val VIRTUAL_TABLET = "com.sunnysidesoft.VirtualTablet.lite"
    val VIRTUAL_TABLET_VARIANTS: Set<String> = setOf(VIRTUAL_TABLET)

    const val BBSHOW = "tv.danmaku.bili"

    const val OSHIN = "com.suqi8.oshin"
    val OSHIN_VARIANTS: Set<String> = setOf(OSHIN)

    /** OPCameraPro host package name. */
    const val OPCAMERAPRO = "com.tlsu.opluscamerapro"
    val OPCAMERAPRO_VARIANTS: Set<String> = setOf(OPCAMERAPRO)

    const val ANDROID = "android"
    const val SYSTEM = "system"
    val ANDROID_VARIANTS: Set<String> = setOf(ANDROID, SYSTEM)
}
