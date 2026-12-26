package com.example.edgegesture

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.SparseArray
import android.view.Surface
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import java.lang.reflect.Method

object SceneGuard {
    private const val ANDROID_PACKAGE = "android"
    private const val SELF_PACKAGE = "com.example.edgegesture"
    private const val IME_CACHE_TTL_MS = 30_000L
    private const val IME_VISIBLE_FLAG = 0x2
    private const val SYSTEM_IME_PROBE_TTL_MS = 150L
    private const val SYSTEM_TOP_PKG_CACHE_TTL_MS = 350L
    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$")
    private val TOKEN_SPLIT_REGEX = Regex("[,\\n]+")

    private val imeCacheLock = Any()
    private val topPkgCacheLock = Any()
    private val systemImeProbeLock = Any()

    private val serviceManagerGetService: Method? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching {
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
        }.getOrNull()
    }

    @Volatile
    private var accessibilityForegroundPackage: String? = null

    @Volatile
    private var accessibilityKeyboardVisible: Boolean = false

    @Volatile
    private var systemImeHookObserved: Boolean = false

    @Volatile
    private var systemImeVisible: Boolean = false

    @Volatile
    private var cachedProbedImeVisible: Boolean = false

    @Volatile
    private var systemImeProbeUpdatedAtMs: Long = 0L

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

    fun updateAccessibilityKeyboardVisible(visible: Boolean): Boolean {
        if (accessibilityKeyboardVisible == visible) return false
        accessibilityKeyboardVisible = visible
        return true
    }

    fun detectAccessibilityImeVisible(windows: List<AccessibilityWindowInfo>?): Boolean {
        if (windows.isNullOrEmpty()) return false
        val rect = Rect()
        for (window in windows) {
            if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                window.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    return true
                }
            }
        }
        return false
    }

    internal fun isImeWindowVisVisible(vis: Int): Boolean = (vis and IME_VISIBLE_FLAG) != 0

    internal fun extractImeVisFromArgs(
        paramTypes: Array<Class<*>>,
        args: Array<Any?>,
    ): Pair<Int, Int>? {
        if (paramTypes.size < 2 || args.size < 2) return null
        val p0 = paramTypes[0]
        val p1 = paramTypes[1]
        return when {
            IBinder::class.java.isAssignableFrom(p0) && p1 == Int::class.javaPrimitiveType -> {
                val vis = args[1] as? Int ?: return null
                0 to vis
            }
            p0 == Int::class.javaPrimitiveType &&
                IBinder::class.java.isAssignableFrom(p1) &&
                paramTypes.size >= 3 &&
                args.size >= 3 &&
                paramTypes[2] == Int::class.javaPrimitiveType -> {
                val displayId = args[0] as? Int ?: return null
                val vis = args[2] as? Int ?: return null
                displayId to vis
            }
            p0 == Int::class.javaPrimitiveType && p1 == Int::class.javaPrimitiveType -> {
                val displayId = args[0] as? Int ?: return null
                val vis = args[1] as? Int ?: return null
                displayId to vis
            }
            else -> null
        }
    }

    fun updateSystemImeWindowStatus(vis: Int) {
        systemImeHookObserved = true
        systemImeVisible = isImeWindowVisVisible(vis)
    }

    fun resetSystemImeVisible() {
        systemImeVisible = false
        cachedProbedImeVisible = false
        systemImeProbeUpdatedAtMs = 0L
    }

    internal fun resetKeyboardStateForTests() {
        accessibilityKeyboardVisible = false
        systemImeHookObserved = false
        systemImeVisible = false
        cachedProbedImeVisible = false
        systemImeProbeUpdatedAtMs = 0L
    }

    fun isBlockedInAccessibility(context: Context): Boolean {
        if (RuntimeGestureConfig.pauseInLandscape && isLandscape(context)) {
            return true
        }
        if (RuntimeGestureConfig.pauseOnKeyboard && accessibilityKeyboardVisible) {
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
        if (RuntimeGestureConfig.pauseOnKeyboard && isSystemImeVisible(context)) {
            return true
        }
        val blocked = RuntimeGestureConfig.blockedPackages
        if (blocked.isEmpty()) return false
        val topPkg = getSystemTopPackage(context) ?: return false
        return topPkg in blocked
    }

    private fun isSystemImeVisible(context: Context): Boolean {
        if (systemImeHookObserved) return systemImeVisible
        return probeSystemImeVisible(context)
    }

    private fun probeSystemImeVisible(context: Context): Boolean {
        val now = SystemClock.uptimeMillis()
        if (systemImeProbeUpdatedAtMs > 0L && now - systemImeProbeUpdatedAtMs < SYSTEM_IME_PROBE_TTL_MS) {
            return cachedProbedImeVisible
        }
        synchronized(systemImeProbeLock) {
            val current = SystemClock.uptimeMillis()
            if (systemImeProbeUpdatedAtMs > 0L && current - systemImeProbeUpdatedAtMs < SYSTEM_IME_PROBE_TTL_MS) {
                return cachedProbedImeVisible
            }
            val visible = probeImeViaServiceOrManager(context)
            cachedProbedImeVisible = visible
            systemImeProbeUpdatedAtMs = current
            return visible
        }
    }

    private fun probeImeViaServiceOrManager(context: Context): Boolean {
        val immsVisible =
            runCatching {
                val binder = serviceManagerGetService?.invoke(null, "input_method") ?: return@runCatching null
                val repoField = findFieldUpHierarchy(binder.javaClass, "mUserDataRepository")
                if (repoField != null) {
                    val repo = repoField.get(binder) ?: return@runCatching false
                    val sparseField = findFieldUpHierarchy(repo.javaClass, "mUserData") ?: return@runCatching false
                    val sparse = sparseField.get(repo) as? SparseArray<*> ?: return@runCatching false
                    for (i in 0 until sparse.size()) {
                        val userData = sparse.valueAt(i) ?: continue
                        if (isImeUserDataVisible(userData)) return@runCatching true
                    }
                    return@runCatching false
                }
                isImeUserDataVisible(binder)
            }.getOrNull()
        if (immsVisible != null) return immsVisible

        return runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return@runCatching false
            val method = imm.javaClass.getMethod("getInputMethodWindowVisibleHeight")
            val height = method.invoke(imm) as? Int ?: 0
            height > 0
        }.getOrDefault(false)
    }

    private fun isImeUserDataVisible(target: Any): Boolean {
        val shown =
            runCatching {
                val field = findFieldUpHierarchy(target.javaClass, "mInputShown") ?: return@runCatching false
                field.getBoolean(target)
            }.getOrDefault(false)
        if (shown) return true
        val vis =
            runCatching {
                val field = findFieldUpHierarchy(target.javaClass, "mImeWindowVis") ?: return@runCatching 0
                field.getInt(target)
            }.getOrDefault(0)
        return isImeWindowVisVisible(vis)
    }

    private fun findFieldUpHierarchy(
        clazz: Class<*>,
        fieldName: String,
    ): java.lang.reflect.Field? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            runCatching {
                return current.getDeclaredField(fieldName).apply { isAccessible = true }
            }
            current = current.superclass
        }
        return null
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
