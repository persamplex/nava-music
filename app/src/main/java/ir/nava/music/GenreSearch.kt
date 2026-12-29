package ir.nava.music

import android.content.Context
import org.json.JSONObject

internal class GenreSearch(context: Context) {
    private val cache = context.getSharedPreferences("catalog_v2",Context.MODE_PRIVATE)
    val mode: CatalogMode
        get() = CatalogMode.saved(
            if (cache.contains("enabled")) cache.getBoolean("enabled", false) else null,
            cache.getBoolean("persian", false))
    val enabled get() = mode != CatalogMode.OFF
    val usePersian get() = mode == CatalogMode.COMBINED
    fun setMode(mode: CatalogMode) {
        cache.edit().putBoolean("enabled", mode != CatalogMode.OFF)
            .putBoolean("persian", mode == CatalogMode.COMBINED).apply()
    }

    var minSeconds: Int
        get() = cache.getInt("minimum",20)
        set(value) { cache.edit().putInt("minimum",value).apply() }
    private val records = java.util.concurrent.ConcurrentHashMap<String,JSONObject>()
    fun state(t: Track, active: String?): LookupState {
        if (active == t.key) return LookupState.SEARCHING
        val data = record(t)
        if (data.has("genre")) return when (data.optString("source")) {
            "artist" -> LookupState.ARTIST
            "index" -> LookupState.INDEX
            "both" -> LookupState.BOTH
            else -> LookupState.FOUND
        }
        if (minSeconds > 0 && t.durationMs <= minSeconds*1000L) return LookupState.SHORT
        if (t.title == "نامشخص" || !t.title.any(Char::isLetterOrDigit)) return LookupState.INVALID
        if (data.optLong("until") > System.currentTimeMillis())
            return if (data.optBoolean("failed")) LookupState.ERROR else LookupState.MISS
        return if (enabled) LookupState.WAITING else LookupState.OFF
    }
    private fun norm(s: String) = SongSearch.normalize(s).lowercase()
        .replace('ي','ی').replace('ك','ک')
        .replace(Regex("""(?i)(?:^|[\s(\[])(?:feat\.?|ft\.?|featuring)\s+.*"""),"")
        .replace(Regex("""[^\p{L}\p{N}]"""),"")
    private fun key(t: Track) = "song:" + t.artist.lowercase() + "|" + t.title.lowercase()
    private fun record(t: Track): JSONObject = records.getOrPut(key(t)) {
        val data = cache.getString(key(t),null)?.let { JSONObject(it) } ?: JSONObject()
        if (!data.has("genre") && data.optInt("revision") < 3) JSONObject() else data
    }
    private fun save(t: Track, data: JSONObject) {
        records[key(t)] = data
        cache.edit().putString(key(t),data.toString()).apply()
    }
    fun pending(t: Track) = (minSeconds == 0 || t.durationMs > minSeconds*1000L) && t.title != "نامشخص" && t.title.any(Char::isLetterOrDigit) &&
        record(t).optLong("until") < System.currentTimeMillis()
    fun cached(t: Track): Track {
        val data = record(t)
        if (!data.has("genre")) return t
        return t.copy(artist=data.getString("artist"),title=data.getString("title"),catalogGenre=data.getString("genre"),catalogId=data.optLong("id"))
    }
    // Artist names are frequently joined, or followed by co-artist credits.
    private fun artists(raw: String) = raw.split(Regex("""(?i)\s*(?:[,،&/+]| feat\.? | ft\.? | x | و )\s*"""))
        .map(::norm).filter { it.isNotBlank() && it != "نامشخص" }.toSet()

    private fun tidy(s: String) = SongSearch.normalize(s)
        .replace(Regex("""(?i)(?:^|[\s(\[])(?:feat\.?|ft\.?|featuring)\s+.*"""),"")
        .replace(Regex("""\s*[\[(]?(?:128|192|256|320)(?:kbps)?[\])]?$"""),"")
        .replace(Regex("""(?<=[a-z])(?=[A-Z])""")," ").trim().ifBlank { s }

    fun match(t: Track, results: List<Track>): Track? {
        val title = norm(tidy(t.title))
        if (title.isBlank()) return null
        val names = artists(t.artist)
        val hits = results.filter { r ->
            val candidate = norm(tidy(r.title))
            val who = norm(r.artist)
            val sameArtist = ArtistNames.same(t.artist,r.artist) || (names.size > 1 && names == artists(r.artist))
            val combined = names.isEmpty() && title in listOf(candidate,who+candidate,candidate+who)
            val swapped = norm(t.artist) == candidate && title == who
            candidate.isNotBlank() && who.isNotBlank() && !r.catalogGenre.isNullOrBlank() &&
                ((title == candidate && sameArtist) || combined || swapped)
        }
        val close = hits.filter { t.durationMs > 0 && it.durationMs > 0 && kotlin.math.abs(it.durationMs-t.durationMs) <= 5000 }
        return close.ifEmpty { hits }.distinctBy { norm(it.artist) to it.tags.genre }.singleOrNull()
    }

    fun persianMatch(t: Track, songs: List<SongSearch.Song>): Track? {
        val candidates = songs.mapNotNull { song ->
            val (artist,title) = Library.names(song.filename)
            if (artist == "نامشخص") return@mapNotNull null
            val candidate = t.copy(artist=artist,title=title,catalogGenre="Persian",id=0L)
            val faTitle = norm(tidy(t.title))
            if (faTitle.length >= 4 && faTitle.any { it in 'آ'..'ی' } &&
                faTitle in norm(song.title) && norm(t.artist) in norm(song.title) && t.artist != "نامشخص") {
                candidate.copy(artist=t.artist,title=t.title)
            } else candidate
        }
        return match(t,candidates)
    }

    fun artistMatch(name: String, hits: List<Track>): String? {
        val exact = hits.filter { ArtistNames.same(name,it.artist) && !it.catalogGenre.isNullOrBlank() }
        return exact.mapNotNull { it.catalogGenre }.distinct().singleOrNull()
    }

    private fun artistGenre(artist: String): String? {
        if (artist == "نامشخص" || norm(artist).length < 3) return null
        val key = "artist:" + norm(artist)
        val now = System.currentTimeMillis()
        if (cache.getLong(key+":until",0) > now) return cache.getString(key,null)
        val name = artist.take(100)
        val genre = artistMatch(artist,Explore.search(name,12,true,true))
        cache.edit().putString(key,genre).putLong(key+":until",now + (if (genre == null) 3L else 30L)*86400000L).apply()
        return genre
    }

    /** After a full search round drains, no-result tracks get one more
        chance instead of sitting out their 3-day miss window (new known
        metadata / a fixed name may now match, e.g. Big Shaggy). */
    fun retryMissed(tracks: List<Track>): Int = resetBackoff(tracks, failures = false)
    fun retryErrors(tracks: List<Track>): Int = resetBackoff(tracks, failures = true)

    private fun resetBackoff(tracks: List<Track>, failures: Boolean): Int {
        val now = System.currentTimeMillis(); var n = 0
        val editor = cache.edit()
        for (t in tracks) {
            if (t.title == "نامشخص" || !t.title.any(Char::isLetterOrDigit)) continue
            if (minSeconds > 0 && t.durationMs <= minSeconds*1000L) continue
            val data = record(t)
            if (!data.has("genre") && data.optLong("until") > now && data.optBoolean("failed") == failures) {
                val fresh = JSONObject(data.toString()).put("until", 0L).put("failed", false)
                records[key(t)] = fresh; editor.putString(key(t), fresh.toString()); n++
            }
        }
        if (n > 0) editor.apply()
        return n
    }
    fun batchDue(name: String) = name != "نامشخص" && name.length >= 3 &&
        cache.getLong("batch:"+name,0) < System.currentTimeMillis()

    // A group query never marks a missing title as searched. Individual queries still follow.
    fun applyGroup(group: List<Track>, hits: List<Track>): Int {
        val byTitle = hits.groupBy { norm(tidy(it.title)) }
        val editor = cache.edit()
        var count = 0
        for (t in group) {
            if (!pending(t)) continue
            val candidates = byTitle[norm(tidy(t.title))] ?: continue
            val r = match(t,candidates) ?: continue
            val data = JSONObject().put("revision",3).put("id",r.id)
                .put("artist",r.artist).put("title",r.title).put("genre",r.catalogGenre)
                .put("source","track").put("until",System.currentTimeMillis()+60L*86400000L)
            records[key(t)] = data
            editor.putString(key(t),data.toString())
            count++
        }
        editor.apply()
        return count
    }

    fun batch(group: List<Track>) {
        val name = group.first().artist
        val ttl = try {
            applyGroup(group,Explore.search(name.take(100),100,true))
            86400000L
        } catch (_: Exception) { 900000L }
        cache.edit().putLong("batch:"+name,System.currentTimeMillis()+ttl).apply()
    }

    fun lookup(t: Track) {
        val now = System.currentTimeMillis()
        val title = tidy(t.title).take(150)
        val query = listOf(t.artist,title).filter { it != "نامشخص" }.joinToString(" ").take(150)
        var failed = false
        fun <T> attempt(block: () -> T): T? = try { block() } catch (_: Exception) { failed = true; null }
        val exact = attempt { match(t,Explore.search(query,15,true)) }
        val local = if (exact == null && usePersian && enabled) attempt {
            persianMatch(t,SongSearch.search(title,true).songs)
        } else null
        val who = local?.artist ?: t.artist
        val inferred = if (exact == null && enabled && who != "نامشخص") attempt { artistGenre(who) } else null
        val data = JSONObject().put("revision",3)
        val old = record(t)
        val genre = exact?.catalogGenre ?: inferred
        when {
            exact != null || local != null || genre != null -> {
                data.put("id",exact?.id ?: 0L).put("artist",exact?.artist ?: who)
                    .put("title",exact?.title ?: local?.title ?: t.title)
                    .put("genre",genre ?: "Persian")
                    .put("source",when {
                        exact != null -> "track"
                        local != null && inferred != null -> "both"
                        local != null -> "index"
                        else -> "artist"
                    })
                    .put("until",now + (if (exact != null) 60L else 14L)*86400000L)
            }
            failed -> data.put("failed",true).put("until",now+900000L)
            else -> data.put("until",now+259200000L)
        }
        if (old.has("genre") && (!data.has("genre") ||
            (old.optString("source","track") == "track" && exact == null))) {
            save(t,JSONObject(old.toString()).put("until",now+259200000L))
        } else save(t,data)
    }
}
