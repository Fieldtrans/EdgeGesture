package com.example.edgegesture

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/** Reads preferences as the app UID, including before the first unlock. */
class SavedConfigProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_READ) return null
        // ContentProvider.call does not enforce readPermission automatically.
        requireNotNull(context).enforceCallingOrSelfPermission(android.Manifest.permission.DUMP, "System config reader only")
        return SavedConfigBroadcaster.buildIntent(requireNotNull(context)).extras
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val AUTHORITY = "com.example.edgegesture.savedconfig"
        const val METHOD_READ = "read"
    }
}
