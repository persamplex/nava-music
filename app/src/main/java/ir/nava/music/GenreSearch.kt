package ir.nava.music

import android.content.Context
import org.json.JSONObject

class GenreSearch(context: Context) {
    private val cache = context.getSharedPreferences("catalog_v2",Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = cache.getBoolean("enabled",false)
        set(value) { cache.edit().putBoolean("enabled",value).apply() }
    val asked get() = cache.contains("enabled")

    private fun norm(s: String) = SongSearch.normalize(s).lowercase()
        .replace('ي','ی').replace('ك','ک')
        .replace(Regex("""(?i)(?:^|[\s(\[])(?:feat\.?|ft\.?|featuring)\s+.*"""),"")
        .replace(Regex("""[^\p{L}\p{N}]"""),"")
    private fun key(t: Track) = "song:" + t.artist.lowercase() + "|" + t.title.lowercase()
    private fun record(t: Track) = cache.getString(key(t),null)?.let { JSONObject(it) }
    fun pending(t: Track) = t.title != "نامشخص" && t.title.any(Char::isLetterOrDigit) &&
        (record(t)?.optLong("until") ?: 0L) < System.currentTimeMillis()
    fun cached(t: Track): Track {
        val data = record(t) ?: return t
        if (!data.has("genre")) return t
        return t.copy(artist=data.getString("artist"),title=data.getString("title"),catalogGenre=data.getString("genre"))
    }
    fun match(t: Track, results: List<Track>): Track? {
        val title = norm(t.title)
        val artist = norm(t.artist)
        if (title.isBlank()) return null
        val hits = results.filter { r ->
            val name = norm(r.title)
            val who = norm(r.artist)
            val known = t.artist != "نامشخص"
            name.isNotEmpty() && who.isNotEmpty() && !r.catalogGenre.isNullOrBlank() &&
                ((known && ((title == name && artist == who) || (artist == name && title == who))) ||
                (!known && title in listOf(name,who+name,name+who)))
        }
        return hits.distinctBy { norm(it.artist) to it.tags.genre }.singleOrNull()
    }
    fun lookup(t: Track): Long {
        val query = listOf(t.artist,t.title).filter { it != "نامشخص" }.joinToString(" ").take(150)
        val data = JSONObject()
        val now = System.currentTimeMillis()
        val hit = try { match(t,Explore.search(query,12,true)) } catch (_: Exception) {
            cache.edit().putString(key(t),data.put("until",now+900000L).toString()).apply()
            return 60000L
        }
        if (hit != null) data.put("artist",hit.artist).put("title",hit.title).put("genre",hit.catalogGenre)
        data.put("until",now + (if (hit == null) 3L else 60L)*86400000L)
        cache.edit().putString(key(t),data.toString()).apply()
        return 8000L
    }
}
