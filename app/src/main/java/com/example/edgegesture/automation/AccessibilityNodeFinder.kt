package com.example.edgegesture.automation

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

object AccessibilityNodeFinder {
    private const val MAX_NODES = 400
    private const val MAX_DEPTH = 32
    private const val MIN_CLICKABLE_PARENT_DEPTH = 4
    private const val SCREEN_MARGIN_PX = 4

    data class NodeMatch(
        val matchedText: String,
        val centerX: Float,
        val centerY: Float,
    )

    data class TargetNodeBox(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val label: String = "",
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
        val centerX: Float get() = (left + right) / 2f
        val centerY: Float get() = (top + bottom) / 2f
    }

    internal data class CandidateBox(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val interactive: Boolean = false,
    )

    internal fun pickBestNodeAtPoint(
        candidates: List<CandidateBox>,
        x: Float,
        y: Float,
    ): NodeMatch? {
        var best: CandidateBox? = null
        var bestArea = Long.MAX_VALUE
        for (box in candidates) {
            if (box.text.isBlank()) continue
            if (box.right <= box.left || box.bottom <= box.top) continue
            if (x < box.left || x > box.right || y < box.top || y > box.bottom) continue
            val area = (box.right - box.left).toLong() * (box.bottom - box.top).toLong()
            if (area < bestArea) {
                bestArea = area
                best = box
            }
        }
        return best?.let {
            NodeMatch(
                matchedText = it.text.trim().take(60),
                centerX = (it.left + it.right) / 2f,
                centerY = (it.top + it.bottom) / 2f,
            )
        }
    }

    internal fun pickBestInteractiveTargetAtPoint(
        candidates: List<CandidateBox>,
        x: Float,
        y: Float,
        screenWidth: Int,
        screenHeight: Int,
        minSizePx: Int = 12,
    ): TargetNodeBox? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        val screenArea = screenWidth.toLong() * screenHeight.toLong()
        val maxArea = (screenArea * 0.62).toLong().coerceAtLeast(1L)
        var bestInteractive: CandidateBox? = null
        var bestInteractiveArea = Long.MAX_VALUE
        var bestFallback: CandidateBox? = null
        var bestFallbackArea = Long.MAX_VALUE

        for (box in candidates) {
            val w = box.right - box.left
            val h = box.bottom - box.top
            if (w < minSizePx || h < minSizePx) continue
            if (x < box.left || x > box.right || y < box.top || y > box.bottom) continue
            val area = w.toLong() * h.toLong()
            if (area > maxArea) continue
            if (w >= (screenWidth * 0.94f).toInt() && h >= (screenHeight * 0.78f).toInt()) continue
            if (box.interactive) {
                if (area < bestInteractiveArea) {
                    bestInteractiveArea = area
                    bestInteractive = box
                }
            } else if (box.text.isNotBlank()) {
                if (area < bestFallbackArea) {
                    bestFallbackArea = area
                    bestFallback = box
                }
            }
        }

        val chosen = bestInteractive ?: bestFallback ?: return null
        return TargetNodeBox(
            left = chosen.left.coerceIn(0, screenWidth),
            top = chosen.top.coerceIn(0, screenHeight),
            right = chosen.right.coerceIn(0, screenWidth),
            bottom = chosen.bottom.coerceIn(0, screenHeight),
            label = chosen.text.trim().take(24),
        )
    }

    /**
     * Finds the smallest visible interactive or labeled UI target containing ([x], [y])
     * for crosshair target-lock brackets. Caller owns and must recycle [root].
     */
    fun findInteractiveTargetAtPoint(
        root: AccessibilityNodeInfo?,
        x: Float,
        y: Float,
        screenWidth: Int,
        screenHeight: Int,
        minSizePx: Int = 12,
    ): TargetNodeBox? {
        if (root == null || screenWidth <= 0 || screenHeight <= 0) return null
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        val bounds = Rect()
        val toRecycle = mutableListOf<AccessibilityNodeInfo>()
        val candidates = mutableListOf<CandidateBox>()

        try {
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++

                val visible = runCatching { node.isVisibleToUser }.getOrDefault(false)
                if (visible) {
                    val hasBounds = runCatching { node.getBoundsInScreen(bounds) }.isSuccess
                    val contains =
                        hasBounds &&
                            !bounds.isEmpty &&
                            x >= bounds.left && x <= bounds.right &&
                            y >= bounds.top && y <= bounds.bottom
                    if (contains) {
                        val interactive =
                            runCatching {
                                node.isClickable || node.isCheckable || node.isLongClickable
                            }.getOrDefault(false)
                        val label =
                            runCatching { node.text?.toString()?.takeIf { it.isNotBlank() } }.getOrNull()
                                ?: runCatching { node.contentDescription?.toString()?.takeIf { it.isNotBlank() } }.getOrNull()
                                ?: ""
                        if (interactive || label.isNotBlank()) {
                            candidates.add(
                                CandidateBox(
                                    text = label,
                                    left = bounds.left,
                                    top = bounds.top,
                                    right = bounds.right,
                                    bottom = bounds.bottom,
                                    interactive = interactive,
                                ),
                            )
                        }
                    }
                }

                if (depth < MAX_DEPTH) {
                    val childCount = runCatching { node.childCount }.getOrDefault(0).coerceAtLeast(0)
                    for (i in 0 until childCount) {
                        if (visited + queue.size >= MAX_NODES) break
                        val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                        toRecycle.add(child)
                        queue.add(child to (depth + 1))
                    }
                }
            }
            return pickBestInteractiveTargetAtPoint(candidates, x, y, screenWidth, screenHeight, minSizePx)
        } finally {
            @Suppress("DEPRECATION")
            for (n in toRecycle) {
                runCatching { n.recycle() }
            }
        }
    }

    /**
     * Finds the smallest visible node containing screen coordinates ([x], [y]) that exposes
     * text or contentDescription. Caller owns and must recycle [root].
     */
    fun findNodeAtPoint(
        root: AccessibilityNodeInfo?,
        x: Float,
        y: Float,
    ): NodeMatch? {
        if (root == null) return null
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        val bounds = Rect()
        val toRecycle = mutableListOf<AccessibilityNodeInfo>()
        val candidates = mutableListOf<CandidateBox>()

        try {
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++

                val visible = runCatching { node.isVisibleToUser }.getOrDefault(false)
                if (visible) {
                    val hasBounds = runCatching { node.getBoundsInScreen(bounds) }.isSuccess
                    val contains =
                        hasBounds &&
                            !bounds.isEmpty &&
                            x >= bounds.left && x <= bounds.right &&
                            y >= bounds.top && y <= bounds.bottom
                    if (contains) {
                        val label =
                            runCatching { node.text?.toString()?.takeIf { it.isNotBlank() } }.getOrNull()
                                ?: runCatching { node.contentDescription?.toString()?.takeIf { it.isNotBlank() } }.getOrNull()
                        if (label != null) {
                            candidates.add(
                                CandidateBox(
                                    text = label,
                                    left = bounds.left,
                                    top = bounds.top,
                                    right = bounds.right,
                                    bottom = bounds.bottom,
                                ),
                            )
                        }
                    }
                }

                if (depth < MAX_DEPTH) {
                    val childCount = runCatching { node.childCount }.getOrDefault(0).coerceAtLeast(0)
                    for (i in 0 until childCount) {
                        if (visited + queue.size >= MAX_NODES) break
                        val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                        toRecycle.add(child)
                        queue.add(child to (depth + 1))
                    }
                }
            }
            return pickBestNodeAtPoint(candidates, x, y)
        } finally {
            @Suppress("DEPRECATION")
            for (n in toRecycle) {
                runCatching { n.recycle() }
            }
        }
    }

    fun parseKeywords(raw: String): List<String> =
        raw.split('|', '、', ',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun matchesKeywords(
        candidate: CharSequence?,
        keywords: List<String>,
    ): Boolean {
        if (candidate.isNullOrBlank() || keywords.isEmpty()) return false
        val normalized = candidate.toString()
        return keywords.any { normalized.contains(it, ignoreCase = true) }
    }

    /**
     * Traverses [root] iteratively (bounded by [MAX_NODES] and [MAX_DEPTH]) to find the first node
     * whose text or contentDescription contains any keyword in [rawKeywords].
     * Caller owns and must recycle [root]; this helper recycles all child nodes it obtains.
     */
    fun findMatchingNode(
        root: AccessibilityNodeInfo?,
        rawKeywords: String,
        screenWidth: Int,
        screenHeight: Int,
    ): NodeMatch? {
        if (root == null || screenWidth <= 0 || screenHeight <= 0) return null
        val keywords = parseKeywords(rawKeywords)
        if (keywords.isEmpty()) return null

        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        val bounds = Rect()
        val toRecycle = mutableListOf<AccessibilityNodeInfo>()

        try {
            while (queue.isNotEmpty() && visited < MAX_NODES) {
                val (node, depth) = queue.removeFirst()
                visited++

                val nodeText = runCatching { node.text }.getOrNull()
                val nodeDesc = runCatching { node.contentDescription }.getOrNull()
                val matchedLabel =
                    when {
                        matchesKeywords(nodeText, keywords) -> nodeText?.toString().orEmpty()
                        matchesKeywords(nodeDesc, keywords) -> nodeDesc?.toString().orEmpty()
                        else -> null
                    }

                val visible = matchedLabel != null && runCatching { node.isVisibleToUser }.getOrDefault(false)
                if (matchedLabel != null && visible) {
                    val hasBounds = runCatching { node.getBoundsInScreen(bounds) }.isSuccess
                    val targetBounds = if (hasBounds) resolveBounds(node, bounds) else Rect()
                    if (!targetBounds.isEmpty && targetBounds.width() > 2 && targetBounds.height() > 2) {
                        val maxX = (screenWidth - SCREEN_MARGIN_PX).coerceAtLeast(SCREEN_MARGIN_PX)
                        val maxY = (screenHeight - SCREEN_MARGIN_PX).coerceAtLeast(SCREEN_MARGIN_PX)
                        val cx = targetBounds.exactCenterX().coerceIn(SCREEN_MARGIN_PX.toFloat(), maxX.toFloat())
                        val cy = targetBounds.exactCenterY().coerceIn(SCREEN_MARGIN_PX.toFloat(), maxY.toFloat())
                        return NodeMatch(
                            matchedText = matchedLabel.trim().take(60),
                            centerX = cx,
                            centerY = cy,
                        )
                    }
                }

                if (depth < MAX_DEPTH) {
                    val childCount = runCatching { node.childCount }.getOrDefault(0).coerceAtLeast(0)
                    for (i in 0 until childCount) {
                        if (visited + queue.size >= MAX_NODES) break
                        val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                        toRecycle.add(child)
                        queue.add(child to (depth + 1))
                    }
                }
            }
            return null
        } finally {
            @Suppress("DEPRECATION")
            for (n in toRecycle) {
                runCatching { n.recycle() }
            }
        }
    }

    private fun resolveBounds(
        node: AccessibilityNodeInfo,
        initial: Rect,
    ): Rect {
        if (!initial.isEmpty && initial.width() > 4 && initial.height() > 4) {
            return Rect(initial)
        }
        val parentBounds = Rect()
        var current = runCatching { node.parent }.getOrNull()
        var depth = 0
        try {
            while (current != null && depth < MIN_CLICKABLE_PARENT_DEPTH) {
                val hasBounds = runCatching { current.getBoundsInScreen(parentBounds) }.isSuccess
                val clickable = runCatching { current.isClickable }.getOrDefault(false)
                if (hasBounds &&
                    (clickable || depth == MIN_CLICKABLE_PARENT_DEPTH - 1) &&
                    !parentBounds.isEmpty && parentBounds.width() > 4 && parentBounds.height() > 4
                ) {
                    return Rect(parentBounds)
                }
                val next = runCatching { current.parent }.getOrNull()
                @Suppress("DEPRECATION")
                runCatching { current.recycle() }
                current = next
                depth++
            }
        } finally {
            @Suppress("DEPRECATION")
            runCatching { current?.recycle() }
        }
        return Rect(initial)
    }
}
