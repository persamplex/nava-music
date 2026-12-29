package ir.nava.music

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore.Audio.Media as Audio

object Library {
    private val spam = Regex("""(?i)(?:https?://|www\.|@)[^\s\])]+|[\p{L}\d-]+(?:\.[\p{L}\d-]+)*\.(?:com|ir|net|org|io|co|me|biz|info|music|xyz|cc|site|download|pro|vip|us|in|top|tv|de|ru)\b[^\s\])]*|\b(?:128|192|256|320)\s*(?:kbps|k)\b""")
    private val suffix = Regex("""(?i)(?:[\s|–—-]+(?:128|192|256|320|upmusics?|musics?[- ]?fa|musicdel|musicday|nex1music|rozmusic|downloadmusic|melovaz|musico))+$""")
    fun names(filename: String): Pair<String,String> {
        val clean = filename.replace(Regex("""(?i)\.(mp3|wav|flac|m4a|ogg|opus|aac|wma|amr)$"""),"")
            .replace('_',' ').replace(Regex("""^\d{13}-"""),"")
            .replace(spam," ").replace(Regex("""\[\s*]|\(\s*\)""")," ")
            .replace(Regex("""^(?:0\d[. -]+|\d{1,2}[.]\s+)(?=\p{L})"""),"")
            .replace(Regex("""\s+""")," ").trim(' ','-','|','–','—')
            .replace(suffix,"").replace(Regex("""(?i)^ahang[- ]+jadid[- ]*"""),"")
        val parts = clean.split(Regex("""\s*[-–—|]\s+|\s+[-–—|]\s*"""),limit=2)
        val split = if (parts.size == 1 && clean.count { it == '-' } == 1) clean.split('-') else parts
        val artist = if (split.size == 2) split.first().trim().ifBlank { "نامشخص" } else "نامشخص"
        if (artist == "نامشخص") ArtistNames.fromTitle(clean.replace('-', ' '))?.let { return it }
        return artist to split.last().replace('-', ' ').trim().ifBlank { "نامشخص" }
    }
    private val featRe = Regex("""(?i)[\(\[]?\s*(?:feat\.?|ft\.?|featuring)\s+([^\)\]]+)[\)\]]?""")
    private fun meta(v: String?) = v?.trim()?.takeIf {
        it.isNotBlank() && !it.equals("<unknown>", true) && it != "نامشخص" && it.length < 120 }
    fun read(context: Context): List<Track> {
        val uri = Audio.EXTERNAL_CONTENT_URI
        // MediaStore metadata first (title/artist/album-artist/genre), filename as fallback.
        val cols = arrayOf(Audio._ID,Audio.DISPLAY_NAME,Audio.DURATION,Audio.DATE_ADDED,Audio.DATE_MODIFIED,Audio.ALBUM_ID,
            Audio.TITLE,Audio.ARTIST,Audio.ALBUM,Audio.ALBUM_ARTIST,"genre")
        val query = "(is_music != 0 OR (is_alarm=0 AND is_ringtone=0 AND is_notification=0 AND is_podcast=0))"
        val files = mutableListOf<Track>()
        val cursor = try { context.contentResolver.query(uri,cols,query,null,"date_added DESC, _id DESC") }
            catch (e: Exception) { null }
        cursor?.use { c ->
            fun col(name: String) = c.getColumnIndex(name)
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val (fileArtist,fileTitle) = names(c.getString(1).orEmpty())
                var title = meta(c.getString(col(Audio.TITLE))) ?: fileTitle
                var artist = meta(c.getString(col(Audio.ARTIST)))
                    ?: meta(c.getString(col(Audio.ALBUM_ARTIST))) ?: fileArtist
                // extract feat. credits from title into artist, keep clean title
                featRe.find(title)?.let { m ->
                    val guest = m.groupValues[1].trim()
                    if (guest.isNotBlank() && artist != "نامشخص" &&
                        !artist.contains(guest, true)) artist = "$artist feat. $guest"
                    title = title.replace(m.value, " ").replace(Regex("""\s+""")," ").trim(' ','-')
                }
                if (title.isBlank()) title = fileTitle
                files.add(Track(id,title,KB.cleanArtist(artist),
                    meta(c.getString(col(Audio.ALBUM))).orEmpty(),
                    c.getLong(2),c.getLong(3),c.getLong(4),c.getLong(5),
                    ContentUris.withAppendedId(uri,id).toString(),
                    catalogGenre = meta(c.getString(col("genre")))))
            }
        }
        return files
    }
}
