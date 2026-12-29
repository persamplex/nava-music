package ir.nava.music

/** Facets use the same locally available estimated tags as the library itself.
 * Keys retain their tag type, so a mood never accidentally matches a genre. */
internal data class LibraryFacet(
    val genre: String? = null,
    val mood: String? = null,
    val style: String? = null
) {
    val key: String get() = listOf(genre.orEmpty(), mood.orEmpty(), style.orEmpty()).joinToString("|")
    val title: String get() = listOfNotNull(
        genre, mood?.let { if (it == "غمگین/دپ") "دپ" else it }, style
    ).joinToString(" · ")
    fun matches(tags: Tags): Boolean =
        (genre == null || tags.genre == genre) &&
        (mood == null || mood in tags.moods) &&
        (style == null || style in tags.styles)
}

internal object LibraryFilters {
    fun choices(tags: Iterable<Tags>, selected: String = ""): List<LibraryFacet> {
        val counts = mutableMapOf<LibraryFacet, Int>()
        fun bump(f: LibraryFacet) { counts[f] = (counts[f] ?: 0) + 1 }
        fun String.known() = isNotBlank() && this != "نامشخص"
        for (t in tags) {
            val genre = t.genre.takeIf { it.known() }
            val moods = t.moods.filter { it.known() }.distinct()
            val styles = t.styles.filter { it.known() }.distinct()
            if (genre != null) {
                bump(LibraryFacet(genre = genre))
                moods.forEach { bump(LibraryFacet(genre = genre, mood = it)) }
            }
            moods.forEach { bump(LibraryFacet(mood = it)) }
            styles.forEach { bump(LibraryFacet(style = it)) }
        }
        val sorted = counts.entries.sortedWith(
            compareByDescending<Map.Entry<LibraryFacet, Int>> { it.value }.thenBy { it.key.title }
        )
        val combined = sorted.filter { it.key.genre != null && it.key.mood != null }
            .take(4).map { it.key }
        val moods = sorted.filter { it.key.genre == null && it.key.mood != null }.map { it.key }
        val genres = sorted.filter { it.key.genre != null && it.key.mood == null }.map { it.key }
        val styles = sorted.filter { it.key.style != null }.map { it.key }
        // Put mood and mixed mood/genre cards first; retain every real simple
        // facet. Keep a selected mixed facet visible if its ranking changes.
        val result = (moods + combined + genres + styles).distinct()
        return if (selected.isEmpty() || result.any { it.key == selected }) result
            else result + sorted.firstOrNull { it.key.key == selected }?.key.let { listOfNotNull(it) }
    }
}
