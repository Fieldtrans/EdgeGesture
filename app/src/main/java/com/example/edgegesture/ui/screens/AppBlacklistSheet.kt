package com.example.edgegesture.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.components.SquishSwitch
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class LaunchableAppEntry(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap? = null,
)

private enum class BlacklistFilter {
    All,
    Blocked,
}

internal fun filterAndSortBlacklistApps(
    apps: List<LaunchableAppEntry>,
    query: String,
    selectedOnly: Boolean,
    currentBlocked: Set<String>,
    pinnedPackages: Set<String>,
): List<LaunchableAppEntry> {
    val trimmed = query.trim()
    return apps
        .asSequence()
        .filter { entry -> if (selectedOnly) entry.packageName in currentBlocked else true }
        .filter { entry ->
            if (trimmed.isEmpty()) {
                true
            } else {
                entry.label.contains(trimmed, ignoreCase = true) ||
                    entry.packageName.contains(trimmed, ignoreCase = true)
            }
        }
        .sortedWith(
            compareByDescending<LaunchableAppEntry> { it.packageName in pinnedPackages }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
                .thenBy { it.packageName },
        )
        .toList()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBlacklistSheet(
    blockedPackages: Set<String>,
    onBlockedPackagesChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val density = LocalDensity.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val iconSizePx = remember(density) { with(density) { 40.dp.roundToPx() }.coerceAtLeast(32) }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(BlacklistFilter.All) }
    var pinnedPackages by remember { mutableStateOf(blockedPackages) }
    var installedApps by remember { mutableStateOf<List<LaunchableAppEntry>?>(null) }

    LaunchedEffect(context, iconSizePx) {
        if (installedApps != null) return@LaunchedEffect
        installedApps =
            withContext(Dispatchers.IO) {
                loadLaunchableApps(
                    pm = context.packageManager,
                    selfPackage = context.packageName,
                    iconSizePx = iconSizePx,
                )
            }
    }

    val filteredApps =
        remember(installedApps, searchQuery, activeFilter, blockedPackages, pinnedPackages) {
            val all = installedApps ?: return@remember null
            filterAndSortBlacklistApps(
                apps = all,
                query = searchQuery,
                selectedOnly = activeFilter == BlacklistFilter.Blocked,
                currentBlocked = blockedPackages,
                pinnedPackages = pinnedPackages,
            )
        }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 620.dp),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.AppBlocking,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = t("应用黑名单", "App Blacklist"),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text =
                            if (blockedPackages.isEmpty()) {
                                t("未选择应用", "No apps selected")
                            } else {
                                t("已选 ${blockedPackages.size} 个应用", "${blockedPackages.size} apps paused")
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    enabled = blockedPackages.isNotEmpty(),
                    shape = RoundedCornerShape(50),
                    onClick = {
                        haptics?.click()
                        pinnedPackages = emptySet()
                        onBlockedPackagesChange(emptySet())
                    },
                ) {
                    Text(t("清空", "Clear"))
                }
            }

            Spacer(Modifier.height(14.dp))

            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(t("搜索应用或包名", "Search app or package"))
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                    )
                },
                trailingIcon =
                    if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = {
                                    haptics?.click()
                                    searchQuery = ""
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = t("清除搜索", "Clear search"),
                                )
                            }
                        }
                    } else {
                        null
                    },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
            )

            Spacer(Modifier.height(12.dp))

            SlidingSegmentedControl(
                options =
                    listOf(
                        SegmentedOption(BlacklistFilter.All, t("全部", "All")),
                        SegmentedOption(
                            BlacklistFilter.Blocked,
                            if (blockedPackages.isEmpty()) {
                                t("已屏蔽", "Blocked")
                            } else {
                                t("已屏蔽 (${blockedPackages.size})", "Blocked (${blockedPackages.size})")
                            },
                        ),
                    ),
                selectedValue = activeFilter,
                onSelect = { nextFilter ->
                    activeFilter = nextFilter
                    pinnedPackages = blockedPackages
                },
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Spacer(Modifier.height(12.dp))
            SettingsDivider()

            when {
                filteredApps == null -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(
                                text = t("正在读取应用列表…", "Loading apps…"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                filteredApps.isEmpty() -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text =
                                if (activeFilter == BlacklistFilter.Blocked && searchQuery.isBlank()) {
                                    t("还没有屏蔽任何应用", "No apps blocked yet")
                                } else {
                                    t("未找到匹配应用", "No matching apps")
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(
                            items = filteredApps,
                            key = { it.packageName },
                        ) { app ->
                            val isBlocked = app.packageName in blockedPackages
                            AppBlacklistRow(
                                app = app,
                                checked = isBlocked,
                                onCheckedChange = { checked ->
                                    haptics?.toggle(checked)
                                    val next =
                                        if (checked) {
                                            blockedPackages + app.packageName
                                        } else {
                                            blockedPackages - app.packageName
                                        }
                                    onBlockedPackagesChange(next)
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AppBlacklistRow(
    app: LaunchableAppEntry,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val rowBg by animateColorAsState(
        targetValue =
            if (checked) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
            } else {
                Color.Transparent
            },
        animationSpec = tween(180),
        label = "blacklistRowBg",
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = rowBg,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .toggleable(
                        value = checked,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (app.icon != null) {
                Image(
                    bitmap = app.icon,
                    contentDescription = null,
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Android,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SquishSwitch(
                checked = checked,
                onCheckedChange = null,
                enabled = true,
            )
        }
    }
}

private fun loadLaunchableApps(
    pm: PackageManager,
    selfPackage: String,
    iconSizePx: Int,
): List<LaunchableAppEntry> {
    val launcherIntent =
        Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
    val resolved =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

    return resolved
        .asSequence()
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            if (pkg == selfPackage || pkg == "android") return@mapNotNull null
            val label =
                runCatching { info.loadLabel(pm)?.toString()?.trim() }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?: pkg
            val icon =
                runCatching {
                    info.loadIcon(pm)
                        ?.toBitmap(width = iconSizePx, height = iconSizePx)
                        ?.asImageBitmap()
                }.getOrNull()
            LaunchableAppEntry(
                packageName = pkg,
                label = label,
                icon = icon,
            )
        }
        .distinctBy { it.packageName }
        .sortedWith(
            compareBy<LaunchableAppEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.label }
                .thenBy { it.packageName },
        )
        .toList()
}
