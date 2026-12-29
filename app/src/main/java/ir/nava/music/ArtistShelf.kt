package ir.nava.music

import java.net.URI

/** Artist names used by the shelf and artist page. All ranking is on-device. */
internal object ArtistShelf {
    private val unknown = setOf("نامشخص", "unknown", "variousartists", "various", "هنرمندانمختلف")
    private val parentheticalCredit = Regex("""(?i)\s*(?:\(|\[)\s*(?:feat\.?|ft\.?|featuring)\s+""")
    private val creditSeparator = Regex("""(?i)\s*(?:[,،&/+;]|\s+[-–—|]\s+|(?:\s+(?:x|و|featuring|feat|ft)\.?\s+))\s*""")

    fun names(raw: String): List<String> {
        val normalized = raw.replace(parentheticalCredit, " feat ")
        return creditSeparator.split(normalized)
            .map { it.trim().trim('(', ')', '[', ']').trim() }
            .filter { it.isNotBlank() && ArtistNames.primary(it) !in unknown && ArtistNames.primary(it).isNotBlank() }
            .distinctBy(ArtistNames::primary)
    }

    fun recommend(played: List<String>, taste: List<String>, suggestions: List<String>): List<String> {
        val out = linkedMapOf<String,String>()
        fun add(raw: String, max: Int) {
            for (name in names(raw)) {
                if (out.size >= max) break
                out.putIfAbsent(ArtistNames.primary(name), name)
            }
        }
        // Recent play history first, then established taste, then artists
        // from the already-ranked Explore suggestions. Fill unused slots.
        played.forEach { add(it, 2) }
        taste.forEach { add(it, 4) }
        suggestions.forEach { add(it, 8) }
        (played + taste).forEach { add(it, 8) }
        return out.values.toList()
    }

    fun matches(artistCredits: String, name: String): Boolean {
        val key = ArtistNames.primary(name)
        return key.isNotBlank() && key !in unknown &&
            (key in ArtistNames.credits(artistCredits) ||
                names(artistCredits).any { ArtistNames.primary(it) == key })
    }

    fun initials(name: String): String =
        name.split(Regex("""\s+""")).filter { it.isNotBlank() }.take(2)
            .mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("").ifBlank { "♪" }
}

/** Only explicit artist pictures from existing Deezer response metadata.
 *  Never substitute an album cover, issue an artist query, or store audio. */
internal object ArtistPortraits {
    private val images = object : LinkedHashMap<String,String>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,String>?) = size > 256
    }
    private val artistPath = Regex("""^/images/artist/[0-9a-fA-F]{32}/[^/]+\.(?:jpe?g|png|webp)$""", RegexOption.IGNORE_CASE)

    internal fun validImageUrl(raw: String): Boolean = runCatching {
        val uri = URI(raw)
        val host = uri.host?.lowercase() ?: return false
        uri.scheme == "https" && (host == "dzcdn.net" || host.endsWith(".dzcdn.net")) &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
            uri.rawQuery == null && uri.fragment == null && artistPath.matches(uri.path)
    }.getOrDefault(false)

    @Synchronized fun remember(name: String, urls: List<String>) {
        // A portrait belongs to one identified artist, not a compilation or collaboration.
        val artist = ArtistShelf.names(name).singleOrNull() ?: return
        val picture = urls.firstOrNull(::validImageUrl) ?: return
        images[ArtistNames.primary(artist)] = picture
    }

    @Synchronized fun picture(name: String): String? = images[ArtistNames.primary(name)]
}
