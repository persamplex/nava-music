package ir.nava.music

/** Show only credited names already present in the track metadata. */
internal object ArtistTrackCredits {
    private val guests = Regex("""(?i)(?:\(|\[|\b)(?:feat\.?|ft\.?|featuring)\s+([^\)\]]+)""")
    fun names(artist: String,title: String): List<String> {
        val explicit = guests.findAll(title).map { it.groupValues[1].substringBefore(" - ").trim() }.toList()
        return (ArtistShelf.names(artist) + explicit.flatMap(ArtistShelf::names))
            .distinctBy(ArtistNames::primary)
    }
    fun display(artist: String,title: String) = names(artist,title).joinToString("  ·  ")
}
