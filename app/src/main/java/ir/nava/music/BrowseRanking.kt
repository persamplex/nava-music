package ir.nava.music

/** Complete, bounded-to-known-data browsing. Favorites first, then the current
 * listening profile, recent plays, suggestions, and all remaining library artists. */
internal object BrowseRanking {
    fun artists(liked: List<String>, taste: List<String>, recent: List<String>,
                suggestions: List<String>, library: List<String>): List<String> {
        val result = linkedMapOf<String,String>()
        fun add(names: List<String>) = names.forEach { raw ->
            ArtistShelf.names(raw).forEach { name -> result.putIfAbsent(ArtistNames.primary(name),name) }
        }
        add(liked); add(taste); add(recent); add(suggestions)
        val counts = linkedMapOf<String,Pair<String,Int>>()
        library.flatMap(ArtistShelf::names).forEach { name ->
            val key = ArtistNames.primary(name); val previous = counts[key]
            counts[key] = (previous?.first ?: name) to ((previous?.second ?: 0) + 1)
        }
        add(counts.values.sortedWith(compareByDescending<Pair<String,Int>> { it.second }
            .thenBy { it.first.lowercase() }).map { it.first })
        return result.values.toList()
    }

    fun rankedLabels(known: Iterable<String>, observed: Iterable<String>,
                     taste: List<Pair<String,Double>>): List<String> {
        val counts = observed.groupingBy { it }.eachCount()
        val scores = taste.toMap()
        return (taste.map { it.first } + known + counts.keys).distinct()
            .filter { it.isNotBlank() && it != "نامشخص" }
            .sortedWith(compareByDescending<String> { scores[it] ?: 0.0 }
                .thenByDescending { counts[it] ?: 0 }.thenBy { it })
    }
}
