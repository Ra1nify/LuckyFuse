package io.github.ra1nify.luckyfuse.xposed.hooks.loader

import io.github.libxposed.api.XposedModule

/** Hook-side config reader; read failures return defaults. */
object HookConfig {

    private const val PREFS_NAME = "app_config"

    fun isBBShowGateBypassEnabled(module: XposedModule, pkg: String): Boolean {
        return try {
            module.getRemotePreferences(PREFS_NAME)
                .getBoolean("bbshow_bypass_gate_$pkg", false)
        } catch (_: Exception) {
            false
        }
    }

    /** Returns whether the deprecated syscall exit-block hook is enabled. */
    @Deprecated("Use gate bypass + guard-hide instead.")
    fun isBBShowSyscallHookEnabled(module: XposedModule, pkg: String): Boolean {
        return try {
            module.getRemotePreferences(PREFS_NAME)
                .getBoolean("bbshow_syscall_hook_$pkg", false)
        } catch (_: Exception) {
            false
        }
    }
}
