package com.example.edgegesture

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Supported in-app languages. Pure Kotlin (no Compose) so it is safe in system_server,
 * AccessibilityService, and JVM unit tests.
 */
enum class AppLanguage(val tag: String) {
    SYSTEM("system"),
    ZH("zh"),
    EN("en"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            val normalized = tag?.trim() ?: return SYSTEM
            return entries.firstOrNull { it.tag.equals(normalized, ignoreCase = true) } ?: SYSTEM
        }
    }
}

object AppLanguageManager {
    private const val KEY_APP_LANGUAGE = "app_language"

    @Volatile
    var current: AppLanguage = AppLanguage.SYSTEM
        private set

    fun isChinese(): Boolean =
        when (current) {
            AppLanguage.ZH -> true
            AppLanguage.EN -> false
            AppLanguage.SYSTEM -> Locale.getDefault().language.lowercase(Locale.ROOT) == "zh"
        }

    fun sync(context: Context): AppLanguage {
        val resolved =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val locales =
                    runCatching {
                        context.getSystemService(LocaleManager::class.java)?.applicationLocales
                    }.getOrNull()
                if (locales != null && !locales.isEmpty) {
                    val primary = locales[0]?.language?.lowercase(Locale.ROOT).orEmpty()
                    if (primary == "zh") AppLanguage.ZH else AppLanguage.EN
                } else {
                    AppLanguage.SYSTEM
                }
            } else {
                val prefs = context.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                AppLanguage.fromTag(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.tag))
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                context.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_APP_LANGUAGE, resolved.tag)
                    .apply()
            }
        }
        current = resolved
        return resolved
    }

    fun apply(
        context: Context,
        language: AppLanguage,
    ) {
        current = language
        runCatching {
            context.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, language.tag)
                .apply()
        }
        runCatching {
            context.createDeviceProtectedStorageContext()
                .getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_APP_LANGUAGE, language.tag)
                .apply()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val localeList =
                    when (language) {
                        AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
                        AppLanguage.ZH -> LocaleList.forLanguageTags("zh-CN")
                        AppLanguage.EN -> LocaleList.forLanguageTags("en")
                    }
                context.getSystemService(LocaleManager::class.java)?.applicationLocales = localeList
            }
        }
    }

    internal fun setCurrentForTest(language: AppLanguage) {
        current = language
    }
}
