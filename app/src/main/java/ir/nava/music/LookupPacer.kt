package ir.nava.music

import android.os.SystemClock
import java.io.IOException

/** Space request starts independently for each catalog, without serializing network I/O. */
internal class LookupPacer(private val interval: Long) {
    private var next = 0L
    @Synchronized fun reserve(now: Long): Long {
        if (next > now) return next - now
        next = now + interval
        return 0
    }
    @Synchronized fun throttle(seconds: Long) {
        next = maxOf(next,SystemClock.elapsedRealtime() + seconds.coerceIn(60,3600)*1000)
    }
    private val foreground = java.util.concurrent.atomic.AtomicInteger()
    private val queue = java.util.concurrent.locks.ReentrantLock(true)
    fun acquire(interactive: Boolean = false) {
        if (interactive) foreground.incrementAndGet()
        try {
            if (!interactive) queue.lockInterruptibly()
            try { awaitTurn(interactive) } finally { if (!interactive) queue.unlock() }
        } finally { if (interactive) foreground.decrementAndGet() }
    }
    private fun awaitTurn(interactive: Boolean) {
        while (true) {
            if (!interactive && (foreground.get() > 0 || activeLookups.get() > 0)) { Thread.sleep(100); continue }
            val wait = reserve(SystemClock.elapsedRealtime())
            if (wait == 0L) return
            if (wait > interval) throw IOException("Catalog cooldown")
            Thread.sleep(wait)
        }
    }
    companion object {
        val apple = LookupPacer(700)
        // The independent title-only endpoint allows 20 cold requests per minute.
        val persian = LookupPacer(3200)
        private val activeLookups = java.util.concurrent.atomic.AtomicInteger()
        fun <T> foregroundLookup(block: () -> T): T {
            activeLookups.incrementAndGet()
            try { return block() } finally { activeLookups.decrementAndGet() }
        }
    }
}
