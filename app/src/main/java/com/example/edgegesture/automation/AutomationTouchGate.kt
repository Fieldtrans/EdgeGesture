package com.example.edgegesture.automation

import android.view.MotionEvent

/** Input-thread state: once a physical stream is passed through, keep its tail together. */
internal class AutomationTouchGate {
    private var bypassStream = false

    fun forward(
        action: Int,
        active: Boolean,
    ): Boolean {
        if (action == MotionEvent.ACTION_DOWN) bypassStream = active
        val forward = bypassStream || active
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) bypassStream = false
        return forward
    }
}
