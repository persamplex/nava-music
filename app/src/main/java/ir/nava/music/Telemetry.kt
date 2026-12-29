package ir.nava.music

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/**
 * Live diagnostics for improving Nava. Privacy: no file paths/URIs, no device
 * identifiers (only a random install id), no audio content. Only aggregate
 * taste/explore behaviour and errors. User can turn it off in the library chips.
 */
object Telemetry {
    private const val URL_LOGS = "https://hello.saow.dpdns.org/nava/logs"
    private const val MAX_QUEUE = 200
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var app: Context? = null
    @Volatile private var flushing = false

    fun init(ctx: Context) {
        if (app != null) return
        app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            log("crash", JSONObject()
                .put("error", error.javaClass.simpleName)
                .put("message", (error.message ?: "").take(200))
                .put("where", error.stackTrace.firstOrNull { it.className.startsWith("ir.nava") }
                    ?.let { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } ?: ""))
            flush()
            prev?.uncaughtException(thread, error)
        }
    }

    private fun prefs() = app?.getSharedPreferences("nava_telemetry", Context.MODE_PRIVATE)
    fun enabled(): Boolean = prefs()?.getBoolean("enabled", true) ?: false
    fun setEnabled(on: Boolean) {
        prefs()?.edit()?.putBoolean("enabled", on)?.apply()
        if (!on) prefs()?.edit()?.remove("queue")?.apply()
    }
    private fun installId(): String {
        val p = prefs() ?: return "unknown"
        var id = p.getString("installId", null)
        if (id.isNullOrBlank()) {
            id = UUID.randomUUID().toString()
            p.edit().putString("installId", id).apply()
        }
        return id
    }

    fun log(type: String, fields: JSONObject = JSONObject()) {
        val ctx = app ?: return
        if (!enabled()) return
        io.execute {
            try {
                val p = ctx.getSharedPreferences("nava_telemetry", Context.MODE_PRIVATE)
                val queue = try { JSONArray(p.getString("queue", "[]")) } catch (e: Exception) { JSONArray() }
                val event = JSONObject(fields.toString())
                    .put("type", type).put("ts", System.currentTimeMillis())
                queue.put(event)
                while (queue.length() > MAX_QUEUE) queue.remove(0)
                p.edit().putString("queue", queue.toString()).apply()
                if (queue.length() >= 10) flushLocked(ctx)
            } catch (e: Exception) { /* diagnostics must never break the app */ }
        }
    }

    fun flush() {
        val ctx = app ?: return
        if (!enabled()) return
        io.execute { flushLocked(ctx) }
    }

    private fun flushLocked(ctx: Context) {
        if (flushing) return
        flushing = true
        try {
            val p = ctx.getSharedPreferences("nava_telemetry", Context.MODE_PRIVATE)
            val queue = try { JSONArray(p.getString("queue", "[]")) } catch (e: Exception) { JSONArray() }
            if (queue.length() == 0) return
            val batch = JSONArray()
            for (i in 0 until minOf(50, queue.length())) batch.put(queue.get(i))
            val version = try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            } catch (e: Exception) { "?" }
            val body = JSONObject()
                .put("installId", installId())
                .put("appVersion", version)
                .put("sentAt", System.currentTimeMillis())
                .put("events", batch)
            val conn = URL(URL_LOGS).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 8000; conn.readTimeout = 8000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("X-Nava-Log", "1")
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) {
                val rest = JSONArray()
                for (i in batch.length() until queue.length()) rest.put(queue.get(i))
                p.edit().putString("queue", rest.toString()).apply()
            }
            conn.disconnect()
        } catch (e: Exception) {
            // offline: queue stays for next flush
        } finally { flushing = false }
    }

    /** Safe track fields: names/tags only, never uri/path. */
    fun track(t: Track): JSONObject = JSONObject()
        .put("title", t.title.take(120)).put("artist", t.artist.take(80))
        .put("genre", t.tags.genre)
        .put("moods", JSONArray(t.tags.moods)).put("styles", JSONArray(t.tags.styles))
        .put("preview", t.isPreview)

    fun shares(pairs: List<Pair<String, Double>>, limit: Int = 8): JSONArray {
        val total = pairs.sumOf { it.second }
        val out = JSONArray()
        if (total <= 0) return out
        pairs.take(limit).forEach {
            out.put(JSONObject().put("name", it.first)
                .put("pct", Math.round(it.second / total * 1000) / 10.0))
        }
        return out
    }

    fun profile(p: Profile): JSONObject = JSONObject()
        .put("genres", shares(p.genres)).put("moods", shares(p.moods))
        .put("styles", shares(p.styles)).put("artists", shares(p.artists, 10))

    /** Taste snapshot + where the taste came from (source breakdown). */
    fun profileWithSources(p: Profile, tracks: List<Track>, signals: Signals): JSONObject {
        val stats = signals.sourceStats(tracks)
        val dl = signals.downloaded()
        return profile(p)
            .put("sources", shares(stats.entries.map { it.key to it.value }, 10))
            .put("sourceCounts", JSONObject()
                .put("libraryTracks", tracks.size)
                .put("liked", tracks.count { signals.rating(it.key) > 0 })
                .put("disliked", tracks.count { signals.rating(it.key) < 0 })
                .put("downloads", dl.size))
            .put("downloadTaste", JSONObject()
                .put("genres", shares(dl.groupingBy { it.genre }.eachCount()
                    .entries.map { it.key to it.value.toDouble() }.sortedByDescending { it.second }, 8))
                .put("artists", shares(dl.groupingBy { ArtistNames.primary(it.artist) }.eachCount()
                    .entries.map { it.key to it.value.toDouble() }.sortedByDescending { it.second }, 8))
                .put("moods", shares(dl.flatMap { it.moods }.groupingBy { it }.eachCount()
                    .entries.map { it.key to it.value.toDouble() }.sortedByDescending { it.second }, 8)))
    }
}
