package com.example.edgegesture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.SystemClock

object AccessibilityActionDispatcher {
    fun tap(
        service: AccessibilityService,
        x: Float,
        y: Float,
        durationMs: Long = TAP_DURATION_MS,
        onFinished: (() -> Unit)? = null,
    ) {
        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility tap ignored because device is locked or screen is off")
            onFinished?.invoke()
            return
        }

        val tapX = x.coerceAtLeast(1f)
        val tapY = y.coerceAtLeast(1f)
        val path =
            Path().apply {
                moveTo(tapX, tapY)
                lineTo(tapX + TAP_MOVE_EPSILON_PX, tapY + TAP_MOVE_EPSILON_PX)
            }
        val gesture =
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
                .build()
        val ok =
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        DebugLog.info("accessibility tap completed x=$tapX y=$tapY")
                        onFinished?.invoke()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        DebugLog.info("accessibility tap cancelled x=$tapX y=$tapY")
                        onFinished?.invoke()
                    }
                },
                null,
            )
        DebugLog.info("accessibility tap dispatched x=$tapX y=$tapY result=$ok")
        if (!ok) {
            onFinished?.invoke()
        }
    }

    fun perform(
        service: AccessibilityService,
        edge: EdgeGestureDetector.Edge,
        zone: String,
        gesture: String,
        startX: Float,
        startY: Float,
        x: Float,
        y: Float,
    ) {
        val action = RuntimeGestureConfig.actionFor(edge, gesture)
        DebugLog.info("accessibility dispatch edge=$edge zone=$zone gesture=$gesture action=$action")

        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility gesture ignored because device is locked or screen is off")
            return
        }

        when (action) {
            GestureConfig.ACTION_BACK -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_BACK,
                    "back",
                )
            }

            GestureConfig.ACTION_HOME -> {
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_HOME,
                    "home",
                )
            }

            GestureConfig.ACTION_RECENTS -> {
                val now = SystemClock.uptimeMillis()
                if (lastRecentsTriggerMs >= 0L && now - lastRecentsTriggerMs in 0L until RECENTS_COOLDOWN_MS) {
                    DebugLog.info("accessibility recents ignored due to cooldown")
                    return
                }
                lastRecentsTriggerMs = now
                HapticEngine.perform(service, HapticEngine.HapticCue.ACTION_CONFIRM)
                runGlobalAction(
                    service,
                    AccessibilityService.GLOBAL_ACTION_RECENTS,
                    "recents",
                )
            }

            GestureConfig.ACTION_NOTIFICATIONS -> expandNotifications(service)

            GestureConfig.ACTION_ONE_HAND_TAP ->
                DebugLog.info(
                    "accessibility one-hand tap deferred to pointer layer",
                )

            else -> DebugLog.info("accessibility no action mapped")
        }
    }

    fun expandNotifications(service: AccessibilityService) {
        if (!DeviceState.canRunGestures(service)) {
            DebugLog.info("accessibility notifications ignored because device is locked or screen is off")
            return
        }
        HapticEngine.perform(service, HapticEngine.HapticCue.HOTSPOT_ENTER)
        runGlobalAction(
            service,
            AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
            "notifications",
        )
    }

    private fun runGlobalAction(
        service: AccessibilityService,
        action: Int,
        actionName: String,
    ) {
        val ok = service.performGlobalAction(action)
        DebugLog.info("accessibility action -> $actionName result=$ok")
    }

    @Volatile private var lastRecentsTriggerMs: Long = -1L

    private const val RECENTS_COOLDOWN_MS = 350L
    private const val TAP_DURATION_MS = 45L
    private const val TAP_MOVE_EPSILON_PX = 0.1f
}
