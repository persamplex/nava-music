package ir.nava.music

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Non-acquisition metadata only. A catalog title alone is not a track identity. */
internal object LocalLookupNames {
    private val extension=Regex("""(?i)\.(?:mp3|wav|flac|m4a|ogg|opus|aac|wma|amr)$""")
    private val stamp=Regex("""^\d{13}-""")
    private val suffix=Regex("""(?i)(?:[\s|~–—-]+(?:موزیکدل|نیک\s*موزیک|رز\s*موزیک|ساند\s*موزیک|musicdel|nicmusic|sahandmusic|rozmusic|upmusics?|musicday|nex1music|melovaz))+$""")
    private val quality=Regex("""(?i)\s*[\[(]?(?:128|192|256|320)\s*(?:kbps|kb/s)[\])]?$""")
    private val cataloguePrefix=Regex("""^(?:دانلود(?:\s+آهنگ(?:\s+جدید)?)?|آهنگ\s+جدید)\s+""")
    private val websiteSuffix=Regex("""(?i)\s+(?:https?://|www\.)[^\s]+$|\s+[a-z0-9-]+(?:\.[a-z0-9-]+)*\.(?:ir|com|net|org)$""")
    private val knownSiteTag=Regex("""(?i)[\[(]\s*(?:موزیکدل|نیک\s*موزیک|رز\s*موزیک|musicdel|nicmusic|sahandmusic|rozmusic|upmusics?|musicday|nex1music|melovaz)(?:\.(?:ir|com|net))?\s*[\])]""")
    fun cleanTitle(raw: String): String = SongSearch.normalize(raw)
        .replace('ي','ی').replace('ك','ک').replace('‌',' ')
        .replace(stamp,"").replace(knownSiteTag," ")
        .trim(' ','~','-','|','–','—').replace(websiteSuffix,"").replace(suffix,"")
        .replace(extension,"").replace(quality,"").replace('_',' ')
        .let(SongSearch::normalize).trim(' ','~','-','|','–','—')
    private fun titleKey(s:String) = ArtistNames.compact(cleanTitle(s))
    private fun artistKeys(s:String)=ArtistNames.credits(cleanTitle(s))
    /** Both names must be explicit independent fields in one catalog title.
     * Never infer from title alone, substring, fuzzy match or an unknown artist. */
    fun sameIdentity(artist:String,title:String,catalogTitle:String): Boolean {
        if(artist.isBlank()||artist=="نامشخص"||title.isBlank()||title=="نامشخص")return false
        val expected=artistKeys(artist)
        val song=titleKey(title)
        if(expected.isEmpty()||song.isEmpty())return false
        val raw=cleanTitle(catalogTitle).replace(cataloguePrefix,"")
        val pairs=raw.split(Regex("""\s+(?:[-–—|]|از)\s+"""))
        if(pairs.size!=2)return false
        return listOf(pairs[0] to pairs[1],pairs[1] to pairs[0]).any { (who,what) ->
            artistKeys(who)==expected && titleKey(what)==song
        }
    }
}

internal object PersianTitleMetadata {
    private const val BASE="https://music.saow.dpdns.org/api/v1/metadata"
    fun confirm(t: Track): Boolean {
        val title=LocalLookupNames.cleanTitle(t.title)
        if(title.isBlank()||t.artist=="نامشخص"||t.artist.isBlank())return false
        // Background catalog recognition does not use /search or /item.
        LookupPacer.persian.acquire()
        val deadline=LookupDeadline(6_000)
        val connection=URL("$BASE?q="+URLEncoder.encode(title.take(150),"UTF-8")).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout=deadline.timeout(2500)
            connection.readTimeout=deadline.timeout()
            connection.instanceFollowRedirects=false
            val status=connection.responseCode
            if(status==429)LookupPacer.persian.throttle(connection.getHeaderField("Retry-After")?.toLongOrNull() ?:60L)
            if(status!=200)throw IOException("Catalog metadata unavailable")
            val body=JSONObject(deadline.body(connection))
            if(!body.optBoolean("metadata_only")||body.optBoolean("includes_media_links",true))
                throw IOException("Unexpected metadata response")
            val data=body.getJSONArray("catalog_results")
            for(i in 0 until data.length()) {
                val row=data.optJSONObject(i)?:continue
                if(LocalLookupNames.sameIdentity(t.artist,t.title,row.optString("title")))return true
            }
            if(body.optString("status") !in setOf("no_results","results"))
                throw IOException("Catalog metadata incomplete")
            return false
        } finally { connection.disconnect() }
    }
}
