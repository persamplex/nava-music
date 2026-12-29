package ir.nava.music

import java.net.URI
import java.net.URL
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.json.JSONObject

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

/** Only explicit artist pictures from Deezer artist metadata.
 * Never substitute an album cover or store audio. */
internal object ArtistPortraits {
    private data class Portrait(val thumb: String, val large: String)
    private val images = object : LinkedHashMap<String,Portrait>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,Portrait>?) = size > 256
    }
    private val artistPath = Regex("""^/images/artist/[0-9a-fA-F]{32}/[^/]+\.(?:jpe?g|png|webp)$""", RegexOption.IGNORE_CASE)

    internal fun validImageUrl(raw: String): Boolean = runCatching {
        val uri = URI(raw)
        val host = uri.host?.lowercase() ?: return false
        uri.scheme == "https" && (host == "dzcdn.net" || host.endsWith(".dzcdn.net")) &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
            uri.rawQuery == null && uri.fragment == null && artistPath.matches(uri.path) &&
            !uri.path.contains("/d41d8cd98f00b204e9800998ecf8427e/",ignoreCase = true)
    }.getOrDefault(false)

    @Synchronized fun remember(name: String, urls: List<String>) {
        // A portrait belongs to one identified artist, not a compilation or collaboration.
        val artist = ArtistShelf.names(name).singleOrNull() ?: return
        val picture = urls.firstOrNull(::validImageUrl) ?: return
        // Current provider supplies medium/small/big in that order.
        // The page can use the existing big image without requesting another artist lookup.
        val large = urls.getOrNull(2)?.takeIf(::validImageUrl) ?: picture
        images[ArtistNames.primary(artist)] = Portrait(picture,large)
    }

    // Only exact, unambiguous identity matches from the artist-only endpoint.
    internal fun selectPicture(body: String,name: String): List<String> {
        val key = ArtistNames.primary(name)
        if (key.isBlank() || ArtistShelf.names(name).size != 1) return emptyList()
        val data = JSONObject(body).getJSONArray("data")
        val matches = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            .filter { row -> row.optLong("id") > 0 &&
                ArtistShelf.names(row.optString("name")).singleOrNull()?.let(ArtistNames::primary) == key }
            .distinctBy { it.optLong("id") }
        val selected = matches.singleOrNull() ?: return emptyList()
        return listOf("picture_medium","picture_small","picture_big").map { selected.optString(it) }
    }

    @Volatile private var providerBackoffUntil = 0L

    /** Look up only the artist's picture metadata. No track/preview request. */
    fun lookup(name: String, force: Boolean = false): Boolean {
        if (!force && picture(name) != null) return true
        val key = ArtistNames.primary(name)
        if (key.isBlank() || ArtistShelf.names(name).size != 1) return false
        if (System.currentTimeMillis() < providerBackoffUntil) throw IOException("Artist metadata cooling down")
        val queries = ArtistNames.portraitCatalogNames(name).distinctBy { it.lowercase() }.take(3)
        for (query in queries) {
            val url = URL("https://api.deezer.com/search/artist?limit=8&q=" + URLEncoder.encode(query,"UTF-8"))
            val conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 4000; conn.readTimeout = 5000
            conn.setRequestProperty("User-Agent","Nava/3.23")
            conn.setRequestProperty("Accept","application/json")
            val body = try {
                val code = conn.responseCode
                if (code == 429 || code == 503) {
                    val retry = conn.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(30,600) ?: 60L
                    providerBackoffUntil = System.currentTimeMillis() + retry * 1000
                }
                if (code != 200) throw IOException("Artist metadata HTTP $code")
                conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream(); val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        if (out.size() + n > 524288) throw IOException("Artist metadata too large")
                        out.write(buf,0,n)
                    }
                    out.toString("UTF-8")
                }
            } catch (failure: IOException) {
                providerBackoffUntil = maxOf(providerBackoffUntil,System.currentTimeMillis() + 10_000L)
                throw failure
            } finally { conn.disconnect() }
            // Every alias result is validated against the original identity,
            // never against a loosely matching search term.
            val exact = selectPicture(body,name)
            if (exact.any(::validImageUrl)) {
                remember(name,exact)
                return true
            }
        }
        return false
    }

    @Synchronized fun picture(name: String, large: Boolean = false): String? {
        val known = images[ArtistNames.primary(name)]
        if (known != null) return if (large) known.large else known.thumb
        val seed = VerifiedArtistPortraits.urls(name)
        return if (large) seed.getOrNull(2)?.takeIf(::validImageUrl) ?: seed.firstOrNull(::validImageUrl)
            else seed.firstOrNull(::validImageUrl)
    }
}
