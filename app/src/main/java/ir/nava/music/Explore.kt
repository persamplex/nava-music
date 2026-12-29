package ir.nava.music

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Suggestion(val track: Track, val reason: String, val score: Double)

object Explore {
    internal fun search(term: String, limit: Int = 25, metadataOnly: Boolean = false, artistsOnly: Boolean = false): List<Track> {
        val entity = if (artistsOnly) "musicArtist" else "song"
        val url = "https://itunes.apple.com/search?media=music&entity=$entity&limit=$limit&term=" +
            URLEncoder.encode(term, "UTF-8")
        LookupPacer.apple.acquire(!metadataOnly)
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 12000; conn.readTimeout = 12000
        conn.setRequestProperty("User-Agent", "Nava/1.9")
        val text = try {
            if (conn.responseCode == 429) LookupPacer.apple.throttle(conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L)
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
        val results = JSONObject(text).optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<Track>()
        for (i in 0 until results.length()) {
            val r = results.getJSONObject(i)
            val preview = r.optString("previewUrl"); if (!metadataOnly && preview.isBlank()) continue
            out.add(Track(
                id = r.optLong("trackId"), title = r.optString("trackName", "نامشخص"),
                artist = KB.cleanArtist(r.optString("artistName", "نامشخص")),
                album = r.optString("collectionName", ""), durationMs = r.optLong("trackTimeMillis", 30000),
                dateAddedSec = 0, dateModifiedSec = 0, albumId = 0, uri = preview, isPreview = true,
                artworkUrl = r.optString("artworkUrl100").replace("100x100", "600x600"),
                catalogGenre = r.optString("primaryGenreName")
            ))
        }
        return out
    }

    fun fetch(profile: Profile, known: List<Track>, signals: Signals, partial: (List<Suggestion>) -> Unit = {}): List<Suggestion> {
        val terms = linkedSetOf<String>()
        profile.artists.take(3).forEach { terms.add(it.first) }
        profile.genres.firstOrNull()?.let { KB.similarArtists(it.first).take(6).forEach { a -> terms.add(a) } }
        if (terms.isEmpty()) terms.addAll(listOf("Persian rap", "Amin Tijay", "Mohsen Chavoshi"))
        val library = KnownSongs(known)
        val topGenre = profile.genres.firstOrNull()?.first
        val topMood = profile.moods.firstOrNull()?.first
        val topStyle = profile.styles.firstOrNull()?.first
        val seen = mutableSetOf<String>(); val out = mutableListOf<Suggestion>()
        for (term in terms.take(10)) {
            val found = try { search(term) } catch (e: Exception) { emptyList() }
            for (t in found) {
                val k = "${t.artist.lowercase()}|${t.title.lowercase()}"
                if (library.contains(t) || k in seen || signals.isDismissed(t.key)) continue
                seen.add(k)
                val tags = t.tags
                var score = 0.0
                if (tags.genre == topGenre) score += 3
                if (topMood != null && topMood in tags.moods) score += 2
                if (topStyle != null && topStyle in tags.styles) score += 1
                if (profile.artists.any { it.first.equals(t.artist, true) }) score += 2.5
                val reason = buildString {
                    append("چون ")
                    append(topGenre ?: tags.genre)
                    if (topMood != null) append("ِ $topMood")
                    if (topStyle != null) append(" و $topStyle")
                    append(" گوش می‌دی")
                }
                out.add(Suggestion(t, reason, score))
            }
            if (out.isNotEmpty()) partial(rank(out))
            if (out.size >= 45 && out.distinctBy { it.track.artist }.size >= 12) break
        }
        return rank(out)
    }
    private fun rank(out: List<Suggestion>): List<Suggestion> {
        // تنوع: حداکثر ۲ آهنگ از هر خواننده در دور اول، سقف کلی ۳، و هیچ دو آهنگ هم‌خواننده پشت سر هم
        val sorted = out.sortedByDescending { it.score }
        val byArtist = sorted.groupBy { it.track.artist.lowercase() }
            .mapValues { ArrayDeque(it.value) }
        val picked = mutableListOf<Suggestion>()
        val counts = mutableMapOf<String, Int>()
        var progressed = true
        while (picked.size < 30 && progressed) {
            progressed = false
            val order = byArtist.entries
                .filter { it.value.isNotEmpty() && (counts[it.key] ?: 0) < 3 }
                .sortedByDescending { it.value.first().score }
            for ((artist, queue) in order) {
                if (picked.size >= 30) break
                if (picked.lastOrNull()?.track?.artist?.lowercase() == artist && order.size > 1) continue
                // دور اول سقف ۲، بعد از یک چرخش کامل سقف ۳
                val cap = if (picked.size < 16) 2 else 3
                if ((counts[artist] ?: 0) >= cap) continue
                picked.add(queue.removeFirst())
                counts[artist] = (counts[artist] ?: 0) + 1
                progressed = true
            }
        }
        return picked
    }
}
