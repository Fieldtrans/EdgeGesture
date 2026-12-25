package com.example.edgegesture

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.edgegesture.ui.utils.t

class EdgeTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        AppLanguageManager.sync(this)
        val currentEnabled =
            SavedConfigBroadcaster.chooseConfigPrefs(this)
                .getBoolean(GestureConfig.KEY_ENABLED, GestureConfig.DEFAULT_ENABLED)
        val nextEnabled = !currentEnabled
        val updatedAt = System.currentTimeMillis()

        runCatching {
            getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(GestureConfig.KEY_ENABLED, nextEnabled)
                .putLong(GestureConfig.KEY_CONFIG_UPDATED_AT, updatedAt)
                .commit()
        }
        runCatching {
            createDeviceProtectedStorageContext()
                .getSharedPreferences(GestureConfig.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(GestureConfig.KEY_ENABLED, nextEnabled)
                .putLong(GestureConfig.KEY_CONFIG_UPDATED_AT, updatedAt)
                .commit()
        }

        val intent = SavedConfigBroadcaster.buildIntent(this)
        EdgeAccessibilityService.activeInstance()?.applyConfig(intent)
        runCatching { sendBroadcast(intent) }
        RuntimeGestureConfig.enabled = nextEnabled
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        AppLanguageManager.sync(this)
        val enabled =
            SavedConfigBroadcaster.chooseConfigPrefs(this)
                .getBoolean(GestureConfig.KEY_ENABLED, GestureConfig.DEFAULT_ENABLED)
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = t("边缘手势", "EdgeGesture")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (enabled) t("运行中", "Active") else t("已暂停", "Paused")
        }
        tile.updateTile()
    }
}
