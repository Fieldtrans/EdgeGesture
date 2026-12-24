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

    internal data class CandidateBox(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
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

                if (node.isVisibleToUser) {
                    node.getBoundsInScreen(bounds)
                    val contains =
                        !bounds.isEmpty &&
                            x >= bounds.left && x <= bounds.right &&
                            y >= bounds.top && y <= bounds.bottom
                    if (contains) {
                        val label =
                            node.text?.toString()?.takeIf { it.isNotBlank() }
                                ?: node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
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
                    val childCount = node.childCount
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

                val matchedLabel =
                    when {
                        matchesKeywords(node.text, keywords) -> node.text?.toString().orEmpty()
                        matchesKeywords(node.contentDescription, keywords) -> node.contentDescription?.toString().orEmpty()
                        else -> null
                    }

                if (matchedLabel != null && node.isVisibleToUser) {
                    node.getBoundsInScreen(bounds)
                    val targetBounds = resolveBounds(node, bounds)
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
                    val childCount = node.childCount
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
                current.getBoundsInScreen(parentBounds)
                if ((current.isClickable || depth == MIN_CLICKABLE_PARENT_DEPTH - 1) &&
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
