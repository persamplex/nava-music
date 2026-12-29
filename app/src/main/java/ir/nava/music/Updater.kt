package ir.nava.music

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Serves the downloaded update APK to the system installer. */
class ApkProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "application/vnd.android.package-archive"
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val f = File(context!!.cacheDir, "updates/" + uri.lastPathSegment)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}

object Updater {
    const val VERSION_URL = "https://hello.saow.dpdns.org/nava/version.json"
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var checking = false
    @Volatile var updateRequired = false; private set
    @Volatile var remoteName = ""; private set
    @Volatile var remoteNotes = ""; private set
    private var apkUrl = ""; private var apkSha = ""
    private var lastCheckAt = 0L
    fun startUpdate(act: Activity) { if (apkUrl.isNotBlank()) download(act, apkUrl, apkSha) else check(act, true) }

    fun isNewer(remote: Int, local: Int) = remote > local
    fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { inp ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = inp.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun check(act: Activity, manual: Boolean = false, onDone: ((Boolean) -> Unit)? = null) {
        if (checking) { onDone?.invoke(updateRequired); return }
        if (!manual && System.currentTimeMillis() - lastCheckAt < 60_000) { onDone?.invoke(updateRequired); return }
        checking = true; lastCheckAt = System.currentTimeMillis()
        io.execute {
            try {
                val conn = URL(VERSION_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                conn.setRequestProperty("Cache-Control", "no-cache")
                if (conn.responseCode != 200) { act.runOnUiThread { onDone?.invoke(updateRequired) }; return@execute }
                val j = JSONObject(conn.inputStream.bufferedReader().readText())
                val remote = j.optInt("versionCode", 0)
                val local = act.packageManager.getPackageInfo(act.packageName, 0).longVersionCode.toInt()
                Telemetry.log("update_check", JSONObject().put("local", local).put("remote", remote)
                    .put("available", isNewer(remote, local)))
                updateRequired = isNewer(remote, local)
                if (!updateRequired) { act.runOnUiThread { onDone?.invoke(false)
                    if (manual) Toast.makeText(act, "نوا به‌روزه ✓", Toast.LENGTH_SHORT).show() }; return@execute }
                val name = j.optString("versionName", ""); remoteName = name
                val notes = j.optString("notesFa", ""); remoteNotes = notes
                apkUrl = j.optString("apkUrl", ""); apkSha = j.optString("sha256", "")
                if (apkUrl.isBlank()) { updateRequired = false; act.runOnUiThread { onDone?.invoke(false) }; return@execute }
                act.runOnUiThread { onDone?.invoke(true) }
                act.runOnUiThread {
                    if (act.isFinishing) return@runOnUiThread
                    AlertDialog.Builder(act)
                        .setTitle("نسخه جدید نوا آماده‌ست 🎵")
                        .setMessage("نسخه $name\n$notes\n\nدانلود خودکار انجام می‌شه؛ فقط آخرش یک بار تأیید نصب می‌زنی.")
                        .setPositiveButton("دانلود و نصب") { _, _ -> download(act, apkUrl, apkSha) }
                        .setNegativeButton("بعداً", null)
                        .show()
                }
            } catch (_: Exception) {
                // offline: never block explore on a failed check
                act.runOnUiThread { onDone?.invoke(updateRequired)
                    if (manual) Toast.makeText(act, "چک آپدیت نشد؛ اینترنت رو ببین", Toast.LENGTH_SHORT).show() }
            } finally { checking = false }
        }
    }

    private fun download(act: Activity, apkUrl: String, sha: String) {
        val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val label = TextView(act).apply { text = "در حال دانلود آپدیت…" }
        val box = android.widget.LinearLayout(act).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(60, 40, 60, 20); addView(label); addView(bar)
        }
        val dlg = AlertDialog.Builder(act).setTitle("آپدیت نوا").setView(box)
            .setCancelable(false).show()
        io.execute {
            try {
                val dir = File(act.cacheDir, "updates").apply { mkdirs() }
                val out = File(dir, "nava-update.apk")
                val conn = URL(apkUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000; conn.readTimeout = 30000
                if (conn.responseCode != 200) throw Exception("http ${conn.responseCode}")
                val total = conn.contentLengthLong
                var done = 0L
                conn.inputStream.use { inp ->
                    out.outputStream().use { os ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = inp.read(buf); if (n < 0) break
                            os.write(buf, 0, n); done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                act.runOnUiThread { bar.progress = pct; label.text = "در حال دانلود آپدیت… ٪$pct" }
                            }
                        }
                    }
                }
                if (sha.isNotBlank() && !sha256(out).equals(sha, true))
                    throw Exception("sha mismatch")
                act.runOnUiThread { dlg.dismiss(); install(act, out) }
            } catch (e: Exception) {
                act.runOnUiThread {
                    dlg.dismiss()
                    Toast.makeText(act, "دانلود آپدیت نشد؛ اینترنت رو چک کن و دوباره اپ رو باز کن", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun install(act: Activity, apk: File) {
        if (Build.VERSION.SDK_INT >= 26 && !act.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(act)
                .setTitle("اجازه نصب")
                .setMessage("برای آپدیت خودکار، یک بار به نوا اجازه نصب بده؛ بعدش آپدیت‌ها داخل خود اپ انجام می‌شن.")
                .setPositiveButton("رفتن به تنظیمات") { _, _ ->
                    act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + act.packageName)))
                }
                .setNegativeButton("بعداً", null).show()
            return
        }
        val uri = Uri.parse("content://ir.nava.music.files/" + apk.name)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        act.startActivity(intent)
    }
}
