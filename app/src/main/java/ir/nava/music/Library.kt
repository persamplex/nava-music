package ir.nava.music

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore.Audio.Media as Audio

object Library {
    @Volatile var lastStats: org.json.JSONObject? = null
    private val extRe = Regex("""(?i)\.(mp3|wav|flac|m4a|ogg|opus|aac|wma|amr)$""")
    private val tsRe = Regex("""^\d{13}-""")
    private val emptyRe = Regex("""\[\s*]|\(\s*\)""")
    private val numRe = Regex("""^(?:0\d[. -]+|\d{1,2}[.]\s+)(?=\p{L})""")
    private val wsRe = Regex("""\s+""")
    private val ahangRe = Regex("""(?i)^ahang[- ]+jadid[- ]*""")
    private val splitRe = Regex("""\s*[-–—|]\s+|\s+[-–—|]\s*""")
    private val spam = Regex("""(?i)(?:https?://|www\.|@)[^\s\])]+|[\p{L}\d-]+(?:\.[\p{L}\d-]+)*\.(?:com|ir|net|org|io|co|me|biz|info|music|xyz|cc|site|download|pro|vip|us|in|top|tv|de|ru)\b[^\s\])]*|\b(?:128|192|256|320)\s*(?:kbps|k)\b""")
    private val suffix = Regex("""(?i)(?:[\s|–—-]+(?:128|192|256|320|upmusics?|musics?[- ]?fa|musicdel|musicday|nex1music|rozmusic|downloadmusic|melovaz|musico))+$""")
    fun names(filename: String): Pair<String,String> {
        val clean = filename.replace(extRe,"")
            .replace('_',' ').replace(tsRe,"")
            .replace(spam," ").replace(emptyRe," ")
            .replace(numRe,"")
            .replace(wsRe," ").trim(' ','-','|','–','—')
            .replace(suffix,"").replace(ahangRe,"")
        val parts = clean.split(splitRe,limit=2)
        val split = if (parts.size == 1 && clean.count { it == '-' } == 1) clean.split('-') else parts
        val artist = if (split.size == 2) split.first().trim().ifBlank { "نامشخص" } else "نامشخص"
        if (artist == "نامشخص") ArtistNames.fromTitle(clean.replace('-', ' '))?.let { return it }
        return artist to split.last().replace('-', ' ').trim().ifBlank { "نامشخص" }
    }
    private val featRe = Regex("""(?i)[\(\[]?\s*(?:feat\.?|ft\.?|featuring)\s+([^\)\]]+)[\)\]]?""")
    private fun meta(v: String?) = v?.trim()?.takeIf {
        it.isNotBlank() && !it.equals("<unknown>", true) && it != "نامشخص" && it.length < 120 }
    fun read(context: Context): List<Track> {
        val t0 = System.nanoTime()
        fun ms(from: Long) = (System.nanoTime() - from) / 1_000_000
        var queryMs = 0L; var metaNs = 0L; var parseNs = 0L; var detectNs = 0L
        var cacheHit = 0; var cacheMiss = 0
        var hasTitle = 0; var hasArtist = 0; var hasAlbumArtist = 0; var hasGenre = 0
        var unknownArtist = 0; var unknownGenre = 0; var coverPresent = 0
        val parseFail = mutableMapOf<String,Int>()
        val unknownPatterns = mutableMapOf<String,Int>()
        val cache = context.getSharedPreferences("scan_cache_v1", Context.MODE_PRIVATE)
        val cacheEdit = cache.edit()
        val uri = Audio.EXTERNAL_CONTENT_URI
        val cols = arrayOf(Audio._ID,Audio.DISPLAY_NAME,Audio.DURATION,Audio.DATE_ADDED,Audio.DATE_MODIFIED,Audio.ALBUM_ID,
            Audio.TITLE,Audio.ARTIST,Audio.ALBUM,Audio.ALBUM_ARTIST,"genre")
        val query = "(is_music != 0 OR (is_alarm=0 AND is_ringtone=0 AND is_notification=0 AND is_podcast=0))"
        val files = mutableListOf<Track>()
        val q0 = System.nanoTime()
        val cursor = try { context.contentResolver.query(uri,cols,query,null,"date_added DESC, _id DESC") }
            catch (e: Exception) { null }
        queryMs = ms(q0)
        cursor?.use { c ->
            val iTitle = c.getColumnIndex(Audio.TITLE); val iArtist = c.getColumnIndex(Audio.ARTIST)
            val iAlbum = c.getColumnIndex(Audio.ALBUM); val iAlbumArtist = c.getColumnIndex(Audio.ALBUM_ARTIST)
            val iGenre = c.getColumnIndex("genre")
            while (c.moveToNext()) {
                val id = c.getLong(0); val modified = c.getLong(4); val albumId = c.getLong(5)
                if (albumId > 0) coverPresent++
                val cacheKey = "$id:$modified"
                val hit = cache.getString(cacheKey, null)
                if (hit != null) {
                    try {
                        val j = org.json.JSONObject(hit); cacheHit++
                        val track = Track(id, j.getString("t"), j.getString("a"), j.optString("al"),
                            c.getLong(2), c.getLong(3), modified, albumId,
                            ContentUris.withAppendedId(uri,id).toString(),
                            catalogGenre = j.optString("g").ifBlank { null })
                        if (track.artist == "نامشخص") unknownArtist++
                        val d0 = System.nanoTime(); val genre = track.tags.genre; detectNs += System.nanoTime() - d0
                        if (genre == "نامشخص") unknownGenre++
                        files.add(track); continue
                    } catch (e: Exception) { /* fall through to full parse */ }
                }
                cacheMiss++
                val m0 = System.nanoTime()
                val metaTitle = meta(c.getString(iTitle)); val metaArtist = meta(c.getString(iArtist))
                val metaAlbumArtist = meta(c.getString(iAlbumArtist)); val metaGenre = meta(c.getString(iGenre))
                if (metaTitle != null) hasTitle++
                if (metaArtist != null) hasArtist++
                if (metaAlbumArtist != null) hasAlbumArtist++
                if (metaGenre != null) hasGenre++
                metaNs += System.nanoTime() - m0
                val p0 = System.nanoTime()
                val display = c.getString(1).orEmpty()
                val (fileArtist,fileTitle) = names(display)
                var title = metaTitle ?: fileTitle
                var artist = metaArtist ?: metaAlbumArtist ?: fileArtist
                featRe.find(title)?.let { m ->
                    val guest = m.groupValues[1].trim()
                    if (guest.isNotBlank() && artist != "نامشخص" &&
                        !artist.contains(guest, true)) artist = "$artist feat. $guest"
                    title = title.replace(m.value, " ").replace(wsRe," ").trim(' ','-')
                }
                if (title.isBlank()) title = fileTitle
                val cleanArtist = KB.cleanArtist(artist)
                parseNs += System.nanoTime() - p0
                if (cleanArtist == "نامشخص") {
                    unknownArtist++
                    val reason = when {
                        display.isBlank() -> "empty_name"
                        '-' !in display && '–' !in display -> "no_separator"
                        else -> "unrecognized"
                    }
                    parseFail[reason] = (parseFail[reason] ?: 0) + 1
                    // pattern only: shape of the name, hashed, no full filename/path
                    val shape = display.take(24).map { ch ->
                        when { ch.isDigit() -> '9'; ch in 'a'..'z' || ch in 'A'..'Z' -> 'a'
                            ch.code in 0x600..0x6FF -> 'ف'; ch == '-' -> '-'; ch == ' ' -> ' '; else -> '.' }
                    }.joinToString("")
                    val key = shape + "#" + (display.hashCode() and 0xFFFF).toString(16)
                    unknownPatterns[key] = (unknownPatterns[key] ?: 0) + 1
                }
                val track = Track(id,title,cleanArtist,
                    meta(c.getString(iAlbum)).orEmpty(),
                    c.getLong(2),c.getLong(3),modified,albumId,
                    ContentUris.withAppendedId(uri,id).toString(),
                    catalogGenre = metaGenre)
                val d0 = System.nanoTime(); val genre = track.tags.genre; detectNs += System.nanoTime() - d0
                if (genre == "نامشخص") unknownGenre++
                cacheEdit.putString(cacheKey, org.json.JSONObject()
                    .put("t", title).put("a", cleanArtist).put("al", track.album)
                    .put("g", metaGenre ?: "").toString())
                files.add(track)
            }
        }
        cacheEdit.apply()
        val n = files.size.coerceAtLeast(1)
        fun pct(v: Int) = Math.round(v * 1000.0 / n) / 10.0
        val stages = org.json.JSONObject()
            .put("queryMs", queryMs)
            .put("metadataMs", metaNs / 1_000_000)
            .put("parseMs", parseNs / 1_000_000)
            .put("detectMs", detectNs / 1_000_000)
        val slowest = listOf("query" to queryMs, "metadata" to metaNs / 1_000_000,
            "parse" to parseNs / 1_000_000, "detect" to detectNs / 1_000_000)
            .maxByOrNull { it.second }?.first ?: ""
        lastStats = org.json.JSONObject()
            .put("type", "local_scan").put("totalMs", ms(t0)).put("count", files.size)
            .put("stages", stages).put("slowestStage", slowest)
            .put("cacheHit", cacheHit).put("cacheMiss", cacheMiss)
            .put("metaTitlePct", pct(hasTitle)).put("metaArtistPct", pct(hasArtist))
            .put("metaAlbumArtistPct", pct(hasAlbumArtist)).put("metaGenrePct", pct(hasGenre))
            .put("unknownArtist", unknownArtist).put("unknownGenre", unknownGenre)
            .put("coverPresentPct", pct(coverPresent))
            .put("parseFailures", org.json.JSONObject(parseFail as Map<*,*>))
            .put("unknownPatterns", org.json.JSONArray(
                unknownPatterns.entries.sortedByDescending { it.value }.take(8).map {
                    org.json.JSONObject().put("pattern", it.key).put("count", it.value) }))
            .put("backgroundThread", Thread.currentThread().name != "main")
        return files
    }
}
