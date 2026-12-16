package io.github.ra1nify.luckyfuse.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

sealed interface Destination : NavKey {
    @Serializable
    data object Info : Destination

    @Serializable
    data object Detail : Destination

    @Serializable
    data class AppDetail(val packageName: String) : Destination

    @Serializable
    data object AppPicker : Destination

    @Serializable
    data object Settings : Destination
}
