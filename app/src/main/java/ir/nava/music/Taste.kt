package ir.nava.music

import android.content.Context
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

data class Track(
    val id: Long, val title: String, val artist: String, val album: String,
    val durationMs: Long, val dateAddedSec: Long, val dateModifiedSec: Long,
    val albumId: Long, val uri: String, val isPreview: Boolean = false,
    val artworkUrl: String? = null, val catalogGenre: String? = null
) {
    val key get() = if (isPreview) "pv:${artist.lowercase()}|${title.lowercase()}" else "local:$id"
}

data class Tags(val genre: String, val moods: List<String>, val styles: List<String>)

object KB {
    // artist aliases (latin + persian) -> genre, moods, styles
    private val map: Map<List<String>, Tags> = mapOf(
        listOf("amin tijay", "امین تیجی", "neemski", "نیمسکی") to Tags("رپ فارسی", listOf("غمگین/دپ", "عاشقانه"), listOf("ملودیک", "ترپ")),
        listOf("hiphopologist", "هیپ هاپولوژیست", "hip hopologist") to Tags("رپ فارسی", listOf("آرام", "غمگین/دپ"), listOf("ملودیک")),
        listOf("ho3ein", "حصین", "gdaal", "جی دال", "yas", "یاس", "reza pishro", "پیشرو", "sorena", "سورنا", "bahram", "بهرام") to Tags("رپ فارسی", listOf("اعتراضی", "غمگین/دپ"), listOf("فلو تند", "اولداسکول")),
        listOf("tataloo", "امیر تتلو", "amir tataloo") to Tags("رپ فارسی", listOf("عاشقانه", "غمگین/دپ"), listOf("ملودیک")),
        listOf("shayea", "شایع", "poori", "پوری", "vinak", "ویناک", "sijal", "سیجل", "sepehr khalse", "خلسه", "mehrad hidden", "مهراد هیدن", "saman wilson", "سامان ویلسون", "zakhmi", "زخمی", "naji", "ناجی", "amir khalvat", "خلوت", "hamid sefat", "حمید صفت", "fadaei", "فدایی", "hichkas", "هیچکس", "quf", "قاف", "erfan", "عرفان", "sasy", "ساسی") to Tags("رپ فارسی", listOf("گنگ", "انگیزشی"), listOf("ترپ", "فلو تند")),
        listOf("chavoshi", "محسن چاوشی", "yeganeh", "محسن یگانه", "aron afshar", "آرون افشار", "shadmehr", "شادمهر", "ebi", "ابی", "dariush", "داریوش", "googoosh", "گوگوش", "siavash ghomayshi", "سیاوش قمیشی", "alireza talischi", "علیرضا طلیسچی", "behnam bani", "بهنام بانی", "hamed homayoun", "حامد همایون", "mohammad alizadeh", "محمد علیزاده", "ehsan khajeh amiri", "احسان خواجه امیری", "reza sadeghi", "رضا صادقی", "morteza pashaei", "مرتضی پاشایی", "hamid hirad", "حمید هیراد", "sina derakhshandeh", "سینا درخشنده", "masoud sadeghloo", "مسعود صادقلو") to Tags("پاپ فارسی", listOf("عاشقانه", "غمگین/دپ"), listOf("ملودیک")),
        listOf("shajarian", "شجریان", "alizadeh", "علیزاده", "kalhor", "کلهر", "lotfi", "لطفی", "namjoo", "نامجو") to Tags("سنتی", listOf("آرام", "غمگین/دپ"), listOf("دکلمه")),
        listOf("kiosk", "کیوسک", "o-hum", "اوهام", "127", "radio tehran", "رادیو تهران") to Tags("راک فارسی", listOf("اعتراضی"), listOf("فلو تند")),
        listOf("coldplay", "adele", "ed sheeran", "billie eilish", "lana del rey", "the weeknd") to Tags("پاپ خارجی", listOf("غمگین/دپ", "عاشقانه"), listOf("ملودیک")),
        listOf("eminem", "drake", "kendrick", "travis scott", "kanye", "jay-z", "lil", "juice wrld", "xxxtentacion") to Tags("رپ خارجی", listOf("گنگ", "انگیزشی"), listOf("ترپ", "فلو تند")),
        listOf("metallica", "linkin park", "imagine dragons", "arctic monkeys", "nirvana", "pink floyd") to Tags("راک خارجی", listOf("اعتراضی", "انگیزشی"), listOf("فلو تند")),
        listOf("avicii", "david guetta", "alan walker", "marshmello", "calvin harris") to Tags("الکترونیک", listOf("شاد"), listOf("ترپ"))
    )
    private val moodWords = mapOf(
        "غمگین/دپ" to listOf("غم", "درد", "تنها", "دلتنگ", "اشک", "گریه", "خداحافظ", "مرگ", "تاریک", "شب", "sad", "lonely", "pain", "tears", "dark", "goodbye", "broken"),
        "عاشقانه" to listOf("عشق", "دوستت", "قلب", "نگاه", "بوسه", "یار", "love", "heart", "kiss"),
        "شاد" to listOf("شاد", "رقص", "جشن", "party", "dance", "happy"),
        "آرام" to listOf("آرام", "خواب", "سکوت", "calm", "sleep", "quiet"),
        "اعتراضی" to listOf("اعتراض", "آزادی", "خیابان", "جنگ", "freedom", "street", "war")
    )

    fun cleanArtist(raw: String): String =
        raw.replace(Regex("^\\s*\\d{1,3}[\\s._-]+"), "").replace("_", " ").trim()
            .ifBlank { "نامشخص" }

    fun tagsFor(artist: String, title: String, catalogGenre: String? = null): Tags {
        val a = artist.lowercase(); val t = title.lowercase()
        var base: Tags? = null
        for ((aliases, tags) in map) if (aliases.any { a.contains(it) || t.contains(it) }) { base = tags; break }
        val moods = (base?.moods ?: emptyList()).toMutableList()
        for ((mood, words) in moodWords) if (words.any { t.contains(it) } && mood !in moods) moods.add(0, mood)
        val genre = base?.genre ?: when {
            catalogGenre?.contains("Hip", true) == true || catalogGenre?.contains("Rap", true) == true -> "رپ خارجی"
            catalogGenre?.contains("Pop", true) == true -> "پاپ خارجی"
            catalogGenre?.contains("Rock", true) == true -> "راک خارجی"
            catalogGenre?.contains("Dance", true) == true || catalogGenre?.contains("Electronic", true) == true -> "الکترونیک"
            catalogGenre != null -> catalogGenre
            else -> "نامشخص"
        }
        return Tags(genre, moods.ifEmpty { listOf("آرام") }, base?.styles ?: listOf("ملودیک"))
    }

    fun similarArtists(genre: String): List<String> = when (genre) {
        "رپ فارسی" -> listOf("Amin Tijay", "Hiphopologist", "Ho3ein", "Yas", "Reza Pishro", "Gdaal", "Sorena", "Shayea", "Tataloo", "Bahram", "Neemski", "Poori", "Vinak", "Hamid Sefat")
        "پاپ فارسی" -> listOf("Mohsen Chavoshi", "Mohsen Yeganeh", "Aron Afshar", "Shadmehr Aghili", "Alireza Talischi")
        "سنتی" -> listOf("Mohammad Reza Shajarian", "Homayoun Shajarian", "Alireza Ghorbani")
        else -> listOf(genre)
    }
}

class Signals(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("nava_signals", Context.MODE_PRIVATE)
    private val data: JSONObject = try { JSONObject(prefs.getString("s", "{}")!!) } catch (e: Exception) { JSONObject() }

    private fun entry(key: String): JSONObject = data.optJSONObject(key) ?: JSONObject().also { data.put(key, it) }
    private fun save() = prefs.edit().putString("s", data.toString()).apply()

    fun bump(key: String, field: String, by: Double = 1.0) {
        val e = entry(key); e.put(field, e.optDouble(field, 0.0) + by)
        e.put("last", System.currentTimeMillis()); save()
    }
    fun setLiked(key: String, liked: Boolean) { entry(key).put("liked", liked); save() }
    fun isLiked(key: String) = data.optJSONObject(key)?.optBoolean("liked", false) ?: false
    fun isDismissed(key: String) = (data.optJSONObject(key)?.optDouble("dismiss", 0.0) ?: 0.0) > 0

    /** وزن سلیقه یک آهنگ: تازگی فایل × (پخش + تکمیل + ریپیت/ماندن + لایک − رد کردن) */
    fun weight(t: Track): Double {
        val now = System.currentTimeMillis() / 1000
        val fileTime = max(t.dateAddedSec, t.dateModifiedSec)
        val ageDays = if (fileTime > 0) max(0.0, (now - fileTime) / 86400.0) else 365.0
        // آهنگ جدیدتر سنگین‌تر: از ۲٫۰ برای امروز تا ~۰٫۵ برای قدیمی‌ها
        val recency = 0.5 + 1.5 * exp(-ageDays / 120.0)
        val e = data.optJSONObject(t.key)
        var listen = 1.0 // صرفِ داشتن آهنگ در گوشی یک سیگنال پایه است
        if (e != null) {
            val plays = e.optDouble("plays", 0.0)
            val completes = e.optDouble("complete", 0.0)
            val repeats = e.optDouble("repeat", 0.0)      // دوباره گوش دادن / روی ریپیت ماندن
            val stayed = e.optDouble("stayed", 0.0)       // نسبت گوش‌دادن بدون رد کردن
            val skips = e.optDouble("skip", 0.0)
            listen += 0.6 * ln(1 + plays) + 1.0 * ln(1 + completes) +
                1.8 * ln(1 + repeats) + 0.8 * ln(1 + stayed) +
                (if (e.optBoolean("liked", false)) 2.0 else 0.0) - 0.9 * ln(1 + skips)
            // آخرین پخش نزدیک = فاز فعلی کاربر
            val last = e.optLong("last", 0)
            if (last > 0) {
                val days = (System.currentTimeMillis() - last) / 86400000.0
                listen *= 0.7 + 0.6 * exp(-days / 30.0)
            }
        }
        return recency * max(0.05, listen)
    }
}

data class Profile(
    val genres: List<Pair<String, Double>>, val moods: List<Pair<String, Double>>,
    val styles: List<Pair<String, Double>>, val artists: List<Pair<String, Double>>
)

fun buildProfile(tracks: List<Track>, signals: Signals): Profile {
    val g = mutableMapOf<String, Double>(); val m = mutableMapOf<String, Double>()
    val s = mutableMapOf<String, Double>(); val a = mutableMapOf<String, Double>()
    for (t in tracks) {
        val w = signals.weight(t); val tags = KB.tagsFor(t.artist, t.title, t.catalogGenre)
        if (tags.genre != "نامشخص") g[tags.genre] = (g[tags.genre] ?: 0.0) + w
        tags.moods.forEachIndexed { i, mood -> m[mood] = (m[mood] ?: 0.0) + w / (i + 1) }
        tags.styles.forEach { st -> s[st] = (s[st] ?: 0.0) + w }
        if (t.artist != "نامشخص") a[t.artist] = (a[t.artist] ?: 0.0) + w
    }
    fun top(map: Map<String, Double>) = map.entries.sortedByDescending { it.value }.map { it.key to it.value }
    return Profile(top(g), top(m), top(s), top(a))
}
