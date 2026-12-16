package io.github.ra1nify.luckyfuse.xposed.hooks.loader

import io.github.libxposed.api.XposedModule

/**
 * Hook-side cross-process config reader. Keys use `<feature>_<pkg>`; read failures return defaults.
 */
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

    /**
     * @deprecated Syscall exit-block is deprecated: it only skips exit_group and does not
     * restore revanced features. Use gate bypass + guard-hide instead.
     */
    @Deprecated("Syscall exit-block is deprecated: it only skips exit_group and does not restore revanced features. Use gate bypass + guard-hide (.data neutralization) instead.")
    fun isBBShowSyscallHookEnabled(module: XposedModule, pkg: String): Boolean {
        return try {
            module.getRemotePreferences(PREFS_NAME)
                .getBoolean("bbshow_syscall_hook_$pkg", false)
        } catch (_: Exception) {
            false
        }
    }
}
