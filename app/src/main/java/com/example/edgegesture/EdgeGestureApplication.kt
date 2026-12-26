package com.example.edgegesture

import android.app.Application
import com.example.edgegesture.logging.AppLogger

class EdgeGestureApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLogger.initApp(this)
        CrashReporter.install(this)
    }
}
