package ir.nava.music

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Suggestion(val track: Track, val reason: String, val score: Double)

object Explore {
    // in-memory catalog cache: same term never fetched twice within TTL
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<Track>>>()
    @Volatile var cacheHits = 0; @Volatile var cacheMisses = 0
    @Volatile var lastFetchMs = 0L
    private const val CACHE_TTL_MS = 15 * 60_000L
    @Volatile var sourceStats: Map<String, String> = emptyMap()
    internal fun search(term: String, limit: Int = 25, metadataOnly: Boolean = false, artistsOnly: Boolean = false, offset: Int = 0): List<Track> {
        if (!metadataOnly && !artistsOnly) return searchMulti(term, limit, offset)
        return searchItunes(term, limit, metadataOnly, artistsOnly, offset)
    }
    /** Parallel race iTunes + Deezer (legal preview catalogs), merge/dedupe. */
    private fun searchMulti(term: String, limit: Int, offset: Int = 0): List<Track> {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val t0 = System.currentTimeMillis()
        try {
            val f1 = pool.submit<List<Track>> { runCatching { searchItunes(term, limit, false, false, offset) }.getOrDefault(emptyList()) }
            val f2 = pool.submit<List<Track>> { runCatching { searchDeezer(term, limit, offset) }.getOrDefault(emptyList()) }
            val a = runCatching { f1.get(9, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())
            val b = runCatching { f2.get(9, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(emptyList())
            sourceStats = mapOf("itunes" to a.size.toString(), "deezer" to b.size.toString(),
                "ms" to (System.currentTimeMillis() - t0).toString())
            val seen = mutableSetOf<String>(); val out = mutableListOf<Track>()
            // interleave, prefer entries with preview+cover (both sources qualify)
            for (i in 0 until maxOf(a.size, b.size)) {
                for (t in listOfNotNull(a.getOrNull(i), b.getOrNull(i))) {
                    val k = ArtistNames.seenKeys(t.artist, t.title).firstOrNull() ?: t.key
                    if (seen.add(k)) out.add(t)
                }
            }
            return out
        } finally { pool.shutdown() }
    }
    private fun searchDeezer(term: String, limit: Int, offset: Int = 0): List<Track> {
        val url = "https://api.deezer.com/search?limit=$limit&index=$offset&q=" + URLEncoder.encode(term, "UTF-8")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 6000; conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "Nava/2.9")
        val text = try { conn.inputStream.bufferedReader().use { it.readText() } }
            finally { conn.disconnect() }
        val data = JSONObject(text).optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<Track>()
        for (i in 0 until data.length()) {
            val r = data.getJSONObject(i)
            val artistInfo = r.optJSONObject("artist")
            val artistName = artistInfo?.optString("name", "نامشخص") ?: "نامشخص"
            // Artist portraits are already in this response; separate from album covers.
            if (artistInfo != null && artistInfo.optLong("id") > 0)
                ArtistPortraits.remember(artistName,
                    listOf("picture_medium", "picture_small", "picture_big").map { artistInfo.optString(it) })
            val preview = r.optString("preview"); if (preview.isBlank()) continue
            val album = r.optJSONObject("album")
            out.add(Track(id = r.optLong("id"), title = r.optString("title", "نامشخص"),
                artist = KB.cleanArtist(artistName),
                album = album?.optString("title", "") ?: "",
                durationMs = r.optLong("duration", 30) * 1000,
                dateAddedSec = 0, dateModifiedSec = 0, albumId = 0, uri = preview, isPreview = true,
                artworkUrl = listOf("cover_xl","cover_big","cover_medium").firstNotNullOfOrNull { album?.optString(it)?.takeIf { u -> u.isNotBlank() } },
                catalogGenre = null))
        }
        return out
    }
    private fun searchItunes(term: String, limit: Int = 25, metadataOnly: Boolean = false, artistsOnly: Boolean = false, offset: Int = 0): List<Track> {
        val entity = if (artistsOnly) "musicArtist" else "song"
        val url = "https://itunes.apple.com/search?media=music&entity=$entity&limit=$limit&offset=$offset&term=" +
            URLEncoder.encode(term, "UTF-8")
        val cacheKey = "$entity|$limit|$offset|${term.lowercase().trim()}"
        cache[cacheKey]?.let { (at, hit) ->
            if (System.currentTimeMillis() - at < CACHE_TTL_MS) { cacheHits++; return hit }
        }
        cacheMisses++
        val fetchStart = System.currentTimeMillis()
        LookupPacer.apple.acquire(!metadataOnly)
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 6000; conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent", "Nava/2.9")
        conn.setRequestProperty("Accept-Encoding", "gzip")
        val text = try {
            if (conn.responseCode == 429) LookupPacer.apple.throttle(conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L)
            val raw = if (conn.contentEncoding?.contains("gzip") == true)
                java.util.zip.GZIPInputStream(conn.inputStream) else conn.inputStream
            raw.bufferedReader().use { it.readText() }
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
                artworkUrl = r.optString("artworkUrl100").replace("100x100", "1000x1000"),
                catalogGenre = r.optString("primaryGenreName")
            ))
        }
        lastFetchMs = System.currentTimeMillis() - fetchStart
        if (out.isNotEmpty()) cache[cacheKey] = System.currentTimeMillis() to out
        if (cache.size > 120) cache.entries.minByOrNull { it.value.first }?.let { cache.remove(it.key) }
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

    fun isRemix(t: Track): Boolean {
        val text = (t.title + " " + t.album).lowercase()
        return listOf("remix","remixed","mashup","ریمیکس","مشاپ").any { it in text }
    }
    fun wantsRemix(query: String): Boolean {
        val q = query.lowercase()
        return listOf("remix","remixed","mashup","ریمیکس","مشاپ").any { it in q }
    }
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
        val dominant = profile.genres.firstOrNull()?.takeIf {
            val total = profile.genres.sumOf { g -> g.second }
            total > 0 && it.second / total >= 0.5 }?.first
        val styles = if (genre.isNotEmpty()) listOf(genre)
            else if (dominant != null) listOf(localize(dominant)) else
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

    /** Fresh seeds when a phase runs dry: deeper profile artists, similar
        artists and genre terms the first round never tried. */
    // Deep in-genre artist pool for endless refill. Persian rap stays
    // Persian rap: when the first seeds run dry we go wider/deeper inside
    // the same genre instead of drifting to pop or repeating the list.
    private val deepArtists = mapOf(
        "رپ فارسی" to listOf("Hiphopologist","Big Shaggy","Koorosh","Ho3ein","Yas","Gdaal",
            "Sami Low","Tohi","Arta","Behzad Leito","Amin Tijay","Neemski","Poori","Shayea",
            "Reza Pishro","Sorena","Bahram","Fadaei","Hichkas","Erfan","Sepehr Khalse",
            "Putak","Vinak","Hamid Sefat","Amir Tataloo","021kid","Chvrsi","Hoomaan",
            "Ashkan Kagan","Ali Sorena","Sijal","Mehrad Hidden","Saman Wilson","Quf",
            "Amir Khalvat","Zakhmi","Naji","Sadegh","Shapur","Tik Taak","Zedbazi"),
        "پاپ فارسی" to listOf("Reza Bahram","Mohsen Chavoshi","Mohsen Yeganeh","Ali Abdolmaleki",
            "Majid Razavi","Saman Jalili","Aron Afshar","Shadmehr Aghili","Alireza Talischi",
            "Mohsen Ebrahimzadeh","Farzad Farzin","Sirvan Khosravi","Macan Band","Hoorosh Band")
    )
    fun moreTerms(profile: Profile, genre: String, round: Int): List<String> {
        val g = genre.ifEmpty { profile.genres.firstOrNull()?.first ?: "رپ فارسی" } // dominant genre only, never drift
        val artists = profile.artists.map { it.first }.filter { it != "نامشخص" }
        val deep = if (artists.isEmpty()) emptyList() else
            (artists.drop((round * 7) % artists.size) + artists).take(16)
        val similar = KB.similarArtists(g).shuffled()
        val wider = (deepArtists[g] ?: emptyList()).shuffled()
        val seedTerms = seeds[g]?.split('|') ?: seeds[g.removeSuffix(" خارجی")]?.split('|') ?: emptyList()
        val moodTerms = profile.moods.take(3).map { "$g ${it.first}" } +
            profile.styles.take(3).map { "$g ${it.first}" }
        val combos = wider.take(10).map { "$it $g" }
        return (deep + similar + wider + combos + seedTerms + moodTerms + listOf(g))
            .distinctBy { ArtistNames.primary(it) + "|" + it.lowercase() }
    }

    /** One independently shuffled queue per refresh. Used only by the feed worker. */
    class Feed(val genre: String, private val profile: Profile, initial: List<String>) {
        private val queries = ArrayDeque(initial.map { it to 0 })
        private val queued = initial.map { ArtistNames.primary(it) + "@0" }.toMutableSet()
        private val pool = linkedMapOf<String,Suggestion>()
        private val credits = mutableMapOf<String,Set<String>>()
        private val history = ArrayDeque<Set<String>>()
        private val seen = hashSetOf<String>()
        private val ids = hashSetOf<Long>()
        private var faCount = 0; private var otherCount = 0
        val rejected = mutableMapOf<String, Int>()
        private fun reject(reason: String) { rejected[reason] = (rejected[reason] ?: 0) + 1 }
        // Genre guard: a phase/default feed never drifts to another genre
        // when its own runs dry. Dominant taste genre (>=50%) locks the feed.
        private val guardGenre: String = genre.ifEmpty {
            val total = profile.genres.sumOf { it.second }
            val top = profile.genres.firstOrNull()
            if (top != null && total > 0 && top.second / total >= 0.5) top.first else ""
        }
        private val genericTitles = setOf("ahang jadid", "آهنگ جدید", "new song", "unknown",
            "untitled", "demo", "test", "track", "نامشخص")
        private fun genericTitle(title: String): Boolean {
            val t = title.trim().lowercase()
            return t in genericTitles || t.matches(Regex("""(?i)(ahang jadid|آهنگ جدید|new song|track|untitled|unknown|demo|test)[\s\d._-]*""")) ||
                t.length < 2
        }
        private fun identity(t: Track) =
            ArtistNames.seenKeys(t.artist, t.title).firstOrNull() ?: t.key
        private fun seenKeysOf(t: Track) = ArtistNames.seenKeys(t.artist, t.title)
        // loaded once per feed; MainActivity persists every shown page
        @Volatile private var persistentSeen: Set<String> = emptySet()
        fun loadSeen(signals: Signals) { persistentSeen = signals.exploreSeen() }
        fun add(found: List<Track>, library: KnownSongs, signals: Signals) {
            for (t in found) {
                val style = t.tags.genre
                if (guardGenre.isNotEmpty() && style != guardGenre) { reject("genre_guard"); continue }
                // --- quality gate: no placeholder junk in explore ---
                if (genericTitle(t.title)) { reject("generic_title"); continue }
                if (isRemix(t)) { reject("remix"); continue }
                if (t.artist.isBlank() || t.artist == "نامشخص" ||
                    t.artist.trim().lowercase() in genericTitles) { reject("unknown_artist"); continue }
                if (t.uri.isBlank() || !t.uri.startsWith("http")) { reject("no_preview"); continue }
                if (t.artworkUrl.isNullOrBlank()) { reject("no_cover"); continue }
                if (style == "نامشخص") { reject("unknown_genre"); continue }
                val knownArtist = KB.isKnownArtist(t.artist) ||
                    profile.artists.take(20).any { ArtistNames.same(it.first, t.artist) }
                val genreMatch = profile.genres.take(4).any { it.first == style }
                val moodMatch = profile.moods.take(3).any { it.first in t.tags.moods }
                if (!knownArtist && !genreMatch) { reject("low_relevance"); continue }
                if (!knownArtist && !moodMatch && profile.genres.isNotEmpty()) { reject("low_metadata"); continue }
                val isFa = style.endsWith("فارسی") || style == "سنتی" || KB.isPersianArtist(t.artist)
                if (genre.isEmpty() && persianDominant(profile) && !isFa) {
                    // foreign is only a small discovery slice; enforce ~80% Persian
                    if (otherCount >= maxOf(2, faCount / 4)) { reject("foreign_quota"); continue }
                    if (!knownArtist) { reject("foreign_unknown_artist"); continue }
                }
                val key = identity(t)
                val keys = seenKeysOf(t)
                if (keys.any { it in seen } || (t.id > 0 && t.id in ids) || library.contains(t) ||
                    t.key in persistentSeen || keys.any { it in persistentSeen } ||
                    signals.isDismissed(t.key) || signals.isDisliked(t.key)) { reject("duplicate_or_known"); continue }
                val affinity = profile.genres.take(4).indexOfFirst { it.first == style }
                val genreWeight = profile.genres.getOrNull(affinity)?.second ?: 0.0
                val score = 6.0 * genreWeight +
                    (if (profile.artists.take(12).any { ArtistNames.same(it.first, t.artist) }) 0.8 else 0.0) +
                    (if (knownArtist) 0.5 else 0.0) +
                    (if (moodMatch) 0.6 else 0.0) -
                    1.5 * signals.artistDislikes(t.artist) +
                    kotlin.random.Random.nextDouble(1.5)
                if (score < 0.35) { reject("below_threshold"); continue }
                seen.addAll(keys)
                if (t.id > 0) ids.add(t.id)
                if (isFa) faCount++ else otherCount++
                credits[key] = ArtistNames.credits(t.artist)
                pool[key] = Suggestion(t, style, score)
                // no feedback loop: only queue known/profile artists, never junk
                if (knownArtist) for (artist in t.artist.split(" & ", ", ")) {
                    if (artist.length in 2..80 && artist != "نامشخص" && queued.add(ArtistNames.primary(artist) + "@0"))
                        queries.addLast(artist to 0)
                }
            }
        }
        fun retry(term: Pair<String, Int>) { queries.addLast(term) }
        fun nextTerm() = queries.removeFirstOrNull()
        fun queuedTerms(): Int = queries.size
        fun poolSize(): Int = pool.size
        /** Queue fresh seeds + deeper pages. Offsets keep growing with the
            round (0,25,50,75,100,150,...500) so a refill that added only
            a few tracks can always go one page deeper instead of ending. */
        fun expand(terms: List<String>, round: Int = 0): Int {
            var added = 0
            val offsets = listOf(0, 25, 50, 75, 100, 150, 200, 250, 300, 400, 500)
                .filter { it <= 50 + round * 75 }
            for (term in terms) for (off in offsets) {
                val key = ArtistNames.primary(term) + "|" + term.lowercase() + "@" + off
                if (queued.add(key)) { queries.addLast(term to off); added++ }
            }
            return added
        }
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
            fun isFa(t: Track) = t.tags.genre.endsWith("فارسی") || t.tags.genre == "سنتی" ||
                KB.isPersianArtist(t.artist)
            val faQuota = if (genre.isEmpty() && persianDominant(profile))
                (limit * 0.8).toInt() else 0
            var relax = 0
            while (picks.size < limit) {
                // If artist-history blocking starves the page (the +3 then
                // dead-end bug), relax diversity before giving up: first
                // forget older history, then allow more per artist. Seen
                // tracks themselves are never re-added.
                val blocked = if (relax >= 2) emptySet()
                    else history.takeLast(if (relax == 1) 6 else history.size).flatten().toSet()
                val perArtistCap = if (relax >= 3) 4 else 2
                val faPicked = picks.count { isFa(it.track) }
                val slotsLeft = limit - picks.size
                val needFa = faQuota > 0 && faPicked + slotsLeft <= faQuota + 1 && faPicked < faQuota
                val key = candidates.firstOrNull { k ->
                    k in pool && credits.getValue(k).none { it in blocked } &&
                        credits.getValue(k).all { (perArtist[it] ?: 0) < perArtistCap } &&
                        (!needFa || isFa(pool.getValue(k).track))
                } ?: candidates.firstOrNull { k ->
                    k in pool && credits.getValue(k).none { it in blocked } &&
                        credits.getValue(k).all { (perArtist[it] ?: 0) < perArtistCap }
                }
                if (key == null) {
                    if (relax < 3 && pool.isNotEmpty()) { relax++; continue }
                    break
                }
                credits.getValue(key).forEach { perArtist[it] = (perArtist[it] ?: 0) + 1 }
                val next = pool.getValue(key)
                if (next.track.key in recent && picks.firstOrNull()?.track?.key?.let { it !in recent } == true) break
                picks.add(next)
                history.addLast(credits.remove(key)!!)
                if (history.size > 40) history.removeFirst()
                pool.remove(key)
            }
            return picks
        }
    }
}
