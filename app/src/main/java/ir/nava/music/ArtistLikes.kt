package ir.nava.music

import android.content.Context
import org.json.JSONArray

/** Device-local artist favorites, independent of the song-like store. */
internal object ArtistLikes {
    private const val PREFS = "nava_artist_likes"
    private const val KEY = "artists"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun updateNames(current: List<String>, rawName: String): List<String> {
        val display = ArtistShelf.names(rawName).singleOrNull() ?: return current
        val key = ArtistNames.primary(display)
        // A Persian/Latin alias toggles the same artist, not a second favorite.
        val present = current.any { ArtistNames.primary(it) == key }
        val remaining = current.filterNot { ArtistNames.primary(it) == key }
        return if (present) remaining else listOf(display) + remaining
    }

    @Synchronized fun names(context: Context): List<String> = runCatching {
        val json = JSONArray(prefs(context).getString(KEY, "[]"))
        (0 until json.length()).mapNotNull { ArtistShelf.names(json.optString(it)).singleOrNull() }
            .distinctBy(ArtistNames::primary)
    }.getOrDefault(emptyList())

    @Synchronized fun isLiked(context: Context, name: String): Boolean =
        names(context).any { ArtistNames.same(it, name) }

    @Synchronized fun toggle(context: Context, name: String): Boolean {
        val next = updateNames(names(context), name)
        prefs(context).edit().putString(KEY, JSONArray(next).toString()).apply()
        return next.any { ArtistNames.same(it, name) }
    }
}
