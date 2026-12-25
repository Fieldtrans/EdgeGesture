package com.example.edgegesture

import com.example.edgegesture.ui.utils.t
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun tearDown() {
        AppLanguageManager.setCurrentForTest(AppLanguage.SYSTEM)
        Locale.setDefault(originalLocale)
    }

    @Test
    fun fromTag_resolvesSupportedTagsAndDefaultsToSystem() {
        assertEquals(AppLanguage.ZH, AppLanguage.fromTag("zh"))
        assertEquals(AppLanguage.ZH, AppLanguage.fromTag("ZH"))
        assertEquals(AppLanguage.ZH, AppLanguage.fromTag("  zh  "))
        assertEquals(AppLanguage.EN, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.EN, AppLanguage.fromTag("EN"))
        assertEquals(AppLanguage.EN, AppLanguage.fromTag(" en "))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("system"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("   "))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("fr"))
    }

    @Test
    fun isChineseAndT_respectExplicitOverride() {
        Locale.setDefault(Locale.US)
        AppLanguageManager.setCurrentForTest(AppLanguage.ZH)
        assertTrue(AppLanguageManager.isChinese())
        assertEquals("中文", t("中文", "English"))

        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        AppLanguageManager.setCurrentForTest(AppLanguage.EN)
        assertFalse(AppLanguageManager.isChinese())
        assertEquals("English", t("中文", "English"))
    }

    @Test
    fun isChineseAndT_followSystemLocaleWhenSystemSelected() {
        AppLanguageManager.setCurrentForTest(AppLanguage.SYSTEM)

        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        assertTrue(AppLanguageManager.isChinese())
        assertEquals("中文", t("中文", "English"))

        Locale.setDefault(Locale.US)
        assertFalse(AppLanguageManager.isChinese())
        assertEquals("English", t("中文", "English"))
    }
}
