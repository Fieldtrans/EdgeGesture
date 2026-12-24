package com.example.edgegesture.automation

import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationTouchGateTest {
    @Test fun stoppingPlaybackOnPhysicalDownDoesNotSendItsTailIntoEdgeDetector() {
        val gate = AutomationTouchGate()
        assertTrue(gate.forward(MotionEvent.ACTION_DOWN, true))
        assertTrue(gate.forward(MotionEvent.ACTION_MOVE, false))
        assertTrue(gate.forward(MotionEvent.ACTION_UP, false))
        assertFalse(gate.forward(MotionEvent.ACTION_DOWN, false))
    }

    @Test fun cancelledRecordingStreamDoesNotLeakIntoNextNativeGesture() {
        val gate = AutomationTouchGate()
        assertTrue(gate.forward(MotionEvent.ACTION_DOWN, true))
        assertTrue(gate.forward(MotionEvent.ACTION_CANCEL, false))
        assertFalse(gate.forward(MotionEvent.ACTION_DOWN, false))
        assertFalse(gate.forward(MotionEvent.ACTION_UP, false))
    }

    @Test fun newDownResetsIncompletePreviousStream() {
        val gate = AutomationTouchGate()
        assertTrue(gate.forward(MotionEvent.ACTION_DOWN, true))
        assertFalse(gate.forward(MotionEvent.ACTION_DOWN, false))
        assertFalse(gate.forward(MotionEvent.ACTION_MOVE, false))
    }
}
