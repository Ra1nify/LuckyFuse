package io.github.ra1nify.luckyfuse.xposed.hooks.loader

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Executable
import java.util.concurrent.ConcurrentHashMap

/**
 * Registry of hooks installed by the current module generation, keyed by executable + hook id.
 *
 * Every install site uses [hookTracked], which assigns a deterministic id
 * (`<tag>:<method>@<class>`) and records it here. On hot reload the new generation
 * reinstalls its hooks first — a same-executable/same-id install atomically replaces the
 * old hook — and then unhooks only the old handles that were not replaced, so there is
 * no coverage gap and no duplicate stacking.
 *
 * Ids must stay stable across generations: the tag is fixed per install site and the
 * executable part comes from the hooked member itself, never from a counter.
 */
object HookRegistry {

    private val installed = ConcurrentHashMap.newKeySet<String>()

    fun record(executable: Executable, id: String) {
        installed += key(executable, id)
    }

    fun wasInstalled(executable: Executable, id: String?): Boolean =
        id != null && key(executable, id) in installed

    fun clear() = installed.clear()

    private fun key(executable: Executable, id: String): String =
        "${executable.declaringClass.name}#${executable.name}|$id"
}

/** Deterministic hook id for [executable] under [tag]. */
private fun trackedId(executable: Executable, tag: String): String =
    "$tag:${executable.name}@${executable.declaringClass.name}"

/**
 * Hooks [executable] with a deterministic id and records it in [HookRegistry],
 * so a hot reload can atomically replace this hook instead of unhook + reinstall.
 */
fun XposedModule.hookTracked(executable: Executable, tag: String): XposedInterface.HookBuilder {
    val id = trackedId(executable, tag)
    HookRegistry.record(executable, id)
    return hook(executable).setId(id)
}

/** [hookTracked] for class-initializer hooks; the id is derived from the class name. */
fun XposedModule.hookTrackedClassInitializer(
    clazz: Class<*>,
    tag: String
): XposedInterface.HookBuilder {
    val id = "$tag:<clinit>@${clazz.name}"
    runCatching { clazz.getDeclaredConstructor() }.getOrNull()?.let { ctor ->
        HookRegistry.record(ctor, id)
    }
    return hookClassInitializer(clazz).setId(id)
}
