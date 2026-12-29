package ir.nava.music

import android.content.Context
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Profile sync without signup: identity is a SHA-256 hash of the Android ID
 * (never the raw id/IMEI) plus a random secret generated and kept on-device.
 * Syncs profile name, taste summary, likes/dislikes and settings.
 * Privacy: no file paths/URIs, no photo, no audio.
 */
object Sync {
    private const val BASE = "https://hello.saow.dpdns.org/nava/api/v1"
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var running = false
    @Volatile var lastResult: String = ""

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("nava_sync", Context.MODE_PRIVATE)
    fun enabled(ctx: Context) = prefs(ctx).getBoolean("enabled", true)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("enabled", on).apply()

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun deviceHash(ctx: Context): String {
        val raw = try {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (e: Exception) { null }
        val seed = if (!raw.isNullOrBlank()) "nava-device:$raw" else {
            val p = prefs(ctx); var id = p.getString("fallbackId", null)
            if (id.isNullOrBlank()) {
                val b = ByteArray(16); SecureRandom().nextBytes(b); id = hex(b)
                p.edit().putString("fallbackId", id).apply()
            }
            "nava-device:$id"
        }
        return hex(MessageDigest.getInstance("SHA-256").digest(seed.toByteArray()))
    }
    private fun secret(ctx: Context): String {
        val p = prefs(ctx); var s = p.getString("secret", null)
        if (s.isNullOrBlank()) {
            val b = ByteArray(32); SecureRandom().nextBytes(b); s = hex(b)
            p.edit().putString("secret", s).apply()
        }
        return s
    }

    private fun request(ctx: Context, method: String, path: String, body: JSONObject?): JSONObject? {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 8000; conn.readTimeout = 8000
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("X-Device-Id", deviceHash(ctx))
            conn.setRequestProperty("X-Nava-Secret", secret(ctx))
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (code !in 200..299 && code != 409) return null
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.readText().orEmpty()
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } catch (e: Exception) { return null } finally { conn.disconnect() }
    }

    fun pointsRequest(ctx: Context, method: String, path: String, body: JSONObject?): JSONObject? {
        request(ctx, "POST", "/register", JSONObject()
            .put("deviceId", deviceHash(ctx)).put("secret", secret(ctx)))
        return request(ctx, method, path, body)
    }

    /** Pull newer server sections, then push local state. Safe offline. */
    fun syncAsync(ctx: Context, tracks: List<Track>, signals: Signals, onDone: () -> Unit = {}) {
        val app = ctx.applicationContext
        if (!enabled(app) || running) return
        running = true
        io.execute {
            try {
                request(app, "POST", "/register", JSONObject()
                    .put("deviceId", deviceHash(app)).put("secret", secret(app)))
                val remote = request(app, "GET", "/sync", null)
                val profilePrefs = app.getSharedPreferences("nava_profile", Context.MODE_PRIVATE)
                val localUpdated = prefs(app).getLong("localUpdatedAt", 0L)
                val sections = remote?.optJSONObject("sections")
                if (sections != null) {
                    val rp = sections.optJSONObject("profile")
                    if (rp != null && rp.optLong("updatedAt") > localUpdated) {
                        val name = rp.optJSONObject("data")?.optString("name").orEmpty()
                        if (name.isNotBlank()) profilePrefs.edit().putString("name", name).apply()
                    }
                    val rs = sections.optJSONObject("settings")
                    if (rs != null && rs.optLong("updatedAt") > localUpdated) {
                        val d = rs.optJSONObject("data")
                        if (d != null) profilePrefs.edit()
                            .putBoolean("headphonePause", d.optBoolean("headphonePause", true))
                            .putInt("coverQuality", d.optInt("coverQuality", 1).coerceIn(0, 2)).apply()
                    }
                    val rl = sections.optJSONObject("likes")
                    if (rl != null) {
                        val items = rl.optJSONObject("data")?.optJSONArray("items")
                        if (items != null) {
                            val byId = tracks.associateBy {
                                ArtistNames.primary(it.artist) + "|" + it.title.lowercase().trim() }
                            for (i in 0 until items.length()) {
                                val o = items.optJSONObject(i) ?: continue
                                val t = byId[ArtistNames.primary(o.optString("artist")) + "|" +
                                    o.optString("title").lowercase().trim()] ?: continue
                                val rating = o.optInt("rating", 0)
                                if (rating != 0 && signals.rating(t.key) == 0)
                                    signals.setRating(t.key, rating)
                            }
                        }
                    }
                }
                val now = System.currentTimeMillis()
                val prof = runCatching { recentProfile(tracks, signals) }.getOrNull()
                val likes = JSONArray()
                tracks.filter { signals.rating(it.key) != 0 }.take(300).forEach {
                    likes.put(JSONObject().put("artist", it.artist.take(80))
                        .put("title", it.title.take(120)).put("rating", signals.rating(it.key)))
                }
                fun sec(data: JSONObject) = JSONObject().put("data", data).put("updatedAt", now)
                val payload = JSONObject().put("sections", JSONObject()
                    .put("profile", sec(JSONObject()
                        .put("name", profilePrefs.getString("name", "") ?: "")))
                    .put("settings", sec(JSONObject()
                        .put("headphonePause", profilePrefs.getBoolean("headphonePause", true))
                        .put("coverQuality", profilePrefs.getInt("coverQuality", 1))
                        .put("sendLog", Telemetry.enabled())))
                    .put("likes", sec(JSONObject().put("items", likes)))
                    .put("taste", sec(if (prof != null) Telemetry.profile(prof) else JSONObject())))
                val res = request(app, "PUT", "/sync", payload)
                lastResult = if (res != null) "ok" else "offline"
                if (res != null) prefs(app).edit().putLong("localUpdatedAt", now).apply()
                Telemetry.log("profile_sync", JSONObject().put("ok", res != null)
                    .put("likes", likes.length()))
            } catch (e: Exception) {
                lastResult = "error"
            } finally {
                running = false
                onDone()
            }
        }
    }
}
