package app.sathi

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

/** Lets the camera app save one photo into Leo's private cache (no extra libraries needed). */
class PhotoProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "app.sathi.photo"
        val URI: Uri = Uri.parse("content://$AUTHORITY/shot.jpg")
        val BACKUP_URI: Uri = Uri.parse("content://$AUTHORITY/leo-backup.json")
        private val allowed = setOf("shot.jpg", "leo-backup.json")
        fun file(c: android.content.Context) = File(c.cacheDir, "shot.jpg")
        fun backupFile(c: android.content.Context) = File(c.cacheDir, "leo-backup.json")
    }

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (name !in allowed) return null
        val f = File(ctx.cacheDir, name)
        if (!f.exists()) f.createNewFile()
        val m = when {
            mode.contains("w") -> ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
            else -> ParcelFileDescriptor.MODE_READ_ONLY
        }
        return ParcelFileDescriptor.open(f, m)
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String = if (uri.lastPathSegment?.endsWith(".json") == true) "application/json" else "image/jpeg"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
