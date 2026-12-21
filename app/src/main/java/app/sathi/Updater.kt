package app.sathi

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** In-app updates: asks GitHub for the newest release, downloads the APK, hands it to Android to install. */
object Updater {
    private const val API = "https://api.github.com/repos/sujitbd-tech/leo/releases/latest"

    data class Info(val tag: String, val number: Int, val url: String, val size: Long)

    @Suppress("DEPRECATION")
    fun installedNumber(c: Context): Int {
        val pi = c.packageManager.getPackageInfo(c.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
    }

    /** Returns info about a newer release, or null if we are up to date (or offline). */
    fun check(c: Context): Info? {
        val conn = URL(API).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != 200) return null
            val j = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val tag = j.getString("tag_name")
            val number = tag.substringAfterLast('.').toIntOrNull() ?: return null
            if (number <= installedNumber(c)) return null
            val assets = j.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) {
                    return Info(tag, number, a.getString("browser_download_url"), a.optLong("size", 0L))
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the APK straight into an Android install session, then asks Android to install it. */
    fun downloadAndInstall(c: Context, info: Info, onProgress: (Int) -> Unit) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(c.packageName)
        if (info.size > 0) params.setSize(info.size)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        val session = installer.openSession(id)
        try {
            val conn = URL(info.url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                if (conn.responseCode != 200) throw IllegalStateException("ডাউনলোড হয়নি (${conn.responseCode})")
                val length = if (info.size > 0) info.size else -1L
                conn.inputStream.use { input ->
                    session.openWrite("leo.apk", 0, length).use { out ->
                        val buf = ByteArray(32768)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            total += n
                            if (info.size > 0) onProgress((total * 100 / info.size).toInt())
                        }
                        session.fsync(out)
                    }
                }
            } finally {
                conn.disconnect()
            }
            val intent = Intent(c, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                c, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(pending.intentSender)
        } catch (e: Exception) {
            session.abandon()
            throw e
        } finally {
            session.close()
        }
    }
}
