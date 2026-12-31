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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.AppLanguage
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.ui.components.GlideActionMenu
import com.example.edgegesture.ui.components.GlideOption
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.haptics.rememberAppHaptics
import com.example.edgegesture.ui.utils.t

private const val SHARED_AXIS_DURATION_MS = 260
private val M3EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val PAGE_BOTTOM_SPACING = 36.dp

enum class SettingsDestination {
    Home,
    Trigger,
    Pointer,
    Actions,
    PieMenu,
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
    appLanguage: AppLanguage = AppLanguage.SYSTEM,
    onLanguageChange: (AppLanguage) -> Unit = {},
) {
    val haptics = rememberAppHaptics(settings.hapticFeedbackEnabled)
    var backStack by remember(initialDestination) {
        mutableStateOf(
            if (initialDestination == SettingsDestination.Home) {
                listOf(SettingsDestination.Home)
            } else {
                listOf(SettingsDestination.Home, initialDestination)
            },
        )
    }
    var navigatingForward by remember { mutableStateOf(true) }
    val currentDestination = backStack.last()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var overflowExpanded by remember { mutableStateOf(false) }
    var actionPreviewFocus by remember { mutableStateOf(TriggerPreviewFocus(edge = GestureConfig.EDGE_RIGHT)) }

    fun navigateTo(destination: SettingsDestination) {
        if (destination == currentDestination) return
        navigatingForward = true
        backStack = backStack + destination
    }

    fun navigateBack() {
        if (backStack.size > 1) {
            navigatingForward = false
            backStack = backStack.dropLast(1)
        }
    }

    LaunchedEffect(currentDestination) {
        scrollBehavior.state.contentOffset = 0f
    }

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

    BackHandler(enabled = backStack.size > 1) {
        haptics.click()
        navigateBack()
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
                    TopAppBar(
                        title = {
                            AnimatedContent(
                                targetState = currentDestination,
                                transitionSpec = {
                                    (
                                        fadeIn(animationSpec = tween(220)) +
                                            slideInHorizontally(
                                                animationSpec = tween(220, easing = M3EmphasizedEasing),
                                            ) { width -> width / 8 }
                                    ) togetherWith (
                                        fadeOut(animationSpec = tween(140)) +
                                            slideOutHorizontally(
                                                animationSpec = tween(160, easing = M3EmphasizedEasing),
                                            ) { width -> -width / 10 }
                                    )
                                },
                                label = "topBarTitleTransition",
                            ) { destination ->
                                val titleText =
                                    when (destination) {
                                        SettingsDestination.Home -> "EdgeGesture"
                                        SettingsDestination.Trigger -> t("触发区域", "Trigger Area")
                                        SettingsDestination.Pointer -> t("指针与手感", "Pointer & Feel")
                                        SettingsDestination.Actions -> t("手势动作", "Gesture Actions")
                                        SettingsDestination.PieMenu -> t("Pie 扇形菜单", "Pie Menu")
                                    }
                                val destinationIcon =
                                    when (destination) {
                                        SettingsDestination.Home -> null
                                        SettingsDestination.Trigger -> Icons.Rounded.TouchApp
                                        SettingsDestination.Pointer ->
                                            if (settings.pointerControlStyle == GestureConfig.POINTER_STYLE_TRACKER_CURSOR) {
                                                Icons.Rounded.RadioButtonChecked
                                            } else {
                                                Icons.Rounded.NorthWest
                                            }
                                        SettingsDestination.Actions -> Icons.Rounded.AccountTree
                                        SettingsDestination.PieMenu -> Icons.Rounded.PieChart
                                    }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (destinationIcon != null) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = destinationIcon,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = titleText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            if (backStack.size > 1) {
                                IconButton(
                                    onClick = {
                                        haptics.click()
                                        navigateBack()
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
                            TopAppBarDefaults.topAppBarColors(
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
                                    val menuOptions =
                                        listOf(
                                            GlideOption(
                                                value = "import",
                                                label = t("导入配置", "Import config"),
                                                tag = "JSON",
                                                icon = Icons.Rounded.Upload,
                                            ),
                                            GlideOption(
                                                value = "export",
                                                label = t("导出配置", "Export config"),
                                                tag = "JSON",
                                                icon = Icons.Rounded.Download,
                                            ),
                                            GlideOption(
                                                value = "reset",
                                                label = t("恢复推荐默认", "Restore defaults"),
                                                tag = t("默认", "Reset"),
                                                icon = Icons.Rounded.RestartAlt,
                                            ),
                                        )
                                    GlideActionMenu(
                                        expanded = overflowExpanded,
                                        onDismissRequest = { overflowExpanded = false },
                                        options = menuOptions,
                                        menuWidth = 224.dp,
                                        alignEnd = true,
                                        onSelect = { action ->
                                            when (action) {
                                                "import" -> {
                                                    importLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                                }
                                                "export" -> {
                                                    exportLauncher.launch("EdgeGesture-config.json")
                                                }
                                                "reset" -> {
                                                    onSettingsChange(settings.withRecommendedValues())
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        },
                    )
                },
            ) { innerPadding ->
                AnimatedContent(
                    targetState = currentDestination,
                    transitionSpec = {
                        if (navigatingForward) {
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
                                contentPadding = PaddingValues(top = 12.dp, bottom = PAGE_BOTTOM_SPACING),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                item {
                                    OverviewPage(
                                        settings = settings,
                                        onSettingsChange = onSettingsChange,
                                        hookStatus = hookStatus,
                                        onOpenTrigger = { navigateTo(SettingsDestination.Trigger) },
                                        onOpenPointer = { navigateTo(SettingsDestination.Pointer) },
                                        onOpenActions = { navigateTo(SettingsDestination.Actions) },
                                        onOpenPieMenu = { navigateTo(SettingsDestination.PieMenu) },
                                        appLanguage = appLanguage,
                                        onLanguageChange = onLanguageChange,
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
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                        SettingsDestination.Actions -> {
                            LazyColumn(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                contentPadding = PaddingValues(top = 12.dp, bottom = PAGE_BOTTOM_SPACING),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                item {
                                    ActionPage(
                                        settings = settings,
                                        onSettingsChange = onSettingsChange,
                                        onPreviewFocusChange = { actionPreviewFocus = it },
                                        onOpenPieMenu = { navigateTo(SettingsDestination.PieMenu) },
                                    )
                                }
                            }
                        }
                        SettingsDestination.PieMenu -> {
                            LazyColumn(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                contentPadding = PaddingValues(top = 12.dp, bottom = PAGE_BOTTOM_SPACING),
                                verticalArrangement = Arrangement.spacedBy(20.dp),
                            ) {
                                item {
                                    PieMenuPage(
                                        settings = settings,
                                        onSettingsChange = onSettingsChange,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            when (currentDestination) {
                SettingsDestination.Trigger -> {
                    LiveTriggerPreview(settings, hookStatus.enhancedActive)
                }
                SettingsDestination.Actions -> {
                    LiveTriggerPreview(
                        settings = settings,
                        enhancedPreview = hookStatus.enhancedActive,
                        focus = actionPreviewFocus,
                    )
                }
                else -> Unit
            }
        }
    }
}
