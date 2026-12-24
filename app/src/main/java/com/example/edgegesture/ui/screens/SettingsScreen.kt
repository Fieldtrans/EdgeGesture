package com.example.edgegesture.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.haptics.rememberAppHaptics
import com.example.edgegesture.ui.utils.t

private const val SHARED_AXIS_DURATION_MS = 260
private val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val PAGE_BOTTOM_SPACING = 28.dp

enum class SettingsDestination {
    Home,
    Trigger,
    Pointer,
    Actions,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: SettingsState,
    onSettingsChange: (SettingsState) -> Unit,
    onExport: (Uri) -> Unit,
    onImport: (Uri) -> Unit,
    hookStatus: HookStatus,
    onShowGuide: () -> Unit,
    initialDestination: SettingsDestination = SettingsDestination.Home,
) {
    val haptics = rememberAppHaptics(settings.hapticFeedbackEnabled)
    var currentDestination by remember(initialDestination) { mutableStateOf(initialDestination) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var overflowExpanded by remember { mutableStateOf(false) }

    val exportLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            uri?.let(onExport)
        }
    val importLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri ->
            uri?.let(onImport)
        }

    BackHandler(enabled = currentDestination != SettingsDestination.Home) {
        haptics.click()
        currentDestination = SettingsDestination.Home
    }

    val headerTitle =
        when (currentDestination) {
            SettingsDestination.Home -> "EdgeGesture"
            SettingsDestination.Trigger -> t("触发区域", "Trigger Area")
            SettingsDestination.Pointer -> t("指针与手感", "Pointer & Feel")
            SettingsDestination.Actions -> t("手势动作", "Gesture Actions")
        }

    CompositionLocalProvider(LocalAppHaptics provides haptics) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    MediumTopAppBar(
                        title = {
                            Text(
                                text = headerTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        navigationIcon = {
                            if (currentDestination != SettingsDestination.Home) {
                                IconButton(
                                    onClick = {
                                        haptics.click()
                                        currentDestination = SettingsDestination.Home
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = t("返回", "Back"),
                                    )
                                }
                            }
                        },
                        scrollBehavior = scrollBehavior,
                        colors =
                            TopAppBarDefaults.mediumTopAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                        actions = {
                            if (currentDestination == SettingsDestination.Home) {
                                IconButton(
                                    onClick = {
                                        haptics.click()
                                        onShowGuide()
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                        contentDescription = t("打开新手指南", "Open guide"),
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = {
                                            haptics.click()
                                            overflowExpanded = true
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = t("更多操作", "More options"),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = overflowExpanded,
                                        onDismissRequest = { overflowExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(t("导入配置", "Import config")) },
                                            leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                                            onClick = {
                                                overflowExpanded = false
                                                haptics.click()
                                                importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(t("导出配置", "Export config")) },
                                            leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                                            onClick = {
                                                overflowExpanded = false
                                                haptics.click()
                                                exportLauncher.launch("EdgeGesture-config.json")
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(t("恢复推荐默认", "Restore defaults")) },
                                            leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                            onClick = {
                                                overflowExpanded = false
                                                haptics.confirm()
                                                onSettingsChange(settings.withRecommendedValues())
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                AnimatedContent(
                    targetState = currentDestination,
                    transitionSpec = {
                        val goingForward = targetState != SettingsDestination.Home
                        if (goingForward) {
                            (
                                slideInHorizontally(
                                    animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = M3EmphasizedEasing),
                                ) { width -> width / 5 } +
                                    fadeIn(animationSpec = tween(SHARED_AXIS_DURATION_MS))
                            ) togetherWith (
                                slideOutHorizontally(
                                    animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = M3EmphasizedEasing),
                                ) { width -> -width / 6 } +
                                    fadeOut(animationSpec = tween(160))
                            )
                        } else {
                            (
                                slideInHorizontally(
                                    animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = M3EmphasizedEasing),
                                ) { width -> -width / 5 } +
                                    fadeIn(animationSpec = tween(SHARED_AXIS_DURATION_MS))
                            ) togetherWith (
                                slideOutHorizontally(
                                    animationSpec = tween(SHARED_AXIS_DURATION_MS, easing = M3EmphasizedEasing),
                                ) { width -> width / 6 } +
                                    fadeOut(animationSpec = tween(160))
                            )
                        }
                    },
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    label = "settingsDestinationTransition",
                ) { destination ->
                    when (destination) {
                        SettingsDestination.Home -> {
                            LazyColumn(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                contentPadding = PaddingValues(top = 8.dp, bottom = PAGE_BOTTOM_SPACING),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                item {
                                    OverviewPage(
                                        settings = settings,
                                        onSettingsChange = onSettingsChange,
                                        hookStatus = hookStatus,
                                        onOpenTrigger = { currentDestination = SettingsDestination.Trigger },
                                        onOpenPointer = { currentDestination = SettingsDestination.Pointer },
                                        onOpenActions = { currentDestination = SettingsDestination.Actions },
                                    )
                                }
                            }
                        }
                        SettingsDestination.Trigger -> {
                            TriggerPage(
                                settings = settings,
                                onSettingsChange = onSettingsChange,
                                hookStatus = hookStatus,
                                bottomSpacing = PAGE_BOTTOM_SPACING,
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        SettingsDestination.Pointer -> {
                            PointerPage(
                                settings = settings,
                                onSettingsChange = onSettingsChange,
                                bottomSpacing = PAGE_BOTTOM_SPACING,
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        SettingsDestination.Actions -> {
                            LazyColumn(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                contentPadding = PaddingValues(top = 8.dp, bottom = PAGE_BOTTOM_SPACING),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                item {
                                    ActionPage(settings, onSettingsChange)
                                }
                            }
                        }
                    }
                }
            }

            if (currentDestination == SettingsDestination.Trigger) {
                LiveTriggerPreview(settings, hookStatus.enhancedActive)
            }
        }
    }
}
