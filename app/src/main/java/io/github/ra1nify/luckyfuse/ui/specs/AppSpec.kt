package io.github.ra1nify.luckyfuse.ui.specs

import android.content.Context

/** UI-side per-app spec: package names and sections. */
interface AppSpec {
    val packageNames: Set<String>
    val sections: List<AppSection>

    /** Page-level key lock; null shows [sections] directly. */
    val keyGate: KeyGate? get() = null

    /** Returns whether the spec applies to the installed package. */
    fun isAvailable(context: Context, packageName: String): Boolean = true
}
