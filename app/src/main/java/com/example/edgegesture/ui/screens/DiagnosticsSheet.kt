package com.example.edgegesture.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.data.model.HookStatus
import com.example.edgegesture.data.model.SettingsState
import com.example.edgegesture.logging.AppLogger
import com.example.edgegesture.logging.LogLevel
import com.example.edgegesture.logging.LogRecord
import com.example.edgegesture.logging.LogSource
import com.example.edgegesture.ui.components.SegmentedOption
import com.example.edgegesture.ui.components.SettingsDivider
import com.example.edgegesture.ui.components.SlidingSegmentedControl
import com.example.edgegesture.ui.components.SquishSwitch
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import com.example.edgegesture.ui.utils.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class DiagnosticsFilter {
    All,
    Runtime,
    Errors,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsSheet(
    settings: SettingsState,
    hookStatus: HookStatus,
    onSettingsChange: (SettingsState) -> Unit,
    onOpenActions: () -> Unit,
    onExportDiagnostics: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalAppHaptics.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var filter by remember { mutableStateOf(DiagnosticsFilter.All) }
    var refreshToken by remember { mutableIntStateOf(0) }
    var records by remember { mutableStateOf<List<LogRecord>>(emptyList()) }
    var warnings by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(refreshToken, settings, hookStatus) {
        warnings = AppLogger.diagnoseConfigWarnings(settings, hookStatus)
        records =
            withContext(Dispatchers.IO) {
                AppLogger.readRecords(context, maxRecords = 300)
            }
    }

    val filteredRecords =
        remember(records, filter) {
            val base =
                when (filter) {
                    DiagnosticsFilter.All -> records
                    DiagnosticsFilter.Runtime ->
                        records.filter {
                            it.source == LogSource.HOOK || it.source == LogSource.A11Y
                        }
                    DiagnosticsFilter.Errors ->
                        records.filter {
                            it.level == LogLevel.ERROR ||
                                it.level == LogLevel.WARN ||
                                it.source == LogSource.CRASH
                        }
                }
            base.asReversed()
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
                    .heightIn(max = 700.dp)
                    .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                            imageVector = Icons.Rounded.BugReport,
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
                        text = t("诊断与日志", "Diagnostics & Logs"),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = t("共 ${records.size} 条本地滚动日志", "${records.size} rolling log entries"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = {
                        haptics?.click()
                        refreshToken += 1
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = t("刷新日志", "Refresh logs"),
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DiagStatusChip(
                            label =
                                when {
                                    hookStatus.enhancedActive -> t("引擎：LSPosed", "Engine: LSPosed")
                                    hookStatus.accessibilityActive -> t("引擎：无障碍", "Engine: A11y")
                                    else -> t("引擎：未激活", "Engine: Off")
                                },
                            active = hookStatus.active,
                        )
                        DiagStatusChip(
                            label =
                                when {
                                    settings.leftSwipeGesturesEnabled && settings.rightSwipeGesturesEnabled ->
                                        t("滑动：左+右", "Swipe: L+R")
                                    settings.leftSwipeGesturesEnabled -> t("滑动：仅左", "Swipe: L")
                                    settings.rightSwipeGesturesEnabled -> t("滑动：仅右", "Swipe: R")
                                    else -> t("滑动：关", "Swipe: Off")
                                },
                            active = settings.swipeGesturesEnabled,
                        )
                        DiagStatusChip(
                            label =
                                when {
                                    settings.leftDoubleTapEnabled && settings.rightDoubleTapEnabled ->
                                        t("双击：左+右", "2×Tap: L+R")
                                    settings.leftDoubleTapEnabled -> t("双击：仅左", "2×Tap: L")
                                    settings.rightDoubleTapEnabled -> t("双击：仅右", "2×Tap: R")
                                    else -> t("双击：关", "2×Tap: Off")
                                },
                            active = settings.doubleTapEnabled,
                        )
                        DiagStatusChip(
                            label =
                                t(
                                    "防误触：${countActiveSceneGuards(settings)}",
                                    "Guards: ${countActiveSceneGuards(settings)}",
                                ),
                            active = countActiveSceneGuards(settings) > 0,
                        )
                        if (settings.bottomEdgeEnabled) {
                            DiagStatusChip(
                                label = t("底部：开", "Bottom: On"),
                                active = true,
                            )
                        }
                    }

                    if (warnings.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                warnings.forEach { warning ->
                                    Row(
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Warning,
                                            contentDescription = null,
                                            modifier =
                                                Modifier
                                                    .padding(top = 1.dp)
                                                    .size(15.dp),
                                        )
                                        Text(
                                            text = warning,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                                if (settings.enabled && (!settings.swipeGesturesEnabled || !settings.doubleTapEnabled)) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.80f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        modifier =
                                            Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable(role = Role.Button) {
                                                    haptics?.click()
                                                    onDismiss()
                                                    onOpenActions()
                                                },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = t("前往手势动作", "Open Actions"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowOutward,
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .toggleable(
                                value = settings.verboseLogging,
                                role = Role.Switch,
                                onValueChange = { next ->
                                    haptics?.toggle(next)
                                    onSettingsChange(settings.copy(verboseLogging = next))
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = t("详细手势追踪", "Verbose Gesture Trace"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text =
                                t(
                                    "记录每次边缘触摸判定与过滤细节（排查用）",
                                    "Log every edge touch decision & filter event",
                                ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SquishSwitch(
                        checked = settings.verboseLogging,
                        onCheckedChange = null,
                    )
                }
            }

            SlidingSegmentedControl(
                options =
                    listOf(
                        SegmentedOption(DiagnosticsFilter.All, t("全部", "All")),
                        SegmentedOption(DiagnosticsFilter.Runtime, t("运行", "Runtime")),
                        SegmentedOption(DiagnosticsFilter.Errors, t("错误/崩溃", "Errors")),
                    ),
                selectedValue = filter,
                onSelect = { filter = it },
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = 280.dp),
            ) {
                if (filteredRecords.isEmpty()) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = t("暂无符合条件的日志", "No matching logs yet"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                    ) {
                        items(filteredRecords) { record ->
                            LogRecordRow(record)
                            SettingsDivider()
                        }
                    }
                }
            }

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        haptics?.click()
                        val report = AppLogger.buildDiagnosticReport(context, settings, hookStatus, records)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("EdgeGesture Diagnostics", report))
                        Toast.makeText(
                            context,
                            t("已复制诊断报告", "Diagnostic report copied"),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("复制", "Copy"))
                }
                FilledTonalButton(
                    onClick = {
                        haptics?.click()
                        val report = AppLogger.buildDiagnosticReport(context, settings, hookStatus, records)
                        onExportDiagnostics(report)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("导出", "Export"))
                }
                FilledTonalButton(
                    onClick = {
                        haptics?.click()
                        AppLogger.clear(context)
                        refreshToken += 1
                        Toast.makeText(context, t("日志已清空", "Logs cleared"), Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t("清空", "Clear"))
                }
            }
        }
    }
}

@Composable
private fun DiagStatusChip(
    label: String,
    active: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color =
            if (active) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
        contentColor =
            if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun LogRecordRow(record: LogRecord) {
    val badgeBg =
        when (record.level) {
            LogLevel.ERROR -> MaterialTheme.colorScheme.errorContainer
            LogLevel.WARN -> MaterialTheme.colorScheme.tertiaryContainer
            LogLevel.INFO -> MaterialTheme.colorScheme.primaryContainer
            LogLevel.DEBUG -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
    val badgeFg =
        when (record.level) {
            LogLevel.ERROR -> MaterialTheme.colorScheme.onErrorContainer
            LogLevel.WARN -> MaterialTheme.colorScheme.onTertiaryContainer
            LogLevel.INFO -> MaterialTheme.colorScheme.onPrimaryContainer
            LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
        }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = badgeBg,
                contentColor = badgeFg,
            ) {
                Text(
                    text = record.level.code.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Text(
                text = "[${record.source.label}]",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = record.category,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = record.timestampText.takeLast(12),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = record.message,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
