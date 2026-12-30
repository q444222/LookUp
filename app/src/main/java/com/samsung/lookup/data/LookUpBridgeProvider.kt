package com.samsung.lookup.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle

class LookUpBridgeProvider : ContentProvider() {

    companion object {
        val AUTHORITY_URI: Uri = Uri.parse("content://com.samsung.lookup.bridge")
        const val METHOD_GET_CONFIG = "get_config"
        const val METHOD_REPORT_RECT = "report_rect"
        const val METHOD_CONSUME_RECT = "consume_rect"

        @Volatile
        private var lastSelectionRect: Rect? = null

        @Volatile
        private var lastRectTimestamp: Long = 0L
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        return when (method) {
            METHOD_GET_CONFIG -> LookUpPrefs.load(ctx).toBundle()
            METHOD_REPORT_RECT -> {
                if (extras != null) {
                    lastSelectionRect = Rect(
                        extras.getInt("left", 0),
                        extras.getInt("top", 0),
                        extras.getInt("right", 0),
                        extras.getInt("bottom", 0)
                    )
                    lastRectTimestamp = System.currentTimeMillis()
                }
                Bundle()
            }
            METHOD_CONSUME_RECT -> {
                val rect = lastSelectionRect
                val age = System.currentTimeMillis() - lastRectTimestamp
                lastSelectionRect = null
                if (rect != null && age < 5000L) {
                    Bundle().apply {
                        putInt("left", rect.left)
                        putInt("top", rect.top)
                        putInt("right", rect.right)
                        putInt("bottom", rect.bottom)
                    }
                } else {
                    Bundle()
                }
            }
            else -> null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
