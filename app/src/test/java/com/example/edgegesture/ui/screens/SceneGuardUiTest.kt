package com.example.edgegesture.ui.screens

import com.example.edgegesture.data.model.SettingsState
import org.junit.Assert.assertEquals
import org.junit.Test

class SceneGuardUiTest {
    @Test
    fun countActiveSceneGuardsReflectsEachGuardToggleAndBlacklist() {
        val base = SettingsState.default()
        assertEquals(0, countActiveSceneGuards(base))
        assertEquals(1, countActiveSceneGuards(base.copy(pauseInLandscape = true)))
        assertEquals(1, countActiveSceneGuards(base.copy(pauseOnKeyboard = true)))
        assertEquals(1, countActiveSceneGuards(base.copy(blockedPackages = setOf("com.example.game"))))
        assertEquals(2, countActiveSceneGuards(base.copy(pauseInLandscape = true, pauseOnKeyboard = true)))
        assertEquals(
            3,
            countActiveSceneGuards(
                base.copy(
                    pauseInLandscape = true,
                    pauseOnKeyboard = true,
                    blockedPackages = setOf("com.example.game", "com.example.video"),
                ),
            ),
        )
    }

    @Test
    fun filterAndSortBlacklistAppsKeepsPinnedOrderingAndSupportsFilterAndQuery() {
        val apps =
            listOf(
                LaunchableAppEntry("com.example.delta", "Delta"),
                LaunchableAppEntry("com.example.alpha", "Alpha"),
                LaunchableAppEntry("com.example.bravo", "Bravo"),
                LaunchableAppEntry("com.example.charlie", "Charlie Notes"),
            )

        // Pinned package stays at top even after being unchecked in currentBlocked
        val pinned = setOf("com.example.delta")
        val afterToggle = setOf("com.example.alpha")
        val ordered =
            filterAndSortBlacklistApps(
                apps = apps,
                query = "",
                selectedOnly = false,
                currentBlocked = afterToggle,
                pinnedPackages = pinned,
            )
        assertEquals(
            listOf("com.example.delta", "com.example.alpha", "com.example.bravo", "com.example.charlie"),
            ordered.map { it.packageName },
        )

        // selectedOnly strictly filters by currentBlocked
        val blockedOnly =
            filterAndSortBlacklistApps(
                apps = apps,
                query = "",
                selectedOnly = true,
                currentBlocked = afterToggle,
                pinnedPackages = pinned,
            )
        assertEquals(listOf("com.example.alpha"), blockedOnly.map { it.packageName })

        // Case-insensitive query matches both label and package name
        val byLabel =
            filterAndSortBlacklistApps(
                apps = apps,
                query = "notes",
                selectedOnly = false,
                currentBlocked = emptySet(),
                pinnedPackages = emptySet(),
            )
        assertEquals(listOf("com.example.charlie"), byLabel.map { it.packageName })

        val byPackage =
            filterAndSortBlacklistApps(
                apps = apps,
                query = "BRAVO",
                selectedOnly = false,
                currentBlocked = emptySet(),
                pinnedPackages = emptySet(),
            )
        assertEquals(listOf("com.example.bravo"), byPackage.map { it.packageName })
    }
}
