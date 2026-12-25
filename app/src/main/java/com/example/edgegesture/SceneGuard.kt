package com.example.edgegesture

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager

object SceneGuard {
    private const val ANDROID_PACKAGE = "android"
    private const val SELF_PACKAGE = "com.example.edgegesture"
    private const val IME_CACHE_TTL_MS = 30_000L
    private const val SYSTEM_TOP_PKG_CACHE_TTL_MS = 350L
    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")
    private val TOKEN_SPLIT_REGEX = Regex("[,\\n]+")

    private val imeCacheLock = Any()
    private val topPkgCacheLock = Any()

    @Volatile
    private var accessibilityForegroundPackage: String? = null

    @Volatile
    private var cachedImePackages: Set<String> = emptySet()

    @Volatile
    private var imeCacheLoaded: Boolean = false

    @Volatile
    private var imeCacheUpdatedAtMs: Long = 0L

    @Volatile
    private var cachedSystemTopPackage: String? = null

    @Volatile
    private var systemTopCacheLoaded: Boolean = false

    @Volatile
    private var systemTopCacheUpdatedAtMs: Long = 0L

    fun parseBlockedPackages(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw
            .split(TOKEN_SPLIT_REGEX)
            .asSequence()
            .map { it.trim() }
            .filter { isValidBlockedPackage(it) }
            .toSortedSet()
    }

    fun serializeBlockedPackages(packages: Set<String>): String {
        if (packages.isEmpty()) return ""
        return packages
            .asSequence()
            .map { it.trim() }
            .filter { isValidBlockedPackage(it) }
            .distinct()
            .sorted()
            .joinToString(",")
    }

    internal fun isLandscapeDisplay(
        rotation: Int,
        orientation: Int,
    ): Boolean {
        return rotation == Surface.ROTATION_90 ||
            rotation == Surface.ROTATION_270 ||
            orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    fun isLandscape(context: Context): Boolean {
        val orientation =
            runCatching { context.resources?.configuration?.orientation }
                .getOrNull() ?: Configuration.ORIENTATION_UNDEFINED
        val rotation = resolveDisplayRotation(context)
        return isLandscapeDisplay(rotation, orientation)
    }

    fun currentAccessibilityPackage(): String? = accessibilityForegroundPackage

    fun updateAccessibilityForegroundPackage(
        context: Context,
        candidate: String?,
    ): Boolean {
        val pkg = candidate?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (pkg == ANDROID_PACKAGE || pkg == SELF_PACKAGE) return false
        if (pkg in getEnabledImePackages(context)) return false
        if (pkg == accessibilityForegroundPackage) return false
        accessibilityForegroundPackage = pkg
        return true
    }

    fun isBlockedInAccessibility(context: Context): Boolean {
        if (RuntimeGestureConfig.pauseInLandscape && isLandscape(context)) {
            return true
        }
        val blocked = RuntimeGestureConfig.blockedPackages
        if (blocked.isEmpty()) return false
        val pkg = accessibilityForegroundPackage ?: return false
        return pkg in blocked
    }

    fun isBlockedInSystemServer(context: Context): Boolean {
        val pausedInLandscape = RuntimeGestureConfig.pauseInLandscape && isLandscape(context)
        if (pausedInLandscape) return true
        val blocked = RuntimeGestureConfig.blockedPackages
        if (blocked.isEmpty()) return false
        val topPkg = getSystemTopPackage(context) ?: return false
        return topPkg in blocked
    }

    private fun isValidBlockedPackage(token: String): Boolean {
        if (token.length !in 3..200) return false
        if (token == ANDROID_PACKAGE || token == SELF_PACKAGE) return false
        return PACKAGE_NAME_REGEX.matches(token)
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplayRotation(context: Context): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val api30Rotation = runCatching { context.display?.rotation }.getOrNull()
            if (api30Rotation != null) return api30Rotation
        }
        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.defaultDisplay?.rotation
        }.getOrNull() ?: Surface.ROTATION_0
    }

    private fun getEnabledImePackages(context: Context): Set<String> {
        val now = SystemClock.uptimeMillis()
        if (imeCacheLoaded && now - imeCacheUpdatedAtMs < IME_CACHE_TTL_MS) {
            return cachedImePackages
        }
        synchronized(imeCacheLock) {
            val current = SystemClock.uptimeMillis()
            if (imeCacheLoaded && current - imeCacheUpdatedAtMs < IME_CACHE_TTL_MS) {
                return cachedImePackages
            }
            val loaded =
                runCatching {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.enabledInputMethodList
                        ?.mapNotNull { it.packageName?.takeIf(String::isNotBlank) }
                        ?.toSet()
                        .orEmpty()
                }.getOrElse { cachedImePackages }
            cachedImePackages = loaded
            imeCacheUpdatedAtMs = current
            imeCacheLoaded = true
            return loaded
        }
    }

    @Suppress("DEPRECATION")
    private fun getSystemTopPackage(context: Context): String? {
        val now = SystemClock.uptimeMillis()
        if (systemTopCacheLoaded && now - systemTopCacheUpdatedAtMs < SYSTEM_TOP_PKG_CACHE_TTL_MS) {
            return cachedSystemTopPackage
        }
        synchronized(topPkgCacheLock) {
            val current = SystemClock.uptimeMillis()
            if (systemTopCacheLoaded && current - systemTopCacheUpdatedAtMs < SYSTEM_TOP_PKG_CACHE_TTL_MS) {
                return cachedSystemTopPackage
            }
            val topPkg =
                runCatching {
                    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    am?.getRunningTasks(1)
                        ?.firstOrNull()
                        ?.topActivity
                        ?.packageName
                        ?.takeIf(String::isNotBlank)
                }.getOrNull()
            cachedSystemTopPackage = topPkg
            systemTopCacheUpdatedAtMs = current
            systemTopCacheLoaded = true
            return topPkg
        }
    }
}
