package com.example.edgegesture.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.edgegesture.ui.haptics.LocalAppHaptics
import kotlin.math.abs

/**
 * Option descriptor for [SlidingSegmentedControl].
 */
data class SegmentedOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
)

/**
 * Pill-shaped mutually-exclusive switcher with a spring-gliding indicator capsule
 * that gently stretches horizontally and squishes vertically mid-flight.
 */
@Composable
fun <T> SlidingSegmentedControl(
    options: List<SegmentedOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val haptics = LocalAppHaptics.current
    val selectedIndex = options.indexOfFirst { it.value == selectedValue }.coerceAtLeast(0)
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "slidingSegmentIndex",
    )
    val glideStretch = abs(animatedIndex - selectedIndex.toFloat()).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(4.dp),
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorStretchX = 4.dp * glideStretch
        val indicatorSquishY = 1.5.dp * glideStretch
        val indicatorWidth = (segmentWidth + indicatorStretchX).coerceAtMost(maxWidth)
        val rawOffsetX = segmentWidth * animatedIndex - indicatorStretchX / 2f
        val indicatorOffsetX = rawOffsetX.coerceIn(0.dp, (maxWidth - indicatorWidth).coerceAtLeast(0.dp))

        Box(
            modifier =
                Modifier
                    .offset(x = indicatorOffsetX)
                    .padding(vertical = indicatorSquishY)
                    .width(indicatorWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primaryContainer),
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val selected = option.value == selectedValue
                val contentColor by animateColorAsState(
                    targetValue =
                        if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    animationSpec = tween(180),
                    label = "slidingSegmentContentColor",
                )
                val interactionSource = remember { MutableInteractionSource() }

                Row(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                            ) {
                                if (!selected) {
                                    haptics?.click()
                                    onSelect(option.value)
                                }
                            }
                            .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    if (option.icon != null) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier =
                                Modifier
                                    .size(18.dp)
                                    .dampedIconCue(active = selected, style = IconCueStyle.BoltPop),
                        )
                    }
                    Text(
                        text = option.label,
                        color = contentColor,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
