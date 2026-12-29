package ir.nava.music

import java.io.File
import java.security.MessageDigest

/** App-private, bounded disk LRU. Keys are canonical artist IDs, never file paths. */
internal class ArtistPortraitDiskCache(
    private val directory: File,
    private val maxBytes: Long = 24L * 1024 * 1024,
    private val maxEntries: Int = 256,
    private val entryLimit: Int = 1_048_576
) {
    private val entryName = Regex("^[a-f0-9]{64}\\.img$")
    private fun entry(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory,"$hash.img")
    }
    @Synchronized fun read(key: String): ByteArray? = runCatching {
        val file = entry(key)
        if (!file.isFile) return@runCatching null
        if (file.length() !in 1L..entryLimit.toLong()) { file.delete(); return@runCatching null }
        val bytes = file.readBytes()
        if (bytes.size !in 1..entryLimit) { file.delete(); return@runCatching null }
        file.setLastModified(System.currentTimeMillis())
        bytes
    }.getOrNull()
    @Synchronized fun remove(key: String) { runCatching { entry(key).delete() } }
    @Synchronized fun write(key: String, data: ByteArray): Boolean {
        if (data.size !in 1..entryLimit || data.size > maxBytes) return false
        return runCatching {
            if (!directory.exists() && !directory.mkdirs()) return@runCatching false
            val destination = entry(key)
            val temp = File.createTempFile("artist_",".tmp",directory)
            try {
                temp.writeBytes(data)
                if (!temp.renameTo(destination)) return@runCatching false
                destination.setLastModified(System.currentTimeMillis())
                prune()
                true
            } finally { temp.delete() }
        }.getOrDefault(false)
    }
    private fun prune() {
        val files = directory.listFiles()?.filter { it.isFile && entryName.matches(it.name) }
            .orEmpty().sortedBy { it.lastModified() }
        var total = files.sumOf { it.length() }; var count = files.size
        for (file in files) {
            if (total <= maxBytes && count <= maxEntries) break
            val size = file.length()
            if (file.delete()) { total -= size; count-- }
        }
    }
}
