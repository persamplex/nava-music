package ir.nava.music

import android.content.Context
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

data class Track @JvmOverloads constructor(
    val id: Long, val title: String, val artist: String, val album: String,
    val durationMs: Long, val dateAddedSec: Long, val dateModifiedSec: Long,
    val albumId: Long, val uri: String, val isPreview: Boolean = false,
    val artworkUrl: String? = null, val catalogGenre: String? = null, val catalogId: Long = 0,
    val streamOnly: Boolean = false
) {
    val tags by lazy { KB.tagsFor(artist, title, catalogGenre) }
    val key get() = if (isPreview) "pv:${artist.lowercase()}|${title.lowercase()}" else "local:$id"
}

data class Tags(val genre: String, val moods: List<String>, val styles: List<String>)

object KB {
    // artist aliases (latin + persian) -> genre, moods, styles
    private val map: Map<List<String>, Tags> = mapOf(
        listOf("big shaggy","bigshaggy","بیگ شگی","koorosh","کوروش","koorosh vantons","کوروش وانتونز","hoomaan","هومان","omidroz","omid roz","امید رز","amin tijay", "امین تیجی", "neemski", "نیمسکی") to Tags("رپ فارسی", listOf("غمگین/دپ", "عاشقانه"), listOf("ملودیک", "ترپ")),
        listOf("hiphopologist", "هیپ هاپولوژیست", "hip hopologist") to Tags("رپ فارسی", listOf("آرام", "غمگین/دپ"), listOf("ملودیک")),
        listOf("ho3ein", "حصین", "gdaal", "جی دال", "جی‌دال", "yas", "یاس", "reza pishro", "پیشرو", "sorena", "سورنا", "bahram", "بهرام") to Tags("رپ فارسی", listOf("اعتراضی", "غمگین/دپ"), listOf("فلو تند", "اولداسکول")),
        listOf("tataloo", "امیر تتلو", "amir tataloo") to Tags("رپ فارسی", listOf("عاشقانه", "غمگین/دپ"), listOf("ملودیک")),
        listOf("shayea", "شایع", "poori", "پوری", "vinak", "ویناک", "sijal", "سیجل", "sepehr khalse", "خلسه", "mehrad hidden", "مهراد هیدن", "saman wilson", "سامان ویلسون", "zakhmi", "زخمی", "naji", "ناجی", "amir khalvat", "خلوت", "hamid sefat", "حمید صفت", "fadaei", "فدایی", "hichkas", "هیچکس", "quf", "قاف", "erfan", "عرفان", "sasy", "ساسی") to Tags("رپ فارسی", listOf("گنگ", "انگیزشی"), listOf("ترپ", "فلو تند")),
        listOf("chavoshi", "محسن چاوشی", "yeganeh", "محسن یگانه", "aron afshar", "آرون افشار", "shadmehr", "شادمهر", "ebi", "ابی", "dariush", "داریوش", "googoosh", "گوگوش", "siavash ghomayshi", "سیاوش قمیشی", "alireza talischi", "علیرضا طلیسچی", "behnam bani", "بهنام بانی", "hamed homayoun", "حامد همایون", "mohammad alizadeh", "محمد علیزاده", "ehsan khajeh amiri", "احسان خواجه امیری", "reza sadeghi", "رضا صادقی", "morteza pashaei", "مرتضی پاشایی", "hamid hirad", "حمید هیراد", "sina derakhshandeh", "سینا درخشنده", "masoud sadeghloo", "مسعود صادقلو") to Tags("پاپ فارسی", listOf("عاشقانه", "غمگین/دپ"), listOf("ملودیک")),
        listOf("shajarian", "شجریان", "alizadeh", "علیزاده", "kalhor", "کلهر", "lotfi", "لطفی", "namjoo", "نامجو") to Tags("سنتی", listOf("آرام", "غمگین/دپ"), listOf("دکلمه")),
        listOf("kiosk", "کیوسک", "o-hum", "اوهام", "127", "radio tehran", "رادیو تهران") to Tags("راک فارسی", listOf("اعتراضی"), listOf("فلو تند")),
        listOf("coldplay", "adele", "ed sheeran", "billie eilish", "lana del rey", "the weeknd") to Tags("پاپ خارجی", listOf("غمگین/دپ", "عاشقانه"), listOf("ملودیک")),
        listOf("eminem", "drake", "kendrick", "travis scott", "kanye", "jay-z", "juice wrld", "xxxtentacion") to Tags("رپ خارجی", listOf("گنگ", "انگیزشی"), listOf("ترپ", "فلو تند")),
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

    fun cleanArtist(raw: String): String {
        var s = raw.replace(Regex("^\\s*\\d{1,3}[\\s._-]+"), "").replace("_", " ").trim()
        s = Library.stripSiteSuffix(s)
        // polluted combined field "Big Shaggy - Hunt - نیک موزیک" -> artist only
        val segs = s.split(Regex("""\s*[-–—|]\s*""")).filter { it.isNotBlank() }
        if (segs.size >= 2 && isKnownArtist(segs.first())) s = segs.first()
        return s.ifBlank { "نامشخص" }
    }

    private val punctuation = Regex("""[^\p{L}\p{N}]+""")
    private fun norm(s: String) = punctuation.replace(s.lowercase().replace('ي','ی')
        .replace('ك','ک').replace('ۀ','ه').replace('\u200c',' '), " ").trim()
    private val artists = buildMap {
        map.forEach { (names, tags) -> names.forEach { put(norm(it), tags) } }
        fun group(genre: String, names: String) = names.split('|').forEach {
            val d = when (genre) {
                "رپ فارسی" -> Tags(genre, listOf("غمگین/دپ"), listOf("ملودیک"))
                "پاپ فارسی" -> Tags(genre, listOf("عاشقانه"), listOf("ملودیک"))
                "سنتی" -> Tags(genre, listOf("آرام"), listOf("دکلمه"))
                "راک فارسی" -> Tags(genre, listOf("اعتراضی"), listOf("فلو تند"))
                else -> Tags(genre, emptyList(), emptyList())
            }
            // richer explicit entries above win over group defaults
            putIfAbsent(norm(it), d)
        }
        group("رپ فارسی","021kid|021 kid|chvrsi|charsi|چرسی|hoomaan|kagan|کاگان|sadegh|صادق|هیچ کس|یاسر بختیاری|زدبازی|زد بازی|zedbazi|zed bazi|behzad leito|leito|لیتو|کوروش|koorosh|arta|آرتا|sami low|the don|تیک تاک|tik taak|putak|پوتک|رضا پیشرو|pishro|ali sorena|هیپهاپولوژیست|hiphopologist|hich kas|حصین ابلیس|mehrad hidden|saarsoor|sepahr khalse|khalse|ali geramy|quf|shayea|reza khalvat|هیچکس|هیپ هاپولوژیست|شاپور|shapur|neemski|نمسکی|amin ti jay|امین تی جی")
        group("پاپ فارسی","ali abdolmaleki|علی عبدالمالکی|محسن ابراهیم زاده|محسن ابراهیم‌زاده|mohsen ebrahimzadeh|علیرضا طلیسچی|farzad farzin|فرزاد فرزین|رضا بهرام|reza bahram|سیروان خسروی|sirvan khosravi|زانیار خسروی|ماکان بند|macan band|هوروش بند|hoorosh band|mohsen chavoshi|moein|معین|هایده|hayedeh|مهستی|mahasti|ابی|شادمهر عقیلی|داریوش اقبالی|ahmad solo|بهنام بانی|رضا صادقی")
        group("سنتی","علیرضا قربانی|alireza ghorbani|شهرام ناظری|shahram nazeri|همایون شجریان|mohammad reza shajarian|کیهان کلهر")
        group("راک فارسی","کاوه آفاق|kaveh afagh|چارتار|پالت")
        group("رپ خارجی","kendrick lamar|lil wayne|lil peep|lil uzi vert|tupac|2pac|nas|j cole|playboi carti|future|asap rocky|21 savage|50 cent|snoop dogg|mac miller")
        group("پاپ خارجی","taylor swift|dua lipa|ariana grande|selena gomez|justin bieber|rihanna|bruno mars|sia|lady gaga|sabrina carpenter|olivia rodrigo|michael jackson")
        group("راک خارجی","radiohead|queen|the beatles|the neighbourhood|muse|the rolling stones|led zeppelin|coldplay")
        group("متال","metallica|slipknot|iron maiden|black sabbath|system of a down|rammstein")
        group("الکترونیک","daft punk|tiesto|martin garrix|deadmau5|skrillex|kygo")
        group("جاز","miles davis|john coltrane|louis armstrong")
        group("کلاسیک","bach|mozart|beethoven|chopin|vivaldi")
    }
    private val id3 = mapOf(0 to "Blues",1 to "Classic Rock",2 to "Country",3 to "Dance",
        4 to "Disco",5 to "Funk",6 to "Grunge",7 to "Hip Hop",8 to "Jazz",9 to "Metal",
        10 to "New Age",11 to "Oldies",12 to "Other",13 to "Pop",14 to "R&B",15 to "Rap",
        16 to "Reggae",17 to "Rock",18 to "Techno",24 to "Soundtrack",32 to "Classical",
        36 to "Game",38 to "Gospel",40 to "Alternative Rock",52 to "Electronic",80 to "Folk")
    private val genreWords = linkedMapOf(
        "کی‌پاپ" to "k pop|kpop", "متال" to "metal|heavy metal|متال",
        "آر اند بی" to "r b|rnb|rhythm and blues|آر اند بی",
        "رپ" to "hip hop|hiphop|rap|trap|drill|رپ|هیپ هاپ|هیپهاپ|ترپ|دریل",
        "الکترونیک" to "electronic|electronica|edm|house|techno|trance|dubstep|dance|الکترونیک|تکنو",
        "راک" to "rock|grunge|punk|راک", "جاز" to "jazz|جاز", "بلوز" to "blues|بلوز",
        "سنتی" to "سنتی|اصیل|persian traditional|traditional persian",
        "کلاسیک" to "classical|کلاسیک", "موسیقی فیلم" to "soundtrack|ost|موسیقی فیلم",
        "محلی" to "folk|folklore|محلی", "پاپ" to "pop|پاپ",
        "کانتری" to "country", "رگی" to "reggae", "لاتین" to "latin|reggaeton",
        "لوفای" to "lo fi|lofi", "بی‌کلام" to "instrumental|بی کلام")
    private val splitArtists = Regex("""(?i)\s*(?:[,،;&/+]|(?:\s+(?:ft|feat|featuring|x|و)\.?\s+))\s*""")
    private val artistsCompact by lazy {
        artists.entries.associate { it.key.replace(" ", "") to it.value }
    }
    private fun artistTags(raw: String): Tags? {
        val key = norm(raw)
        artists[key]?.let { return it }
        artistsCompact[key.replace(" ", "")]?.let { return it }
        return splitArtists.split(raw).firstNotNullOfOrNull { part ->
            val n = norm(part)
            artists[n] ?: artistsCompact[n.replace(" ", "")]
                ?: artists[n.substringAfterLast(' ')].takeIf { n.substringAfterLast(' ') in
                setOf("شجریان","shajarian","chavoshi","yeganeh","سورنا","پیشرو","شادمهر","shadmehr","تتلو") }
        }
    }
    fun isKnownArtist(raw: String): Boolean = artistTags(raw) != null
    fun isPersianArtist(raw: String): Boolean =
        artistTags(raw)?.genre?.let { it.endsWith("فارسی") || it == "سنتی" } == true ||
            raw.any { it.code in 0x600..0x6FF }
    /** Longest known-artist prefix/suffix in a space-only name: "Hiphopologist Darya". */
    fun matchArtistEdge(raw: String): Pair<String, String>? {
        val words = norm(raw).split(' ').filter { it.isNotBlank() }
        if (words.size < 2) return null
        for (count in minOf(4, words.size - 1) downTo 1) {
            val head = words.take(count).joinToString(" ")
            if (artists.containsKey(head) || artistsCompact.containsKey(head.replace(" ", "")))
                return head to words.drop(count).joinToString(" ")
            val tail = words.takeLast(count).joinToString(" ")
            if (artists.containsKey(tail) || artistsCompact.containsKey(tail.replace(" ", "")))
                return tail to words.dropLast(count).joinToString(" ")
        }
        // concatenated camel/compact: aliabdolmaleki... after site-tag stripping
        val compact = words.joinToString("")
        val hit = artistsCompact.keys.filter { it.length >= 5 && compact.startsWith(it) && compact.length > it.length }
            .maxByOrNull { it.length }
        if (hit != null) return hit to compact.removePrefix(hit)
        return null
    }

    fun tagsFor(artist: String, title: String, catalogGenre: String? = null): Tags {
        val base = artistTags(artist) ?: title.split(" - "," – ").takeIf { it.size > 1 }
            ?.firstNotNullOfOrNull { artistTags(it) }
        val raw = catalogGenre.orEmpty().trim()
        val value = norm(id3[raw.trim('(',')').toIntOrNull()] ?: raw)
        val valid = value.isNotBlank() && value !in setOf("other","unknown","music","general","نامشخص","سایر","world","persian","default") &&
            value.any { it.isLetter() } && value.length < 48 && !raw.contains("http",true)
        fun category(s: String) = genreWords.entries.firstOrNull { (_, words) ->
            words.split('|').any { " $s ".contains(" $it ") }
        }?.key
        val hint = if (valid) category(value) else null
        val genre = when {
            hint in listOf("رپ","راک","پاپ") -> when {
                "persian" in value || "فارسی" in value || "iranian" in value -> "$hint فارسی"
                base?.genre?.endsWith("فارسی") == true -> base.genre
                isPersianArtist(artist) -> "$hint فارسی"
                base?.genre?.startsWith("$hint ") == true -> base.genre
                else -> hint!!
            }
            hint != null -> hint
            valid -> base?.genre ?: "نامشخص"
            base != null -> base.genre
            else -> category(norm(title)) ?: "نامشخص"
        }
        val words = " " + norm(title) + " "
        val titleMoods = moodWords.filterValues { keys -> keys.any { " $it " in words } }.keys.toList()
        val moods = (titleMoods + (base?.moods ?: emptyList())).distinct()
        return Tags(genre, moods, if (base != null && (genre == base.genre || genre.endsWith("فارسی") == base.genre.endsWith("فارسی"))) base.styles else emptyList())
    }

    fun browseGenres(): List<String> = (genreWords.keys + artists.values.map { it.genre })
        .flatMap { if (it in listOf("رپ", "پاپ", "راک")) listOf("$it فارسی", "$it خارجی") else listOf(it) }
        .distinct().filter { it != "نامشخص" }
    fun browseMoods(): List<String> = (moodWords.keys + artists.values.flatMap { it.moods }).distinct()
    fun browseStyles(): List<String> = artists.values.flatMap { it.styles }.distinct()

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

    @Synchronized fun bump(key: String, field: String, by: Double = 1.0) {
        val e = entry(key); e.put(field, e.optDouble(field, 0.0) + by)
        val now = System.currentTimeMillis()
        if (field == "plays") e.put("playedAt",now)
        e.put("last",now)
        save()
    }
    @Synchronized fun setLiked(key: String, liked: Boolean) { setRating(key, if (liked) 1 else 0) }
    @Synchronized fun isLiked(key: String) = rating(key) > 0
    /** +1 like, -1 dislike, 0 none. Old heart "liked" state migrates to +1. */
    @Synchronized fun rating(key: String): Int {
        val e = data.optJSONObject(key) ?: return 0
        if (e.has("rating")) return e.optInt("rating", 0)
        return if (e.optBoolean("liked", false)) 1 else 0
    }
    @Synchronized fun setRating(key: String, value: Int) {
        val e = entry(key); e.put("rating", value); e.put("liked", value > 0)
        e.put("last", System.currentTimeMillis()); save()
    }
    @Synchronized fun isDisliked(key: String) = rating(key) < 0
    @Synchronized fun artistDislikes(artist: String): Double =
        data.optJSONObject("artist:" + ArtistNames.primary(artist))?.optDouble("dislikeArtist", 0.0) ?: 0.0
    @Synchronized fun bumpArtistDislike(artist: String, by: Double) {
        if (artist.isBlank() || artist == "نامشخص") return
        bump("artist:" + ArtistNames.primary(artist), "dislikeArtist", by)
    }

    /** Downloaded songs are only a weak hint: people sometimes download junk.
        Like / complete / repeat are much stronger signals than a download. */
    data class Downloaded(val artist: String, val genre: String, val moods: List<String>,
                          val styles: List<String>, val at: Long, val title: String = "")
    @Synchronized fun recordDownload(t: Track) {
        val arr = data.optJSONArray("downloaded") ?: org.json.JSONArray().also { data.put("downloaded", it) }
        // replace same artist+title-ish entry instead of stacking duplicates
        val canon = ArtistNames.primary(t.artist)
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            if (ArtistNames.primary(o.optString("artist")) == canon &&
                o.optString("title").equals(t.title, true)) arr.remove(i)
        }
        arr.put(JSONObject().put("artist", t.artist).put("title", t.title)
            .put("genre", t.tags.genre).put("moods", org.json.JSONArray(t.tags.moods))
            .put("styles", org.json.JSONArray(t.tags.styles)).put("at", System.currentTimeMillis()))
        while (arr.length() > 200) arr.remove(0)
        bump(t.key, "downloaded")
        // NOT a like: downloading alone must not mark the song as liked.
        save()
    }
    @Synchronized fun downloaded(): List<Downloaded> {
        val arr = data.optJSONArray("downloaded") ?: return emptyList()
        fun list(o: JSONObject, k: String): List<String> {
            val a = o.optJSONArray(k) ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Downloaded(o.optString("artist"), o.optString("genre"), list(o, "moods"),
                list(o, "styles"), o.optLong("at", 0L), o.optString("title"))
        }
    }

    /** Remember metadata of explore/search tracks the user engaged with,
        so the same song downloaded to the phone is recognised locally. */
    @Synchronized fun recordKnown(t: Track) {
        if (t.title.isBlank() || t.artist.isBlank() || t.artist == "نامشخص") return
        val arr = data.optJSONArray("known") ?: org.json.JSONArray().also { data.put("known", it) }
        val canon = ArtistNames.primary(t.artist)
        for (i in arr.length() - 1 downTo 0) {
            val o = arr.optJSONObject(i) ?: continue
            if (ArtistNames.primary(o.optString("artist")) == canon &&
                o.optString("title").equals(t.title, true)) arr.remove(i)
        }
        arr.put(JSONObject().put("artist", t.artist).put("title", t.title)
            .put("genre", t.tags.genre).put("moods", org.json.JSONArray(t.tags.moods))
            .put("styles", org.json.JSONArray(t.tags.styles)).put("at", System.currentTimeMillis()))
        while (arr.length() > 300) arr.remove(0)
        save()
    }
    @Synchronized fun knownTracks(): List<Downloaded> {
        val out = downloaded().toMutableList()
        val arr = data.optJSONArray("known") ?: return out
        fun list(o: JSONObject, k: String): List<String> {
            val a = o.optJSONArray(k) ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Downloaded(o.optString("artist"), o.optString("genre"), list(o, "moods"),
                list(o, "styles"), o.optLong("at", 0L), o.optString("title")))
        }
        return out
    }

    /** Source breakdown for taste logs: how much each signal family contributes. */
    @Synchronized fun sourceStats(tracks: List<Track>): Map<String, Double> {
        var library = 0.0; var plays = 0.0; var repeatStay = 0.0
        var likes = 0.0; var dislikes = 0.0; var skips = 0.0
        for (t in tracks) {
            val now = System.currentTimeMillis() / 1000
            val fileTime = max(t.dateAddedSec, t.dateModifiedSec)
            val ageDays = if (fileTime > 0) max(0.0, (now - fileTime) / 86400.0) else 365.0
            library += 0.5 + 1.5 * exp(-ageDays / 120.0)
            val e = data.optJSONObject(t.key) ?: continue
            plays += 0.6 * ln(1 + e.optDouble("plays", 0.0)) + 1.0 * ln(1 + e.optDouble("complete", 0.0))
            repeatStay += 1.8 * ln(1 + e.optDouble("repeat", 0.0)) + 0.8 * ln(1 + e.optDouble("stayed", 0.0))
            when (rating(t.key)) { 1 -> likes += 2.0; -1 -> dislikes += 3.5 }
            skips += 0.9 * ln(1 + e.optDouble("skip", 0.0))
        }
        return linkedMapOf(
            "libraryRecency" to library, "playsComplete" to plays,
            "repeatStay" to repeatStay, "likes" to likes, "dislikes" to dislikes,
            "skips" to skips, "downloads" to downloaded().size * 0.8)
    }
    /** Persistent explore history: shown/heard suggestions never repeat. */
    @Synchronized fun exploreSeen(): Set<String> {
        val arr = data.optJSONArray("exploreSeen") ?: return emptySet()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { v -> v.isNotBlank() } }.toSet()
    }
    @Synchronized fun markExploreSeen(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val arr = data.optJSONArray("exploreSeen") ?: org.json.JSONArray().also { data.put("exploreSeen", it) }
        val have = exploreSeen().toMutableSet()
        for (t in tracks) {
            val id = ArtistNames.primary(t.artist) + "|" +
                SongSearch.normalize(t.title).lowercase().replace(" ", "")
            if (have.add(id)) arr.put(id)
            if (have.add(t.key)) arr.put(t.key)
            for (k in ArtistNames.seenKeys(t.artist, t.title))
                if (have.add(k)) arr.put(k)
        }
        while (arr.length() > 20000) arr.remove(0)
        save()
    }
    @Synchronized fun isDismissed(key: String) = (data.optJSONObject(key)?.optDouble("dismiss", 0.0) ?: 0.0) > 0

    /** وزن سلیقه یک آهنگ: تازگی فایل × (پخش + تکمیل + ریپیت/ماندن + لایک − رد کردن) */
    @Synchronized fun lastPlayed(t: Track): Long {
        val e = data.optJSONObject(t.key) ?: return 0L
        if (e.optDouble("plays",0.0) <= 0) return 0L
        return e.optLong("playedAt",e.optLong("last",0L))
    }
    @Synchronized fun weight(t: Track): Double {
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
                (when (rating(t.key)) { 1 -> 2.0; -1 -> -3.5; else -> 0.0 }) +
                0.8 * ln(1 + e.optDouble("downloaded", 0.0)) - 0.9 * ln(1 + skips)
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

fun recentProfile(tracks: List<Track>, signals: Signals): Profile {
    // Healthy mix: 70% long-term taste + at most 30% recent phase, and the
    // recent share only reaches 30% with enough evidence (>=20 played tracks),
    // so a few foreign plays can never flip the whole profile.
    val played = tracks.filter { signals.lastPlayed(it) > 0 }
        .sortedByDescending { signals.lastPlayed(it) }.take(50)
    val recentShare = 0.30 * minOf(1.0, played.size / 20.0)
    val weights = mutableMapOf<String,Double>()
    fun contribute(group: List<Track>, share: Double, decay: Double) {
        if (group.isEmpty() || share <= 0.0) return
        // cap single-track influence
        val scores = group.mapIndexed { i,t -> signals.weight(t).coerceIn(0.1,6.0)*exp(-i/decay) }
        val sum = scores.sum(); if (sum <= 0.0) return
        group.forEachIndexed { i,t -> weights[t.key] = (weights[t.key] ?: 0.0) + share*scores[i]/sum }
    }
    contribute(tracks, 1.0 - recentShare, Double.POSITIVE_INFINITY)
    contribute(played, recentShare, 15.0)
    val g = mutableMapOf<String, Double>(); val m = mutableMapOf<String, Double>()
    val s = mutableMapOf<String, Double>(); val a = mutableMapOf<String, Double>()
    val display = mutableMapOf<String,String>()
    for (t in tracks) {
        val w = weights[t.key] ?: continue; val tags = t.tags
        if (tags.genre != "نامشخص") g[tags.genre] = (g[tags.genre] ?: 0.0) + w
        tags.moods.forEachIndexed { i, mood -> m[mood] = (m[mood] ?: 0.0) + w / (i + 1) }
        tags.styles.forEach { st -> s[st] = (s[st] ?: 0.0) + w }
        if (t.artist != "نامشخص") {
            val canon = ArtistNames.primary(t.artist)
            if (canon.isNotBlank()) { a[canon] = (a[canon] ?: 0.0) + w; display.putIfAbsent(canon, t.artist) }
        }
    }
    // Downloads are a weak, capped hint (max ~10% of profile, needs many
    // downloads to reach even that): a download is not proof of taste.
    val dl = signals.downloaded()
    if (dl.isNotEmpty()) {
        val share = 0.10 * minOf(1.0, dl.size / 8.0)
        val nowMs = System.currentTimeMillis()
        val scores = dl.map { exp(-max(0.0, (nowMs - it.at) / 86400000.0) / 90.0) }
        val sum = scores.sum()
        if (sum > 0) dl.forEachIndexed { i, d ->
            val w = share * scores[i] / sum
            if (d.genre.isNotBlank() && d.genre != "نامشخص") g[d.genre] = (g[d.genre] ?: 0.0) + w
            d.moods.forEachIndexed { j, mood -> m[mood] = (m[mood] ?: 0.0) + w / (j + 1) }
            d.styles.forEach { st -> s[st] = (s[st] ?: 0.0) + w }
            val canon = ArtistNames.primary(d.artist)
            if (canon.isNotBlank() && d.artist != "نامشخص") {
                a[canon] = (a[canon] ?: 0.0) + w; display.putIfAbsent(canon, d.artist)
            }
        }
    }
    // Per-artist cap with diminishing returns: no artist may dominate the profile.
    repeat(4) {
        val totalA = a.values.sum()
        if (totalA > 0) for (k in a.keys) a[k] = minOf(a[k]!!, totalA * 0.15)
    }
    fun top(map: Map<String, Double>) = map.entries.sortedByDescending { it.value }.map { it.key to it.value }
    val artists = top(a).map { (display[it.first] ?: it.first) to it.second }
    return Profile(top(g), top(m), top(s), artists)
}
