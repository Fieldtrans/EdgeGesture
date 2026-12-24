package com.example.edgegesture

import android.view.MotionEvent

object InputInjectionGuard {
    private val ignoring = ThreadLocal.withInitial { false }

    private val injectedStreams = ArrayDeque<Long>()

    @Synchronized
    fun registerTap(downTime: Long) {
        if (injectedStreams.size >= 16) injectedStreams.removeFirst()
        injectedStreams.addLast(downTime)
    }

    fun isInjected(event: MotionEvent): Boolean {
        if (event.deviceId != INJECTED_DEVICE_ID) return false
        synchronized(this) {
            return injectedStreams.contains(event.downTime)
        }
    }

    const val INJECTED_DEVICE_ID = -1

    fun <T> runIgnoring(block: () -> T): T {
        val oldValue = ignoring.get()
        ignoring.set(true)
        return try {
            block()
        } finally {
            ignoring.set(oldValue)
        }
    }
}
