package com.example.edgegesture

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Test

class AccessibilityActionDispatcherTest {
    private lateinit var service: AccessibilityService

    @Before
    fun setUp() {
        service = mockk(relaxed = true)
        mockkObject(DeviceState)
        mockkObject(HapticEngine)
        mockkObject(DebugLog)
        mockkObject(RuntimeGestureConfig)
        mockkStatic(SystemClock::class)
        every { DeviceState.canRunGestures(any()) } returns true
        every { HapticEngine.perform(any(), any()) } returns Unit
        every { DebugLog.info(any()) } returns Unit
        every { SystemClock.uptimeMillis() } returns 1_000L
        every { service.performGlobalAction(any()) } returns true
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun perform_dispatchesBackHomeRecentsAndNotifications() {
        val cases =
            listOf(
                GestureConfig.ACTION_BACK to AccessibilityService.GLOBAL_ACTION_BACK,
                GestureConfig.ACTION_HOME to AccessibilityService.GLOBAL_ACTION_HOME,
                GestureConfig.ACTION_RECENTS to AccessibilityService.GLOBAL_ACTION_RECENTS,
                GestureConfig.ACTION_NOTIFICATIONS to AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
            )

        for ((action, expectedGlobalAction) in cases) {
            every {
                RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, "mid", "double_click")
            } returns action
            AccessibilityActionDispatcher.perform(
                service = service,
                edge = EdgeGestureDetector.Edge.RIGHT,
                zone = "mid",
                gesture = "double_click",
                startX = 1000f,
                startY = 1200f,
                x = 900f,
                y = 1000f,
            )
            verify(exactly = 1) { service.performGlobalAction(expectedGlobalAction) }
        }
    }

    @Test
    fun perform_ignoresGestureWhenDeviceCannotRunGestures() {
        every { DeviceState.canRunGestures(any()) } returns false
        every {
            RuntimeGestureConfig.actionFor(EdgeGestureDetector.Edge.RIGHT, "mid", "double_click")
        } returns GestureConfig.ACTION_BACK

        AccessibilityActionDispatcher.perform(
            service = service,
            edge = EdgeGestureDetector.Edge.RIGHT,
            zone = "mid",
            gesture = "double_click",
            startX = 1000f,
            startY = 1200f,
            x = 900f,
            y = 1000f,
        )

        verify(exactly = 0) { service.performGlobalAction(any()) }
    }
}
