package com.example.edgegesture.data.model

import androidx.compose.runtime.Immutable

/**
 * Data class representing hook/module runtime status.
 */
@Immutable
data class HookStatus(
    val text: String,
    val active: Boolean,
    val enhancedActive: Boolean,
    val accessibilityActive: Boolean = false,
    val lsposedLoaded: Boolean = false,
) {
    companion object {
        fun default(): HookStatus =
            HookStatus(
                text = "Loading...",
                active = false,
                enhancedActive = false,
                accessibilityActive = false,
                lsposedLoaded = false,
            )
    }
}
