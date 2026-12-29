package ir.nava.music

/** Local comparison only. Keep both the original filename and the catalog title. */
class KnownSongs(local: List<Track>) {
    private val titles = hashSetOf<String>()
    private val pairs = hashSetOf<String>()
    private val ids = hashSetOf<Long>()
    private val extra = Regex("""(?i)\s*[(\[]?(?:\bfeat\.?|\bft\.?|\bfeaturing|\bremaster(?:ed)?|\bremix|\blive\b|ریمیکس)\s*.*$""")
    private val punctuation = Regex("""[^\p{L}\p{N}]""")
    private fun clean(raw: String): String {
        val n = SongSearch.normalize(raw).lowercase().replace('ي','ی').replace('ك','ک')
            .replace(extra,"").replace(punctuation,"")
        return n
    }
    private val persian = hashSetOf<String>()
    private val latin = hashSetOf<String>()
    private val letters = mapOf('ب' to "b",'پ' to "p",'ت' to "t",'ط' to "t",'ج' to "j",'چ' to "ch",
        'ح' to "h",'ه' to "h",'خ' to "kh",'د' to "d",'ر' to "r",'ز' to "z",'ذ' to "z",
        'ض' to "z",'ظ' to "z",'ژ' to "zh",'س' to "s",'ث' to "s",'ص' to "s",'ش' to "sh",
        'غ' to "gh",'ق' to "gh",'ف' to "f",'ک' to "k",'گ' to "g",'ل' to "l",'م' to "m",
        'ن' to "n",'و' to "v",'ی' to "i",'آ' to "a",'ا' to "a",'ع' to "a")
    // Compare across scripts only. Keep the written long vowels and ignore short ones.
    private fun crossScript(s: String, add: Boolean): Boolean {
        if (s.length < 5) return false
        val fa = s.any { it in letters }
        val sounds = if (fa) s.removeSuffix("ه").map { letters[it] ?: it.toString() }.joinToString("")
            else s.removeSuffix("eh").replace("ee","i").replace("aa","a").replace("q","gh")
        val key = sounds.replace("gha","gh").replace("e","").replace("o","").replace("u","")
        if (key.length < 5) return false
        if (add) (if (fa) persian else latin).add(key)
        return key in (if (fa) latin else persian)
    }
    init {
        for (t in local) {
            val title = clean(t.title)
            if (title.isBlank() || title == "نامشخص") continue
            titles.add(title)
            crossScript(title,true)
            val a = clean(t.artist)
            if (a != "نامشخص") {
                pairs.add(a+title)
                pairs.add(title+a)
            }
            if (t.catalogId > 0) ids.add(t.catalogId)
        }
    }
    fun contains(t: Track): Boolean {
        if (t.id > 0 && t.id in ids) return true
        val title = clean(t.title)
        val a = clean(t.artist)
        // artist+title only: a same-named song by another artist is not "known"
        if (a == "نامشخص" || a.isBlank()) return title in titles
        return a+title in pairs || title+a in pairs
    }
}
