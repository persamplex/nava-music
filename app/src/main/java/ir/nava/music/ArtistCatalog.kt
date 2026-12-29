package ir.nava.music

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Catalog-only artist entries. Deliberately no preview/audio URL or playable Track. */
internal data class ArtistCatalogSong(
    val title: String,
    val artist: String,
    val officialUrl: String?,
    val artworkUrl: String?
)

internal object ArtistCatalog {
    private val detailPath = Regex("^/[a-zA-Z]{2}/(?:album|song)/[^/]+/(?:id)?[0-9]+/?$")
    private val imagePath = Regex("^/image/thumb/.+\\.(?:jpe?g|png|webp)$", RegexOption.IGNORE_CASE)
    private val cache = object : LinkedHashMap<String,Pair<Long,List<ArtistCatalogSong>>>(32,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,Pair<Long,List<ArtistCatalogSong>>>?) = size > 64
    }
    private const val TTL = 15 * 60_000L

    private fun safeUrl(raw: String, host: (String) -> Boolean, path: Regex): URI? = runCatching {
        val uri = URI(raw)
        val h = uri.host?.lowercase() ?: return@runCatching null
        uri.takeIf { it.scheme == "https" && host(h) && it.userInfo == null &&
            (it.port == -1 || it.port == 443) && it.fragment == null && path.matches(it.path) }
    }.getOrNull()

    internal fun officialUrl(raw: String): String? =
        safeUrl(raw,{ it == "music.apple.com" || it == "itunes.apple.com" },detailPath)?.toASCIIString()

    internal fun imageUrl(raw: String): String? =
        safeUrl(raw,{ it.endsWith(".mzstatic.com") },imagePath)
            ?.takeIf { it.rawQuery == null }?.toASCIIString()

    internal fun parse(body: String, artistName: String): List<ArtistCatalogSong> {
        // Ignore previewUrl and any other media stream field. Only title, artist,
        // artwork and a verified ordinary Apple product-detail page are mapped.
        val results = JSONObject(body).getJSONArray("results")
        val accepted = mutableListOf<ArtistCatalogSong>()
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val title = r.optString("trackName").trim()
            val artist = r.optString("artistName").trim()
            if (r.optString("kind") != "song" || title.isBlank() ||
                !ArtistShelf.matches(artist,artistName)) continue
            accepted.add(ArtistCatalogSong(title,artist,
                officialUrl(r.optString("trackViewUrl")), imageUrl(r.optString("artworkUrl100"))))
        }
        // Prefer the matching entry with a detail link when duplicate catalog titles occur.
        return accepted.sortedByDescending { it.officialUrl != null }
            .distinctBy { ArtistNames.canonTitle(it.title) }
    }

    // Only use official preview references already returned by the existing
    // Explore catalogs. This is a playback-only view, not an acquisition path.
    internal fun validPreviewReference(raw: String): Boolean = runCatching {
        val uri = URI(raw)
        uri.scheme == "https" && uri.userInfo == null && (uri.port == -1 || uri.port == 443) &&
            uri.fragment == null && uri.host?.lowercase() in setOf("audio-ssl.itunes.apple.com", "cdnt-preview.dzcdn.net") &&
            uri.path.isNotBlank()
    }.getOrDefault(false)

    private val deezerCover = Regex("""^/images/cover/[0-9a-fA-F]{32}/[^/]+\.(?:jpe?g|png|webp)$""",RegexOption.IGNORE_CASE)
    private fun safeCover(raw: String?): String? {
        if (raw == null) return null
        return imageUrl(raw) ?: safeUrl(raw,{ it == "dzcdn.net" || it.endsWith(".dzcdn.net") },deezerCover)
            ?.takeIf { it.rawQuery == null }?.toASCIIString()
    }

    internal fun selectPreviews(artist: String, tracks: List<Track>): List<Track> = tracks
        .filter { it.isPreview && ArtistShelf.matches(it.artist,artist) &&
            it.title.isNotBlank() && validPreviewReference(it.uri) }
        .distinctBy { ArtistNames.canonTitle(it.title) }
        .map { it.copy(streamOnly = true, artworkUrl = safeCover(it.artworkUrl)) }

    fun previewRows(artist: String): List<Track> {
        // Existing Explore searches vendor-supplied metadata; it does not open
        // the audio. The existing PlayerService is invoked only by a user's tap.
        val queries = ArtistNames.catalogNames(artist)
        for (q in queries) {
            val rows = selectPreviews(artist,Explore.search(q,100))
            if (rows.isNotEmpty()) return rows
        }
        return emptyList()
    }

    fun load(artist: String): List<ArtistCatalogSong> {
        val key = ArtistNames.primary(artist)
        synchronized(cache) {
            cache[key]?.let { (at, hit) -> if (System.currentTimeMillis() - at < TTL) return hit }
        }
        LookupPacer.apple.acquire(true)
        val url = URL("https://itunes.apple.com/search?media=music&entity=song&attribute=artistTerm&limit=50&term=" +
            URLEncoder.encode(artist,"UTF-8"))
        val conn = url.openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 6000; conn.readTimeout = 8000
        conn.setRequestProperty("User-Agent","Nava/3.20")
        conn.setRequestProperty("Accept","application/json")
        val body = try {
            val code = conn.responseCode
            if (code == 429) LookupPacer.apple.throttle(conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 60L)
            if (code != 200) throw IOException("Artist catalog HTTP $code")
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    if (out.size() + n > 2_097_152) throw IOException("Artist catalog response too large")
                    out.write(buffer,0,n)
                }
                out.toString("UTF-8")
            }
        } finally { conn.disconnect() }
        return parse(body,artist).also { synchronized(cache) { cache[key] = System.currentTimeMillis() to it } }
    }
}
