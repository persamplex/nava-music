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
    fun read(context: Context): List<Track> {
        val uri = Audio.EXTERNAL_CONTENT_URI
        val cols = arrayOf(Audio._ID,Audio.DISPLAY_NAME,Audio.DURATION,Audio.DATE_ADDED,Audio.DATE_MODIFIED,Audio.ALBUM_ID)
        val query = "(is_music != 0 OR (is_alarm=0 AND is_ringtone=0 AND is_notification=0 AND is_podcast=0))"
        val files = mutableListOf<Track>()
        context.contentResolver.query(uri,cols,query,null,"date_added DESC, _id DESC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val (artist,title) = names(c.getString(1).orEmpty())
                files.add(Track(id,title,artist,"",c.getLong(2),c.getLong(3),c.getLong(4),c.getLong(5),
                    ContentUris.withAppendedId(uri,id).toString()))
            }
        }
        return files
    }
}
