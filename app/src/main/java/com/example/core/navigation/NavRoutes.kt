package com.example.core.navigation

import kotlinx.serialization.Serializable

sealed interface JarvisRoute {
    @Serializable
    data object Dashboard : JarvisRoute

    @Serializable
    data object Chat : JarvisRoute

    @Serializable
    data object Controls : JarvisRoute

    @Serializable
    data class MemoryReminders(val initialTab: Int = 0) : JarvisRoute

    @Serializable
    data object Camera : JarvisRoute

    @Serializable
    data object Settings : JarvisRoute

    @Serializable
    data object Diagnostics : JarvisRoute
}
