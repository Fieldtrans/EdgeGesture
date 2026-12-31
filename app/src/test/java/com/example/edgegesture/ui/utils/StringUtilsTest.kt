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
        assertEquals("长按", gestureLabel("long_press"))
        assertEquals("上滑", gestureLabel("swipe_up"))
        assertEquals("下滑", gestureLabel("swipe_down"))
        assertEquals("内滑", gestureLabel("swipe_in"))
        assertEquals("左滑", gestureLabel("swipe_left"))
        assertEquals("右滑", gestureLabel("swipe_right"))
        assertEquals("custom_gesture", gestureLabel("custom_gesture"))

        assertEquals("无动作", actionLabel(GestureConfig.ACTION_NONE))
        assertEquals("单手点击屏幕", actionLabel(GestureConfig.ACTION_ONE_HAND_TAP))
        assertEquals("返回", actionLabel(GestureConfig.ACTION_BACK))
        assertEquals("主屏幕", actionLabel(GestureConfig.ACTION_HOME))
        assertEquals("最近任务", actionLabel(GestureConfig.ACTION_RECENTS))
        assertEquals("上一个应用", actionLabel(GestureConfig.ACTION_LAST_APP))
        assertEquals("通知栏", actionLabel(GestureConfig.ACTION_NOTIFICATIONS))
        assertEquals("快捷设置", actionLabel(GestureConfig.ACTION_QUICK_SETTINGS))
        assertEquals("截屏", actionLabel(GestureConfig.ACTION_SCREENSHOT))
        assertEquals("锁屏", actionLabel(GestureConfig.ACTION_LOCK_SCREEN))
        assertEquals("分屏", actionLabel(GestureConfig.ACTION_SPLIT_SCREEN))
        assertEquals("切换小窗", actionLabel(GestureConfig.ACTION_FREEFORM))
        assertEquals("滚动到顶部", actionLabel(GestureConfig.ACTION_SCROLL_TO_TOP))
        assertEquals("滚动到底部", actionLabel(GestureConfig.ACTION_SCROLL_TO_BOTTOM))
        assertEquals("打开自动化", actionLabel(GestureConfig.ACTION_OPEN_AUTOMATION))
        assertEquals("运行自动化", actionLabel("automation:task_1"))
        assertEquals("custom_action", actionLabel("custom_action"))

        assertEquals("上区", zoneLabel("top"))
        assertEquals("中区", zoneLabel("mid"))
        assertEquals("下区", zoneLabel("bottom"))
        assertEquals("other_zone", zoneLabel("other_zone"))
        assertEquals("下左", zoneLabel(GestureConfig.EDGE_BOTTOM, "left"))
        assertEquals("下中", zoneLabel(GestureConfig.EDGE_BOTTOM, "mid"))
        assertEquals("下右", zoneLabel(GestureConfig.EDGE_BOTTOM, "right"))
        assertEquals("上区", zoneLabel(GestureConfig.EDGE_LEFT, "top"))

        assertEquals("关闭", pointerDwellModeLabel(GestureConfig.POINTER_DWELL_OFF))
        assertEquals("停顿长按", pointerDwellModeLabel(GestureConfig.POINTER_DWELL_LONG_PRESS))
        assertEquals("停顿长按并拖动", pointerDwellModeLabel(GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG))
        assertEquals("other_mode", pointerDwellModeLabel("other_mode"))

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
        assertEquals("Long Press", gestureLabel("long_press"))
        assertEquals("Swipe Up", gestureLabel("swipe_up"))
        assertEquals("Swipe Down", gestureLabel("swipe_down"))
        assertEquals("Swipe Inward", gestureLabel("swipe_in"))
        assertEquals("Swipe Left", gestureLabel("swipe_left"))
        assertEquals("Swipe Right", gestureLabel("swipe_right"))
        assertEquals("No Action", actionLabel(GestureConfig.ACTION_NONE))
        assertEquals("One-Hand Tap", actionLabel(GestureConfig.ACTION_ONE_HAND_TAP))
        assertEquals("Back", actionLabel(GestureConfig.ACTION_BACK))
        assertEquals("Home", actionLabel(GestureConfig.ACTION_HOME))
        assertEquals("Recents", actionLabel(GestureConfig.ACTION_RECENTS))
        assertEquals("Last App", actionLabel(GestureConfig.ACTION_LAST_APP))
        assertEquals("Notifications", actionLabel(GestureConfig.ACTION_NOTIFICATIONS))
        assertEquals("Quick Settings", actionLabel(GestureConfig.ACTION_QUICK_SETTINGS))
        assertEquals("Screenshot", actionLabel(GestureConfig.ACTION_SCREENSHOT))
        assertEquals("Lock Screen", actionLabel(GestureConfig.ACTION_LOCK_SCREEN))
        assertEquals("Split Screen", actionLabel(GestureConfig.ACTION_SPLIT_SCREEN))
        assertEquals("Small Window", actionLabel(GestureConfig.ACTION_FREEFORM))
        assertEquals("Scroll to Top", actionLabel(GestureConfig.ACTION_SCROLL_TO_TOP))
        assertEquals("Scroll to Bottom", actionLabel(GestureConfig.ACTION_SCROLL_TO_BOTTOM))
        assertEquals("Open Automation", actionLabel(GestureConfig.ACTION_OPEN_AUTOMATION))
        assertEquals("Open Pie Menu", actionLabel(GestureConfig.ACTION_PIE_MENU))
        assertEquals("Sub-Gesture (Turn)", actionLabel(GestureConfig.ACTION_SUB_GESTURE))
        assertEquals("Run Automation", actionLabel("automation:task_1"))
        assertEquals("Top Zone", zoneLabel("top"))
        assertEquals("Middle Zone", zoneLabel("mid"))
        assertEquals("Bottom Zone", zoneLabel("bottom"))
        assertEquals("Bottom Left", zoneLabel(GestureConfig.EDGE_BOTTOM, "left"))
        assertEquals("Bottom Center", zoneLabel(GestureConfig.EDGE_BOTTOM, "mid"))
        assertEquals("Bottom Right", zoneLabel(GestureConfig.EDGE_BOTTOM, "right"))
        assertEquals("Top Zone", zoneLabel(GestureConfig.EDGE_RIGHT, "top"))
        assertEquals("Off", pointerDwellModeLabel(GestureConfig.POINTER_DWELL_OFF))
        assertEquals("Dwell Long Press", pointerDwellModeLabel(GestureConfig.POINTER_DWELL_LONG_PRESS))
        assertEquals("Dwell Long Press & Drag", pointerDwellModeLabel(GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG))
        assertEquals("Pull on Touch", notificationShadeModeLabel(GestureConfig.NOTIFICATION_SHADE_TOUCH))
        assertEquals("Pull on Release", notificationShadeModeLabel(GestureConfig.NOTIFICATION_SHADE_RELEASE))
    }

    @Test
    fun actionValuesForGesture_matchesConfigContract() {
        assertEquals(GestureConfig.actionValues, actionValuesForGesture("swipe_up"))
        assertEquals(GestureConfig.actionValues, actionValuesForGesture("swipe_down"))
        assertEquals(GestureConfig.actionValues, actionValuesForGesture("swipe_in"))
        assertEquals(GestureConfig.actionValues, actionValuesForGesture("long_press"))
        assertEquals(
            GestureConfig.actionValues.filter {
                it != GestureConfig.ACTION_ONE_HAND_TAP &&
                    it != GestureConfig.ACTION_SUB_GESTURE
            },
            actionValuesForGesture("double_click"),
        )
        assertEquals(listOf(GestureConfig.ACTION_NONE), actionValuesForGesture("unknown"))
    }
}
