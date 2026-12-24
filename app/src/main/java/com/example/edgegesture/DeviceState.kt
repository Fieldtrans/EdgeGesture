package com.example.edgegesture

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import java.lang.ref.WeakReference

object DeviceState {
    @Volatile private var cachedContextRef: WeakReference<Context>? = null

    @Volatile private var cachedPowerManager: PowerManager? = null

    @Volatile private var cachedKeyguardManager: KeyguardManager? = null

    fun canRunGestures(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        if (cachedContextRef?.get() !== appContext) {
            cachedContextRef = WeakReference(appContext)
            cachedPowerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            cachedKeyguardManager = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        }

        val power = cachedPowerManager
        if (power != null && !power.isInteractive) return false

        val keyguard = cachedKeyguardManager ?: return true
        if (keyguard.isKeyguardLocked) return false
        return runCatching { keyguard.isDeviceLocked }.getOrDefault(false).not()
    }
}
