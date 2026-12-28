package ir.nava.music

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executor

internal object SongSearch {
    private const val BASE = "https://music.saow.dpdns.org/api/v1"
    data class Song(val title: String, val filename: String, val link: String)
    data class Result(val message: String, val songs: List<Song> = emptyList())

    fun normalize(input: String) = input.trim().replace(Regex("[\\s\\p{Z}]+"), " ")
        .map { if (it in '۰'..'۹' || it in '٠'..'٩') it.digitToInt().digitToChar() else it }
        .joinToString("")

    fun parse(body: String): Result {
        val json = JSONObject(body)
        val rows = json.getJSONArray("matches")
        val songs = (0 until rows.length()).mapNotNull { i ->
            val row = rows.getJSONObject(i)
            val link = row.getString("link")
            val expected = "$BASE/item/${row.getLong("id")}"
            if (link != expected && !link.startsWith("$expected?v=")) return@mapNotNull null
            Song(row.getString("title"), row.getString("filename"), link)
        }
        val message = when {
            songs.isNotEmpty() -> "برای دانلود، نسخهٔ موردنظر را انتخاب کن"
            rows.length() > 0 -> "لینک معتبر پیدا نشد"
            json.getString("status") == "partial" -> "جست‌وجو کامل نشد. کمی بعد دوباره تلاش کن"
            else -> "نتیجهٔ تأییدشده‌ای پیدا نشد. عنوان دیگری امتحان کن"
        }
        return Result(message, songs)
    }

    private fun search(q: String): Result {
        val url = URL("$BASE/search?q=" + URLEncoder.encode(q, "UTF-8"))
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10000
            connection.readTimeout = 25000
            connection.instanceFollowRedirects = false
            when (connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { parse(it.readText()) }
                400 -> Result("عنوان باید بین ۱ تا ۱۵۰ نویسه باشد")
                429 -> Result("سرویس شلوغ است. یک دقیقه بعد دوباره تلاش کن")
                else -> Result("سرویس جست‌وجو فعلاً در دسترس نیست")
            }
        } finally {
            connection.disconnect()
        }
    }

    fun show(activity: Activity, executor: Executor) {
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(pad, pad / 2, pad, 0)
        }
        val query = EditText(activity).apply {
            hint = "عنوان آهنگ"
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val submit = Button(activity).apply { text = "جست‌وجو" }
        val status = TextView(activity).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val results = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        listOf(query, submit, status, results).forEach { panel.addView(it) }
        val dialog = AlertDialog.Builder(activity).setTitle("دانلود آهنگ")
            .setView(ScrollView(activity).apply { addView(panel) })
            .setNegativeButton("بستن", null).show()
        submit.setOnClickListener {
            val q = normalize(query.text.toString())
            results.removeAllViews()
            if (q.codePointCount(0, q.length) !in 1..150) {
                status.text = "عنوان باید بین ۱ تا ۱۵۰ نویسه باشد"
                return@setOnClickListener
            }
            submit.isEnabled = false
            query.isEnabled = false
            status.text = "در حال جست‌وجو…"
            executor.execute {
                val result = try { search(q) } catch (_: Exception) {
                    Result("جست‌وجو انجام نشد. اتصال اینترنت را بررسی کن")
                }
                activity.runOnUiThread {
                    if (!dialog.isShowing || activity.isDestroyed || activity.isFinishing) return@runOnUiThread
                    submit.isEnabled = true
                    query.isEnabled = true
                    status.text = result.message
                    result.songs.forEach { song ->
                        results.addView(Button(activity).apply {
                            isAllCaps = false
                            text = "${song.title}\n${song.filename}"
                            setOnClickListener {
                                if (download(activity, song)) dialog.dismiss()
                            }
                        })
                    }
                }
            }
        }
        query.setOnEditorActionListener { _, action, _ ->
            action == EditorInfo.IME_ACTION_SEARCH && submit.isEnabled && submit.performClick()
        }
    }

    private fun download(activity: Activity, song: Song): Boolean {
        val uri = Uri.parse(song.link)
        // Android 8–9 require storage permission for public downloads.
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                val name = song.filename.substringAfterLast('/').replace('\\', '_')
                require(name.substringAfterLast('.', "").lowercase() in
                    setOf("mp3", "m4a", "aac", "ogg", "wav", "flac", "opus"))
                val request = DownloadManager.Request(uri)
                    .setTitle(name)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        "Nava/${System.currentTimeMillis()}-$name")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                val manager = activity.getSystemService(Activity.DOWNLOAD_SERVICE) as DownloadManager
                check(manager.enqueue(request) > 0)
                Toast.makeText(activity, "در صف دانلود قرار گرفت • Download/Nava", Toast.LENGTH_LONG).show()
                return true
            } catch (_: Exception) {
                // Fall back to the exact item URL if the system cannot enqueue it.
            }
        }
        return try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, uri))
            true
        } catch (_: Exception) {
            Toast.makeText(activity, "باز کردن لینک دانلود ممکن نیست", Toast.LENGTH_LONG).show()
            false
        }
    }
}
