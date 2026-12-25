package com.example.edgegesture.automation

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import com.example.edgegesture.SavedConfigProvider
import com.example.edgegesture.ui.utils.t
import org.json.JSONObject

object AutomationBridge {
    const val DESCRIPTOR = "com.example.edgegesture.automation.v1"
    const val TRANSACTION = IBinder.FIRST_CALL_TRANSACTION
    const val APP = "com.example.edgegesture"
    val uri: Uri get() = Uri.parse("content://${SavedConfigProvider.AUTHORITY}")

    // Held only by the app process; system_server republishes this after app restarts.
    @Volatile var engine: IBinder? = null

    fun provider(
        context: Context,
        method: String,
        json: JSONObject? = null,
        binder: IBinder? = null,
    ): Bundle {
        val extras =
            Bundle().apply {
                json?.let { putString("json", it.toString()) }
                binder?.let { putBinder("engine", it) }
            }
        return context.contentResolver.call(uri, method, null, extras)
            ?: error(t("自动化服务暂不可用", "Automation service unavailable"))
    }

    fun command(
        context: Context,
        command: String,
        id: String = "",
    ): JSONObject {
        val engine =
            provider(context, "auto_engine").getBinder("engine")
                ?: error(t("请在 LSPosed 启用模块并重启手机", "Enable the module in LSPosed and reboot"))
        val request = Parcel.obtain()
        val response = Parcel.obtain()
        try {
            request.writeInterfaceToken(DESCRIPTOR)
            request.writeString(command)
            request.writeString(id)
            check(engine.transact(TRANSACTION, request, response, 0)) {
                t("自动化服务版本不匹配，请重启手机", "Automation service version mismatch; reboot device")
            }
            response.readException()
            val result = JSONObject(response.readString() ?: "{}")
            if (result.has("error")) error(result.getString("error"))
            return result
        } finally {
            request.recycle()
            response.recycle()
        }
    }
}
