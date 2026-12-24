package com.example.edgegesture.automation

import kotlin.random.Random

object HumanizedGestureGenerator {
    data class ScreenPoint(
        val x: Float,
        val y: Float,
        val timeMs: Long,
    )

    /**
     * Generates a 10-point quadratic Bezier curved swipe mimicking a human thumb scrolling a video feed.
     */
    fun generateFeedSwipe(
        width: Int,
        height: Int,
        swipeUp: Boolean = true,
        random: Random = Random.Default,
    ): List<ScreenPoint> {
        val safeW = width.coerceAtLeast(10).toFloat()
        val safeH = height.coerceAtLeast(10).toFloat()

        val startX = safeW * (0.42f + random.nextFloat() * 0.16f)
        val driftX = safeW * ((random.nextFloat() - 0.5f) * 0.16f)
        val endX = (startX + driftX).coerceIn(1f, safeW - 1f)

        val startYRatio =
            if (swipeUp) {
                0.72f + random.nextFloat() * 0.10f
            } else {
                0.18f + random.nextFloat() * 0.10f
            }
        val endYRatio =
            if (swipeUp) {
                0.18f + random.nextFloat() * 0.10f
            } else {
                0.72f + random.nextFloat() * 0.10f
            }
        val startY = (safeH * startYRatio).coerceIn(1f, safeH - 1f)
        val endY = (safeH * endYRatio).coerceIn(1f, safeH - 1f)

        val bowX = safeW * ((random.nextFloat() - 0.5f) * 0.10f)
        val controlX = ((startX + endX) * 0.5f + bowX).coerceIn(1f, safeW - 1f)
        val controlY = ((startY + endY) * 0.5f).coerceIn(1f, safeH - 1f)

        val durationMs = 240L + random.nextLong(181L) // 240..420ms
        val segments = 9 // 10 points total

        return (0..segments).map { i ->
            val u = i.toFloat() / segments.toFloat()
            // Subtle ease-in-out progress along curve
            val t = u * u * (3f - 2f * u)
            val inv = 1f - t
            val x = (inv * inv * startX + 2f * inv * t * controlX + t * t * endX).coerceIn(1f, safeW - 1f)
            val y = (inv * inv * startY + 2f * inv * t * controlY + t * t * endY).coerceIn(1f, safeH - 1f)
            val timeMs = if (i == 0) 0L else (durationMs * u).toLong().coerceAtLeast(i.toLong())
            ScreenPoint(x = x, y = y, timeMs = timeMs)
        }
    }

    fun nextWaitMs(
        minWaitMs: Long,
        maxWaitMs: Long,
        random: Random = Random.Default,
    ): Long {
        val lo = minWaitMs.coerceAtLeast(0L)
        val hi = maxWaitMs.coerceAtLeast(lo)
        if (hi == lo) return lo
        return lo + random.nextLong(hi - lo + 1L)
    }

    fun applyJitter(
        points: List<TouchPoint>,
        jitterPx: Float,
        width: Int,
        height: Int,
        random: Random = Random.Default,
    ): List<ScreenPoint> {
        val safeW = width.coerceAtLeast(2).toFloat()
        val safeH = height.coerceAtLeast(2).toFloat()
        val maxOffset = jitterPx.coerceAtLeast(0f)
        val dx = if (maxOffset > 0f) (random.nextFloat() * 2f - 1f) * maxOffset else 0f
        val dy = if (maxOffset > 0f) (random.nextFloat() * 2f - 1f) * maxOffset else 0f

        return points.map { p ->
            ScreenPoint(
                x = (p.x * safeW + dx).coerceIn(1f, safeW - 1f),
                y = (p.y * safeH + dy).coerceIn(1f, safeH - 1f),
                timeMs = p.timeMs,
            )
        }
    }
}
