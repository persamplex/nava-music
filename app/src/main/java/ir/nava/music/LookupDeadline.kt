package ir.nava.music

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** Shared wall-clock budget for one metadata lookup; not a media transfer timer. */
internal class LookupDeadline(budgetMs: Long, private val nanoTime: () -> Long = System::nanoTime) {
    private val start = nanoTime()
    private val budget = budgetMs.coerceAtLeast(1)
    fun remaining(): Long = (budget-TimeUnit.NANOSECONDS.toMillis(nanoTime()-start)).coerceAtLeast(0)
    fun timeout(cap: Int = Int.MAX_VALUE): Int {
        val time = remaining()
        if (time <= 0) throw SocketTimeoutException("Lookup deadline")
        return minOf(time,cap.toLong()).coerceAtLeast(1).toInt()
    }
    fun body(connection: HttpURLConnection): String {
        connection.readTimeout=timeout()
        return connection.inputStream.use { input ->
            val result=ByteArrayOutputStream()
            val buffer=ByteArray(8192)
            while(true) {
                connection.readTimeout=timeout()
                val n=input.read(buffer)
                if(n<0)break
                if(result.size()+n>2_000_000)throw java.io.IOException("Metadata response too large")
                result.write(buffer,0,n)
            }
            timeout() // response arriving after budget is not treated as current
            result.toString("UTF-8")
        }
    }
    companion object {
        /** The API already searches normalized variants. Avoid repeats differing
         * only in punctuation/spacing, and never dispatch four serial lookups. */
        fun distinctQueries(values: List<String>): List<String> = values
            .filter { it.isNotBlank() }.distinctBy {
                it.lowercase().filter(Char::isLetterOrDigit)
            }.take(2)
    }
}
