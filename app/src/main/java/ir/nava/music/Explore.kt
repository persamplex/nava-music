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
        conn.setRequestProperty("User-Agent", "Nava/2.3")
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

    private val seeds = mapOf(
        "رپ" to "hip hop|rap|Kendrick Lamar|Drake|Eminem|Travis Scott",
        "پاپ" to "pop|Taylor Swift|Adele|Billie Eilish|Dua Lipa",
        "راک" to "rock|Radiohead|Nirvana|Queen|Arctic Monkeys",
        "راک فارسی" to "Kiosk|O-Hum|Radio Tehran|Kaveh Afagh",
        "الکترونیک" to "electronic|house|Daft Punk|Avicii|Alan Walker|Skrillex",
        "متال" to "metal|Metallica|Slipknot|Iron Maiden",
        "جاز" to "jazz|Miles Davis|John Coltrane",
        "بلوز" to "blues|B.B. King|Muddy Waters",
        "کلاسیک" to "classical|Mozart|Bach|Chopin",
        "آر اند بی" to "R&B|SZA|Frank Ocean",
        "کی‌پاپ" to "k-pop|BLACKPINK|BTS",
        "موسیقی فیلم" to "soundtrack|Hans Zimmer|Ennio Morricone",
        "لاتین" to "latin|reggaeton", "رگی" to "reggae|Bob Marley",
        "لوفای" to "lofi|lo-fi beats", "کانتری" to "country|Johnny Cash",
        "بی‌کلام" to "instrumental|piano", "محلی" to "folk|traditional folk"
    )

    fun persianDominant(profile: Profile): Boolean {
        val total = profile.genres.sumOf { it.second }; if (total <= 0) return true
        val fa = profile.genres.filter { it.first.endsWith("فارسی") || it.first == "سنتی" }.sumOf { it.second }
        return fa / total >= 0.55
    }
    fun terms(profile: Profile, genre: String): List<String> {
        val fa = persianDominant(profile)
        fun localize(g: String) = if (fa) when (g) {
            "رپ" -> "رپ فارسی"; "پاپ" -> "پاپ فارسی"; "راک" -> "راک فارسی"; else -> g
        } else g
        val styles = if (genre.isNotEmpty()) listOf(genre) else
            profile.genres.take(3).filter { it.second >= profile.genres.first().second * 0.20 }
                .map { localize(it.first) }
                .filter { !fa || it.endsWith("فارسی") || it == "سنتی" }
                .ifEmpty { listOf("رپ فارسی","پاپ فارسی","سنتی") }
        val artists = profile.artists.take(40).map { it.first }.filter { it != "نامشخص" }
        fun similar(style: String) = seeds[style]?.split('|')
            ?: seeds[style.removeSuffix(" خارجی")]?.split('|') ?: KB.similarArtists(style)
        val primary = similar(styles.first()).shuffled()
        val related = styles.drop(1).flatMap(::similar).shuffled()
        val preferred = artists.take(3).randomOrNull()
        return (listOfNotNull(preferred,primary.firstOrNull()) + primary.drop(1).take(2) +
            artists.take(6).shuffled() + (related + primary + artists).shuffled())
            .distinctBy(ArtistNames::primary)
    }

    /** One independently shuffled queue per refresh. Used only by the feed worker. */
    class Feed(val genre: String, private val profile: Profile, initial: List<String>) {
        private val queries = ArrayDeque(initial)
        private val queued = initial.map(ArtistNames::primary).toMutableSet()
        private val pool = linkedMapOf<String,Suggestion>()
        private val credits = mutableMapOf<String,Set<String>>()
        private val history = ArrayDeque<Set<String>>()
        private val seen = hashSetOf<String>()
        private val ids = hashSetOf<Long>()
        private var faCount = 0; private var otherCount = 0
        private fun identity(t: Track) = SongSearch.normalize(t.key).lowercase()
            .replace("ي","ی").replace("ك","ک").replace(" ","")
        fun add(found: List<Track>, library: KnownSongs, signals: Signals) {
            for (t in found) {
                val style = t.tags.genre
                if (genre.isNotEmpty() && style != genre) continue
                val isFa = style.endsWith("فارسی") || style == "سنتی"
                if (genre.isEmpty() && persianDominant(profile) && !isFa) {
                    // foreign/generic is only a small discovery slice (~<=20%)
                    if (otherCount >= maxOf(3, faCount / 4)) continue
                }
                val key = identity(t)
                if (key in seen || (t.id > 0 && t.id in ids) || library.contains(t) || signals.isDismissed(t.key)) continue
                seen.add(key)
                if (t.id > 0) ids.add(t.id)
                if (style.endsWith("فارسی") || style == "سنتی") faCount++ else otherCount++
                val affinity = profile.genres.take(4).indexOfFirst { it.first == style }
                val genreWeight = profile.genres.getOrNull(affinity)?.second ?: 0.0
                val score = 6.0 * genreWeight +
                    (if (profile.artists.take(12).any { ArtistNames.same(it.first, t.artist) }) 0.8 else 0.0) +
                    (if (profile.moods.take(2).any { it.first in t.tags.moods }) 0.6 else 0.0) +
                    kotlin.random.Random.nextDouble(1.5)
                credits[key] = ArtistNames.credits(t.artist)
                pool[key] = Suggestion(t,style,score)
                for (artist in t.artist.split(" & ",", ")) {
                    if (artist.length in 2..80 && artist != "نامشخص" && queued.add(ArtistNames.primary(artist)))
                        queries.addLast(artist)
                }
            }
        }
        fun retry(term: String) { queries.addLast(term) }
        fun nextTerm() = queries.removeFirstOrNull()
        // A large catalog from one search is still just one choice.
        fun available(recent: Set<String>): Int {
            val used = history.flatten().toMutableSet()
            var count = 0
            for ((key, item) in pool) {
                val names = credits.getValue(key)
                if (item.track.key in recent || names.any { it in used }) continue
                used.addAll(names)
                count++
            }
            return count
        }

        fun page(recent: Set<String>, limit: Int = 20): List<Suggestion> {
            val candidates = pool.keys.sortedWith(compareBy<String> { pool.getValue(it).track.key in recent }
                .thenByDescending { pool.getValue(it).score })
            val picks = mutableListOf<Suggestion>()
            val perArtist = mutableMapOf<String,Int>()
            while (picks.size < limit) {
                val blocked = history.flatten().toSet()
                val key = candidates.firstOrNull { k ->
                    k in pool && credits.getValue(k).none { it in blocked } &&
                        credits.getValue(k).all { (perArtist[it] ?: 0) < 2 }
                } ?: break
                credits.getValue(key).forEach { perArtist[it] = (perArtist[it] ?: 0) + 1 }
                val next = pool.getValue(key)
                if (next.track.key in recent && picks.firstOrNull()?.track?.key?.let { it !in recent } == true) break
                picks.add(next)
                history.addLast(credits.remove(key)!!)
                if (history.size > 18) history.removeFirst()
                pool.remove(key)
            }
            return picks
        }
    }
}
