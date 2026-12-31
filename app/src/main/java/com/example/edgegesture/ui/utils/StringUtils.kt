package com.example.edgegesture.ui.utils

import com.example.edgegesture.AppLanguageManager
import com.example.edgegesture.GestureConfig
import com.example.edgegesture.extractAppPackage
import com.example.edgegesture.isAppAction

fun t(
    zh: String,
    en: String,
): String {
    return if (AppLanguageManager.isChinese()) zh else en
}

fun edgeLabel(edge: String): String {
    return when (edge) {
        "left" -> t("左边缘", "Left Edge")
        "right" -> t("右边缘", "Right Edge")
        "top" -> t("上边缘", "Top Edge")
        "bottom" -> t("下边缘", "Bottom Edge")
        else -> edge
    }
}

fun gestureLabel(gesture: String): String {
    return when (gesture) {
        "click" -> t("单击", "Tap")
        "double_click" -> t("双击", "Double Tap")
        "long_press" -> t("长按", "Long Press")
        "swipe_up" -> t("上滑", "Swipe Up")
        "swipe_down" -> t("下滑", "Swipe Down")
        "swipe_in" -> t("内滑", "Swipe Inward")
        "swipe_left" -> t("左滑", "Swipe Left")
        "swipe_right" -> t("右滑", "Swipe Right")
        else -> gesture
    }
}

fun actionLabel(action: String): String {
    return when {
        action == GestureConfig.ACTION_NONE -> t("无动作", "No Action")
        action == GestureConfig.ACTION_ONE_HAND_TAP -> t("单手点击屏幕", "One-Hand Tap")
        action == GestureConfig.ACTION_PIE_MENU -> t("打开 Pie 菜单", "Open Pie Menu")
        action == GestureConfig.ACTION_SUB_GESTURE -> t("子手势（折线转向）", "Sub-Gesture (Turn)")
        action == GestureConfig.ACTION_BACK -> t("返回", "Back")
        action == GestureConfig.ACTION_HOME -> t("主屏幕", "Home")
        action == GestureConfig.ACTION_RECENTS -> t("最近任务", "Recents")
        action == GestureConfig.ACTION_LAST_APP -> t("上一个应用", "Last App")
        action == GestureConfig.ACTION_NOTIFICATIONS -> t("通知栏", "Notifications")
        action == GestureConfig.ACTION_QUICK_SETTINGS -> t("快捷设置", "Quick Settings")
        action == GestureConfig.ACTION_SCREENSHOT -> t("截屏", "Screenshot")
        action == GestureConfig.ACTION_LOCK_SCREEN -> t("锁屏", "Lock Screen")
        action == GestureConfig.ACTION_SPLIT_SCREEN -> t("分屏", "Split Screen")
        action == GestureConfig.ACTION_FREEFORM -> t("切换小窗", "Small Window")
        action == GestureConfig.ACTION_SCROLL_TO_TOP -> t("滚动到顶部", "Scroll to Top")
        action == GestureConfig.ACTION_SCROLL_TO_BOTTOM -> t("滚动到底部", "Scroll to Bottom")
        action == GestureConfig.ACTION_OPEN_AUTOMATION -> t("打开自动化", "Open Automation")
        isAppAction(action) -> {
            val pkg = extractAppPackage(action).orEmpty()
            val shortName = pkg.substringAfterLast('.').ifBlank { pkg }
            t("启动：$shortName", "Launch: $shortName")
        }
        action.startsWith(GestureConfig.ACTION_AUTOMATION_PREFIX) -> t("运行自动化", "Run Automation")
        action.startsWith(GestureConfig.ACTION_SHELL_PREFIX) -> t("执行 Shell", "Run Shell")
        else -> action
    }
}

fun zoneLabel(zone: String): String {
    return when (zone) {
        "top" -> t("上区", "Top Zone")
        "mid" -> t("中区", "Middle Zone")
        "bottom" -> t("下区", "Bottom Zone")
        else -> zone
    }
}

fun zoneLabel(
    edge: String,
    zone: String,
): String {
    if (edge == GestureConfig.EDGE_BOTTOM) {
        return when (zone) {
            "left" -> t("下左", "Bottom Left")
            "mid" -> t("下中", "Bottom Center")
            "right" -> t("下右", "Bottom Right")
            else -> zone
        }
    }
    return zoneLabel(zone)
}

fun pointerDwellModeLabel(mode: String): String {
    return when (mode) {
        GestureConfig.POINTER_DWELL_OFF -> t("关闭", "Off")
        GestureConfig.POINTER_DWELL_LONG_PRESS -> t("停顿长按", "Dwell Long Press")
        GestureConfig.POINTER_DWELL_LONG_PRESS_DRAG -> t("停顿长按并拖动", "Dwell Long Press & Drag")
        else -> mode
    }
}

fun notificationShadeModeLabel(mode: String): String {
    return when (mode) {
        GestureConfig.NOTIFICATION_SHADE_TOUCH -> t("碰到就下拉", "Pull on Touch")
        GestureConfig.NOTIFICATION_SHADE_RELEASE -> t("松手点击下拉", "Pull on Release")
        else -> mode
    }
}

fun actionValuesForGesture(gesture: String): List<String> {
    return GestureConfig.actionValuesForGesture(gesture)
}
