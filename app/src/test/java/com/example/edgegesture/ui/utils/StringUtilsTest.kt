package com.example.edgegesture.ui.utils

import com.example.edgegesture.AppLanguage
import com.example.edgegesture.AppLanguageManager
import com.example.edgegesture.GestureConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class StringUtilsTest {
    @After
    fun tearDown() {
        AppLanguageManager.setCurrentForTest(AppLanguage.SYSTEM)
    }

    @Test
    fun labels_returnChineseWhenZhSelected() {
        AppLanguageManager.setCurrentForTest(AppLanguage.ZH)
        assertEquals("左边缘", edgeLabel("left"))
        assertEquals("右边缘", edgeLabel("right"))
        assertEquals("custom_edge", edgeLabel("custom_edge"))

        assertEquals("双击", gestureLabel("double_click"))
        assertEquals("上划", gestureLabel("swipe_up"))
        assertEquals("custom_gesture", gestureLabel("custom_gesture"))

        assertEquals("无动作", actionLabel(GestureConfig.ACTION_NONE))
        assertEquals("单手点击屏幕", actionLabel(GestureConfig.ACTION_ONE_HAND_TAP))
        assertEquals("最近任务", actionLabel(GestureConfig.ACTION_RECENTS))
        assertEquals("custom_action", actionLabel("custom_action"))

        assertEquals("碰到就下拉", notificationShadeModeLabel(GestureConfig.NOTIFICATION_SHADE_TOUCH))
        assertEquals("松手点击下拉", notificationShadeModeLabel(GestureConfig.NOTIFICATION_SHADE_RELEASE))
        assertEquals("custom_mode", notificationShadeModeLabel("custom_mode"))
    }

    @Test
    fun labels_returnEnglishWhenEnSelected() {
        AppLanguageManager.setCurrentForTest(AppLanguage.EN)
        assertEquals("Left Edge", edgeLabel("left"))
        assertEquals("Right Edge", edgeLabel("right"))
        assertEquals("Double Tap", gestureLabel("double_click"))
        assertEquals("Swipe Up", gestureLabel("swipe_up"))
        assertEquals("No Action", actionLabel(GestureConfig.ACTION_NONE))
        assertEquals("One-Hand Tap", actionLabel(GestureConfig.ACTION_ONE_HAND_TAP))
        assertEquals("Recents", actionLabel(GestureConfig.ACTION_RECENTS))
        assertEquals("Pull on Touch", notificationShadeModeLabel(GestureConfig.NOTIFICATION_SHADE_TOUCH))
        assertEquals("Pull on Release", notificationShadeModeLabel(GestureConfig.NOTIFICATION_SHADE_RELEASE))
    }

    @Test
    fun actionValuesForGesture_matchesConfigContract() {
        assertEquals(
            listOf(GestureConfig.ACTION_NONE, GestureConfig.ACTION_ONE_HAND_TAP),
            actionValuesForGesture("swipe_up"),
        )
        assertEquals(
            listOf(GestureConfig.ACTION_NONE, GestureConfig.ACTION_RECENTS),
            actionValuesForGesture("double_click"),
        )
        assertEquals(listOf(GestureConfig.ACTION_NONE), actionValuesForGesture("unknown"))
    }
}
