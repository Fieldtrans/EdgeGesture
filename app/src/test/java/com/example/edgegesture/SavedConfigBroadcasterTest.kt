package com.example.edgegesture

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertSame
import org.junit.Test

class SavedConfigBroadcasterTest {
    @Test
    fun `direct boot uses device preferences when credential storage is locked`() {
        val context = mockk<Context>()
        val device = mockk<Context>()
        val prefs = mockk<SharedPreferences>()
        every { context.createDeviceProtectedStorageContext() } returns device
        every { device.getSharedPreferences(GestureConfig.PREFS_NAME, Context.MODE_PRIVATE) } returns prefs
        every { context.getSharedPreferences(any(), any()) } throws IllegalStateException("User locked")
        every { prefs.contains(GestureConfig.KEY_ENABLED) } returns true
        assertSame(prefs, SavedConfigBroadcaster.chooseConfigPrefs(context))
    }

    @Test
    fun `newer device config wins over stale credential config`() {
        val context = mockk<Context>()
        val device = mockk<Context>()
        val devicePrefs = mockk<SharedPreferences>()
        val credentialPrefs = mockk<SharedPreferences>()
        every { context.createDeviceProtectedStorageContext() } returns device
        every { device.getSharedPreferences(any(), any()) } returns devicePrefs
        every { context.getSharedPreferences(any(), any()) } returns credentialPrefs
        every { devicePrefs.contains(GestureConfig.KEY_ENABLED) } returns true
        every { credentialPrefs.contains(GestureConfig.KEY_ENABLED) } returns true
        every { devicePrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L) } returns 200L
        every { credentialPrefs.getLong(GestureConfig.KEY_CONFIG_UPDATED_AT, 0L) } returns 100L
        assertSame(devicePrefs, SavedConfigBroadcaster.chooseConfigPrefs(context))
    }
}
