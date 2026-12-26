package com.example.edgegesture

import android.view.MotionEvent
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputInjectionGuardTest {
    @Test
    fun `physical touches are not bypassed during an injected tap`() {
        InputInjectionGuard.registerTap(100L)
        val physical = mockk<MotionEvent>()
        every { physical.deviceId } returns 4
        every { physical.downTime } returns 100L
        assertFalse(InputInjectionGuard.isInjected(physical))
    }

    @Test
    fun `only registered virtual streams bypass detection`() {
        InputInjectionGuard.registerTap(200L)
        val injected = mockk<MotionEvent>()
        every { injected.deviceId } returns InputInjectionGuard.INJECTED_DEVICE_ID
        every { injected.downTime } returns 200L
        assertTrue(InputInjectionGuard.isInjected(injected))
        every { injected.downTime } returns 201L
        assertFalse(InputInjectionGuard.isInjected(injected))
    }

    @Test
    fun `virtual deviceId zero bypasses only when registered`() {
        InputInjectionGuard.registerTap(300L)
        val virtual = mockk<MotionEvent>()
        every { virtual.deviceId } returns 0
        every { virtual.downTime } returns 300L
        assertTrue(InputInjectionGuard.isInjected(virtual))

        every { virtual.downTime } returns 301L
        assertFalse(InputInjectionGuard.isInjected(virtual))

        every { virtual.deviceId } returns 5
        every { virtual.downTime } returns 300L
        assertFalse(InputInjectionGuard.isInjected(virtual))
    }
}
