package ir.nava.music

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import android.os.Handler
import android.os.Looper

internal object SongSearch {
    private const val BASE = "https://music.saow.dpdns.org/api/v1"
    data class Song(val title: String, val filename: String, val link: String)
    enum class Outcome { OPTIONS, MISS, PARTIAL, INVALID, REJECTED, UNAVAILABLE, TIMEOUT }
    data class Result(val message: String, val songs: List<Song> = emptyList(),
                      val retry: Boolean = false, val outcome: Outcome = Outcome.UNAVAILABLE)

    fun normalize(input: String) = input.trim().replace(Regex("[\\s\\p{Z}]+"), " ")
        .map { if (it in '۰'..'۹' || it in '٠'..'٩') it.digitToInt().digitToChar() else it }
        .joinToString("")

    fun variants(title: String, artist: String): List<String> {
        val original = normalize(title)
        val name = normalize(artist).takeUnless { it == "نامشخص" }.orEmpty()
        val plain = original.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ')
            .removePrefix(if (name.isEmpty()) "" else "$name - ")
            .replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
            .replace(Regex("""(?i)\s+(?:feat(?:uring)?|ft)\.?\s+.*| +[-–—] +.*"""), "")
            .trim().ifBlank { original }
        val clean = normalize(plain.replace(Regex("""[^\p{L}\p{N}]+"""), " ")).ifEmpty { plain }
        val spaced = clean.replace(Regex("""(\p{L})(\p{N})|(\p{N})(\p{L})""")) {
            it.value.first() + " " + it.value.last()
        }
        val choices = mutableListOf(original, plain, clean, spaced)
        if (name.isNotEmpty()) choices.add("$name $spaced")
        choices.add(clean.replace(" ", ""))
        if (name.isNotEmpty()) choices.add("$spaced $name")
        return choices.map(::normalize).filter { it.codePointCount(0, it.length) in 1..150 }
            .distinctBy { it.lowercase() }.take(4)
    }

    fun parse(body: String): Result {
        val json = JSONObject(body)
        val rows = json.getJSONArray("matches")
        val songs = (0 until rows.length()).mapNotNull { i ->
            val row = rows.getJSONObject(i)
            val link = row.getString("link")
            val id = row.getString("id")
            if (!id.matches(Regex("(?:[a-zA-Z]+-)?[0-9]+"))) return@mapNotNull null
            val expected = "$BASE/item/$id"
            if (link != expected && !link.startsWith("$expected?v=")) return@mapNotNull null
            Song(row.getString("title"), row.getString("filename"), link)
        }
        return when {
            songs.isNotEmpty() -> Result("برای دانلود، نسخهٔ موردنظر را انتخاب کن",songs,outcome=Outcome.OPTIONS)
            rows.length() > 0 -> Result("لینک معتبر پیدا نشد",outcome=Outcome.INVALID)
            json.getString("status") == "partial" -> Result("جست‌وجو کامل نشد. کمی بعد دوباره تلاش کن",outcome=Outcome.PARTIAL)
            json.getString("status") == "no_confirmed_match" -> Result("برای این آهنگ لینک تأییدشده‌ای پیدا نشد",retry=true,outcome=Outcome.MISS)
            else -> Result("سرویس جست‌وجو فعلاً در دسترس نیست",outcome=Outcome.UNAVAILABLE)
        }
    }

    private fun search(q: String, deadline: LookupDeadline): Result {
        val url = URL("$BASE/search?q=" + URLEncoder.encode(q, "UTF-8"))
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = deadline.timeout(6000)
            connection.readTimeout = deadline.timeout()
            connection.instanceFollowRedirects = false
            val code = connection.responseCode
            when (code) {
                200 -> parse(deadline.body(connection))
                400 -> Result("عنوان باید بین ۱ تا ۱۵۰ نویسه باشد",outcome=Outcome.INVALID)
                429 -> Result("سرویس شلوغ است. یک دقیقه بعد دوباره تلاش کن",outcome=Outcome.UNAVAILABLE)
                else -> Result("سرویس جست‌وجو فعلاً در دسترس نیست",outcome=Outcome.UNAVAILABLE)
            }
        } finally { connection.disconnect() }
    }

    fun verified(track: Track, result: Result): Result {
        if (result.songs.isEmpty()) return result
        // Strip only explicit filename/site noise from the local title.
        // The existing exact title AND credited-artist gate is unchanged.
        val identity = track.copy(title=LocalLookupNames.cleanTitle(track.title))
        val options = result.songs.filter { ArtistNames.accepts(identity,it.filename,it.title) }.distinctBy { it.link }
        return if (options.isNotEmpty()) Result(result.message,options,outcome=Outcome.OPTIONS)
        else Result("نسخه‌ای با نام و خوانندهٔ همین آهنگ پیدا نشد",retry=true,outcome=Outcome.REJECTED)
    }

    private val foregroundWorker = Executors.newSingleThreadExecutor()
    private val activeLookup = AtomicBoolean()
    fun show(activity: Activity, track: Track) {
        val clean = LocalLookupNames.cleanTitle(track.title)
        val who = ArtistShelf.names(track.artist).firstOrNull()?.let { ArtistNames.catalogNames(it).firstOrNull() }.orEmpty()
        // Start with an explicit artist, then try the title if the first set
        // is missing or uncertain. Both attempts use the same exact verifier.
        val preferred = (if(who.isNotBlank()) listOf("$who $clean") else emptyList()) + listOf(clean)
        val queries = LookupDeadline.distinctQueries((preferred + variants(clean,track.artist))
            .filter { it.codePointCount(0,it.length) in 1..150 })
        if (queries.isEmpty() || track.title.isBlank()) {
            Toast.makeText(activity, "عنوان آهنگ برای جست‌وجو معتبر نیست", Toast.LENGTH_SHORT).show()
            return
        }
        if (!activeLookup.compareAndSet(false,true)) {
            Toast.makeText(activity,"جست‌وجوی قبلی هنوز در حال پایان است",Toast.LENGTH_SHORT).show()
            return
        }
        val loading = NavaLoadingDialog(activity).show()
        val cancelled = AtomicBoolean()
        loading.setOnDismissListener { cancelled.set(true) }
        val searchStarted = System.currentTimeMillis()
        Telemetry.log("download_search", JSONObject().put("stage", "start")
            .put("queryVariants", queries.size))
        val ui = Handler(Looper.getMainLooper())
        val uiTimeout = Runnable {
            if (loading.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                loading.dismiss()
                Telemetry.log("download_search",JSONObject().put("stage","result")
                    .put("outcome","timeout").put("durationMs",System.currentTimeMillis()-searchStarted))
                Telemetry.flush()
                Toast.makeText(activity,"زمان جست‌وجو تمام شد؛ دوباره تلاش کن",Toast.LENGTH_LONG).show()
            }
        }
        ui.postDelayed(uiTimeout,18_500)
        foregroundWorker.execute {
            var attempts = 0
            val deadline = LookupDeadline(18_000L)
            val result = LookupPacer.foregroundLookup {
                try {
                    var response = Result("جست‌وجو کامل نشد. کمی بعد دوباره تلاش کن",outcome=Outcome.PARTIAL)
                    for (query in queries) {
                        if (cancelled.get()) break
                        if (attempts > 0 && deadline.remaining() < 4000L) {
                            response = Result("جست‌وجو کامل نشد. کمی بعد دوباره تلاش کن",outcome=Outcome.PARTIAL)
                            break
                        }
                        attempts++
                        response = verified(track,search(query,deadline))
                        // A second independent query may disambiguate a rejected identity;
                        // never retry a timeout, invalid or partial result.
                        if (!response.retry || response.songs.isNotEmpty()) break
                    }
                    response
                } catch (_: java.net.SocketTimeoutException) {
                    Result("زمان جست‌وجو تمام شد؛ دوباره تلاش کن",outcome=Outcome.TIMEOUT)
                } catch (_: Exception) {
                    Result("جست‌وجو انجام نشد. اتصال اینترنت را بررسی کن",outcome=Outcome.UNAVAILABLE)
                }
            }
            activeLookup.set(false)
            activity.runOnUiThread {
                ui.removeCallbacks(uiTimeout)
                if (!loading.isShowing || activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                loading.dismiss()
                val songs = result.songs
                val outcome = when(result.outcome) {
                    Outcome.MISS -> "no_match"
                    Outcome.INVALID -> "invalid_link"
                    Outcome.REJECTED -> "identity_rejected"
                    else -> result.outcome.name.lowercase()
                }
                Telemetry.log("download_search", JSONObject().put("stage", "result")
                    .put("attempts", attempts).put("options", songs.size)
                    .put("outcome", outcome)
                    .put("durationMs", System.currentTimeMillis() - searchStarted))
                Telemetry.flush()
                when {
                    songs.isEmpty() -> Toast.makeText(activity, result.message, Toast.LENGTH_LONG).show()
                    songs.size == 1 -> {
                        Telemetry.log("download_select", JSONObject().put("options", 1).put("index", 0).put("auto", true))
                        download(activity, songs.first())
                    }
                    else -> AlertDialog.Builder(activity)
                        .setTitle("دانلود ${track.title} • ${track.artist}")
                        .setItems(songs.map { it.filename }.toTypedArray()) { _, index ->
                            Telemetry.log("download_select", JSONObject()
                                .put("options", songs.size).put("index", index).put("auto", false))
                            download(activity, songs[index])
                        }
                        .setNegativeButton("لغو") { _, _ ->
                            Telemetry.log("download_select", JSONObject()
                                .put("options", songs.size).put("index", -1).put("auto", false))
                        }.show()
                }
            }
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
                    .apply { allowScanningByMediaScanner() }
                    .setMimeType(android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast(".").lowercase()) ?: "audio/mpeg")
                    .setTitle(name)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,
                        "Nava/${System.currentTimeMillis()}-$name")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                val manager = activity.getSystemService(Activity.DOWNLOAD_SERVICE) as DownloadManager
                // Accounting gate only: exactly the existing request is enqueued
                // after a server reservation. The marker is an opaque recovery ID.
                ManagedTransferAccounting.begin(activity, enqueue = { transferId ->
                    if (activity.isFinishing || activity.isDestroyed) -1L
                    else manager.enqueue(request.setDescription(ManagedTransferAccounting.marker(transferId)))
                }) { result ->
                    activity.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        when (result) {
                            StartTransfer.QUEUED -> {
                                Telemetry.log("download_start", JSONObject().put("method", "manager").put("ok", true))
                                Toast.makeText(activity, "در صف دانلود قرار گرفت • Download/Nava", Toast.LENGTH_LONG).show()
                            }
                            StartTransfer.INSUFFICIENT ->
                                Toast.makeText(activity, "سکه کافی برای دانلود نداری", Toast.LENGTH_LONG).show()
                            StartTransfer.UNAVAILABLE ->
                                Toast.makeText(activity, "بررسی موجودی سکه ممکن نشد؛ دوباره تلاش کن", Toast.LENGTH_LONG).show()
                            StartTransfer.ENQUEUE_FAILED -> {
                                Telemetry.log("download_start", JSONObject().put("method", "manager").put("ok", false)
                                    .put("errorCategory", "enqueue_failed"))
                                Toast.makeText(activity, "شروع دانلود ممکن نشد؛ سکه آزاد می‌شود. دوباره تلاش کن", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                return true
            } catch (e: Exception) {
                Telemetry.log("download_start", JSONObject().put("method", "manager").put("ok", false)
                    .put("errorCategory", if (e is IllegalArgumentException) "bad_file_type" else "enqueue_failed"))
                Toast.makeText(activity, "شروع دانلود ممکن نشد؛ دوباره تلاش کن", Toast.LENGTH_LONG).show()
                return false
            }
        }
        // External browser transfers cannot prove a successful OS-managed
        // outcome. Fail closed rather than bypassing the reservation gate.
        Toast.makeText(activity, "دانلود قابل پیگیری در این نسخهٔ اندروید در دسترس نیست", Toast.LENGTH_LONG).show()
        return false
    }
}
