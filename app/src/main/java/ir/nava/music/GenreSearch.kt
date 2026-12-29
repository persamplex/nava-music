package ir.nava.music

import android.content.Context
import org.json.JSONObject

enum class LookupState(val label: String) {
    FOUND("دریافت شد"), SEARCHING("در جست‌وجو"), WAITING("در صف"), MISS("بی‌نتیجه"),
    SHORT("خارج از بازه"), ERROR("خطای اتصال"), OFF("متوقف"), INVALID("بدون نام")
}

class GenreSearch(context: Context) {
    private val cache = context.getSharedPreferences("catalog_v2",Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = cache.getBoolean("enabled",false)
        set(value) { cache.edit().putBoolean("enabled",value).apply() }
    val asked get() = cache.contains("enabled")

    var minSeconds: Int
        get() = cache.getInt("minimum",20)
        set(value) { cache.edit().putInt("minimum",value).apply() }
    private val records = java.util.concurrent.ConcurrentHashMap<String,JSONObject>()
    fun state(t: Track, active: String?): LookupState {
        if (active == t.key) return LookupState.SEARCHING
        val data = record(t)
        if (data.has("genre")) return LookupState.FOUND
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
        cache.getString(key(t),null)?.let { JSONObject(it) } ?: JSONObject()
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
            save(t,JSONObject(record(t).toString()).put("failed",true).put("until",now+900000L))
            return 60000L
        }
        if (hit != null) data.put("id",hit.id).put("artist",hit.artist).put("title",hit.title).put("genre",hit.catalogGenre)
        data.put("until",now + (if (hit == null) 3L else 60L)*86400000L)
        save(t,if (hit == null && record(t).has("genre")) JSONObject(record(t).toString()).put("until",now+259200000L) else data)
        return 8000L
    }
}
