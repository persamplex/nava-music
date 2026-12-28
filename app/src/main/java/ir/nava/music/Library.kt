package ir.nava.music

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore.Audio.Media as Audio

object Library {
    fun read(context: Context): List<Track> {
        val uri = Audio.EXTERNAL_CONTENT_URI
        val cols = listOf(Audio._ID, Audio.TITLE, Audio.ARTIST, Audio.ALBUM, Audio.DURATION,
            Audio.DATE_ADDED, Audio.DATE_MODIFIED, Audio.ALBUM_ID, Audio.DISPLAY_NAME)
        val query = "(is_music != 0 OR (is_alarm=0 AND is_ringtone=0 AND is_notification=0 AND is_podcast=0))"
        fun cursor(withGenre: Boolean) = context.contentResolver.query(uri,
            (if (withGenre) cols + "genre" else cols).toTypedArray(), query, null, "date_added DESC, _id DESC")
        val rows = try { cursor(Build.VERSION.SDK_INT >= 30) } catch (_: IllegalArgumentException) { cursor(false) }
        val files = mutableListOf<Track>()
        rows?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val file = c.getString(8).orEmpty().substringBeforeLast('.')
                    .replace(Regex("""^\d{13}-"""), "").replace('_',' ')
                val parts = file.split(Regex("""\s+[-–—]\s+"""),limit=2)
                val artist = c.getString(2)?.takeUnless { it.isBlank() || it.lowercase() in
                    setOf("<unknown>", "unknown", "unknown artist","نامشخص") }
                    ?: parts.firstOrNull()?.takeIf { parts.size == 2 }.orEmpty()
                val title = c.getString(1)?.takeUnless { it.isBlank() || it.contains(file) || it.startsWith("<unknown>") }
                    ?: parts.last().ifBlank { "نامشخص" }
                files.add(Track(id,title,KB.cleanArtist(artist),c.getString(3).orEmpty(),c.getLong(4),
                    c.getLong(5),c.getLong(6),c.getLong(7),ContentUris.withAppendedId(uri,id).toString(),
                    catalogGenre = if (c.columnCount > 9) c.getString(9) else null))
            }
        }
        return files
    }

    // Only read missing embedded tags once per file revision, off the UI thread.
    fun enrich(context: Context, files: List<Track>, active: () -> Boolean): List<Track> {
        val cache = context.getSharedPreferences("genres_v1", Context.MODE_PRIVATE)
        val editor = cache.edit()
        val result = files.map { t ->
            if (!active() || !t.catalogGenre.isNullOrBlank()) return@map t
            val key = "${t.id}:${t.dateModifiedSec}"
            val genre = cache.getString(key,null) ?: run {
                val tag = runCatching {
                    val reader = MediaMetadataRetriever()
                    try {
                        reader.setDataSource(context,android.net.Uri.parse(t.uri))
                        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
                    } finally { reader.release() }
                }.getOrNull() ?: return@map t
                editor.putString(key,tag)
                tag
            }
            if (genre.isBlank()) t else t.copy(catalogGenre = genre)
        }
        editor.apply()
        return result
    }
}
