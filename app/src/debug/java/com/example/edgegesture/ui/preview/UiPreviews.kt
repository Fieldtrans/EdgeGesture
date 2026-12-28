package com.example.edgegesture.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.edgegesture.automation.AutomationContent
import com.example.edgegesture.automation.AutomationTask
import com.example.edgegesture.automation.AutomationUiState
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.screens.NewUserGuideDialog
import com.example.edgegesture.ui.screens.SettingsDestination
import com.example.edgegesture.ui.screens.SettingsScreen
import com.example.edgegesture.ui.theme.EdgeGestureTheme

private fun sampleActiveHookStatus(): HookStatus =
    HookStatus(
        text = "LSPosed Active",
        active = true,
        enhancedActive = true,
    )

@Preview(
    name = "Home Dashboard (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun HomeDashboardLightPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default().copy(enabled = true),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Home,
        )
    }
}

@Preview(
    name = "Home Dashboard (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun HomeDashboardDarkPreview() {
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default().copy(enabled = true),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Home,
        )
    }
}

@Preview(
    name = "Trigger Detail (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun TriggerDetailLightPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Trigger,
        )
    }
}

@Preview(
    name = "Trigger Detail (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun TriggerDetailDarkPreview() {
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Trigger,
        )
    }
}

@Preview(
    name = "Pointer Detail (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun PointerDetailLightPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Pointer,
        )
    }
}

@Preview(
    name = "Pointer Detail (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PointerDetailDarkPreview() {
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Pointer,
        )
    }
}

@Preview(
    name = "Action Detail (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun ActionDetailLightPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Actions,
        )
    }
}

@Preview(
    name = "Action Detail (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ActionDetailDarkPreview() {
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.Actions,
        )
    }
}

@Preview(
    name = "Pie Menu (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 1280,
)
@Composable
private fun PieMenuLightPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.PieMenu,
        )
    }
}

@Preview(
    name = "Pie Menu (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 1280,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PieMenuDarkPreview() {
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        SettingsScreen(
            settings = SettingsState.default(),
            onSettingsChange = {},
            onExport = {},
            onImport = {},
            hookStatus = sampleActiveHookStatus(),
            onShowGuide = {},
            initialDestination = SettingsDestination.PieMenu,
        )
    }
}

@Preview(
    name = "Guide Dialog",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun NewUserGuideDialogPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            NewUserGuideDialog(onDismiss = {})
        }
    }
}

private fun sampleAutomationState(): AutomationUiState {
    val checkIn =
        AutomationTask.checkInTemplate(
            name = "每日签到示例",
            packageName = "com.example.shop",
            activityName = "com.example.shop.MainActivity",
        ).copy(enabled = true, hour = 8, minute = 30)
    val videoFeed =
        AutomationTask.videoFeedTemplate(
            name = "刷视频示例",
            packageName = "com.example.video",
            activityName = "com.example.video.MainActivity",
        ).copy(enabled = false, hour = 21, minute = 0)
    return AutomationUiState(
        tasks = listOf(checkIn, videoFeed),
        lsposedConnected = true,
        accessibilityConnected = true,
        status = "引擎就绪 · 可运行 AutoX 规则或录制回放",
    )
}

@Preview(
    name = "Automation List (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun AutomationListLightPreview() {
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        AutomationContent(state = sampleAutomationState(), initialSelectedId = null)
    }
}

@Preview(
    name = "Automation List (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AutomationListDarkPreview() {
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        AutomationContent(state = sampleAutomationState(), initialSelectedId = null)
    }
}

@Preview(
    name = "Automation Detail (Light)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
)
@Composable
private fun AutomationDetailLightPreview() {
    val state = sampleAutomationState()
    EdgeGestureTheme(darkTheme = false, dynamicColor = false) {
        AutomationContent(state = state, initialSelectedId = state.tasks.first().id)
    }
}

@Preview(
    name = "Automation Detail (Dark)",
    showBackground = true,
    widthDp = 412,
    heightDp = 915,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun AutomationDetailDarkPreview() {
    val state = sampleAutomationState()
    EdgeGestureTheme(darkTheme = true, dynamicColor = false) {
        AutomationContent(state = state, initialSelectedId = state.tasks.first().id)
    }
}
