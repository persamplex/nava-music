package ir.nava.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.io.File
import java.util.concurrent.Executors

/**
 * Opened artist pages, visible grid cards and the small ranked shelf share
 * one lookup per canonical identity. Only verified artist-image bytes are
 * saved, not media URLs, library paths or audio.
 */
internal class ArtistPortraitLoader(context: Context) {
    private val disk = ArtistPortraitDiskCache(File(context.applicationContext.filesDir,"artist-portraits-v1"))
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newFixedThreadPool(2)
    private val lock = Any()
    private val memory = object : LruCache<String,Bitmap>(8 * 1024) {
        override fun sizeOf(key: String,value: Bitmap) = maxOf(1,value.byteCount/1024)
    }
    private data class Waiter(val target: Int,val callback:(Bitmap?) -> Unit)
    private data class Job(val key: String,val name: String,var priority: Int,val order: Long,
                           val waiters: MutableList<Waiter>)
    private data class Result(val bytes: ByteArray?,val retryMs: Long)
    private val pending = linkedMapOf<String,Job>()
    private val active = mutableMapOf<String,Job>()
    private val negative = object : LinkedHashMap<String,Long>(64,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,Long>?) = size > 256
    }
    private var sequence = 0L
    private var closed = false

    fun retryDelay(name: String): Long = synchronized(lock) {
        ((negative[ArtistNames.primary(name)] ?: 0L) - System.currentTimeMillis()).coerceAtLeast(2_000L)
    }
    private fun memoryKey(key: String,target: Int) = "$key@$target"
    private fun deliver(waiter: Waiter,bitmap: Bitmap?) { main.post { waiter.callback(bitmap) } }

    fun load(name: String, pixels: Int, priority: Int, done: (Bitmap?) -> Unit) {
        val artist = ArtistShelf.names(name).singleOrNull()
        val target = pixels.coerceIn(48,768)
        if (artist == null) { main.post { done(null) }; return }
        val key = ArtistNames.primary(artist)
        val waiter = Waiter(target,done)
        memory[memoryKey(key,target)]?.let { deliver(waiter,it); return }
        synchronized(lock) {
            if (closed || System.currentTimeMillis() < (negative[key] ?: 0L)) {
                deliver(waiter,null); return
            }
            val current = active[key] ?: pending[key]
            if (current != null) {
                current.priority = maxOf(current.priority,priority)
                // A fast-scrolling grid cannot accumulate callbacks indefinitely.
                if (current.waiters.size >= 16) deliver(current.waiters.removeAt(0),null)
                current.waiters.add(waiter)
                return
            }
            if (pending.size >= 24) {
                // Prefer newest visible cards over stale queued grid cells;
                // hero and ranked shelf are not crowded out by the grid.
                val victim = pending.values.minWithOrNull(compareBy<Job> { it.priority }.thenBy { it.order })
                if (victim == null || victim.priority > priority) { deliver(waiter,null); return }
                pending.remove(victim.key)
                victim.waiters.forEach { deliver(it,null) }
            }
            pending[key] = Job(key,artist,priority,++sequence,mutableListOf(waiter))
            pump()
        }
    }
    // Called while holding lock. Exactly two workers; nothing else is queued
    // in the executor beyond the currently active jobs.
    private fun pump() {
        while (!closed && active.size < 2 && pending.isNotEmpty()) {
            val job = pending.values.maxWithOrNull(compareBy<Job> { it.priority }.thenBy { it.order }) ?: break
            pending.remove(job.key); active[job.key] = job
            work.execute {
                val result = runCatching { resolve(job) }.getOrElse { Result(null,45_000L) }
                val waiters = synchronized(lock) {
                    active.remove(job.key)
                    if (result.bytes == null && result.retryMs > 0)
                        negative[job.key] = System.currentTimeMillis() + result.retryMs
                    else negative.remove(job.key)
                    val copy = job.waiters.toList()
                    pump()
                    copy
                }
                val decoded = mutableMapOf<Int,Bitmap?>()
                waiters.forEach { waiter ->
                    val bitmap = result.bytes?.let { bytes ->
                        decoded.getOrPut(waiter.target) { decode(bytes,waiter.target) }
                    }
                    if (bitmap != null) memory.put(memoryKey(job.key,waiter.target),bitmap)
                    deliver(waiter,bitmap)
                }
            }
        }
    }
    private fun resolve(job: Job): Result {
        disk.read(job.key)?.let { bytes ->
            if (decode(bytes,64) != null) return Result(bytes,0)
            disk.remove(job.key)
        }
        val found = ArtistPortraits.lookup(job.name)
        if (!found) return Result(null,30 * 60_000L) // genuine no match
        val attempted = mutableSetOf<String>()
        fun tryPortrait(): ByteArray? {
            val urls = listOfNotNull(ArtistPortraits.picture(job.name,true),ArtistPortraits.picture(job.name))
                .distinct()
            for (url in urls) {
                if (!attempted.add(url)) continue
                val bytes = runCatching { image(url) }.getOrNull() ?: continue
                if (decode(bytes,64) == null) continue
                disk.write(job.key,bytes)
                return bytes
            }
            return null
        }
        tryPortrait()?.let { return Result(it,0) }
        // A bootstrap or remembered image URL may have expired.
        // Refresh exact artist metadata once, but do not fetch the same URL again.
        if (ArtistPortraits.lookup(job.name,force = true))
            tryPortrait()?.let { return Result(it,0) }
        return Result(null,45_000L) // transient image/network error
    }
    private fun image(url: String): ByteArray {
        if (!ArtistPortraits.validImageUrl(url)) throw IOException("Unverified artist image")
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 4000; connection.readTimeout = 5000
        connection.setRequestProperty("Accept","image/jpeg,image/png,image/webp")
        try {
            val mime = connection.contentType?.substringBefore(';')?.lowercase()
            if (connection.responseCode != 200 || mime !in setOf("image/jpeg","image/png","image/webp") ||
                connection.contentLengthLong > 1_048_576L) throw IOException("Artist image response refused")
            return connection.inputStream.use { input ->
                val out = ByteArrayOutputStream(); val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    if (out.size() + n > 1_048_576) throw IOException("Artist image too large")
                    out.write(buffer,0,n)
                }
                out.toByteArray()
            }
        } finally { connection.disconnect() }
    }
    private fun decode(bytes: ByteArray,target: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        if (bounds.outWidth !in 48..4096 || bounds.outHeight !in 48..4096 ||
            bounds.outMimeType !in setOf("image/jpeg","image/png","image/webp")) return@runCatching null
        var sample = 1
        while (bounds.outWidth/(sample*2) >= target && bounds.outHeight/(sample*2) >= target) sample *= 2
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
        })
    }.getOrNull()

    fun close() {
        synchronized(lock) {
            closed = true
            pending.clear()
            active.values.forEach { it.waiters.clear() }
            work.shutdownNow()
        }
    }
}
