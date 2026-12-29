package ir.nava.music

/** Search/filter index over known artists, never a different recommendation order. */
internal object ArtistBrowse {
    data class Evidence(val artistCredits: String, val genre: String)
    data class Entry(val name: String, val genre: String, val searchKeys: Set<String>)

    private fun known(raw: String): String? =
        raw.trim().takeIf { it.isNotEmpty() && it != "نامشخص" }

    /** Strongest genre from the artist's own credited local tracks. KB is a
     * fallback for artists without tagged local tracks and breaks equal counts. */
    fun index(ordered: List<String>, localTracks: List<Evidence>,
              kbGenre: (String) -> String): List<Entry> {
        val counts = mutableMapOf<String,MutableMap<String,Int>>()
        localTracks.forEach { track ->
            val genre = known(track.genre) ?: return@forEach
            ArtistShelf.names(track.artistCredits).forEach { name ->
                val genres = counts.getOrPut(ArtistNames.primary(name)) { mutableMapOf() }
                genres[genre] = (genres[genre] ?: 0) + 1
            }
        }
        return ordered.map { name ->
            val kb = known(kbGenre(name))
            val votes = counts[ArtistNames.primary(name)].orEmpty()
            val strongest = votes.entries.sortedWith(
                compareByDescending<Map.Entry<String,Int>> { it.value }
                    .thenByDescending { it.key == kb }
                    .thenBy { it.key }
            ).firstOrNull()?.key ?: kb.orEmpty()
            Entry(name,strongest,ArtistNames.searchKeys(name))
        }
    }

    /** Only genres represented by a card; highest taste first, then count. */
    fun genres(entries: List<Entry>, taste: List<Pair<String,Double>>): List<String> {
        val counts = entries.mapNotNull { known(it.genre) }.groupingBy { it }.eachCount()
        val scores = taste.toMap()
        return counts.keys.sortedWith(compareByDescending<String> { scores[it] ?: 0.0 }
            .thenByDescending { counts[it] ?: 0 }.thenBy { it })
    }

    fun filter(entries: List<Entry>, query: String, genre: String): List<Entry> {
        val needle = ArtistNames.compact(query)
        return entries.filter { item ->
            (genre.isBlank() || item.genre == genre) &&
                (needle.isBlank() || item.searchKeys.any { it.contains(needle) })
        }
    }
}
